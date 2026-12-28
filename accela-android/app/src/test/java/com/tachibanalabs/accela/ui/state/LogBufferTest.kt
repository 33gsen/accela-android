package com.tachibanalabs.accela.ui.state

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LogBufferTest {
    private fun line(id: Long) = LogLine(id = id, time = "20:43:01", module = "core", level = LogLevel.INFO, message = "line $id")
    private fun List<LogLine>.ids() = map { it.id }

    @Test
    fun `the first line shows at once and a burst arrives together`() = runTest {
        val buffer = LogBuffer(backgroundScope, publishEveryMs = 100)
        val published = mutableListOf<List<LogLine>>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { buffer.lines.drop(1).toList(published) }

        (1L..50L).forEach { buffer.append(line(it)) }
        assertEquals(listOf(listOf(1L)), published.map { it.ids() })

        advanceTimeBy(101)
        assertEquals(2, published.size)
        assertEquals((1L..50L).toList(), published.last().ids())
    }

    @Test
    fun `copying never misses a line that is still waiting to be drawn`() = runTest {
        val buffer = LogBuffer(backgroundScope, publishEveryMs = 100)
        (1L..3L).forEach { buffer.append(line(it)) }
        assertEquals(listOf(1L), buffer.lines.value.ids())
        assertEquals(listOf(1L, 2L, 3L), buffer.snapshot().ids())
    }

    @Test
    fun `after a pause the next line is immediate again`() = runTest {
        val buffer = LogBuffer(backgroundScope, publishEveryMs = 100)
        buffer.append(line(1))
        advanceTimeBy(500)
        runCurrent()
        buffer.append(line(2))
        assertEquals(listOf(1L, 2L), buffer.lines.value.ids())
    }

    @Test
    fun `only the newest lines are kept`() = runTest {
        val buffer = LogBuffer(backgroundScope, capacity = 3, publishEveryMs = 100)
        (1L..5L).forEach { buffer.append(line(it)) }
        advanceTimeBy(101)
        assertEquals(listOf(3L, 4L, 5L), buffer.snapshot().ids())
        assertEquals(listOf(3L, 4L, 5L), buffer.lines.value.ids())
    }

    @Test
    fun `clearing wins over a burst that was waiting`() = runTest {
        val buffer = LogBuffer(backgroundScope, publishEveryMs = 100)
        buffer.append(line(1))
        buffer.append(line(2))
        buffer.clear()
        assertTrue(buffer.isEmpty)
        advanceTimeBy(500)
        advanceUntilIdle()
        assertTrue(buffer.lines.value.isEmpty())
    }
}
