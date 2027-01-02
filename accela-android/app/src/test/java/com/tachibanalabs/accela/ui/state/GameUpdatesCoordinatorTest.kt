package com.tachibanalabs.accela.ui.state

import com.tachibanalabs.accela.ui.i18n.Phrase
import com.tachibanalabs.accela.data.Depot
import com.tachibanalabs.accela.data.DepotList
import com.tachibanalabs.accela.data.InstalledDepot
import com.tachibanalabs.accela.data.InstalledGame
import com.tachibanalabs.accela.data.SteamAppInfo
import com.tachibanalabs.accela.data.SteamAppInfoRepository
import com.tachibanalabs.accela.data.SteamDepot
import com.tachibanalabs.accela.data.SteamInfoBatch
import com.tachibanalabs.accela.data.SteamInfoException
import com.tachibanalabs.accela.data.SteamManifest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** The whole update flow with a fake Hubcap and a fake engine: what is queued, and what is not. */
class GameUpdatesCoordinatorTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val queued = mutableListOf<GameUpdatesCoordinator.UpdateRequest>()
    private val state = MutableStateFlow(AppUiState())

    private var latestGid = "b"
    private var moreDepots = emptyList<SteamDepot>()
    private var steamFailure: SteamInfoException? = null
    private var freeBytes: Long? = null
    private var saved: File? = null
    private var hubcapCalls = 0
    private var hubcap: suspend () -> File = { File("fetched.zip") }
    private var listing: (File) -> DepotList? = { zip("200", "b") }

    private lateinit var gameDir: File
    private lateinit var updates: GameUpdatesCoordinator

    private fun zip(build: String, gid: String) = DepotList(appId = "10", buildId = build, depots = listOf(Depot("11", manifestId = gid, sizeBytes = 5L)))

    private inner class Backend : AccelaBackend {
        override val settings: StateFlow<AppSettings> = MutableStateFlow(AppSettings())
        override suspend fun updateSettings(transform: (AppSettings) -> AppSettings) = settings.value
        override suspend fun probeEngine() = EngineInfo()
        override suspend fun hubcapHealth() = HubcapAccount()
        override suspend fun hubcapTest(apiKey: String) = HubcapAccount()
        override suspend fun hubcapSearch(apiKey: String, query: String, sort: SearchSort, includeHidden: Boolean) = error("unused")
        override suspend fun hubcapDownload(apiKey: String, appId: String, onProgress: (Float?) -> Unit): File {
            hubcapCalls++
            onProgress(0.5f)
            return hubcap()
        }
        override fun manifestFile(appId: String): File? = saved
        override suspend fun scanLibrary(root: String) = LibrarySummary(root = root)
        override suspend fun recentZip(): RecentZip? = null
    }

    private inner class Engine : EngineBridge {
        override val capabilities = EngineCapabilities(realEngine = true)
        override fun run(job: QueueJob, settings: AppSettings, nextJobName: String?, steamInfo: suspend (String) -> SteamAppInfo?): Flow<EngineEvent> = emptyFlow()
        override suspend fun probe() = EngineInfo()
        override suspend fun listZip(zip: File): DepotList? = listing(zip)
    }

    @Before
    fun setUp() {
        gameDir = tmp.newFolder("Game")
        val game = InstalledGame(gameDir.path, "Game", "10", buildId = "100", depots = listOf(InstalledDepot("11", "a", 5L)), goldberg = true)
        state.value = AppUiState(
            settings = AppSettings(hubcapApiKey = "test-key"),
            library = LibrarySummary(root = tmp.root.path, installed = listOf(game)),
            engine = EngineInfo(available = true),
        )
        updates = GameUpdatesCoordinator(
            scope = scope,
            state = state,
            steam = SteamAppInfoRepository(
                cacheFile = File(tmp.root, "cache.json"),
                source = { ids ->
                    steamFailure?.let { throw it }
                    SteamInfoBatch(ids.associateWith { SteamAppInfo(it, buildId = "200", depots = listOf(SteamDepot("11", os = listOf("windows"), manifest = SteamManifest(latestGid, 5L, 2L))) + moreDepots) })
                },
            ),
            backend = Backend(),
            engine = Engine(),
            log = { _, _ -> },
            enqueue = { queued += it },
            freeBytes = { freeBytes },
        )
    }

    @After
    fun tearDown() = scope.cancel()

    private fun await(condition: (AppUiState) -> Boolean): AppUiState = runBlocking { withTimeout(5_000) { state.first(condition) } }

    private fun checkAndUpdate() {
        await { it.updates.rows.isNotEmpty() }
        updates.checkAll()
        await { it.updates.availableCount == 1 && !it.updates.checking }
        updates.update(gameDir.path)
    }

    private fun failure(): UpdateFailure = await { it.updates.failures.isNotEmpty() && it.updates.preparing == null }.updates.failures.getValue(gameDir.path)

    private fun awaitQueued() = runBlocking {
        withTimeout(5_000) { while (queued.isEmpty() || state.value.updates.preparing != null) kotlinx.coroutines.delay(5) }
    }

    @Test
    fun verifiedManifestIsQueuedOnce() {
        checkAndUpdate()
        awaitQueued()
        val request = queued.single()
        assertEquals(listOf("11"), request.ready.depotIds)
        assertEquals("100" to "200", request.fromBuild to request.ready.toBuild)
        assertEquals(1, hubcapCalls)
        assertTrue(state.value.updates.failures.isEmpty())
    }

    @Test
    fun aGameOnARemovedCardIsNotCalledDeleted() {
        val path = "/storage/DEAD-BEEF/Games/Game"
        state.value = state.value.copy(library = state.value.library.copy(installed = state.value.library.installed.map { it.copy(path = path) }))
        await { state -> state.updates.rows.any { it.game.path == path } }
        updates.checkAll()
        await { it.updates.availableCount == 1 && !it.updates.checking }
        updates.update(path)
        val failure = await { it.updates.failures.isNotEmpty() && it.updates.preparing == null }.updates.failures.getValue(path)
        assertEquals("SD card not found", failure.title)
        assertTrue(queued.isEmpty())
        assertEquals("no quota spent on it", 0, hubcapCalls)
    }

    @Test
    fun aCurrentSavedZipCostsNoQuota() {
        saved = File("saved.zip")
        checkAndUpdate()
        awaitQueued()
        assertEquals("saved.zip", queued.single().zip.name)
        assertEquals(0, hubcapCalls)
    }

    @Test
    fun anOldSavedZipIsFetchedAgain() {
        saved = File("saved.zip")
        listing = { if (it.name == "saved.zip") zip("100", "a") else zip("200", "b") }
        checkAndUpdate()
        awaitQueued()
        assertEquals("fetched.zip", queued.single().zip.name)
        assertEquals(1, hubcapCalls)
    }

    private val gb = 1L shl 30

    /** A DLC of 10 GB came out, for someone who took everything there was. */
    private fun newDlc(hubcapHasIt: Boolean) {
        moreDepots = listOf(SteamDepot("13", dlcAppId = "77", manifest = SteamManifest("d", 10 * gb, gb)))
        state.value = state.value.copy(library = state.value.library.copy(installed = state.value.library.installed.map { it.copy(availableDepotIds = setOf("11")) }))
        val dlc = if (hubcapHasIt) listOf(Depot("13", manifestId = "d", sizeBytes = 10 * gb)) else emptyList()
        listing = { zip("200", latestGid).let { it.copy(depots = it.depots + dlc) } }
    }

    @Test
    fun newDlcComesWithTheUpdate() {
        newDlc(hubcapHasIt = true)
        checkAndUpdate()
        awaitQueued()
        assertEquals(listOf("11", "13"), queued.single().ready.depotIds)
        assertEquals(listOf("11", "13"), queued.single().ready.availableDepotIds)
    }

    @Test
    fun dlcThatDoesNotFitDoesNotHoldTheGameBack() {
        newDlc(hubcapHasIt = true)
        freeBytes = gb
        checkAndUpdate()
        awaitQueued()
        assertEquals(listOf("11"), queued.single().ready.depotIds)
        assertEquals("not taken for a refusal: it is offered again", listOf("11"), queued.single().ready.availableDepotIds)
    }

    @Test
    fun dlcAloneThatDoesNotFitSaysSo() {
        latestGid = "a"
        newDlc(hubcapHasIt = true)
        freeBytes = gb
        checkAndUpdate()
        assertEquals("Not enough space", failure().title)
        assertTrue(queued.isEmpty())
    }

    @Test
    fun dlcHubcapDoesNotHaveLeavesTheGameUpToDate() {
        latestGid = "a"
        newDlc(hubcapHasIt = false)
        val meta = File(gameDir, ".accela/meta.json").apply { parentFile!!.mkdirs() }
        meta.writeText("""{"appid":"10","buildid":"100","depots":[{"id":"11","manifestId":"a","size":5}],"available_depots":["11"]}""")
        checkAndUpdate()
        assertFalse(failure().canRetry)
        val after = await { it.updates.availableCount == 0 }
        assertEquals("200", after.updates.version(gameDir.path)?.installedBuild)
        assertTrue(queued.isEmpty())
    }

    @Test
    fun hubcapBehindSteamQueuesNothing() {
        listing = { zip("150", "old") }
        checkAndUpdate()
        assertTrue(failure().body.contains("150"))
        assertTrue(queued.isEmpty())
    }

    @Test
    fun lowSpaceStopsBeforeUsingQuota() {
        freeBytes = 1L
        checkAndUpdate()
        failure()
        assertEquals(0, hubcapCalls)
        assertTrue(queued.isEmpty())
    }

    @Test
    fun missingKeyAndMissingFolderAreExplained() {
        state.value = state.value.copy(settings = AppSettings(hubcapApiKey = ""))
        checkAndUpdate()
        assertEquals(HubcapErrorKind.MISSING_KEY, failure().kind)
        gameDir.delete()
        updates.dismissFailure(gameDir.path)
        updates.update(gameDir.path)
        assertEquals(HubcapErrorKind.NONE, failure().kind)
        assertEquals(0, hubcapCalls)
    }

    @Test
    fun cloudflareContinuesOnlyWhenTheUserOpenedTheCheck() {
        hubcap = { throw HubcapCallException(HubcapFailure(HubcapErrorKind.CLOUDFLARE, Phrase("Cloudflare", "Cloudflare"), Phrase("verify", "verifique"))) }
        checkAndUpdate()
        assertEquals(HubcapErrorKind.CLOUDFLARE, failure().kind)
        assertFalse(updates.resumeAfterVerification())
        hubcap = { File("fetched.zip") }
        updates.awaitVerification(gameDir.path)
        assertTrue(updates.resumeAfterVerification())
        awaitQueued()
        assertEquals(2, hubcapCalls)
        assertTrue(state.value.updates.failures.isEmpty())
    }

    @Test
    fun cancelLeavesNoTrace() {
        hubcap = { awaitCancellation() }
        checkAndUpdate()
        await { it.updates.preparing?.fraction == 0.5f }
        updates.cancelPreparation()
        val after = await { it.updates.preparing == null }
        assertTrue(after.updates.failures.isEmpty())
        assertTrue(queued.isEmpty())
        assertNotNull(after.updates.version(gameDir.path)?.available)
    }

    @Test
    fun offlineCheckIsReportedAndOffersNothing() {
        steamFailure = SteamInfoException("E_STEAM", "offline")
        await { it.updates.rows.isNotEmpty() }
        updates.checkAll()
        val after = await { it.updates.checkFailed && !it.updates.checking }
        assertNull(after.updates.version(gameDir.path)?.available)
        assertNull(after.updates.lastCheckedAtMs)
    }

    @Test
    fun searchResultsReceiveRealSizes() {
        state.value = state.value.copy(hubcap = HubcapUiState(results = listOf(HubcapResult("77", "Other", "", ""))))
        updates.onSearchResults(state.value.hubcap.results)
        assertEquals("≈ 5 B", await { it.hubcap.results.single().sizeLabel.isNotBlank() }.hubcap.results.single().sizeLabel)
    }
}
