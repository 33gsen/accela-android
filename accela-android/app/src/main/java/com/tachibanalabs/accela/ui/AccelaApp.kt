@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.tachibanalabs.accela.ui

import com.tachibanalabs.accela.ui.ports.PortCopy
import com.tachibanalabs.accela.ui.ports.PortSheet
import com.tachibanalabs.accela.ui.dlc.DlcSheet
import com.tachibanalabs.accela.ui.protection.ProtectionSheet
import com.tachibanalabs.accela.ui.stage.PortAction
import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.runtime.rememberUpdatedState
import com.tachibanalabs.accela.ui.components.DockDimens
import com.tachibanalabs.accela.ui.components.DockMath
import com.tachibanalabs.accela.ui.components.DockSurfaceMode
import com.tachibanalabs.accela.ui.components.LivePadding
import com.tachibanalabs.accela.ui.components.LocalDockInsets
import com.tachibanalabs.accela.ui.components.LocalSideInsets
import com.tachibanalabs.accela.ui.components.SideInsets
import com.tachibanalabs.accela.ui.components.besideRail
import com.tachibanalabs.accela.ui.components.LocalSurfaceVisible
import com.tachibanalabs.accela.ui.components.LocalTabActive
import com.tachibanalabs.accela.ui.components.LocalTabReselect
import com.tachibanalabs.accela.ui.components.LocalTabSwipeLocks
import com.tachibanalabs.accela.ui.components.LocalDockHideRequests
import com.tachibanalabs.accela.ui.components.TabFocus
import com.tachibanalabs.accela.ui.components.TabReselectSignal
import com.tachibanalabs.accela.ui.components.TabSwipeLocks
import com.tachibanalabs.accela.ui.components.TabSwipePolicy
import com.tachibanalabs.accela.ui.components.releaseFocusWhenLeft
import com.tachibanalabs.accela.ui.components.surfaceVisible
import com.tachibanalabs.accela.ui.stage.PalcoUiState
import com.tachibanalabs.accela.ui.stage.sameWhileHidden
import com.tachibanalabs.accela.ui.state.ShellState
import com.tachibanalabs.accela.ui.state.collectSlice
import com.tachibanalabs.accela.ui.state.forHome
import com.tachibanalabs.accela.ui.state.forSearch
import com.tachibanalabs.accela.ui.state.forSettings
import com.tachibanalabs.accela.ui.state.forShell
import com.tachibanalabs.accela.ui.state.forStatus
import com.tachibanalabs.accela.ui.state.quietForMoment
import com.tachibanalabs.accela.ui.state.sameWhileHidden
import com.tachibanalabs.accela.ui.theme.AccelaHaptic
import com.tachibanalabs.accela.ui.theme.LocalAccelaHaptics
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.delay
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tachibanalabs.accela.ui.components.AccelaDock
import com.tachibanalabs.accela.ui.components.LocalSingleScreen
import com.tachibanalabs.accela.ui.stage.StageDisplays
import com.tachibanalabs.accela.ui.components.AccelaSnackbarHost
import com.tachibanalabs.accela.ui.components.AppDestination
import com.tachibanalabs.accela.ui.depots.DepotSelectionRoute
import com.tachibanalabs.accela.ui.home.ConsoleSheet
import com.tachibanalabs.accela.ui.home.HomeActions
import com.tachibanalabs.accela.ui.home.HomeScreen
import com.tachibanalabs.accela.ui.hubcap.CloudflareScreen
import com.tachibanalabs.accela.ui.hubcap.HubcapScreen
import com.tachibanalabs.accela.data.HUBCAP_SITE_URL
import com.tachibanalabs.accela.ui.library.LibraryRoute
import com.tachibanalabs.accela.ui.onboarding.FirstRunSetup
import com.tachibanalabs.accela.ui.onboarding.isOnboardingDone
import com.tachibanalabs.accela.ui.onboarding.markOnboardingDone
import com.tachibanalabs.accela.ui.onboarding.openNotificationSettings
import com.tachibanalabs.accela.service.UPDATES_ROUTE
import com.tachibanalabs.accela.ui.components.offerLink
import com.tachibanalabs.accela.ui.components.openLink
import com.tachibanalabs.accela.ui.settings.SettingsScreen
import com.tachibanalabs.accela.ui.settings.SettingsSectionId
import com.tachibanalabs.accela.ui.stage.LocalPalcoController
import com.tachibanalabs.accela.ui.library.UpdateAction
import com.tachibanalabs.accela.ui.runner.RunnerSheet
import com.tachibanalabs.accela.ui.runner.askedNote
import com.tachibanalabs.accela.ui.stage.PalcoActions
import com.tachibanalabs.accela.ui.stage.PalcoBridge
import com.tachibanalabs.accela.ui.stage.PalcoHostEffect
import com.tachibanalabs.accela.ui.stage.PalcoHostSnapshot
import com.tachibanalabs.accela.ui.stage.PalcoOverlay
import com.tachibanalabs.accela.ui.stage.rememberPalcoController
import com.tachibanalabs.accela.ui.stage.rememberPalcoState
import com.tachibanalabs.accela.ui.state.AppController
import com.tachibanalabs.accela.ui.state.AppUiState
import com.tachibanalabs.accela.ui.state.AppViewModel
import com.tachibanalabs.accela.ui.state.JobSource
import com.tachibanalabs.accela.ui.status.CreditsScreen
import com.tachibanalabs.accela.ui.status.StatusScreen
import com.tachibanalabs.accela.ui.theme.AccelaTheme
import com.tachibanalabs.accela.ui.theme.AccentPreset
import com.tachibanalabs.accela.ui.theme.ThemeMode
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.update.UpdateMomentLayer
import com.tachibanalabs.accela.util.StorageProbe
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Launch payload from MainActivity: deep-link/QA route, demo seed and received zip Uris. */
data class AppLaunch(
    val route: String? = null,
    val demo: String? = null,
    val uris: List<Uri> = emptyList(),
    val nonce: Long = 0L,
)

/** Pager order == dock order (AppDestination.entries). */
private val TAB_ROUTES: List<String> = AppDestination.entries.map { it.route }
private val ALL_ROUTES = TAB_ROUTES.toSet() + setOf("status", "credits", "depots", "cloudflare")

