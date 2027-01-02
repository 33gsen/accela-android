package com.tachibanalabs.accela.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/*
 * Public Steam app info (PICS), as returned by `accela info` (engine/INTEGRATION.md §6.2).
 * Pure models, parser and size rules: no Android, no network.
 */

/** Manifest of a depot on the public branch. Sizes are bytes; null when Steam omits them. */
data class SteamManifest(
    val gid: String,
    /** Bytes on disk. */
    val sizeBytes: Long? = null,
    /** Compressed bytes transferred by a full download. */
    val downloadBytes: Long? = null,
)

data class SteamDepot(
    val id: String,
    val name: String? = null,
    /** Raw Steam names: `windows`, `macos`, `linux`. Empty = every system. */
    val os: List<String> = emptyList(),
    val language: String? = null,
    val dlcAppId: String? = null,
    /** Set for redistributables shared from another app (Steamworks Common, DirectX, ...). */
    val sharedFromApp: String? = null,
    val manifest: SteamManifest? = null,
) {
    val isDlc: Boolean get() = dlcAppId != null
}

data class SteamAppInfo(
    val appId: String,
    val name: String? = null,
    val buildId: String? = null,
    val branch: String? = null,
    /** Epoch seconds of the last change to the branch. */
    val updatedAtSec: Long? = null,
    /** Epoch seconds when the current build was uploaded. */
    val builtAtSec: Long? = null,
    val depots: List<SteamDepot> = emptyList(),
) {
    /** Date shown next to the build ID. */
    val buildDateSec: Long? get() = updatedAtSec ?: builtAtSec

    /** What ACCELA would install by default, DLC included, or null when Steam does not publish sizes. */
    val size: SteamGameSize? by lazy(LazyThreadSafetyMode.PUBLICATION) { SteamDepotSelection.gameSize(this) }

    /** The DLC that comes with a default install, biggest first. */
    val dlc: List<DlcContent> by lazy(LazyThreadSafetyMode.PUBLICATION) { SteamDepotSelection.dlc(this) }

    /** [size] without the DLC in [left] (Steam app IDs). */
    fun sizeWithout(left: Set<String>): SteamGameSize? =
        if (left.isEmpty()) size else SteamDepotSelection.sizeOf(SteamDepotSelection.gameDepots(this).filterNot { it.dlcAppId in left })

    fun depot(id: String): SteamDepot? = depots.firstOrNull { it.id == id }
}

data class SteamGameSize(val diskBytes: Long, val downloadBytes: Long?)

/** One DLC with files of its own. [sizeBytes] is null when Steam leaves a size out, and 0 for one that only unlocks something. */
data class DlcContent(val appId: String, val sizeBytes: Long?)

/**
 * Which depots make up "the game" on Android. Same rules as a real download: the engine's
 * blacklist/soundtrack filter first, then [DepotSelection] (Windows or neutral, neutral/English).
 * DLC comes along unless the person leaves it out; depots shared from other apps never do.
 */
object SteamDepotSelection {

    /** Mirror of `DEPOT_BLACKLIST` in engine `hubcap.py` (Steamworks redistributables). */
    private val BLACKLIST: Set<String> = buildSet {
        (228981..228990).forEach { add(it.toString()) }
        (229000..229007).forEach { add(it.toString()) }
        (229010..229012).forEach { add(it.toString()) }
        add("229020")
        (229030..229033).forEach { add(it.toString()) }
        add("239142")
        (798541..798543).forEach { add(it.toString()) }
        add("1034630")
    }
    private val SOUNDTRACK = Regex("""soundtrack|\bost\b""", RegexOption.IGNORE_CASE)

    fun isInstallable(depot: SteamDepot): Boolean =
        depot.manifest != null &&
            depot.sharedFromApp == null &&
            depot.id !in BLACKLIST &&
            !SOUNDTRACK.containsMatchIn(depot.name.orEmpty())

    /** Everything a default install downloads: the game and its DLC. */
    fun gameDepots(info: SteamAppInfo, system: GameSystem = GameSystem.WINDOWS): List<SteamDepot> {
        val candidates = info.depots.filter(::isInstallable)
        val picked = DepotSelection.defaultSelection(DepotSelection.recommend(candidates.map(::toDepot), system = system))
        return candidates.filter { it.id in picked }
    }

    /** The same without the DLC. */
    fun baseDepots(info: SteamAppInfo, system: GameSystem = GameSystem.WINDOWS): List<SteamDepot> =
        gameDepots(info, system).filterNot { it.isDlc }

    /** Null unless every counted depot has a published size: a partial sum would be a wrong size. */
    fun gameSize(info: SteamAppInfo, system: GameSystem = GameSystem.WINDOWS): SteamGameSize? =
        gameDepots(info, system).let { all -> sizeOf(all) ?: sizeOf(all.filterNot { it.isDlc }) }

    /** Empty without a base game to keep: then the DLC is all there is. */
    fun dlc(info: SteamAppInfo, system: GameSystem = GameSystem.WINDOWS): List<DlcContent> {
        val (extra, base) = gameDepots(info, system).partition { it.isDlc }
        if (base.isEmpty()) return emptyList()
        return extra.groupBy { it.dlcAppId.orEmpty() }
            .map { (appId, parts) ->
                val sizes = parts.map { it.manifest?.sizeBytes }
                DlcContent(appId, if (null in sizes) null else sizes.sumOf { it ?: 0L })
            }
            .sortedByDescending { it.sizeBytes ?: 0L }
    }

