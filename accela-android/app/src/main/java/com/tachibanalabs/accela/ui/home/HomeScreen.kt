@file:OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.tachibanalabs.accela.ui.home

import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.tachibanalabs.accela.ui.state.communityOfJob
import com.tachibanalabs.accela.ui.community.CommunitySheet
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import com.tachibanalabs.accela.data.discover.DiscoverGame
import com.tachibanalabs.accela.ui.components.LocalSurfaceVisible
import com.tachibanalabs.accela.ui.stage.BackToGames
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.tachibanalabs.accela.ui.components.ContainerTransform
import com.tachibanalabs.accela.ui.components.unreadUnder
import com.tachibanalabs.accela.ui.components.LocalTabActive
import com.tachibanalabs.accela.ui.components.LockTabSwipe
import com.tachibanalabs.accela.ui.components.OnTabReselect
import com.tachibanalabs.accela.ui.components.rememberOriginTracker
import com.tachibanalabs.accela.ui.hubcap.GamePage
import com.tachibanalabs.accela.ui.stage.DownloadHandoffPolicy
import com.tachibanalabs.accela.ui.stage.GameTheater
import com.tachibanalabs.accela.ui.stage.PalcoArrival
import com.tachibanalabs.accela.ui.stage.PalcoBridge
import com.tachibanalabs.accela.ui.stage.PalcoHubcapFocus
import com.tachibanalabs.accela.ui.stage.TheaterGame
import com.tachibanalabs.accela.ui.stage.stageGameKey
import com.tachibanalabs.accela.ui.stage.toPalcoFocus
import com.tachibanalabs.accela.ui.state.HubcapResult
import com.tachibanalabs.accela.ui.state.collectSlice
import com.tachibanalabs.accela.ui.state.forSearch
import kotlinx.coroutines.delay
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tachibanalabs.accela.ui.components.expressiveClickable
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import com.tachibanalabs.accela.ui.components.LocalSideInsets
import com.tachibanalabs.accela.ui.components.besideRail
import com.tachibanalabs.accela.ui.components.dockPadding
import com.tachibanalabs.accela.ui.theme.AccelaHaptic
import com.tachibanalabs.accela.ui.theme.AccelaMotion
import com.tachibanalabs.accela.ui.theme.LocalAccelaHaptics
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion
import com.tachibanalabs.accela.ui.components.accelaTopInset
import com.tachibanalabs.accela.ui.components.isSingleScreen
import com.tachibanalabs.accela.ui.components.ScrollCenteredColumn
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tachibanalabs.accela.ui.stage.CompanionScreen
import com.tachibanalabs.accela.ui.stage.PalcoUiState
import com.tachibanalabs.accela.ui.theme.AccelaTheme
import com.tachibanalabs.accela.ui.components.AccelaButton
import com.tachibanalabs.accela.ui.components.AccelaButtonStyle
import com.tachibanalabs.accela.ui.components.AccelaDot
import com.tachibanalabs.accela.ui.components.AccelaWordmark
import com.tachibanalabs.accela.ui.components.LainGif
import com.tachibanalabs.accela.ui.components.LainGifs
import com.tachibanalabs.accela.ui.components.copyText
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.AppController
import com.tachibanalabs.accela.ui.state.AppUiState
import com.tachibanalabs.accela.ui.state.HomeMode
import com.tachibanalabs.accela.ui.state.JobSource
import com.tachibanalabs.accela.ui.state.JobStatus
import com.tachibanalabs.accela.ui.state.formatBytes
import com.tachibanalabs.accela.ui.theme.LocalAccelaColors
import com.tachibanalabs.accela.ui.theme.monoMeta
import com.tachibanalabs.accela.ui.theme.monoSmall
import kotlinx.coroutines.launch

/** How often the suggestions are looked at again while Home stays open. */
private const val SUGGESTIONS_MS = 30 * 60_000L

/** Callbacks Home needs from the shell. */
data class HomeActions(val onOpenHubcap: () -> Unit)

/**
 * Home / Processamento — the heart of the app (DESIGN_SPEC §10.1): idle with the Lain hero and
 * the wordmark, live processing (phase GIF, `Processing: <file>`, stepper, %/speed, signature
 * progress bar, actions, queue peek, live console), success and error states.
 * Portrait follows the 1080×1920 mockups; landscape (main Thor orientation) switches to a
 * two-column layout.
 */
