package com.tachibanalabs.accela.bridge

import android.content.Context
import android.net.ConnectivityManager
import java.io.File
import java.net.Inet4Address
import java.net.InetAddress

/**
 * DNS servers of the embedded engine, for what the phone's resolver can't answer ([EngineNames]). With
 * public servers only it never connects on networks that block them, while the rest of the phone works.
 */
internal object EngineDns {
    /** Public servers first, as always; the phone's own one answers when they don't. */
    fun resolvConf(phone: List<InetAddress>): String {
        val own = phone
            // A link-local address needs an interface name that means nothing inside the engine.
            .filterNot { it.isLoopbackAddress || it.isLinkLocalAddress || it.isAnyLocalAddress }
            .sortedBy { it !is Inet4Address }
            .mapNotNull { it.hostAddress }
            .firstOrNull { it !in PUBLIC }
        val servers = if (own == null) PUBLIC else listOf(PUBLIC[0], own, PUBLIC[1])
        return servers.joinToString("") { "nameserver $it\n" } + "options timeout:2 attempts:2\n"
    }

    /** Before each launch: the network may have changed. Keeps the previous file if anything fails. */
    fun refresh(context: Context, engineDir: File) {
        runCatching {
            val manager = context.getSystemService(ConnectivityManager::class.java) ?: return
            val phone = manager.getLinkProperties(manager.activeNetwork ?: return)?.dnsServers.orEmpty()
            val text = resolvConf(phone)
            val file = File(engineDir, "etc/resolv.conf")
            if (file.isFile && file.readText() == text) return
            file.parentFile?.mkdirs()
            file.writeText(text)
        }
    }

    /** The engine reads three at most. */
    private val PUBLIC = listOf("8.8.8.8", "1.1.1.1", "9.9.9.9")
}
