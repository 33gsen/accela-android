package com.tachibanalabs.accela.ui.depots

import com.tachibanalabs.accela.data.Depot
import com.tachibanalabs.accela.data.DepotList
import com.tachibanalabs.accela.data.SteamAppInfo
import com.tachibanalabs.accela.data.SteamDepot
import com.tachibanalabs.accela.data.SteamManifest
import kotlinx.coroutines.test.runTest
import com.tachibanalabs.accela.ui.state.DestinationState
import com.tachibanalabs.accela.ui.stage.formatBytes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

class ZipDepotJobSourceTest {

    private val list = DepotList(
        appId = "10",
        depots = listOf(
            Depot("11", manifestId = "a", sizeBytes = 5L),
            Depot("12", manifestId = "b"),
            Depot("13", manifestId = "old"),
        ),
    )
    private val steam = SteamAppInfo(
        "10",
        name = "Game",
        depots = listOf("11" to "a", "12" to "b", "13" to "new").map { (id, gid) -> SteamDepot(id, manifest = SteamManifest(gid, 100L)) },
    )

    @Test
    fun steamFillsOnlySizesOfTheSameManifest() = runTest {
        val job = ZipDepotJobSource({ File("x.zip") }, { list }, { steam }).listDepots(null)
        assertEquals("Game", job.gameName)
        assertEquals(listOf(5L, 100L, 0L), job.depots.map { it.sizeBytes })
        val state = DepotSelectionUiState(loading = false, job = job, selectedIds = setOf("12", "13"), destinationRoot = "/x")
        assertTrue(state.selectedSizeLabel.contains("100 B"))
        assertTrue(state.selectedSizeLabel != "100 B")
    }

    @Test
    fun theDestinationVolumeDecidesTheWarningAndTheButton() {
        val job = DepotJob(jobId = "j", gameName = "Game", depots = listOf(DepotUi("1", sizeBytes = 3L shl 30)))
        val state = DepotSelectionUiState(loading = false, job = job, selectedIds = setOf("1"), destinationRoot = "/storage/1A2B-3C4D/Games", freeBytes = 1L shl 30)
        val card = state.copy(destination = DestinationState("SanDisk", removable = true))
        assertTrue(card.spaceWarning!!.contains("SD card"))
        assertTrue(state.spaceWarning!!.contains("at the destination"))
        assertEquals(null, card.copy(freeBytes = 1L shl 40).spaceWarning)
        assertTrue("the engine has the last word on space", card.canConfirm)
        val gone = card.copy(destination = DestinationState(missing = true), freeBytes = null)
        assertTrue(gone.spaceWarning!!.startsWith("SD card not found"))
        assertFalse(gone.canConfirm)
    }

    @Test
    fun theWarningCountsTheRoomTheDownloaderKeeps() {
        val job = DepotJob(jobId = "j", gameName = "Game", depots = listOf(DepotUi("1", sizeBytes = 1000L)))
        val state = DepotSelectionUiState(loading = false, job = job, selectedIds = setOf("1"), destinationRoot = "/x")
        val fits = 1000L + SPACE_MARGIN_BYTES
        assertTrue(state.copy(freeBytes = fits - 1).spaceWarning!!.contains(formatBytes(1L)))
        assertEquals(null, state.copy(freeBytes = fits).spaceWarning)
        assertTrue("it fits by size alone, and would be refused", state.copy(freeBytes = 5000L).spaceWarning!!.startsWith("Not enough space"))
        assertEquals("nothing chosen, nothing to warn about", null, state.copy(selectedIds = emptySet(), freeBytes = 5000L).spaceWarning)
    }

    @Test
    fun unknownSizeDoesNotDropAnEngineRecommendation() {
        val picked = DepotPreselect.recommend(listOf(DepotUi("1", recommendedByEngine = true), DepotUi("2"))).selectedIds
        assertEquals(setOf("1"), picked)
    }

    @Test
    fun dlcIsChosenHereTooAndCanBeLeftOut() {
        val depots = listOf(DepotUi("1", recommendedByEngine = true), DepotUi("2", isDlc = true, recommendedByEngine = true), DepotUi("3", isDlc = true, excluded = true, recommendedByEngine = false))
        assertEquals(setOf("1", "2"), DepotPreselect.recommend(depots).selectedIds)
    }

    @Test
    fun missingZipIsExplainedInsteadOfShowingDemoData() = runTest {
        try {
            ZipDepotJobSource({ null }, { list }, { steam }).listDepots(null)
            fail("must throw")
        } catch (e: DepotListException) {
            assertTrue(e.message!!.isNotBlank())
        }
    }
}
