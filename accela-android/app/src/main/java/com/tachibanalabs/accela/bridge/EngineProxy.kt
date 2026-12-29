package com.tachibanalabs.accela.bridge

import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.Socket
import java.net.URI

/**
 * The proxy of the current network (Wi-Fi settings, work profile, automatic script), for the engine.
 *
 * The rest of the app already goes through it. The engine used to go straight out, which fails where
 * the proxy is the only way. It is only handed over when it answers: with one that is off or broken
 * the engine keeps going straight out, as before.
 */
internal object EngineProxy {
    private const val HOST = "api.steampowered.com"
    private const val PORT = 443
    private const val TIMEOUT_MS = 3_000

    /** What the engine reads; see `child_env` in its config. Empty without a usable proxy. */
    fun environment(
        select: (URI) -> List<Proxy> = { ProxySelector.getDefault()?.select(it).orEmpty() },
        excluded: String? = System.getProperty("https.nonProxyHosts") ?: System.getProperty("http.nonProxyHosts"),
        opens: (host: String, port: Int) -> Boolean = ::opensTunnel,
    ): Map<String, String> {
        val address = runCatching { select(URI("https://$HOST/")) }.getOrDefault(emptyList())
            .firstOrNull { it.type() == Proxy.Type.HTTP }?.address() as? InetSocketAddress ?: return emptyMap()
        val host = address.hostString?.takeIf { it.isNotBlank() } ?: return emptyMap()
        if (address.port !in 1..65535 || !opens(host, address.port)) return emptyMap()
        val name = if (':' in host) "[$host]" else host
        return buildMap {
            put("ACCELA_PROXY", "http://$name:${address.port}")
            noProxy(excluded).takeIf { it.isNotEmpty() }?.let { put("ACCELA_NO_PROXY", it) }
        }
    }

    /** `*.corp.local|intranet` as Android keeps it → `.corp.local,intranet` as everybody else reads it. */
    fun noProxy(excluded: String?): String =
        excluded.orEmpty().split('|', ',').map { it.trim().removePrefix("*") }
            .filter { it.isNotEmpty() && '*' !in it }
            .joinToString(",")

    /** Asks for the same thing the engine will ask for. A proxy that wants a password says no here. */
    fun opensTunnel(host: String, port: Int): Boolean = runCatching {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), TIMEOUT_MS)
            socket.soTimeout = TIMEOUT_MS
            socket.getOutputStream().apply {
                write("CONNECT $HOST:$PORT HTTP/1.1\r\nHost: $HOST:$PORT\r\n\r\n".toByteArray())
                flush()
            }
            val status = StringBuilder()
            val input = socket.getInputStream()
            while (status.length < 64) {
                val c = input.read()
                if (c < 0 || c == '\n'.code) break
                status.append(c.toChar())
            }
            Regex("HTTP/1\\.[01] 200\\b.*").matches(status.trim())
        }
    }.getOrDefault(false)
}