/**
 * ACCELA Android shell: Material 3 Expressive theme + custom Dock (titlebar + 4 destinations) +
 * route transitions + Palco host (opt-in 2nd screen, Presentation only) + global overlays.
 *
 * Deliberate safety rules (post Thor incident + DESIGN_SPEC §16.5):
 *  - second screen is **opt-in** (`secondScreenEnabled` default false) and only opens on explicit
 *    user action (Ajustes → Testar Palco / Palco button);
 *  - nothing auto-opens the Palco at launch, no StageActivity fallback, no boot receivers;
 *  - RootProbe is never automatic (manual button in Status/Diagnóstico only).
 */
@Composable
fun AccelaApp(launch: AppLaunch = AppLaunch()) {
    val vm: AppViewModel = viewModel()
    val controller = vm.controller
    // Only what the theme and the shell draw. Each page below collects its own slice, so a download
    // tick or a typed letter never recomposes the root, the pager and the other tabs.
    val state by controller.state.collectSlice(AppUiState::forShell)
    val context = LocalContext.current
    val mode = state.settings.themeModeEnum().let { if (it == ThemeMode.SONIC && !state.settings.sonicUnlocked) ThemeMode.ACCELA else it }
    val accent = if (mode == ThemeMode.SONIC) AccentPreset.AMBER_SONIC else state.settings.accentPreset()

    // First-run setup: shown on the first open (auto-requests the permissions once via
    // FirstRunSetup) and re-openable from Ajustes → Sistema / Status. Debug launches
    // (`--es accela_route ...` / `--es accela_demo ...`) skip it so QA can reach screens
    // directly; `--es accela_route onboarding` opens the setup in review mode.
    val debugLaunch = launch.route != null || launch.demo != null
    var onboardingDone by remember {
        mutableStateOf(isOnboardingDone(context) || (debugLaunch && launch.route != "onboarding"))
    }
    var onboardingReopen by remember { mutableStateOf(launch.route == "onboarding") }

    // Single-screen (phone) vs dual-screen (Thor). `state.displays` is only filled by the first
    // refreshDevice(), so the very first frames read the DisplayManager synchronously — the Thor
    // never flashes the phone layout and a phone never flashes the dual-screen chrome.
    val initialSingleScreen = remember {
        runCatching { StageDisplays.all(context).none { it.isStageCandidate } }.getOrDefault(true)
    }
    val singleScreen = if (!state.displaysKnown) initialSingleScreen else state.stageDisplay == null

    CompositionLocalProvider(LocalSingleScreen provides singleScreen) {
    AccelaTheme(mode = mode, accent = accent, pureBlack = state.settings.pureBlack, hapticsEnabled = state.settings.hapticsEnabled) {
        if (!onboardingDone || onboardingReopen) {
            val settings by controller.state.collectSlice(AppUiState::settings)
            FirstRunSetup(
                state = remember(settings) { AppUiState(settings = settings) },
                controller = controller,
                autoRequest = !onboardingDone && !onboardingReopen && !debugLaunch,
                isReopen = onboardingReopen || onboardingDone,
                onDone = {
                    markOnboardingDone(context)
                    onboardingDone = true
                    onboardingReopen = false
                },
            )
        } else {
            AccelaShell(
                controller = controller,
                state = state,
                launch = launch,
                onOpenOnboarding = { onboardingReopen = true },
            )
        }
    }
    }
}

