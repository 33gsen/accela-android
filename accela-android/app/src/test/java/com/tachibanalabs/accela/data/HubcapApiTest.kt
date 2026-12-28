package com.tachibanalabs.accela.data

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.Closeable
import java.io.File
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.nio.file.Files
import java.util.Collections
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Testes de contrato do [HubcapApi] contra um servidor HTTP local (JDK `HttpServer`), sem rede
 * externa: auth (Bearer + `?api_key=`), paginação de `/library`, mapeamento de erros
 * (401/403/404/429/500/JSON inválido), Cloudflare challenge, sessão UA/cookies, download
 * streaming com progresso, cancelamento e ausência de API key hardcoded.
 */
class HubcapApiTest {

    private data class Captured(
        val method: String,
        val path: String,
        val rawQuery: String?,
        val authorization: String?,
        val cookie: String?,
        val userAgent: String?,
        val accept: String?,
    ) {
        val query: Map<String, String>
            get() = rawQuery.orEmpty().split('&').filter { it.isNotEmpty() }.associate { part ->
                val idx = part.indexOf('=')
                val key = if (idx >= 0) part.substring(0, idx) else part
                val value = if (idx >= 0) part.substring(idx + 1) else ""
                URLDecoder.decode(key, "UTF-8") to URLDecoder.decode(value, "UTF-8")
            }
    }

    private class TestServer(private val handler: (HttpExchange, Captured) -> Unit) : Closeable {
        private val captured = Collections.synchronizedList(mutableListOf<Captured>())
        private val executor = Executors.newCachedThreadPool()
        private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)

        val baseUrl: String get() = "http://127.0.0.1:${server.address.port}/api/v1"
        val requests: List<Captured> get() = synchronized(captured) { captured.toList() }

        init {
            server.createContext("/") { exchange ->
                val req = Captured(
                    method = exchange.requestMethod,
                    path = exchange.requestURI.path,
                    rawQuery = exchange.requestURI.rawQuery,
                    authorization = exchange.requestHeaders.getFirst("Authorization"),
                    cookie = exchange.requestHeaders.getFirst("Cookie"),
                    userAgent = exchange.requestHeaders.getFirst("User-Agent"),
                    accept = exchange.requestHeaders.getFirst("Accept"),
                )
                captured += req
                try {
                    handler(exchange, req)
                } catch (t: Throwable) {
                    runCatching {
                        exchange.sendResponseHeaders(500, -1)
                        exchange.close()
                    }
                }
            }
            server.executor = executor
            server.start()
        }

