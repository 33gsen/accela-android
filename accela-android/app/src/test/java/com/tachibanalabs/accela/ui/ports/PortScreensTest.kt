package com.tachibanalabs.accela.ui.ports

import com.tachibanalabs.accela.data.GameSystem
import com.tachibanalabs.accela.data.InstalledGame
import com.tachibanalabs.accela.data.ports.PortApk
import com.tachibanalabs.accela.data.ports.PortGame
import com.tachibanalabs.accela.data.ports.PortHandover
import com.tachibanalabs.accela.data.ports.PortLine
import com.tachibanalabs.accela.data.ports.PortNeed
import com.tachibanalabs.accela.data.ports.PortTake
import com.tachibanalabs.accela.data.ports.PortVersion
import com.tachibanalabs.accela.ui.i18n.AppLanguage
import com.tachibanalabs.accela.ui.i18n.AppText
import com.tachibanalabs.accela.ui.stage.FocusCta
import com.tachibanalabs.accela.ui.stage.FocusCtaPolicy
import com.tachibanalabs.accela.ui.stage.FocusSide
import com.tachibanalabs.accela.ui.stage.PalcoManifestFetch
import com.tachibanalabs.accela.ui.state.AppUiState
import com.tachibanalabs.accela.ui.state.HubcapResult
import com.tachibanalabs.accela.ui.state.InstalledPort
import com.tachibanalabs.accela.ui.state.PortKey
import com.tachibanalabs.accela.ui.state.PortStage
import com.tachibanalabs.accela.ui.state.PortStep
import com.tachibanalabs.accela.ui.state.PortWork
import com.tachibanalabs.accela.ui.state.PortsUiState
import com.tachibanalabs.accela.ui.state.RunnersUiState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** What the screens say and do about the Android versions of a game. */
class PortScreensTest {
    private val language = AppText.language

    @Before
    fun english() { AppText.setLanguageForTest(AppLanguage.EN) }

    @After
    fun restore() { AppText.setLanguageForTest(language) }

    private fun version(repo: String, need: PortNeed = PortNeed.GAME, system: GameSystem = GameSystem.WINDOWS, take: PortTake? = PortTake(PortHandover.FOLDER), two: Boolean = false, downloads: Long = 1, copy: String? = null) =
        PortVersion(repo, repo.substringAfter('/'), "someone", need, system, copy, take, twoScreens = two, packageName = "com.${repo.substringAfter('/')}", signer = "s", downloads = downloads, apk = PortApk("https://x/$repo.apk", 100L))

    private val folder = version("a/folder", downloads = 5)
    private val dual = version("a/dual", two = true, downloads = 50)
    private val switch = version("a/switch", PortNeed.OWN, take = null, copy = "switch", downloads = 900)
    private val linux = version("a/linux", system = GameSystem.LINUX, take = PortTake(PortHandover.ZIP, what = listOf("**")))

    private fun state(vararg versions: PortVersion, copies: List<InstalledGame> = emptyList(), ports: (PortsUiState) -> PortsUiState = { it }): AppUiState {
        val base = AppUiState()
        return base.copy(
            library = base.library.copy(installed = copies),
            ports = ports(PortsUiState(games = mapOf("10" to PortGame("10", "Game", versions.toList())))),
        )
    }

    private fun copy(system: GameSystem = GameSystem.WINDOWS, port: String? = null, prepared: Map<String, String> = emptyMap()) =
        InstalledGame("/storage/emulated/0/Games/ACCELA/Game", "Game", "10", buildId = "7", hasMeta = true, system = system, port = port, prepared = prepared)

    private fun installed(v: PortVersion, signer: String = "s", outdated: Boolean = false) = mapOf(v.packageName to InstalledPort(setOf(signer), outdated))

    private fun AppUiState.view(v: PortVersion) = port("10", v)

    @Test
    fun `a page starts where Search is and Home always on PC`() {
        val searching = state(folder) { it.copy(searchAndroid = true) }
        assertTrue(searching.portOf("10", fromSearch = true)!!.android)
        assertFalse(searching.portOf("10", fromSearch = false)!!.android)
        assertNull("no Android version, no switch", searching.portOf("99", fromSearch = true))
        assertFalse("the person's own choice wins", searching.copy(ports = searching.ports.copy(sides = mapOf("10" to false))).portOf("10", true)!!.android)
    }

