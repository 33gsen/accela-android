package com.tachibanalabs.accela.ui.hubcap

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import com.tachibanalabs.accela.ui.ports.portOf
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.tachibanalabs.accela.ui.components.LocalSideInsets
import com.tachibanalabs.accela.ui.stage.CompanionScreen
import com.tachibanalabs.accela.ui.stage.PalcoHubcapFocus
import com.tachibanalabs.accela.ui.stage.PalcoManifestFetch
import com.tachibanalabs.accela.ui.stage.PalcoMode
import com.tachibanalabs.accela.ui.stage.PalcoUiState
import com.tachibanalabs.accela.ui.stage.manifestFetch
import com.tachibanalabs.accela.ui.stage.toPalcoFocus
import com.tachibanalabs.accela.ui.stage.withVersion
import com.tachibanalabs.accela.ui.state.AppUiState
import com.tachibanalabs.accela.ui.state.HubcapResult
import com.tachibanalabs.accela.ui.state.communityOf
import com.tachibanalabs.accela.ui.theme.AccelaTheme

/** A game's page on the main display, whether it was found in Search or suggested by Home. */
@Composable
internal fun GamePage(
    /** At least what [com.tachibanalabs.accela.ui.state.forSearch] keeps. */
    state: AppUiState,
    game: HubcapResult,
    /** Its zip was just queued: the button confirms before the page leaves. */
    queued: Boolean,
    onBack: () -> Unit,
    onDownload: (PalcoHubcapFocus) -> Unit,
    /** The page is gone, however it was left. */
    onLeft: () -> Unit,
    /** Found in Search: the page starts on the side Search is showing. */
    fromSearch: Boolean = true,
) {
    val left by rememberUpdatedState(onLeft)
    DisposableEffect(game.appId) { onDispose { left() } }
    // Installed → its build and update state come along, live (same mapping as the Companion).
    val focus = state.withVersion(game.toPalcoFocus(fromSearch)).copy(port = state.portOf(game.appId, fromSearch))
    val fetch = if (queued) PalcoManifestFetch(appId = game.appId, stage = PalcoManifestFetch.Stage.QUEUED) else state.hubcap.manifestFetch()
    val gifs = state.settings.gifEnabled
    val community = state.communityOf(game.appId)
    val page = remember(focus, fetch, gifs, community) {
        PalcoUiState(mode = PalcoMode.IDLE, hubcapFocus = focus, manifestFetch = fetch, community = community, gifsEnabled = gifs)
    }
    AccelaTheme(
        mode = state.settings.themeModeEnum(),
        accent = state.settings.accentPreset(),
        pureBlack = state.settings.pureBlack,
        brandTypography = false,
        hapticsEnabled = state.settings.hapticsEnabled,
    ) {
        CompanionScreen(
            state = page,
            embedded = true,
            onBack = onBack,
            onDownloadHubcap = onDownload,
            sideInsets = LocalSideInsets.current.cutout,
            modifier = Modifier.fillMaxSize(),
        )
    }
}