@Composable
fun HomeScreen(
    state: AppUiState,
    controller: AppController,
    snackbarHostState: SnackbarHostState,
    actions: HomeActions,
    modifier: Modifier = Modifier,
    palcoActive: Boolean = false,
    companionState: PalcoUiState? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = LocalAccelaHaptics.current

    var showQueue by remember { mutableStateOf(false) }
    var showConsole by remember { mutableStateOf(false) }
    var showCancelDialog by remember { mutableStateOf(false) }

    fun notify(message: String) {
        scope.launch { snackbarHostState.showSnackbar(message) }
    }

    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            controller.addZipFromUri(uri, JobSource.ZIP_PICKER) {
                haptics.perform(AccelaHaptic.Confirm)
                notify(tr("Zip added to queue", "Zip adicionado à fila"))
            }
        }
    }
    val launchPicker: () -> Unit = {
        runCatching { zipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*")) }
    }

    val useZip: (com.tachibanalabs.accela.ui.state.RecentZip) -> Unit = { zip ->
        controller.enqueueFile(zip.name, JobSource.RECENT_ZIP, zipPath = zip.path) {
            haptics.perform(AccelaHaptic.Confirm)
            notify(tr("${zip.name} added to queue", "${zip.name} adicionado à fila"))
        }
    }

    val settings = state.settings
    val reducedMotion = rememberReducedMotion()
    val phone = isSingleScreen()

    val tabActive = LocalTabActive.current
    val resumed by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val onScreen = tabActive && resumed.isAtLeast(Lifecycle.State.RESUMED)
    LaunchedEffect(onScreen) {
        // Whoever leaves Home open all day still gets the games of the moment.
        while (onScreen) {
            controller.discover.refresh()
            delay(SUGGESTIONS_MS)
        }
    }

    // A suggested game: its page grows out of the card, or it goes to the second screen when that is on.
    var chosen by remember { mutableStateOf<HubcapResult?>(null) }
    var queuedAppId by remember { mutableStateOf<String?>(null) }
    var leaving by remember { mutableStateOf(false) }
    // With the second screen on a game goes there, unless the download has it: then it opens here, over the shelves.
    var chosenHere by remember { mutableStateOf(true) }
    val origin = rememberOriginTracker()
    val shelves = rememberLazyListState()
    val banner = rememberPagerState { BannerMath.pages(state.discover.feed.trending.size) }
    LaunchedEffect(chosen?.appId, state.library.installedAppIds) {
        val appId = chosen?.appId ?: return@LaunchedEffect
        fun update() {
            if (chosen?.appId == appId) controller.suggested(appId)?.let { chosen = it }
        }
        update()
        controller.updates.lookup(appId)
        update()
    }
    val idle = state.homeMode == HomeMode.IDLE
    // The games are here during a download too: the way out of its page, and a small card that leads back to it.
    var browsing by rememberSaveable { mutableStateOf(false) }
    val away = browsing && !idle
    val busy = state.activeJob != null
    LaunchedEffect(idle) { if (idle) browsing = false }
    var counted by remember { mutableStateOf(state.jobs.size) }
    LaunchedEffect(state.jobs.size) {
        // Started from another tab: Home opens on it.
        if (!tabActive && state.jobs.size > counted) browsing = false
        counted = state.jobs.size
    }
    // What people say of the game that is downloading. Only the top screen of two asks here: the page of one screen asks by itself.
    val jobCommunity by remember(controller) { controller.state.map { it.communityOfJob() }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(remember(controller) { controller.state.value.communityOfJob() })
    var showReports by remember { mutableStateOf(false) }
    LaunchedEffect(jobCommunity?.appId, away) {
        showReports = false
        if (palcoActive && !away) jobCommunity?.let { controller.community.open(it.appId) }
    }
    val leaveJob: () -> Unit = {
        // A result that was seen doesn't stay around.
        if (busy) browsing = true else controller.dismissLast()
        // Whoever comes back wants the games, not the way to start a download.
        if (banner.currentPage == 0 && state.discover.feed.trending.isNotEmpty()) scope.launch { banner.scrollToPage(1) }
    }
    LaunchedEffect(palcoActive) { chosenHere = !palcoActive || (chosen != null && busy) }
    LaunchedEffect(tabActive, busy, chosenHere) { if (palcoActive && !chosenHere && (!tabActive || busy)) chosen = null }
    LaunchedEffect(chosen, palcoActive, chosenHere) {
        if (!palcoActive) return@LaunchedEffect
        val game = chosen.takeIf { !chosenHere }
        if (game != null) PalcoBridge.focusHubcap(game.toPalcoFocus(fromSearch = false)) else if (tabActive) PalcoBridge.clearHubcapFocus()
    }
    LaunchedEffect(chosen == null) { if (chosen == null) PalcoBridge.arrival.value = null }
    val page = chosen.takeIf { chosenHere }
    // "See more": everything there is of one shelf.
    val category by controller.discover.category.collectAsStateWithLifecycle()
    val categoryOrigin = rememberOriginTracker()
    var categoryGrid by remember { mutableStateOf(LazyGridState()) }
    var categoryCovers by remember { mutableStateOf(false) }
    var pageCovers by remember { mutableStateOf(false) }
    LockTabSwipe(page != null || category != null)
    // On the Thor too: Back lets go of the game on the other screen before it leaves the app.
    BackHandler(enabled = tabActive && (chosen != null || category != null || (!idle && !browsing))) {
        when {
            chosen != null -> chosen = null
            category != null -> controller.discover.closeCategory()
            else -> leaveJob()
        }
    }
    OnTabReselect("home") {
        when {
            page != null -> chosen = null
            category != null -> controller.discover.closeCategory()
            !idle && !browsing -> leaveJob()
            shelves.firstVisibleItemIndex > 0 || shelves.firstVisibleItemScrollOffset > 0 -> shelves.animateScrollToItem(0)
            // Already at the top: back to Lain.
            else -> banner.animateScrollToPage(0)
        }
    }
    val download: (PalcoHubcapFocus) -> Unit = { focus ->
        val result = controller.suggested(focus.appId)
        when {
            result == null -> Unit
            // Search is where the key is explained and pasted; the page is still open on the way back.
            !controller.state.value.settings.hasApiKey -> actions.onOpenHubcap()
            else -> controller.downloadFromHubcap(result, android = focus.port?.android == true) { ok ->
                haptics.perform(if (ok) AccelaHaptic.Confirm else AccelaHaptic.Reject)
                if (!ok) return@downloadFromHubcap
                queuedAppId = result.appId
                scope.launch {
                    delay(DownloadHandoffPolicy.holdMillis(reducedMotion))
                    val behind = controller.state.value.activeJob?.appId?.let { it != result.appId } == true
                    if (chosen?.appId == result.appId && !(behind && browsing)) {
                        // The download is already the screen underneath.
                        leaving = true
                        browsing = false
                        controller.discover.closeCategory()
                        chosen = null
                    } else {
                        // Waiting behind another one: back to where the game was found.
                        if (chosen?.appId == result.appId) chosen = null
                        notify(tr("${result.name} added to queue", "${result.name} adicionado à fila"))
                    }
                    queuedAppId = null
                }
            }
        }
    }

    val selected = chosen?.appId?.takeIf { !chosenHere }
    val openGame: (DiscoverGame) -> Unit = { game ->
        leaving = false
        queuedAppId = null
        if (controller.state.value.hubcap.downloadFailureAppId != null) controller.dismissDownloadFailure()
        val here = !palcoActive || busy
        // On the second screen a second tap puts the game away.
        val again = !here && !chosenHere && chosen?.appId == game.appId
        chosenHere = here
        chosen = if (again) null else controller.suggested(game.appId)
        if (!here) {
            // Its page is on the other screen: the card stays where it is.
            origin.release()
            if (chosen != null) PalcoBridge.arrival.value = PalcoArrival(stageGameKey(game.appId, game.name))
        }
    }

    // What the main display shows of a job while the Companion has its progress.
    val job = state.activeJob ?: state.lastFinished
    val theater = job?.takeIf { palcoActive && !idle }?.let { TheaterGame(it.appId, it.displayName.ifBlank { it.fileName }, failed = it.status == JobStatus.FAILED) }
    DisposableEffect(tabActive, palcoActive, browsing) {
        PalcoBridge.homeOnTop.value = tabActive && palcoActive && !browsing
        onDispose { PalcoBridge.homeOnTop.value = false }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize().then(origin.hostModifier()).then(categoryOrigin.hostModifier())) {
        val landscape = maxWidth > maxHeight
        val boxMaxHeight = maxHeight
        val horizontal = if (landscape) 24.dp else 20.dp
        val topGap = if (landscape) 4.dp else 6.dp

        val embedJob = state.homeMode != HomeMode.IDLE && !palcoActive && companionState != null
        // Whole-surface state morph: idle ⇄ job ⇄ result never hard-cuts. Picking a zip makes
        // the idle hero recede (scale down + fade) while the job surface rises into place; the
        // embedded job screen handles processing → success/error itself, so it keeps one key.
        // The outgoing surface must keep rendering what it showed (not the new state).
        var heldJobState by remember { mutableStateOf(companionState) }
        if (embedJob) heldJobState = companionState
        var heldTheater by remember { mutableStateOf(theater) }
        if (theater != null) heldTheater = theater
        val discover = state.discover
        val hasShelves = discover.loading || !discover.feed.isEmpty
        val surfaceKey = when {
            away -> if (hasShelves) "shelves" else HomeMode.IDLE.name
            embedJob -> "job"
            theater != null -> "theater"
            // Only without a connection, and before the first time there was one, there is nothing to suggest.
            idle && hasShelves -> "shelves"
            else -> state.homeMode.name
        }
        // Under a settled page Home is neither drawn nor animated.
        val surface = LocalSurfaceVisible.current
        val homeVisible = remember(surface) { derivedStateOf { surface.value && !pageCovers && !categoryCovers } }
        CompositionLocalProvider(LocalSurfaceVisible provides homeVisible) {
        AnimatedContent(
            targetState = surfaceKey,
            transitionSpec = {
                if (reducedMotion) {
                    fadeIn(tween(120)) togetherWith fadeOut(tween(80))
                } else if (!idle && (targetState == "shelves" || initialState == "shelves")) {
                    // The download steps back into its small card over the dock, or comes out of it.
                    val card = TransformOrigin(0.5f, 0.94f)
                    if (targetState == "shelves") {
                        (fadeIn(tween(240, delayMillis = 60)) + scaleIn(initialScale = 1.04f, animationSpec = AccelaMotion.morphScale)) togetherWith
                            (fadeOut(tween(200)) + scaleOut(targetScale = 0.82f, transformOrigin = card, animationSpec = tween(240, easing = AccelaMotion.easeOut)))
                    } else {
                        (fadeIn(tween(220)) + scaleIn(initialScale = 0.82f, transformOrigin = card, animationSpec = AccelaMotion.morphScale)) togetherWith
                            (fadeOut(tween(180)) + scaleOut(targetScale = 1.03f, animationSpec = tween(220)))
                    }
                } else {
                    val towardsIdle = targetState == HomeMode.IDLE.name || targetState == "shelves"
                    (fadeIn(tween(260, delayMillis = 70)) +
                        scaleIn(initialScale = if (towardsIdle) 1.06f else 0.9f, animationSpec = AccelaMotion.morphScale) +
                        slideInVertically(AccelaMotion.morph()) { if (towardsIdle) -it / 14 else it / 10 }) togetherWith
                        (fadeOut(tween(140)) + scaleOut(targetScale = if (towardsIdle) 0.92f else 1.05f, animationSpec = tween(200)))
                }
            },
            label = "home-surface",
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = if (pageCovers || categoryCovers) 0f else 1f }.unreadUnder(origin, categoryOrigin),
        ) { key ->
        val jobState = heldJobState
        val shownTheater = heldTheater
        if (key == "shelves") {
            HomeShelves(
                state = discover,
                recent = state.recentZip,
                landscape = landscape,
                width = maxWidth,
                height = boxMaxHeight,
                list = shelves,
                banner = banner,
                gifs = settings.gifEnabled,
                selected = selected,
                open = chosen != null || category != null,
                origin = origin,
                onOpen = openGame,
                onPickZip = launchPicker,
                onRecentZip = useZip,
                // The second screen has its own way to the search.
                onSearch = actions.onOpenHubcap,
                categories = categoryOrigin,
                onCategory = { kind, atEnd ->
                    // From the end of the last shelf it goes on where that one stopped.
                    categoryGrid = LazyGridState(if (atEnd) discover.feed.more.size else 0)
                    controller.discover.open(kind)
                },
            )
        } else if (key == "theater" && shownTheater != null) {
            GameTheater(
                game = shownTheater,
                upNext = state.queuedJobs,
                community = jobCommunity,
                onOpenCommunity = { showReports = true },
                onBrowse = leaveJob,
                onOpenQueue = { showQueue = true },
                onOpenConsole = { showConsole = true },
                onPickZip = launchPicker,
            )
        } else if (key == "job" && jobState != null) {
            // Companion off / single-screen: the same clean M3E job screen moves to the top
            // automatically (no old branded processing clutter), with its own console action.
            AccelaTheme(
                mode = state.settings.themeModeEnum(),
                accent = state.settings.accentPreset(),
                pureBlack = state.settings.pureBlack,
                brandTypography = false,
                hapticsEnabled = state.settings.hapticsEnabled,
            ) {
                CompanionScreen(
                    state = jobState,
                    embedded = true,
                    modifier = Modifier.fillMaxSize(),
                    sideInsets = LocalSideInsets.current.rail,
                    overDock = true,
                    // Phones: confirm before cancelling, reach the queue sheet, and leave the
                    // success/error result (Home would otherwise stay stuck on it).
                    onCancelJob = if (phone) ({ showCancelDialog = true }) else null,
                    onOpenQueue = if (phone) ({ showQueue = true }) else null,
                    onDismissResult = if (phone) ({ controller.dismissLast() }) else null,
                )
                Box(Modifier.accelaTopInset().padding(LocalSideInsets.current.rail).padding(start = 16.dp, top = 12.dp)) { BackToGames(leaveJob) }
            }
        } else Column(
            modifier = Modifier
                .fillMaxSize()
                .dockPadding()
                .accelaTopInset()
                .besideRail()
                .padding(horizontal = horizontal),
        ) {
            if (phone) PhoneHomeIdle(
                recent = state.recentZip,
                gifAnimated = settings.gifEnabled,
                maxHeight = boxMaxHeight,
                landscape = landscape,
                onPickZip = launchPicker,
                onOpenHubcap = actions.onOpenHubcap,
                onRecentZip = useZip,
            ) else {
                Spacer(Modifier.height(if (landscape) 14.dp else 16.dp))
                HomeIdle(
                    recent = state.recentZip,
                    landscape = landscape,
                    gifAnimated = settings.gifEnabled,
                    onPickZip = launchPicker,
                    onOpenHubcap = actions.onOpenHubcap,
                    onRecentZip = useZip,
                )
            }
        }
        }
        }

        // What it shows stays while it leaves.
        var pillJob by remember { mutableStateOf(job) }
        if (job != null) pillJob = job
        AnimatedVisibility(
            visible = away,
            enter = if (reducedMotion) fadeIn(tween(90)) else fadeIn(tween(200, delayMillis = 120)) + slideInVertically(AccelaMotion.morph()) { -it / 2 } + scaleIn(initialScale = 0.92f, animationSpec = AccelaMotion.morphScale),
            exit = if (reducedMotion) fadeOut(tween(60)) else fadeOut(tween(140)) + scaleOut(targetScale = 1.04f, animationSpec = tween(160)),
            modifier = Modifier
                // Across from the wordmark: the bottom is the banner's, with what it says of the game.
                .align(Alignment.TopEnd)
                .accelaTopInset()
                .besideRail()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            pillJob?.let { DownloadPill(it, quiet = palcoActive, onOpen = { browsing = false }, modifier = Modifier.width(if (landscape) 300.dp else 232.dp)) }
        }

        ContainerTransform(
            target = category,
            originBounds = categoryOrigin.origin,
            modifier = Modifier.graphicsLayer { alpha = if (pageCovers) 0f else 1f }.unreadUnder(origin),
            containerColor = MaterialTheme.colorScheme.background,
            originCorner = 22.dp,
            card = categoryOrigin,
            releaseInstantly = leaving,
            hidesDock = true,
            onCovered = {
                categoryCovers = it
                if (!it) categoryOrigin.refresh()
            },
            onReleased = { categoryOrigin.release() },
        ) { shown ->
            CategoryPage(
                state = shown,
                title = categoryTitle(shown.category, discover),
                landscape = landscape,
                width = maxWidth,
                poster = posterWidth(landscape, boxMaxHeight),
                grid = categoryGrid,
                selected = selected,
                origin = origin,
                onOpen = openGame,
                onMore = controller.discover::readOn,
                onBack = { controller.discover.closeCategory() },
            )
        }

        ContainerTransform(
            target = page,
            originBounds = origin.origin,
            containerColor = MaterialTheme.colorScheme.background,
            originCorner = 22.dp,
            card = origin,
            dissolve = leaving,
            fillsIn = true,
            hidesDock = true,
            onCovered = {
                pageCovers = it
                if (!it) origin.refresh()
            },
            onReleased = {
                origin.release()
                leaving = false
            },
        ) { shown ->
            GamePage(
                state = controller.state.collectSlice(AppUiState::forSearch).value,
                game = shown,
                queued = queuedAppId == shown.appId,
                onBack = { chosen = null },
                onDownload = download,
                onLeft = { controller.ports.leave(shown.appId) },
                fromSearch = false,
            )
        }
    }

    // ---- Queue sheet ----
    if (showQueue) {
        QueueSheet(
            jobs = state.jobs,
            activeId = state.activeJob?.id,
            nextOnly = palcoActive,
            onDismiss = { showQueue = false },
            onMoveUp = { controller.moveUp(it) },
            onMoveDown = { controller.moveDown(it) },
            onRemove = { controller.removeQueued(it) },
            onCancelActive = {
                val update = state.activeJob?.readsAsUpdate == true
                controller.cancelActiveJobQuietly()
                showQueue = false
                notify(if (update) tr("Update cancelled", "Atualização cancelada") else tr("Download cancelled", "Download cancelado"))
            },
            onAddZip = {
                showQueue = false
                launchPicker()
            },
            onClearQueue = { controller.clearQueue() },
        )
    }

    // ---- Console sheet ----
    if (showConsole) {
        val lines by controller.logs.collectAsStateWithLifecycle()
        ConsoleSheet(
            lines = lines,
            onDismiss = { showConsole = false },
            onCopyAll = {
                copyText(context, controller.logsAsText(), "accela.log")
                notify(tr("Console copied", "Console copiado"))
            },
            onShare = {
                val text = controller.logsAsText()
                runCatching {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "ACCELA — console")
                        putExtra(Intent.EXTRA_TEXT, text)
                    }
                    context.startActivity(Intent.createChooser(send, tr("Share console", "Compartilhar console")))
                }
            },
            onClear = { controller.clearLogs() },
        )
    }

    // ---- Cancel confirmation ----
    jobCommunity?.takeIf { showReports }?.let { focus ->
        CommunitySheet(
            focus = focus,
            title = job?.displayName.orEmpty(),
            actions = controller.community,
            accent = MaterialTheme.colorScheme.primary,
            initialReport = null,
            onDismiss = { showReports = false },
        )
    }
    if (showCancelDialog) {
        val active = state.activeJob
        AccelaCancelDialog(
            // An update is known by its game; a download, by the zip the user picked.
            subject = active?.let { if (it.isUpdate) it.displayName else it.fileName } ?: tr("this download", "o download atual"),
            update = active?.readsAsUpdate == true,
            dlc = active?.isDlcOnly == true,
            onDismiss = { showCancelDialog = false },
            onConfirm = {
                showCancelDialog = false
                controller.cancelActiveJobQuietly()
                notify(if (active?.readsAsUpdate == true) tr("Update cancelled", "Atualização cancelada") else tr("Download cancelled", "Download cancelado"))
            },
        )
    }
}