    @Test
    fun `every version says which copy it needs`() {
        fun own(copy: String) = PortCopy.needs(version("a/b", PortNeed.OWN, take = null, copy = copy))
        assertEquals(listOf("Windows version", "Linux version", "Mac version"), GameSystem.entries.sortedBy { listOf(GameSystem.WINDOWS, GameSystem.LINUX, GameSystem.MAC).indexOf(it) }.map { PortCopy.needs(version("a/b", system = it)) })
        assertEquals("Xbox 360 ROM", own("xbox360"))
        assertEquals("Nintendo Switch ROM", own("switch"))
        assertEquals("PlayStation 2 ROM", own("ps2"))
        assertEquals("GOG version", own("GOG"))
        assertEquals("Phone version", own("mobile"))
        assertEquals("Only the app", PortCopy.needs(version("a/b", PortNeed.NOTHING, take = null)))
        AppText.setLanguageForTest(AppLanguage.PT_BR)
        assertEquals("ROM de Xbox 360", own("xbox360"))
        assertEquals("Versão de Windows", PortCopy.needs(folder))
    }

    @Test
    fun `the Android filter keeps only games that have a version`() {
        val base = state(folder)
        val all = base.copy(hubcap = base.hubcap.copy(results = listOf(HubcapResult("10", "Game", "", ""), HubcapResult("11", "Other", "", ""))))
        assertEquals(2, all.searchResults().size)
        assertEquals(listOf("10"), all.copy(ports = all.ports.copy(searchAndroid = true)).searchResults().map { it.appId })
    }

    @Test
    fun `best is for this device and popular is what people download`() {
        val phone = state(folder, dual, switch)
        assertEquals(listOf(true, false, false), phone.portsOf("10").map { it.best })
        assertEquals("most downloaded, even if it needs something else", listOf(false, false, true), phone.portsOf("10").map { it.popular })
        val thor = state(folder, dual, switch) { it.copy(twoScreens = true) }
        assertEquals(dual, thor.ports.version("10", thor.library))
        assertNull("one version has nothing to be compared with", PortCopy.badges(state(folder).view(folder), false))
    }

    @Test
    fun `the page keeps to the version already on the device`() {
        val s = state(folder, dual, linux, copies = listOf(copy(GameSystem.LINUX, "a/linux")))
        assertEquals(linux, s.ports.version("10", s.library))
        assertEquals("until another one is picked", dual, s.ports.copy(picked = mapOf("10" to "a/dual")).version("10", s.library))
    }

    @Test
    fun `from nothing to open, one step at a time`() {
        assertEquals(PortStep.Get(content = true, app = true), state(folder).view(folder).step)
        val here = state(folder, copies = listOf(copy()))
        assertEquals("the PC game already here serves it", PortStep.Get(content = false, app = true), here.view(folder).step)
        val fetched = state(folder, copies = listOf(copy())) { it.copy(fetched = setOf(folder.apk.url)) }
        assertEquals(PortStep.Install, fetched.view(folder).step)
        assertEquals(PortStep.Open, state(folder, copies = listOf(copy())) { it.copy(installed = installed(folder)) }.view(folder).step)
        assertEquals("someone else's build is in the way", PortStep.Replace, state(folder, copies = listOf(copy())) { it.copy(installed = installed(folder, "other")) }.view(folder).step)
        assertEquals("the app alone is not the game", PortStep.Get(content = true, app = false), state(folder) { it.copy(installed = installed(folder)) }.view(folder).step)
    }

    @Test
    fun `a Linux version needs the Linux copy and the files made from this build`() {
        assertEquals(PortStep.Get(content = true, app = true), state(linux, copies = listOf(copy())).view(linux).step)
        fun made(build: String) = state(linux, copies = listOf(copy(GameSystem.LINUX, "a/linux", mapOf("a/linux" to build)))) { it.copy(installed = installed(linux)) }.view(linux).step
        assertEquals(PortStep.Open, made("7"))
        assertEquals("the game was updated since", PortStep.Get(content = false, app = false), made("6"))
    }

