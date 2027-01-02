package com.tachibanalabs.accela.data.community

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Cache ages, offline behaviour, shared requests and the privacy switch, without a network. */
class CommunityRepositoryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val api = FakeApi()
    private var now = 1_000_000_000L
    private var on = true
    private val dir get() = File(tmp.root, "community")

    private fun repository(cache: CommunityCache = CommunityCache(dir)) =
        CommunityRepository(api, cache, scope, allowed = { on }, clock = { now }, io = Dispatchers.Default)

    @After
    fun tearDown() = scope.cancel()

    private fun test(block: suspend CoroutineScope.() -> Unit) = runBlocking { withTimeout(10_000) { block() } }

    private suspend fun failure(block: suspend () -> Unit): CommunityException {
        try {
            block()
        } catch (e: CommunityException) {
            return e
        }
        fail("expected a CommunityException")
        error("unreachable")
    }

    @Test
    fun `one refresh combines device, reports, dates and verdict, and is kept on disk`() = test {
        val game = repository().refreshGame("10", S25).value
        assertEquals(listOf("a", "b", "c"), game.reports.map { it.id })
        assertEquals(5L, game.reports.first().createdAtMs)
        assertEquals(VerdictScope.DEVICE, game.verdict?.scope)
        assertTrue(game.complete)
        assertTrue("verdict device=$S25_ID soc=null" in api.calls)

        // A new process reads the same answer without asking.
        val asked = api.calls.size
        val again = repository()
        assertEquals(game, again.cachedGame("10")?.value)
        assertEquals(S25_ID, again.cachedDevice(S25)?.exact?.id)
        assertEquals(asked, api.calls.size)
    }

    @Test
    fun `answers age, and the clock going back counts as old`() = test {
        val repo = repository()
        val entry = repo.refreshGame("10", S25)
        val device = repo.cachedDevice(S25)
        assertTrue(repo.isFresh(entry, device))
        now += CommunityRepository.GAME_TTL_MS - 1
        assertTrue(repo.isFresh(entry, device))
        now += 1
        assertFalse(repo.isFresh(entry, device))
        now = entry.fetchedAtMs - 1
        assertFalse(repo.isFresh(entry, device))
    }

    @Test
    fun `a verdict asked for another device is not reused`() = test {
        val repo = repository()
        val entry = repo.refreshGame("10", S25)
        assertFalse(repo.isFresh(entry, CommunityDevice()))
        assertFalse(repo.isFresh(entry, null))
        // Without reports there is no verdict that could be about someone else's device.
        assertTrue(repo.isFresh(Cached(CommunityGame("11"), now), null))
    }

    @Test
    fun `the device is asked about once a month, and again for a new phone`() = test {
        val repo = repository()
        repo.device(S25)
        repo.device(S25)
        assertEquals(1, api.count("recognize"))
        now += CommunityRepository.DEVICE_TTL_MS
        repo.device(S25)
        assertEquals(2, api.count("recognize"))
        repo.device(DeviceIdentity("AYN", "AYN Thor"))
        assertEquals(3, api.count("recognize"))
        assertTrue("only maker and model are sent", "recognize AYN/AYN Thor" in api.calls)
    }

    @Test
    fun `an ambiguous device asks by chip when the reports know that chip`() = test {
        api.onRecognize = { false to listOf(S25_DEVICE.copy(id = "x"), S25_DEVICE.copy(id = "y")) }
        repository().refreshGame("10", S25)
        assertTrue(api.calls.toString(), "verdict device=null soc=soc-elite" in api.calls)
    }

    @Test
    fun `without the device the reports still come, and are asked again soon`() = test {
        api.onRecognize = { offline() }
        val repo = repository()
        val entry = repo.refreshGame("10", S25)
        assertEquals(3, entry.value.reports.size)
        assertFalse(entry.value.complete)
        assertTrue(repo.isFresh(entry, null))
        now += CommunityRepository.INCOMPLETE_TTL_MS
        assertFalse(repo.isFresh(entry, null))
    }

    @Test
    fun `a missing verdict or date list does not hide the reports`() = test {
        api.onVerdict = { offline() }
        api.onReports = { offline() }
        val game = repository().refreshGame("10", S25).value
        assertEquals(listOf("a", "b"), game.reports.map { it.id })
        assertNull(game.verdict)
        assertFalse(game.complete)
    }

    @Test
    fun `a game without reports costs one question`() = test {
        api.onLookup = { GameLookup(CommunityGame(it)) }
        val repo = repository()
        assertEquals(0, repo.refreshGame("12", S25).value.total)
        assertEquals(0, api.count("verdict") + api.count("reports"))
    }

    @Test
    fun `offline keeps the old answer and does not insist`() = test {
        val repo = repository()
        val old = repo.refreshGame("10", S25)
        now += CommunityRepository.GAME_TTL_MS
        api.onLookup = { offline() }
        assertEquals(CommunityFailure.OFFLINE, failure { repo.refreshGame("10", S25) }.failure)
        assertEquals(old, repo.cachedGame("10"))

        assertEquals(CommunityFailure.OFFLINE, failure { repo.refreshGame("10", S25) }.failure)
        assertEquals("the second try waited", 2, api.count("lookup"))
        failure { repo.refreshGame("10", S25, force = true) }
        assertEquals("unless the user asked", 3, api.count("lookup"))
        now += CommunityRepository.RETRY_MS
        failure { repo.refreshGame("10", S25) }
        assertEquals(4, api.count("lookup"))
    }

    @Test
    fun `a 429 stops every question until the time given`() = test {
        val repo = repository()
        api.onLookup = { throw CommunityException(CommunityFailure.LIMITED, "slow down", retryAfterMs = 120_000) }
        assertEquals(CommunityFailure.LIMITED, failure { repo.refreshGame("10", S25) }.failure)
        val asked = api.calls.size
        api.onLookup = { GameLookup(CommunityGame(it)) }
        now += 119_000
        assertEquals(CommunityFailure.LIMITED, failure { repo.refreshGame("11", S25, force = true) }.failure)
        assertEquals(asked, api.calls.size)
        now += 1_000
        repo.refreshGame("11", S25)
    }

    @Test
    fun `two screens asking at once share one request`() = test {
        val gate = CompletableDeferred<Unit>()
        val lookup = api.onLookup
        api.onLookup = { gate.await(); lookup(it) }
        val repo = repository()
        val both = List(2) { async { repo.refreshGame("10", S25) } }
        while (api.count("lookup") == 0) delay(5)
        gate.complete(Unit)
        assertEquals(both[0].await(), both[1].await())
        assertEquals(1, api.count("lookup"))
        assertEquals(1, api.count("recognize"))
    }

    @Test
    fun `an answer is kept even when the screen that asked is gone`() = test {
        val gate = CompletableDeferred<Unit>()
        val lookup = api.onLookup
        api.onLookup = { gate.await(); lookup(it) }
        val repo = repository()
        val screen = launch { repo.refreshGame("10", S25) }
        while (api.count("lookup") == 0) delay(5)
        screen.cancelAndJoin()
        gate.complete(Unit)
        while (repo.cachedGame("10") == null) delay(5)
    }

    @Test
    fun `more reports extend the list without making it younger`() = test {
        api.onReports = { cursor -> if (cursor == null) ReportsPage(listOf(report("c", at = 4L)), "next") else ReportsPage(listOf(report("d", at = 1L)), cursor) }
        val repo = repository()
        val first = repo.refreshGame("10", S25)
        now += 5_000
        val more = repo.loadMore(first)
        assertEquals(listOf("a", "b", "c", "d"), more.value.reports.map { it.id })
        assertNull("a cursor that repeats itself is the end", more.value.nextCursor)
        assertEquals(first.fetchedAtMs, more.fetchedAtMs)
        assertEquals(more, repo.cachedGame("10"))
    }

    @Test
    fun `configuration is fetched once`() = test {
        api.onConfig = { """{"dxwrapper":"dxvk"}""" }
        val repo = repository()
        repeat(2) { assertEquals("""{"dxwrapper":"dxvk"}""", repo.gameNativeConfig("r1")) }
        assertEquals(1, api.count("config"))
    }

    // ---- privacy --------------------------------------------------------------------------------

    @Test
    fun `switched off nothing is asked`() = test {
        on = false
        val repo = repository()
        failure { repo.refreshGame("10", S25, force = true) }
        failure { repo.device(S25) }
        failure { repo.gameNativeConfig("r") }
        assertEquals(emptyList<String>(), api.calls)
    }

    @Test
    fun `switching off stops what is running and erases what was saved`() = test {
        val repo = repository()
        repo.refreshGame("10", S25)
        api.onLookup = { awaitCancellation() }
        val waiting = launch { runCatching { repo.refreshGame("11", S25) } }
        while (api.count("lookup") < 2) delay(5)
        on = false
        repo.clear()
        waiting.join()
        assertFalse(dir.exists())
        assertNull(repo.cachedGame("10"))

        // Back on, the interrupted game can be asked about again.
        on = true
        api.onLookup = { GameLookup(CommunityGame(it)) }
        assertNotNull(repo.refreshGame("11", S25))
    }

    // ---- files ----------------------------------------------------------------------------------

    @Test
    fun `old games are pruned, the device is not`() = test {
        val cache = CommunityCache(dir, maxFiles = 4)
        val repo = repository(cache)
        api.onLookup = { GameLookup(CommunityGame(it)) }
        repo.device(S25)
        File(dir, "device.json").setLastModified(1_000)
        repeat(8) { i ->
            repo.refreshGame("${100 + i}", S25)
            File(dir, "game-${100 + i}.json").setLastModified(10_000L * (i + 1))
        }
        assertEquals(4, dir.listFiles()!!.size)
        assertNotNull(repo.cachedDevice(S25))
        assertNotNull(repo.cachedGame("107"))
        assertNull(repo.cachedGame("100"))
    }

    @Test
    fun `a damaged file counts as missing`() = test {
        val repo = repository()
        repo.refreshGame("10", S25)
        File(dir, "game-10.json").writeText("{\"schema\":1,")
        assertNull(repo.cachedGame("10"))
    }

    @Test
    fun `many games are rated a hundred at a time, once a day, and silence is remembered`() = test {
        api.onRatings = { ids -> ids.filter { it == "7" }.associateWith { CommunityVerdict(VerdictScope.DEVICE, 2, 3) } }
        val ids = (1..230).map(Int::toString)
        val ratings = repository().ratings(ids, S25)
        assertEquals(3, api.count("ratings"))
        assertTrue("ratings 100 device=$S25_ID soc=null" in api.calls)
        assertEquals(2, ratings["7"]?.rank)
        assertEquals(null, ratings.getValue("8").rank)

        // A new process: only the game that wasn't there yet is asked about.
        now += 60_000
        val again = repository()
        assertEquals(ratings, again.cachedRatings(S25))
        again.ratings(ids + "900", S25)
        assertTrue("ratings 1 device=$S25_ID soc=null" in api.calls)

        now += CommunityRepository.RATING_TTL_MS
        again.ratings(ids, S25)
        assertEquals(7, api.count("ratings"))
    }

    @Test
    fun `what was answered before it stopped counts, and the rest is asked the next time`() = test {
        val ids = (1..230).map(Int::toString)
        api.onRatings = { some -> if ("150" in some) throw CommunityException(CommunityFailure.LIMITED, "slow down") else emptyMap() }
        val repository = repository()
        assertEquals(100, repository.ratings(ids, S25).size)
        api.onRatings = { emptyMap() }
        assertEquals(230, repository.ratings(ids, S25).size)
        assertTrue("ratings 30 device=$S25_ID soc=null" in api.calls)
        assertEquals(4, api.count("ratings"))
    }

    @Test
    fun `a category adds its games to the ones Home knows`() = test {
        val repository = repository()
        api.onRatings = { ids -> ids.associateWith { CommunityVerdict(VerdictScope.DEVICE, 1, 3) } }
        repository.ratings(listOf("1", "2"), S25)
        assertEquals(setOf("3"), repository.ratings(listOf("3"), S25).keys)
        assertEquals(setOf("1", "2", "3"), repository.cachedRatings(S25).keys)
    }

    @Test
    fun `ratings belong to one device and go away with the switch`() = test {
        val repository = repository()
        repository.ratings(listOf("1"), S25)
        repository.clear()
        assertEquals(emptyMap<String, GameRating>(), repository.cachedRatings(S25))
        on = false
        failure { repository.ratings(listOf("1"), S25) }
        assertEquals(1, api.count("ratings"))
    }
}
