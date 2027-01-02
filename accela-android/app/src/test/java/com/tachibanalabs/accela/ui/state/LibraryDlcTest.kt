package com.tachibanalabs.accela.ui.state

import com.tachibanalabs.accela.data.Depot
import com.tachibanalabs.accela.data.DepotFiles
import com.tachibanalabs.accela.data.DepotList
import com.tachibanalabs.accela.data.DlcChange
import com.tachibanalabs.accela.data.GameLibraryScanner
import com.tachibanalabs.accela.data.GameSystem
import com.tachibanalabs.accela.data.InstalledDepot
import com.tachibanalabs.accela.data.InstalledDlc
import com.tachibanalabs.accela.data.InstalledGame
import com.tachibanalabs.accela.data.SteamAppInfo
import com.tachibanalabs.accela.data.SteamAppInfoRepository
import com.tachibanalabs.accela.data.SteamDepot
import com.tachibanalabs.accela.data.SteamInfoBatch
import com.tachibanalabs.accela.data.SteamManifest
import com.tachibanalabs.accela.data.TestManifests
import com.tachibanalabs.accela.data.toInstalledGame
import com.tachibanalabs.accela.ui.i18n.AppLanguage
import com.tachibanalabs.accela.ui.i18n.AppText
import com.tachibanalabs.accela.ui.library.LibraryUpdates
import com.tachibanalabs.accela.ui.library.UpdateAction
import com.tachibanalabs.accela.ui.library.UpdateTone
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** DLC of a game that is already in the Library, with its real files on disk. */
class LibraryDlcTest {
    @get:Rule val tmp = TemporaryFolder()

    private val language = AppText.language
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val queued = java.util.concurrent.CopyOnWriteArrayList<GameUpdatesCoordinator.UpdateRequest>()
    private val state = MutableStateFlow(AppUiState())
    /** Always later than the last time: two looks within one millisecond are still two. */
    private val time = java.util.concurrent.atomic.AtomicLong(1_000)
    private var hubcapCalls = 0
    private var saved: File? = null
    private var baseGid = "1"
    private var freeBytes: Long? = null
    private var rescans = 0

    /** What Hubcap's package has, by depot: 11 is the game, the others DLC (12 -> 72, 13 -> 73, 14 -> 74). */
    private var hubcap = mutableMapOf("11" to "1", "12" to "2", "13" to "3", "14" to "4")

    private val files = mapOf(
        "11" to mapOf("Game.exe" to "game", "data\\a.pak" to "a"),
        "12" to mapOf("dlc\\two.pak" to "2"),
        "13" to mapOf("Game.exe" to "changed", "dlc\\three.pak" to "3"),
        "14" to mapOf("dlc\\four.pak" to "4"),
    )

    private lateinit var dir: File
    private lateinit var updates: GameUpdatesCoordinator

    private val info get() = SteamAppInfo(
        "10", "Game", buildId = if (baseGid == "1") "100" else "200",
        depots = listOf(
            SteamDepot("11", manifest = SteamManifest(baseGid, 1000, 500)),
            SteamDepot("12", dlcAppId = "72", manifest = SteamManifest("2", 20, 10)),
            SteamDepot("13", dlcAppId = "73", manifest = SteamManifest("3", 30, 10)),
            SteamDepot("14", dlcAppId = "74", manifest = SteamManifest("4", 40, 10)),
            SteamDepot("15", dlcAppId = "75", manifest = SteamManifest("5", 0, 0)),
        ),
    )

    private fun package_(name: String = "fetched.zip") =
        TestManifests.zip(File(tmp.root, name), *hubcap.map { (id, gid) -> "${id}_$gid" to files.getValue(id) }.toTypedArray())

    private inner class Backend : AccelaBackend {
        override val settings: StateFlow<AppSettings> = MutableStateFlow(AppSettings())
        override suspend fun updateSettings(transform: (AppSettings) -> AppSettings) = settings.value
        override suspend fun probeEngine() = EngineInfo()
        override suspend fun hubcapHealth() = HubcapAccount()
        override suspend fun hubcapTest(apiKey: String) = HubcapAccount()
        override suspend fun hubcapSearch(apiKey: String, query: String, sort: SearchSort, includeHidden: Boolean) = error("unused")
        override suspend fun hubcapDownload(apiKey: String, appId: String, onProgress: (Float?) -> Unit): File {
            hubcapCalls++
            return package_().also { saved = it }
        }
        override fun manifestFile(appId: String): File? = saved
        override suspend fun scanLibrary(root: String) = LibrarySummary(root = root)
        override suspend fun recentZip(): RecentZip? = null
    }

