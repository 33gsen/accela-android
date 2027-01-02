package com.tachibanalabs.accela.data

import com.tachibanalabs.accela.data.SteamAppInfoCodec.positive
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File

/** Where fresh info comes from (the embedded engine; a fake in tests). */
fun interface SteamInfoSource {
    /** One batched lookup. Throws [SteamInfoException] when nothing could be read. */
    suspend fun fetch(appIds: List<String>): SteamInfoBatch
}

/** One cached answer. [info] null = Steam has nothing public for this app. */
data class CachedSteamApp(val fetchedAtMs: Long, val info: SteamAppInfo?)

/** Result of [SteamAppInfoRepository.load]. Cached data stays available even when [failure] is set. */
data class SteamInfoLoad(val failure: SteamInfoException? = null, val failedIds: Set<String> = emptySet())

/**
 * Steam app info with a persistent cache (one JSON file, [ttlMs] ≈ 24 h).
 *
 * - [apps] is the live cache: screens read it and never wait for the network.
 * - [load] fetches only what is missing or stale, in one engine call. Calls are serialised, and each
 *   re-checks the cache once it is its turn, so overlapping requests never look up an app twice.
 * - Offline: the cache is kept, however old; the caller gets [SteamInfoLoad.failure].
 */
class SteamAppInfoRepository(
    private val cacheFile: File,
    private val source: SteamInfoSource,
    private val ttlMs: Long = TTL_MS,
    private val clock: () -> Long = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val lock = Mutex()
    private var restored = false
    private val _apps = MutableStateFlow<Map<String, CachedSteamApp>>(emptyMap())
    val apps: StateFlow<Map<String, CachedSteamApp>> = _apps.asStateFlow()

    /** Reads the disk cache once. */
    suspend fun restore() = lock.withLock { restoreLocked() }

    fun isFresh(appId: String): Boolean = _apps.value[appId]?.let(::fresh) == true

    /** [force] refetches everything that was not fetched after this call was made. */
    suspend fun load(appIds: Collection<String>, force: Boolean = false): SteamInfoLoad {
        val requestedAt = clock()
        val wanted = appIds.map { it.trim() }.filter { id -> id.isNotEmpty() && id.all(Char::isDigit) }.distinct()
        if (wanted.isEmpty()) return SteamInfoLoad()
        return lock.withLock {
            restoreLocked()
            val needed = wanted.filter { id ->
                val hit = _apps.value[id]
                hit == null || if (force) hit.fetchedAtMs < requestedAt else !fresh(hit)
            }
            if (needed.isEmpty()) return@withLock SteamInfoLoad()
            // Once the engine is running, let it finish and keep the answer even if the caller left.
            withContext(NonCancellable + io) { fetchLocked(needed) }
        }
    }

    private suspend fun fetchLocked(needed: List<String>): SteamInfoLoad {
        val fetched = HashMap<String, CachedSteamApp>()
        val failed = LinkedHashSet<String>()
        var failure: SteamInfoException? = null
        for (chunk in needed.chunked(BATCH)) {
            try {
                val batch = source.fetch(chunk)
                val now = clock()
                for (id in chunk) {
                    val info = batch.apps[id]
                    when {
                        info != null -> fetched[id] = CachedSteamApp(now, info)
                        batch.errors[id]?.permanent == true -> fetched[id] = CachedSteamApp(now, null)
                        else -> failed += id
                    }
                }
            } catch (c: CancellationException) {
                throw c
            } catch (e: SteamInfoException) {
                failure = e
                failed += chunk
            } catch (t: Throwable) {
                failure = SteamInfoException("E_ENGINE", t.message ?: t.javaClass.simpleName)
                failed += chunk
            }
        }
        if (fetched.isNotEmpty()) {
            _apps.value = (_apps.value + fetched).entries
                .sortedByDescending { it.value.fetchedAtMs }
                .take(MAX_ENTRIES)
                .associate { it.key to it.value }
            runCatching { save(_apps.value) }
        }
        if (failure == null && failed.isNotEmpty()) failure = SteamInfoException("E_STEAM", "Steam did not answer for every app")
        return SteamInfoLoad(failure, failed)
    }

    /** A clock that moved backwards (entry from the future) also counts as stale. */
    private fun fresh(entry: CachedSteamApp): Boolean = clock() - entry.fetchedAtMs in 0 until ttlMs

    private suspend fun restoreLocked() {
        if (restored) return
        val disk = withContext(io) { runCatching { decodeCache(cacheFile.readText()) }.getOrDefault(emptyMap()) }
        _apps.value = disk + _apps.value
        restored = true
    }

    private fun save(entries: Map<String, CachedSteamApp>) {
        cacheFile.parentFile?.mkdirs()
        val tmp = File(cacheFile.path + ".tmp")
        tmp.writeText(encodeCache(entries))
        if (!tmp.renameTo(cacheFile)) {
            tmp.copyTo(cacheFile, overwrite = true)
            tmp.delete()
        }
    }

    companion object {
        const val TTL_MS = 24L * 60 * 60 * 1000
        const val BATCH = 100
        private const val MAX_ENTRIES = 600
        private const val SCHEMA = 2 // 2: DLC kept in apps of their own are among the depots

        internal fun encodeCache(entries: Map<String, CachedSteamApp>): String = buildJsonObject {
            put("schema", SCHEMA)
            put(
                "apps",
                buildJsonObject {
                    entries.forEach { (id, entry) ->
                        put(
                            id,
                            buildJsonObject {
                                put("fetched_at", entry.fetchedAtMs)
                                entry.info?.let { put("info", SteamAppInfoCodec.encode(it)) }
                            },
                        )
                    }
                },
            )
        }.toString()

        /** Damaged entries are skipped; an unreadable file is an empty cache. */
        internal fun decodeCache(text: String): Map<String, CachedSteamApp> {
            val root = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return emptyMap()
            if (root.positive("schema") != SCHEMA.toLong()) return emptyMap()
            val apps = root["apps"] as? JsonObject ?: return emptyMap()
            return apps.entries.mapNotNull { (id, value: JsonElement) ->
                val entry = value as? JsonObject ?: return@mapNotNull null
                val fetchedAt = entry.positive("fetched_at") ?: return@mapNotNull null
                val info = (entry["info"] as? JsonObject)?.let { SteamAppInfoCodec.decode(it, id) }
                id to CachedSteamApp(fetchedAt, info)
            }.toMap()
        }
    }
}
