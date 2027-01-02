package com.tachibanalabs.accela.ui.state

import com.tachibanalabs.accela.data.GameLibraryScanner
import com.tachibanalabs.accela.data.GameSystem
import com.tachibanalabs.accela.data.PublishedFile
import com.tachibanalabs.accela.data.InstalledGame
import com.tachibanalabs.accela.data.ports.PortCatalogRepository
import com.tachibanalabs.accela.data.ports.PortFiles
import com.tachibanalabs.accela.data.ports.PortReleases
import com.tachibanalabs.accela.data.ports.PortStore
import com.tachibanalabs.accela.data.ports.PortVersion
import com.tachibanalabs.accela.data.update.ApkIdentity
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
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

/** From "Download" to "Open" without a phone. Everything runs in place: each step has ended when a call returns. */
class PortsCoordinatorTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val state = MutableStateFlow(AppUiState())
    private val phone = Phone()
    private lateinit var ports: PortsCoordinator
    private lateinit var apks: File
    private lateinit var game: File

    /** What the network gives; the size in the list is 5. */
    private var body = "apk-1"
    private var gate: CompletableDeferred<Unit>? = null
    private var failure: IOException? = null
    private var downloads = 0

    /** What the projects themselves answer, by address. */
    private val answers = HashMap<String, String>()
    private val confirmed = mutableListOf<String>()

    private inner class Phone : PortPlatform {
        val apps = HashMap<String, ApkIdentity>()
        val sizes = HashMap<String, Long>()
        val opened = mutableListOf<String>()
        val removed = mutableListOf<String>()
        var signer = "good"
        var allowed = true
        var settings = 0
        var installs = 0
        var outcome: InstallOutcome = InstallOutcome.Success

        override fun installed(packageName: String) = apps[packageName]
        override fun installedSize(packageName: String) = sizes[packageName]
        override fun read(apk: File) = ApkIdentity("com.b", 1, setOf(signer))
        override fun canInstall() = allowed
        override fun openInstallPermission(): Boolean { settings++; return true }
        override suspend fun install(apk: File, packageName: String): InstallOutcome {
            installs++
            assertTrue("the installer gets a whole file", apk.isFile)
            if (outcome == InstallOutcome.Success) {
                apps[packageName] = ApkIdentity(packageName, 1, setOf(signer))
                sizes[packageName] = apk.length()
            }
            return outcome
        }
        override fun remove(packageName: String): Boolean { removed += packageName; return true }
        override fun open(packageName: String): Boolean { opened += packageName; return packageName in apps }
        override fun openPage(url: String) = true
        override fun filesChanged() = Unit
    }

    private fun version(repo: String, take: String = """{"as":"zip","what":["**"]}""", needs: String = "linux", size: Int = 5, url: String = "https://x/$repo.apk") =
        """{"repo":"$repo","name":"$repo","needs":"$needs",${if (needs == "none") "" else "\"take\":$take,"}"package":"com.b","signer":"good","apk":{"url":"$url","size":$size}}"""

    private fun start(vararg versions: String) {
        val list = """{"schema":1,"updated":"1","games":{"10":{"name":"Game","versions":[${versions.joinToString()}]}}}"""
        ports = PortsCoordinator(
            scope, state, PortCatalogRepository(listOf(PublishedFile(File(tmp.root, "cache.json"), { list }, { null })), io = Dispatchers.Unconfined),
            phone, PortStore.of(tmp.root), PortReleases(PortStore.of(tmp.root), ask = { answers[it] }, io = Dispatchers.Unconfined), apks, tmp.root,
            download = { _, target, _, onProgress ->
                downloads++
                onProgress(0.5f)
                gate?.await()
                failure?.let { throw it }
                target.writeText(body)
                "sha"
            },
            reread = {}, log = { _, _ -> }, io = Dispatchers.Unconfined,
        )
        scope.launch(start = CoroutineStart.UNDISPATCHED) { ports.confirmed.collect { confirmed += it } }
    }

    private fun gameArrives(system: GameSystem = GameSystem.LINUX) {
        File(game, ".accela").mkdirs()
        File(game, ".accela/meta.json").writeText("""{"appid":"10","buildid":"7"}""")
        File(game, "data.bin").writeText("data")
        state.value = state.value.let { s ->
            s.copy(library = s.library.copy(installed = listOf(InstalledGame(game.path, "Game", "10", buildId = "7", hasMeta = true, system = system, port = "a/b"))))
        }
    }

    private val first: PortVersion get() = state.value.ports.games.getValue("10").versions.first()
    private val step: PortStep get() = state.value.ports.step("10", first, state.value.library)
    private val problem: PortFailure? get() = state.value.ports.failures[PortKey("10", first.repo)]

    @Before
    fun setUp() {
        apks = File(tmp.root, "apks")
        game = tmp.newFolder("Game (Linux)")
    }

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun `the game's download goes on to the app, the files and the installer`() {
        start(version("a/b"))
        assertEquals(GameSystem.LINUX to "a/b", ports.request("10")!!.let { it.first to it.second.repo })
        gate = CompletableDeferred()
        ports.fetchAhead("10")
        assertTrue("the app comes while the game downloads", step is PortStep.Working)
        gameArrives()
        ports.onContentReady(QueueJob(id = "1", fileName = "g.zip", displayName = "Game", appId = "10", system = GameSystem.LINUX, port = JobPort("a/b", "B")))
        gate!!.complete(Unit)
        assertEquals("one download is enough", 1, downloads)
        assertTrue(PortFiles.zipOf(game).isFile)
        assertEquals(mapOf("a/b" to "7"), GameLibraryScanner.readMeta(game)!!.prepared)
        assertEquals("the person is asked, never surprised", PortStep.Install to 0, step to phone.installs)

        ports.act("10")
        assertEquals(PortStep.Open, step)
        assertTrue("the installer doesn't need the file any more", apks.listFiles()!!.isEmpty())
        ports.act("10")
        assertEquals(listOf("com.b"), phone.opened)
    }

    @Test
    fun `an app that isn't the project's never reaches the installer`() {
        start(version("a/b", needs = "none"))
        phone.signer = "stranger"
        ports.act("10")
        assertNotNull(problem)
        assertEquals(0, phone.installs)
        assertTrue(apks.listFiles()!!.isEmpty())
        phone.signer = "good"
        ports.act("10")
        assertEquals("trying again clears it", null to PortStep.Open, problem to step)
    }

    @Test
    fun `without permission it goes on by itself when the person comes back`() {
        start(version("a/b", needs = "none"))
        phone.allowed = false
        ports.act("10")
        assertEquals(1 to 0, phone.settings to phone.installs)
        ports.refresh()
        assertEquals("still not allowed", 0, phone.installs)
        ports.act("10")
        phone.allowed = true
        ports.refresh()
        assertEquals(PortStep.Open, step)
    }

    @Test
    fun `another build in the way is removed first, by Android`() {
        phone.apps["com.b"] = ApkIdentity("com.b", 1, setOf("stranger"))
        start(version("a/b", needs = "none"))
        assertEquals(PortStep.Replace, step)
        ports.act("10")
        assertEquals(listOf("com.b"), phone.removed)
        phone.apps.clear()
        ports.refresh()
        assertEquals(PortStep.Get(content = false, app = true), step)
    }

    @Test
    fun `cancelling and failing leave the button ready to try again`() {
        start(version("a/b", needs = "none"))
        gate = CompletableDeferred()
        ports.act("10")
        ports.cancel("10", first)
        assertEquals(PortStep.Get(content = false, app = true) to null, step to problem)
        gate = null
        failure = IOException("no network")
        ports.act("10")
        assertNotNull(problem)
        assertTrue(apks.listFiles().orEmpty().isEmpty())
        assertTrue(state.value.ports.work.isEmpty())
    }

    @Test
    fun `choosing a version downloads the game only when it is missing`() {
        start(version("a/b"), version("a/alone", needs = "none", url = "https://x/2.apk"))
        val alone = state.value.ports.games.getValue("10").versions.last()
        ports.choose("10")
        ports.confirm("10", first)
        assertEquals("the page starts the download", listOf("10"), confirmed)
        assertNull(state.value.ports.sheet)
        assertEquals(0, downloads)
        ports.confirm("10", alone)
        assertEquals("this one is only an app", listOf("10") to 1, confirmed to phone.installs)
        assertEquals("a/alone", state.value.ports.version("10", state.value.library)!!.repo)
    }

    @Test
    fun `files someone deleted are made again before opening`() {
        phone.apps["com.b"] = ApkIdentity("com.b", 1, setOf("good"))
        start(version("a/b"))
        gameArrives()
        ports.act("10")
        assertEquals(PortStep.Open, step)
        PortFiles.zipOf(game).delete()
        ports.act("10")
        assertTrue(PortFiles.zipOf(game).isFile)
        assertEquals("opening it is one more tap", emptyList<String>(), phone.opened)
        assertFalse(state.value.ports.failures.isNotEmpty())
    }

    @Test
    fun `only an app ACCELA installed is called outdated`() {
        phone.apps["com.b"] = ApkIdentity("com.b", 1, setOf("good"))
        phone.sizes["com.b"] = 4
        start(version("a/b", needs = "none"))
        assertFalse("from somewhere else: it may be newer", state.value.ports.installed.getValue("com.b").outdated)
        PortStore.of(tmp.root).installed("com.b", 4, "https://x/old.apk")
        ports.refresh()
        assertTrue(state.value.ports.installed.getValue("com.b").outdated)
        ports.updateApp("10")
        assertFalse(state.value.ports.installed.getValue("com.b").outdated)
    }

    @Test
    fun `a newer app is found where it is made, before the list knows`() {
        phone.apps["com.b"] = ApkIdentity("com.b", 1, setOf("good"))
        phone.sizes["com.b"] = 5
        PortStore.of(tmp.root).installed("com.b", 5, "https://x/a/b.apk")
        answers["https://api.github.com/repos/a/b/releases?per_page=10"] =
            """[{"tag_name":"v2","published_at":"2027-01-02T00:00:00Z","assets":[{"name":"b.apk","size":5,"browser_download_url":"https://x/a/b-2.apk"}]}]"""
        start(version("a/b", needs = "none"))
        assertEquals("https://x/a/b-2.apk", state.value.ports.games.getValue("10").versions.single().apk.url)
        assertTrue("same size, another app", state.value.ports.installed.getValue("com.b").outdated)
        ports.updateApp("10")
        assertFalse(state.value.ports.installed.getValue("com.b").outdated)
    }

    @Test
    fun `a page that closes starts over, and Search decides for all`() {
        start(version("a/b"))
        ports.setSide("10", true)
        assertTrue(state.value.ports.onAndroid("10", fromSearch = false))
        ports.leave("10")
        assertFalse(state.value.ports.onAndroid("10", fromSearch = true))
        ports.setSearchAndroid(true)
        assertTrue(state.value.ports.onAndroid("10", fromSearch = true))
    }
}