    fun sizeOf(depots: List<SteamDepot>): SteamGameSize? {
        val manifests = depots.mapNotNull { it.manifest }
        if (manifests.isEmpty() || manifests.any { it.sizeBytes == null }) return null
        val disk = manifests.sumOf { it.sizeBytes ?: 0L }
        if (disk <= 0L) return null
        val download = manifests.takeIf { list -> list.all { it.downloadBytes != null } }?.sumOf { it.downloadBytes ?: 0L }
        return SteamGameSize(diskBytes = disk, downloadBytes = download?.takeIf { it > 0L })
    }

    private fun toDepot(depot: SteamDepot) = Depot(
        id = depot.id,
        name = depot.name.orEmpty(),
        sizeBytes = depot.manifest?.sizeBytes ?: 0L,
        os = depot.os.joinToString(",").ifBlank { null },
        language = depot.language,
        manifestId = depot.manifest?.gid,
        isDlc = depot.isDlc,
        dlcAppId = depot.dlcAppId,
    )
}

/** Why Steam gave no info for one app. [permanent] = Steam answered "nothing public here". */
data class SteamInfoError(val code: String, val message: String) {
    val permanent: Boolean get() = code == "E_APPINFO"
}

data class SteamInfoBatch(
    val apps: Map<String, SteamAppInfo> = emptyMap(),
    val errors: Map<String, SteamInfoError> = emptyMap(),
)

/** The whole lookup failed (offline, Steam down, engine unavailable). */
class SteamInfoException(val code: String, message: String) : Exception(message)

/** Tolerant codec for the engine's `info` JSON; the disk cache reuses the per-app object. */
object SteamAppInfoCodec {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Parses `accela info` stdout. Throws [SteamInfoException] for `ok:false` or non-JSON output. */
    fun parseBatch(text: String): SteamInfoBatch {
        val root = runCatching { json.parseToJsonElement(text.trim()) as? JsonObject }.getOrNull()
            ?: throw SteamInfoException("E_PARSE", "Unreadable answer from the engine")
        if (root.text("ok") != "true") {
            val error = root["error"] as? JsonObject
            throw SteamInfoException(error?.text("code") ?: "E_ENGINE", error?.text("message") ?: "Steam lookup failed")
        }
        val apps = (root["apps"] as? JsonObject).orEmpty().entries
            .mapNotNull { (id, value) -> (value as? JsonObject)?.let { decode(it, id) } }
            .associateBy { it.appId }
        val errors = (root["errors"] as? JsonObject).orEmpty().entries.mapNotNull { (id, value) ->
            (value as? JsonObject)?.let { id to SteamInfoError(it.text("code") ?: "E_APPINFO", it.text("message").orEmpty()) }
        }.toMap()
        return SteamInfoBatch(apps, errors)
    }

    fun decode(obj: JsonObject, fallbackId: String? = null): SteamAppInfo? {
        val appId = obj.text("appid") ?: fallbackId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return SteamAppInfo(
            appId = appId,
            name = obj.text("name"),
            buildId = obj.text("buildid"),
            branch = obj.text("branch"),
            updatedAtSec = obj.positive("time_updated"),
            builtAtSec = obj.positive("time_build_updated"),
            depots = (obj["depots"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(::decodeDepot) },
        )
    }

    private fun decodeDepot(obj: JsonObject): SteamDepot? {
        val id = obj.text("id") ?: return null
        val os = when (val raw = obj["oslist"]) {
            is JsonArray -> raw.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            is JsonPrimitive -> raw.contentOrNull.orEmpty().split(',')
            else -> emptyList()
        }.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        val manifest = (obj["manifest"] as? JsonObject)?.let { m ->
            m.text("gid")?.let { SteamManifest(it, m.size("size"), m.size("download")) }
        }
        return SteamDepot(
            id = id,
            name = obj.text("name"),
            os = os,
            language = obj.text("language"),
            dlcAppId = obj.text("dlcappid"),
            sharedFromApp = obj.text("depotfromapp"),
            manifest = manifest,
        )
    }

    fun encode(info: SteamAppInfo): JsonObject = buildJsonObject {
        put("appid", info.appId)
        info.name?.let { put("name", it) }
        info.buildId?.let { put("buildid", it) }
        info.branch?.let { put("branch", it) }
        info.updatedAtSec?.let { put("time_updated", it) }
        info.builtAtSec?.let { put("time_build_updated", it) }
        put(
            "depots",
            buildJsonArray {
                info.depots.forEach { d ->
                    add(
                        buildJsonObject {
                            put("id", d.id)
                            d.name?.let { put("name", it) }
                            if (d.os.isNotEmpty()) put("oslist", d.os.joinToString(","))
                            d.language?.let { put("language", it) }
                            d.dlcAppId?.let { put("dlcappid", it) }
                            d.sharedFromApp?.let { put("depotfromapp", it) }
                            d.manifest?.let { m ->
                                put(
                                    "manifest",
                                    buildJsonObject {
                                        put("gid", m.gid)
                                        m.sizeBytes?.let { put("size", it) }
                                        m.downloadBytes?.let { put("download", it) }
                                    },
                                )
                            }
                        },
                    )
                }
            },
        )
    }

    private fun JsonObject?.orEmpty(): JsonObject = this ?: JsonObject(emptyMap())

    internal fun JsonObject.text(key: String): String? {
        val value = this[key]
        if (value !is JsonPrimitive || value is JsonNull) return null
        return value.content.trim().takeIf { it.isNotEmpty() }
    }

    /** Some content is empty, and its size is a real 0: only a missing one is unknown. */
    private fun JsonObject.size(key: String): Long? = text(key)?.toLongOrNull()?.takeIf { it >= 0L }

    internal fun JsonObject.positive(key: String): Long? = text(key)?.toLongOrNull()?.takeIf { it > 0L }
}
