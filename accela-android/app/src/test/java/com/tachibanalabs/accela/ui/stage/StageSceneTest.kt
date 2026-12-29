package com.tachibanalabs.accela.ui.stage

import com.tachibanalabs.accela.ui.i18n.Phrase
import com.tachibanalabs.accela.ui.state.AppSettings
import com.tachibanalabs.accela.ui.state.AppUiState
import com.tachibanalabs.accela.ui.state.JobPhase
import com.tachibanalabs.accela.ui.state.JobStatus
import com.tachibanalabs.accela.ui.state.QueueJob
import com.tachibanalabs.accela.ui.state.RecentZip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StageSceneTest {
    private val hubcap = PalcoHubcapFocus(appId = "10", name = "Hollow Knight")
    private val library = PalcoLibraryFocus(gameName = "Hollow Knight", appId = "10")
    private fun processing(zip: String = "10.zip", appId: String? = "10") =
        PalcoUiState(mode = PalcoMode.PROCESSING, processing = PalcoProcessing(fileName = zip, gameName = "Hollow Knight", appId = appId))

    // ---- Moment ------------------------------------------------------------------------------

    @Test
    fun `a moment is only picked when its data is there`() {
        assertEquals(CompanionMoment.IDLE, companionMomentOf(PalcoUiState(mode = PalcoMode.PROCESSING)))
        assertEquals(CompanionMoment.IDLE, companionMomentOf(PalcoUiState(mode = PalcoMode.SUCCESS)))
        assertEquals(CompanionMoment.IDLE, companionMomentOf(PalcoUiState(mode = PalcoMode.ERROR)))
        assertEquals(CompanionMoment.IDLE, companionMomentOf(PalcoUiState(mode = PalcoMode.DEPOTS)))
    }

    @Test
    fun `every demo state resolves to its own moment`() {
        assertEquals(CompanionMoment.IDLE, companionMomentOf(PalcoDemo.idle()))
        assertEquals(CompanionMoment.PROCESSING, companionMomentOf(PalcoDemo.processing()))
        assertEquals(CompanionMoment.PROCESSING, companionMomentOf(PalcoDemo.paused()))
        assertEquals(CompanionMoment.DEPOTS, companionMomentOf(PalcoDemo.depots()))
        assertEquals(CompanionMoment.LIBRARY, companionMomentOf(PalcoDemo.library()))
        assertEquals(CompanionMoment.SUCCESS, companionMomentOf(PalcoDemo.success()))
        assertEquals(CompanionMoment.ERROR, companionMomentOf(PalcoDemo.error()))
    }

    @Test
    fun `a running job wins over a focused game and library over search`() {
        assertEquals(CompanionMoment.PROCESSING, companionMomentOf(processing().copy(hubcapFocus = hubcap)))
        assertEquals(CompanionMoment.LIBRARY, companionMomentOf(PalcoUiState(libraryFocus = library, hubcapFocus = hubcap)))
        assertEquals(CompanionMoment.HUBCAP, companionMomentOf(PalcoUiState(hubcapFocus = hubcap)))
    }

    // ---- Identity ----------------------------------------------------------------------------

    @Test
    fun `the same game keeps its key from focus to result`() {
        val states = listOf(
            PalcoUiState(hubcapFocus = hubcap),
            PalcoUiState(libraryFocus = library),
            processing(),
            PalcoUiState(mode = PalcoMode.SUCCESS, success = PalcoSuccess("Hollow Knight", appId = "10")),
            PalcoUiState(mode = PalcoMode.ERROR, error = PalcoError(message = "x", gameName = "Hollow Knight", appId = "10")),
            PalcoUiState(mode = PalcoMode.DEPOTS, depots = PalcoDepotSelection("Hollow Knight", appId = "10")),
        )
        val keys = states.map { s -> companionMomentOf(s).let { stageGameKey(stageAppIdOf(s, it), stageTitleOf(s, it)) } }
        assertEquals(setOf("app:10"), keys.toSet())
    }

    @Test
    fun `games without an AppID are matched by name and blanks never match`() {
        assertEquals(stageGameKey(null, "Hollow Knight"), stageGameKey("", "hollow knight"))
        assertNull(stageGameKey(null, null))
        assertNull(stageGameKey(" ", " "))
    }

    @Test
    fun `progress updates stay in the scene while another job or game opens a new one`() {
        fun id(s: PalcoUiState) = stageSceneId(s, companionMomentOf(s))
        val a = processing()
        val tick = a.copy(processing = a.processing?.copy(progress = 0.5f, phase = PalcoPhase.GOLDBERG))
        assertEquals(id(a), id(tick))
        // The AppID may only be discovered mid-job: still the same scene.
        assertEquals(id(processing(appId = null)), id(processing(appId = "10")))
        assertNotEquals(id(a), id(processing(zip = "20.zip")))
        assertNotEquals(id(PalcoUiState(hubcapFocus = hubcap)), id(PalcoUiState(hubcapFocus = hubcap.copy(appId = "20"))))
    }

    // ---- Motion ------------------------------------------------------------------------------

    @Test
    fun `transitions follow what happened to the game`() {
        fun kind(from: CompanionMoment, a: String?, to: CompanionMoment, b: String?) = stageMotionOf(from, a, to, b)
        assertEquals(StageMotionKind.ARRIVE, kind(CompanionMoment.IDLE, null, CompanionMoment.HUBCAP, "a"))
        assertEquals(StageMotionKind.REST, kind(CompanionMoment.LIBRARY, "a", CompanionMoment.IDLE, null))
        assertEquals(StageMotionKind.CONTINUE, kind(CompanionMoment.HUBCAP, "a", CompanionMoment.DEPOTS, "a"))
        assertEquals(StageMotionKind.CONTINUE, kind(CompanionMoment.PROCESSING, "a", CompanionMoment.ERROR, "a"))
        assertEquals(StageMotionKind.BROWSE, kind(CompanionMoment.LIBRARY, "a", CompanionMoment.LIBRARY, "b"))
        assertEquals(StageMotionKind.SWITCH, kind(CompanionMoment.HUBCAP, "a", CompanionMoment.PROCESSING, "b"))
        // Two unnamed jobs are not "the same game".
        assertEquals(StageMotionKind.SWITCH, kind(CompanionMoment.PROCESSING, null, CompanionMoment.ERROR, null))
    }

    // ---- Arrangement -------------------------------------------------------------------------

    @Test
    fun `each real window gets its arrangement`() {
        assertEquals(StageArrangement.STAGE, stageArrangementOf(482f, 376f)) // Thor Screen-2
        assertEquals(StageArrangement.STAGE, stageArrangementOf(420f, 448f)) // Thor Screen-2, rotated
        assertEquals(StageArrangement.PANORAMA, stageArrangementOf(780f, 360f)) // Thor main
        assertEquals(StageArrangement.PANORAMA, stageArrangementOf(560f, 290f)) // short landscape
        assertEquals(StageArrangement.TALL, stageArrangementOf(364f, 700f)) // phone portrait
    }

    @Test
    fun `hero photo keeps its peek and never outgrows the space`() {
        val (w, h) = heroPhotoSize(538f, 200f, peekDp = 40f, spacingDp = 8f, minAspect = 1.5f)
        assertEquals(200f, h, 0.01f)
        // The neighbours keep their slivers whatever the height: one large photo, never two.
        assertEquals(538f - 96f, w, 0.01f)
        val (w2, h2) = heroPhotoSize(538f, 900f, peekDp = 40f, spacingDp = 8f, minAspect = 1.5f)
        assertEquals(538f - 96f, w2, 0.01f)
        assertEquals((538f - 96f) / 1.5f, h2, 0.01f)
        // Unbounded height (phone portrait): plain 16:9 by width.
        val (w3, h3) = heroPhotoSize(412f, Float.MAX_VALUE, peekDp = 44f, spacingDp = 8f)
        assertEquals(16f / 9f, w3 / h3, 0.01f)
    }

    // ---- Job ---------------------------------------------------------------------------------

    @Test
    fun `rail leaves out post-processing that will not run`() {
        val all = phaseSteps(PalcoPhase.DEPOTS, steamless = true, goldberg = true)
        assertEquals(PalcoPhase.entries.toList(), all.map { it.phase })
        assertEquals(PhaseStep.State.DONE, all[0].state)
        assertEquals(PhaseStep.State.ACTIVE, all[1].state)
        assertEquals(PhaseStep.State.PENDING, all[2].state)
        val none = phaseSteps(PalcoPhase.DEPOTS, steamless = false, goldberg = false)
        assertEquals(listOf(PalcoPhase.ZIP, PalcoPhase.DEPOTS, PalcoPhase.DONE), none.map { it.phase })
        // The engine is the truth: a step it is in is always shown.
        assertTrue(phaseSteps(PalcoPhase.STEAMLESS, steamless = false, goldberg = false).any { it.phase == PalcoPhase.STEAMLESS })
    }

    @Test
    fun `eta only when it can be honest`() {
        assertEquals(50L, etaSeconds(0.5f, 1_000L, 10L))
        assertNull(etaSeconds(null, 1_000L, 10L))
        assertNull(etaSeconds(0.005f, 1_000L, 10L))
        assertNull(etaSeconds(0.5f, 0L, 10L))
        assertNull(etaSeconds(0.5f, 1_000L, 0L))
        assertNull(etaSeconds(0.5f, 1_000L, null))
    }

    @Test
    fun `byte counts say the unit once when both sides share it`() {
        val mb = 1024L * 1024L
        assertEquals("100 / 400 MB", progressBytesLabel(100 * mb, 400 * mb))
        assertEquals("100 MB / 2.00 GB", progressBytesLabel(100 * mb, 2048 * mb))
        assertEquals("400 MB", progressBytesLabel(0L, 400 * mb))
        assertEquals("—", progressBytesLabel(5L, 0L))
    }

    @Test
    fun `sizes and speeds stay short enough for a tile`() {
        val mb = 1024L * 1024L
        assertEquals("0.98 GB", fmtBytes(1_004 * mb))
        assertEquals("18.4 MB/s", fmtSpeed((18.4 * mb).toLong()))
        assertEquals("120 MB/s", fmtSpeed(120 * mb))
        assertEquals("0 B/s", fmtSpeed(0L))
    }

    @Test
    fun `engine details are fully translated`() {
        assertEquals("Reading the zip", localizeDetail("Lendo o zip"))
        assertEquals("Downloading content", localizeDetail("Baixando conteúdo"))
        assertEquals("Content 1 of 3", localizeDetail("Conteúdo 1 de 3"))
        assertEquals("Preparing the game", localizeDetail("Preparando o jogo"))
        assertEquals("Applying compatibility", localizeDetail("Aplicando compatibilidade"))
        assertNull(localizeDetail(" "))
    }

    @Test
    fun `durations read naturally past the hour`() {
        assertEquals("45s", formatDuration(45))
        assertEquals("2m 5s", formatDuration(125))
        assertEquals("1h 2m", formatDuration(3_725))
    }

    @Test
    fun `next in queue skips the running job`() {
        val queue = listOf(
            PalcoQueueItem("a.zip", "A", isActive = true),
            PalcoQueueItem("b.zip", " "),
            PalcoQueueItem("c.zip", "C"),
        )
        assertEquals("b.zip", nextInQueue(queue))
        assertEquals(1, waitingAfterNext(queue))
        assertNull(nextInQueue(queue.take(1)))
        assertEquals(0, waitingAfterNext(queue.take(1)))
    }

    // ---- Depots ------------------------------------------------------------------------------

    @Test
    fun `depot shares fill the bar and keep small depots visible`() {
        val shares = depotShares(listOf(1_000_000L, 1L, 500_000L))
        assertEquals(1f, shares.sum(), 0.001f)
        assertTrue(shares[1] > 0.03f)
        assertTrue(shares[0] > shares[2])
        assertEquals(listOf(0.5f, 0.5f), depotShares(listOf(0L, 0L)))
        assertTrue(depotShares(emptyList()).isEmpty())
        // More depots than the floor allows for: still a full bar.
        assertEquals(1f, depotShares(List(60) { 1L }).sum(), 0.001f)
    }

    // ---- Idle copy ---------------------------------------------------------------------------

    @Test
    fun `idle tiles only state what is known`() {
        assertEquals("Find a game on Hubcap", searchLine(PalcoStats()))
        assertEquals("12/100 used today", searchLine(PalcoStats(apiOnline = true, apiUsage = "12/100")))
        assertEquals("Hubcap is offline", searchLine(PalcoStats(apiOnline = false, apiUsage = "12/100")))
        assertEquals("Set up Hubcap to search", searchLine(PalcoStats(needsKey = true)))
        assertEquals("No games yet", libraryLine(PalcoStats()))
        assertEquals("1 game", libraryLine(PalcoStats(libraryGames = 1)))
        assertEquals("2 games · 1.00 GB", libraryLine(PalcoStats(libraryGames = 2, libraryBytes = 1L shl 30)))
    }

    // ---- App state → Companion ---------------------------------------------------------------

    private fun job(status: JobStatus, phase: JobPhase = JobPhase.BAIXANDO, progress: Float? = 0.4f) =
        QueueJob(id = "1", fileName = "10.zip", displayName = "Hollow Knight", appId = "10", phase = phase, progress = progress, status = status)

    private fun AppUiState.stage() = toPalcoUiState(libraryFocus = null, depotSelection = null, hubcapFocus = null)

    @Test
    fun `a failed job keeps its game and where it stopped`() {
        val error = AppUiState(lastFinished = job(JobStatus.FAILED)).stage().error!!
        assertEquals("Hollow Knight", error.gameName)
        assertEquals("10", error.appId)
        assertEquals(0.4f, error.stoppedAt!!, 0.001f)
        assertNull(AppUiState(lastFinished = job(JobStatus.FAILED, progress = null)).stage().error!!.stoppedAt)
    }

    @Test
    fun `a failure is named by what happened, not by a generic line`() {
        val failed = job(JobStatus.FAILED).copy(errorTitle = "Not enough space", errorMessage = "Free up 2 GB.")
        assertEquals("Not enough space", AppUiState(lastFinished = failed).stage().error!!.title)
        for (nothing in listOf(null, " ")) {
            assertEquals("Something left the Wired", AppUiState(lastFinished = failed.copy(errorTitle = nothing)).stage().error!!.title)
        }
    }

    @Test
    fun `settings decide the planned steps and finishing is the last one`() {
        val settings = AppSettings(runSteamless = false)
        val p = AppUiState(settings = settings, jobs = listOf(job(JobStatus.RUNNING, JobPhase.FINALIZANDO))).stage().processing!!
        assertFalse(p.steamlessPlanned)
        assertTrue(p.goldbergPlanned)
        assertEquals(PalcoPhase.DONE, p.phase)
    }

    /** Console lines can't reach it at all any more: they live in LogBuffer, outside AppUiState. */
    @Test
    fun `what the Companion does not show does not change its state`() {
        val quiet = AppUiState(jobs = listOf(job(JobStatus.RUNNING)))
        val noisy = listOf(
            quiet.copy(hubcap = quiet.hubcap.copy(query = "hollow", recentQueries = listOf("celeste"))),
            quiet.copy(hubcap = quiet.hubcap.copy(testMessage = Phrase("checking", "verificando"))),
            quiet.copy(storageFreeBytes = 1_000L, storageTotalBytes = 2_000L),
            quiet.copy(recentZip = RecentZip(name = "20.zip", sizeBytes = 1L, path = "/20.zip", lastModified = 1L)),
        )
        noisy.forEach {
            assertNotEquals(quiet, it)
            assertEquals(quiet.stage(), it.stage())
        }
    }
}
