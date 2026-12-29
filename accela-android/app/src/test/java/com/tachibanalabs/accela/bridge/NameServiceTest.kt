package com.tachibanalabs.accela.bridge

import com.tachibanalabs.accela.bridge.NameService.Answer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder

class NameServiceTest {
    private val v4 = InetAddress.getByName("104.20.23.154")
    private val v6 = InetAddress.getByName("2606:4700:10::6814:179a")
    private var asked: String? = null

    private fun request(name: String, type: Int = 14, version: Int = 2, length: Int = name.length + 1): ByteArray =
        ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).putInt(version).putInt(type).putInt(length).array() +
            name.toByteArray(Charsets.ISO_8859_1) + 0

    private fun ask(request: ByteArray, answer: Answer = Answer.Found(listOf(v4))): ByteArray {
        asked = null
        val out = ByteArrayOutputStream()
        NameService.serve(ByteArrayInputStream(request), out) { asked = it; answer }
        return out.toByteArray()
    }

    private fun ints(reply: ByteArray) = ByteBuffer.wrap(reply).order(ByteOrder.LITTLE_ENDIAN).let { b -> List(6) { b.getInt() } }

    @Test
    fun `the answer is laid out the way glibc reads it`() {
        val reply = ask(request("api.steampowered.com"), Answer.Found(listOf(v6, v4)))
        assertEquals("api.steampowered.com", asked)
        assertEquals("version, found, count, address bytes, name bytes, error", listOf(2, 1, 2, 20, 21, 0), ints(reply))
        val expected = v6.address + v4.address + byteArrayOf(10, 2) + "api.steampowered.com".toByteArray() + 0
        assertArrayEquals(expected, reply.copyOfRange(24, reply.size))
    }

    @Test
    fun `without a network it says so, without an answer it stays quiet`() {
        assertEquals("no name, and nothing after the header", listOf(2, 0, 0, 0, 0, 1), ints(ask(request("a.b"), Answer.NotFound).also { assertEquals(24, it.size) }))
        assertEquals("the engine asks its own servers", 0, ask(request("a.b"), Answer.Unknown).size)
        assertEquals(0, ask(request("a.b"), Answer.Found(emptyList())).size)
    }

    @Test
    fun `anything else is left to the engine`() {
        // 13 asks for a shared table, 0 for a user, 4 is the old way to look up a host.
        for (type in listOf(0, 4, 13)) assertEquals(0, ask(request("hosts", type = type)).size)
        assertEquals(0, ask(request("a.b", version = 1)).size)
        for (length in listOf(0, 1, -1, 1025, Int.MAX_VALUE)) assertEquals(0, ask(request("a.b", length = length)).size)
        for (name in listOf("", "a b", "a..b", "a/b", "é.com")) {
            assertEquals(name, 0, ask(request(name)).size)
            assertEquals(null, asked)
        }
    }

    @Test
    fun `a filter that answers nowhere is not an answer`() {
        fun answer(online: Boolean, vararg address: String) = NameService.answer(online, address.map(InetAddress::getByName))
        assertEquals(Answer.Unknown, answer(true, "0.0.0.0", "::"))
        assertEquals(Answer.Unknown, answer(true, "127.0.0.1"))
        assertEquals(Answer.Unknown, answer(true))
        assertEquals(Answer.NotFound, answer(false))
        assertEquals(Answer.Found(listOf(v4)), answer(true, "0.0.0.0", "104.20.23.154"))
        assertEquals("a local server counts", Answer.Found(listOf(InetAddress.getByName("192.168.0.5"))), answer(true, "192.168.0.5"))
    }
}
