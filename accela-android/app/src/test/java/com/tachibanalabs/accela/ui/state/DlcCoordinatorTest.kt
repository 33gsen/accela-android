@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.tachibanalabs.accela.ui.state

import com.tachibanalabs.accela.data.DlcChange
import com.tachibanalabs.accela.data.GameVersion
import com.tachibanalabs.accela.data.InstalledDlc
import com.tachibanalabs.accela.data.InstalledGame
import com.tachibanalabs.accela.data.SteamAppInfo
import com.tachibanalabs.accela.data.SteamDepot
import com.tachibanalabs.accela.data.SteamManifest
import com.tachibanalabs.accela.ui.dlc.DlcCopy
import com.tachibanalabs.accela.ui.i18n.AppLanguage
import com.tachibanalabs.accela.ui.i18n.AppText
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** A game with DLC asks which of it to bring, and nobody is left waiting for Steam. */
class DlcCoordinatorTest {
    private val language = AppText.language
    private val gb = 1L shl 30
    private val state = MutableStateFlow(AppUiState())
    private val started = mutableListOf<Set<String>>()
    private val faces = HashMap<String, DlcFace>()
    private val asked = mutableListOf<String>()
    private var scope: CoroutineScope? = null
    private var content: suspend (String) -> SteamAppInfo? = { game }
    private var store: suspend (List<String>) -> Unit = { faces["71"] = DlcFace("Game™ - The Big One", "cover") }

    private fun depot(id: String, size: Long?, dlc: String? = null) = SteamDepot(id, dlcAppId = dlc, manifest = SteamManifest("m$id", size))
    private val game = SteamAppInfo("10", "Game", depots = listOf(depot("11", 50 * gb), depot("12", 4 * gb, "70"), depot("13", 16 * gb, "71")))

    @Before
    fun english() { AppText.setLanguageForTest(AppLanguage.EN) }

    @After
    fun stop() {
        AppText.setLanguageForTest(language)
        scope?.cancel()
    }

