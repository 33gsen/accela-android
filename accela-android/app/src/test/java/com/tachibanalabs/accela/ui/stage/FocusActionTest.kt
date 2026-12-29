package com.tachibanalabs.accela.ui.stage

import com.tachibanalabs.accela.ui.i18n.Phrase
import com.tachibanalabs.accela.ui.state.HubcapErrorKind
import com.tachibanalabs.accela.ui.state.HubcapFailure
import com.tachibanalabs.accela.ui.state.HubcapUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FocusActionTest {

    private fun fetch(appId: String, stage: PalcoManifestFetch.Stage, fraction: Float? = null) =
        PalcoManifestFetch(appId = appId, stage = stage, fraction = fraction)

    // ---- CTA state ---------------------------------------------------------------------------

    @Test
    fun `idle game with manifest offers Download`() {
        assertEquals(FocusCta.DOWNLOAD, FocusCtaPolicy.hubcap("10", downloaded = false, manifestAvailable = true, fetch = null))
    }

    @Test
    fun `fetch for this game morphs the CTA into progress then queued`() {
        assertEquals(FocusCta.FETCHING, FocusCtaPolicy.hubcap("10", false, true, fetch("10", PalcoManifestFetch.Stage.FETCHING, 0.4f)))
        assertEquals(FocusCta.QUEUED, FocusCtaPolicy.hubcap("10", false, true, fetch("10", PalcoManifestFetch.Stage.QUEUED)))
    }

    @Test
    fun `another game's fetch does not change this CTA`() {
        assertEquals(FocusCta.DOWNLOAD, FocusCtaPolicy.hubcap("10", false, true, fetch("99", PalcoManifestFetch.Stage.FETCHING)))
        assertEquals(FocusCta.DOWNLOAD, FocusCtaPolicy.hubcap("10", false, true, fetch("99", PalcoManifestFetch.Stage.FAILED)))
    }

    @Test
    fun `failure for this game offers Retry`() {
        assertEquals(FocusCta.RETRY, FocusCtaPolicy.hubcap("10", false, true, fetch("10", PalcoManifestFetch.Stage.FAILED)))
    }

    @Test
    fun `installed game opens the library and missing manifest is unavailable`() {
        assertEquals(FocusCta.OPEN_LIBRARY, FocusCtaPolicy.hubcap("10", downloaded = true, manifestAvailable = true, fetch = null))
        assertEquals(FocusCta.UNAVAILABLE, FocusCtaPolicy.hubcap("10", downloaded = false, manifestAvailable = false, fetch = null))
        // A stale failure never hides "In library" (Library scan is the source of truth).
        assertEquals(FocusCta.OPEN_LIBRARY, FocusCtaPolicy.hubcap("10", true, true, fetch("10", PalcoManifestFetch.Stage.FAILED)))
    }

    @Test
    fun `in-flight fetch wins over in-library so the tap never looks dead`() {
        assertEquals(FocusCta.FETCHING, FocusCtaPolicy.hubcap("10", downloaded = true, manifestAvailable = true, fetch = fetch("10", PalcoManifestFetch.Stage.FETCHING)))
    }

    @Test
    fun `library CTA plays only when ready`() {
        assertEquals(FocusCta.PLAY, FocusCtaPolicy.library(ready = true))
        assertEquals(FocusCta.UNAVAILABLE, FocusCtaPolicy.library(ready = false))
    }

    // ---- taps / double-tap protection ---------------------------------------------------------

    @Test
    fun `busy and unavailable states swallow taps`() {
        assertFalse(FocusCtaPolicy.acceptsTap(FocusCta.FETCHING, otherFetchInFlight = false))
        assertFalse(FocusCtaPolicy.acceptsTap(FocusCta.QUEUED, otherFetchInFlight = false))
        assertFalse(FocusCtaPolicy.acceptsTap(FocusCta.UNAVAILABLE, otherFetchInFlight = false))
        assertTrue(FocusCtaPolicy.acceptsTap(FocusCta.DOWNLOAD, otherFetchInFlight = false))
        assertTrue(FocusCtaPolicy.acceptsTap(FocusCta.RETRY, otherFetchInFlight = false))
    }

    @Test
    fun `another fetch in flight blocks a second download but not navigation`() {
        assertFalse(FocusCtaPolicy.acceptsTap(FocusCta.DOWNLOAD, otherFetchInFlight = true))
        assertFalse(FocusCtaPolicy.acceptsTap(FocusCta.RETRY, otherFetchInFlight = true))
        assertTrue(FocusCtaPolicy.acceptsTap(FocusCta.OPEN_LIBRARY, otherFetchInFlight = true))
        assertTrue(FocusCtaPolicy.acceptsTap(FocusCta.PLAY, otherFetchInFlight = true))
    }

    // ---- fill / trailer ------------------------------------------------------------------------

    @Test
    fun `fill follows the fetch fraction, completes when queued, absent otherwise`() {
        assertEquals(0.25f, FocusCtaPolicy.fill(FocusCta.FETCHING, 0.25f)!!, 0f)
        assertEquals(1f, FocusCtaPolicy.fill(FocusCta.FETCHING, 3f)!!, 0f)
        assertNull(FocusCtaPolicy.fill(FocusCta.FETCHING, null))
        assertEquals(1f, FocusCtaPolicy.fill(FocusCta.QUEUED, null)!!, 0f)
        assertNull(FocusCtaPolicy.fill(FocusCta.DOWNLOAD, 0.5f))
    }

    @Test
    fun `trailer half steps aside only while busy`() {
        assertTrue(FocusCtaPolicy.showsTrailer(FocusCta.DOWNLOAD, hasTrailer = true))
        assertFalse(FocusCtaPolicy.showsTrailer(FocusCta.FETCHING, hasTrailer = true))
        assertFalse(FocusCtaPolicy.showsTrailer(FocusCta.QUEUED, hasTrailer = true))
        assertTrue(FocusCtaPolicy.showsTrailer(FocusCta.RETRY, hasTrailer = true))
        assertFalse(FocusCtaPolicy.showsTrailer(FocusCta.DOWNLOAD, hasTrailer = false))
    }

    // ---- state mapping -------------------------------------------------------------------------

    @Test
    fun `hubcap state maps to fetching, failed, or nothing`() {
        assertNull(HubcapUiState().manifestFetch())
        val fetching = HubcapUiState(downloadingAppId = "10", downloadFraction = 0.5f).manifestFetch()!!
        assertEquals(PalcoManifestFetch.Stage.FETCHING, fetching.stage)
        assertEquals("10", fetching.appId)
        assertEquals(0.5f, fetching.fraction!!, 0f)

        val failure = HubcapFailure(HubcapErrorKind.NETWORK, Phrase("No connection", "Sem conexão"), Phrase("Check internet", "Verifique a internet"))
        val failed = HubcapUiState(downloadFailure = failure, downloadFailureAppId = "10").manifestFetch()!!
        assertEquals(PalcoManifestFetch.Stage.FAILED, failed.stage)
        assertEquals("No connection", failed.failureTitle)
        assertEquals("NETWORK", failed.failureKind)
        // A failure without an owner is not attributed to any game.
        assertNull(HubcapUiState(downloadFailure = failure).manifestFetch())
    }

    @Test
    fun `new fetch in flight wins over an older failure`() {
        val failure = HubcapFailure(HubcapErrorKind.NETWORK, Phrase("x", "x"), Phrase("y", "y"))
        val s = HubcapUiState(downloadingAppId = "20", downloadFailure = failure, downloadFailureAppId = "10")
        assertEquals(PalcoManifestFetch.Stage.FETCHING, s.manifestFetch()!!.stage)
    }

    // ---- hand-off -------------------------------------------------------------------------------

    @Test
    fun `hand-off only from an open detail after success`() {
        assertTrue(DownloadHandoffPolicy.shouldHandoff(queued = true, detailOpen = true))
        assertFalse(DownloadHandoffPolicy.shouldHandoff(queued = true, detailOpen = false))
        assertFalse(DownloadHandoffPolicy.shouldHandoff(queued = false, detailOpen = true))
    }

    @Test
    fun `hold is a short beat and shorter with reduced motion`() {
        val normal = DownloadHandoffPolicy.holdMillis(reducedMotion = false)
        val reduced = DownloadHandoffPolicy.holdMillis(reducedMotion = true)
        assertTrue(normal in 250L..700L)
        assertTrue(reduced < normal)
        assertTrue(DownloadHandoffPolicy.releaseWithoutCollapse(handingOff = true))
        assertFalse(DownloadHandoffPolicy.releaseWithoutCollapse(handingOff = false))
    }

    @Test
    fun `steam header only for numeric app ids`() {
        assertEquals(
            "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/1002300/header.jpg",
            steamHeaderOf(" 1002300 "),
        )
        assertNull(steamHeaderOf(null))
        assertNull(steamHeaderOf(""))
        assertNull(steamHeaderOf("abc/../1"))
    }
}
