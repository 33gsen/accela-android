package com.tachibanalabs.accela.data.ports

import com.tachibanalabs.accela.data.update.AppUpdateException
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/** The app a project publishes now. */
@Serializable
data class PortRelease(val version: String, val date: String, val url: String, val size: Long, val sha256: String? = null)

/** The newest app in a project's own answer. The same choices as `recomps/update.py`, which makes the list. */
object PortReleaseCodec {
    private val json = Json { ignoreUnknownKeys = true }
    private val otherCpu = Regex("x86|armv7|armeabi|arm32|v7a|i686", RegexOption.IGNORE_CASE)
    private val unwanted = Regex("debug|unsigned|androidtest", RegexOption.IGNORE_CASE)

    /** The newest finished release with an app for this kind of device, or the newest test one when that is all there is. */
    fun newest(body: String, pattern: String? = null): PortRelease? {
        val releases = (runCatching { json.parseToJsonElement(body) as? JsonArray }.getOrNull() ?: return null)
            .filterIsInstance<JsonObject>()
            .filter { !it.flag("draft") && it.text("published_at") != null }
            .sortedByDescending { it.text("published_at") }
        val usable = releases.mapNotNull { r -> apk(r, pattern)?.let { r to it } }
        val (release, apk) = usable.firstOrNull { !it.first.flag("prerelease") } ?: usable.firstOrNull() ?: return null
        return PortRelease(
            version = release.text("tag_name").orEmpty(),
            date = release.text("published_at")!!.take(10),
            url = apk.text("browser_download_url") ?: return null,
            size = apk.long("size"),
            sha256 = apk.text("digest")?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:"),
        )
    }

    private fun apk(release: JsonObject, pattern: String?): JsonObject? {
        val all = (release["assets"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().filter {
            it.name.endsWith(".apk", ignoreCase = true) && it.long("size") > 0 && it.text("browser_download_url")?.startsWith("https://") == true
        }
        val wanted = pattern?.let { runCatching { Regex(it) }.getOrNull() }
        val assets = wanted?.let { p -> all.filter { p.containsMatchIn(it.name) } }?.ifEmpty { null } ?: all
        val fit = assets.filter { "arm64" in it.name.lowercase() || !otherCpu.containsMatchIn(it.name) }
        return (fit.filterNot { unwanted.containsMatchIn(it.name) }.ifEmpty { fit }).maxWithOrNull(
            compareBy({ "arm64" in it.name.lowercase() }, { "universal" !in it.name.lowercase() }, { it.long("download_count") }, { it.long("size") }),
        )
    }

    private val JsonObject.name: String get() = text("name").orEmpty()
    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.long(key: String): Long = (this[key] as? JsonPrimitive)?.longOrNull ?: 0L
    private fun JsonObject.flag(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull == true
}

/**
 * Asks the projects themselves what their newest app is, so an update shows up without waiting for the list.
 * Only for the few the person has or is looking at, and each at most once in [TTL_MS]: GitHub answers an
 * address sixty times an hour, whoever is behind it.
 */
class PortReleases(
    private val store: PortStore,
    private val ask: suspend (url: String) -> String?,
    private val clock: () -> Long = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    /** True when something new was learned. A project that doesn't answer is asked again the next time. */
    suspend fun look(versions: List<PortVersion>): Boolean = withContext(io) {
        val now = clock()
        val asked = store.asked()
        var news = false
        for ((repo, apps) in versions.distinctBy(::key).groupBy { it.repo }) {
            if (apps.all { now - (asked[key(it)] ?: Long.MIN_VALUE / 2) in 0 until TTL_MS }) continue
            val body = try {
                ask("https://api.github.com/repos/$repo/releases?per_page=10")
            } catch (c: CancellationException) {
                throw c
            } catch (_: AppUpdateException) {
                continue
            } catch (_: IOException) {
                continue
            }
            for (app in apps) if (store.answered(key(app), now, body?.let { PortReleaseCodec.newest(it, app.pick) })) news = true
        }
        news
    }

    companion object {
        const val TTL_MS = 6L * 60 * 60 * 1000

        /** One project can publish the apps of two games. */
        fun key(version: PortVersion): String = "${version.repo} ${version.packageName}"

        /** [catalog] with what the projects said, where that isn't older than the list itself. */
        fun apply(catalog: PortCatalog, known: Map<String, PortRelease>): PortCatalog = if (known.isEmpty()) catalog else catalog.copy(
            games = catalog.games.mapValues { (_, game) ->
                if (game.versions.none { key(it) in known }) game else game.copy(versions = game.versions.map { v ->
                    known[key(v)]?.takeIf { it.date >= v.date }?.let { v.copy(version = it.version, date = it.date, apk = PortApk(it.url, it.size, it.sha256)) } ?: v
                })
            },
        )
    }
}