        override fun close() {
            runCatching { server.stop(0) }
            executor.shutdownNow()
        }
    }

    private val servers = mutableListOf<TestServer>()
    private var tempDir: File? = null

    @After
    fun tearDown() {
        servers.forEach { runCatching { it.close() } }
        servers.clear()
        tempDir?.deleteRecursively()
        tempDir = null
    }

    private fun start(handler: (HttpExchange, Captured) -> Unit): TestServer {
        val s = TestServer(handler)
        servers += s
        return s
    }

    private fun newTempDir(): File = Files.createTempDirectory("accela-hubcap-test").toFile().also { tempDir = it }

    private fun HttpExchange.respond(
        code: Int,
        body: String,
        contentType: String = "application/json",
        headers: Map<String, String> = emptyMap(),
    ) {
        headers.forEach { (k, v) -> responseHeaders.add(k, v) }
        responseHeaders.add("Content-Type", contentType)
        val bytes = body.toByteArray(Charsets.UTF_8)
        sendResponseHeaders(code, bytes.size.toLong())
        responseBody.use { it.write(bytes) }
    }

    private fun HttpExchange.respondBytes(
        code: Int,
        bytes: ByteArray,
        contentType: String,
        headers: Map<String, String> = emptyMap(),
    ) {
        headers.forEach { (k, v) -> responseHeaders.add(k, v) }
        responseHeaders.add("Content-Type", contentType)
        sendResponseHeaders(code, bytes.size.toLong())
        responseBody.use { it.write(bytes) }
    }

    private fun api(
        srv: TestServer,
        apiKeyProvider: () -> String? = { null },
        sessionProvider: () -> HubcapSession? = { null },
        userAgent: String? = DEFAULT_HUBCAP_USER_AGENT,
    ): HubcapApi = HubcapApi(
        client = OkHttpClient.Builder().connectTimeout(2, TimeUnit.SECONDS).readTimeout(5, TimeUnit.SECONDS).build(),
        baseUrl = srv.baseUrl,
        userAgent = userAgent,
        sessionProvider = sessionProvider,
        apiKeyProvider = apiKeyProvider,
        healthTimeoutSeconds = 3,
        requestTimeoutSeconds = 5,
        downloadReadTimeoutSeconds = 5,
    )

    // ---- health -------------------------------------------------------------------------------

    @Test
    fun `health parses healthy response without auth`() = runBlocking {
        val srv = start { ex, _ -> ex.respond(200, """{"status":"healthy","version":"1.4.0","timestamp":123}""") }
        val info = api(srv).health()
        assertTrue(info.healthy)
        assertEquals("healthy", info.status)
        assertEquals("1.4.0", info.version)
        val req = srv.requests.single()
        assertEquals("GET", req.method)
        assertEquals("/api/v1/health", req.path)
        assertNull("health não deve enviar Authorization", req.authorization)
    }

    @Test
    fun `health unhealthy status does not throw`() = runBlocking {
        val srv = start { ex, _ -> ex.respond(200, """{"status":"unhealthy"}""") }
        val info = api(srv).health()
        assertFalse(info.healthy)
        assertEquals("unhealthy", info.status)
    }

    @Test
    fun `health detects Cloudflare challenge`() = runBlocking {
        val srv = start { ex, _ ->
            ex.respond(
                403,
                "<!DOCTYPE html><html><head><title>Just a moment...</title></head><body>challenge-platform</body></html>",
                contentType = "text/html; charset=UTF-8",
                headers = mapOf("cf-mitigated" to "challenge", "cf-ray" to "abc123-MAN", "Server" to "cloudflare"),
            )
        }
        try {
            api(srv).health()
            fail("esperava CloudflareChallenge")
        } catch (e: HubcapException.CloudflareChallenge) {
            assertTrue(e.isCloudflareChallenge)
            assertEquals("abc123-MAN", e.cfRay)
            assertTrue(e.userMessage.contains("Cloudflare"))
        }
    }

    // ---- user stats ---------------------------------------------------------------------------

    @Test
    fun `userStats sends Bearer header and api_key query and parses fields`() = runBlocking {
        val srv = start { ex, _ ->
            ex.respond(
                200,
                """
                {"username":"lain_iwakura","daily_usage":"12","daily_limit":100,
                 "api_key_usage_count":1234,"api_key_expires_at":"2027-12-16T00:00:00Z",
                 "can_make_requests":true}
                """.trimIndent(),
            )
        }
        val stats = api(srv).userStats("sk-secret-key-123")
        assertEquals("lain_iwakura", stats.username)
        assertEquals(12, stats.dailyUsage)
        assertEquals(100, stats.dailyLimit)
        assertEquals(1234, stats.apiKeyUsageCount)
        assertEquals("2027-12-16T00:00:00Z", stats.apiKeyExpiresAt)
        assertTrue(stats.canMakeRequests)
        assertFalse(stats.expiresNever)

        val req = srv.requests.single()
        assertEquals("/api/v1/user/stats", req.path)
        assertEquals("Bearer sk-secret-key-123", req.authorization)
        assertEquals("sk-secret-key-123", req.query["api_key"])
    }

    @Test
    fun `userStats tolerates missing fields and defaults`() = runBlocking {
        val srv = start { ex, _ -> ex.respond(200, """{"username":"someone"}""") }
        val stats = api(srv).userStats("k")
        assertEquals("someone", stats.username)
        assertEquals(0, stats.dailyUsage)
        assertEquals(0, stats.dailyLimit)
        assertEquals(100, stats.dailyLimitOrDefault)
        assertTrue(stats.canMakeRequests)
        assertTrue(stats.expiresNever)
    }

    @Test
    fun `apiKeyProvider is used when apiKey is omitted`() = runBlocking {
        val srv = start { ex, _ -> ex.respond(200, """{"username":"u"}""") }
        val stats = api(srv, apiKeyProvider = { "provider-key" }).userStats()
        assertEquals("u", stats.username)
        assertEquals("Bearer provider-key", srv.requests.single().authorization)
    }

    @Test
    fun `missing api key fails fast without touching the network`() = runBlocking {
        val srv = start { ex, _ -> ex.respond(200, "{}") }
        try {
            api(srv).userStats()
            fail("esperava MissingApiKey")
        } catch (e: HubcapException.MissingApiKey) {
            assertEquals(HubcapErrorKind.MISSING_API_KEY, e.kind)
            assertTrue(e.userMessage.contains("API key"))
        }
        try {
            api(srv).searchGames("fear")
            fail("esperava MissingApiKey")
        } catch (_: HubcapException.MissingApiKey) {
            // ok
        }
        assertTrue("nenhuma requisição deveria ter sido feita: ${srv.requests}", srv.requests.isEmpty())
    }

    // ---- searchGames --------------------------------------------------------------------------

    @Test
    fun `searchGames paginates until total_count respecting limit offset and sort_by`() = runBlocking {
        val all = (1..5).map { i ->
            """{"game_id":${1000 + i},"game_name":"Game $i","manifest_size":${i * 1000}}"""
        }
        val srv = start { ex, req ->
            val offset = req.query["offset"]?.toIntOrNull() ?: 0
            val limit = req.query["limit"]?.toIntOrNull() ?: 100
            val slice = all.drop(offset).take(limit)
            ex.respond(200, """{"total_count":5,"games":[${slice.joinToString(",")}] }""")
        }
        val response = api(srv).searchGames("game", apiKey = "key", limit = 2)
        assertEquals(5, response.games.size)
        assertEquals(5, response.totalCount)
        assertEquals(5, response.rawCount)
        assertEquals(3, response.pagesFetched)
        assertEquals((1..5).map { "Game $it" }, response.games.map { it.name })
        assertEquals(3, srv.requests.size)
        assertEquals(listOf("0", "2", "4"), srv.requests.map { it.query["offset"] })
        srv.requests.forEach { req ->
            assertEquals("/api/v1/library", req.path)
            assertEquals("game", req.query["search"])
            assertEquals("2", req.query["limit"])
            assertEquals("name", req.query["sort_by"])
            assertEquals("Bearer key", req.authorization)
        }
    }

    @Test
    fun `searchGames stops when page is shorter than limit or empty`() = runBlocking {
        val srv = start { ex, _ ->
            ex.respond(200, """{"games":[{"game_id":1,"game_name":"Only One"}]}""")
        }
        val response = api(srv).searchGames("only", apiKey = "key")
        assertEquals(1, response.games.size)
        assertEquals(1, response.pagesFetched)
        assertEquals(1, response.totalCount)

        val emptySrv = start { ex, _ -> ex.respond(200, """{"games":[],"total_count":0}""") }
        val empty = api(emptySrv).searchGames("nothing", apiKey = "key")
        assertEquals(0, empty.games.size)
        assertEquals(1, empty.pagesFetched)
    }

    @Test
    fun `searchGames accepts results key and raw list responses`() = runBlocking {
        val resultsSrv = start { ex, _ ->
            ex.respond(200, """{"results":[{"appid":1,"name":"A"}]}""")
        }
        assertEquals(listOf("A"), api(resultsSrv).searchGames("a", apiKey = "key").games.map { it.name })

        val listSrv = start { ex, _ -> ex.respond(200, """[{"appid":2,"name":"B"}]""") }
        assertEquals(listOf("B"), api(listSrv).searchGames("b", apiKey = "key").games.map { it.name })
    }

    // ---- erros HTTP ---------------------------------------------------------------------------

    @Test
    fun `http errors map to typed exceptions`() = runBlocking {
        data class Case(val status: Int, val body: String, val contentType: String, val headers: Map<String, String>, val check: (HubcapException) -> Unit)

        val cases = listOf(
            Case(401, """{"detail":"Invalid API key"}""", "application/json", emptyMap()) { e ->
                assertTrue(e is HubcapException.Unauthorized)
                assertEquals(HubcapErrorKind.UNAUTHORIZED, e.kind)
                assertEquals(401, e.httpStatus)
                assertTrue(e.userMessage.contains("API key inválida"))
                assertTrue(e.detail.orEmpty().contains("Invalid API key"))
            },
            Case(403, """{"detail":"Account blocked"}""", "application/json", mapOf("Server" to "cloudflare", "cf-ray" to "x")) { e ->
                // 403 JSON (mesmo vindo de Cloudflare) NÃO é challenge
                assertTrue("esperava Forbidden, veio $e", e is HubcapException.Forbidden)
                assertEquals(HubcapErrorKind.FORBIDDEN, e.kind)
                assertEquals(403, e.httpStatus)
                assertTrue(e.userMessage.contains("Acesso negado"))
            },
            Case(404, """{"detail":"Not found"}""", "application/json", emptyMap()) { e ->
                assertTrue(e is HubcapException.NotFound)
                assertEquals(404, e.httpStatus)
                assertTrue(e.userMessage.contains("não encontrado"))
            },
            Case(429, """{"detail":"daily limit"}""", "application/json", mapOf("Retry-After" to "120")) { e ->
                assertTrue(e is HubcapException.RateLimited)
                assertEquals(120L, (e as HubcapException.RateLimited).retryAfterSeconds)
                assertTrue(e.userMessage.contains("Limite diário"))
            },
            Case(500, """{"detail":"boom"}""", "application/json", emptyMap()) { e ->
                assertTrue(e is HubcapException.ServerError)
                assertEquals(500, e.httpStatus)
                assertTrue(e.userMessage.contains("Erro no servidor"))
            },
            Case(502, "<html>bad gateway</html>", "text/html", emptyMap()) { e ->
                assertTrue(e is HubcapException.ServerError)
                assertEquals(502, e.httpStatus)
                assertNull("HTML não deve virar detail", e.detail)
            },
        )
        for (case in cases) {
            val srv = start { ex, _ -> ex.respond(case.status, case.body, case.contentType, case.headers) }
            try {
                api(srv).userStats("sk-test-12345")
                fail("esperava exceção para ${case.status}")
            } catch (e: HubcapException) {
                case.check(e)
                assertFalse("detalhe não pode conter a key", e.technical.contains("sk-test-12345"))
            } finally {
                srv.close()
            }
        }
    }

    @Test
    fun `cloudflare challenge is detected from header, html markers and status`() = runBlocking {
        // 1) header cf-mitigated + html "Just a moment..."
        val srv1 = start { ex, _ ->
            ex.respond(
                403,
                "<!DOCTYPE html><html><head><title>Just a moment...</title></head><body>Enable JavaScript and cookies to continue</body></html>",
                contentType = "text/html; charset=UTF-8",
                headers = mapOf("cf-mitigated" to "challenge", "cf-ray" to "ray-1-MAN", "Server" to "cloudflare"),
            )
        }
        try {
            api(srv1).searchGames("fear", apiKey = "key")
            fail("esperava CloudflareChallenge")
        } catch (e: HubcapException.CloudflareChallenge) {
            assertEquals(HubcapErrorKind.CLOUDFLARE_CHALLENGE, e.kind)
            assertEquals(403, e.httpStatus)
            assertEquals("ray-1-MAN", e.cfRay)
            assertTrue(e.userMessage.contains("Cloudflare"))
            assertFalse(e.userMessage.contains("API key inválida"))
        }

        // 2) sem header cf-mitigated: HTML "Just a moment..." + Server: cloudflare + 503
        val srv2 = start { ex, _ ->
            ex.respond(
                503,
                "<html><title>Just a moment...</title><body>challenge-platform</body></html>",
                contentType = "text/html",
                headers = mapOf("Server" to "cloudflare"),
            )
        }
        try {
            api(srv2).searchGames("fear", apiKey = "key")
            fail("esperava CloudflareChallenge (503)")
        } catch (e: HubcapException.CloudflareChallenge) {
            assertEquals(503, e.httpStatus)
        }
    }

    @Test
    fun `invalid json and unexpected html map to InvalidResponse`() = runBlocking {
        val invalidSrv = start { ex, _ -> ex.respond(200, "not-json-at-all") }
        try {
            api(invalidSrv).searchGames("fear", apiKey = "key")
            fail("esperava InvalidResponse")
        } catch (e: HubcapException.InvalidResponse) {
            assertEquals(HubcapErrorKind.INVALID_RESPONSE, e.kind)
        }

        val htmlSrv = start { ex, _ ->
            ex.respond(200, "<html><body>manutenção</body></html>", contentType = "text/html")
        }
        try {
            api(htmlSrv).searchGames("fear", apiKey = "key")
            fail("esperava InvalidResponse (html 200)")
        } catch (e: HubcapException.InvalidResponse) {
            assertEquals(HubcapErrorKind.INVALID_RESPONSE, e.kind)
        }

        val blankSrv = start { ex, _ -> ex.respond(200, "   ") }
        try {
            api(blankSrv).searchGames("fear", apiKey = "key")
            fail("esperava InvalidResponse (vazio)")
        } catch (_: HubcapException.InvalidResponse) {
            // ok
        }
    }

    @Test
    fun `network failure maps to Network`() = runBlocking {
        // Porta fechada: sobe e derruba o servidor para obter connection refused.
        val srv = start { ex, _ -> ex.respond(200, "{}") }
        val api = api(srv)
        srv.close()
        try {
            api.userStats("key")
            fail("esperava Network")
        } catch (e: HubcapException.Network) {
            assertEquals(HubcapErrorKind.NETWORK, e.kind)
            assertTrue(e.userMessage.contains("conexão"))
        }
    }

    // ---- sessão / UA / cookies -----------------------------------------------------------------

    @Test
    fun `session injects custom user agent and cookie header`() = runBlocking {
        val srv = start { ex, _ -> ex.respond(200, """{"username":"u"}""") }
        val api = api(
            srv,
            sessionProvider = { HubcapSession(userAgent = "Mozilla/5.0 WebView", cookieHeader = "cf_clearance=abc; session=1") },
        )
        api.userStats("key")
        val req = srv.requests.single()
        assertEquals("Mozilla/5.0 WebView", req.userAgent)
        assertEquals("cf_clearance=abc; session=1", req.cookie)
    }

    @Test
    fun `default user agent is sent when no session is provided`() = runBlocking {
        val srv = start { ex, _ -> ex.respond(200, """{"status":"healthy"}""") }
        api(srv).health()
        assertEquals(DEFAULT_HUBCAP_USER_AGENT, srv.requests.single().userAgent)
    }

    // ---- downloadManifest ---------------------------------------------------------------------

    @Test
    fun `downloadManifest streams bytes to file and reports monotonic progress`() = runBlocking {
        val payload = ByteArray(220_000) { (it % 251).toByte() }
        val srv = start { ex, req ->
            assertEquals("/api/v1/manifest/1002300", req.path)
            assertEquals("Bearer key", req.authorization)
            ex.respondBytes(200, payload, "application/zip")
        }
        val dest = File(newTempDir(), "nested/accela_fetch_1002300.zip")
        val progress = Collections.synchronizedList(mutableListOf<DownloadProgress>())
        val file = api(srv).downloadManifest("1002300", dest, onProgress = { progress += it }, apiKey = "key")

        assertEquals(dest.absolutePath, file.absolutePath)
        assertTrue(file.isFile)
        assertArrayEquals(payload, file.readBytes())
        assertTrue("progresso deveria ter múltiplas amostras: ${progress.size}", progress.size >= 2)
        assertTrue(progress.zipWithNext().all { (a, b) -> b.bytesDone >= a.bytesDone })
        assertEquals(payload.size.toLong(), progress.last().bytesDone)
        assertEquals(1f, progress.last().fraction)
        assertFalse("arquivo .part deve ser removido", File(dest.parentFile, "${dest.name}.part").exists())
    }

    @Test
    fun `downloadManifest maps 404 and keeps previous destination intact`() = runBlocking {
        val srv = start { ex, _ -> ex.respond(404, """{"detail":"manifest not found"}""") }
        val dir = newTempDir()
        val dest = File(dir, "accela_fetch_9.zip")
        dest.writeText("previous-content")
        try {
            api(srv).downloadManifest("9", dest, apiKey = "key")
            fail("esperava NotFound")
        } catch (e: HubcapException.NotFound) {
            assertEquals(404, e.httpStatus)
            assertTrue(e.userMessage.contains("não encontrado"))
        }
        assertEquals("previous-content", dest.readText())
        assertFalse(File(dir, "accela_fetch_9.zip.part").exists())
    }

    @Test
    fun `downloadManifest detects Cloudflare html with 200 and does not write file`() = runBlocking {
        val srv = start { ex, _ ->
            ex.respond(
                200,
                "<!DOCTYPE html><html><title>Just a moment...</title><body>challenge-platform</body></html>",
                contentType = "text/html; charset=UTF-8",
                headers = mapOf("cf-mitigated" to "challenge", "cf-ray" to "r-MAN"),
            )
        }
        val dir = newTempDir()
        val dest = File(dir, "accela_fetch_1.zip")
        try {
            api(srv).downloadManifest("1", dest, apiKey = "key")
            fail("esperava CloudflareChallenge")
        } catch (e: HubcapException.CloudflareChallenge) {
            assertEquals("r-MAN", e.cfRay)
        }
        assertFalse(dest.exists())
        assertFalse(File(dir, "accela_fetch_1.zip.part").exists())
    }

    @Test
    fun `downloadManifest validates appId against path traversal`() = runBlocking {
        val srv = start { ex, _ -> ex.respond(200, "zip", contentType = "application/zip") }
        try {
            api(srv).downloadManifest("../evil", File(newTempDir(), "x.zip"))
            fail("esperava NotFound/AppID inválido")
        } catch (e: HubcapException.NotFound) {
            assertTrue(e.detail.orEmpty().contains("AppID inválido"))
        }
        assertTrue(srv.requests.isEmpty())
    }

    // ---- cancelamento -------------------------------------------------------------------------

    @Test
    fun `cancelling the coroutine cancels an in-flight request without hanging`() = runBlocking {
        val srv = start { ex, _ ->
            Thread.sleep(3_000)
            runCatching { ex.respond(200, """{"games":[]}""") }
        }
        val api = api(srv)
        val started = System.currentTimeMillis()
        val job = launch(Dispatchers.Default) {
            try {
                api.searchGames("slow", apiKey = "key")
            } catch (_: CancellationException) {
                // esperado
            }
        }
        delay(200)
        job.cancelAndJoin()
        val elapsed = System.currentTimeMillis() - started
        assertTrue("cancelamento deveria ser rápido (foi ${elapsed}ms)", elapsed < 2_000)
    }

    @Test
    fun `download cancellation removes partial file`() = runBlocking {
        val srv = start { ex, _ ->
            ex.responseHeaders.add("Content-Type", "application/zip")
            ex.sendResponseHeaders(200, 10_000_000)
            val chunk = ByteArray(8192) { 1 }
            runCatching {
                repeat(200) {
                    ex.responseBody.write(chunk)
                    ex.responseBody.flush()
                    Thread.sleep(20)
                }
            }
            runCatching { ex.close() }
        }
        val dir = newTempDir()
        val dest = File(dir, "partial.zip")
        val api = api(srv)
        val job = launch(Dispatchers.Default) {
            try {
                api.downloadManifest("1", dest, onProgress = { }, apiKey = "key")
            } catch (_: CancellationException) {
                // esperado
            }
        }
        delay(250)
        job.cancelAndJoin()
        delay(100)
        assertFalse("destino não deve existir após cancelamento", dest.exists())
        assertFalse("part não deve sobrar após cancelamento", File(dir, "partial.zip.part").exists())
    }

    @Test
    fun `baseUrl is configurable and rejects invalid values`() {
        try {
            HubcapApi(baseUrl = "ftp://example.com")
            fail("esperava IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
            // ok
        }
        val api = HubcapApi(baseUrl = "http://127.0.0.1:1/api/v1/")
        assertNotNull(api)
    }

    @Test
    fun `health timeout maps to Network with isTimeout`() = runBlocking {
        val srv = start { ex, _ ->
            Thread.sleep(2_000)
            runCatching { ex.respond(200, """{"status":"healthy"}""") }
        }
        val api = HubcapApi(
            client = OkHttpClient.Builder().build(),
            baseUrl = srv.baseUrl,
            healthTimeoutSeconds = 1,
            requestTimeoutSeconds = 1,
        )
        try {
            api.health()
            fail("esperava timeout")
        } catch (e: HubcapException.Network) {
            assertTrue("esperava isTimeout=true (${e.technical})", e.isTimeout)
            assertTrue(e.userMessage.contains("Tempo esgotado"))
        }
    }
}
