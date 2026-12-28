package com.tachibanalabs.accela.ui.stage

import com.tachibanalabs.accela.data.GameVersion
import com.tachibanalabs.accela.data.InstalledGame
import com.tachibanalabs.accela.data.UpdateDepot
import com.tachibanalabs.accela.data.UpdatePlan
import com.tachibanalabs.accela.data.UpdateState
import com.tachibanalabs.accela.ui.i18n.AppLanguage
import com.tachibanalabs.accela.ui.i18n.AppText
import com.tachibanalabs.accela.ui.library.UpdateAction
import com.tachibanalabs.accela.ui.library.UpdateTone
import com.tachibanalabs.accela.ui.state.AppUiState
import com.tachibanalabs.accela.ui.state.GameUpdateRow
import com.tachibanalabs.accela.ui.state.HubcapErrorKind
import com.tachibanalabs.accela.ui.state.HubcapResult
import com.tachibanalabs.accela.ui.state.JobStatus
import com.tachibanalabs.accela.ui.state.JobUpdate
import com.tachibanalabs.accela.ui.state.QueueJob
import com.tachibanalabs.accela.ui.state.UpdateFailure
import com.tachibanalabs.accela.ui.state.UpdatePreparation
import com.tachibanalabs.accela.ui.state.UpdatesUiState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FocusVersionTest {

    private val before = AppText.language

    @Before
    fun english() = AppText.setLanguageForTest(AppLanguage.EN)

    @After
    fun restore() = AppText.setLanguageForTest(before)

    private val day = 1774597047L // 27 Mar 2026 UTC
    private val gib = 1024L * 1024 * 1024
    private val plan = UpdatePlan("10", "100", "200", listOf(UpdateDepot("11", "b", "a", 4 * gib, 2 * gib)))
    private val outdated = GameVersion(UpdateState.Available(plan), "100", "200", day)
    private val current = GameVersion(UpdateState.UpToDate, "200", "200", day)
    private val job = QueueJob("j", "10.zip", "Game", appId = "10", update = JobUpdate("100", "200"), destinationOverride = "/g")
    private val owned = PalcoLibraryFocus(gameName = "Game", appId = "10", path = "/g")
    private val hubcap = HubcapResult("10", "Game", "≈ 4.0 GB", "", downloaded = true, buildId = "200", buildDateSec = day).toPalcoFocus()

    private fun row(version: GameVersion, path: String = "/g", appId: String? = "10", name: String = "Game") =
        GameUpdateRow(InstalledGame(path = path, name = name, appId = appId), version)

    private fun app(version: GameVersion = outdated, jobs: List<QueueJob> = emptyList(), last: QueueJob? = null, ui: (UpdatesUiState) -> UpdatesUiState = { it }) =
        AppUiState(jobs = jobs, lastFinished = last, updates = ui(UpdatesUiState(rows = listOf(row(version)))))

    private fun AppUiState.cta() = withVersion(owned).let { FocusCtaPolicy.library(it.ready, it.version.update) }
    private fun AppUiState.view() = withVersion(owned).version.let { updateCtaView(cta(), it) }

    // ---- What the button is --------------------------------------------------------------------

    @Test
    fun `the main action follows the update from offer to result`() {
        assertEquals(FocusCta.UPDATE, app().cta())
        assertEquals(FocusCta.UPDATE_FETCHING, app { it.copy(preparing = UpdatePreparation("/g", 0.4f)) }.cta())
        assertEquals(FocusCta.UPDATING, app(jobs = listOf(job)).cta())
        assertEquals(FocusCta.UPDATING, app(jobs = listOf(job.copy(status = JobStatus.RUNNING))).cta())
        assertEquals(FocusCta.UPDATE_FAILED, app { it.copy(failures = mapOf("/g" to UpdateFailure("t", "b"))) }.cta())
        assertEquals(FocusCta.PLAY, app(current).cta())
        assertEquals(FocusCta.PLAY, app(GameVersion()).cta())
    }

    @Test
    fun `search offers the update only for an installed game`() {
        val view = app().withVersion(hubcap).version.update
        assertEquals(FocusCta.UPDATE, FocusCtaPolicy.hubcap("10", downloaded = true, manifestAvailable = true, fetch = null, update = view))
        assertEquals(FocusCta.DOWNLOAD, FocusCtaPolicy.hubcap("10", downloaded = false, manifestAvailable = true, fetch = null, update = view))
        val fetch = PalcoManifestFetch("10", PalcoManifestFetch.Stage.FETCHING)
        assertEquals(FocusCta.FETCHING, FocusCtaPolicy.hubcap("10", downloaded = true, manifestAvailable = true, fetch = fetch, update = view))
    }

    @Test
    fun `an update waits for its turn and running work swallows taps`() {
        assertTrue(FocusCtaPolicy.acceptsTap(FocusCta.UPDATE, otherFetchInFlight = false))
        assertFalse(FocusCtaPolicy.acceptsTap(FocusCta.UPDATE, otherFetchInFlight = true))
        assertFalse(FocusCtaPolicy.acceptsTap(FocusCta.UPDATE_FETCHING, otherFetchInFlight = false))
        assertFalse(FocusCtaPolicy.acceptsTap(FocusCta.UPDATING, otherFetchInFlight = false))
        assertEquals(0.4f, FocusCtaPolicy.fill(FocusCta.UPDATING, 0.4f))
        assertNull(FocusCtaPolicy.fill(FocusCta.UPDATE, 0.4f))
    }

    @Test
    fun `the resting action stays one tap away and the fetch can be cancelled`() {
        fun side(cta: FocusCta, resting: FocusSide?) = FocusCtaPolicy.side(cta, hasTrailer = true, resting = resting)
        assertEquals(FocusSide.PLAY, side(FocusCta.UPDATE, FocusSide.PLAY))
        assertEquals(FocusSide.LIBRARY, side(FocusCta.UPDATE_FAILED, FocusSide.LIBRARY))
        assertEquals(FocusSide.TRAILER, side(FocusCta.UPDATE, null))
        assertEquals(FocusSide.CANCEL_UPDATE, side(FocusCta.UPDATE_FETCHING, FocusSide.PLAY))
        assertEquals(FocusSide.TRAILER, side(FocusCta.PLAY, FocusSide.PLAY))
    }

    // ---- What it says --------------------------------------------------------------------------

    @Test
    fun `the offer names both builds and the download`() {
        val state = app()
        val view = state.view()
        assertEquals("Update", view.label)
        assertTrue(view.caption.startsWith("Build 100 → 200"))
        assertTrue(view.caption.endsWith("Downloads up to ≈ 2.0 GB"))
        assertEquals("Build 100 → 200\nDownloads up to ≈ 2.0 GB", updateStageCaption(FocusCta.UPDATE, state.withVersion(owned).version, view))
        AppText.setLanguageForTest(AppLanguage.PT_BR)
        assertEquals("Atualizar", app().view().label)
        assertTrue(app().view().caption.endsWith("Baixa até ≈ 2,0 GB"))
    }

    @Test
    fun `progress is in the button while the update is fetched and installed`() {
        assertEquals("Fetching · 40%", app { it.copy(preparing = UpdatePreparation("/g", 0.4f)) }.view().label)
        assertEquals("Preparing", app { it.copy(preparing = UpdatePreparation("/g")) }.view().label)
        assertEquals("In your queue", app(jobs = listOf(job)).view().label)
        assertEquals("Updating · 42%", app(jobs = listOf(job.copy(status = JobStatus.RUNNING, progress = 0.42f))).view().label)
    }

    @Test
    fun `a failed start offers the step that fixes it`() {
        fun label(kind: HubcapErrorKind) = app { it.copy(failures = mapOf("/g" to UpdateFailure("t", "b", kind))) }.view().label
        assertEquals("Open verification", label(HubcapErrorKind.CLOUDFLARE))
        assertEquals("Open Settings", label(HubcapErrorKind.MISSING_KEY))
        assertEquals("Try again", label(HubcapErrorKind.NONE))
    }

    @Test
    fun `an update that stopped halfway says so until the game is current`() {
        val stopped = job.copy(status = JobStatus.CANCELLED, errorTitle = "Update cancelled", errorMessage = "Incomplete.")
        assertEquals(FocusCta.UPDATE_FAILED, app(last = stopped).cta())
        assertEquals("Try again", app(last = stopped).view().label)
        assertEquals("Update cancelled · Incomplete.", app(last = stopped).view().caption)
        assertEquals(FocusCta.PLAY, app(current, last = stopped).cta())
        // Another game's trouble, or a plain download that failed, is not about this version.
        assertEquals(FocusCta.UPDATE, app(last = stopped.copy(destinationOverride = "/other")).cta())
        assertEquals(FocusCta.UPDATE, app(last = stopped.copy(update = null)).cta())
        // Retrying replaces the message with the live work.
        assertEquals(FocusCta.UPDATING, app(jobs = listOf(job), last = stopped).cta())
    }

    @Test
    fun `a quiet version is one calm line`() {
        assertEquals("Up to date · Build 200", installedVersionLine(app(current).withVersion(owned).version))
        assertEquals("Build 100", installedVersionLine(PalcoGameVersion(installedBuild = "100")))
        assertNull(installedVersionLine(PalcoGameVersion()))
    }

    // ---- Size and tiles ------------------------------------------------------------------------

    @Test
    fun `the size is the game's and is left out while unknown`() {
        val fresh = hubcap.copy(downloaded = false)
        assertEquals("≈ 4.0 GB · Build 200", downloadLine(fresh))
        assertEquals("Build 200", downloadLine(fresh.copy(sizeLabel = "")))
        assertEquals("", downloadLine(PalcoHubcapFocus("10", "Game")))
        val sizeTile = hubcapSpecs(fresh).first()
        assertEquals("Game size", sizeTile.label)
        assertEquals("≈ 4.0 GB", sizeTile.value)
        assertEquals("—", hubcapSpecs(fresh.copy(sizeLabel = "")).first().value)
        assertEquals("—", librarySpecs(owned).first().value)
    }

    @Test
    fun `tiles show the same build once and never invent one`() {
        fun values(v: PalcoGameVersion) = versionSpecs(v).map { it.label to it.value }
        val same = values(app(current).withVersion(owned).version)
        assertEquals(listOf("Installed build" to "200", "Version" to "Up to date"), same.take(2))
        assertEquals("Build date", same[2].first)
        val behind = values(app().withVersion(owned).version)
        assertEquals(listOf("Installed build" to "100", "Latest build" to "200"), behind.take(2))
        assertEquals(listOf("Installed build" to "—", "Latest build" to "—"), values(PalcoGameVersion()))
        // A date without its build would be about nothing.
        assertEquals(2, values(PalcoGameVersion(latestAtSec = day)).size)
    }

    @Test
    fun `tiles never leave a lonely one in a row of four`() {
        assertEquals(3, specColumns(3))
        assertEquals(2, specColumns(4))
        assertEquals(3, specColumns(5))
        assertEquals(3, specColumns(6))
    }

    // ---- Which installed game it is --------------------------------------------------------------

    @Test
    fun `a search result finds its installed copy by AppID and then by name`() {
        assertEquals("/g", app().withVersion(hubcap).version.path)
        assertNull(app().withVersion(hubcap.copy(downloaded = false)).version.path)
        val named = AppUiState(updates = UpdatesUiState(rows = listOf(row(outdated, appId = null))))
        assertEquals("/g", named.withVersion(hubcap).version.path)
        val other = AppUiState(updates = UpdatesUiState(rows = listOf(row(outdated, appId = "99"))))
        assertNull(other.withVersion(hubcap).version.path)
        // Two copies: the one with something to do.
        val two = AppUiState(updates = UpdatesUiState(rows = listOf(row(current, "/a"), row(outdated, "/b"))))
        assertEquals("/b", two.withVersion(hubcap).version.path)
    }

    @Test
    fun `the date always comes with its own build`() {
        val search = hubcap.version
        assertEquals("200", search.latestBuild)
        assertEquals(day, search.latestAtSec)
        val newer = app(outdated.copy(latestBuild = "300", latestAtSec = null)).withVersion(hubcap).version
        assertEquals("300", newer.latestBuild)
        assertNull(newer.latestAtSec)
        val unchecked = app(GameVersion(installedBuild = "100")).withVersion(hubcap).version
        assertEquals("200", unchecked.latestBuild)
        assertEquals(day, unchecked.latestAtSec)
    }

    @Test
    fun `another game's fetch holds this update and a queued one is waiting`() {
        assertTrue(app { it.copy(preparing = UpdatePreparation("/other")) }.withVersion(owned).version.held)
        assertFalse(app { it.copy(preparing = UpdatePreparation("/g")) }.withVersion(owned).version.held)
        assertTrue(app(jobs = listOf(job)).withVersion(owned).version.waiting)
        assertFalse(app(jobs = listOf(job.copy(status = JobStatus.RUNNING))).withVersion(owned).version.waiting)
    }

    // ---- Job scenes ------------------------------------------------------------------------------

    private fun stage(jobs: List<QueueJob> = emptyList(), last: QueueJob? = null) =
        AppUiState(jobs = jobs, lastFinished = last).toPalcoUiState(null, null, null)

    @Test
    fun `an update looks like an update from start to finish`() {
        val running = stage(listOf(job.copy(status = JobStatus.RUNNING, update = JobUpdate("100", "200", keepGoldberg = true)))).processing!!
        assertTrue(running.isUpdate)
        assertTrue(detailLine(running).startsWith("Build 100 → 200"))
        assertTrue(running.goldbergPlanned)
        assertEquals("Updating", jobPhaseLabel(PalcoPhase.DEPOTS, update = true))
        assertEquals("Updated to build 200", stage(last = job.copy(status = JobStatus.DONE)).success!!.updatedLabel)
        assertTrue(stage(last = job.copy(status = JobStatus.FAILED)).error!!.isUpdate)
    }

    @Test
    fun `a download keeps its own words`() {
        val download = job.copy(update = null)
        assertFalse(stage(listOf(download.copy(status = JobStatus.RUNNING))).processing!!.isUpdate)
        assertNull(stage(last = download.copy(status = JobStatus.DONE)).success!!.updatedLabel)
        assertFalse(stage(last = download.copy(status = JobStatus.FAILED)).error!!.isUpdate)
    }

    @Test
    fun `a total that leaves something out is marked as partial`() {
        assertTrue(depotTotalIsPartial(listOf(10L, 0L)))
        assertFalse(depotTotalIsPartial(listOf(10L, 20L)))
        assertFalse(depotTotalIsPartial(listOf(0L, 0L)))
        assertFalse(depotTotalIsPartial(emptyList()))
    }

    @Test
    fun `a finished update shows as current`() {
        assertEquals(UpdateTone.CURRENT, app(current, last = job.copy(status = JobStatus.DONE)).withVersion(owned).version.update!!.tone)
        assertEquals(UpdateAction.UPDATE, app().withVersion(owned).version.update!!.action)
    }
}