    private inner class Engine : EngineBridge {
        override val capabilities = EngineCapabilities(realEngine = true)
        override fun run(job: QueueJob, settings: AppSettings, nextJobName: String?, steamInfo: suspend (String) -> SteamAppInfo?): Flow<EngineEvent> = emptyFlow()
        override suspend fun probe() = EngineInfo()
        override suspend fun listZip(zip: File) =
            DepotList("10", buildId = if (hubcap["11"] == "1") "100" else "200", depots = DepotFiles.offered(zip).map { Depot(it.id, manifestId = it.manifestId, sizeBytes = 1) })
    }

    @Before
    fun setUp() {
        AppText.setLanguageForTest(AppLanguage.EN)
        dir = tmp.newFolder("Game")
        updates = GameUpdatesCoordinator(
            scope, state,
            SteamAppInfoRepository(File(tmp.root, "cache.json"), { ids -> SteamInfoBatch(ids.associateWith { info }) }, clock = time::incrementAndGet),
            Backend(), Engine(), log = { _, _ -> }, enqueue = { queued += it }, onFilesChanged = { rescans++ }, freeBytes = { freeBytes },
        )
    }

    @After
    fun tearDown() {
        AppText.setLanguageForTest(language)
        scope.cancel()
    }

    /** The game with [depots] in the Library. [keeps]: its manifests are there, as from this version on. */
    private fun install(vararg depots: String, keeps: Boolean = true) {
        for (id in depots) files.getValue(id).forEach { (path, text) -> File(dir, path.replace('\\', '/')).apply { parentFile!!.mkdirs(); writeText(text) } }
        val entries = depots.joinToString(",") { """{"id":"$it","size":10,"manifestId":"${hubcap.getValue(it)}"}""" }
        File(dir, ".accela/meta.json").apply { parentFile!!.mkdirs() }
            .writeText("""{"appid":"10","name":"Game","buildid":"100","depots":[$entries],"available_depots":["11","12","13","14"]}""")
        if (keeps) DepotFiles.keep(dir, package_("source.zip"), depots.map { InstalledDepot(it, hubcap.getValue(it)) })
        state.value = AppUiState(
            settings = AppSettings(hubcapApiKey = "test-key"),
            library = LibrarySummary(root = tmp.root.path, installed = listOf(GameLibraryScanner.scanGame(dir)!!.toInstalledGame())),
            engine = EngineInfo(available = true),
        )
        updates.checkAll()
        runBlocking { withTimeout(5_000) { while (state.value.updates.rows.isEmpty()) delay(5) } }
        updates.checkAll()
        await { it.updates.rows.single().dlc.isNotEmpty() && !it.updates.checking }
    }

    private fun await(condition: (AppUiState) -> Boolean): AppUiState = runBlocking { withTimeout(5_000) { state.first(condition) } }
    private fun change(add: Set<String> = emptySet(), remove: Set<String> = emptySet()): UpdateFailure? {
        updates.changeDlc(dir.path, DlcChange(add, remove))
        return settled()
    }
    private fun settled() = await { it.updates.preparing == null }.updates.failures[dir.path]
    private fun left() = dir.walkTopDown().onEnter { it.name != ".accela" }.filter { it.isFile }.map { it.relativeTo(dir).path }.toSet()
    private fun meta() = GameLibraryScanner.readMeta(dir)!!

    @Test
    fun `the page knows what is there and what isn't`() {
        install("11", "12")
        val dlc = state.value.updates.dlc(dir.path)
        assertEquals("one that only unlocks something isn't listed", listOf("74" to false, "73" to false, "72" to true), dlc.map { it.appId to it.installed })
        val game = state.value.updates.rows.single().game
        assertTrue("made ready for an Android version", InstalledDlc.of(game.copy(port = "a/b"), info).isEmpty())
        assertTrue(InstalledDlc.of(game.copy(system = GameSystem.LINUX), info).isEmpty())
        assertTrue("nobody knows what is in it", InstalledDlc.of(InstalledGame(dir.path, "Game", "10"), info).isEmpty())
        assertTrue(InstalledDlc.of(game, null).isEmpty())
    }

    @Test
    fun `removing one deletes its files and costs nothing`() {
        install("11", "12", "14")
        assertNull(change(remove = setOf("72")))
        assertEquals(setOf("Game.exe", "data/a.pak", "dlc/four.pak"), left())
        assertEquals(listOf("11", "14"), meta().depots.map { it.id })
        assertTrue("so updates leave it out", "12" in meta().availableDepots)
        assertEquals(0, hubcapCalls)
        assertTrue(queued.isEmpty())
        assertEquals(1, rescans)
        await { st -> st.updates.dlc(dir.path).none { it.appId == "72" && it.installed } }
        assertEquals("the Library reads the folder again", "(null, 1)", LibraryUpdates.from(state.value).finishedJobId)
    }

    @Test
    fun `a game from before asks Hubcap once which files they are`() {
        install("11", "12", keeps = false)
        assertNull(change(remove = setOf("72")))
        assertEquals(setOf("Game.exe", "data/a.pak"), left())
        assertEquals(1, hubcapCalls)
    }