    private fun TestScope.coordinator(): DlcCoordinator {
        val own = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler)).also { scope = it }
        return DlcCoordinator(
            own, state, { content(it) },
            sources = listOf({ ids -> asked += "store $ids"; store(ids) }, { ids -> asked += "steam $ids"; ids.forEach { faces[it] = DlcFace("Old pack") } }),
            face = { faces[it] ?: DlcFace() },
        )
    }

    private val question get() = state.value.dlc.questions.firstOrNull()
    private fun DlcCoordinator.download(appId: String? = "10") = before(appId, "Game") { started += it }

    @Test
    fun `the DLC is asked about, biggest first, with names and covers`() = runTest {
        val dlc = coordinator()
        dlc.download()
        advanceUntilIdle()
        assertTrue("nothing starts before the answer", started.isEmpty())
        assertEquals(listOf(DlcItem("71", "The Big One", "cover", 16 * gb), DlcItem("70", "Old pack", null, 4 * gb)), question!!.items)
        assertEquals("only what the store doesn't know is asked of Steam", listOf("store [71, 70]", "steam [70]"), asked)
        assertFalse(question!!.loading)
        assertTrue(state.value.dlc.isAsking("10"))
        dlc.answer("10", setOf("70"))
        assertEquals(listOf(setOf("70")), started)
        assertNull(question)
    }

    @Test
    fun `a cover goes before a bigger one without`() = runTest {
        store = { faces["70"] = DlcFace("Small", "cover") }
        coordinator().download()
        advanceUntilIdle()
        assertEquals(listOf("70", "71"), question!!.items.map { it.appId })
    }

    @Test
    fun `a DLC with nothing to download isn't asked about`() = runTest {
        // As Steam publishes one of Crypt of the NecroDancer's.
        val unlock = depot("14", 0, "72")
        content = { SteamAppInfo("10", "Game", depots = game.depots + unlock) }
        val dlc = coordinator()
        dlc.download()
        advanceUntilIdle()
        assertEquals(listOf("71", "70"), question!!.items.map { it.appId })
        assertEquals("the size is still known", 70 * gb, question!!.bytes(emptySet()))
        dlc.answer("10", setOf("70"))
        dlc.download()
        advanceUntilIdle()
        dlc.answer("10", setOf("70", "71"))
        assertEquals("no DLC at all is none", listOf(setOf("70"), setOf("70", "71", "72")), started)
        content = { SteamAppInfo("10", "Game", depots = listOf(game.depots.first(), unlock)) }
        dlc.download()
        advanceUntilIdle()
        assertNull(question)
    }

    private fun inLibrary(vararg installed: String) = GameUpdateRow(
        InstalledGame("/g", "Game", "10"), GameVersion(),
        listOf("71" to 16 * gb, "70" to 4 * gb, "72" to 0L).map { (id, size) -> InstalledDlc(id, size, id in installed, setOf("d$id")) },
    )

    @Test
    fun `in the Library the ticks are what is installed`() = runTest {
        val changes = mutableListOf<DlcChange>()
        val dlc = coordinator()
        dlc.manage(inLibrary("70")) { changes += it }
        advanceUntilIdle()
        val open = question!!
        assertEquals(listOf("71", "70") to setOf("71"), open.items.map { it.appId } to open.left)
        assertEquals("The Big One", open.items.first().name)
        assertEquals("DLC", DlcCopy.title(open))
        assertEquals("Done", DlcCopy.confirm(open, setOf("71")))
        assertEquals("Download · 16.0 GB", DlcCopy.confirm(open, emptySet()))
        assertEquals("Remove · 4.0 GB", DlcCopy.confirm(open, setOf("70", "71")))
        assertEquals("Download 16.0 GB and remove 4.0 GB", DlcCopy.confirm(open, setOf("70")))
        assertEquals(listOf("Installed", "Will be removed"), listOf(true, false).map { DlcCopy.state(open.items[1], open, it) })
        assertEquals(listOf("Will be added", null), listOf(true, false).map { DlcCopy.state(open.items[0], open, it) })
        dlc.answer("10", setOf("70"))
        assertEquals(listOf(DlcChange(add = setOf("71"), remove = setOf("70"))), changes)
        assertNull(question)
        // Says nothing about the next download of the same game.
        dlc.download()
        advanceUntilIdle()
        assertEquals(emptySet<String>() to null, question!!.left to question!!.installed)
        assertNull(DlcCopy.state(question!!.items[0], question!!, true))
    }

    @Test
    fun `taking all the DLC out takes the empty ones too`() = runTest {
        val changes = mutableListOf<DlcChange>()
        val dlc = coordinator()
        dlc.manage(inLibrary("70", "71", "72")) { changes += it }
        advanceUntilIdle()
        dlc.answer("10", setOf("70", "71"))
        assertEquals(setOf("70", "71", "72"), changes.single().remove)
    }

    @Test
    fun `how much of it is installed`() {
        assertEquals(
            listOf("2 of 5 installed", "All 5 installed", "5 available, none installed", "1 installed", "1 available, not installed"),
            listOf(2 to 5, 5 to 5, 0 to 5, 1 to 1, 0 to 1).map { (have, all) -> DlcCopy.installed(have, all) },
        )
    }

    @Test
    fun `closing it is not downloading`() = runTest {
        val dlc = coordinator()
        dlc.download()
        advanceUntilIdle()
        dlc.dismiss("10")
        advanceUntilIdle()
        assertTrue(started.isEmpty())
        assertNull(question)
    }

    @Test
    fun `no DLC, no number and no answer from Steam ask nothing`() = runTest {
        val dlc = coordinator()
        dlc.download(null)
        content = { SteamAppInfo("10", depots = listOf(depot("11", gb))) }
        dlc.download()
        advanceUntilIdle()
        content = { null }
        dlc.download()
        advanceUntilIdle()
        assertEquals(List(3) { emptySet<String>() }, started)
        assertNull(question)
    }

    @Test
    fun `a lookup that can't be stopped doesn't hold the download`() = runTest {
        val never = CompletableDeferred<SteamAppInfo?>()
        content = { withContext(NonCancellable) { never.await() } }
        val dlc = coordinator()
        dlc.download()
        advanceTimeBy(DlcCoordinator.WAIT_MS + 1)
        runCurrent()
        assertEquals(listOf(emptySet<String>()), started)
        never.complete(null)
    }

    @Test
    fun `slow names come after the list`() = runTest {
        val slow = CompletableDeferred<Unit>()
        store = { slow.await(); faces["71"] = DlcFace("Game: The Big One") }
        val dlc = coordinator()
        dlc.download()
        advanceTimeBy(DlcCoordinator.FACES_MS + 1)
        runCurrent()
        assertTrue(question!!.loading)
        assertEquals("", DlcCopy.name(question!!.items.first(), loading = true))
        slow.complete(Unit)
        advanceUntilIdle()
        assertEquals("The Big One", question!!.items.first().name)
        assertFalse(question!!.loading)
    }

    @Test
    fun `the choice stays until the game is in the queue`() = runTest {
        val dlc = coordinator()
        dlc.download()
        advanceUntilIdle()
        dlc.answer("10", setOf("71"))
        dlc.download()
        advanceUntilIdle()
        assertEquals("the download failed: same choice", setOf("71"), question!!.left)
        dlc.answer("10", setOf("71"))
        dlc.onQueued("10")
        dlc.download()
        advanceUntilIdle()
        assertEquals(emptySet<String>(), question!!.left)
    }

    @Test
    fun `the button says what it does`() {
        val q = DlcQuestion("10", "Game", listOf(DlcItem("71", sizeBytes = 16 * gb), DlcItem("70", sizeBytes = 4 * gb)), gameBytes = 50 * gb)
        assertEquals("Download · 70.0 GB", DlcCopy.confirm(q, emptySet()))
        assertEquals("Download · 54.0 GB", DlcCopy.confirm(q, setOf("71")))
        assertEquals("Just the game · 50.0 GB", DlcCopy.confirm(q, setOf("70", "71")))
        val unknown = q.copy(items = q.items + DlcItem("72"))
        assertEquals("a wrong size is worse than none", "Download", DlcCopy.confirm(unknown, emptySet()))
        assertEquals("Extra content", DlcCopy.name(unknown.items.last(), loading = false))
    }

    @Test
    fun `the game's name isn't said twice`() {
        val short = DlcCoordinator::withoutGameName
        assertEquals("Shadow of the Erdtree", short("ELDEN RING Shadow of the Erdtree", "ELDEN RING"))
        assertEquals("Federations", short("Stellaris: Federations", "Stellaris"))
        assertEquals("Hearts of Stone", short("The Witcher® 3: Wild Hunt - Hearts of Stone", "The Witcher 3: Wild Hunt"))
        assertEquals("Expansion - Hearts of Iron IV: La Résistance", short("Expansion - Hearts of Iron IV: La Résistance", "Hearts of Iron IV"))
        assertEquals("nothing would be left", "Game", short("Game", "Game"))
        assertEquals("another word", "Portals", short("Portals", "Portal"))
    }
}
