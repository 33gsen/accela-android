package com.tachibanalabs.accela.data

import com.tachibanalabs.accela.data.SteamAppInfoCodec.positive
import com.tachibanalabs.accela.data.SteamAppInfoCodec.text
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.io.IOException

/** What the app knows about a finished job besides the engine's `DONE` payload. */
data class InstallRecord(
    val appId: String?,
    val name: String,
    val source: String,
    val zipName: String,
    /** Every depot the zip offered (not only the downloaded ones). */
    val availableDepotIds: List<String> = emptyList(),
    /** True when the job updated an installed game: depots it did not touch are kept. */
    val isUpdate: Boolean = false,
    val toBuild: String? = null,
    val system: GameSystem = GameSystem.WINDOWS,
    /** Android version this copy was downloaded for, if that is what it was for. */
    val port: String? = null,
    /** Depots that left the game with this job: DLC taken out. */
    val removedDepotIds: Set<String> = emptySet(),
)

/** Builds and saves `<game>/.accela/meta.json` from the engine's `DONE` payload. */
object InstallMetaWriter {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val pretty = Json { prettyPrint = true; prettyPrintIndent = "  " }

    /** Pure. [existing] is only used (and its unknown keys kept) when [record] is an update. */
    fun build(done: JsonObject, record: InstallRecord, existing: JsonObject?, nowIso: String): JsonObject {
        val base = existing?.takeIf { record.isUpdate }
        val fresh = (done["depots"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapNotNull(::depotEntry)
        val kept = base?.let(::depotsOf).orEmpty()
        val freshById = fresh.associateBy { it.text("id") }
        val depots = (kept.map { freshById[it.text("id")] ?: it } + fresh.filter { f -> kept.none { it.text("id") == f.text("id") } })
            .filterNot { it.text("id") in record.removedDepotIds }

        val sizes = depots.map { it.positive("size") }
        // `final_bytes` only counts what this run downloaded: a resumed game would come out smaller.
        val doneBytes = done.positive("total_size_bytes") ?: done.positive("final_bytes") ?: done.positive("total_downloaded_bytes")
        val size = when {
            sizes.isNotEmpty() && sizes.all { it != null } -> sizes.sumOf { it ?: 0L }
            else -> base?.positive("size") ?: doneBytes
        } ?: 0L

        val gids = depots.mapNotNull { it.text("manifestId") ?: it.text("manifest_id") }
            .ifEmpty { (done["manifests"] as? JsonObject)?.values.orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull } }

        val values = LinkedHashMap<String, JsonElement>()
        base?.let { values.putAll(it) }
        fun put(key: String, value: String?) = values.set(key, JsonPrimitive(value.orEmpty()))
        put("appid", done.text("appid") ?: record.appId)
        put("name", base?.text("name") ?: done.text("game_name") ?: record.name)
        put("header_url", done.text("header_url") ?: base?.text("header_url"))
        put("buildid", done.text("buildid") ?: record.toBuild)
        values["depots"] = JsonArray(depots)
        values["manifests"] = buildJsonArray { gids.forEach { add(JsonPrimitive(it)) } }
        values["goldberg"] = JsonPrimitive(done.flag("goldberg_applied") ?: false)
        // An unchanged .exe was already unpacked, so an update reports "nothing to do" for it.
        values["steamless"] = JsonPrimitive((done.flag("steamless_applied") ?: false) || base?.flag("steamless") == true)
        values["size"] = JsonPrimitive(size)
        put("installed_at", base?.text("installed_at") ?: nowIso)
        put("updated_at", nowIso)
        put("source", base?.text("source") ?: record.source)
        put("zip_name", record.zipName)
        if (record.availableDepotIds.isNotEmpty()) {
            values["available_depots"] = buildJsonArray { record.availableDepotIds.distinct().forEach { add(JsonPrimitive(it)) } }
        }
        if (record.system != GameSystem.WINDOWS) put("system", record.system.id)
        record.port?.let { put("port", it) }
        return JsonObject(values)
    }

    /** Reads, merges and replaces the file atomically. Returns the saved meta. */
    @Throws(IOException::class)
    fun write(gameDir: File, done: JsonObject, record: InstallRecord, nowIso: String): JsonObject {
        val dir = File(gameDir, ".accela")
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Cannot create ${dir.path}")
        val target = File(dir, "meta.json")
        val existing = if (target.isFile) {
            runCatching { json.parseToJsonElement(target.readText()) as? JsonObject }.getOrNull()
        } else {
            null
        }
        val meta = build(done, record, existing, nowIso)
        save(target, meta)
        return meta
    }

    /** Notes that the files of the Android version [port] were made from this game, as it is now. */
    @Throws(IOException::class)
    fun markPrepared(gameDir: File, port: String) {
        val target = File(gameDir, ".accela/meta.json")
        val meta = json.parseToJsonElement(target.readText()) as? JsonObject ?: throw IOException("Unreadable ${target.path}")
        val made = (meta["prepared"] as? JsonObject).orEmpty() + (port to JsonPrimitive(meta.text("buildid").orEmpty()))
        save(target, JsonObject(meta + ("prepared" to JsonObject(made))))
    }

    /** Every file of the game is the one of [build], though nothing had to be downloaded for it. */
    @Throws(IOException::class)
    fun markBuild(gameDir: File, build: String) {
        val target = File(gameDir, ".accela/meta.json")
        val meta = json.parseToJsonElement(target.readText()) as? JsonObject ?: throw IOException("Unreadable ${target.path}")
        save(target, JsonObject(meta + ("buildid" to JsonPrimitive(build))))
    }

    /**
     * The depots in [gone] are no longer in the game. [offered] is everything the person could choose from: what
     * isn't there stays out of the next updates.
     */
    @Throws(IOException::class)
    fun removeDepots(gameDir: File, gone: Set<String>, offered: Collection<String>, nowIso: String) {
        val target = File(gameDir, ".accela/meta.json")
        val meta = json.parseToJsonElement(target.readText()) as? JsonObject ?: throw IOException("Unreadable ${target.path}")
        val depots = depotsOf(meta).filterNot { it.text("id") in gone }
        val sizes = depots.map { it.positive("size") }
        val values = LinkedHashMap<String, JsonElement>(meta)
        values["depots"] = JsonArray(depots)
        values["manifests"] = buildJsonArray { depots.mapNotNull { it.text("manifestId") ?: it.text("manifest_id") }.forEach { add(JsonPrimitive(it)) } }
        if (sizes.isNotEmpty() && sizes.all { it != null }) values["size"] = JsonPrimitive(sizes.sumOf { it ?: 0L })
        values["available_depots"] = buildJsonArray { offered.distinct().forEach { add(JsonPrimitive(it)) } }
        values["updated_at"] = JsonPrimitive(nowIso)
        save(target, JsonObject(values))
    }

    private fun save(target: File, meta: JsonObject) {
        val tmp = File(target.path + ".tmp")
        tmp.writeText(pretty.encodeToString(JsonElement.serializer(), meta))
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }

    private fun depotEntry(raw: JsonObject): JsonObject? {
        val id = raw.text("id") ?: return null
        val label = raw.text("desc") ?: raw.text("name") ?: ""
        return buildJsonObject {
            put("id", id)
            put("name", label)
            put("description", raw.text("desc") ?: "")
            put("size", raw.positive("size") ?: 0L)
            put("manifestId", raw.text("manifest") ?: "")
        }
    }

    /** Depots of an existing meta; ids stored as plain strings (very old metas) are kept too. */
    private fun depotsOf(meta: JsonObject): List<JsonObject> =
        (meta["depots"] as? JsonArray).orEmpty().mapNotNull { el ->
            when (el) {
                is JsonObject -> el.takeIf { it.text("id") != null }
                is JsonPrimitive -> el.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }?.let { id -> buildJsonObject { put("id", id) } }
                else -> null
            }
        }

    private fun JsonObject.flag(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
}
