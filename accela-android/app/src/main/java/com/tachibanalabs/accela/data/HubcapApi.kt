package com.tachibanalabs.accela.data

import com.tachibanalabs.accela.network.AccelaHttp
import com.tachibanalabs.accela.network.SiteRoute
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Cliente da API do Hubcap (`https://hubcapmanifest.com/api/v1`) — OkHttp + kotlinx.serialization.
 *
 * Espelha `core/morrenus_api.py` do ACCELA desktop:
 *  - `GET /health` (sem auth) → [HealthInfo]
 *  - `GET /user/stats?api_key=...` (Bearer + query) → [HubcapStats]
 *  - `GET /library?search=&limit=100&offset=&sort_by=name` paginado → [HubcapSearchResponse]
 *  - `GET /manifest/{app_id}` streaming → arquivo zip ([downloadManifest])
 *
 * Erros são sempre [HubcapException] tipada: 401/403/404/429/5xx, Cloudflare challenge, JSON
 * inválido, rede/timeout e cancelamento. A API key nunca é embutida nem logada; [apiKeyProvider]
 * permite ligar o cliente ao [SettingsStore], e [sessionProvider] injeta User-Agent + cookies
 * (`cf_clearance`) capturados do WebView de verificação.
 *
 * @param route outro caminho até o site, para redes que o bloqueiam; null = só o normal.
 * @param client cliente base (pool/dispatcher compartilhados); timeouts derivados por uso.
 * @param baseUrl URL base configurável (testes usam um servidor local).
 * @param userAgent User-Agent padrão; sobrescrito pelo `userAgent` de [HubcapSession], se houver.
 * @param sessionProvider sessão dinâmica (UA + Cookie) consultada a cada chamada.
 * @param apiKeyProvider API key padrão quando os métodos são chamados sem `apiKey`.
 */
