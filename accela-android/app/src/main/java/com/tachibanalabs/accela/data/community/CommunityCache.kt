package com.tachibanalabs.accela.data.community

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/** A cached value and when it was fetched. */
data class Cached<T>(val value: T, val fetchedAtMs: Long)

/**
 * One small JSON file per answer, so opening a game never rewrites the others. The oldest files go
 * first once there are more than [maxFiles]. Unreadable files count as missing.
 *
 * Blocking: call it from an IO dispatcher.
 */
class CommunityCache(private val dir: File, private val maxFiles: Int = 80) {

    @Serializable
    private data class Envelope(val schema: Int, val fetchedAtMs: Long, val data: String)

    private val json = Json { ignoreUnknownKeys = true }

    @Synchronized
    fun <T> read(key: String, serializer: KSerializer<T>): Cached<T>? = runCatching {
        val envelope = json.decodeFromString(Envelope.serializer(), file(key).readText())
        if (envelope.schema != SCHEMA) null else Cached(json.decodeFromString(serializer, envelope.data), envelope.fetchedAtMs)
    }.getOrNull()

    @Synchronized
    fun <T> write(key: String, serializer: KSerializer<T>, value: Cached<T>) {
        runCatching {
            dir.mkdirs()
            val target = file(key)
            val tmp = File(dir, target.name + ".tmp")
            tmp.writeText(json.encodeToString(Envelope.serializer(), Envelope(SCHEMA, value.fetchedAtMs, json.encodeToString(serializer, value.value))))
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            val files = dir.listFiles { f -> f.name.endsWith(".json") }.orEmpty()
            if (files.size > maxFiles) {
                files.filter { it != target && it.nameWithoutExtension !in KEPT }.sortedBy { it.lastModified() }.take(files.size - maxFiles).forEach { it.delete() }
            }
        }
    }

    @Synchronized
    fun clear() {
        dir.deleteRecursively()
    }

    private fun file(key: String) = File(dir, key.filter { it.isLetterOrDigit() || it == '-' }.take(80) + ".json")

    companion object {
        /** This device's entry: every game depends on it. */
        const val DEVICE = "device"

        /** How the games of Home's shelves run. */
        const val RATINGS = "ratings"

        /** One of each for the whole app: never pruned. */
        private val KEPT = setOf(DEVICE, RATINGS)
        private const val SCHEMA = 1
    }
}
