package com.tachibanalabs.accela.bridge

import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.InetAddress

class EngineDnsTest {
    private fun servers(vararg phone: String) =
        EngineDns.resolvConf(phone.map { InetAddress.getByName(it) }).lines().filter { it.startsWith("nameserver") }.map { it.substringAfter(' ') }

    @Test
    fun `the phone's DNS is there for networks that block public servers`() {
        assertEquals(listOf("8.8.8.8", "192.168.0.1", "1.1.1.1"), servers("192.168.0.1", "192.168.0.2"))
    }

    @Test
    fun `without a usable one the public servers stay`() {
        val public = listOf("8.8.8.8", "1.1.1.1", "9.9.9.9")
        assertEquals(public, servers())
        assertEquals("nothing new", public, servers("8.8.8.8", "1.1.1.1"))
        assertEquals("only valid with an interface name", public, servers("fe80::1"))
    }

    @Test
    fun `IPv4 comes first and IPv6 still works alone`() {
        assertEquals("10.0.0.1", servers("2001:db8::1", "10.0.0.1")[1])
        assertEquals("2001:db8:0:0:0:0:0:1", servers("2001:db8::1")[1])
    }
}