class HubcapApi(
    client: OkHttpClient = AccelaHttp.client,
    baseUrl: String = HUBCAP_BASE_URL,
    private val userAgent: String? = DEFAULT_HUBCAP_USER_AGENT,
    private val sessionProvider: () -> HubcapSession? = { null },
    private val apiKeyProvider: () -> String? = { null },
    healthTimeoutSeconds: Long = 5L,
    requestTimeoutSeconds: Long = 15L,
    downloadReadTimeoutSeconds: Long = 60L,
    private val route: SiteRoute? = null,
) {
    private val base: HttpUrl = normalizeBaseUrl(baseUrl)

    /** The usual way and the other one, for what never got to the site. */
    private inner class Ways(usual: OkHttpClient) {
        val usual: OkHttpClient = if (route == null) usual else usual.newBuilder()
            .addNetworkInterceptor { chain ->
                // Connected, with nothing sent yet.
                chain.request().tag(Try::class.java)?.reached()
                chain.proceed(chain.request())
            }.build()
        val hidden: OkHttpClient by lazy { route!!.over(this.usual) }
    }

    /** One of the two ways being tried. Only the one that gets to the site first asks it: it is never asked twice. */
    private class Try(private val there: AtomicReference<Try?>) {
        fun reached() {
            if (!there.compareAndSet(null, this) && there.get() !== this) throw IOException("the other way got there first")
        }

        val isThere: Boolean get() = there.get() === this
        fun leave() = there.compareAndSet(this, null)
    }

    /** How one way ended. [settled] = the site answered, good or bad, and that is the answer. */
    private class Ending<T>(val answer: Result<T>, val settled: Boolean)

    /**
     * Sends [request] the usual way. The other one only comes in when that one fails before getting to the site,
     * or is taking too long to, and then goes beside it: a slow connection keeps all the time it always had.
     */
    private suspend fun <T> send(ways: Ways, request: Request, by: suspend (OkHttpClient, Request) -> T): T {
        if (route == null) return by(ways.usual, request)
        val there = AtomicReference<Try?>(null)
        val hiddenFirst = route.first

        suspend fun go(hidden: Boolean): Ending<T> {
            val mine = Try(there)
            return try {
                val answer = by(if (hidden) ways.hidden else ways.usual, request.newBuilder().tag(Try::class.java, mine).build())
                route.worked(hidden)
                Ending(Result.success(answer), settled = true)
            } catch (e: HubcapException) {
                // The site wants to check who is there: the usual way may not be asked that.
                if (hidden && hiddenFirst && e is HubcapException.CloudflareChallenge) mine.leave()
                if (mine.isThere) route.worked(hidden)
                Ending(Result.failure(e), settled = mine.isThere)
            }
        }

        suspend fun goHidden(): Ending<T>? {
            if (!route.ready()) return null
            val one = go(hidden = true)
            val e = one.answer.exceptionOrNull()
            if (one.settled || e !is HubcapException.Network || e.isTimeout || there.get() != null) return one
            // Refused at once: the site may have changed its key or address since.
            route.forget()
            return if (route.ready()) go(hidden = true) else one
        }

        return coroutineScope {
            val usual = async(start = CoroutineStart.LAZY) { go(hidden = false) }
            val hidden = async(start = CoroutineStart.LAZY) { goHidden() }
            val (one, other) = if (hiddenFirst) hidden to usual else usual to hidden
            one.start()
            var end = withTimeoutOrNull(if (route.expected) SHORT_START_MS else HEAD_START_MS) { one.await() }
            if (end == null && there.get() != null) end = one.await()
            if (end?.settled != true) {
                other.start()
                end = select {
                    one.onAwait { it }
                    other.onAwait { it }
                }
                if (end?.settled != true) end = listOf(one.await(), other.await()).firstOrNull { it?.settled == true }
            }
            if (end == null) {
                // Neither got there. What the usual way said is what describes the connection.
                end = hidden.await()?.takeIf { it.answer.exceptionOrNull() is HubcapException.CloudflareChallenge } ?: usual.await()
            }
            coroutineContext.cancelChildren()
            end.answer.getOrThrow()
        }
    }

    private val healthClient = Ways(
        client.newBuilder().callTimeout(healthTimeoutSeconds, TimeUnit.SECONDS).build(),
    )

    private val jsonClient = Ways(
        client.newBuilder().callTimeout(requestTimeoutSeconds, TimeUnit.SECONDS).build(),
    )

    /**
     * Download do zip: sem `callTimeout` total (manifests grandes), com `readTimeout` próprio.
     * O cancelamento da corrotina cancela a chamada OkHttp e apaga o `.part`.
     */
    private val downloadClient = Ways(
        client.newBuilder()
            .callTimeout(0, TimeUnit.SECONDS)
            .readTimeout(downloadReadTimeoutSeconds, TimeUnit.SECONDS)
            .build(),
    )

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    // ---- Endpoints públicos -------------------------------------------------------------------

    /** `GET /health` (sem auth). Retorna [HealthInfo] mesmo quando `status != "healthy"`; lança em erro/CF. */
    suspend fun health(): HealthInfo {
        val request = buildRequest(urlFor("health"), apiKey = null, acceptJson = false)
        val element = executeJson(request, healthClient)
        val obj = element as? JsonObject
            ?: throw HubcapException.InvalidResponse("Health não retornou um objeto JSON")
        val statusRaw = obj.stringOrNull("status")?.trim()
        val ok = obj.boolOrNull("ok") == true
        val healthyField = obj.boolOrNull("healthy")
        val healthy = when {
            statusRaw != null -> statusRaw.equals("healthy", true) || statusRaw.equals("ok", true)
            healthyField != null -> healthyField
            else -> ok
        }
        val status = statusRaw ?: if (healthy) "healthy" else "unknown"
        val version = obj.stringOrNull("version") ?: obj.stringOrNull("api_version")
        return HealthInfo(status = status, healthy = healthy, version = version, raw = obj)
    }

    /**
     * `GET /user/stats` — envia `Authorization: Bearer <key>` e `?api_key=<key>` (legado, como no
     * desktop). A key NUNCA aparece em exceções/logs.
     */
    suspend fun userStats(apiKey: String? = null): HubcapStats {
        val key = resolveApiKey(apiKey)
        val url = urlFor("user/stats", listOf("api_key" to key))
        val element = executeJson(buildRequest(url, key), jsonClient)
        val obj = element as? JsonObject
            ?: throw HubcapException.InvalidResponse("Stats não retornou um objeto JSON")
        return parseStats(obj)
    }

    /**
     * Busca paginada em `GET /library?search=<query>&limit=100&offset=<n>&sort_by=name`.
     * Retorna os itens brutos (parse tolerante); filtros/ordenação/dedupe ficam em [HubcapFilters].
     */
    suspend fun searchGames(
        query: String,
        apiKey: String? = null,
        limit: Int = HUBCAP_SEARCH_PAGE_SIZE,
        maxPages: Int = DEFAULT_MAX_SEARCH_PAGES,
    ): HubcapSearchResponse {
        val key = resolveApiKey(apiKey)
        val pageLimit = limit.coerceIn(1, HUBCAP_SEARCH_PAGE_SIZE)
        val pagesCap = maxPages.coerceAtLeast(1)

        val all = ArrayList<HubcapGame>()
        var totalCount: Int? = null
        var offset = 0
        var pages = 0

        while (pages < pagesCap) {
            val url = urlFor(
                "library",
                listOf(
                    "search" to query,
                    "limit" to pageLimit.toString(),
                    "offset" to offset.toString(),
                    "sort_by" to "name",
                ),
            )
            val element = executeJson(buildRequest(url, key), jsonClient)
            pages++

            val rawPage = extractPageGames(element)
            val parsedPage = rawPage.map { HubcapFilters.parseGame(it) }
            all += parsedPage

            if (totalCount == null) totalCount = extractTotalCount(element)

            if (rawPage.isEmpty()) break
            offset += rawPage.size
            val knownTotal = totalCount
            if (knownTotal != null && offset >= knownTotal) break
            if (rawPage.size < pageLimit) break
        }

        val collected = all.size
        val total = totalCount ?: collected
        return HubcapSearchResponse(
            games = all,
            totalCount = total,
            rawCount = collected,
            pagesFetched = pages,
        )
    }

    /**
     * Baixa `GET /manifest/{app_id}` em streaming para [destFile] (escrita atômica via `.part`),
     * reportando [DownloadProgress]. Em falha/cancelamento o `.part` é removido e um [destFile]
     * anterior é preservado; em sucesso, [destFile] é substituído.
     *
     * @param onProgress chamado em thread de IO (a UI deve apenas atualizar estado/StateFlow).
     */
    suspend fun downloadManifest(
        appId: String,
        destFile: File,
        onProgress: (DownloadProgress) -> Unit = {},
        apiKey: String? = null,
    ): File {
        val cleanAppId = appId.trim()
        if (cleanAppId.isEmpty() || cleanAppId.any { it == '/' || it == '\\' || it == '\n' || it == '\r' }) {
            throw HubcapException.NotFound("AppID inválido: '$cleanAppId'")
        }
        val key = resolveApiKey(apiKey)
        val url = urlFor("manifest/$cleanAppId")
        val request = buildRequest(url, key, acceptJson = false)
            .newBuilder()
            .header("Accept", "application/zip, application/octet-stream, */*")
            .build()

        val target = destFile.absoluteFile
        val parent = target.parentFile

        // `enqueue` + `suspendCancellableCoroutine`: cancelar a corrotina cancela a Call OkHttp
        // na hora (o `call.execute()` bloqueado só seria interrompido no fim da resposta).
        return send(downloadClient, request) { http, asked -> suspendCancellableCoroutine { cont ->
            // Two ways may be trying at once: each has its own file.
            val part = File(parent, if (http === downloadClient.usual) "${target.name}.part" else "${target.name}.2.part")
            val call = http.newCall(asked)
            cont.invokeOnCancellation {
                runCatching { call.cancel() }
                runCatching { part.delete() }
            }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    part.delete()
                    if (!cont.isActive) return // cancelada: a corrotina já está retomando com CancellationException
                    // `callTimeout`/`readTimeout` cancelam a Call internamente; mapeamos por exceção
                    // (InterruptedIOException "timeout" → Network(isTimeout=true)).
                    cont.resumeWithException(mapIoException(e))
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        response.use { resp ->
                            ensureDownloadSuccess(resp, key)
                            parent?.mkdirs()
                            part.delete()

                            val total: Long? = resp.body.contentLength().takeIf { it > 0L }
                            var done = 0L
                            var lastEmitNanos = System.nanoTime()
                            val buffer = ByteArray(64 * 1024)
                            var cancelled = false

                            onProgress(DownloadProgress(bytesDone = 0L, bytesTotal = total, fraction = 0f))

                            resp.body.byteStream().use { input ->
                                part.outputStream().use { output ->
                                    while (true) {
                                        if (!cont.isActive) {
                                            cancelled = true
                                            break
                                        }
                                        val read = input.read(buffer)
                                        if (read == -1) break
                                        output.write(buffer, 0, read)
                                        done += read
                                        val now = System.nanoTime()
                                        if (now - lastEmitNanos >= PROGRESS_EMIT_INTERVAL_NANOS) {
                                            lastEmitNanos = now
                                            if (cont.isActive) onProgress(progressOf(done, total))
                                        }
                                    }
                                    output.flush()
                                }
                            }

                            if (cancelled || !cont.isActive) {
                                part.delete()
                                return
                            }

                            onProgress(DownloadProgress(bytesDone = done, bytesTotal = total, fraction = 1f))

                            // Move atômico (mesmo diretório); fallback copy para FS que não suportam rename.
                            if (target.exists()) target.delete()
                            if (!part.renameTo(target)) {
                                part.copyTo(target, overwrite = true)
                                part.delete()
                            }
                            if (cont.isActive) cont.resume(target) else target.delete()
                        }
                    } catch (e: HubcapException) {
                        part.delete()
                        if (cont.isActive) cont.resumeWithException(e)
                    } catch (e: IOException) {
                        part.delete()
                        if (cont.isActive) {
                            val mapped = if (call.isCanceled()) HubcapException.Cancelled(e) else mapIoException(e)
                            cont.resumeWithException(mapped)
                        }
                    } catch (t: Throwable) {
                        part.delete()
                        if (cont.isActive) {
                            cont.resumeWithException(if (t is HubcapException) t else HubcapException.Unknown(t))
                        }
                    }
                }
            })
        } }
    }

    // ---- Request/URL --------------------------------------------------------------------------

    private fun urlFor(path: String, query: List<Pair<String, String>> = emptyList()): HttpUrl {
        val builder = base.newBuilder()
        path.trim('/').split('/').filter { it.isNotEmpty() }.forEach { builder.addPathSegment(it) }
        query.forEach { (name, value) -> builder.addQueryParameter(name, value) }
        return builder.build()
    }

    private fun buildRequest(url: HttpUrl, apiKey: String?, acceptJson: Boolean = true): Request {
        val session = runCatching { sessionProvider() }.getOrNull()
        val builder = Request.Builder().url(url).get()
        val ua = session?.userAgent?.takeIf { it.isNotBlank() }
            ?: userAgent?.takeIf { it.isNotBlank() }
        if (ua != null) builder.header("User-Agent", ua)
        session?.cookieHeader?.takeIf { it.isNotBlank() }?.let { builder.header("Cookie", it) }
        if (acceptJson) builder.header("Accept", "application/json")
        if (apiKey != null) builder.header("Authorization", "Bearer $apiKey")
        return builder.build()
    }

    private fun resolveApiKey(apiKey: String?): String {
        val key = normalizeApiKey(apiKey ?: runCatching { apiKeyProvider() }.getOrNull())
        if (key.isEmpty()) throw HubcapException.MissingApiKey()
        return key
    }

    // ---- Execução JSON ------------------------------------------------------------------------

    private suspend fun executeJson(request: Request, ways: Ways): JsonElement = send(ways, request, ::executeJson)

    private suspend fun executeJson(client: OkHttpClient, request: Request): JsonElement =
        suspendCancellableCoroutine { cont ->
            val call = client.newCall(request)
            cont.invokeOnCancellation { runCatching { call.cancel() } }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (!cont.isActive) return
                    // `callTimeout`/`readTimeout` cancelam a Call internamente; mapeamos por exceção.
                    cont.resumeWithException(mapIoException(e))
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        response.use { resp ->
                            val bodyText = resp.body.string()
                            ensureJsonSuccess(resp, bodyText)
                            val element = parseJson(bodyText)
                            if (cont.isActive) cont.resume(element)
                        }
                    } catch (e: HubcapException) {
                        if (cont.isActive) cont.resumeWithException(e)
                    } catch (e: IOException) {
                        if (cont.isActive) {
                            val mapped = if (call.isCanceled()) HubcapException.Cancelled(e) else mapIoException(e)
                            cont.resumeWithException(mapped)
                        }
                    } catch (t: Throwable) {
                        if (cont.isActive) {
                            cont.resumeWithException(if (t is HubcapException) t else HubcapException.Unknown(t))
                        }
                    }
                }
            })
        }

    private fun ensureJsonSuccess(response: Response, bodyText: String) {
        if (isCloudflareChallenge(response, bodyText)) {
            throw HubcapException.CloudflareChallenge(
                status = response.code,
                cfRay = response.header("cf-ray"),
                bodySnippet = bodyText.take(200).takeIf { it.isNotBlank() },
            )
        }
        if (response.isSuccessful) {
            val contentType = response.header("Content-Type").orEmpty().lowercase(Locale.ROOT)
            val trimmed = bodyText.trimStart()
            if ("text/html" in contentType || trimmed.startsWith("<!doctype html", ignoreCase = true) || trimmed.startsWith("<html", ignoreCase = true)) {
                throw HubcapException.InvalidResponse("HTML inesperado em vez de JSON (HTTP ${response.code})")
            }
            if (bodyText.isBlank()) {
                throw HubcapException.InvalidResponse("Resposta vazia do servidor (HTTP ${response.code})")
            }
            return
        }
        throw mapHttpError(response, bodyText)
    }

    private fun parseJson(bodyText: String): JsonElement {
        val trimmed = bodyText.trim()
        if (trimmed.isEmpty()) throw HubcapException.InvalidResponse("Resposta vazia do servidor")
        val element = try {
            json.parseToJsonElement(trimmed)
        } catch (e: Exception) {
            throw HubcapException.InvalidResponse(
                detail = "JSON inválido: ${e.message?.take(120) ?: e::class.java.simpleName}",
                cause = e,
            )
        }
        // `isLenient` aceita texto solto ("not-json") como JsonPrimitive; o contrato exige objeto/lista.
        if (element !is JsonObject && element !is JsonArray) {
            throw HubcapException.InvalidResponse(
                detail = "JSON inesperado (esperava objeto ou lista, veio ${element::class.java.simpleName})",
            )
        }
        return element
    }

    private fun extractPageGames(element: JsonElement): List<JsonObject> {
        return when (element) {
            is JsonArray -> element.filterIsInstance<JsonObject>()
            is JsonObject -> {
                val direct = firstArray(element, PAGE_LIST_KEYS)
                if (direct != null) {
                    direct.filterIsInstance<JsonObject>()
                } else {
                    // Algumas variações embrulham em "data"/"payload"/"library" (objeto).
                    val nested = PAGE_WRAPPER_KEYS.firstNotNullOfOrNull { key ->
                        (element[key] as? JsonObject)?.let { firstArray(it, PAGE_LIST_KEYS) }
                    }
                    nested?.filterIsInstance<JsonObject>() ?: emptyList()
                }
            }
            else -> emptyList()
        }
    }

    private fun firstArray(obj: JsonObject, keys: List<String>): JsonArray? {
        for (key in keys) {
            val value = obj[key]
            if (value is JsonArray) return value
        }
        return null
    }

    private fun extractTotalCount(element: JsonElement): Int? {
        val obj = when (element) {
            is JsonObject -> element
            is JsonArray -> null
            else -> null
        } ?: return null
        val containers = listOfNotNull(obj, (obj["data"] as? JsonObject), (obj["meta"] as? JsonObject), (obj["pagination"] as? JsonObject))
        for (container in containers) {
            for (key in TOTAL_COUNT_KEYS) {
                val raw = container[key] ?: continue
                val parsed = when (raw) {
                    is JsonNull -> null
                    is JsonPrimitive -> raw.content.trim().toLongOrNull()
                    else -> null
                }
                if (parsed != null && parsed >= 0L) return parsed.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            }
        }
        return null
    }

    private fun parseStats(obj: JsonObject): HubcapStats {
        val username = obj.stringOrNull("username")
            ?: obj.stringOrNull("user")
            ?: (obj["user"] as? JsonObject)?.stringOrNull("username")
        val dailyUsage = parseIntTolerant(obj["daily_usage"] ?: obj["dailyUsage"] ?: obj["usage"]) ?: 0
        val dailyLimit = parseIntTolerant(obj["daily_limit"] ?: obj["dailyLimit"] ?: obj["limit"]) ?: 0
        val usageCount = parseIntTolerant(
            obj["api_key_usage_count"] ?: obj["apiKeyUsageCount"] ?: obj["total_calls"] ?: obj["total_requests"],
        ) ?: 0
        val expiresAt = (obj.stringOrNull("api_key_expires_at")
            ?: obj.stringOrNull("apiKeyExpiresAt")
            ?: obj.stringOrNull("expires_at"))
            ?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
        val canMake: Boolean = when (val raw = obj["can_make_requests"] ?: obj["canMakeRequests"]) {
            null, is JsonNull -> true
            is JsonPrimitive -> raw.booleanOrNull
                ?: when (raw.content.trim().lowercase(Locale.ROOT)) {
                    "true", "1", "yes" -> true
                    "false", "0", "no" -> false
                    else -> true
                }
            else -> true
        }
        return HubcapStats(
            username = username?.trim()?.takeIf { it.isNotEmpty() },
            dailyUsage = dailyUsage,
            dailyLimit = dailyLimit,
            apiKeyUsageCount = usageCount,
            apiKeyExpiresAt = expiresAt,
            canMakeRequests = canMake,
            raw = obj,
        )
    }

    private fun parseIntTolerant(element: JsonElement?): Int? {
        val value = when (element) {
            null, is JsonNull -> return null
            is JsonPrimitive -> element.content.trim()
            else -> return null
        }
        return value.toLongOrNull()?.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong())?.toInt()
            ?: value.toDoubleOrNull()?.toInt()
    }

    // ---- Erros --------------------------------------------------------------------------------

    private fun ensureDownloadSuccess(response: Response, apiKey: String) {
        val contentType = response.header("Content-Type").orEmpty().lowercase(Locale.ROOT)
        val snippet: String? = if (!response.isSuccessful || "text/html" in contentType || "application/xhtml" in contentType) {
            runCatching { response.peekBody(PEEK_LIMIT).string() }.getOrNull()
        } else {
            null
        }
        if (snippet != null && isCloudflareChallenge(response, snippet)) {
            throw HubcapException.CloudflareChallenge(
                status = response.code,
                cfRay = response.header("cf-ray"),
                bodySnippet = snippet.take(200),
            )
        }
        if (!response.isSuccessful) {
            val body = snippet ?: runCatching { response.peekBody(PEEK_LIMIT).string() }.getOrNull().orEmpty()
            throw mapHttpError(response, body)
        }
        if (snippet != null) {
            // HTTP 200 com HTML: não é um zip. Pode ser challenge sem header ou página de erro.
            throw HubcapException.InvalidResponse(
                "O servidor retornou HTML em vez do manifest zip (HTTP ${response.code})",
            )
        }
    }

    private fun mapHttpError(response: Response, bodyText: String): HubcapException {
        val code = response.code
        val detail = extractErrorDetail(bodyText)?.let { sanitizeDetail(it) }
        return when (code) {
            401 -> HubcapException.Unauthorized(detail)
            403 -> HubcapException.Forbidden(detail)
            404 -> HubcapException.NotFound(detail)
            429 -> HubcapException.RateLimited(
                retryAfterSeconds = parseRetryAfter(response.header("Retry-After")),
                detail = detail,
            )
            in 500..599 -> HubcapException.ServerError(status = code, detail = detail)
            else -> HubcapException.HttpError(status = code, detail = detail)
        }
    }

    /** Extrai `detail`/`error`/`message` de respostas JSON; ignora HTML/páginas de erro. */
    private fun extractErrorDetail(bodyText: String): String? {
        val trimmed = bodyText.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("<")) return null
        runCatching {
            val element = json.parseToJsonElement(trimmed)
            val obj = element as? JsonObject ?: return@runCatching null
            obj.stringOrNull("detail")?.takeIf { it.isNotBlank() }?.let { return sanitizeDetail(it) }
            obj.stringOrNull("message")?.takeIf { it.isNotBlank() }?.let { return sanitizeDetail(it) }
            val error = obj["error"]
            when (error) {
                is JsonPrimitive -> error.content.takeIf { it.isNotBlank() }?.let { return sanitizeDetail(it) }
                is JsonObject -> {
                    error.stringOrNull("message")?.let { return sanitizeDetail(it) }
                    error.stringOrNull("detail")?.let { return sanitizeDetail(it) }
                }
                else -> Unit
            }
            null
        }.getOrNull()?.let { return it }
        // Texto curto e não-HTML (ex.: "Not Found") — evita despejar corpos binários/HTML.
        return trimmed.take(200).takeIf { it.isNotBlank() && !it.contains("<html", ignoreCase = true) }
    }

    private fun sanitizeDetail(text: String): String {
        // A key não está disponível aqui em todos os caminhos; o chamador não a inclui em detalhes
        // de servidor, mas removemos padrões de Bearer/query por segurança.
        return text
            .replace(Regex("""(?i)bearer\s+[A-Za-z0-9._\-]+"""), "Bearer ***")
            .replace(Regex("""(?i)(api_key=)[^&\s]+"""), "$1***")
            .take(300)
    }

    private fun parseRetryAfter(raw: String?): Long? {
        val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return value.toLongOrNull()?.takeIf { it >= 0L }
    }

    private fun mapIoException(e: IOException): HubcapException {
        if (e is InterruptedIOException) {
            val timeout = e is SocketTimeoutException || e.message?.contains("timeout", ignoreCase = true) == true
            if (timeout) return HubcapException.Network(e, isTimeout = true)
        }
        return HubcapException.Network(e, isTimeout = false)
    }

    /**
     * Detecta Cloudflare challenge sem confundir com 403 de API key:
     *  - header `cf-mitigated: challenge` (qualquer status);
     *  - HTML de challenge ("Just a moment…", `cf-chl`, `challenge-platform`, "Attention Required",
     *    "Checking your browser") com server/ray Cloudflare ou content-type HTML;
     *  - 403/429/503 HTML servido por Cloudflare.
     * Respostas JSON de erro (ex.: `{"detail": "..."}`) NÃO são classificadas como challenge.
     */
    internal fun isCloudflareChallenge(response: Response, bodyText: String?): Boolean {
        val mitigated = response.header("cf-mitigated")?.lowercase(Locale.ROOT).orEmpty()
        if ("challenge" in mitigated) return true

        val contentType = response.header("Content-Type")?.lowercase(Locale.ROOT).orEmpty()
        val server = response.header("Server")?.lowercase(Locale.ROOT).orEmpty()
        val hasCloudflare = "cloudflare" in server || response.header("cf-ray") != null
        val bodyLower = bodyText?.lowercase(Locale.ROOT).orEmpty()
        val trimmedStart = bodyLower.trimStart()

        val looksHtml = "text/html" in contentType ||
            "application/xhtml" in contentType ||
            trimmedStart.startsWith("<!doctype html") ||
            trimmedStart.startsWith("<html")

        val challengeMarker = CF_CHALLENGE_MARKERS.any { it in bodyLower }
        if (challengeMarker && (looksHtml || hasCloudflare)) return true

        if (hasCloudflare && looksHtml && response.code in CF_HTML_STATUSES) return true
        return false
    }

    private fun progressOf(done: Long, total: Long?): DownloadProgress {
        val fraction = if (total != null && total > 0L) {
            (done.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f)
        } else {
            null
        }
        return DownloadProgress(bytesDone = done, bytesTotal = total, fraction = fraction)
    }

    companion object {
        const val DEFAULT_MAX_SEARCH_PAGES: Int = 50
        /** A network that swallows the connection must not use up the whole wait. */

        /** How long one way is alone before the other one goes beside it; less where the usual one is known not to work. */
        private const val HEAD_START_MS = 4_000L
        private const val SHORT_START_MS = 1_000L
        const val PEEK_LIMIT: Long = 8 * 1024
        private const val PROGRESS_EMIT_INTERVAL_NANOS: Long = 80_000_000L // ~12 updates/s

        private val PAGE_LIST_KEYS = listOf("games", "results", "items", "library", "entries")
        private val PAGE_WRAPPER_KEYS = listOf("data", "payload", "response")
        private val TOTAL_COUNT_KEYS = listOf("total_count", "totalCount", "total", "count")

        private val CF_CHALLENGE_MARKERS = listOf(
            "just a moment",
            "cf-chl",
            "challenge-platform",
            "cf_chl_opt",
            "checking your browser",
            "attention required! | cloudflare",
            "enable javascript and cookies to continue",
            "verify you are human",
        )
        private val CF_HTML_STATUSES = setOf(403, 429, 503)

        internal fun normalizeBaseUrl(baseUrl: String): HttpUrl {
            val trimmed = baseUrl.trim().trimEnd('/')
            require(trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
                "baseUrl inválida: '$baseUrl' (use http:// ou https://)"
            }
            return trimmed.toHttpUrl()
        }
    }
}

// ---- Helpers JSON privados do arquivo ----------------------------------------------------------

private fun JsonObject.stringOrNull(key: String): String? {
    val value = this[key] ?: return null
    if (value is JsonNull || value !is JsonPrimitive) return null
    return value.content
}

private fun JsonObject.boolOrNull(key: String): Boolean? {
    val value = this[key] ?: return null
    if (value is JsonNull || value !is JsonPrimitive) return null
    return value.booleanOrNull
}
