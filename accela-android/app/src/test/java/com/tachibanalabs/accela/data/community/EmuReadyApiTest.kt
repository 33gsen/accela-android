package com.tachibanalabs.accela.data.community

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.util.Collections

/** What actually leaves the device, against a local server. */
class EmuReadyApiTest {
    private class Seen(val method: String, val procedure: String, val input: String, val headers: Map<String, List<String>>)

    private val seen: MutableList<Seen> = Collections.synchronizedList(mutableListOf<Seen>())
    private var answer: Triple<Int, String, Map<String, String>> = Triple(200, "", emptyMap())
    /** Answers by what was asked; [answer] when null. */
    private var answerTo: ((String, String) -> String)? = null
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { x ->
            val body = x.requestBody.readBytes().decodeToString()
            val query = x.requestURI.rawQuery?.removePrefix("input=")?.let { URLDecoder.decode(it, "UTF-8") }
            seen += Seen(x.requestMethod, x.requestURI.path.substringAfterLast('/'), query ?: body, x.requestHeaders.toMap())
            answer.third.forEach { (k, v) -> x.responseHeaders.add(k, v) }
            val bytes = (answerTo?.invoke(seen.last().procedure, seen.last().input) ?: answer.second).toByteArray()
            x.sendResponseHeaders(answer.first, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            x.responseBody.use { it.write(bytes) }
        }
        start()
    }
    private val api = EmuReadyApi("1.2.3", "http://127.0.0.1:${server.address.port}/api/mobile/trpc")

    @After
    fun tearDown() = server.stop(0)

    private fun answers(body: String, code: Int = 200, headers: Map<String, String> = emptyMap()) {
        answer = Triple(code, body, headers)
    }

    private fun assertSent(method: String, procedure: String, json: String) {
        val request = seen.last()
        assertEquals(method, request.method)
        assertEquals(procedure, request.procedure)
        assertEquals(Json.parseToJsonElement(json), Json.parseToJsonElement(request.input))
    }

    private fun failure(block: suspend () -> Unit): CommunityException =
        runBlocking { runCatching { block() }.exceptionOrNull() } as CommunityException

    @Test
    fun `a game answered with its console version is asked about again among a few`(): Unit = runBlocking {
        answerTo = { procedure, input ->
            val asked = Regex("\"(\\d+)\"").findAll(input).map { it.groupValues[1] }.toList()
            val payload = if (procedure == "games.verdicts") {
                """{"verdicts":[{"gameId":"pc-7","scope":"all","rank":1,"reportCount":3}]}"""
            } else {
                val system = if (asked.size > 10) "nintendo_switch" else "microsoft_windows"
                """{"results":[{"steamAppId":"7","game":{"id":"${if (asked.size > 10) "switch-7" else "pc-7"}","system":{"key":"$system"},"listings":[]}}]}"""
            }
            """{"result":{"data":{"json":$payload}}}"""
        }
        assertEquals(mapOf("7" to 1), api.ratings((1..40).map { "$it" }, null, null).mapValues { it.value.rank })
        assertEquals(listOf("games.batchBySteamAppIds", "games.batchBySteamAppIds", "games.verdicts"), seen.map { it.procedure })
    }

    @Test
    fun `each question sends only what it needs`(): Unit = runBlocking {
        answers(fixture("device-s25"))
        assertEquals(true to listOf(S25_DEVICE), api.recognize("samsung", "SM-S936B"))
        assertSent("GET", "devices.recognize", """{"json":{"manufacturer":"samsung","model":"SM-S936B"}}""")

        answers(fixture("lookup"))
        assertEquals(GAME_ID, api.lookup("367520").game.gameId)
        assertSent("POST", "games.batchBySteamAppIds", """{"json":{"steamAppIds":["367520"],"maxListingsPerGame":50,"showNsfw":true}}""")

        answers(fixture("verdict"))
        assertEquals(VerdictScope.DEVICE, api.verdict(GAME_ID, S25_ID, null)?.scope)
        assertSent("POST", "games.verdicts", """{"json":{"gameIds":["$GAME_ID"],"kind":"handheld","deviceId":"$S25_ID"}}""")

        answers(fixture("page"))
        assertEquals(3, api.reports(GAME_ID, "c 1").reports.size)
        assertSent("GET", "listings.byGamePaged", """{"json":{"gameId":"$GAME_ID","limit":50,"cursor":"c 1"}}""")

        answers(fixture("config"))
        assertTrue(api.gameNativeConfig("r1").contains("dxwrapper"))
        assertSent("GET", "listings.getEmulatorConfig", """{"json":{"listingId":"r1","emulatorType":"gamenative","packageName":"app.gamenative"}}""")

        seen.forEach { request ->
            assertEquals(listOf("ACCELA-Android/1.2.3"), request.headers["User-agent"])
            val names = request.headers.keys.map { it.lowercase() }
            assertFalse(names.toString(), names.any { it == "cookie" || it == "authorization" || it.startsWith("x-") })
        }
    }

    @Test
    fun `an AppID EmuReady refuses is a game without reports`() = runBlocking {
        answers("""{"error":{"json":{"message":"bad"}}}""", code = 400)
        assertEquals(CommunityGame("9999999999"), api.lookup("9999999999").game)
        assertTrue(failure { api.gameNativeConfig("r") }.rejected)
    }

    @Test
    fun `failures say what kind they are`() {
        answers("", code = 429, headers = mapOf("Retry-After" to "90"))
        failure { api.lookup("1") }.let {
            assertEquals(CommunityFailure.LIMITED, it.failure)
            assertEquals(90_000L, it.retryAfterMs)
        }
        answers("", code = 429, headers = mapOf("Retry-After" to "Wed, 21 Oct 2026 07:28:00 GMT"))
        assertNull(failure { api.lookup("1") }.retryAfterMs)
        answers("oops", code = 503)
        assertEquals(CommunityFailure.UNAVAILABLE, failure { api.lookup("1") }.failure)
        answers("<html>captive portal</html>")
        assertEquals(CommunityFailure.UNAVAILABLE, failure { api.lookup("1") }.failure)
        server.stop(0)
        assertEquals(CommunityFailure.OFFLINE, failure { api.lookup("1") }.failure)
    }
}
