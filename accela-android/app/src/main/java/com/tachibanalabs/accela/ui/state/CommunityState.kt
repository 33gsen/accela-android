package com.tachibanalabs.accela.ui.state

import com.tachibanalabs.accela.data.GameSystem
import com.tachibanalabs.accela.data.ConfigLaunchBlock
import com.tachibanalabs.accela.data.ConfigLaunchResult
import com.tachibanalabs.accela.data.community.CommunityDevice
import com.tachibanalabs.accela.data.community.CommunityFailure
import com.tachibanalabs.accela.data.community.CommunityGame
import com.tachibanalabs.accela.data.community.PcReports
import com.tachibanalabs.accela.data.community.RunnerChoice

/** Community data of one game. [game] is the last answer, however old; null until there is one. */
data class CommunityGameState(
    val game: CommunityGame? = null,
    val fetchedAtMs: Long? = null,
    val loading: Boolean = false,
    /** The last refresh failed. With a [game] it is still shown, marked with its date. */
    val failure: CommunityFailure? = null,
    val loadingMore: Boolean = false,
    val moreFailed: Boolean = false,
)

/** GameNative configuration behind a report. */
sealed interface CommunityConfigState {
    data object Loading : CommunityConfigState
    data class Ready(val json: String) : CommunityConfigState

    /** [retry] false = EmuReady has no configuration for this report. */
    data class Unavailable(val retry: Boolean) : CommunityConfigState
}

data class CommunityUiState(
    /** Null until EmuReady (or the cache) answered once. */
    val device: CommunityDevice? = null,
    /** Runners installed here, by EmuReady's names. Optional: it only affects the default filter. */
    val installed: Set<String> = emptySet(),
    val runner: RunnerChoice = RunnerChoice.Auto,
    /** Steam AppID → what is known; most recently opened last. */
    val games: Map<String, CommunityGameState> = emptyMap(),
    /** Report ID → its configuration. */
    val configs: Map<String, CommunityConfigState> = emptyMap(),
    /** Steam AppID → can GameNative open it with a configuration. No entry = not checked yet. */
    val launches: Map<String, ConfigLaunchState> = emptyMap(),
)

/** [block] null = ready to open. */
data class ConfigLaunchState(val block: ConfigLaunchBlock?)

/** Everything a screen needs to draw the community data of [appId]: PC reports only ([PcReports]). */
data class CommunityFocus(
    val appId: String,
    val state: CommunityGameState = CommunityGameState(),
    /** EmuReady has reports that aren't loaded yet. */
    val partial: Boolean = false,
    /** EmuReady also has reports for other platforms, which are left out. */
    val otherPlatforms: Boolean = false,
    val device: CommunityDevice? = null,
    val installed: Set<String> = emptySet(),
    val runner: RunnerChoice = RunnerChoice.Auto,
    val configs: Map<String, CommunityConfigState> = emptyMap(),
    val launch: ConfigLaunchState? = null,
)

/** Null when the user switched community data off or the game has no Steam AppID. */
fun AppUiState.communityOf(appId: String?): CommunityFocus? {
    val id = steamAppIdOrNull(appId) ?: return null
    if (!settings.communityEnabled) return null
    val state = community.games[id] ?: CommunityGameState()
    val pc = state.game?.let { PcReports.of(it, community.device) }
    return CommunityFocus(
        appId = id,
        state = state.copy(game = pc?.game),
        partial = pc?.partial == true,
        otherPlatforms = pc?.otherPlatforms == true,
        device = community.device,
        installed = community.installed,
        runner = community.runner,
        configs = community.configs,
        launch = community.launches[id],
    )
}

/** Of the game that is downloading, or that just did. EmuReady doesn't speak of the Android versions. */
fun AppUiState.communityOfJob(): CommunityFocus? =
    communityOf((activeJob ?: lastFinished)?.takeIf { it.system == GameSystem.WINDOWS && it.port == null }?.appId)

/** A real Steam AppID (custom games carry other identifiers, which EmuReady must not receive). */
internal fun steamAppIdOrNull(raw: String?): String? =
    raw?.trim()?.takeIf { id -> id.length in 1..10 && id.all { it in '0'..'9' } && id.toLong() > 0L }

/** What the community UI can ask for; the same object serves both screens. */
interface CommunityActions {
    /** Shows what is cached and refreshes it when old. Cancelled when the game leaves the screen. */
    suspend fun open(appId: String)
    fun retry(appId: String)
    fun loadMore(appId: String)
    fun chooseRunner(choice: RunnerChoice)
    fun loadConfig(reportId: String)

    /** Looks again at GameNative and this game: both may have changed while ACCELA was away. */
    fun checkLaunch(appId: String)

    /** Gets the configuration of [reportId] ready for GameNative's "Import config" and opens GameNative. */
    suspend fun openWithConfig(appId: String, reportId: String): ConfigLaunchResult

    /** Opens a web page on the main display, wherever it was tapped. False when nothing could open it. */
    fun openLink(url: String): Boolean

    object None : CommunityActions {
        override suspend fun open(appId: String) = Unit
        override fun retry(appId: String) = Unit
        override fun loadMore(appId: String) = Unit
        override fun chooseRunner(choice: RunnerChoice) = Unit
        override fun loadConfig(reportId: String) = Unit
        override fun checkLaunch(appId: String) = Unit
        override suspend fun openWithConfig(appId: String, reportId: String): ConfigLaunchResult = ConfigLaunchResult.Failed
        override fun openLink(url: String): Boolean = false
    }
}
