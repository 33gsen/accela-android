package com.tachibanalabs.accela.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressNoticeGateTest {
    private var now = 5_000L
    private val gate = ProgressNoticeGate(clock = { now })
    private val notice = ProgressNotice(jobId = "1", title = "Hollow Knight", progress = 0.401f, detail = "Content 1 of 2", notificationsEnabled = true)

    @Test
    fun `a tick inside the same percent waits for the second to pass`() {
        assertTrue(gate.shouldSend(notice))
        now += 999
        assertFalse(gate.shouldSend(notice.copy(progress = 0.404f)))
        now += 1
        assertTrue(gate.shouldSend(notice.copy(progress = 0.404f)))
    }

    @Test
    fun `anything the user would notice is sent at once`() {
        listOf(
            notice.copy(progress = 0.41f),
            notice.copy(progress = null),
            notice.copy(detail = "Content 2 of 2"),
            notice.copy(title = "Hollow Knight · Update"),
            notice.copy(notificationsEnabled = false),
            notice.copy(jobId = "2"),
        ).forEach { news ->
            gate.reset()
            assertTrue(gate.shouldSend(notice))
            assertTrue("$news", gate.shouldSend(news))
        }
    }

    @Test
    fun `a skipped tick does not postpone the next one`() {
        assertTrue(gate.shouldSend(notice))
        now += 600
        assertFalse(gate.shouldSend(notice))
        now += 400
        assertTrue(gate.shouldSend(notice))
    }

    @Test
    fun `a new run reports its first tick`() {
        assertTrue(gate.shouldSend(notice))
        assertFalse(gate.shouldSend(notice))
        gate.reset()
        assertTrue(gate.shouldSend(notice))
    }
}
