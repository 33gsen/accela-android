package com.tachibanalabs.accela.ui.state

import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EngineTicksTest {
    private fun tick(done: Long, detail: String? = null, depots: Int? = null) =
        EngineEvent.Progress(bytesDone = done, bytesTotal = 100L, speedBps = 1L, detail = detail, depotsDone = depots)

    private fun phase(phase: JobPhase, detail: String) = EngineEvent.Phase(phase, progress = null, detail = detail)
    private fun log(message: String) = EngineEvent.Log("core", LogLevel.INFO, message)
    private val done = EngineEvent.Done("/games/x", goldbergApplied = true, steamlessApplied = false, finalBytes = 100L, elapsedMs = 1L)

    @Test
    fun `a flood becomes a few ticks and always ends on the last one`() = runTest {
        val seen = flow {
            (1L..100L).forEach {
                emit(tick(it))
                delay(10)
            }
        }.coalesceTicks(250).toList()
        // One second of ticks: the first, one per window and the last.
        assertEquals(1L, (seen.first() as EngineEvent.Progress).bytesDone)
        assertEquals(100L, (seen.last() as EngineEvent.Progress).bytesDone)
        assertTrue("${seen.size} ticks", seen.size in 4..6)
    }

    @Test
    fun `a stalled download still shows its latest number`() = runTest {
        val seen = mutableListOf<Pair<Long, Long>>()
        val run = launch {
            flow {
                emit(tick(1))
                emit(tick(2))
                delay(60_000)
            }.coalesceTicks(250).collect { seen += currentTime to (it as EngineEvent.Progress).bytesDone }
        }
        testScheduler.advanceTimeBy(1_000)
        assertEquals(listOf(0L to 1L, 250L to 2L), seen)
        run.cancel()
    }

    @Test
    fun `the speed falls to zero when nothing comes in and is back with the next byte`() = runTest {
        val seen = mutableListOf<Triple<Long, Long, Long>>()
        val run = launch {
            flow {
                emit(tick(1, detail = "Content 1 of 2"))
                delay(8_000)
                emit(tick(2))
                delay(5_000)
                emit(log("still trying"))
                delay(7_000)
                emit(tick(2))
                delay(1_000)
                emit(tick(3))
                emit(phase(JobPhase.STEAMLESS, "preparing"))
                delay(60_000)
            }.coalesceTicks(250, stallMs = 10_000).collect { if (it is EngineEvent.Progress) seen += Triple(currentTime, it.bytesDone, it.speedBps) }
        }
        testScheduler.advanceTimeBy(70_000)
        assertEquals(listOf(Triple(0L, 1L, 1L), Triple(8_000L, 2L, 1L), Triple(18_000L, 2L, 0L), Triple(20_000L, 2L, 0L), Triple(21_000L, 3L, 1L)), seen)
        run.cancel()
    }

    @Test
    fun `results and new phases are immediate and come after the waiting tick`() = runTest {
        val next = phase(JobPhase.STEAMLESS, "preparing")
        val seen = flowOf(tick(1), tick(2), tick(3), next, done).coalesceTicks(250).toList()
        assertEquals(listOf(tick(1), tick(3), next, done), seen)
        assertEquals("nothing waited for a window", 0L, currentTime)
    }

    @Test
    fun `the same phase repeating is a tick, a different one is not`() = runTest {
        val a1 = phase(JobPhase.LENDO_ZIP, "1")
        val a2 = phase(JobPhase.LENDO_ZIP, "2")
        val a3 = phase(JobPhase.LENDO_ZIP, "3")
        val b = phase(JobPhase.BAIXANDO, "go")
        assertEquals(listOf(a1, a3, b), flowOf(a1, a2, a3, b).coalesceTicks(250).toList())
    }

    @Test
    fun `log lines all pass, in order, without pushing ticks out`() = runTest {
        val seen = flowOf(tick(1), log("a"), tick(2), log("b"), tick(3), log("c")).coalesceTicks(250).toList()
        assertEquals(listOf(log("a"), log("b"), log("c")), seen.filterIsInstance<EngineEvent.Log>())
        assertEquals(listOf(tick(1), tick(3)), seen.filterIsInstance<EngineEvent.Progress>())
    }

    @Test
    fun `a merged tick keeps what only the skipped one said`() = runTest {
        val seen = flowOf(tick(1), tick(2, detail = "Content 2 of 3", depots = 1), tick(3)).coalesceTicks(250).toList()
        assertEquals(tick(3, detail = "Content 2 of 3", depots = 1), seen.last())
    }

    @Test
    fun `an engine crash reaches the collector as it is`() = runTest {
        try {
            flow {
                emit(tick(1))
                throw IOException("gone")
            }.coalesceTicks(250).collect()
            fail("expected the failure")
        } catch (e: IOException) {
            assertEquals("gone", e.message)
        }
    }

    /** Cancelling a job waits for the bridge's `finally` (it removes the partial folder). */
    @Test
    fun `cancelling waits for the engine's own cleanup`() = runTest {
        var cleaned = false
        val run = launch {
            flow {
                try {
                    emit(tick(1))
                    awaitCancellation()
                } finally {
                    cleaned = true
                }
            }.coalesceTicks(250).collect()
        }
        runCurrent()
        run.cancel()
        run.join()
        assertTrue(cleaned)
    }
}