// =============================================================================================
// IDLE
// =============================================================================================

@Composable
private fun HomeIdle(
    recent: com.tachibanalabs.accela.ui.state.RecentZip?,
    landscape: Boolean,
    gifAnimated: Boolean,
    onPickZip: () -> Unit,
    onOpenHubcap: () -> Unit,
    onRecentZip: (com.tachibanalabs.accela.ui.state.RecentZip) -> Unit,
) {
    if (landscape) {
        Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(
                modifier = Modifier.weight(0.95f).fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                // Native GIF: no rounded frame, no scanlines, no box — it sits straight on the page.
                LainGif(
                    gifRes = LainGifs.MAIN,
                    animated = gifAnimated,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().height(286.dp),
                )
                Spacer(Modifier.height(4.dp))
                AccelaWordmark(height = 38.dp)
            }
            Column(
                modifier = Modifier.weight(1.05f).fillMaxSize().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.Center,
            ) {
                CleanIdleActions(
                    recent = recent,
                    compact = true,
                    onPickZip = onPickZip,
                    onOpenHubcap = onOpenHubcap,
                    onRecentZip = onRecentZip,
                )
            }
        }
        return
    }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(4.dp))
        LainGif(
            gifRes = LainGifs.MAIN,
            animated = gifAnimated,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxWidth().height(250.dp),
        )
        Spacer(Modifier.height(4.dp))
        AccelaWordmark(height = 46.dp)
        Spacer(Modifier.height(18.dp))
        CleanIdleActions(
            recent = recent,
            compact = false,
            onPickZip = onPickZip,
            onOpenHubcap = onOpenHubcap,
            onRecentZip = onRecentZip,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(16.dp))
    }
}

