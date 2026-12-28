package com.tachibanalabs.accela.ui.depots

import com.tachibanalabs.accela.data.Depot
import com.tachibanalabs.accela.data.DepotList
import com.tachibanalabs.accela.data.SteamAppInfo
import com.tachibanalabs.accela.data.SteamDepot
import com.tachibanalabs.accela.data.SteamManifest
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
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
    fun unknownSizeDoesNotDropAnEngineRecommendation() {
        val picked = DepotPreselect.recommend(listOf(DepotUi("1", recommendedByEngine = true), DepotUi("2"))).selectedIds
        assertEquals(setOf("1"), picked)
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