    @Test
    fun `the button and what is beside it`() {
        fun cta(s: AppUiState, v: PortVersion, fetch: PalcoManifestFetch? = null, available: Boolean = true) = FocusCtaPolicy.android(s.view(v), available, fetch)
        assertEquals(FocusCta.DOWNLOAD, cta(state(folder), folder))
        assertEquals(FocusCta.UNAVAILABLE, cta(state(folder), folder, available = false))
        assertEquals("nothing comes from the game's package", FocusCta.DOWNLOAD, cta(state(switch), switch, available = false))
        assertEquals(FocusCta.FETCHING, cta(state(folder), folder, PalcoManifestFetch("10", PalcoManifestFetch.Stage.FETCHING)))
        val ready = state(folder, dual, copies = listOf(copy())) { it.copy(installed = installed(folder, outdated = true)) }
        assertEquals(FocusCta.PLAY, cta(ready, folder))
        assertEquals(FocusSide.UPDATE_APP, FocusCtaPolicy.androidSide(ready.view(folder), FocusCta.PLAY))
        val working = state(folder) { it.copy(work = mapOf(PortKey("10", "a/folder") to PortWork(PortStage.FETCHING, 0.42f))) }
        assertEquals(FocusCta.FETCHING, cta(working, folder))
        assertEquals(FocusSide.CANCEL_APP, FocusCtaPolicy.androidSide(working.view(folder), FocusCta.FETCHING))
        assertEquals("Downloading · 42%", PortCopy.working((working.view(folder).step as PortStep.Working).work))
        assertTrue("several versions: Download asks which", state(folder, dual).view(folder).asks)
        assertTrue("the only one is shown too", state(folder).view(folder).asks)
        assertFalse("nothing to choose any more", ready.view(folder).asks)
    }

    @Test
    fun `sizes count what is still missing`() {
        assertNull("unknown until Steam answers", state(folder).view(folder).bytes)
        assertEquals(1100L, state(folder) { it.copy(gameBytes = mapOf(("10" to GameSystem.WINDOWS) to 1000L)) }.view(folder).bytes)
        assertEquals("only the app", 100L, state(folder, copies = listOf(copy())).view(folder).bytes)
    }

    @Test
    fun `the Library opens a copy with the version it is for`() {
        val path = copy().path
        assertNull(state(folder, copies = listOf(copy())).portFor(path))
        val pc = state(folder, copies = listOf(copy())) { it.copy(installed = installed(folder)) }
        assertNull("the apps weren't looked at yet", pc.portFor(path))
        val alone = pc.copy(runners = RunnersUiState(installed = emptyList()))
        assertEquals("nothing else opens it: no list with one row", "10" to folder, alone.portFor(path))
        assertEquals(mapOf(path to AndroidCopy.READY), alone.androidCopies())
        val old = alone.copy(ports = alone.ports.copy(installed = installed(folder, outdated = true)))
        assertEquals(mapOf(path to AndroidCopy.OUTDATED), old.androidCopies())
        assertEquals(mapOf(path to AndroidCopy.UNFINISHED), state(folder, copies = listOf(copy(port = "a/folder"))).androidCopies())
        assertEquals("10" to folder, state(folder, dual, copies = listOf(copy(port = "a/folder"))).portFor(path))
        assertEquals("the project changed its name", "10" to linux, state(folder, linux, copies = listOf(copy(GameSystem.LINUX, "a/old"))).portFor(path))
    }

    @Test
    fun `texts say what to do in plain words`() {
        assertEquals("You need your own Nintendo Switch ROM. ACCELA doesn't have it.", PortCopy.notice(switch))
        assertNull(PortCopy.notice(folder))
        val ready = state(folder, copies = listOf(copy())) { it.copy(installed = installed(folder)) }.view(folder)
        assertEquals("The first time, it asks where the game is. Choose Games › ACCELA › Game.", PortCopy.caption(ready))
        assertEquals("By someone", PortCopy.line(folder))
        assertEquals("Uses both screens", PortCopy.line(dual))
        assertEquals("Bigger cards", PortCopy.line(folder.copy(line = PortLine("Bigger cards", "Cartas maiores"))))
        assertEquals(listOf("999", "1.5K", "138K", "2M"), listOf(999L, 1_500L, 138_318L, 2_000_000L).map(PortCopy::count))
        AppText.setLanguageForTest(AppLanguage.PT_BR)
        assertEquals("1,5 mil", PortCopy.count(1_500L))
        assertEquals("Você precisa da sua própria ROM de Nintendo Switch. O ACCELA não tem.", PortCopy.notice(switch))
    }

    @Test
    fun `no text uses the words of the trade`() {
        val all = listOf(folder, dual, switch, linux, version("a/hand", take = PortTake(PortHandover.HAND)), version("a/page", PortNeed.PAGE, take = null), version("a/login", PortNeed.ACCOUNT, take = null))
        for (l in AppLanguage.entries) {
            AppText.setLanguageForTest(l)
            for (v in all) for (step in listOf(PortStep.Get(true, true), PortStep.Install, PortStep.Replace, PortStep.Open)) {
                val text = PortCopy.caption(PortView("10", v, step = step, folder = "/sdcard/Games/Game"))
                assertFalse(text, Regex("recomp|\\bport\\b|\\bAPK\\b|manifest|depot", RegexOption.IGNORE_CASE).containsMatchIn(text))
            }
        }
    }
}
