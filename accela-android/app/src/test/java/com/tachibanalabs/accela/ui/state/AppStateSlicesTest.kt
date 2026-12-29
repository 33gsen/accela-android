package com.tachibanalabs.accela.ui.state

import com.tachibanalabs.accela.ui.i18n.Phrase
import com.tachibanalabs.accela.ui.library.LibraryUpdates
import com.tachibanalabs.accela.ui.stage.sameWhileHidden
import com.tachibanalabs.accela.ui.stage.toPalcoUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppStateSlicesTest {
    private val update = JobUpdate(fromBuild = "1", toBuild = "2", availableDepotIds = emptyList(), keepSteamless = false)

    private fun running(progress: Float, bytes: Long = 0L, updating: String? = null) = QueueJob(
        id = "1",
        fileName = "10.zip",
        displayName = "Hollow Knight",
        appId = "10",
        phase = JobPhase.BAIXANDO,
        progress = progress,
        bytesDone = bytes,
        speedBps = bytes,
        detail = "chunk $bytes",
        status = JobStatus.RUNNING,
        destinationOverride = updating,
        update = update.takeIf { updating != null },
    )

    private val before = AppUiState(jobs = listOf(running(0.400f, 40L)), storageFreeBytes = 10L, versionName = "1.6.0")
    private val after = before.copy(jobs = listOf(running(0.404f, 41L)))

    @Test
    fun `a download tick only wakes the pages that show it`() {
        assertNotEquals(before, after)
        assertEquals(before.forShell(), after.forShell())
        assertEquals(before.forSearch(), after.forSearch())
        assertEquals(before.forSettings(), after.forSettings())
        assertNotEquals(before.forHome(), after.forHome())
        assertNotEquals(before.forStatus(), after.forStatus())
    }

    @Test
    fun `an update that downloads never wakes the shell`() {
        fun at(bytes: Long) = before.copy(
            appUpdate = AppUpdateState(AppUpdatePhase.Downloading(bytes, 100L), newer = true, moment = AppUpdateMoment.UPDATE),
        )
        assertEquals(at(1L).forShell(), at(2L).forShell())
        assertEquals(at(1L).forHome(), at(2L).forHome())
        assertEquals(at(1L).forSearch(), at(2L).forSearch())
        assertEquals(at(1L).forStatus(), at(2L).forStatus())
        assertEquals("Settings shows it", at(1L).appUpdate, at(1L).forSettings().appUpdate)

        val open = at(1L).forShell()
        assertEquals(AppUpdateMoment.UPDATE, open.updateMoment)
        assertNotEquals("opening and closing do", before.forShell(), open)
        val waiting = before.copy(appUpdate = AppUpdateState(waiting = AppUpdateMoment.WHATS_NEW))
        assertEquals(AppUpdateMoment.WHATS_NEW, waiting.forShell().updateWaiting)
    }

    @Test
    fun `the destination volume reaches the pages that show it and only them`() {
        val card = before.copy(destination = DestinationState("SD card", removable = true), storageFreeBytes = 5L, storageTotalBytes = 9L)
        for (page in listOf(card.forSettings(), card.forStatus())) {
            assertEquals(card.destination, page.destination)
            assertEquals("SD card · 5 B free of 9 B", StorageCopy.space(page))
        }
        assertEquals(before.forHome(), card.forHome())
        assertEquals(before.forSearch(), card.forSearch())
        val gone = card.copy(destination = DestinationState(missing = true), storageFreeBytes = null, storageTotalBytes = null)
        assertEquals("SD card not found", StorageCopy.space(gone.forSettings()))
    }

    @Test
    fun `typing a search only wakes Search`() {
        val typed = before.copy(hubcap = before.hubcap.copy(query = "hollow"))
        assertNotEquals(before.forSearch(), typed.forSearch())
        assertEquals(before.forShell(), typed.forShell())
        assertEquals(before.forHome(), typed.forHome())
        assertEquals(before.forSettings(), typed.forSettings())
        assertEquals(before.forStatus(), typed.forStatus())
    }

    @Test
    fun `slices keep what their pages read`() {
        val account = HubcapAccount(status = HubcapStatus.ONLINE, username = "lain")
        val full = before.copy(
            hubcap = before.hubcap.copy(account = account, testState = TestState.ERROR, testMessage = Phrase("no", "não")),
            lastFinished = running(1f).copy(id = "0", status = JobStatus.FAILED),
        )
        assertEquals(full.homeMode, full.forHome().homeMode)
        assertEquals(full.jobs, full.forHome().jobs)
        assertEquals(full.lastFinished, full.forHome().lastFinished)
        assertTrue(full.forSettings().hasActive)
        assertEquals(10L, full.forSettings().storageFreeBytes)
        assertEquals(account, full.forSettings().hubcap.account)
        assertEquals(TestState.ERROR, full.forSettings().hubcap.testState)
        assertEquals(Phrase("no", "não"), full.forSettings().hubcap.testMessage)
        assertEquals(full.hubcap, full.forSearch().hubcap)
        assertEquals(full.activeJob, full.forStatus().activeJob)
        assertEquals(account, full.forStatus().hubcap.account)
        assertEquals(1, full.forShell().queueCount)
        assertEquals(full.statusTone, full.forShell().statusTone)
    }

    @Test
    fun `Search shows the same version line from its slice as from the whole state`() {
        for (percent in 0..100) {
            val state = AppUiState(jobs = listOf(running(percent / 100f, 5L, updating = "/games/hk")))
            val whole = LibraryUpdates.from(state).view("/games/hk")
            assertEquals(whole, LibraryUpdates.from(state.forSearch()).view("/games/hk"))
            // A whole percent stays that percent, however often it is rounded.
            assertEquals(percent / 100f, whole.progress!!, 0f)
        }
        val stopped = AppUiState(lastFinished = running(0.4f, updating = "/games/hk").copy(status = JobStatus.FAILED, errorTitle = "Stopped"))
        assertEquals(LibraryUpdates.from(stopped).stopped, LibraryUpdates.from(stopped.forSearch()).stopped)
    }

    @Test
    fun `a hidden Home ignores ticks but not news`() {
        fun AppUiState.stage() = toPalcoUiState(libraryFocus = null, depotSelection = null, hubcapFocus = null)
        assertTrue(before.sameWhileHidden(after))
        assertTrue(before.stage().sameWhileHidden(after.stage()))

        val news = listOf(
            before.copy(jobs = emptyList()),
            before.copy(jobs = before.jobs.map { it.copy(phase = JobPhase.STEAMLESS) }),
            before.copy(jobs = emptyList(), lastFinished = running(1f).copy(status = JobStatus.DONE)),
        )
        news.forEach {
            assertFalse(before.sameWhileHidden(it))
            assertFalse(before.stage().sameWhileHidden(it.stage()))
        }
    }
}
