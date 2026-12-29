package com.tachibanalabs.accela.bridge

import java.io.DataInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The conversation glibc has with a local name service (`nscd`) before it tries any DNS server.
 *
 * Only the question every program in the engine asks (`getaddrinfo`) is answered. Closing without an
 * answer is also part of the protocol: the program goes on as if there were no service, with the
 * servers of its `resolv.conf`.
 */
internal object NameService {
    /** Where a program of the engine looks for it, inside its file system. */
    const val SOCKET = "run/nscd/socket"

    private const val VERSION = 2
    private const val GETAI = 14
    private const val MAX_KEY = 1024
    private const val HOST_NOT_FOUND = 1
    private const val AF_INET: Byte = 2
    private const val AF_INET6: Byte = 10
    private val NAME = Regex("[A-Za-z0-9_-]+(\\.[A-Za-z0-9_-]+)*\\.?")

    sealed interface Answer {
        data class Found(val addresses: List<InetAddress>) : Answer

        /** Nobody can know right now: the phone has no network. */
        data object NotFound : Answer

        /** The phone doesn't know it; the engine may still ask a public server. */
        data object Unknown : Answer
    }

    /** One connection, one question. */
    fun serve(input: InputStream, output: OutputStream, lookup: (String) -> Answer) {
        val data = DataInputStream(input)
        val header = ByteArray(12).also(data::readFully).let { ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN) }
        val version = header.getInt()
        val type = header.getInt()
        val length = header.getInt()
        if (version != VERSION || type != GETAI || length !in 2..MAX_KEY) return
        val name = String(ByteArray(length).also(data::readFully), Charsets.ISO_8859_1).trimEnd('\u0000')
        if (!NAME.matches(name)) return
        when (val answer = lookup(name)) {
            is Answer.Found -> reply(name, answer.addresses)
            Answer.NotFound -> header(found = 0, error = HOST_NOT_FOUND)
            Answer.Unknown -> null
        }?.let {
            output.write(it)
            output.flush()
        }
    }

    private fun reply(name: String, addresses: List<InetAddress>): ByteArray? {
        if (addresses.isEmpty()) return null
        val raw = addresses.map { it.address }
        val canonical = name.toByteArray(Charsets.ISO_8859_1) + 0
        val head = header(found = 1, count = raw.size, addressBytes = raw.sumOf { it.size }, nameBytes = canonical.size)
        val families = ByteArray(raw.size) { if (addresses[it] is Inet4Address) AF_INET else AF_INET6 }
        return raw.fold(head) { all, one -> all + one } + families + canonical
    }

    private fun header(found: Int, count: Int = 0, addressBytes: Int = 0, nameBytes: Int = 0, error: Int = 0): ByteArray =
        ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(VERSION).putInt(found).putInt(count).putInt(addressBytes).putInt(nameBytes).putInt(error)
            .array()

    /** What the phone answered. "Nowhere" (0.0.0.0, 127.0.0.1) is how a filter says no. */
    fun answer(online: Boolean, addresses: List<InetAddress>): Answer {
        val usable = addresses.filterNot { it.isAnyLocalAddress || it.isLoopbackAddress }
        return when {
            usable.isNotEmpty() -> Answer.Found(usable)
            online -> Answer.Unknown
            else -> Answer.NotFound
        }
    }
}
