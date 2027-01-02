package com.tachibanalabs.accela.data.community

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** The public, read-only questions ACCELA asks (a fake in tests). All throw [CommunityException]. */
interface CommunityApi {
    /** Devices for a manufacturer + model, and whether EmuReady is sure. */
    suspend fun recognize(manufacturer: String, model: String): Pair<Boolean, List<DeviceCandidate>>

    /** The game and up to 50 of its reports (with chip and settings, without dates). */
    suspend fun lookup(steamAppId: String): GameLookup

    /** Verdict for a device, else for its chip, else for every device. */
    suspend fun verdict(gameId: String, deviceId: String?, socId: String?): CommunityVerdict?

    /**
     * Verdicts for many games at once (at most [EmuReadyApi.BATCH] AppIDs), Windows games only. The chip goes
     * by name: its ID comes along with the games. A game without reports is not in the answer.
     */
    suspend fun ratings(steamAppIds: List<String>, deviceId: String?, soc: String?): Map<String, CommunityVerdict>

    /** Reports newest first (with dates, without chip and settings). */
    suspend fun reports(gameId: String, cursor: String?): ReportsPage

    /** GameNative configuration behind a report. EmuReady has none for the other Windows runners. */
    suspend fun gameNativeConfig(reportId: String): String
}

/**
 * EmuReady's public mobile API. No account, no key: the only things sent are the Steam AppID (or
 * EmuReady's own IDs) and this device's manufacturer and model. The User-Agent names ACCELA, as
 * EmuReady asks integrations to do.
 *
 * It has its own client: nothing from the Hubcap session (key, cookies) can reach it.
 */