@Composable
private fun AccelaShell(
    controller: AppController,
    state: ShellState,
    launch: AppLaunch,
    onOpenOnboarding: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reduced = rememberReducedMotion()
    val haptics = LocalAccelaHaptics.current
    val density = LocalDensity.current
    val snackbarHostState = remember { SnackbarHostState() }
    val configuration = LocalConfiguration.current
    val landscape = configuration.screenWidthDp > configuration.screenHeightDp
    val singleScreen = LocalSingleScreen.current

    // ---- Palco (ui-secondary): opt-in second screen, Presentation only, never auto-opened ----
    val palco = rememberPalcoController()
    val palcoState = rememberPalcoState(controller.state)
    val palcoSnapshotFlow = remember(palco) { palco?.snapshot ?: MutableStateFlow(PalcoHostSnapshot()) }
    val palcoSnap by palcoSnapshotFlow.collectAsStateWithLifecycle()
    val companionDebugOpen = launch.route == "companion" || launch.route == "palco"
    PalcoHostEffect(
        controller = palco,
        state = palcoState,
        enabled = (state.settings.secondScreenEnabled || companionDebugOpen) && !com.tachibanalabs.accela.BuildConfig.SAFE_MODE && palcoSnap.secondScreenAvailable,
    )

    // ---- Navigation ----------------------------------------------------------------------------
    // Top-level tabs live in a HorizontalPager (swipe between Home / Search / Library / Settings;
    // every page stays composed so its state survives). Secondary screens (status, credits,
    // depots, cloudflare) are pushed on a stack that morphs in from where the user tapped.
    val pagerState = rememberPagerState(initialPage = 0) { TAB_ROUTES.size }
    // Keep Saveable state (scroll, etc.) for tabs while only composing the visible page + its direct
    // neighbour. Composing all four tabs eagerly was the main Thor/mid-range performance hit: four
    // GIFs, Library scanning and Settings heroes all ran at once, even while untouched.
    val pageStateHolder = rememberSaveableStateHolder()
    val secondaryStack = remember { mutableStateListOf<String>() }
    val secondaryRoute: String? = secondaryStack.lastOrNull()
    val swipeLocks = remember { TabSwipeLocks() }
    val dockHides = remember { TabSwipeLocks() }
    val reselect = remember { TabReselectSignal() }
    val tabFocus = remember { TabFocus(TAB_ROUTES.size) }
    val nav = remember { ShellNavFlags() }
    var keptPages by remember { mutableIntStateOf(1) }
    // Once the app is up and nothing moves, the other tabs are built one at a time and kept: building
    // Library or Settings in the middle of a drag along the dock costs several frames, and so did
    // throwing them away on the way back. Out of sight they don't draw, animate or scan.
    LaunchedEffect(Unit) {
        val lowRam = context.getSystemService(android.app.ActivityManager::class.java)?.isLowRamDevice == true
        while (!lowRam && keptPages < TAB_ROUTES.lastIndex) {
            delay(PAGE_WARMUP_MS)
            snapshotFlow { pagerState.isScrollInProgress || nav.scrubbingState }.first { !it }
            keptPages++
        }
    }
    var tapOrigin by remember { mutableStateOf(TransformOrigin.Center) }
    // ACCELA's own full-screen moments (a new version, "What's new"): over the tabs, never on screen 2.
    val momentOpen = state.updateMoment != null
    val momentOpenNow by rememberUpdatedState(momentOpen)
    var momentCovers by remember { mutableStateOf(false) }

    fun animateToTab(index: Int) {
        if (index !in TAB_ROUTES.indices) return
        nav.programmatic = true
        scope.launch {
            if (reduced) {
                pagerState.scrollToPage(index)
            } else {
                pagerState.animateScrollToPage(index, animationSpec = spring(dampingRatio = 0.86f, stiffness = 340f))
            }
        }
    }
    fun goTop(route: String) {
        secondaryStack.clear()
        val index = TAB_ROUTES.indexOf(route)
        if (index >= 0 && index != pagerState.currentPage) animateToTab(index)
    }
    fun push(route: String) {
        if (secondaryStack.lastOrNull() != route) secondaryStack.add(route)
    }
    fun back(): Boolean {
        if (secondaryStack.isNotEmpty()) {
            secondaryStack.removeAt(secondaryStack.lastIndex)
            return true
        }
        return false
    }

    var settingsSection by remember { mutableStateOf<SettingsSectionId?>(null) }
    var showGlobalConsole by remember { mutableStateOf(false) }
    // Dragging along the dock moves the pager without a scroll, so to the pager every tab it passes
    // is "settled". The tab the drag left from stays the active one until it is let go and arrives:
    // waking each page on the way (scans, focus, Companion) is what made the dock stutter.
    val settledIndex by remember { derivedStateOf { (nav.heldPage ?: pagerState.settledPage).coerceIn(0, TAB_ROUTES.lastIndex) } }
    val settledTab = TAB_ROUTES[settledIndex]

    /** Where the focus of a controller belongs right now: the tab on screen, or what covers the tabs. */
    fun placeInFront(): TabFocus.Place = when {
        momentOpenNow -> tabFocus.moment
        secondaryStack.isNotEmpty() -> tabFocus.pushed
        else -> tabFocus.pages[settledIndex]
    }
    val currentRoute = secondaryRoute ?: settledTab

    // Web pages open in the browser on the main display; without one, the link can still be copied.
    val openLink: (String) -> Boolean = { url ->
        context.openLink(url).also { opened -> if (!opened) scope.launch { snackbarHostState.offerLink(context, url) } }
    }
    // Companion (second screen) actions: same controller/session as the main screen.
    SideEffect {
        PalcoActions.community = controller.community
        PalcoActions.onOpenLibrary = { goTop("library") }
        PalcoActions.onOpenHubcap = { goTop("hubcap") }
        PalcoActions.onOpenConsole = { showGlobalConsole = true }
        PalcoActions.onCancelJob = { controller.cancelActiveJob() }
        PalcoActions.onRetryLast = {
            controller.retryLast()
            goTop("home")
        }
        PalcoActions.onDismissResult = { controller.dismissLast() }
        PalcoActions.onDownloadHubcap = { focus ->
            val result = controller.state.value.hubcap.results.firstOrNull { it.appId == focus.appId } ?: controller.suggested(focus.appId)
            if (result != null) {
                // The Companion's CTA morphs from `manifestFetch` (progress → Retry); the main
                // screen confirms with a haptic + snackbar.
                controller.downloadFromHubcap(result, android = focus.port?.android == true) { ok ->
                    haptics.perform(if (ok) AccelaHaptic.Confirm else AccelaHaptic.Reject)
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            if (ok) tr("Zip added to queue", "Zip adicionado à fila") else tr("Failed to download the zip from Hubcap", "Falha ao baixar o zip do Hubcap"),
                        )
                    }
                }
            }
        }
        // Same coordinator the Library uses; the focus CTA morphs from its state.
        PalcoActions.onUpdateGame = { path, action ->
            when (action) {
                UpdateAction.UPDATE, UpdateAction.RETRY -> controller.updates.update(path)
                UpdateAction.CANCEL -> controller.updates.cancelPreparation()
                UpdateAction.VERIFY -> {
                    // Solved on the main screen; the update continues by itself afterwards.
                    controller.updates.awaitVerification(path)
                    controller.openCloudflareVerification()
                    push("cloudflare")
                }
                UpdateAction.OPEN_SETTINGS -> {
                    controller.updates.dismissFailure(path)
                    goTop("settings")
                }
            }
        }
        PalcoActions.onDlc = controller::manageDlc
        PalcoActions.onOpenGame = { focus -> controller.openGame(focus.gameName, focus.path, focus.appId) }
        PalcoActions.portConfirmed = controller.ports.confirmed
        PalcoActions.onLook = { appId ->
            controller.protection.look(appId)
            controller.dlc.look(appId)
        }
        PalcoActions.onPortSide = controller.ports::setSide
        PalcoActions.onPort = { appId, action ->
            val version = controller.state.value.let { it.ports.version(appId, it.library) }
            when (action) {
                PortAction.MAIN -> controller.ports.act(appId)
                PortAction.VERSIONS -> controller.ports.choose(appId)
                PortAction.PAGE -> version?.let { openLink(it.page) }
                PortAction.UPDATE -> controller.ports.updateApp(appId)
                PortAction.CANCEL -> version?.let { controller.ports.cancel(appId, it) }
            }
        }
    }
    // The Library has no room for what an Android version is doing or what went wrong; its game page does.
    val libraryShown by rememberUpdatedState(currentRoute == "library")
    LaunchedEffect(controller) {
        var known = controller.state.value.ports.failures
        controller.state.map { it.ports.failures }.distinctUntilChanged().collect { failures ->
            val new = failures.filter { (key, failure) -> known[key] != failure }.values.firstOrNull()
            known = failures
            if (new != null && libraryShown) launch { snackbarHostState.showSnackbar("${new.title.text}. ${new.body.text}") }
        }
    }
    LaunchedEffect(controller) {
        var known = controller.state.value.ports.work
        controller.state.map { it.ports.work }.distinctUntilChanged().collect { work ->
            // Tapping "Open" doesn't always open: the app may be missing, or its files. Say which.
            val new = work.filter { (key, doing) -> known[key]?.stage != doing.stage }.values.firstOrNull()
            known = work
            if (new != null && libraryShown) launch { snackbarHostState.showSnackbar(PortCopy.doing(new.stage)) }
        }
    }
    // On the second screen a page has no "close": another game taking its place is what leaves it.
    val companionOn = palcoSnap.palcoVisible
    LaunchedEffect(companionOn) {
        if (!companionOn) return@LaunchedEffect
        var shown: String? = null
        PalcoBridge.hubcapFocus.map { it?.appId }.distinctUntilChanged().collect { next ->
            shown?.let(controller.ports::leave)
            shown = next
        }
    }

    // Leaving a screen clears its focus, so the companion never shows a stale selection.
    LaunchedEffect(currentRoute) {
        if (currentRoute != "hubcap") PalcoBridge.clearHubcapFocus()
    }

    // ---- Tab-swipe haptics: soft tick when a swipe crosses into the next tab, select on settle ----
    LaunchedEffect(pagerState) {
        var lastNearest = pagerState.currentPage
        snapshotFlow { DockMath.nearest(pagerState.currentPage + pagerState.currentPageOffsetFraction, TAB_ROUTES.size) }
            .collect { nearest ->
                if (nearest != lastNearest) {
                    if (pagerState.isScrollInProgress && !nav.programmatic && !nav.scrubbing) haptics.perform(AccelaHaptic.DragTick)
                    lastNearest = nearest
                }
            }
    }
    LaunchedEffect(pagerState) {
        var lastSettled = pagerState.settledPage
        snapshotFlow { pagerState.settledPage to pagerState.isScrollInProgress }
            .collect { (settled, scrolling) ->
                if (scrolling) return@collect
                // The dock ticks at every tab it is dragged across; the pager agreeing is not news.
                if (nav.scrubbing) {
                    lastSettled = settled
                    return@collect
                }
                if (settled != lastSettled && !nav.programmatic && !nav.suppressSettleHaptic) haptics.perform(AccelaHaptic.Select)
                lastSettled = settled
                nav.programmatic = false
                nav.suppressSettleHaptic = false
            }
    }

    fun notify(message: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    // A runner asked for a game it may not have just stays on its own screen: say why, with a way out.
    LaunchedEffect(controller) {
        controller.runners.asked.collect { asked ->
            scope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                val answer = snackbarHostState.showSnackbar(
                    message = askedNote(asked.game.name, asked.runner.name),
                    actionLabel = tr("See how", "Ver como"),
                    duration = SnackbarDuration.Long,
                )
                if (answer == SnackbarResult.ActionPerformed) controller.runners.guide(asked)
            }
        }
    }

    // ---- Shell-level pickers/permissions (used by Home, Hubcap, Cloudflare fallback, Biblioteca) ----
    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            controller.addZipFromUri(uri, JobSource.ZIP_PICKER) {
                haptics.perform(AccelaHaptic.Confirm)
                notify(tr("Zip added to queue", "Zip adicionado à fila"))
            }
            controller.closeCloudflareVerification()
            goTop("home")
        }
    }
    val launchZipPicker: () -> Unit = {
        runCatching { zipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*")) }
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        scope.launch { controller.refreshDevice() }
    }
    val openDestination: () -> Unit = {
        settingsSection = SettingsSectionId.DOWNLOADS
        goTop("settings")
    }
    val requestStorage: () -> Unit = { permissionLauncher.launch(StorageProbe.LEGACY_PERMISSIONS) }
    val requestNotifications: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (context.applicationInfo.targetSdkVersion >= Build.VERSION_CODES.TIRAMISU) {
                permissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
            } else {
                // targetSdk 28: requestPermissions é negado em silêncio; abre as configurações.
                openNotificationSettings(context)
            }
        }
    }
    val openAppSettings: () -> Unit = {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")),
            )
        }
        Unit
    }
    val openPalco: () -> Unit = { palco?.onPalcoButton() }
    // The real Hubcap site (the "hubcap" route is the Search tab).
    val openHubcapSite: () -> Boolean = { openLink(HUBCAP_SITE_URL) }

    // Refresh device-ish info when returning to the app (permissions, displays, recent zip).
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        scope.launch {
            controller.refreshDevice()
            controller.refreshRecentZip()
        }
        controller.runners.refresh()
        controller.ports.refresh()
        controller.protection.refresh()
        controller.appUpdate.onResumed()
    }
    // Opening the app is what starts the silent update check (every few hours at most).
    LifecycleEventEffect(Lifecycle.Event.ON_START) { controller.onForeground() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { controller.onBackground() }

    // ---- External launch intents: demo seed, received zip (VIEW/SEND), debug route ----
    LaunchedEffect(launch.nonce) {
        if (launch.demo != null) controller.applyDemo(launch.demo)
        if (launch.uris.isNotEmpty()) {
            launch.uris.forEach { uri ->
                controller.addZipFromUri(uri, JobSource.INTENT) { notify(tr("Zip received · added to queue", "Zip recebido · adicionado à fila")) }
            }
            controller.closeCloudflareVerification()
            goTop("home")
        }
        when (val route = launch.route) {
            null -> Unit
            "palco" -> openPalco()
            "companion" -> {
                palco?.setEnabled(true)
                palco?.openNow()
            }
            "depots" -> push("depots")
            UPDATES_ROUTE -> {
                controller.appUpdate.onNotificationOpened()
                secondaryStack.clear()
                pagerState.scrollToPage(TAB_ROUTES.indexOf("settings"))
                settingsSection = SettingsSectionId.UPDATES
            }
            in TAB_ROUTES -> {
                secondaryStack.clear()
                pagerState.scrollToPage(TAB_ROUTES.indexOf(route))
            }
            in ALL_ROUTES -> push(route)
            else -> Unit
        }
    }

    // ---- Back: console → secondary stack (with predictive progress) → back to Home tab ----------
    var backProgress by remember { mutableFloatStateOf(0f) }
    var backFromLeft by remember { mutableStateOf(true) }
    BackHandler(enabled = showGlobalConsole) { showGlobalConsole = false }
    PredictiveBackHandler(enabled = !showGlobalConsole && !momentOpen && secondaryStack.isNotEmpty() && secondaryRoute != "cloudflare") { progress ->
        try {
            progress.collect { event ->
                backProgress = event.progress
                backFromLeft = event.swipeEdge == BackEventCompat.EDGE_LEFT
            }
            haptics.perform(AccelaHaptic.DragSnap)
            back()
            delay(420)
            backProgress = 0f
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            androidx.compose.animation.core.animate(backProgress, 0f, animationSpec = spring(stiffness = 500f)) { v, _ -> backProgress = v }
            throw e
        }
    }
    // Runs in the shell's scope: closing the moment removes its back handler with whatever it still runs.
    suspend fun backFromMoment(progress: Flow<BackEventCompat>) {
        fun settle() = scope.launch {
            androidx.compose.animation.core.animate(backProgress, 0f, animationSpec = spring(stiffness = 500f)) { v, _ -> backProgress = v }
        }
        try {
            progress.collect { event ->
                backProgress = event.progress
                backFromLeft = event.swipeEdge == BackEventCompat.EDGE_LEFT
            }
            haptics.perform(AccelaHaptic.DragSnap)
            controller.appUpdate.close()
            settle()
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            settle()
            throw e
        }
    }
    BackHandler(enabled = !showGlobalConsole && !momentOpen && secondaryStack.isEmpty() && settledIndex != 0 && swipeLocks.count == 0) {
        goTop("home")
    }

    val homeActions = remember(controller) {
        HomeActions(onOpenHubcap = { goTop("hubcap") })
    }

    // ---- Dock / rail geometry, keyboard and content insets ---------------------------------------
    val phoneRail = singleScreen && landscape
    val imeVisible = WindowInsets.isImeVisible
    val dockVisible = secondaryRoute == null && !momentOpen && !imeVisible && dockHides.count == 0
    val navBottom = WindowInsets.navigationBarsIgnoringVisibility.asPaddingValues().calculateBottomPadding()
    val dockBottomTarget = if (!phoneRail && dockVisible) DockDimens.BarHeight + DockDimens.Margin * 2 + navBottom + 8.dp else navBottom
    val dockBottom = animateDpAsState(dockBottomTarget, animationSpec = if (reduced) snap() else spring(dampingRatio = 0.9f, stiffness = 420f), label = "dock-inset")
    // Both are read where they are measured: the spring never recomposes the shell or a page.
    val tabInsets = remember(dockBottom) { LivePadding { dockBottom.value } }
    val pushedInsets = remember(navBottom) { PaddingValues(bottom = navBottom) }
    val railStart = if (phoneRail) DockDimens.RailWidth + DockDimens.Margin * 2 else 0.dp
    val cutout = WindowInsets.displayCutout.asPaddingValues()
    val direction = LocalLayoutDirection.current
    val cutoutStart = if (singleScreen) cutout.calculateStartPadding(direction) else 0.dp
    val cutoutEnd = if (singleScreen) cutout.calculateEndPadding(direction) else 0.dp
    val sideInsets = remember(railStart, cutoutStart, cutoutEnd) {
        SideInsets(
            rail = PaddingValues(start = cutoutStart + railStart, end = cutoutEnd),
            cutout = PaddingValues(start = cutoutStart, end = cutoutEnd),
        )
    }
    val surfaceMode = DockSurfaceMode.resolve(Build.VERSION.SDK_INT, state.settings.reduceDynamicBlur)
    val hazeState = rememberHazeState()
    val swipeEnabled = TabSwipePolicy.enabled(
        secondaryRouteOpen = secondaryRoute != null,
        pageLocks = swipeLocks.count,
        imeVisible = imeVisible,
        dockScrubbing = nav.scrubbingState,
    )
    val dockPosition: () -> Float = {
        DockMath.position(pagerState.currentPage, pagerState.currentPageOffsetFraction, TAB_ROUTES.size)
    }
    val currentDest by remember {
        derivedStateOf { AppDestination.entries[DockMath.nearest(dockPosition(), TAB_ROUTES.size)] }
    }
    // Pager recedes (depth) while a secondary route is shown; predictive back reveals it again.
    val depthState = animateFloatAsState(
        targetValue = if (secondaryRoute != null || momentOpen) 1f - backProgress else 0f,
        animationSpec = if (reduced) snap() else spring(dampingRatio = 0.9f, stiffness = 380f),
        label = "pager-depth",
    )
    // A settled secondary screen or moment is opaque and covers the tabs completely (until back reveals them).
    val tabsCovered by remember {
        derivedStateOf { backProgress == 0f && (momentCovers || (secondaryStack.isNotEmpty() && depthState.value >= 1f)) }
    }

    // A new version or "What's new" opens by itself, out of the dock, once it interrupts nothing.
    val quiet by rememberUpdatedState(
        quietForMoment(
            screenPushed = secondaryRoute != null,
            detailOpen = swipeLocks.count > 0,
            sheetOpen = showGlobalConsole || state.runnerSheet != null,
            typing = imeVisible,
            downloading = state.downloading,
        ),
    )
    // QA launches (`--es accela_demo`, `--es accela_route`) stay on the screen they asked for.
    val qaLaunch = launch.demo != null || (launch.route != null && launch.route != UPDATES_ROUTE)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(state.updateWaiting, qaLaunch) {
        if (state.updateWaiting == null || qaLaunch) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            snapshotFlow { quiet && !pagerState.isScrollInProgress }.collectLatest { free ->
                if (!free) return@collectLatest
                delay(MOMENT_SETTLE_MS)
                tapOrigin = if (phoneRail) TransformOrigin(0f, 0.5f) else TransformOrigin(0.5f, 1f)
                haptics.perform(AccelaHaptic.Expand)
                controller.appUpdate.openWaiting()
            }
        }
    }
    val lainSecret: () -> Unit = { notify(tr("Let's all love Lain. · Enter the Wired", "Let's all love Lain. · Enter the Wired")) }

    @Composable
    fun TabPage(route: String) {
        when (route) {
            "home" -> HomePage(
                appState = controller.state,
                companion = palcoState,
                controller = controller,
                snackbarHostState = snackbarHostState,
                actions = homeActions,
                palcoActive = palcoSnap.palcoVisible,
            )
            "hubcap" -> HubcapScreen(
                state = controller.state.collectSlice(AppUiState::forSearch).value,
                controller = controller,
                snackbarHostState = snackbarHostState,
                onOpenSettings = { goTop("settings") },
                onOpenHubcapSite = openHubcapSite,
                onOpenCloudflare = {
                    // This check is for the search, not for an update that was left waiting.
                    controller.updates.awaitVerification(null)
                    controller.openCloudflareVerification()
                    push("cloudflare")
                },
                onGoHome = { goTop("home") },
                onSnackbar = { notify(it) },
                onOpenPalco = openPalco,
                onOpenStatus = { push("status") },
                // While something downloads the second screen is the download's: a game opens here.
                palcoActive = palcoSnap.palcoVisible && !state.downloading,
            )
            "library" -> LibraryRoute(
                destinationRoot = state.settings.destination,
                onPickZip = launchZipPicker,
                onSearchHubcap = { goTop("hubcap") },
                onOpenStatus = { push("status") },
                onOpenSettings = { goTop("settings") },
                onChooseFolder = openDestination,
                snackbarHostState = snackbarHostState,
                palcoActive = palcoSnap.palcoVisible,
                companionBusy = state.downloading,
                statusTone = state.statusTone,
                contentInsets = false,
                onGameDeleted = controller::onGameDeleted,
            )
            else -> SettingsScreen(
                state = controller.state.collectSlice(AppUiState::forSettings).value,
                controller = controller,
                snackbarHostState = snackbarHostState,
                onOpenCredits = { push("credits") },
                onOpenStatus = { push("status") },
                onOpenConsole = { showGlobalConsole = true },
                onOpenHubcapSite = { openHubcapSite() },
                onOpenLink = { openLink(it) },
                onOpenPalcoFullscreen = openPalco,
                onTestPalco = { palco?.openNow() },
                onRequestStorage = requestStorage,
                onRequestNotifications = requestNotifications,
                onOpenAppSettings = openAppSettings,
                onSnackbar = { notify(it) },
                onOpenOnboarding = onOpenOnboarding,
                palcoActive = palcoSnap.palcoVisible,
                palcoStatus = palcoSnap.shortStatus,
                openSection = settingsSection,
                modifier = Modifier.besideRail(),
                onSectionOpened = { settingsSection = null },
            )
        }
    }

    @Composable
    fun SecondaryPage(route: String) {
        when (route) {
            "status" -> StatusScreen(
                state = controller.state.collectSlice(AppUiState::forStatus).value,
                controller = controller,
                snackbarHostState = snackbarHostState,
                onBack = { back() },
                onOpenConsole = { showGlobalConsole = true },
                onOpenLibrary = { goTop("library") },
                onRequestStorage = requestStorage,
                onRequestNotifications = requestNotifications,
                onOpenOnboarding = onOpenOnboarding,
            )
            "credits" -> CreditsScreen(
                state = controller.state.collectSlice { AppUiState(versionName = it.versionName) }.value,
                onBack = { back() },
                onUnlockSonic = { controller.unlockSonic() },
                snackbarHostState = snackbarHostState,
            )
            "depots" -> DepotSelectionRoute(
                destinationRoot = state.settings.destination,
                destination = controller.state.collectSlice(AppUiState::destination).value,
                freeBytes = controller.state.collectSlice(AppUiState::storageFreeBytes).value,
                onConfirm = { result ->
                    val manifestFile = java.io.File(context.filesDir, "hubcap_manifests/accela_fetch_${result.appId}.zip").takeIf { it.exists() }
                    val zipPath = controller.backend.manifestFile(result.appId)?.absolutePath
                        ?: manifestFile?.absolutePath
                        ?: controller.state.value.recentZip?.takeIf { it.name == result.zipName }?.path
                        ?: result.zipName
                    controller.enqueueExternalJob(
                        fileName = result.zipName ?: "accela_fetch_${result.appId}.zip",
                        displayName = result.gameName,
                        appId = result.appId,
                        totalBytes = result.totalBytes,
                        depotsTotal = result.totalDepots,
                        zipPath = zipPath,
                        selectedDepotIds = result.selectedDepotIds,
                        destinationOverride = result.destinationPath,
                    ) {
                        goTop("home")
                        haptics.perform(AccelaHaptic.Confirm)
                        notify(tr("${result.gameName} added to queue", "${result.gameName} adicionado à fila") + " · ${com.tachibanalabs.accela.ui.state.EngineCopy.contentCount(result.selectedDepotIds.size)}")
                    }
                },
                onCancel = { back() },
                onOpenSettings = openDestination,
                onPickZip = launchZipPicker,
                snackbarHostState = snackbarHostState,
                contentInsets = false,
            )
            "cloudflare" -> CloudflareScreen(
                onClose = {
                    controller.updates.awaitVerification(null)
                    controller.closeCloudflareVerification()
                    back()
                },
                onVerified = {
                    controller.onCloudflareVerified()
                    back()
                    notify(tr("Verification complete · trying again", "Verificação concluída · tentando de novo"))
                },
                onPickZip = {
                    controller.updates.awaitVerification(null)
                    launchZipPicker()
                },
                onOpenBrowser = { openHubcapSite() },
            )
            else -> Spacer(Modifier.fillMaxSize())
        }
    }

    CompositionLocalProvider(
        LocalPalcoController provides palco,
        LocalTabSwipeLocks provides swipeLocks,
        LocalDockHideRequests provides dockHides,
        LocalTabReselect provides reselect,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                // Remember where the finger went down: pushed screens grow out of that point.
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val down = event.changes.firstOrNull { it.pressed && !it.previousPressed } ?: continue
                            // An open moment shrinks back to where it came from, not to its own buttons.
                            if (size.width > 0 && size.height > 0 && !momentOpenNow) {
                                tapOrigin = TransformOrigin(
                                    (down.position.x / size.width).coerceIn(0f, 1f),
                                    (down.position.y / size.height).coerceIn(0f, 1f),
                                )
                            }
                        }
                    }
                },
        ) {
            val veil = MaterialTheme.colorScheme.background
            // ---- Layer 1: the four tabs (frosted-blur source for the dock) ----
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val d = depthState.value
                        if (tabsCovered) {
                            // Nothing of it can be seen: don't draw a whole page under another one.
                            alpha = 0f
                        } else if (d > 0f) {
                            val s = 1f - 0.06f * d
                            scaleX = s
                            scaleY = s
                            alpha = 1f - 0.35f * d
                            transformOrigin = tapOrigin
                        }
                    }
                    // Under a moment there is nothing to read out either.
                    .then(if (momentOpen) Modifier.clearAndSetSemantics {} else Modifier)
                    // A keyboard only reaches the tab on screen, never its neighbours.
                    .then(
                        remember(tabFocus) { tabFocus.tabs { placeInFront() } },
                    )
                    .hazeSource(hazeState),
                beyondViewportPageCount = keptPages,
                userScrollEnabled = swipeEnabled,
                key = { TAB_ROUTES[it] },
                flingBehavior = PagerDefaults.flingBehavior(
                    state = pagerState,
                    snapAnimationSpec = if (reduced) tween(120) else spring(dampingRatio = 0.86f, stiffness = 380f),
                ),
            ) { page ->
                val route = TAB_ROUTES[page]
                val active = secondaryRoute == null && !momentOpen && settledIndex == page
                val visible = remember(page) {
                    derivedStateOf {
                        !tabsCovered && DockMath.pageDistance(page, pagerState.currentPage, pagerState.currentPageOffsetFraction) < 1f
                    }
                }
                CompositionLocalProvider(
                    LocalTabActive provides active,
                    LocalSurfaceVisible provides visible,
                    LocalDockInsets provides tabInsets,
                    LocalSideInsets provides sideInsets,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(releaseFocusWhenLeft(active))
                            .then(remember(tabFocus, page) { tabFocus.page(tabFocus.pages[page]) { visible.value } })
                            .graphicsLayer {
                                if (!reduced) {
                                    // M3E depth while swiping: neighbours shrink, round their corners and dim.
                                    val d = DockMath.pageDistance(page, pagerState.currentPage, pagerState.currentPageOffsetFraction)
                                    if (d > 0.001f) {
                                        val s = 1f - 0.07f * d
                                        scaleX = s
                                        scaleY = s
                                        shape = RoundedCornerShape(36.dp * d)
                                        clip = true
                                    }
                                }
                            }
                            // Dimmed by a veil over the page: fading the page itself would need a
                            // full-screen buffer per page, on every frame of the swipe.
                            .drawWithContent {
                                drawContent()
                                if (!reduced) {
                                    val d = DockMath.pageDistance(page, pagerState.currentPage, pagerState.currentPageOffsetFraction)
                                    if (d > 0.001f) drawRect(veil, alpha = 0.3f * d)
                                }
                            }
                            .background(MaterialTheme.colorScheme.background),
                    ) {
                        pageStateHolder.SaveableStateProvider(route) { TabPage(route) }
                    }
                }
            }

            // ---- Layer 2: pushed secondary screens, grown from the tap origin ----
            AnimatedContent(
                targetState = secondaryRoute,
                transitionSpec = {
                    val origin = tapOrigin
                    if (reduced) {
                        fadeIn(tween(90)) togetherWith fadeOut(tween(60))
                    } else if (targetState != null && (initialState == null || secondaryStack.size > 0 && secondaryStack.indexOf(initialState) < secondaryStack.indexOf(targetState))) {
                        (fadeIn(tween(180)) + scaleIn(initialScale = 0.86f, transformOrigin = origin, animationSpec = spring(dampingRatio = 0.82f, stiffness = 360f))) togetherWith
                            (fadeOut(tween(140)) + scaleOut(targetScale = 0.96f, animationSpec = tween(160)))
                    } else {
                        (fadeIn(tween(160)) + scaleIn(initialScale = 0.96f, animationSpec = tween(200))) togetherWith
                            (fadeOut(tween(160)) + scaleOut(targetScale = 0.88f, transformOrigin = origin, animationSpec = spring(dampingRatio = 0.9f, stiffness = 420f)))
                    }
                },
                contentKey = { it ?: "" },
                label = "accela-secondary",
                modifier = Modifier.fillMaxSize().then(remember(tabFocus) { tabFocus.front(tabFocus.pushed) }),
            ) { route ->
                if (route != null) {
                    CompositionLocalProvider(LocalTabActive provides true, LocalDockInsets provides pushedInsets) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    val p = backProgress
                                    if (p > 0f) {
                                        val s = 1f - 0.1f * p
                                        scaleX = s
                                        scaleY = s
                                        translationX = (if (backFromLeft) 1f else -1f) * 28.dp.toPx() * p
                                        shape = RoundedCornerShape(32.dp * p)
                                        clip = true
                                    }
                                }
                                .background(MaterialTheme.colorScheme.background)
                                .then(if (singleScreen) Modifier.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)) else Modifier),
                        ) {
                            SecondaryPage(route)
                        }
                    }
                } else {
                    Spacer(Modifier.fillMaxSize())
                }
            }

            // ---- Layer 3: the floating frosted dock (bottom) / rail (phone landscape) ----
            val dock: @Composable (Modifier, Boolean) -> Unit = { mod, vertical ->
                AccelaDock(
                    current = { currentDest },
                    position = dockPosition,
                    onSelect = { dest ->
                        nav.suppressSettleHaptic = true
                        animateToTab(TAB_ROUTES.indexOf(dest.route))
                    },
                    onReselect = { dest -> reselect.fire(dest.route) },
                    onScrubStart = {
                        nav.scrubId++
                        if (nav.heldPage == null) nav.heldPage = pagerState.settledPage
                        nav.scrubbing = true
                        nav.scrubbingState = true
                    },
                    onScrub = { pos ->
                        val (page, fraction) = DockMath.pagerTarget(pos, TAB_ROUTES.size)
                        // Non-suspending: no coroutine per drag event, no race between scrub frames.
                        pagerState.requestScrollToPage(page, fraction)
                    },
                    onScrubEnd = { target ->
                        nav.scrubbingState = false
                        val id = nav.scrubId
                        scope.launch {
                            try {
                                if (reduced) pagerState.scrollToPage(target) else pagerState.animateScrollToPage(target, animationSpec = spring(dampingRatio = 0.8f, stiffness = 420f))
                            } finally {
                                // Grabbed again before it arrived: that drag is the one that finishes this.
                                if (nav.scrubId == id) {
                                    nav.scrubbing = false
                                    nav.heldPage = null
                                }
                            }
                        }
                    },
                    queueCount = state.queueCount,
                    hazeState = hazeState,
                    surfaceMode = surfaceMode,
                    modifier = mod,
                    vertical = vertical,
                    itemFocus = remember(tabFocus, vertical) { tabFocus.dock(rail = vertical) { placeInFront() } },
                    showCompanion = state.stageDisplay != null,
                    companionActive = palcoSnap.palcoVisible,
                    onCompanionClick = openPalco,
                    onLainSecret = lainSecret,
                )
            }
            if (phoneRail) {
                AnimatedVisibility(
                    visible = dockVisible,
                    enter = slideInHorizontally(dockEnter(dockHides.late)) { -it } + fadeIn(dockEnter(dockHides.late)),
                    exit = slideOutHorizontally(tween(220)) { -it } + fadeOut(tween(180)),
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxHeight()
                        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Start))
                        .padding(start = DockDimens.Margin, top = DockDimens.Margin, bottom = DockDimens.Margin + navBottom),
                ) {
                    dock(Modifier.fillMaxHeight().width(DockDimens.RailWidth + if (state.stageDisplay != null) 0.dp else 0.dp), true)
                }
            } else {
                AnimatedVisibility(
                    visible = dockVisible,
                    enter = slideInVertically(dockEnter(dockHides.late)) { it } + fadeIn(dockEnter(dockHides.late)),
                    exit = slideOutVertically(tween(220)) { it } + fadeOut(tween(180)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = navBottom + DockDimens.Margin, start = 16.dp, end = 16.dp),
                ) {
                    val maxDock = if (state.stageDisplay != null) DockDimens.MaxWidth + DockDimens.CompanionSize + 10.dp else DockDimens.MaxWidth
                    dock(Modifier.widthIn(max = maxDock).fillMaxWidth(), false)
                }
            }

            // ---- Layer 4: ACCELA's own moments, grown out of the dock or of the row that opened them ----
            // An update that can be done now doesn't close: back leaves ACCELA instead.
            if (momentOpen && !state.updateStays) PredictiveBackHandler { progress -> backFromMoment(progress) }
            BackHandler(enabled = momentOpen && state.updateStays) {
                generateSequence(context) { (it as? android.content.ContextWrapper)?.baseContext }.firstNotNullOfOrNull { it as? android.app.Activity }?.moveTaskToBack(true)
            }
            UpdateMomentLayer(
                moment = state.updateMoment,
                from = { tapOrigin },
                controller = controller,
                gifEnabled = state.settings.gifEnabled,
                notify = { notify(it) },
                onCovered = { momentCovers = it },
                modifier = remember(tabFocus) { tabFocus.front(tabFocus.moment) }.graphicsLayer {
                    val p = backProgress
                    if (p > 0f) {
                        val s = 1f - 0.1f * p
                        scaleX = s
                        scaleY = s
                        translationX = (if (backFromLeft) 1f else -1f) * 28.dp.toPx() * p
                        shape = RoundedCornerShape(32.dp * p)
                        clip = true
                    }
                },
            )

            // ---- Layer 5: snackbars float above the dock (and above a moment's buttons) ----
            AccelaSnackbarHost(
                snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = railStart)
                    .padding(if (momentOpen) PaddingValues(bottom = navBottom + 92.dp) else if (secondaryRoute == null) tabInsets else pushedInsets)
                    .imePadding(),
            )
        }

        // Fullscreen Palco fallback on screen 1 (in-app Dialog, no Activity) — only when the user
        // asks for it via the header Palco button when there is no 2nd screen / it is disabled.
        PalcoOverlay(controller = palco)

        // These can be asked for on the second screen while a search is being typed here: the keyboard gives them the room.
        val asking = state.runnerSheet != null || state.portSheet != null || state.protectionWarning != null || state.dlcQuestion != null
        val typing = androidx.compose.ui.platform.LocalFocusManager.current
        LaunchedEffect(asking) { if (asking) typing.clearFocus() }

        // "Open in…" for any game, tapped on either screen.
        state.runnerSheet?.let { sheet ->
            RunnerSheet(sheet, controller.runners, state.runnerPort) { port ->
                controller.runners.dismiss()
                controller.ports.play(port.appId, port.version)
            }
        }

        // Download on a game with several Android versions, tapped on either screen.
        state.portSheet?.let { sheet ->
            PortSheet(sheet, onDismiss = controller.ports::closeSheet, onConfirm = { controller.ports.confirm(sheet.appId, it) })
        }

        // Any download of a protected PC game, tapped on either screen.
        state.protectionWarning?.let { warning ->
            ProtectionSheet(
                warning,
                onDismiss = { controller.protection.dismiss(warning.appId) },
                onDownload = { controller.protection.accept(warning.appId) },
            )
        }

        // Any download of a PC game with DLC, tapped on either screen.
        state.dlcQuestion?.let { question ->
            androidx.compose.runtime.key(question.appId) {
                DlcSheet(
                    question,
                    onDismiss = { controller.dlc.dismiss(question.appId) },
                    onConfirm = { left -> controller.dlc.answer(question.appId, left) },
                )
            }
        }

        if (showGlobalConsole) {
            val lines by controller.logs.collectAsStateWithLifecycle()
            ConsoleSheet(
                lines = lines,
                onDismiss = { showGlobalConsole = false },
                onCopyAll = {
                    com.tachibanalabs.accela.ui.components.copyText(context, controller.logsAsText(), "accela.log")
                    notify(tr("Console copied", "Console copiado"))
                },
                onShare = {
                    runCatching {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "ACCELA — console")
                            putExtra(Intent.EXTRA_TEXT, controller.logsAsText())
                        }
                        context.startActivity(Intent.createChooser(send, tr("Share console", "Compartilhar console")))
                    }
                },
                onClear = { controller.clearLogs() },
            )
        }
    }
}

