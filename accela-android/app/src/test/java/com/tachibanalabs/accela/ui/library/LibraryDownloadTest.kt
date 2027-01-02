package com.tachibanalabs.accela.ui.library

import com.tachibanalabs.accela.ui.i18n.AppLanguage
import com.tachibanalabs.accela.ui.i18n.AppText
import com.tachibanalabs.accela.ui.state.AppUiState
import com.tachibanalabs.accela.ui.state.JobPhase
import com.tachibanalabs.accela.ui.state.JobStatus
import com.tachibanalabs.accela.ui.state.JobUpdate
import com.tachibanalabs.accela.ui.state.QueueJob
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** A game being downloaded is on disk long before it is a game: what the Library says meanwhile. */
class LibraryDownloadTest {
    private val root = "/storage/emulated/0/Games/ACCELA"
    private val folder = "$root/Hollow Knight"
    private val job = QueueJob(
        id = "j", fileName = "367520.zip", displayName = "Hollow Knight", appId = "367520",
        totalBytes = 1000L, status = JobStatus.RUNNING, phase = JobPhase.BAIXANDO, progress = 0.426f, folder = folder, folderIsNew = true,
    )
    private val old = LibraryGameUi(id = "$root/Old", name = "Old", path = "$root/Old", goldberg = true, ready = true, hasMeta = true, installedAtMillis = 9L)

    /** What a scan makes of the folder in the middle of a download: files, and nothing that says so. */
    private val half = LibraryGameUi(id = folder, name = "Hollow Knight", path = folder, goldberg = false, ready = true, sizeBytes = 3L, installedAtMillis = 5L)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    @Before
    fun setUp() = AppText.setLanguageForTest(AppLanguage.EN)

    @After
    fun tearDown() {
        AppText.setLanguageForTest(AppLanguage.EN)
        scope.cancel()
    }

    private fun running(job: QueueJob = this.job) = LibraryDownload.from(AppUiState(jobs = listOf(job)))
    private fun closing(job: QueueJob) = LibraryDownload.from(AppUiState(closingJob = job))
    private fun library(vararg games: LibraryGameUi, download: LibraryDownload? = running()) =
        LibraryUiState(loading = false, root = root, games = games.toList(), download = download).withDownload()

    @Test
    fun `a DLC that stops is measured only after the game is as it was`() {
        val dlc = job.copy(folderIsNew = false, update = JobUpdate(fromBuild = "1", toBuild = "1", addedDepotIds = setOf("7"), dlcOnly = true))
        assertEquals(LibraryStatus.DOWNLOADING, LibraryStatus.of(library(old.copy(id = folder, path = folder), download = running(dlc)).games.single(), null))
        for (status in listOf(JobStatus.CANCELLED, JobStatus.FAILED)) {
            assertEquals(LibraryDownload.Stage.CLEANING, closing(dlc.copy(status = status))!!.stage)
            assertNull("an update leaves the files there", closing(dlc.copy(status = status, update = JobUpdate(fromBuild = "1", toBuild = "2"))))
        }
    }

    @Test
    fun `the stage follows the job`() {
        assertEquals(LibraryDownload.Stage.DOWNLOADING, running()!!.stage)
        assertEquals("whole numbers", 42, running()!!.percent)
        for (phase in JobPhase.entries - JobPhase.BAIXANDO) {
            val other = running(job.copy(phase = phase))!!
            assertEquals("$phase", LibraryDownload.Stage.PREPARING, other.stage)
            assertNull(other.percent)
        }
        assertEquals("no byte yet", LibraryDownload.Stage.PREPARING, running(job.copy(progress = null))!!.stage)
        assertNull("the engine hasn't taken a folder", running(job.copy(folder = null)))
        assertNull(LibraryDownload.from(AppUiState()))
    }