class EmuReadyApi(
    versionName: String,
    private val baseUrl: String = BASE_URL,
    client: OkHttpClient = OkHttpClient(),
) : CommunityApi {
    private val userAgent = "ACCELA-Android/$versionName"
    private val http = client.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    override suspend fun recognize(manufacturer: String, model: String): Pair<Boolean, List<DeviceCandidate>> {
        val payload = get("devices.recognize", buildJsonObject {
            put("manufacturer", manufacturer.trim().take(100))
            put("model", model.trim().take(100))
        })
        val certain = (payload as? JsonObject)?.get("isCertain")?.toString() == "true"
        return certain to EmuReadyCodec.devices(payload)
    }

    override suspend fun lookup(steamAppId: String): GameLookup = try {
        val payload = post("games.batchBySteamAppIds", buildJsonObject {
            putJsonArray("steamAppIds") { add(steamAppId) }
            put("maxListingsPerGame", PAGE)
            // Otherwise an adult game that has reports would look like one without any.
            put("showNsfw", true)
        })
        EmuReadyCodec.lookup(payload, steamAppId)
    } catch (e: CommunityException) {
        // AppIDs outside EmuReady's range are refused, not "not found": same thing for us.
        if (e.rejected) GameLookup(CommunityGame(steamAppId)) else throw e
    }

    override suspend fun verdict(gameId: String, deviceId: String?, socId: String?): CommunityVerdict? {
        val payload = post("games.verdicts", buildJsonObject {
            putJsonArray("gameIds") { add(gameId) }
            put("kind", "handheld")
            if (deviceId != null) put("deviceId", deviceId)
            if (socId != null) put("socId", socId)
        })
        return EmuReadyCodec.verdict(payload, gameId)
    }

    override suspend fun ratings(steamAppIds: List<String>, deviceId: String?, soc: String?): Map<String, CommunityVerdict> {
        val all = batch(steamAppIds)
        // Asked about many at once, EmuReady may answer with the Switch or PlayStation version of a game
        // whose PC version it has too. Asked about a few, it finds the PC one.
        val found = all.elsewhere.takeIf { steamAppIds.size > FEW }.orEmpty().chunked(FEW).fold(all) { sum, few ->
            val again = batch(few)
            BatchLookup(sum.games + again.games, sum.socIds + again.socIds)
        }
        val socId = soc?.takeIf { deviceId == null }?.let(found.socIds::get)
        val here = verdicts(found.games, deviceId, socId)
        if (deviceId == null && socId == null) return here
        // Silent about this device isn't silent: someone may have played it on another one.
        return here + verdicts(found.games - here.keys, null, null)
    }

    private suspend fun batch(steamAppIds: List<String>): BatchLookup = EmuReadyCodec.batch(
        post("games.batchBySteamAppIds", buildJsonObject {
            putJsonArray("steamAppIds") { steamAppIds.forEach { add(it) } }
            put("maxListingsPerGame", 1)
            put("showNsfw", false)
        }),
    )

    private suspend fun verdicts(games: Map<String, String>, deviceId: String?, socId: String?): Map<String, CommunityVerdict> =
        games.entries.chunked(VERDICTS).flatMap { some ->
            val payload = post("games.verdicts", buildJsonObject {
                putJsonArray("gameIds") { some.forEach { add(it.value) } }
                put("kind", "handheld")
                if (deviceId != null) put("deviceId", deviceId)
                if (socId != null) put("socId", socId)
            })
            some.mapNotNull { (appId, gameId) -> EmuReadyCodec.verdict(payload, gameId)?.let { appId to it } }
        }.toMap()

    override suspend fun reports(gameId: String, cursor: String?): ReportsPage =
        EmuReadyCodec.page(
            get("listings.byGamePaged", buildJsonObject {
                put("gameId", gameId)
                put("limit", PAGE)
                if (cursor != null) put("cursor", cursor)
            }),
        )

    override suspend fun gameNativeConfig(reportId: String): String =
        EmuReadyCodec.config(
            get("listings.getEmulatorConfig", buildJsonObject {
                put("listingId", reportId)
                put("emulatorType", "gamenative")
                put("packageName", "app.gamenative")
            }),
        )

    private suspend fun get(procedure: String, input: JsonObject): JsonElement {
        val url = "$baseUrl/$procedure".toHttpUrl().newBuilder().addQueryParameter("input", EmuReadyCodec.wrap(input)).build()
        return call(Request.Builder().url(url).get())
    }

    private suspend fun post(procedure: String, input: JsonObject): JsonElement =
        call(Request.Builder().url("$baseUrl/$procedure").post(EmuReadyCodec.wrap(input).toRequestBody(JSON)))

    private suspend fun call(builder: Request.Builder): JsonElement {
        val request = builder.header("User-Agent", userAgent).header("Accept", "application/json").build()
        val body = suspendCancellableCoroutine { cont ->
            val call = http.newCall(request)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(CommunityException(CommunityFailure.OFFLINE, "Could not reach EmuReady", cause = e))
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = runCatching { response.use(::read) }
                    if (!cont.isActive) return
                    result.fold(
                        onSuccess = { cont.resume(it) },
                        onFailure = { t ->
                            cont.resumeWithException(
                                t as? CommunityException ?: CommunityException(CommunityFailure.OFFLINE, "Connection to EmuReady dropped", cause = t),
                            )
                        },
                    )
                }
            })
        }
        return EmuReadyCodec.unwrap(body)
    }

    private fun read(response: Response): String {
        when {
            response.code == 429 -> throw CommunityException(
                CommunityFailure.LIMITED,
                "EmuReady asked us to slow down",
                retryAfterMs = response.header("Retry-After")?.trim()?.toLongOrNull()?.takeIf { it > 0 }?.times(1_000L),
            )
            response.code == 400 -> throw CommunityException(CommunityFailure.UNAVAILABLE, "HTTP 400", rejected = true)
            !response.isSuccessful -> throw CommunityException(CommunityFailure.UNAVAILABLE, "HTTP ${response.code}")
        }
        val source = response.body.source()
        if (source.request(MAX_BODY + 1)) throw CommunityException(CommunityFailure.UNAVAILABLE, "Answer too large")
        return source.readUtf8()
    }

    companion object {
        /** With "www": the bare host redirects, and a redirected POST is not something to rely on. */
        const val BASE_URL = "https://www.emuready.com/api/mobile/trpc"
        const val SITE_URL = "https://www.emuready.com"
        const val PAGE = 50

        /** What EmuReady takes in one request. */
        const val BATCH = 100
        private const val VERDICTS = 50
        private const val FEW = 10
        private const val MAX_BODY = 6L * 1024 * 1024
        private val JSON = "application/json; charset=utf-8".toMediaType()

        fun gameUrl(gameId: String?): String = if (gameId == null) SITE_URL else "$SITE_URL/games/$gameId"
        fun reportUrl(reportId: String): String = "$SITE_URL/listings/$reportId"
    }
}
