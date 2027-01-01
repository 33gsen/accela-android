package com.tachibanalabs.accela.data

import com.sun.net.httpserver.HttpServer
import com.tachibanalabs.accela.network.SiteRoute
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.UnknownHostException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import okhttp3.Dns
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Getting to Hubcap when the network doesn't let people: which way is tried, and when. */
class HubcapRouteTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val hits = AtomicInteger()
    private var status = 200

    /** The next one is asked to prove it is a person. */
    private var challenge = false
    private var body = """{"status":"healthy"}"""
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = Executors.newCachedThreadPool()
        createContext("/") { x ->
            hits.incrementAndGet()
            if (challenge) {
                challenge = false
                x.responseHeaders.add("cf-mitigated", "challenge")
                x.sendResponseHeaders(403, -1)
                return@createContext
            }
            val bytes = body.toByteArray()
            x.sendResponseHeaders(status, bytes.size.toLong())
            x.responseBody.use { it.write(bytes) }
        }
        start()
    }

    private fun dns(found: () -> Boolean) = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> =
            if (found()) listOf(InetAddress.getByName("127.0.0.1")) else throw UnknownHostException(hostname)
    }

    /** The provider's DNS doesn't know the site. */
    private var blocked = true

    /** …or takes this long to say anything. */
    private var slowMs = 0L
    private var usualTries = 0
    private val usual = OkHttpClient.Builder().dns(dns { usualTries++; Thread.sleep(slowMs); !blocked }).build()

    private inner class Route : SiteRoute {
        var available = true
        /** The key it has is no longer the site's. */
        var old = false
        var tries = 0
        override var first = false
        override val expected get() = first
        override suspend fun ready() = available
        override fun over(base: OkHttpClient) = base.newBuilder().dns(dns { tries++; !old }).build()
        /** …and asking again doesn't help. */
        var stuck = false
        override fun forget() { if (!stuck) old = false }
        override fun worked(hidden: Boolean) { first = hidden }
    }

    private val route = Route()
    private val api = HubcapApi(client = usual, baseUrl = "http://hub.invalid:${server.address.port}/api/v1", apiKeyProvider = { "not-a-real-key-0000" }, route = route)

    @After
    fun stop() = server.stop(0)

    private fun health() = runBlocking { api.health().healthy }
    private fun failure(): HubcapException = runBlocking { runCatching { api.health() }.exceptionOrNull() as HubcapException }

    @Test
    fun `an open network never hears of the other way`() {
        blocked = false
        assertTrue(health())
        assertEquals(0, route.tries)
        assertFalse(route.first)
    }

    @Test
    fun `a blocked one goes the other way and remembers it`() {
        assertTrue(health())
        assertTrue(route.first)
        val before = usualTries
        assertTrue(health())
        assertEquals("no wait the second time", before, usualTries)
    }

    @Test
    fun `the zip comes the same way`() {
        body = "zip"
        val file = runBlocking { api.downloadManifest("10", File(tmp.root, "10.zip")) }
        assertEquals("zip", file.readText())
        assertEquals(1, hits.get())
    }

    @Test
    fun `a provider that says nothing doesn't hold people for long`() {
        slowMs = 9_000
        body = "zip"
        val file = File(tmp.root, "10.zip")
        val startedAt = System.nanoTime()
        runBlocking { api.downloadManifest("10", file) }
        assertTrue((System.nanoTime() - startedAt) / 1_000_000 < 7_000)
        assertEquals("zip", file.readText())
        assertEquals("nothing left behind", listOf("10.zip"), tmp.root.list()!!.toList())
        assertEquals(1, hits.get())
        assertTrue(route.first)
    }

    @Test
    fun `a slow connection keeps its time when the other way doesn't work`() {
        blocked = false
        slowMs = 6_000
        route.old = true
        route.stuck = true
        body = "zip"
        val file = runBlocking { api.downloadManifest("10", File(tmp.root, "10.zip")) }
        assertEquals("zip", file.readText())
        assertEquals("asked once", 1, hits.get())
        assertTrue(route.tries > 0)
        assertFalse(route.first)
    }

    @Test
    fun `asked who is there by the other way, the usual one goes`() {
        route.first = true
        blocked = false
        challenge = true
        assertTrue(health())
        assertFalse(route.first)
    }

    @Test
    fun `what the site answers is the answer`() {
        blocked = false
        status = 401
        body = """{"detail":"no"}"""
        assertTrue(failure() !is HubcapException.Network)
        assertEquals("asked once", 1, hits.get())
        assertEquals(0, route.tries)
    }

    @Test
    fun `an old key is asked for again`() {
        route.old = true
        assertTrue(health())
        assertTrue(route.first)
    }

    @Test
    fun `when the other way stops working the usual one is back`() {
        route.first = true
        route.available = false
        blocked = false
        assertTrue(health())
        assertFalse(route.first)
    }

    @Test
    fun `with no way at all the error is the usual one`() {
        route.available = false
        val e = failure()
        assertTrue(e is HubcapException.Network && e.cause is UnknownHostException)
        assertEquals(0, hits.get())
    }
}
