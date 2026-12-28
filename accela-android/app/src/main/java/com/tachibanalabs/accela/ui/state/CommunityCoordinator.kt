package com.tachibanalabs.accela.ui.state

import android.app.ActivityOptions
import android.app.Application
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.Display
import com.tachibanalabs.accela.data.ConfigLaunchBlock
import com.tachibanalabs.accela.data.ConfigLaunchResult
import com.tachibanalabs.accela.data.community.Cached
import com.tachibanalabs.accela.data.community.CommunityException
import com.tachibanalabs.accela.data.community.CommunityFailure
import com.tachibanalabs.accela.data.community.CommunityGame
import com.tachibanalabs.accela.data.community.CommunityRepository
import com.tachibanalabs.accela.data.community.DeviceIdentity
import com.tachibanalabs.accela.data.community.RunnerCatalog
import com.tachibanalabs.accela.data.community.RunnerChoice
import com.tachibanalabs.accela.data.runner.AndroidInstalledApps
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Community data (EmuReady) for the game on screen.
 *
 * Nothing is fetched in bulk or in the background: a game is asked about only once it has been on
 * screen for [SETTLE_MS], so browsing does not turn into a stream of requests. With the setting
 * off nothing is asked at all, and what was fetched before is erased.
 */
class CommunityCoordinator(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<AppUiState>,
    settings: StateFlow<AppSettings>,
    private val repository: CommunityRepository,
    private val identity: () -> DeviceIdentity,
    private val installedRunners: () -> Set<String>,
    private val showLink: (String) -> Unit,
    /** The choice as saved: right after launch [settings] is still the default, which is "on". */
    private val savedSettings: suspend () -> AppSettings = { settings.value },
    private val io: CoroutineDispatcher = Dispatchers.IO,
    /** Steam AppID → what stops GameNative from opening it with a configuration (blocking). */
    private val launchBlock: (String) -> ConfigLaunchBlock? = { ConfigLaunchBlock.NOT_IN_LIBRARY },
    private val launchConfig: (appId: String, configJson: String) -> ConfigLaunchResult = { _, _ -> ConfigLaunchResult.Failed },
) : CommunityActions {

    private val enabled: () -> Boolean = { settings.value.communityEnabled }

    init {
        scope.launch {
            settings.map { it.communityEnabled }.distinctUntilChanged().collect { on ->
                if (!on) {
                    repository.clear()
                    state.update { it.copy(community = CommunityUiState()) }
                }
            }
        }
    }

    override suspend fun open(appId: String) {
        val id = steamAppIdOrNull(appId)?.takeIf { enabled() } ?: return
        if (!savedSettings().communityEnabled) return
        val runners = withContext(io) { runCatching(installedRunners).getOrDefault(emptySet()) }
        val device = repository.cachedDevice(identity())
        val cached = repository.cachedGame(id)
        val fresh = cached != null && repository.isFresh(cached, device)
        if (!enabled()) return
        state.update { st ->
            val known = st.community.games[id]
            // Pages loaded in this session may be ahead of what this call read from disk.
            val next = if (known?.game != null && known.fetchedAtMs == cached?.fetchedAtMs) known else CommunityGameState(cached?.value, cached?.fetchedAtMs)
            st.copy(
                community = st.community.copy(
                    installed = runners,
                    device = device ?: st.community.device,
                    games = st.community.games.touched(id, next.copy(loading = !fresh, failure = null)),
                ),
            )
        }
        if (fresh) return
        try {
            delay(SETTLE_MS)
            refresh(id, force = false)
        } finally {
            // Left before the answer: the request goes on and is cached, this screen stops waiting.
            game(id) { it.copy(loading = false) }
        }
    }

    override fun retry(appId: String) {
        val id = steamAppIdOrNull(appId)?.takeIf { enabled() } ?: return
        if (state.value.community.games[id]?.loading == true) return
        game(id) { it.copy(loading = true, failure = null) }
        scope.launch {
            try {
                refresh(id, force = true)
            } finally {
                game(id) { it.copy(loading = false) }
            }
        }
    }

    private suspend fun refresh(id: String, force: Boolean) {
        try {
            val result = repository.refreshGame(id, identity(), force)
            val device = repository.cachedDevice(identity())
            if (!enabled()) return
            state.update { it.copy(community = it.community.copy(device = device ?: it.community.device)) }
            game(id) { CommunityGameState(result.value, result.fetchedAtMs) }
        } catch (e: CommunityException) {
            game(id) { it.copy(failure = e.failure) }
        }
    }

    override fun loadMore(appId: String) {
        val current = state.value.community.games[appId] ?: return
        val entry = current.entry() ?: return
        if (current.loadingMore || entry.value.nextCursor == null || !enabled()) return
        game(appId) { it.copy(loadingMore = true, moreFailed = false) }
        scope.launch {
            val result = try {
                repository.loadMore(entry)
            } catch (_: CommunityException) {
                null
            } finally {
                game(appId) { it.copy(loadingMore = false) }
            }
            game(appId) { st ->
                when {
                    result == null -> st.copy(moreFailed = true)
                    // A refresh finished meanwhile: its list starts over, this page no longer fits.
                    st.entry() != entry -> st
                    else -> st.copy(game = result.value)
                }
            }
        }
    }

    override fun chooseRunner(choice: RunnerChoice) = state.update { it.copy(community = it.community.copy(runner = choice)) }

    override fun loadConfig(reportId: String) {
        val current = state.value.community.configs[reportId]
        if (!enabled() || current is CommunityConfigState.Loading || current is CommunityConfigState.Ready) return
        config(reportId, CommunityConfigState.Loading)
        scope.launch {
            var result: CommunityConfigState? = null
            try {
                result = CommunityConfigState.Ready(repository.gameNativeConfig(reportId))
            } catch (e: CommunityException) {
                result = CommunityConfigState.Unavailable(retry = e.failure != CommunityFailure.UNAVAILABLE)
            } finally {
                config(reportId, result)
            }
        }
    }

    override fun checkLaunch(appId: String) {
        val id = steamAppIdOrNull(appId)?.takeIf { enabled() } ?: return
        scope.launch {
            val block = withContext(io) { launchBlock(id) }
            state.update { st ->
                if (!enabled()) return@update st
                val launches = (st.community.launches - id + (id to ConfigLaunchState(block))).entries.toList().takeLast(KEEP)
                st.copy(community = st.community.copy(launches = launches.associate { it.key to it.value }))
            }
        }
    }

    override suspend fun openWithConfig(appId: String, reportId: String): ConfigLaunchResult {
        val config = state.value.community.configs[reportId] as? CommunityConfigState.Ready ?: return ConfigLaunchResult.Failed
        val result = withContext(io) { launchConfig(appId, config.json) }
        // GameNative was removed, or the game left its library, since the button was drawn.
        if (result != ConfigLaunchResult.Opened) checkLaunch(appId)
        return result
    }

    override fun openLink(url: String) = showLink(url)

    private fun CommunityGameState.entry(): Cached<CommunityGame>? =
        game?.let { g -> fetchedAtMs?.let { Cached(g, it) } }

    /** Only changes a game that is still listed: switching off empties the list for good. */
    private fun game(id: String, change: (CommunityGameState) -> CommunityGameState) = state.update { st ->
        val known = st.community.games[id] ?: return@update st
        st.copy(community = st.community.copy(games = st.community.games + (id to change(known))))
    }

    private fun config(reportId: String, value: CommunityConfigState?) = state.update { st ->
        val configs = st.community.configs
        st.copy(community = st.community.copy(configs = if (value == null || !enabled()) configs - reportId else configs + (reportId to value)))
    }

    /** [id] becomes the most recent entry; the oldest ones are dropped (the disk cache has them). */
    private fun Map<String, CommunityGameState>.touched(id: String, value: CommunityGameState): Map<String, CommunityGameState> =
        (this - id + (id to value)).entries.toList().takeLast(KEEP).associate { it.key to it.value }

    companion object {
        const val SETTLE_MS = 350L
        private const val KEEP = 8
    }
}

/** The Android side of the community data: who this device is, which runners it has, links. */
internal object CommunityPlatform {
    fun identity(app: Application): DeviceIdentity = DeviceIdentity(
        manufacturer = Build.MANUFACTURER.orEmpty(),
        model = Build.MODEL.orEmpty(),
        socCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MODEL else null,
        ramBytes = runCatching {
            val info = ActivityManager.MemoryInfo()
            (app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(info)
            info.totalMem.takeIf { it > 0L }
        }.getOrNull(),
    )

    /** Asks for a short list of package names; the answer stays on the device. */
    fun installedRunners(app: Application): Set<String> = RunnerCatalog.installed(AndroidInstalledApps(app))

    /** Always the main display: no Activity may be launched on the second screen (Presentation only). */
    fun openLink(app: Application, url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { app.startActivity(intent, ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY).toBundle()) }
    }
}
