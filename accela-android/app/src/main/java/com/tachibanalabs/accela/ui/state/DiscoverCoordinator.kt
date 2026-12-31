package com.tachibanalabs.accela.ui.state

import com.tachibanalabs.accela.data.SteamStoreRepository
import com.tachibanalabs.accela.data.SteamAppInfo
import com.tachibanalabs.accela.data.community.CommunityException
import com.tachibanalabs.accela.data.community.CommunityRepository
import com.tachibanalabs.accela.data.community.DeviceIdentity
import com.tachibanalabs.accela.data.community.GameRating
import com.tachibanalabs.accela.data.discover.DiscoverFeed
import com.tachibanalabs.accela.data.discover.DiscoverGame
import com.tachibanalabs.accela.data.discover.DiscoverPolicy
import com.tachibanalabs.accela.data.discover.DiscoverRepository
import java.time.LocalDate
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class DiscoverUiState(
    val feed: DiscoverFeed = DiscoverFeed(),
    /** The first look is on its way and there is nothing to show yet. */
    val loading: Boolean = true,
    /** "S25+", "Thor"; null when EmuReady doesn't know this device. */
    val deviceName: String? = null,
)

/**
 * Home's shelves. [refresh] is called whenever Home comes on screen: what is known shows at once, the
 * lists are asked again when they are old, and the picks change with the day. Nothing changes under the
 * finger in between, except a game that was just installed, which leaves.
 */
class DiscoverCoordinator(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<AppUiState>,
    settings: StateFlow<AppSettings>,
    /** As saved: right after launch [settings] is still the default, which is "on". */
    private val savedSettings: suspend () -> AppSettings,
    private val games: DiscoverRepository,
    private val community: CommunityRepository,
    private val identity: () -> DeviceIdentity,
    private val today: () -> Long = { LocalDate.now().toEpochDay() },
    private val work: CoroutineDispatcher = Dispatchers.Default,
) {
    private var running: Job? = null
    private var pool: List<DiscoverGame> = emptyList()
    private var ratings: Map<String, GameRating> = emptyMap()
    private var day = 0L

    init {
        scope.launch {
            // Installed or deleted: the same picks, with or without it.
            state.map { it.library.installedAppIds to it.library.installedNameKeys }.distinctUntilChanged().drop(1).collect { publish() }
        }
        scope.launch {
            settings.map { it.communityEnabled }.distinctUntilChanged().drop(1).collect {
                running?.cancel()
                running = null
                if (!it) ratings = emptyMap()
                refresh()
            }
        }
    }

    fun refresh() {
        if (running?.isActive == true) return
        running = scope.launch {
            val rated = savedSettings().communityEnabled
            val device = identity()
            if (pool.isEmpty()) {
                pool = games.cached()
                ratings = if (rated) community.cachedRatings(device) else emptyMap()
                day = today()
                // Without the reports of these games the shelves would be other ones a moment later.
                if (!rated || ratings.isNotEmpty()) publish()
            }
            val fresh = games.games()
            // The first time ever: the top of the lists is enough to open Home, the rest arrives under it.
            val opening = rated && fresh.size > FIRST && state.value.discover.feed.isEmpty
            if (opening) show(fresh.take(FIRST), device, rated = true)
            show(fresh, device, rated, under = state.value.discover.feed.takeIf { opening && !it.isEmpty })
        }
    }

    private suspend fun show(games: List<DiscoverGame>, device: DeviceIdentity, rated: Boolean, under: DiscoverFeed? = null) {
        val known = if (rated && games.isNotEmpty()) {
            try {
                community.ratings(games.map { it.appId }, device)
            } catch (_: CommunityException) {
                community.cachedRatings(device)
            }
        } else {
            emptyMap()
        }
        pool = games
        ratings = known
        day = today()
        publish(settled = true, under = under)
    }

    /** One of the games on the shelves, as a search result: that is what a game page opens. */
    fun result(appId: String, version: (String) -> SteamAppInfo?): HubcapResult? {
        val st = state.value
        val game = st.discover.feed.find(appId) ?: pool.firstOrNull { it.appId == appId } ?: return null
        return HubcapResult(
            appId = game.appId,
            name = game.name,
            sizeLabel = "",
            headerUrl = game.headerUrl,
            downloaded = LibraryInstallIndex.isInstalled(game.appId, game.name, st.library),
        ).withSteam(version(game.appId))
    }

    private suspend fun publish(settled: Boolean = false, under: DiscoverFeed? = null) {
        val library = state.value.library
        val games = pool
        val rated = ratings
        val seed = day
        SteamStoreRepository.know(games)
        val feed = withContext(work) {
            DiscoverPolicy.feed(games, rated, { LibraryInstallIndex.isInstalled(it.appId, it.name, library) }, seed, under)
        }
        val device = community.cachedDevice(identity())
        val name = DiscoverPolicy.deviceName(device?.let { it.exact ?: it.candidates.firstOrNull() }?.model)
        state.update {
            it.copy(discover = DiscoverUiState(feed = feed, loading = !settled && feed.isEmpty && it.discover.loading, deviceName = name))
        }
    }

    private companion object {
        /** Games rated before Home shows for the first time. */
        const val FIRST = 200
    }
}
