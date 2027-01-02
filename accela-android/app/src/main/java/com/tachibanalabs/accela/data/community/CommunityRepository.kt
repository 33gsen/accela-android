package com.tachibanalabs.accela.data.community

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer

/**
 * Community data with a persistent cache.
 *
 * - Reads never wait for the network: callers show [cachedGame] and call [refreshGame] when it is
 *   not [isFresh]. The old answer stays on screen until (and unless) the new one arrives.
 * - Equal requests in flight are shared, and they outlive the screen that asked, so the answer is
 *   cached even when the user moved on.
 * - After a failure the same question is not repeated for [RETRY_MS]; after a 429 nothing is asked
 *   until the time EmuReady gave has passed.
 * - [allowed] is the privacy switch: it is read right before every request.
 */
class CommunityRepository(
    private val api: CommunityApi,
    private val cache: CommunityCache,
    scope: CoroutineScope,
    private val allowed: () -> Boolean,
    private val clock: () -> Long = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    @Serializable
    private data class StoredDevice(val manufacturer: String, val model: String, val device: CommunityDevice)

    /** Requests fail on their own: one bad answer must not end the others (or the app's scope). */
    private val requests = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]) + io)
    private val inFlight = HashMap<String, Deferred<Any>>()
    private val failedAt = HashMap<String, Pair<Long, CommunityException>>()
    private var pausedUntilMs = 0L

    // ---- device ---------------------------------------------------------------------------------

    suspend fun cachedDevice(identity: DeviceIdentity): CommunityDevice? = storedDevice(identity)?.value?.device

    /** This device in EmuReady's catalogue. Asked about once a month. */
    suspend fun device(identity: DeviceIdentity): CommunityDevice {
        val stored = storedDevice(identity)
        if (stored != null) {
            val ttl = if (stored.value.device.exact != null) DEVICE_TTL_MS else UNKNOWN_DEVICE_TTL_MS
            if (within(stored.fetchedAtMs, ttl)) return stored.value.device
        }
        if (identity.manufacturer.isBlank() || identity.model.isBlank()) return CommunityDevice()
        return shared("device", force = false) {
            val (certain, candidates) = api.recognize(identity.manufacturer, identity.model)
            DevicePolicy.resolve(candidates, certain, identity).also {
                store(DEVICE_KEY, StoredDevice.serializer(), StoredDevice(identity.manufacturer, identity.model, it))
            }
        }
    }

    private suspend fun storedDevice(identity: DeviceIdentity) =
        withContext(io) { cache.read(DEVICE_KEY, StoredDevice.serializer()) }
            ?.takeIf { it.value.manufacturer == identity.manufacturer && it.value.model == identity.model }

    // ---- game -----------------------------------------------------------------------------------

    suspend fun cachedGame(steamAppId: String): Cached<CommunityGame>? =
        withContext(io) { cache.read(gameKey(steamAppId), CommunityGame.serializer()) }

    /** Recent, complete, and answered for this device. */
    fun isFresh(entry: Cached<CommunityGame>, device: CommunityDevice?): Boolean = when {
        !entry.value.complete -> within(entry.fetchedAtMs, INCOMPLETE_TTL_MS)
        // The verdict was asked for one device; without reports there is none to compare.
        entry.value.total > 0 && entry.value.verdictKey != device?.verdictKey -> false
        else -> within(entry.fetchedAtMs, GAME_TTL_MS)
    }

    /** [force] (the user tapped "try again") skips the wait after a failure, never a 429 pause. */
    suspend fun refreshGame(steamAppId: String, identity: DeviceIdentity, force: Boolean = false): Cached<CommunityGame> =
        shared("game:$steamAppId", force) {
            coroutineScope {
                // Not knowing the device only makes the verdict general; it must not hide the reports.
                val device = async { optional { device(identity) } ?: storedDevice(identity)?.value?.device }
                val lookup = api.lookup(steamAppId)
                val gameId = lookup.game.gameId
                val game = if (gameId == null || lookup.game.total == 0) {
                    lookup.game
                } else {
                    val known = device.await()
                    val verdict = async {
                        optional {
                            Answer(api.verdict(gameId, known?.exact?.id, known?.takeIf { it.exact == null }?.soc?.let(lookup.socIds::get)))
                        }
                    }
                    val page = async { optional { api.reports(gameId, cursor = null) } }
                    val v = verdict.await()
                    val p = page.await()
                    lookup.game.copy(
                        reports = ReportPolicy.merge(lookup.game.reports, p?.reports.orEmpty()),
                        nextCursor = p?.nextCursor,
                        verdict = v?.value,
                        verdictKey = known?.verdictKey,
                        complete = known != null && v != null && p != null,
                    )
                }
                store(gameKey(steamAppId), CommunityGame.serializer(), game)
            }
        }

    /** Next page of reports. The game keeps its age: only the list grew. */
    suspend fun loadMore(entry: Cached<CommunityGame>): Cached<CommunityGame> {
        val game = entry.value
        val gameId = game.gameId ?: return entry
        val cursor = game.nextCursor ?: return entry
        return shared("more:$gameId:$cursor", force = true) {
            val page = api.reports(gameId, cursor)
            val next = game.copy(
                reports = ReportPolicy.merge(game.reports, page.reports),
                // A page that repeats its own cursor would never end.
                nextCursor = page.nextCursor?.takeIf { it != cursor },
            )
            store(gameKey(game.steamAppId), CommunityGame.serializer(), next, entry.fetchedAtMs)
        }
    }

    // ---- many games ------------------------------------------------------------------------------

    @Serializable
    private data class StoredRatings(val device: String, val games: Map<String, GameRating>)

    /** How these games run here, as far as it was asked before. */
    suspend fun cachedRatings(identity: DeviceIdentity): Map<String, GameRating> =
        storedRatings(storedDevice(identity)?.value?.device)

    /**
     * How these games run here. Asked about once a day per game, a hundred at a time and one request
     * after the other; games nobody reported are remembered too (rank null). When it stops answering
     * halfway, what it said until then counts, and the rest is asked for the next time.
     */
    suspend fun ratings(steamAppIds: List<String>, identity: DeviceIdentity): Map<String, GameRating> = shared("ratings:${steamAppIds.size}:${steamAppIds.hashCode()}", force = false) {
        val device = optional { device(identity) } ?: storedDevice(identity)?.value?.device
        val known = storedRatings(device)
        val missing = steamAppIds.filterNot { id -> known[id]?.let { within(it.fetchedAtMs, RATING_TTL_MS) } == true }
        val now = clock()
        val asked = HashMap<String, GameRating>()
        for (ids in missing.chunked(EmuReadyApi.BATCH)) {
            val verdicts = try {
                api.ratings(ids, device?.exact?.id, device?.takeIf { it.exact == null }?.soc)
            } catch (e: CommunityException) {
                if (asked.isEmpty()) throw e
                break
            }
            ids.associateWithTo(asked) { id -> verdicts[id].let { GameRating(it?.rank, it?.scope, now) } }
        }
        if (asked.isNotEmpty()) ratingsLock.withLock {
            // Home and a category ask at the same time: each adds to what the other one learned.
            val kept = storedRatings(device).filterValues { within(it.fetchedAtMs, RATING_KEPT_MS) }
            store(CommunityCache.RATINGS, StoredRatings.serializer(), StoredRatings(ratingsOf(device), kept + asked))
        }
        steamAppIds.mapNotNull { id -> (asked[id] ?: known[id])?.let { id to it } }.toMap()
    }

    private val ratingsLock = Mutex()

    private suspend fun storedRatings(device: CommunityDevice?): Map<String, GameRating> =
        withContext(io) { cache.read(CommunityCache.RATINGS, StoredRatings.serializer()) }
            ?.value?.takeIf { it.device == ratingsOf(device) }?.games.orEmpty()

    /** The number goes up when silence comes to mean something else: 3 = nobody played it on PC, on any device. */
    private fun ratingsOf(device: CommunityDevice?): String = "3:" + keyOf(device)

    private fun keyOf(device: CommunityDevice?): String = (device ?: CommunityDevice()).verdictKey

    // ---- configuration --------------------------------------------------------------------------

    suspend fun gameNativeConfig(reportId: String): String {
        val key = "config-$reportId"
        withContext(io) { cache.read(key, String.serializer()) }?.takeIf { within(it.fetchedAtMs, CONFIG_TTL_MS) }?.let { return it.value }
        return shared(key, force = true) { api.gameNativeConfig(reportId).also { store(key, String.serializer(), it) } }
    }

    // ---- switch off -----------------------------------------------------------------------------

    /** Stops what is running and forgets everything fetched so far. */
    suspend fun clear() {
        val running = synchronized(inFlight) { inFlight.values.toList() }
        running.forEach { it.cancelAndJoin() }
        synchronized(inFlight) {
            // One cancelled before it even started never got to remove itself.
            inFlight.values.removeAll(running.toSet())
            failedAt.clear()
        }
        withContext(io) { cache.clear() }
    }

    // ---- requests -------------------------------------------------------------------------------

    private class Answer(val value: CommunityVerdict?)

    /** Null instead of an error for the parts an answer can live without. */
    private suspend fun <T> optional(block: suspend () -> T): T? = try {
        block()
    } catch (e: CommunityException) {
        if (e.failure == CommunityFailure.LIMITED) pause(e)
        null
    }

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T : Any> shared(key: String, force: Boolean, block: suspend () -> T): T {
        val request = synchronized(inFlight) {
            inFlight[key] ?: run {
                if (!allowed()) throw CommunityException(CommunityFailure.UNAVAILABLE, "Community data is off")
                val now = clock()
                if (now < pausedUntilMs) throw CommunityException(CommunityFailure.LIMITED, "Waiting as EmuReady asked")
                failedAt[key]?.let { (at, error) -> if (!force && now - at in 0 until RETRY_MS) throw error }
                requests.async(start = CoroutineStart.LAZY) { run(key, block) as Any }.also { inFlight[key] = it }
            }
        }
        request.start()
        return try {
            request.await() as T
        } catch (e: CommunityException) {
            // Shared by several callers: each gets its own stack.
            throw CommunityException(e.failure, e.message.orEmpty(), e.retryAfterMs, e.rejected, e)
        }
    }

    private suspend fun <T> run(key: String, block: suspend () -> T): T = try {
        block().also { synchronized(inFlight) { failedAt.remove(key) } }
    } catch (c: CancellationException) {
        throw c
    } catch (t: Throwable) {
        val error = t as? CommunityException ?: CommunityException(CommunityFailure.UNAVAILABLE, t.message ?: t.javaClass.simpleName, cause = t)
        if (error.failure == CommunityFailure.LIMITED) pause(error)
        synchronized(inFlight) { failedAt[key] = clock() to error }
        throw error
    } finally {
        synchronized(inFlight) { inFlight.remove(key) }
    }

    private fun pause(error: CommunityException) {
        val wait = (error.retryAfterMs ?: RETRY_MS).coerceIn(RETRY_MS, MAX_PAUSE_MS)
        synchronized(inFlight) { pausedUntilMs = maxOf(pausedUntilMs, clock() + wait) }
    }

    private suspend fun <T> store(key: String, serializer: KSerializer<T>, value: T, at: Long = clock()): Cached<T> {
        val entry = Cached(value, at)
        // Switched off while the answer was on its way: it must not come back to disk.
        if (allowed()) withContext(io) { cache.write(key, serializer, entry) }
        return entry
    }

    /** A clock that moved backwards (entry from the future) also counts as expired. */
    private fun within(fetchedAtMs: Long, ttlMs: Long): Boolean = clock() - fetchedAtMs in 0 until ttlMs

    companion object {
        private const val MINUTE = 60_000L
        private const val DAY = 24 * 60 * MINUTE
        /** An open page shows what it knows at once and asks again after this long. */
        const val GAME_TTL_MS = 60 * MINUTE
        const val INCOMPLETE_TTL_MS = 10 * MINUTE
        const val DEVICE_TTL_MS = 30 * DAY
        const val UNKNOWN_DEVICE_TTL_MS = 7 * DAY
        const val CONFIG_TTL_MS = 7 * DAY
        const val RATING_TTL_MS = DAY

        /** Without a connection an old rating is still better than none. */
        private const val RATING_KEPT_MS = 14 * DAY
        const val RETRY_MS = MINUTE
        private const val MAX_PAUSE_MS = 60 * MINUTE
        private const val DEVICE_KEY = CommunityCache.DEVICE
        private fun gameKey(steamAppId: String) = "game-$steamAppId"
    }
}
