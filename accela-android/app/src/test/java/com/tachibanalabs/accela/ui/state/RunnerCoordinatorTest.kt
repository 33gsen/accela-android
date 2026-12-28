package com.tachibanalabs.accela.ui.state

import com.tachibanalabs.accela.data.runner.GameRunner
import com.tachibanalabs.accela.data.runner.GameRunners
import com.tachibanalabs.accela.data.runner.InstalledRunner
import com.tachibanalabs.accela.data.runner.RunnerBuild
import com.tachibanalabs.accela.data.runner.RunnerEntry
import com.tachibanalabs.accela.data.runner.RunnerGame
import com.tachibanalabs.accela.data.runner.RunnerOpenResult
import com.tachibanalabs.accela.data.runner.RunnerReadiness
import com.tachibanalabs.accela.ui.stage.toPalcoUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which runner a tap leads to, and what is asked or explained on the way. */
class RunnerCoordinatorTest {
    private class Runner(override val info: InstalledRunner, var readiness: RunnerReadiness, var result: RunnerOpenResult) : GameRunner {
        val games = mutableListOf<RunnerGame>()
        var appOpened = 0
        override fun readiness(game: RunnerGame) = readiness
        override fun open(game: RunnerGame): RunnerOpenResult {
            games += game
            return result
        }
        override fun openApp(): Boolean {
            appOpened++
            return true
        }
    }

    private val native = Runner(InstalledRunner(RunnerBuild.GAMENATIVE, "app.gamenative", "GameNative"), RunnerReadiness.READY, RunnerOpenResult.OPENED_GAME)
    private val hub = Runner(InstalledRunner(RunnerBuild.GAMEHUB, "com.xiaoji.egggame", "GameHub"), RunnerReadiness.APP_ONLY, RunnerOpenResult.OPENED_APP)
    private val deck = Runner(
        InstalledRunner(RunnerBuild.DROIDDECK, "com.droiddeck.launcher", "DroidDeck", listOf(RunnerEntry.DROIDDECK_VIEW)),
        RunnerReadiness.IF_IN_LIBRARY,
        RunnerOpenResult.OPENED_GAME,
    )

    private var found: List<GameRunner> = emptyList()
    private val state = MutableStateFlow(AppUiState())

    // Everything runs in place, so each call is finished when it returns.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val asked = mutableListOf<RunnerAsked>()
    private val coordinator = RunnerCoordinator(
        scope,
        state,
        object : GameRunners {
            override fun installed() = found
            override fun openFolder(game: RunnerGame) = true
        },
        io = Dispatchers.Unconfined,
    ).also { c -> scope.launch { c.asked.collect { asked += it } } }

    private val sheet get() = state.value.runners.sheet
    private fun open() = coordinator.open("Hollow Knight", "/nowhere", "367520")

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun `the only runner opens the game without asking`() {
        for (runner in listOf(native, deck)) {
            found = listOf(runner)
            open()
            assertEquals(listOf(RunnerGame("Hollow Knight", "/nowhere", 367520)), runner.games)
            assertNull(sheet)
        }
        assertEquals("only the runner that may not have the game", listOf(deck.info), asked.map { it.runner })
    }

    @Test
    fun `with several runners the user picks, and GameNative is not assumed`() {
        found = listOf(hub, deck, native)
        open()
        assertEquals("the ones that open it come first", listOf(native.info, deck.info, hub.info), sheet!!.rows.map { it.runner })
        assertTrue(state.value.runners.choosing)
        assertEquals(emptyList<RunnerGame>(), native.games)
        coordinator.pick(deck.info)
        assertEquals(1, deck.games.size)
        assertNull(sheet)
        assertEquals(emptyList<RunnerGame>(), native.games + hub.games)
    }

    @Test
    fun `an app that cannot start the game leaves its instructions behind`() {
        found = listOf(hub)
        open()
        assertEquals(hub.info, sheet!!.guide!!.row.runner)
        assertFalse(sheet!!.guide!!.failed)
        assertFalse("nothing to choose", state.value.runners.choosing)
        coordinator.openApp(hub.info)
        assertEquals(1, hub.appOpened)
        assertEquals("the app is opened, not the game again", 1, hub.games.size)
        coordinator.dismiss()
        assertNull(sheet)
    }

    @Test
    fun `without runners the sheet says so, and notices one being installed`() {
        open()
        assertEquals(emptyList<RunnerRow>(), sheet!!.rows)
        assertFalse(state.value.runners.choosing)
        found = listOf(native)
        coordinator.refresh()
        assertEquals(listOf(native.info), sheet!!.rows.map { it.runner })
        assertEquals(listOf("GameNative"), state.value.runners.names)
    }

    @Test
    fun `coming back with the game added turns the instructions into an open button`() {
        native.readiness = RunnerReadiness.NEEDS_ADDING
        native.result = RunnerOpenResult.OPENED_APP
        found = listOf(native)
        open()
        assertEquals(RunnerReadiness.NEEDS_ADDING, sheet!!.guide!!.row.readiness)
        native.readiness = RunnerReadiness.READY
        coordinator.refresh()
        assertEquals(RunnerReadiness.READY, sheet!!.guide!!.row.readiness)
        found = listOf(hub)
        coordinator.refresh()
        assertNull("its app is gone: back to the list", sheet!!.guide)
    }

    @Test
    fun `a runner removed meanwhile is not opened`() {
        found = listOf(native, deck)
        open()
        found = listOf(native)
        coordinator.pick(deck.info)
        assertEquals(emptyList<RunnerGame>(), deck.games + native.games)
        assertEquals(listOf(native.info), sheet!!.rows.map { it.runner })
    }

    @Test
    fun `failures and unanswered requests lead to the runner's page`() {
        native.result = RunnerOpenResult.FAILED
        found = listOf(native, deck)
        open()
        coordinator.pick(native.info)
        assertTrue(sheet!!.guide!!.failed)
        coordinator.backToList()
        coordinator.pick(deck.info)
        coordinator.guide(asked.single())
        assertEquals(deck.info, sheet!!.guide!!.row.runner)
        assertFalse(sheet!!.guide!!.failed)
    }

    @Test
    fun `the list opens on request even with one runner`() {
        found = listOf(native)
        coordinator.choose("Hollow Knight", null, null)
        assertEquals(listOf(native.info), sheet!!.rows.map { it.runner })
        coordinator.guide(native.info)
        assertEquals(native.info, sheet!!.guide!!.row.runner)
        assertEquals(emptyList<RunnerGame>(), native.games)
    }

    @Test
    fun `the second screen knows the runners and that the main one is asking`() {
        fun stage() = state.value.toPalcoUiState(null, null, null)
        assertNull("not looked at yet", stage().runners)
        found = listOf(native, deck)
        open()
        assertEquals(listOf("GameNative", "DroidDeck"), stage().runners)
        assertTrue(stage().choosingRunner)
        coordinator.guide(deck.info)
        assertFalse(stage().choosingRunner)
    }
}