    @Test
    fun `a new download that stopped is being cleaned up, an update leaves the game to the scan`() {
        for (end in listOf(JobStatus.FAILED, JobStatus.CANCELLED)) {
            assertEquals(LibraryDownload.Stage.CLEANING, closing(job.copy(status = end))!!.stage)
            assertNull(closing(job.copy(status = end, folderIsNew = false)))
        }
        val next = job.copy(id = "k", folder = "$root/Next")
        val state = AppUiState(jobs = listOf(next), closingJob = job.copy(status = JobStatus.FAILED))
        assertEquals("the running one comes first", "$root/Next", LibraryDownload.from(state)!!.path)
    }

    @Test
    fun `the game is on the shelf with its cover before any scan has seen it`() {
        val game = library(old).games.single { it.path == folder }
        assertEquals("Hollow Knight", game.name)
        assertEquals(1000L, game.sizeBytes)
        assertTrue(game.headerUrl!!.contains("/367520/"))
        assertFalse(game.ready)
        assertEquals("Downloading… 42%", LibraryStatus.of(game, null).labelFor(game))
        assertEquals("the scan finds it under the same id", half.id, game.id)
    }

    @Test
    fun `half a game is never ready, missing something, featured or counted`() {
        val state = library(old, half)
        val game = state.games.single { it.path == folder }
        assertEquals(LibraryStatus.DOWNLOADING, LibraryStatus.of(game, null))
        assertNotNull("the scan had no cover for it", game.headerUrl)
        assertEquals(2, state.games.size)
        assertEquals(1, state.games.count { it.ready })
        assertFalse(LibraryFilter.NO_GOLDBERG in state.filters)
        assertEquals(listOf(old.id), state.copy(filter = LibraryFilter.READY).visibleGames.map { it.id })
        assertEquals(emptyList<String>(), state.copy(filter = LibraryFilter.NO_GOLDBERG).visibleGames.map { it.id })
        assertEquals("first under Recent, whatever its date", listOf(folder, old.id), state.visibleGames.map { it.id })
        assertEquals(old.id, LibraryLayout.spotlight(state.games)!!.id)
        assertNull(LibraryLayout.spotlight(listOf(game)))
        assertNull("nothing to fix in half a game", CompatibilityFix.offered(game, working = false, locked = false, jobRunning = false))
    }

    @Test
    fun `an update keeps what is known about the game`() {
        val installed = half.copy(name = "HK", hasMeta = true, goldberg = true, sizeBytes = 77L)
        val game = library(installed, download = running(job.copy(folderIsNew = false, update = JobUpdate("1", "2")))).games.single()
        assertEquals("HK", game.name)
        assertEquals(77L, game.sizeBytes)
        assertEquals(LibraryStatus.UPDATING, LibraryStatus.of(game, null))
    }

    @Test
    fun `the same folder by another name is the same card, another library isn't touched`() {
        val alias = library(half, download = running(job.copy(folder = "/sdcard/Games/ACCELA/Hollow Knight")))
        assertEquals(listOf(folder), alias.games.map { it.id })
        assertNotNull(alias.games.single().download)
        val card = library(old, download = running(job.copy(folder = "/storage/1A2B-3C4D/Games/Hollow Knight")))
        assertEquals(listOf(old), card.games)
        val gone = LibraryUiState(loading = false, root = root, cardMissing = true, download = running()).withDownload()
        assertTrue(gone.games.isEmpty())
    }

    // ---- controller -----------------------------------------------------------------------------

    /** Every scan waits for its answer, so a test decides what happens while it runs. */
    private class Source : LibraryDataSource {
        val scans = Channel<CompletableDeferred<LibraryScanResult>>(Channel.UNLIMITED)