/** Clean Home call-to-action: just download a game — no Hubcap word, no stat cards, no clutter. */
@Composable
private fun CleanIdleActions(
    recent: com.tachibanalabs.accela.ui.state.RecentZip?,
    compact: Boolean,
    onPickZip: () -> Unit,
    onOpenHubcap: () -> Unit,
    onRecentZip: (com.tachibanalabs.accela.ui.state.RecentZip) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = tr("Download a game", "Baixe um jogo"),
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = if (compact) 28.sp else 25.sp,
                lineHeight = if (compact) 34.sp else 31.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.4).sp,
            ),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = tr("Pick a .zip or search for a title to get started.", "Escolha um .zip ou busque um título para começar."),
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = if (compact) 14.sp else 15.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(if (compact) 16.dp else 14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AccelaButton(
                text = tr("Choose .zip", "Escolher .zip"),
                onClick = onPickZip,
                icon = Icons.Outlined.FolderOpen,
                modifier = Modifier.weight(1f),
                height = 50.dp,
            )
            AccelaButton(
                text = tr("Search games", "Buscar jogos"),
                onClick = onOpenHubcap,
                icon = Icons.Outlined.Search,
                style = AccelaButtonStyle.TONAL,
                modifier = Modifier.weight(1f),
                height = 50.dp,
            )
        }
        if (recent != null) {
            Spacer(Modifier.height(12.dp))
            RecentZipChip(
                recent = recent,
                onRecentClick = onRecentZip,
                onPickZip = onPickZip,
            )
        }
    }
}

