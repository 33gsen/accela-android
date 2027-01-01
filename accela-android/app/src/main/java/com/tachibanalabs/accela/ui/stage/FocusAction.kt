package com.tachibanalabs.accela.ui.stage

import com.tachibanalabs.accela.data.ports.PortNeed
import com.tachibanalabs.accela.ui.library.UpdateAction
import com.tachibanalabs.accela.ui.library.UpdateTone
import com.tachibanalabs.accela.ui.library.UpdateView
import com.tachibanalabs.accela.ui.ports.PortView
import com.tachibanalabs.accela.ui.state.PortStep

/**
 * Manifest fetch for a focused Hubcap game, surfaced to the game detail / Companion so the
 * Download CTA can morph (Download → fetching % → queued / retry) instead of a dead tap.
 *
 * Built from `HubcapUiState.downloadingAppId / downloadFraction / downloadFailure(AppId)`; the
 * QUEUED stage is local to the detail that started the download (hand-off to Home).
 */
data class PalcoManifestFetch(
    val appId: String,
    val stage: Stage,
    /** 0..1 when the server sends a length; null = indeterminate. */
    val fraction: Float? = null,
    val failureTitle: String? = null,
    val failureBody: String? = null,
    /** `HubcapErrorKind.name` — lets the CTA offer the right recovery (key, Cloudflare). */
    val failureKind: String? = null,
) {
    enum class Stage { FETCHING, QUEUED, FAILED }
}

/** What the focus primary action currently is. Drives the expressive CTA morph. */
enum class FocusCta {
    /** Hubcap: manifest available, not installed. */
    DOWNLOAD,
    /** Hubcap: manifest zip being fetched (progress fill). */
    FETCHING,
    /** Hubcap: zip saved + job queued; the detail is handing off to Home. */
    QUEUED,
    /** Hubcap: last fetch for this game failed. */
    RETRY,
    /** Hubcap: genuinely installed (Library scan) → open the Library. */
    OPEN_LIBRARY,
    /** Library: ready → open in an installed runner. An Android version: open its app. */
    PLAY,
    /** An Android version is here, and Android has to be asked to install it. */
    INSTALL,
    /** No manifest on Hubcap / Library game not ready yet. */
    UNAVAILABLE,
    /** Installed, and Steam has newer files. */
    UPDATE,
    /** The update's manifest is being fetched and verified (progress fill, can be cancelled). */
    UPDATE_FETCHING,
    /** The update job is waiting or running (progress fill; it is cancelled from the job). */
    UPDATING,
    /** The last "Update" tap could not start; the action is whatever fixes it. */
    UPDATE_FAILED,
    ;

    val isUpdate: Boolean get() = this == UPDATE || this == UPDATE_FETCHING || this == UPDATING || this == UPDATE_FAILED
}

/** The smaller half of the connected button group. There is never more than one. */
enum class FocusSide {
    TRAILER,
    /** Open the game, while "Update" holds the main spot. */
    PLAY,
    /** Every way to open the game, beside the button that opens it in the only installed runner. */
    RUNNERS,
    /** Open the Library, while "Update" holds the main spot. */
    LIBRARY,
    CANCEL_UPDATE,
    /** The other Android versions of the game. */
    VERSIONS,
    /** The page of an Android version that explains its own steps. */
    PAGE,
    /** A newer app for the installed Android version. */
    UPDATE_APP,
    /** Stop getting an Android version ready. */
    CANCEL_APP,
}

/** Pure decisions for the focus CTA (JVM-tested). */
object FocusCtaPolicy {

    fun hubcap(
        appId: String,
        downloaded: Boolean,
        manifestAvailable: Boolean,
        fetch: PalcoManifestFetch?,
        update: UpdateView? = null,
    ): FocusCta {
        val mine = fetch?.takeIf { it.appId == appId }
        return when {
            // A fetch in flight / just queued wins over everything (the user just tapped).
            mine?.stage == PalcoManifestFetch.Stage.FETCHING -> FocusCta.FETCHING
            mine?.stage == PalcoManifestFetch.Stage.QUEUED -> FocusCta.QUEUED
            // "In library" only from the real Library scan (never from a saved manifest zip).
            downloaded -> update(update) ?: FocusCta.OPEN_LIBRARY
            !manifestAvailable -> FocusCta.UNAVAILABLE
            mine?.stage == PalcoManifestFetch.Stage.FAILED -> FocusCta.RETRY
            else -> FocusCta.DOWNLOAD
        }
    }

    /** The button on the Android side of a page. */
    fun android(port: PortView, manifestAvailable: Boolean, fetch: PalcoManifestFetch?): FocusCta {
        val mine = fetch?.takeIf { it.appId == port.appId }
        val step = port.step
        return when {
            mine?.stage == PalcoManifestFetch.Stage.FETCHING -> FocusCta.FETCHING
            mine?.stage == PalcoManifestFetch.Stage.QUEUED -> FocusCta.QUEUED
            step is PortStep.Working -> FocusCta.FETCHING
            port.failure != null -> FocusCta.RETRY
            step is PortStep.Get && step.content -> when {
                !manifestAvailable -> FocusCta.UNAVAILABLE
                mine?.stage == PalcoManifestFetch.Stage.FAILED -> FocusCta.RETRY
                else -> FocusCta.DOWNLOAD
            }
            step is PortStep.Get -> FocusCta.DOWNLOAD
            step == PortStep.Open -> FocusCta.PLAY
            else -> FocusCta.INSTALL
        }
    }

