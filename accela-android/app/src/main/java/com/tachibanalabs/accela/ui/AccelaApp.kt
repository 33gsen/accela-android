@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.tachibanalabs.accela.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import com.tachibanalabs.accela.ui.components.DockDimens
import com.tachibanalabs.accela.ui.components.DockMath
import com.tachibanalabs.accela.ui.components.DockSurfaceMode
import com.tachibanalabs.accela.ui.components.LocalDockInsets
import com.tachibanalabs.accela.ui.components.LocalTabActive
import com.tachibanalabs.accela.ui.components.LocalTabReselect
import com.tachibanalabs.accela.ui.components.LocalTabSwipeLocks
import com.tachibanalabs.accela.ui.components.LocalDockHideRequests
import com.tachibanalabs.accela.ui.components.TabReselectSignal
import com.tachibanalabs.accela.ui.components.TabSwipeLocks
import com.tachibanalabs.accela.ui.components.TabSwipePolicy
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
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
import com.tachibanalabs.accela.ui.library.LibraryRoute
import com.tachibanalabs.accela.ui.onboarding.FirstRunSetup
import com.tachibanalabs.accela.ui.onboarding.isOnboardingDone
import com.tachibanalabs.accela.ui.onboarding.markOnboardingDone
import com.tachibanalabs.accela.ui.onboarding.openNotificationSettings
import com.tachibanalabs.accela.service.UPDATES_ROUTE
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
import com.tachibanalabs.accela.util.StorageProbe
import kotlinx.coroutines.flow.MutableStateFlow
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
    val state by controller.state.collectAsStateWithLifecycle()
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
    val singleScreen = if (state.displays.isEmpty()) initialSingleScreen else state.stageDisplay == null

    CompositionLocalProvider(LocalSingleScreen provides singleScreen) {
    AccelaTheme(mode = mode, accent = accent, pureBlack = state.settings.pureBlack, hapticsEnabled = state.settings.hapticsEnabled) {
        if (!onboardingDone || onboardingReopen) {
            FirstRunSetup(
                state = state,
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
    state: AppUiState,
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
    val palcoUi by palcoState.collectAsStateWithLifecycle()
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
    val nav = remember { ShellNavFlags() }
    var tapOrigin by remember { mutableStateOf(TransformOrigin.Center) }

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
    val settledTab = TAB_ROUTES[pagerState.settledPage.coerceIn(0, TAB_ROUTES.lastIndex)]
    val currentRoute = secondaryRoute ?: settledTab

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
            val result = controller.state.value.hubcap.results.firstOrNull { it.appId == focus.appId }
            if (result != null) {
                // The Companion's CTA morphs from `manifestFetch` (progress → Retry); the main
                // screen confirms with a haptic + snackbar.
                controller.downloadFromHubcap(result) { ok ->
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
        PalcoActions.onOpenGame = { focus -> controller.runners.open(focus.gameName, focus.path, focus.appId) }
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
            controller.addZipFromUri(uri, JobSource.ZIP_PICKER)
            controller.closeCloudflareVerification()
            goTop("home")
            haptics.perform(AccelaHaptic.Confirm)
            notify(tr("Zip added to queue", "Zip adicionado à fila"))
        }
    }
    val launchZipPicker: () -> Unit = {
        runCatching { zipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*")) }
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        scope.launch { controller.refreshDevice() }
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

    // Refresh device-ish info when returning to the app (permissions, displays, recent zip).
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        scope.launch {
            controller.refreshDevice()
            controller.refreshRecentZip()
        }
        controller.runners.refresh()
        controller.appUpdate.onResumed()
    }
    // Opening the app is what starts the silent update check (at most once a day).
    LifecycleEventEffect(Lifecycle.Event.ON_START) { controller.appUpdate.onForeground() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { controller.appUpdate.onBackground() }

    // ---- External launch intents: demo seed, received zip (VIEW/SEND), debug route ----
    LaunchedEffect(launch.nonce) {
        if (launch.demo != null) controller.applyDemo(launch.demo)
        if (launch.uris.isNotEmpty()) {
            launch.uris.forEach { controller.addZipFromUri(it, JobSource.INTENT) }
            controller.closeCloudflareVerification()
            goTop("home")
            notify(tr("Zip received · added to queue", "Zip recebido · adicionado à fila"))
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
    PredictiveBackHandler(enabled = !showGlobalConsole && secondaryStack.isNotEmpty() && secondaryRoute != "cloudflare") { progress ->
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
    BackHandler(enabled = !showGlobalConsole && secondaryStack.isEmpty() && pagerState.settledPage != 0 && swipeLocks.count == 0) {
        goTop("home")
    }

    val homeActions = remember(controller) {
        HomeActions(
            onOpenHubcap = { goTop("hubcap") },
            onOpenLibrary = { goTop("library") },
            onOpenStatus = { push("status") },
            onOpenPalco = { palco?.onPalcoButton() },
            onOpenSettings = { goTop("settings") },
            onSnackbar = { msg ->
                scope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(msg)
                }
            },
        )
    }

    // ---- Dock / rail geometry, keyboard and content insets ---------------------------------------
    val phoneRail = singleScreen && landscape
    val imeVisible = WindowInsets.isImeVisible
    val dockVisible = secondaryRoute == null && !imeVisible && dockHides.count == 0
    val navBottom = WindowInsets.navigationBarsIgnoringVisibility.asPaddingValues().calculateBottomPadding()
    val dockBottomTarget = if (!phoneRail && dockVisible) DockDimens.BarHeight + DockDimens.Margin * 2 + navBottom + 8.dp else navBottom
    val dockBottomAnimated by animateDpAsState(dockBottomTarget, animationSpec = if (reduced) snap() else spring(dampingRatio = 0.9f, stiffness = 420f), label = "dock-inset")
    // A settling spring can briefly undershoot below 0dp when the keyboard/dock hides; negative
    // padding would crash Compose ("Padding must be non-negative").
    val dockBottom = dockBottomAnimated.coerceAtLeast(0.dp)
    val railStart = if (phoneRail) DockDimens.RailWidth + DockDimens.Margin * 2 else 0.dp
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
    val depth by animateFloatAsState(
        targetValue = if (secondaryRoute != null) 1f - backProgress else 0f,
        animationSpec = if (reduced) snap() else spring(dampingRatio = 0.9f, stiffness = 380f),
        label = "pager-depth",
    )
    val lainSecret: () -> Unit = { notify(tr("Let's all love Lain. · Enter the Wired", "Let's all love Lain. · Enter the Wired")) }

    @Composable
    fun TabPage(route: String) {
        when (route) {
            "home" -> HomeScreen(
                state = state,
                controller = controller,
                snackbarHostState = snackbarHostState,
                actions = homeActions,
                palcoHint = palcoSnap.shortStatus,
                palcoActive = palcoSnap.palcoVisible,
                companionState = palcoUi,
            )
            "hubcap" -> HubcapScreen(
                state = state,
                controller = controller,
                snackbarHostState = snackbarHostState,
                onOpenSettings = { goTop("settings") },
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
                palcoActive = palcoSnap.palcoVisible,
            )
            "library" -> LibraryRoute(
                destinationRoot = state.settings.destination,
                onPickZip = launchZipPicker,
                onSearchHubcap = { goTop("hubcap") },
                onOpenPalco = if (state.stageDisplay != null) openPalco else null,
                onOpenStatus = { push("status") },
                onOpenSettings = { goTop("settings") },
                snackbarHostState = snackbarHostState,
                palcoActive = palcoSnap.palcoVisible,
                statusTone = state.statusTone,
                contentInsets = false,
                onLibraryChanged = controller::onLibraryChanged,
            )
            else -> SettingsScreen(
                state = state,
                controller = controller,
                snackbarHostState = snackbarHostState,
                onOpenCredits = { push("credits") },
                onOpenStatus = { push("status") },
                onOpenConsole = { showGlobalConsole = true },
                onOpenHubcap = { goTop("hubcap") },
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
                onSectionOpened = { settingsSection = null },
            )
        }
    }

    @Composable
    fun SecondaryPage(route: String) {
        when (route) {
            "status" -> StatusScreen(
                state = state,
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
                state = state,
                onBack = { back() },
                onUnlockSonic = { controller.unlockSonic() },
                snackbarHostState = snackbarHostState,
            )
            "depots" -> DepotSelectionRoute(
                destinationRoot = state.settings.destination,
                freeBytes = state.storageFreeBytes,
                onConfirm = { result ->
                    val manifestFile = java.io.File(context.filesDir, "hubcap_manifests/accela_fetch_${result.appId}.zip").takeIf { it.exists() }
                    val zipPath = controller.backend.manifestFile(result.appId)?.absolutePath
                        ?: manifestFile?.absolutePath
                        ?: state.recentZip?.takeIf { it.name == result.zipName }?.path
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
                    )
                    goTop("home")
                    haptics.perform(AccelaHaptic.Confirm)
                    notify(tr("${result.gameName} added to queue", "${result.gameName} adicionado à fila") + " · ${com.tachibanalabs.accela.ui.state.EngineCopy.contentCount(result.selectedDepotIds.size)}")
                },
                onCancel = { back() },
                onOpenSettings = { goTop("settings") },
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
                onOpenBrowser = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://hubcapmanifest.com"))) }
                    Unit
                },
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
                            if (size.width > 0 && size.height > 0) {
                                tapOrigin = TransformOrigin(
                                    (down.position.x / size.width).coerceIn(0f, 1f),
                                    (down.position.y / size.height).coerceIn(0f, 1f),
                                )
                            }
                        }
                    }
                },
        ) {
            // ---- Layer 1: the four tabs (frosted-blur source for the dock) ----
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val d = depth
                        if (d > 0f) {
                            val s = 1f - 0.06f * d
                            scaleX = s
                            scaleY = s
                            alpha = 1f - 0.35f * d
                            transformOrigin = tapOrigin
                        }
                    }
                    .hazeSource(hazeState),
                beyondViewportPageCount = 1,
                userScrollEnabled = swipeEnabled,
                key = { TAB_ROUTES[it] },
                flingBehavior = PagerDefaults.flingBehavior(
                    state = pagerState,
                    snapAnimationSpec = if (reduced) tween(120) else spring(dampingRatio = 0.86f, stiffness = 380f),
                ),
            ) { page ->
                val route = TAB_ROUTES[page]
                val active = secondaryRoute == null && pagerState.settledPage == page
                CompositionLocalProvider(
                    LocalTabActive provides active,
                    LocalDockInsets provides PaddingValues(bottom = dockBottom),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                if (!reduced) {
                                    // M3E depth while swiping: neighbours shrink, round their corners and dim.
                                    val d = DockMath.pageDistance(page, pagerState.currentPage, pagerState.currentPageOffsetFraction)
                                    if (d > 0.001f) {
                                        val s = 1f - 0.07f * d
                                        scaleX = s
                                        scaleY = s
                                        alpha = 1f - 0.3f * d
                                        shape = RoundedCornerShape(36.dp * d)
                                        clip = true
                                    }
                                }
                            }
                            .background(MaterialTheme.colorScheme.background)
                            .padding(start = railStart)
                            .then(
                                if (singleScreen) {
                                    Modifier.windowInsetsPadding(WindowInsets.displayCutout.only(if (phoneRail) WindowInsetsSides.End else WindowInsetsSides.Horizontal))
                                } else {
                                    Modifier
                                },
                            ),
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
                modifier = Modifier.fillMaxSize(),
            ) { route ->
                if (route != null) {
                    CompositionLocalProvider(LocalTabActive provides true, LocalDockInsets provides PaddingValues(bottom = navBottom)) {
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
                    current = currentDest,
                    position = dockPosition,
                    onSelect = { dest ->
                        nav.suppressSettleHaptic = true
                        animateToTab(TAB_ROUTES.indexOf(dest.route))
                    },
                    onReselect = { dest -> reselect.fire(dest.route) },
                    onScrubStart = {
                        nav.scrubbing = true
                        nav.scrubbingState = true
                    },
                    onScrub = { pos ->
                        val (page, fraction) = DockMath.pagerTarget(pos, TAB_ROUTES.size)
                        // Non-suspending: no coroutine per drag event, no race between scrub frames.
                        pagerState.requestScrollToPage(page, fraction)
                    },
                    onScrubEnd = { target ->
                        nav.suppressSettleHaptic = true
                        nav.scrubbingState = false
                        scope.launch {
                            if (reduced) pagerState.scrollToPage(target) else pagerState.animateScrollToPage(target, animationSpec = spring(dampingRatio = 0.8f, stiffness = 420f))
                            nav.scrubbing = false
                        }
                    },
                    queueCount = state.queueCount,
                    hazeState = hazeState,
                    surfaceMode = surfaceMode,
                    modifier = mod,
                    vertical = vertical,
                    showCompanion = state.stageDisplay != null,
                    companionActive = palcoSnap.palcoVisible,
                    onCompanionClick = openPalco,
                    onLainSecret = lainSecret,
                )
            }
            if (phoneRail) {
                AnimatedVisibility(
                    visible = dockVisible,
                    enter = slideInHorizontally(spring(dampingRatio = 0.85f, stiffness = 420f)) { -it } + fadeIn(),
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
                    enter = slideInVertically(spring(dampingRatio = 0.85f, stiffness = 420f)) { it } + fadeIn(),
                    exit = slideOutVertically(tween(220)) { it } + fadeOut(tween(180)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = navBottom + DockDimens.Margin, start = 16.dp, end = 16.dp),
                ) {
                    val maxDock = if (state.stageDisplay != null) DockDimens.MaxWidth + DockDimens.CompanionSize + 10.dp else DockDimens.MaxWidth
                    dock(Modifier.widthIn(max = maxDock).fillMaxWidth(), false)
                }
            }

            // ---- Layer 4: snackbars float above the dock ----
            AccelaSnackbarHost(
                snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = railStart)
                    .padding(bottom = if (secondaryRoute == null) dockBottom else navBottom)
                    .imePadding(),
            )
        }

        // Fullscreen Palco fallback on screen 1 (in-app Dialog, no Activity) — only when the user
        // asks for it via the header Palco button when there is no 2nd screen / it is disabled.
        PalcoOverlay(controller = palco)

        // "Open in…" for any game, tapped on either screen.
        state.runners.sheet?.let { RunnerSheet(it, controller.runners) }

        if (showGlobalConsole) {
            ConsoleSheet(
                lines = state.logs,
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
                        context.startActivity(Intent.createChooser(send, "Compartilhar console"))
                    }
                },
                onClear = { controller.clearLogs() },
            )
        }
    }
}

/** Non-snapshot flags for haptic bookkeeping (plain vars: they must not trigger recomposition). */
private class ShellNavFlags {
    var programmatic: Boolean = false
    var suppressSettleHaptic: Boolean = false
    var scrubbing: Boolean = false
    var scrubbingState: Boolean by mutableStateOf(false)
}