/**
 * Home with its two live sources. As a hidden neighbour it keeps up with every real change (a job
 * starting, its phase, its result) but lets the ticks in between pass: the wave and the numbers of a
 * page nobody sees would otherwise be recomposed and redrawn during the whole download.
 */
@Composable
private fun HomePage(
    appState: StateFlow<AppUiState>,
    companion: StateFlow<PalcoUiState>,
    controller: AppController,
    snackbarHostState: SnackbarHostState,
    actions: HomeActions,
    palcoActive: Boolean,
) {
    val visible = surfaceVisible()
    val state by remember(appState, visible) {
        val home = appState.map(AppUiState::forHome)
        if (visible) home.distinctUntilChanged() else home.distinctUntilChanged(AppUiState::sameWhileHidden)
    }.collectAsStateWithLifecycle(initialValue = remember(appState) { appState.value.forHome() })
    val companionState by remember(companion, visible) {
        if (visible) companion else companion.distinctUntilChanged(PalcoUiState::sameWhileHidden)
    }.collectAsStateWithLifecycle(initialValue = remember(companion) { companion.value })
    HomeScreen(
        state = state,
        controller = controller,
        snackbarHostState = snackbarHostState,
        actions = actions,
        palcoActive = palcoActive,
        companionState = companionState,
    )
}

/** The screen is seen for a moment before something covers it by itself. */
private const val MOMENT_SETTLE_MS = 700L

/** Pause before each tab built ahead of time. */
private const val PAGE_WARMUP_MS = 1_200L

/** Non-snapshot flags for haptic bookkeeping (plain vars: they must not trigger recomposition). */
private class ShellNavFlags {
    var programmatic: Boolean = false
    var suppressSettleHaptic: Boolean = false
    var scrubbing: Boolean = false
    var scrubbingState: Boolean by mutableStateOf(false)

    /** Counts the drags along the dock, so one that was interrupted doesn't clean up after the next. */
    var scrubId: Int = 0

    /** The active tab while the dock is dragged (null = whatever the pager settled on). */
    var heldPage: Int? by mutableStateOf(null)
}

/** How the dock comes back. [late] = after the page that hid it has gone most of its way. */
private fun <T> dockEnter(late: Boolean): FiniteAnimationSpec<T> =
    if (late) tween(300, delayMillis = 190, easing = LinearOutSlowInEasing) else spring(dampingRatio = 0.85f, stiffness = 420f)