    /** Null = whatever the button has beside it the rest of the time (the trailer). */
    fun androidSide(port: PortView, cta: FocusCta): FocusSide? = when {
        port.step is PortStep.Working -> FocusSide.CANCEL_APP
        cta == FocusCta.PLAY && port.outdated -> FocusSide.UPDATE_APP
        cta != FocusCta.DOWNLOAD && FocusCtaPolicy.acceptsTap(cta, false) && port.count > 1 -> FocusSide.VERSIONS
        port.version.need == PortNeed.PAGE || port.version.also != null -> FocusSide.PAGE
        else -> null
    }

    fun library(ready: Boolean, update: UpdateView? = null): FocusCta =
        update(update) ?: if (ready) FocusCta.PLAY else FocusCta.UNAVAILABLE

    /** Null when there is nothing to do about the version (current, unknown, still checking). */
    private fun update(view: UpdateView?): FocusCta? = when {
        view == null -> null
        view.tone == UpdateTone.BUSY -> if (view.action == UpdateAction.CANCEL) FocusCta.UPDATE_FETCHING else FocusCta.UPDATING
        view.tone == UpdateTone.FAILED -> FocusCta.UPDATE_FAILED
        view.action == UpdateAction.UPDATE -> FocusCta.UPDATE
        else -> null
    }

    /**
     * Whether a tap on the CTA does anything. FETCHING/QUEUED swallow taps (no double download);
     * another game's fetch in flight also blocks a new one (the controller allows one at a time).
     */
    fun acceptsTap(cta: FocusCta, otherFetchInFlight: Boolean): Boolean = when (cta) {
        FocusCta.DOWNLOAD, FocusCta.RETRY, FocusCta.UPDATE, FocusCta.UPDATE_FAILED -> !otherFetchInFlight
        FocusCta.OPEN_LIBRARY, FocusCta.PLAY, FocusCta.INSTALL -> true
        FocusCta.FETCHING, FocusCta.QUEUED, FocusCta.UNAVAILABLE, FocusCta.UPDATE_FETCHING, FocusCta.UPDATING -> false
    }

    /** Progress fill drawn inside the CTA (null = no fill / indeterminate shimmer when fetching). */
    fun fill(cta: FocusCta, fraction: Float?): Float? = when (cta) {
        FocusCta.FETCHING, FocusCta.UPDATE_FETCHING, FocusCta.UPDATING -> fraction?.coerceIn(0f, 1f)
        FocusCta.QUEUED -> 1f
        else -> null
    }

    /** The trailer half of the connected button group steps aside while the CTA is busy. */
    fun showsTrailer(cta: FocusCta, hasTrailer: Boolean): Boolean =
        hasTrailer && cta != FocusCta.FETCHING && cta != FocusCta.QUEUED

    /**
     * The smaller half. While "Update" holds the main spot it keeps [resting] — what the main
     * button does the rest of the time — one tap away; the trailer is still in its own card.
     */
    fun side(cta: FocusCta, hasTrailer: Boolean, resting: FocusSide?): FocusSide? = when (cta) {
        FocusCta.UPDATE_FETCHING -> FocusSide.CANCEL_UPDATE
        FocusCta.UPDATE, FocusCta.UPDATE_FAILED -> resting ?: FocusSide.TRAILER.takeIf { hasTrailer }
        else -> FocusSide.TRAILER.takeIf { showsTrailer(cta, hasTrailer) }
    }

    /** Busy states use the indeterminate/progress treatment (and suppress press-morph). */
    fun isBusy(cta: FocusCta): Boolean =
        cta == FocusCta.FETCHING || cta == FocusCta.QUEUED || cta == FocusCta.UPDATE_FETCHING || cta == FocusCta.UPDATING

    /** Builds the fetch view from the app's Hubcap state. */
    fun fetchOf(
        downloadingAppId: String?,
        downloadFraction: Float?,
        failureAppId: String?,
        failureTitle: String?,
        failureBody: String?,
        failureKind: String?,
    ): PalcoManifestFetch? = when {
        downloadingAppId != null -> PalcoManifestFetch(
            appId = downloadingAppId,
            stage = PalcoManifestFetch.Stage.FETCHING,
            fraction = downloadFraction?.coerceIn(0f, 1f),
        )
        failureAppId != null && failureTitle != null -> PalcoManifestFetch(
            appId = failureAppId,
            stage = PalcoManifestFetch.Stage.FAILED,
            failureTitle = failureTitle,
            failureBody = failureBody,
            failureKind = failureKind,
        )
        else -> null
    }
}

/**
 * Detail → Home hand-off after a successful Download (phone + Thor main screen).
 *
 * Old flow: nothing visible while the zip downloaded, then *two* navigations fired (the callback's
 * `onGoHome()` and a `LaunchedEffect(activeJob)` that also closed the detail) while the detail
 * collapsed back into the search card *and* the pager slid to Home — a freeze, then a jump.
 *
 * New flow: the CTA morphs immediately (fetch progress), confirms (QUEUED ✓ + haptic), holds for a
 * beat so the confirmation reads, then a single shared-axis pager move carries the still-opaque
 * detail away with the Search page while Home's job workspace (already composed next door) slides
 * in. Only once the pager settles is the detail released — off-screen, without a collapse.
 */
object DownloadHandoffPolicy {
    /** Beat between the ✓ confirmation and the pager move. */
    fun holdMillis(reducedMotion: Boolean): Long = if (reducedMotion) 90L else 420L

    /** Whether a finished fetch should hand off to Home (only from an open detail, only on success). */
    fun shouldHandoff(queued: Boolean, detailOpen: Boolean): Boolean = queued && detailOpen

    /**
     * The detail is released silently (no collapse back into the card) when it left with the
     * pager; a normal back still collapses into the card.
     */
    fun releaseWithoutCollapse(handingOff: Boolean): Boolean = handingOff
}
