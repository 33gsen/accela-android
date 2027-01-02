package com.tachibanalabs.accela.data.community

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import java.time.Instant

/** Answer of the lookup by AppID, plus the chip IDs seen in its reports (name → ID). */
data class GameLookup(val game: CommunityGame, val socIds: Map<String, String> = emptyMap())

/** Answer of the lookup of many AppIDs: AppID → EmuReady's ID, and the chip IDs seen along the way. */
data class BatchLookup(
    val games: Map<String, String>,
    val socIds: Map<String, String>,
    /** AppIDs answered with the same title on another system. */
    val elsewhere: List<String> = emptyList(),
)

data class ReportsPage(val reports: List<CommunityReport>, val nextCursor: String?)

/**
 * EmuReady's tRPC + SuperJSON wire format (pure, JVM-tested).
 *
 * Requests are `{"json": …}`; answers are `{"result":{"data":{"json": …, "meta": …}}}`. Parsing is
 * tolerant: an entry missing what identifies it is skipped, an unknown field is ignored.
 */
object EmuReadyCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun wrap(input: JsonObject): String = buildJsonObject { put("json", input) }.toString()

    /** The payload inside the envelope. Throws [CommunityException] for error envelopes and garbage. */
    fun unwrap(body: String): JsonElement {
        val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: throw malformed()
        root["error"]?.takeIf { it !is JsonNull }?.let { error ->
            val message = error.obj()?.get("json").obj()?.text("message") ?: "EmuReady error"
            throw CommunityException(CommunityFailure.UNAVAILABLE, message.take(200))
        }
        val data = root["result"].obj()?.get("data").obj() ?: throw malformed()
        // SuperJSON wraps the value in "json"; a plain transformer would put it right in "data".
        return data["json"] ?: data
    }

    fun devices(payload: JsonElement): List<DeviceCandidate> =
        payload.obj()?.get("devices").items().mapNotNull { d ->
            DeviceCandidate(
                id = d.text("id") ?: return@mapNotNull null,
                model = d.text("modelName") ?: return@mapNotNull null,
                brand = d.text("brandName").orEmpty(),
                soc = d.text("socName"),
            )
        }

    fun lookup(payload: JsonElement, steamAppId: String): GameLookup {
        val results = payload.obj()?.get("results") as? JsonArray ?: throw malformed()
        val hit = results.items().firstOrNull { it.text("steamAppId") == steamAppId }
        val game = hit?.get("game").obj()
        val gameId = game?.text("id") ?: return GameLookup(CommunityGame(steamAppId))
        val listings = game["listings"].items()
        val reports = listings.mapNotNull(::report)
        return GameLookup(
            game = CommunityGame(
                steamAppId = steamAppId,
                gameId = gameId,
                total = maxOf(game["_count"].obj()?.int("listings") ?: 0, reports.size),
                reports = reports,
            ),
            socIds = listings.mapNotNull { it.soc() }.toMap(),
        )
    }

    /** Only Windows games: the same title on a console says nothing about the PC version. */
    fun batch(payload: JsonElement): BatchLookup {
        val results = payload.obj()?.get("results") as? JsonArray ?: throw malformed()
        val games = LinkedHashMap<String, String>()
        val socs = HashMap<String, String>()
        val elsewhere = ArrayList<String>()
        results.items().forEach { result ->
            val game = result["game"].obj() ?: return@forEach
            game["listings"].items().forEach { l -> l.soc()?.let { (name, id) -> socs[name] = id } }
            if (game["system"].obj()?.text("key") != WINDOWS) {
                result.text("steamAppId")?.let(elsewhere::add)
                return@forEach
            }
            games[result.text("steamAppId") ?: return@forEach] = game.text("id") ?: return@forEach
        }
        return BatchLookup(games, socs, elsewhere)
    }

    private fun JsonObject.soc(): Pair<String, String>? {
        val soc = this["device"].obj()?.get("soc").obj() ?: return null
        return (soc.text("name") ?: return null) to (soc.text("id") ?: return null)
    }

    fun page(payload: JsonElement): ReportsPage {
        val root = payload.obj() ?: throw malformed()
        val items = root["items"] as? JsonArray ?: throw malformed()
        return ReportsPage(items.items().mapNotNull(::report), root.text("nextCursor"))
    }

    /** Null when no approved report matches. */
    fun verdict(payload: JsonElement, gameId: String): CommunityVerdict? {
        val v = payload.obj()?.get("verdicts").items().firstOrNull { it.text("gameId") == gameId } ?: return null
        val scope = when (v.text("scope")) {
            "device" -> VerdictScope.DEVICE
            "soc" -> VerdictScope.SOC
            "all" -> VerdictScope.ALL
            else -> return null
        }
        return CommunityVerdict(
            scope = scope,
            rank = v.int("rank") ?: return null,
            reportCount = v.int("reportCount")?.takeIf { it > 0 } ?: return null,
            latestAtMs = v.time("latestReportAt"),
            bestRunner = v["bestEmulator"].obj()?.text("name"),
        )
    }

    /** The runner's configuration as EmuReady writes it (a JSON document inside a string). */
    fun config(payload: JsonElement): String =
        payload.obj()?.text("content")?.trim()?.takeIf { it.isNotEmpty() } ?: throw malformed()

    private fun report(l: JsonObject): CommunityReport? {
        val performance = l["performance"].obj()
        return CommunityReport(
            id = l.text("id") ?: return null,
            device = l["device"].obj()?.text("modelName") ?: return null,
            brand = l["device"].obj()?.get("brand").obj()?.text("name"),
            deviceId = l.text("deviceId") ?: l["device"].obj()?.text("id"),
            soc = l["device"].obj()?.get("soc").obj()?.text("name"),
            runner = l["emulator"].obj()?.text("name") ?: return null,
            rank = performance?.int("rank"),
            label = performance?.text("label").orEmpty(),
            notes = l.text("notes").orEmpty().take(MAX_NOTES),
            // The lookup and the paged list spell the counters differently.
            upVotes = l.int("upvoteCount") ?: l.int("upVotes") ?: 0,
            downVotes = l.int("downvoteCount") ?: l.int("downVotes") ?: 0,
            createdAtMs = l.time("createdAt"),
            fields = l["customFieldValues"].items().mapNotNull(::field),
        )
    }

    private fun field(f: JsonObject): CommunityField? {
        val definition = f["customFieldDefinition"].obj() ?: return null
        val label = definition.text("label") ?: return null
        val value = (f["value"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return CommunityField(name = definition.text("name") ?: label, label = label, value = value.take(MAX_VALUE))
    }

    private fun malformed() = CommunityException(CommunityFailure.UNAVAILABLE, "Unexpected answer from EmuReady")

    private fun JsonElement?.obj(): JsonObject? = this as? JsonObject
    private fun JsonElement?.items(): List<JsonObject> = (this as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()
    private fun JsonObject.text(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

    private fun JsonObject.int(key: String): Int? =
        (this[key] as? JsonPrimitive)?.takeIf { it.booleanOrNull == null }?.doubleOrNull?.toInt()

    private fun JsonObject.time(key: String): Long? =
        text(key)?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }

    private const val WINDOWS = "microsoft_windows"
    private const val MAX_NOTES = 4_000
    private const val MAX_VALUE = 1_000
}
