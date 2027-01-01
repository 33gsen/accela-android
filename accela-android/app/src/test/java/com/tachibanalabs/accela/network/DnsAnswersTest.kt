package com.tachibanalabs.accela.network

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

/** What public resolvers answer about a site, in both ways they write it. */
class DnsAnswersTest {
    private val key = byteArrayOf(0, 3, 1, 2, 3)

    private fun answer(type: Int, vararg data: String) =
        """{"Status":0,"Answer":[${data.joinToString { """{"name":"site.com","type":$type,"TTL":300,"data":"$it"}""" }}]}"""

    private fun HiddenSite.numbers() = addresses.map { it.hostAddress }

    @Test
    fun `the written form`() {
        val site = DnsAnswers.service(answer(65, "1 . alpn=h3,h2 ipv4hint=104.21.2.22,172.67.128.153 ech=AAMBAgM= ipv6hint=2606:4700::1"))!!
        assertEquals(listOf("104.21.2.22", "172.67.128.153"), site.numbers())
        assertArrayEquals(key, site.key)
    }

    @Test
    fun `the record as it travels`() {
        // priority 1, root name, alpn=h2, ipv4hint=1.2.3.4, ech
        val site = DnsAnswers.service(answer(65, "\\\\# 27 00 01 00 00 01 00 03 02 68 32 00 04 00 04 01 02 03 04 00 05 00 05 00 03 01 02 03"))!!
        assertEquals(listOf("1.2.3.4"), site.numbers())
        assertArrayEquals(key, site.key)
    }

    @Test
    fun `a site without a key still has its address`() {
        val site = DnsAnswers.service(answer(65, "1 . alpn=h2 ipv4hint=1.2.3.4"))!!
        assertNull(site.key)
        assertEquals(listOf("1.2.3.4"), DnsAnswers.addresses(answer(1, "1.2.3.4")).map { it.hostAddress })
    }

    @Test
    fun `nothing useful is nothing, never an error`() {
        for (text in listOf("", "<html>", "{}", answer(65, "\\\\# 4 00 01"), answer(65, "1 ."), answer(65, "\\\\# 9 zz"), """{"Answer":"x"}""")) assertNull(text, DnsAnswers.service(text))
        assertTrue("a name would have to be looked up", DnsAnswers.addresses(answer(1, "evil.example", "1.2.3", "1.2.3.999")).isEmpty())
    }

    @Test
    fun `the usual way always gets its turn back`() {
        var now = 1_000_000_000_000L
        val memory = object : HiddenRoute.Memory { override var hiddenSinceMs = 0L }
        val minute = 60_000L
        fun opened() = HiddenRoute("hub.invalid", memory) { now }

        val route = opened()
        assertFalse(route.first || route.expected)
        route.worked(hidden = true)
        assertTrue(route.first)
        now += 20 * minute
        route.worked(hidden = true)
        now += 11 * minute
        assertFalse("half an hour later, even in use all along", route.first)
        assertTrue(route.expected)

        route.worked(hidden = true)
        val again = opened()
        assertFalse("when the app is opened again", again.first)
        assertTrue(again.expected)
        again.worked(hidden = false)
        assertFalse(again.expected)
        assertFalse(opened().expected)
    }
}
