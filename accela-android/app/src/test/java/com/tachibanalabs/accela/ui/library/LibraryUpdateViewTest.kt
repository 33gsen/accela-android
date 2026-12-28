package com.tachibanalabs.accela.ui.library

import com.tachibanalabs.accela.data.GameVersion
import com.tachibanalabs.accela.data.UpdateDepot
import com.tachibanalabs.accela.data.UpdatePlan
import com.tachibanalabs.accela.data.UpdateState
import com.tachibanalabs.accela.data.UpdateUnknown
import com.tachibanalabs.accela.ui.i18n.AppLanguage
import com.tachibanalabs.accela.ui.i18n.AppText
import com.tachibanalabs.accela.ui.state.HubcapErrorKind
import com.tachibanalabs.accela.ui.state.HubcapResult
import com.tachibanalabs.accela.ui.state.JobStatus
import com.tachibanalabs.accela.ui.state.JobUpdate
import com.tachibanalabs.accela.ui.state.QueueJob
import com.tachibanalabs.accela.ui.state.UpdateFailure
import com.tachibanalabs.accela.ui.state.UpdatePreparation
import com.tachibanalabs.accela.ui.state.UpdatesUiState
import com.tachibanalabs.accela.ui.state.approxSize
import com.tachibanalabs.accela.data.SteamAppInfo
import com.tachibanalabs.accela.data.SteamDepot
import com.tachibanalabs.accela.data.SteamManifest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LibraryUpdateViewTest {

    private val before = AppText.language

    @Before
    fun english() {
        AppText.setLanguageForTest(AppLanguage.EN)
    }

    @After
    fun restore() {
        AppText.setLanguageForTest(before)
    }

    private val day = 1774597047L // 27 Mar 2026 UTC
    private val plan = UpdatePlan("10", "100", "200", listOf(UpdateDepot("11", "b", "a", 10L, 2L * 1024 * 1024 * 1024)))
    private val available = GameVersion(UpdateState.Available(plan), "100", "200", day, 1L)
    private val job = QueueJob("j", "z.zip", "Game", update = JobUpdate("100", "200"), destinationOverride = "/g")

    @Test
    fun availableShowsBothBuildsTheDateAndTheDownload() {
        val view = UpdateView.of(available)
        assertEquals(UpdateTone.AVAILABLE, view.tone)
        assertTrue(view.builds!!.startsWith("Build 100 → 200 · Mar 2"))
        assertEquals("Downloads up to ≈ 2.0 GB", view.note)
        assertEquals(UpdateAction.UPDATE, view.action)
    }

    @Test
    fun portugueseIsComplete() {
        AppText.setLanguageForTest(AppLanguage.PT_BR)
        val view = UpdateView.of(available)
        assertEquals("Atualização disponível", view.title)
        assertEquals("Baixa até ≈ 2,0 GB", view.note)
        assertTrue(view.builds!!.endsWith("/03/2026"))
    }

    @Test
    fun theDateOnlyAppearsNextToItsOwnBuild() {
        assertEquals("Build 100", UpdateView.builds(GameVersion(UpdateState.UpToDate, "100", "200", day)))
        assertTrue(UpdateView.builds(GameVersion(UpdateState.UpToDate, "200", "200", day))!!.startsWith("Build 200 · "))
        assertTrue(UpdateView.builds(GameVersion(UpdateState.UpToDate, null, "200", day))!!.startsWith("Latest build 200"))
        assertNull(UpdateView.builds(GameVersion()))
    }

    @Test
    fun liveWorkWinsOverTheComparison() {
        val failure = UpdateFailure("No", "why")
        val preparing = UpdatePreparation("/g", 0.4f)
        val running = UpdateView.of(available, job.copy(status = JobStatus.RUNNING, progress = 0.42f), preparing, failure)
        assertEquals("Updating · 42%", running.title)
        assertNull(running.action)
        assertEquals("Waiting in the queue", UpdateView.of(available, job).title)
        val fetching = UpdateView.of(available, preparing = preparing, failure = failure)
        assertEquals(UpdateAction.CANCEL, fetching.action)
        assertEquals(0.4f, fetching.progress)
        assertEquals("No", UpdateView.of(available, failure = failure).title)
    }

    @Test
    fun eachFailureOffersTheStepThatFixesIt() {
        fun action(kind: HubcapErrorKind) = UpdateView.of(available, failure = UpdateFailure("t", "b", kind)).action
        assertEquals(UpdateAction.VERIFY, action(HubcapErrorKind.CLOUDFLARE))
        assertEquals(UpdateAction.OPEN_SETTINGS, action(HubcapErrorKind.MISSING_KEY))
        assertEquals(UpdateAction.OPEN_SETTINGS, action(HubcapErrorKind.UNAUTHORIZED))
        assertEquals(UpdateAction.RETRY, action(HubcapErrorKind.RATE_LIMITED))
        assertEquals(UpdateAction.RETRY, action(HubcapErrorKind.NONE))
    }

    @Test
    fun unknownsAreExplainedAndOfferNothing() {
        UpdateUnknown.entries.forEach { reason ->
            val view = UpdateView.of(GameVersion(UpdateState.Unknown(reason)))
            assertNull(view.action)
            assertEquals(reason == UpdateUnknown.NOT_CHECKED, view.note == null)
        }
    }

    @Test
    fun pillSummarizesTheLibrary() {
        assertEquals("Check for updates", updatesSummary(UpdatesUiState()))
        assertEquals("Checking for updates", updatesSummary(UpdatesUiState(checking = true)))
        assertEquals("Couldn't check for updates", updatesSummary(UpdatesUiState(checkFailed = true)))
        assertEquals("No updates found", updatesSummary(UpdatesUiState(lastCheckedAtMs = 1L)))
    }

    @Test
    fun aGameBeingUpdatedIsLocked() {
        val updates = LibraryUpdates(ui = UpdatesUiState(preparing = UpdatePreparation("/p")), jobs = mapOf("/g" to job))
        assertTrue(updates.locked("/g"))
        assertTrue(updates.locked("/p"))
        assertFalse(updates.locked("/other"))
    }

    @Test
    fun jobLabelsNameTheUpdateAndTheNewBuild() {
        assertEquals("Updating Game", job.titleLabel)
        assertEquals("Build 100 → 200", job.updateLabel)
        assertEquals("Updated to build 200", job.copy(status = JobStatus.DONE).doneLabel)
        assertEquals("Game", job.copy(status = JobStatus.DONE).titleLabel)
        assertEquals("Build 200", job.copy(update = JobUpdate("200", "200")).updateLabel)
        assertEquals("Game", job.copy(update = null).titleLabel)
        assertNull(job.copy(update = null).updateLabel)
    }

    @Test
    fun searchResultsShowTheRealSizeOrNothing() {
        val result = HubcapResult("10", "Game", "", "")
        val info = SteamAppInfo("10", buildId = "200", depots = listOf(SteamDepot("11", os = listOf("windows"), manifest = SteamManifest("a", 5261334938L))))
        assertEquals(approxSize(5261334938L), result.withSteam(info).sizeLabel)
        assertEquals("≈ 4.9 GB", result.withSteam(info).sizeLabel)
        assertEquals("", result.withSteam(null).sizeLabel)
        assertEquals("", result.withSteam(SteamAppInfo("10")).sizeLabel)
    }
}
