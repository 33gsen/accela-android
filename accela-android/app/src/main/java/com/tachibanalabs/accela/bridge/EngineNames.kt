package com.tachibanalabs.accela.bridge

import android.content.Context
import android.net.ConnectivityManager
import android.net.LocalServerSocket
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.system.Os
import android.system.OsConstants
import java.io.File
import java.net.InetAddress
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Lets the engine resolve names with the phone's own resolver, so it works wherever the rest of the
 * phone does: private DNS, a network that blocks port 53, a VPN. By itself the engine only speaks
 * plain DNS ([EngineDns]), which stays as the way out when the phone has no answer.
 *
 * It is a socket in the app's private folder; no port is opened and no other app can reach it.
 */
internal object EngineNames {
    /** glibc gives up after five seconds, and then it still needs time to ask somebody else. */
    private const val ANSWER_MS = 4_000L
    private const val REQUEST_MS = 2_000

    private class Server(val file: File, val bound: LocalSocket, val socket: LocalServerSocket) {
        @Volatile var alive = true

        fun close() {
            alive = false
            // Closing alone doesn't wake up a thread waiting in accept().
            runCatching { Os.shutdown(bound.fileDescriptor, OsConstants.SHUT_RDWR) }
            runCatching { socket.close() }
            runCatching { bound.close() }
        }
    }

    private var server: Server? = null

    private val workers: ExecutorService = Executors.newCachedThreadPool { task ->
        Thread(task, "engine-names").apply { isDaemon = true }
    }

    /** Before each launch: installing the engine again replaces the folder the socket lives in. */
    @Synchronized
    fun ensure(context: Context, engineDir: File) {
        val file = File(engineDir, "rootfs/${NameService.SOCKET}")
        server?.let { if (it.alive && it.file == file && file.exists()) return }
        server?.close()
        server = runCatching { open(file) }.getOrNull()?.also { listen(it, context.applicationContext) }
    }

    private fun open(file: File): Server {
        file.parentFile?.mkdirs()
        file.delete()
        val bound = LocalSocket()
        return try {
            bound.bind(LocalSocketAddress(file.path, LocalSocketAddress.Namespace.FILESYSTEM))
            Server(file, bound, LocalServerSocket(bound.fileDescriptor))
        } catch (t: Throwable) {
            runCatching { bound.close() }
            throw t
        }
    }

    private fun listen(server: Server, context: Context) {
        workers.execute {
            try {
                while (server.alive) {
                    val client = server.socket.accept()
                    workers.execute { runCatching { client.use { answer(it, context) } } }
                }
            } catch (_: Exception) {
                // Closed, or out of descriptors: the next launch opens another one.
            } finally {
                server.close()
            }
        }
    }

    private fun answer(client: LocalSocket, context: Context) {
        client.soTimeout = REQUEST_MS
        NameService.serve(client.inputStream, client.outputStream) { name ->
            val asked = workers.submit(Callable { runCatching { InetAddress.getAllByName(name).toList() }.getOrDefault(emptyList()) })
            val found = runCatching { asked.get(ANSWER_MS, TimeUnit.MILLISECONDS) }.getOrDefault(emptyList())
            NameService.answer(online = isOnline(context), addresses = found)
        }
    }

    private fun isOnline(context: Context): Boolean =
        runCatching { context.getSystemService(ConnectivityManager::class.java)?.activeNetwork != null }.getOrDefault(true)
}
