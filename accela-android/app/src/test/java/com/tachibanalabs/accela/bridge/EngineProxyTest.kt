package com.tachibanalabs.accela.bridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import kotlin.concurrent.thread

class EngineProxyTest {
    private fun http(host: String, port: Int = 3128) = Proxy(Proxy.Type.HTTP, InetSocketAddress.createUnresolved(host, port))
    private fun env(vararg proxies: Proxy, excluded: String? = null, opens: Boolean = true) =
        EngineProxy.environment({ proxies.toList() }, excluded) { _, _ -> opens }

    @Test
    fun `the network's proxy is handed over when it works`() {
        assertEquals(mapOf("ACCELA_PROXY" to "http://proxy.corp:3128"), env(http("proxy.corp")))
        assertEquals("http://[2001:db8::1]:8080", env(http("2001:db8::1", 8080))["ACCELA_PROXY"])
        assertEquals(".corp.local,intranet", env(http("p"), excluded = "*.corp.local|intranet")["ACCELA_NO_PROXY"])
    }

    @Test
    fun `without a usable one the engine goes straight out`() {
        assertTrue(env().isEmpty())
        assertTrue(env(Proxy.NO_PROXY).isEmpty())
        assertTrue(env(Proxy(Proxy.Type.SOCKS, InetSocketAddress.createUnresolved("p", 1080))).isEmpty())
        assertTrue("off or broken", env(http("p"), opens = false).isEmpty())
        assertTrue("a script still loading has no port", env(http("localhost", 0)).isEmpty())
        assertTrue(EngineProxy.environment({ error("no settings") }, null) { _, _ -> true }.isEmpty())
    }

    @Test
    fun `exceptions nobody else can read are left out`() {
        assertEquals("", EngineProxy.noProxy(null))
        assertEquals("localhost,.lan", EngineProxy.noProxy("localhost|*.lan|192.168.*|*|"))
    }

    /** Answers one connection with [reply]; null closes it right away. */
    private fun tunnel(reply: String?): Boolean = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
        thread(isDaemon = true) {
            runCatching {
                server.accept().use { s ->
                    if (reply != null) {
                        s.getInputStream().read(ByteArray(512))
                        s.getOutputStream().apply { write(reply.toByteArray()); flush() }
                    }
                }
            }
        }
        EngineProxy.opensTunnel("127.0.0.1", server.localPort)
    }

    @Test
    fun `only a proxy that opens the way counts`() {
        assertTrue(tunnel("HTTP/1.1 200 Connection established\r\n\r\n"))
        assertTrue(tunnel("HTTP/1.0 200\r\n\r\n"))
        assertFalse("wants a password", tunnel("HTTP/1.1 407 Proxy Authentication Required\r\n\r\n"))
        assertFalse(tunnel("garbage without an end"))
        assertFalse(tunnel(null))
        val free = ServerSocket(0).use { it.localPort }
        assertFalse("nobody there", EngineProxy.opensTunnel("127.0.0.1", free))
    }
}
