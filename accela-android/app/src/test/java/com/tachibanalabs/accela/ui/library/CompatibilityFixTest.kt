package com.tachibanalabs.accela.ui.library

import com.tachibanalabs.accela.ui.i18n.AppLanguage
import com.tachibanalabs.accela.ui.i18n.AppText
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Collections

/** The manual fix: who gets it, what it says and that nothing runs over it. */
class CompatibilityFixTest {
    private val missing = LibraryGameUi(id = "/g", name = "Old Game", appId = "367520", path = "/g", goldberg = false, fixable = true)
    private val fixed = missing.copy(goldberg = true, fixReversible = true)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    @Before
    fun setUp() = AppText.setLanguageForTest(AppLanguage.EN)

    @After
    fun tearDown() {
        AppText.setLanguageForTest(AppLanguage.EN)
        scope.cancel()
    }

    private fun offered(game: LibraryGameUi, working: Boolean = false, locked: Boolean = false, jobRunning: Boolean = false) =
        CompatibilityFix.offered(game, working, locked, jobRunning)

    @Test
    fun `apply is only for games that miss it`() {
        assertEquals(CompatibilityFix.APPLY, offered(missing))
        assertEquals("the same place offers the way back", CompatibilityFix.REMOVE, offered(fixed))
        assertNull("nothing to swap in this game", offered(missing.copy(fixable = false)))
        assertNull("the fix needs the game's number", offered(missing.copy(appId = null)))
        assertNull("not a Steam number", offered(missing.copy(appId = "my-game")))
    }

    @Test
    fun `undo is only offered with the originals at hand`() {
        assertNull(offered(fixed.copy(fixReversible = false)))
    }

    @Test
    fun `nothing is offered while files may be changing`() {
        for (game in listOf(missing, fixed)) {
            assertNull(offered(game, working = true))
            assertNull(offered(game, locked = true))
            assertNull(offered(game, jobRunning = true))
        }
    }

    @Test
    fun `the question says what changes and that it can be undone, without internal names`() {
        val said = AppLanguage.entries.flatMap { lang ->
            AppText.setLanguageForTest(lang)
            CompatibilityFix.entries.flatMap { listOf(it.label, it.question, it.confirm, it.explanation("Old Game")) }
        }
        assertTrue(said.none { it.isBlank() || Regex("goldberg|steamless|depot|steam_api", RegexOption.IGNORE_CASE).containsMatchIn(it) })
        AppText.setLanguageForTest(AppLanguage.EN)
        val apply = CompatibilityFix.APPLY.explanation("Old Game")
        assertTrue(apply, "Steam DLL" in apply && "undo" in apply)
        AppText.setLanguageForTest(AppLanguage.PT_BR)
        assertEquals("Aplicar correção", CompatibilityFix.APPLY.label)
        assertTrue("desfazer" in CompatibilityFix.APPLY.explanation("Old Game"))
    }

    @Test
    fun `games with nothing to fix stay out of the no compatibility filter`() {
        val state = LibraryUiState(games = listOf(missing, fixed.copy(id = "/f"), missing.copy(id = "/n", fixable = false)), filter = LibraryFilter.NO_GOLDBERG)
        assertEquals(listOf("/g"), state.visibleGames.map { it.id })
        assertTrue(LibraryFilter.NO_GOLDBERG in state.filters)
    }

    // ---- controller -----------------------------------------------------------------------------

    private inner class Source(@Volatile var game: LibraryGameUi) : LibraryDataSource {
        val calls: MutableList<String> = Collections.synchronizedList(mutableListOf<String>())
        val gate = CompletableDeferred<LibraryOpResult>()

        override suspend fun scan(root: String): LibraryScanResult {
            calls += "scan"
            return LibraryScanResult(root, listOf(game))
        }
        override fun openFolder(game: LibraryGameUi) = true
        override fun shareText(text: String) = true
        override fun openAppSettings() = true
        override suspend fun applyGoldberg(game: LibraryGameUi): LibraryOpResult {
            calls += "apply"
            return gate.await()
        }
        override suspend fun removeGoldberg(game: LibraryGameUi): LibraryOpResult {
            calls += "remove"
            return gate.await()
        }
        override suspend fun deleteGame(game: LibraryGameUi) = LibraryOpResult.Ok("deleted")
        fun count(call: String) = calls.count { it == call }
    }

    private suspend fun LibraryController.until(what: (LibraryUiState) -> Boolean) = withTimeout(5_000) { state.first(what) }

    @Test
    fun `a second tap or a scan during the change waits, and the folder has the last word`() = runBlocking {
        val source = Source(missing)
        val ctrl = LibraryController(source, "/root", scope)
        ctrl.load()
        ctrl.until { it.games.isNotEmpty() && !it.loading }
        val said = mutableListOf<String>()
        val listening = scope.launch { ctrl.events.collect { if (it is LibraryEvent.Message) said += it.text } }

        ctrl.changeFix(missing, CompatibilityFix.APPLY)
        assertEquals(LibraryWork.APPLYING_FIX, ctrl.state.value.workOn(missing))
        ctrl.changeFix(missing, CompatibilityFix.APPLY)
        ctrl.changeFix(missing, CompatibilityFix.REMOVE)
        ctrl.deleteGame(missing)
        ctrl.refresh()
        assertEquals("one change, no scan on top of it", listOf("scan", "apply"), source.calls.toList())

        source.game = fixed
        source.gate.complete(LibraryOpResult.Ok("done"))
        ctrl.until { it.busyGameId == null && it.games.single().goldberg }
        withTimeout(5_000) { while (source.count("scan") < 2) delay(5) }
        assertEquals(CompatibilityFix.REMOVE, offered(ctrl.state.value.games.single()))
        assertEquals(listOf("done"), said)
        listening.cancel()
    }

    @Test
    fun `a failure leaves the game as it was and is told`() = runBlocking {
        val source = Source(missing)
        val ctrl = LibraryController(source, "/root", scope)
        ctrl.load()
        ctrl.until { it.games.isNotEmpty() && !it.loading }
        source.gate.complete(LibraryOpResult.Failed("no space"))
        val said = mutableListOf<LibraryEvent>()
        val listening = scope.launch { ctrl.events.collect { said += it } }
        ctrl.changeFix(missing, CompatibilityFix.APPLY)
        ctrl.until { it.busyGameId == null }
        assertFalse(ctrl.state.value.games.single().goldberg)
        assertEquals(listOf<LibraryEvent>(LibraryEvent.Message("no space")), said)
        listening.cancel()
    }
}