    @Test
    fun `when the files aren't known nothing is removed`() {
        install("11", "12", keeps = false)
        hubcap["12"] = "9"
        val failure = change(remove = setOf("72"))!!
        assertFalse(failure.canRetry)
        assertEquals(3, left().size)
        assertEquals(listOf("11", "12"), meta().depots.map { it.id })
    }

    @Test
    fun `one that changed the game leaves after the game gets its file back`() {
        install("11", "13")
        assertEquals("changed", File(dir, "Game.exe").readText())
        assertNull(change(remove = setOf("73")))
        assertEquals("nothing is deleted before that", 3, left().size)
        val job = queued.single()
        assertEquals(listOf("11"), job.ready.depotIds)
        assertEquals(setOf("13"), job.removed)
        assertTrue(job.added.isEmpty() && job.dlcOnly)
        assertEquals(listOf("11", "13"), meta().depots.map { it.id })
    }

    @Test
    fun `with an older build that waits for the update`() {
        install("11", "13")
        baseGid = "8"
        hubcap["11"] = "8"
        val failure = change(remove = setOf("73"))!!
        assertTrue(failure.updateFirst)
        assertEquals("no quota spent on it", 0, hubcapCalls)
        val view = LibraryUpdates.from(state.value).view(dir.path)
        assertEquals(UpdateAction.UPDATE to UpdateTone.AVAILABLE, view.action to view.tone)
        await { it.updates.availableCount == 1 }
        updates.update(dir.path)
        settled()
        assertEquals("the button is the plain update", listOf("11") to false, queued.single().let { it.ready.depotIds to it.dlcOnly })
    }

    @Test
    fun `adding one downloads only it`() {
        install("11", "12")
        assertNull(change(add = setOf("74")))
        val job = queued.single()
        assertEquals(listOf("14"), job.ready.depotIds)
        assertEquals(setOf("14"), job.added)
        assertTrue(job.dlcOnly)
        assertEquals("the one not taken now stays out of updates", setOf("11", "12", "13", "14", "15"), job.ready.availableDepotIds.toSet())
    }

    @Test
    fun `adding to an older build brings the update too`() {
        install("11", "12")
        baseGid = "8"
        hubcap["11"] = "8"
        assertNull(change(add = setOf("74")))
        val job = queued.single()
        assertEquals(setOf("11", "14"), job.ready.depotIds.toSet())
        assertFalse(job.dlcOnly)
        assertEquals("200", job.ready.toBuild)
    }

    @Test
    fun `adding and removing at once`() {
        install("11", "12")
        assertNull(change(add = setOf("74"), remove = setOf("72")))
        assertEquals(setOf("Game.exe", "data/a.pak"), left())
        assertEquals(listOf("14"), queued.single().ready.depotIds)
        assertEquals(listOf("11"), queued.single().game.depots.map { it.id })
    }

    @Test
    fun `what Hubcap doesn't have is said`() {
        install("11")
        hubcap -= "14"
        assertEquals("Hubcap doesn't have this DLC", change(add = setOf("74"))!!.title)
        assertTrue(queued.isEmpty())
        assertEquals("Some DLC isn't on Hubcap", change(add = setOf("74", "72"))!!.title)
        assertEquals(listOf("12"), queued.single().ready.depotIds)
    }

    @Test
    fun `no room is found out before the quota is used, and taking out never needs any`() {
        install("11", "12", "13")
        freeBytes = 1L
        assertEquals("Not enough space", change(add = setOf("74"))!!.title)
        assertEquals(0, hubcapCalls)
        assertNull(change(remove = setOf("73")))
        assertEquals(setOf("13"), queued.single().removed)
    }

    @Test
    fun `trying again is the same change`() {
        install("11")
        freeBytes = 1L
        assertEquals("Not enough space", change(add = setOf("74"))!!.title)
        freeBytes = null
        updates.update(dir.path)
        assertNull(settled())
        assertEquals(listOf("14"), queued.single().ready.depotIds)
    }

    @Test
    fun `in words, it is about the DLC`() {
        val job = QueueJob("1", "z.zip", "Game", status = JobStatus.RUNNING, progress = 0.5f, destinationOverride = "/g", update = JobUpdate("1", "1", addedDepotIds = setOf("14"), dlcOnly = true))
        assertEquals(listOf("Adding DLC", "Game", "DLC added"), listOf(job.updateLabel, job.titleLabel, job.doneLabel))
        val out = job.copy(update = JobUpdate("1", "1", removedDepotIds = setOf("13"), dlcOnly = true))
        assertEquals(listOf("Removing DLC", "DLC removed"), listOf(out.updateLabel, out.doneLabel))
        assertEquals("Adding DLC · 50%", LibraryUpdates(jobs = mapOf("/g" to job)).view("/g").title)
    }
}
