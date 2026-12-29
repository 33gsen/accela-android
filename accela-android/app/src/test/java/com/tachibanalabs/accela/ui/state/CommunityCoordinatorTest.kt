package com.tachibanalabs.accela.ui.state

import com.tachibanalabs.accela.data.ConfigLaunchBlock
import com.tachibanalabs.accela.data.ConfigLaunchResult
import com.tachibanalabs.accela.data.community.CommunityCache
import com.tachibanalabs.accela.data.community.CommunityFailure
import com.tachibanalabs.accela.data.community.CommunityGame
import com.tachibanalabs.accela.data.community.CommunityRepository
import com.tachibanalabs.accela.data.community.FakeApi
import com.tachibanalabs.accela.data.community.GameLookup
import com.tachibanalabs.accela.data.community.ReportsPage
import com.tachibanalabs.accela.data.community.RunnerChoice
import com.tachibanalabs.accela.data.community.S25
import com.tachibanalabs.accela.data.community.offline
import com.tachibanalabs.accela.data.community.report
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** What the screens see: when a game is asked about, what stays on failure, and the switch. */
class CommunityCoordinatorTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val api = FakeApi()
    private val settings = MutableStateFlow(AppSettings())
    private val state = MutableStateFlow(AppUiState())
    private val links = mutableListOf<String>()
    private var saved: AppSettings? = null
    private val dir get() = File(tmp.root, "community")
    private var now = 1_000_000_000L
    private var block: ConfigLaunchBlock? = null
    private var launchResult: ConfigLaunchResult = ConfigLaunchResult.Opened
    private val launched = mutableListOf<Pair<String, String>>()

    private fun coordinator() = CommunityCoordinator(
        scope = scope,
        state = state,
        settings = settings,
        repository = CommunityRepository(api, CommunityCache(dir), scope, { settings.value.communityEnabled }, { now }, Dispatchers.Default),
        identity = { S25 },
        installedRunners = { setOf("GameNative") },
        showLink = { links.add(it) },
        savedSettings = { saved ?: settings.value },
        io = Dispatchers.Default,
        launchBlock = { block },
        launchConfig = { appId, config ->
            launched += appId to config
            launchResult
        },
    )

    @After
    fun tearDown() = scope.cancel()

    private fun test(block: suspend CoroutineScope.() -> Unit) = runBlocking { withTimeout(10_000) { block() } }
    private fun shown(id: String = "10") = state.value.community.games[id]

    @Test
    fun `a report opens with its own configuration and a refusal looks again`() = test {
        api.onConfig = { """{ "dxwrapper":"dxvk" }""" }
        val community = coordinator()
        assertEquals(ConfigLaunchResult.Failed, community.openWithConfig("10", "a"))
        assertTrue("nothing to send yet", launched.isEmpty())
        community.checkLaunch("10")
        state.first { it.community.launches["10"] == ConfigLaunchState(null) }
        community.loadConfig("a")
        state.first { it.community.configs["a"] is CommunityConfigState.Ready }
        assertEquals(ConfigLaunchResult.Opened, community.openWithConfig("10", "a"))
        assertEquals(listOf("10" to """{ "dxwrapper":"dxvk" }"""), launched)
        block = ConfigLaunchBlock.NOT_INSTALLED
        launchResult = ConfigLaunchResult.NotInstalled
        assertEquals(ConfigLaunchResult.NotInstalled, community.openWithConfig("10", "a"))
        state.first { it.communityOf("10")?.launch?.block == ConfigLaunchBlock.NOT_INSTALLED }
    }

    @Test
    fun `opening a game loads it once and reads the cache afterwards`() = test {
        val community = coordinator()
        community.open("10")
        val first = shown()!!
        assertEquals(3, first.game?.reports?.size)
        assertFalse(first.loading)
        assertEquals(setOf("GameNative"), state.value.community.installed)
        assertNotNull(state.value.community.device?.exact)
        community.open("10")
        assertEquals(1, api.count("lookup"))
        assertEquals(first, shown())
    }

    @Test
    fun `passing by a game asks nothing`() = test {
        val community = coordinator()
        val passing = launch { community.open("10") }
        state.first { it.community.games["10"]?.loading == true }
        passing.cancelAndJoin()
        delay(CommunityCoordinator.SETTLE_MS + 100)
        assertEquals(emptyList<String>(), api.calls)
        assertEquals(false, shown()?.loading)
    }

    @Test
    fun `offline shows the old answer, marked`() = test {
        val community = coordinator()
        community.open("10")
        val before = shown()!!
        now += CommunityRepository.GAME_TTL_MS
        api.onLookup = { offline() }
        community.open("10")
        assertEquals(before.copy(failure = CommunityFailure.OFFLINE), shown())
    }

    @Test
    fun `retry asks right away and clears the failure`() = test {
        val community = coordinator()
        val lookup = api.onLookup
        api.onLookup = { offline() }
        community.open("10")
        assertEquals(CommunityFailure.OFFLINE, shown()?.failure)
        assertNull(shown()?.game)
        api.onLookup = lookup
        community.retry("10")
        val done = state.first { it.community.games["10"]?.game != null && it.community.games["10"]?.loading == false }
        assertNull(done.community.games["10"]?.failure)
    }

    @Test
    fun `load more appends, and a failure leaves the list alone`() = test {
        api.onReports = { cursor -> if (cursor == null) ReportsPage(listOf(report("c")), "p2") else offline() }
        val community = coordinator()
        community.open("10")
        community.loadMore("10")
        state.first { it.community.games["10"]?.moreFailed == true }
        assertEquals(3, shown()?.game?.reports?.size)
        api.onReports = { ReportsPage(listOf(report("d")), null) }
        community.loadMore("10")
        state.first { it.community.games["10"]?.game?.reports?.size == 4 }
        assertNull(shown()?.game?.nextCursor)
    }

    @Test
    fun `switching off empties the screen and the disk, and nothing is asked`() = test {
        val community = coordinator()
        community.open("10")
        assertTrue(dir.exists())
        settings.value = AppSettings(communityEnabled = false)
        state.first { it.community == CommunityUiState() }
        assertFalse(dir.exists())
        val asked = api.calls.size
        community.open("10")
        community.retry("10")
        community.loadMore("10")
        community.loadConfig("a")
        delay(CommunityCoordinator.SETTLE_MS + 100)
        assertEquals(asked, api.calls.size)
        assertEquals(CommunityUiState(), state.value.community)
    }

    @Test
    fun `right after launch the saved choice counts, not the default`() = test {
        saved = AppSettings(communityEnabled = false)
        coordinator().open("10")
        assertEquals(emptyList<String>(), api.calls)
        assertEquals(CommunityUiState(), state.value.community)
    }

    @Test
    fun `configuration of a report, and one that does not exist`() = test {
        val community = coordinator()
        api.onConfig = { """{"a":1}""" }
        community.loadConfig("r1")
        state.first { it.community.configs["r1"] == CommunityConfigState.Ready("""{"a":1}""") }
        api.onConfig = { offline() }
        community.loadConfig("r2")
        state.first { it.community.configs["r2"] == CommunityConfigState.Unavailable(retry = true) }
    }

    @Test
    fun `only the last games stay in memory`() = test {
        api.onLookup = { GameLookup(CommunityGame(it)) }
        val community = coordinator()
        (1..10).forEach { community.open("$it") }
        assertEquals((3..10).map { "$it" }, state.value.community.games.keys.toList())
    }

    @Test
    fun `a screen gets nothing when off or for a game without a Steam AppID`() {
        val on = AppUiState(community = CommunityUiState(runner = RunnerChoice.All))
        assertEquals(RunnerChoice.All, on.communityOf(" 367520 ")?.runner)
        assertEquals("367520", on.communityOf(" 367520 ")?.appId)
        for (id in listOf(null, "", "0", "-5", "abc", "12a", "/storage/emulated/0/Game", "12345678901")) assertNull(id, on.communityOf(id))
        assertNull(on.copy(settings = AppSettings(communityEnabled = false)).communityOf("367520"))
    }

    @Test
    fun `custom game identifiers never reach EmuReady`() = test {
        coordinator().open("My Custom Game")
        assertEquals(emptyList<String>(), api.calls)
        assertEquals(emptyMap<String, CommunityGameState>(), state.value.community.games)
    }
}