@Composable
private fun RecentZipChip(
    recent: com.tachibanalabs.accela.ui.state.RecentZip?,
    onRecentClick: (com.tachibanalabs.accela.ui.state.RecentZip) -> Unit,
    onPickZip: () -> Unit,
) {
    val palette = MaterialTheme.colorScheme
    val extra = LocalAccelaColors.current
    val shape = RoundedCornerShape(50)
    if (recent == null) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .clip(shape)
                .background(palette.surfaceContainerLow)
                .expressiveClickable(onClick = onPickZip)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Outlined.FolderOpen, contentDescription = null, tint = extra.dimText, modifier = Modifier.size(17.dp))
            Text(
                text = tr("No zip in Downloads — tap to choose", "Nenhum zip em Downloads — toque para escolher"),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                color = palette.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        return
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(shape)
            .background(palette.surfaceContainerLow)
            .expressiveClickable { onRecentClick(recent) }
            .padding(start = 14.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AccelaDot(color = palette.primary, size = 8.dp)
        Spacer(Modifier.width(9.dp))
        Text(
            text = tr("Most recent ZIP:", "ZIP mais recente:"),
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
            color = palette.onSurfaceVariant,
            maxLines = 1,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = recent.name,
            style = MaterialTheme.typography.monoMeta.copy(fontWeight = FontWeight.Medium, fontSize = 13.sp),
            color = palette.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "· ${formatBytes(recent.sizeBytes)}",
            style = MaterialTheme.typography.monoSmall.copy(fontSize = 11.sp),
            color = extra.dimText,
            maxLines = 1,
        )
        Spacer(Modifier.weight(1f))
        Icon(
            Icons.Outlined.ChevronRight,
            contentDescription = tr("Use this zip", "Usar este zip"),
            tint = palette.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * Single-screen phone Home: the Lain GIF as a native, unboxed hero (scaled to the screen), the
 * ACCELA wordmark, then one clear task — choose a .zip (primary) or search (tonal) — as full-width
 * 56 dp M3E buttons, and the most recent zip as a tappable card. Centred on tall phones, scrolls on
 * short ones; landscape puts the art beside the actions.
 */
@Composable
private fun PhoneHomeIdle(
    recent: com.tachibanalabs.accela.ui.state.RecentZip?,
    gifAnimated: Boolean,
    maxHeight: Dp,
    landscape: Boolean,
    onPickZip: () -> Unit,
    onOpenHubcap: () -> Unit,
    onRecentZip: (com.tachibanalabs.accela.ui.state.RecentZip) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val actions: @Composable () -> Unit = {
        Column(modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp)) {
            Text(
                text = tr("Download a game", "Baixe um jogo"),
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontSize = 26.sp,
                    lineHeight = 32.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                ),
                color = c.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = tr("Pick a .zip or search for a title to get started.", "Escolha um .zip ou busque um título para começar."),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 21.sp),
                color = c.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))
            Button(onClick = onPickZip, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(tr("Choose .zip", "Escolher .zip"), style = MaterialTheme.typography.labelLarge.copy(fontSize = 16.sp), maxLines = 1)
            }
            Spacer(Modifier.height(12.dp))
            FilledTonalButton(onClick = onOpenHubcap, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(tr("Search games", "Buscar jogos"), style = MaterialTheme.typography.labelLarge.copy(fontSize = 16.sp), maxLines = 1)
            }
            if (recent != null) {
                Spacer(Modifier.height(16.dp))
                Surface(
                    onClick = { onRecentZip(recent) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = c.surfaceContainerLow,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier.size(40.dp).clip(CircleShape).background(c.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Outlined.PlayArrow, contentDescription = null, tint = c.onPrimaryContainer, modifier = Modifier.size(20.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Most recent zip · tap to queue", "Zip mais recente · toque para enfileirar"),
                                style = MaterialTheme.typography.labelMedium,
                                color = c.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = recent.name,
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = c.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.MiddleEllipsis,
                            )
                            Text(
                                text = formatBytes(recent.sizeBytes),
                                style = MaterialTheme.typography.bodySmall,
                                color = c.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        Icon(Icons.Outlined.ChevronRight, contentDescription = tr("Use this zip", "Usar este zip"), tint = c.onSurfaceVariant)
                    }
                }
            }
        }
    }
    if (landscape) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(0.9f).fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                LainGif(
                    gifRes = LainGifs.MAIN,
                    animated = gifAnimated,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().height((maxHeight * 0.62f).coerceIn(140.dp, 260.dp)),
                )
                Spacer(Modifier.height(6.dp))
                AccelaWordmark(height = 30.dp)
            }
            ScrollCenteredColumn(modifier = Modifier.weight(1.1f).fillMaxHeight()) {
                actions()
            }
        }
        return
    }
    ScrollCenteredColumn(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(8.dp))
        LainGif(
            gifRes = LainGifs.MAIN,
            animated = gifAnimated,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxWidth().height((maxHeight * 0.34f).coerceIn(170.dp, 300.dp)),
        )
        Spacer(Modifier.height(4.dp))
        AccelaWordmark(height = 40.dp)
        Spacer(Modifier.height(28.dp))
        actions()
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun AccelaCancelDialog(
    subject: String,
    update: Boolean,
    dlc: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    com.tachibanalabs.accela.ui.components.AccelaDialog(
        title = if (update) tr("Cancel this update?", "Cancelar esta atualização?") else tr("Cancel this download?", "Cancelar este download?"),
        body = if (update) {
            // Same fact the controller reports: the game stays, half updated, until it is run again.
            tr(
                "$subject stays installed, but the update will be incomplete. Update it again to finish.",
                "$subject continua instalado, mas a atualização fica incompleta. Atualize de novo para terminar.",
            )
        } else if (dlc) {
            tr("$subject goes back to how it was before.", "$subject volta a ficar como estava antes.")
        } else {
            tr("Current progress for $subject will be lost. You can download it again later.", "O progresso atual de $subject será perdido. Você pode baixar de novo depois.")
        },
        confirmLabel = if (update) tr("Cancel update", "Cancelar atualização") else tr("Cancel download", "Cancelar download"),
        dismissLabel = if (update) tr("Keep updating", "Continuar atualizando") else tr("Keep downloading", "Continuar baixando"),
        destructive = true,
        icon = Icons.Outlined.Warning,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}
