@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.tachibanalabs.accela.ui.state

import com.tachibanalabs.accela.data.PublishedFile
import com.tachibanalabs.accela.data.protection.ProtectionRepository
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** No protected game gets into the queue without the person having read the warning. */
class ProtectionCoordinatorTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val state = MutableStateFlow(AppUiState())
    private val started = mutableListOf<String>()
    private var asked = 0
    private var steam: suspend (String) -> String? = { PAGE }
    private var published: String? = null
    private var scope: CoroutineScope? = null

    @After
    fun stop() { scope?.cancel() }

    private fun TestScope.coordinator(): ProtectionCoordinator {
        val list = """{"version":1,"updated":"1","games":{"10":{"name":"Locked","denuvo":true},"20":{"name":"Watched","antiCheat":["BattlEye"]}}}"""
        val file = PublishedFile(File(tmp.root, "saved.json"), { list }, { published })
        // Not the test's own background: waiting for everything to settle has to include this.
        val own = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler)).also { scope = it }
        return ProtectionCoordinator(own, state, ProtectionRepository(file, { asked++; steam(it) }, io = StandardTestDispatcher(testScheduler)))
    }

    private val warnings get() = state.value.protection.warnings.map { it.appId }

    private fun ProtectionCoordinator.download(appId: String?) = before(appId, "Game") { started += appId.toString() }

    @Test
    fun `a listed game warns at once, without waiting for Steam`() = runTest {
        steam = { awaitCancellation() }
        val gate = coordinator()
        gate.download("10")
        runCurrent()
        assertEquals(listOf("10"), warnings)
        assertTrue(started.isEmpty())
        gate.accept("10")
        assertEquals(listOf("10"), started)
        assertTrue(warnings.isEmpty())
    }

    @Test
    fun `a game only Steam knows about warns too`() = runTest {
        steam = { LOCKED }
        val gate = coordinator()
        gate.download("99")
        advanceUntilIdle()
        assertEquals(listOf("99"), warnings)
        assertTrue(started.isEmpty())
    }

    @Test
    fun `a game without either is downloaded, and asked about once`() = runTest {
        val gate = coordinator()
        gate.look("99")
        advanceUntilIdle()
        gate.download("99")
        advanceUntilIdle()
        assertEquals(listOf("99"), started)
        assertEquals(1, asked)
    }

    @Test
    fun `closing the warning downloads nothing`() = runTest {
        val gate = coordinator()
        gate.download("10")
        runCurrent()
        gate.dismiss("10")
        advanceUntilIdle()
        assertTrue(started.isEmpty() && warnings.isEmpty())
        gate.download("10")
        runCurrent()
        assertEquals("and the next time it is there again", listOf("10"), warnings)
    }

    @Test
    fun `trying again after an error doesn't ask twice, a new download does`() = runTest {
        val gate = coordinator()
        gate.download("10")
        runCurrent()
        gate.accept("10")
        gate.download("10")
        runCurrent()
        assertEquals(listOf("10", "10"), started)
        gate.onQueued("10")
        gate.download("10")
        runCurrent()
        assertEquals(listOf("10"), warnings)
    }

    @Test
    fun `nobody waits forever for Steam, and the next one asks again`() = runTest {
        steam = { awaitCancellation() }
        val gate = coordinator()
        gate.download("99")
        advanceTimeBy(ProtectionCoordinator.WAIT_MS - 1)
        assertTrue(started.isEmpty())
        advanceTimeBy(2)
        assertEquals(listOf("99"), started)
    }

    @Test
    fun `without an answer Steam is asked again`() = runTest {
        steam = { throw IOException("offline") }
        val gate = coordinator()
        gate.look("99")
        advanceUntilIdle()
        steam = { LOCKED }
        gate.download("99")
        advanceUntilIdle()
        assertEquals(listOf("99"), warnings)
    }

    @Test
    fun `several files at once are warned about one by one`() = runTest {
        val gate = coordinator()
        listOf("10", "20", "99", "10").forEach { gate.download(it) }
        advanceUntilIdle()
        assertEquals(listOf("10", "20"), warnings)
        assertEquals(listOf("99"), started)
        gate.dismiss("10")
        gate.accept("20")
        assertEquals(listOf("99", "20"), started)
    }

    @Test
    fun `a file that isn't of a Steam game goes on`() = runTest {
        val gate = coordinator()
        gate.download(null)
        gate.download("x-doom")
        assertEquals(listOf("null", "x-doom"), started)
        assertEquals(0, asked)
    }

    @Test
    fun `a newer list takes the place of the one in the app`() = runTest {
        published = """{"version":1,"updated":"2","games":{"20":{"antiCheat":["BattlEye"]}}}"""
        val gate = coordinator()
        advanceUntilIdle()
        gate.download("10")
        advanceUntilIdle()
        assertEquals("the publisher took Denuvo out", listOf("10"), started)
        assertFalse(state.value.protection.of("20") == null)
    }

    private companion object {
        const val PAGE = """<div id="appHubAppName">Game</div>"""
        const val LOCKED = """$PAGE<div class="DRM_notice"> Incorporates 3rd-party DRM: Denuvo </div>"""
    }
}
