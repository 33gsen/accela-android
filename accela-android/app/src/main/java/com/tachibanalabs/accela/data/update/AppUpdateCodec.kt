package com.tachibanalabs.accela.data.update

import com.tachibanalabs.accela.util.SemVer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/** Reads `latest.json`, the GitHub release API and `SHA256SUMS`. Anything unexpected is null. */
object AppUpdateCodec {
    private const val SCHEMA = 1L
    private const val MAX_NOTES = 20_000
    private val SHA256 = Regex("[0-9a-f]{64}")

    fun latestJson(text: String): UpdateInfo? {
        val root = parse(text) ?: return null
        if (root.long("schemaVersion") != SCHEMA) return null
        val name = root.text("versionName")?.takeIf { SemVer.parse(it) != null } ?: return null
        val code = root.long("versionCode")?.takeIf { it in 1..Int.MAX_VALUE } ?: return null
        val url = root.text("apkUrl")?.takeIf(AppUpdateConfig::isReleaseFile) ?: return null
        val sha = sha256(root.text("sha256")) ?: return null
        return UpdateInfo(
            versionName = name,
            tag = root.text("tag") ?: "v$name",
            versionCode = code.toInt(),
            apkUrl = url,
            sha256 = sha,
            size = root.long("size")?.takeIf { it > 0 },
            publishedAt = root.text("publishedAt"),
            notesEn = root.text("notesEn").orEmpty().take(MAX_NOTES),
            notesPt = root.text("notesPt").orEmpty().take(MAX_NOTES),
        )
    }

    /** `releases/latest`. The second value is the `SHA256SUMS` address, needed when there is no digest. */
    fun githubRelease(text: String): Pair<UpdateInfo, String?>? {
        val root = parse(text) ?: return null
        if (root.flag("draft") || root.flag("prerelease")) return null
        val tag = root.text("tag_name") ?: return null
        if (SemVer.parse(tag) == null) return null
        val assets = (root["assets"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        fun asset(name: String) = assets.firstOrNull { it.text("name") == name }
        fun JsonObject.url() = text("browser_download_url")?.takeIf(AppUpdateConfig::isReleaseFile)
        val apk = asset(AppUpdateConfig.APK_NAME)
        val notes = root.text("body").orEmpty().take(MAX_NOTES)
        val info = UpdateInfo(
            versionName = tag.removePrefix("v").removePrefix("V"),
            tag = tag,
            apkUrl = apk?.url(),
            sha256 = sha256(apk?.text("digest")?.substringAfter("sha256:", "")),
            size = apk?.long("size")?.takeIf { it > 0 },
            publishedAt = root.text("published_at"),
            notesEn = notes,
            notesPt = notes,
        )
        return info to asset(AppUpdateConfig.SUMS_NAME)?.url()
    }

    /** `<hex>  name` or `<hex> *name`, as sha256sum writes it. */
    fun sha256Sums(text: String, fileName: String = AppUpdateConfig.APK_NAME): String? =
        text.lineSequence().map { it.trim().split(Regex("""\s+\*?"""), limit = 2) }
            .firstOrNull { it.size == 2 && it[1].removePrefix("./") == fileName }
            ?.let { sha256(it[0]) }

    fun sha256(text: String?): String? = text?.trim()?.lowercase()?.takeIf(SHA256::matches)

    private fun parse(text: String): JsonObject? =
        runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull()

    private fun JsonObject.text(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

    private fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull

    private fun JsonObject.flag(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull == true
}
