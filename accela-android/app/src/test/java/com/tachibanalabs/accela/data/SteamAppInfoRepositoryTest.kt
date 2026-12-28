package com.tachibanalabs.accela.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class SteamAppInfoRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private var now = 1_000_000L
    private val calls = mutableListOf<List<String>>()
    private var answer: suspend (List<String>) -> SteamInfoBatch = { ids -> SteamInfoBatch(ids.associateWith { SteamAppInfo(it, buildId = "1") }) }

    private val file by lazy { File(tmp.root, "steam/cache.json") }

    private fun TestScope.repo() = SteamAppInfoRepository(
        cacheFile = file,
        source = { ids -> calls += ids; answer(ids) },
        ttlMs = 1_000L,
        clock = { now },
        io = UnconfinedTestDispatcher(testScheduler),
    )

    @Test
    fun fetchesOnceUntilTheAnswerExpires() = runTest {
        val repo = repo()
        repo.load(listOf("1", "2", "2", " ", "abc"))
        repo.load(listOf("1", "2"))
        assertEquals(listOf(listOf("1", "2")), calls)
        assertTrue(repo.isFresh("1"))
        now += 1_000L
        assertFalse(repo.isFresh("1"))
        repo.load(listOf("1"))
        assertEquals(2, calls.size)
        // A clock that went back does not keep an entry alive forever.
        now -= 500_000L
        assertFalse(repo.isFresh("1"))
    }

    @Test
    fun forceRefetchesFreshEntries() = runTest {
        val repo = repo()
        repo.load(listOf("1"))
        now += 10L
        repo.load(listOf("1"), force = true)
        assertEquals(2, calls.size)
    }

    @Test
    fun overlappingRequestsShareOneLookup() = runTest {
        val gate = CompletableDeferred<Unit>()
        answer = { ids -> gate.await(); SteamInfoBatch(ids.associateWith { SteamAppInfo(it) }) }
        val repo = repo()
        val a = async { repo.load(listOf("1", "2")) }
        runCurrent()
        val b = async { repo.load(listOf("2", "3")) }
        runCurrent()
        gate.complete(Unit)
        assertNull(a.await().failure)
        assertNull(b.await().failure)
        assertEquals(listOf(listOf("1", "2"), listOf("3")), calls)
    }

    @Test
    fun aCallerThatLeavesDoesNotLoseTheAnswer() = runTest {
        val gate = CompletableDeferred<Unit>()
        answer = { ids -> gate.await(); SteamInfoBatch(ids.associateWith { SteamAppInfo(it) }) }
        val repo = repo()
        val job = launch { repo.load(listOf("1")) }
        runCurrent()
        job.cancel()
        gate.complete(Unit)
        job.join()
        assertNotNull(repo.apps.value["1"])
    }

    @Test
    fun offlineKeepsOldAnswersAndReportsTheFailure() = runTest {
        val repo = repo()
        repo.load(listOf("1"))
        now += 5_000L
        answer = { throw SteamInfoException("E_STEAM", "offline") }
        val result = repo.load(listOf("1", "2"))
        assertEquals("E_STEAM", result.failure?.code)
        assertEquals(setOf("1", "2"), result.failedIds)
        assertEquals("1", repo.apps.value["1"]?.info?.buildId)
        assertNull(repo.apps.value["2"])
    }

    @Test
    fun onlyPermanentErrorsAreCached() = runTest {
        answer = {
            SteamInfoBatch(
                apps = mapOf("1" to SteamAppInfo("1")),
                errors = mapOf("2" to SteamInfoError("E_APPINFO", "none"), "3" to SteamInfoError("E_STEAM", "timeout")),
            )
        }
        val repo = repo()
        val result = repo.load(listOf("1", "2", "3"))
        assertEquals(setOf("3"), result.failedIds)
        assertNotNull(result.failure)
        assertTrue(repo.isFresh("2"))
        assertNull(repo.apps.value["2"]?.info)
        assertFalse(repo.isFresh("3"))
    }

    @Test
    fun survivesARestartAndADamagedFile() = runTest {
        repo().load(listOf("1"))
        val again = repo()
        again.restore()
        assertEquals("1", again.apps.value["1"]?.info?.buildId)
        again.load(listOf("1"))
        assertEquals(1, calls.size)

        file.writeText("{\"schema\":1,\"apps\":{\"5\":\"junk\",\"6\":{\"fetched_at\":3}}}")
        val partial = repo().also { it.restore() }
        assertEquals(setOf("6"), partial.apps.value.keys)
        file.writeText("not json")
        assertTrue(repo().also { it.restore() }.apps.value.isEmpty())
    }

    @Test
    fun largeLibrariesAreSplitInBatches() = runTest {
        repo().load((1..150).map { it.toString() })
        assertEquals(listOf(100, 50), calls.map { it.size })
    }
}