        override suspend fun scan(root: String): LibraryScanResult {
            val answer = CompletableDeferred<LibraryScanResult>()
            scans.send(answer)
            return answer.await()
        }
        override fun openFolder(game: LibraryGameUi) = true
        override fun shareText(text: String) = true
        override fun openAppSettings() = true
        override suspend fun applyGoldberg(game: LibraryGameUi) = LibraryOpResult.Ok("")
        override suspend fun removeGoldberg(game: LibraryGameUi) = LibraryOpResult.Ok("")
        override suspend fun deleteGame(game: LibraryGameUi) = LibraryOpResult.Ok("")
        suspend fun next() = withTimeout(5_000) { scans.receive() }
    }

    private suspend fun LibraryController.until(what: (LibraryUiState) -> Boolean) = withTimeout(5_000) { state.first(what) }

    @Test
    fun `a finished download stays on its card until the folder was read again`() = runBlocking {
        val source = Source()
        val ctrl = LibraryController(source, root, scope)
        ctrl.load()
        source.next().complete(LibraryScanResult(root, listOf(half)))
        ctrl.until { it.games.isNotEmpty() && !it.refreshing }
        ctrl.setDownload(running())
        val ready = half.copy(goldberg = true, hasMeta = true)

        ctrl.setDownload(null)
        val rescan = source.next()
        assertNotNull("the old scan would call half a game ready", ctrl.state.value.download)
        rescan.complete(LibraryScanResult(root, listOf(ready)))
        val after = ctrl.until { it.download == null }
        assertEquals(LibraryStatus.READY, LibraryStatus.of(after.withDownload().games.single(), null))
    }

    @Test
    fun `a download that failed leaves with its folder`() = runBlocking {
        val source = Source()
        val ctrl = LibraryController(source, root, scope)
        ctrl.load()
        source.next().complete(LibraryScanResult(root, listOf(half)))
        ctrl.until { it.games.isNotEmpty() && !it.refreshing }
        ctrl.setDownload(running())
        ctrl.setDownload(closing(job.copy(status = JobStatus.FAILED)))
        assertEquals(LibraryStatus.CLEANING, ctrl.state.value.withDownload().games.single().let { LibraryStatus.of(it, null) })
        ctrl.setDownload(null)
        source.next().complete(LibraryScanResult(root, emptyList()))
        assertTrue(ctrl.until { it.download == null }.withDownload().games.isEmpty())
    }

    @Test
    fun `a scan replaced by another is not a failure`() = runBlocking {
        val source = Source()
        val ctrl = LibraryController(source, root, scope)
        ctrl.load()
        val first = source.next()
        ctrl.refresh()
        val second = source.next()
        assertNull(ctrl.state.value.error)
        assertTrue("still reading", ctrl.state.value.loading)
        first.complete(LibraryScanResult(root, emptyList()))
        second.complete(LibraryScanResult(root, listOf(old)))
        val state = ctrl.until { !it.loading }
        assertNull(state.error)
        assertEquals(listOf(old), state.games)
    }

    @Test
    fun `a scan that fails says it without internal names`() = runBlocking {
        val source = Source()
        val ctrl = LibraryController(source, root, scope)
        ctrl.load()
        source.next().completeExceptionally(IllegalStateException("JobCancellationException: StandaloneCoroutine was cancelled"))
        assertEquals("Couldn't read $root.", ctrl.until { it.error != null }.error)
    }

    @Test
    fun `coming back to the tab never blanks what is on screen`() = runBlocking {
        for (games in listOf(emptyList(), listOf(old))) {
            val source = Source()
            val ctrl = LibraryController(source, root, scope)
            ctrl.load()
            source.next().complete(LibraryScanResult(root, games))
            val before = ctrl.until { !it.loading && it.lastScanAtMillis > 0L }

            ctrl.refresh(quiet = true)
            val rescan = source.next()
            assertEquals("same page while it reads", before, ctrl.state.value)
            rescan.complete(LibraryScanResult(root, games + half))
            assertTrue(half in ctrl.until { it.games.size > games.size }.games)

            ctrl.refresh()
            source.next()
            assertTrue("asked for: it shows", ctrl.state.value.refreshing)
        }
    }
}
