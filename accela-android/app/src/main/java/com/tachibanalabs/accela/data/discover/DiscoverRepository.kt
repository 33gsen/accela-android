package com.tachibanalabs.accela.data.discover

import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Steam's games of the moment, kept on disk: Home opens with the last ones at once, and asks again
 * when they are [TTL_MS] old. Offline, the old ones stay.
 */
class DiscoverRepository(
    private val cacheFile: File,
    /** Null when Steam can't be reached. */
    private val source: suspend () -> List<DiscoverGame>?,
    private val clock: () -> Long = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    @Serializable
    private data class Stored(val schema: Int, val fetchedAtMs: Long, val games: List<DiscoverGame>)

    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()
    private var stored: Stored? = null
    private var restored = false
    private var lastTryMs: Long? = null

    /** What is known without asking anyone. */
    suspend fun cached(): List<DiscoverGame> = lock.withLock { restore()?.games.orEmpty() }

    /** The games of the moment: fresh when they can be, the last known ones otherwise. */
    suspend fun games(): List<DiscoverGame> = lock.withLock {
        val known = restore()
        val now = clock()
        val fresh = known != null && now - known.fetchedAtMs in 0 until TTL_MS
        val justTried = lastTryMs?.let { now - it in 0 until RETRY_MS } == true
        if (fresh || justTried) return@withLock known?.games.orEmpty()
        lastTryMs = now
        val games = source() ?: return@withLock known?.games.orEmpty()
        lastTryMs = null
        val next = Stored(SCHEMA, clock(), games)
        stored = next
        withContext(io) {
            runCatching {
                cacheFile.parentFile?.mkdirs()
                val tmp = File(cacheFile.path + ".tmp")
                tmp.writeText(json.encodeToString(Stored.serializer(), next))
                if (!tmp.renameTo(cacheFile)) {
                    tmp.copyTo(cacheFile, overwrite = true)
                    tmp.delete()
                }
            }
        }
        games
    }

    private suspend fun restore(): Stored? {
        if (!restored) {
            restored = true
            stored = withContext(io) {
                runCatching { json.decodeFromString(Stored.serializer(), cacheFile.readText()) }.getOrNull()?.takeIf { it.schema == SCHEMA }
            }
        }
        return stored
    }

    companion object {
        const val TTL_MS = 6 * 60 * 60_000L

        /** After a failure, so that opening Home again and again doesn't ask every time. */
        const val RETRY_MS = 30_000L
        private const val SCHEMA = 4
    }
}
