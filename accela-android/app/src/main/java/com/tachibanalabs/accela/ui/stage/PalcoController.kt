package com.tachibanalabs.accela.ui.stage

import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.theme.AccelaTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Public snapshot of the Palco host, for the shell (Home header chip, Ajustes → Palco, Status):
 * whether the Thor second screen is present, whether the user opted in, whether the Palco is
 * actually showing there (or as the fullscreen overlay on screen 1) and the last error, if any.
 */
data class PalcoHostSnapshot(
    val secondScreenAvailable: Boolean = false,
    val secondScreenEnabled: Boolean = false,
    val activeOnSecondScreen: Boolean = false,
    val overlayVisible: Boolean = false,
    val displayId: Int? = null,
    val displayName: String? = null,
    val widthPx: Int = 0,
    val heightPx: Int = 0,
    val lastError: String? = null,
    val status: String = tr("Companion closed", "Companion fechado"),
) {
    /** True when the Palco window is live on display 4. */
    val showingOnSecondScreen: Boolean get() = activeOnSecondScreen

    /** True when the Palco is visible anywhere (second screen or fullscreen overlay). */
    val palcoVisible: Boolean get() = activeOnSecondScreen || overlayVisible

    /** "Companion active on screen 2" / "Companion full screen" / "Companion off" — ready for the Home chip. */
    val shortStatus: String
        get() = when {
            activeOnSecondScreen -> tr("Companion active on screen 2", "Companion ativo na tela 2")
            overlayVisible -> tr("Companion full screen", "Companion em tela cheia")
            !secondScreenAvailable -> tr("No second screen", "Sem segunda tela")
            !secondScreenEnabled -> tr("Second screen off", "Segunda tela desligada")
            else -> tr("Companion waiting", "Companion aguardando")
        }
}

/**
 * Controller for the **Palco ACCELA** on the second screen.
 *
 * The shell creates one controller ([rememberPalcoController]) and:
 *  - feeds the shared `StateFlow<PalcoUiState>` via [PalcoHostEffect] (or [bindState]);
 *  - passes the user preference `secondScreenEnabled` (default **OFF**, opt-in) to [setEnabled];
 *  - calls [openNow]/[onPalcoButton] for the manual "Abrir Palco" action, and [toggleOverlay]/
 *    [showOverlay]/[hideOverlay] for the fullscreen fallback on screen 1;
 *  - renders `PalcoOverlay(controller)` so the fullscreen fallback can be shown without any extra
 *    Activity.
 *
 * Safety contract (docs/PRODUCT_SPEC.md §9, docs/INCIDENT_2026-12-16.md):
 *  - **Presentation only**: the Palco lives in a `Presentation` on display 4; no `StageActivity`
 *    and no `setLaunchDisplayId` are ever used;
 *  - **opt-in**: nothing opens automatically until [setEnabled] is true (the user toggled it in
 *    Ajustes) or [openNow]/[onPalcoButton] is called explicitly;
 *  - **idempotent**: [onHostStart]/[refresh] only ever open a single window for the current
 *    candidate display; a window that is already showing is left alone;
 *  - **no loops**: display events are debounced (350 ms); a failed show blocks auto-open for that
 *    display until the user acts or the display is re-added; a system-dismissed window is not
 *    re-opened automatically;
 *  - **lifecycle**: [onHostStop] closes the window (the CocoonShell secondary home gets screen 2
 *    back); [onHostDestroy]/[release] releases everything; a missing/removed display never throws.
 */
class PalcoController(private val activity: ComponentActivity) {

    private val host = StageHost(activity)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())
    private val displayManager: DisplayManager? = activity.getSystemService(DisplayManager::class.java)

    private val _state = MutableStateFlow(PalcoUiState())
    /** The state rendered by the Palco window. */
    val state: StateFlow<PalcoUiState> = _state.asStateFlow()

    private val _snapshot = MutableStateFlow(PalcoHostSnapshot())
    /** Host status for the shell (header chip, settings, diagnostics). */
    val snapshot: StateFlow<PalcoHostSnapshot> = _snapshot.asStateFlow()

    private val _overlayVisible = MutableStateFlow(false)
    /** Fullscreen fallback on screen 1 (safe Compose overlay, never an Activity). */
    val overlayVisible: StateFlow<Boolean> = _overlayVisible.asStateFlow()

    private var stateJob: Job? = null
    private var started = false
    private var enabled = false
    private var listenerRegistered = false
    private var released = false
    private var rescanRunnable: Runnable? = null
    private var lastCandidateId: Int? = null
    private var blockedDisplayId: Int? = null
    private var suppressAutoOpen = false

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {
            Log.i(StageDisplays.TAG, "Palco: display adicionado ($displayId)")
            scheduleRescan("added:$displayId")
        }

        override fun onDisplayRemoved(displayId: Int) {
            Log.i(StageDisplays.TAG, "Palco: display removido ($displayId)")
            if (displayId == lastCandidateId || displayId == host.presentationDisplayId) {
                lastCandidateId = null
                blockedDisplayId = null
                suppressAutoOpen = false
                closePalcoQuietly()
                publishSnapshot("Tela 2 desconectada")
            }
            scheduleRescan("removed:$displayId")
        }

        override fun onDisplayChanged(displayId: Int) {
            // Rotation / power state changes only refresh metrics. We never show/dismiss here:
            // open/close decisions go through the debounced rescan, so display event bursts
            // cannot become a show/dismiss loop.
            val candidate = currentCandidate()
            val openId = host.presentationDisplayId
            if (openId != null && displayId == openId && candidate == null) {
                // Our display turned off or lost its Presentation flag: close once, no reopen
                // until it comes back ON (and the debounced rescan sees it).
                closePalcoQuietly()
                publishSnapshot(tr("Second screen unavailable", "Segunda tela indisponível"))
            } else if (openId == null && displayId == candidate?.displayId) {
                scheduleRescan("changed_on:$displayId")
            } else if (displayId == lastCandidateId) {
                publishSnapshot()
            }
        }
    }

    init {
        host.setOnUnexpectedDismiss { displayId ->
            // The system dismissed the window (not us): do not fight it. Auto-open stays
            // suppressed until the user acts / the host restarts / the display is re-added.
            Log.i(StageDisplays.TAG, "Palco: Presentation fechado pelo sistema (display $displayId)")
            suppressAutoOpen = true
            blockedDisplayId = displayId
            handler.post { publishSnapshot(tr("Companion closed", "Companion fechado")) }
        }
    }

    // ---------------------------------------------------------------------------------------
    // State
    // ---------------------------------------------------------------------------------------

    /** Feeds the shared state into the Palco. Safe to call repeatedly with the same flow. */
    fun bindState(flow: StateFlow<PalcoUiState>) {
        stateJob?.cancel()
        host.bindState(_state)
        stateJob = scope.launch {
            flow.collect { incoming -> _state.value = incoming }
        }
    }

    /** Direct state update (previews, demo timeline, tests). */
    fun setState(value: PalcoUiState) {
        _state.value = value
    }

    val currentState: PalcoUiState get() = _state.value

    // ---------------------------------------------------------------------------------------
    // Preference / host lifecycle
    // ---------------------------------------------------------------------------------------

    /**
     * "Usar a 2ª tela (Palco)" preference. Default is **false** (opt-in): when it flips to true
     * and a second screen is present, the Palco opens once; when it flips to false, it closes.
     */
    fun setEnabled(enabled: Boolean) {
        if (released) return
        if (this.enabled == enabled) {
            publishSnapshot()
            return
        }
        this.enabled = enabled
        if (enabled) {
            blockedDisplayId = null
            suppressAutoOpen = false
            if (started) {
                refreshDisplays(reason = "enabled", autoOpen = true)
            } else {
                publishSnapshot()
            }
        } else {
            closePalcoQuietly()
            publishSnapshot()
        }
    }

    val isEnabled: Boolean get() = enabled

    /** Called from the host lifecycle's ON_START: registers the display listener and evaluates the Palco. */
    fun onHostStart() {
        if (released || started) return
        started = true
        suppressAutoOpen = false
        blockedDisplayId = null
        registerDisplayListener()
        refreshDisplays(reason = "host_start", autoOpen = enabled)
    }

    /** Called from ON_STOP: closes the Palco so the CocoonShell gets screen 2 back (no reopen). */
    fun onHostStop() {
        if (!started) return
        started = false
        cancelScheduledRescan()
        unregisterDisplayListener()
        closePalcoQuietly()
        publishSnapshot(tr("Companion closed", "Companion fechado"))
    }

    /** Called from ON_DESTROY: stop + release. Idempotent. */
    fun onHostDestroy() {
        onHostStop()
        release()
    }

    /** Releases listeners, scopes and the window. Safe to call more than once. */
    fun release() {
        if (released) return
        released = true
        cancelScheduledRescan()
        unregisterDisplayListener()
        stateJob?.cancel()
        stateJob = null
        runCatching { host.closeAll() }
        runCatching { scope.cancel() }
    }

    /** Manual refresh (e.g. Ajustes → "Procurar telas" or returning to foreground). */
    fun refresh() {
        if (released) return
        blockedDisplayId = null
        suppressAutoOpen = false
        refreshDisplays(reason = "manual_refresh", autoOpen = started && enabled)
    }

    // ---------------------------------------------------------------------------------------
    // Manual actions
    // ---------------------------------------------------------------------------------------

    /** Manual "Abrir Palco": Presentation on screen 2 when available, fullscreen overlay otherwise. */
    fun openNow() {
        if (released) return
        suppressAutoOpen = false
        blockedDisplayId = null
        val candidate = currentCandidate()
        if (candidate != null) {
            hideOverlayInternal()
            val ok = openOn(candidate, reason = "manual")
            if (!ok) {
                // Presentation failed: show the safe in-app overlay + warning instead of retrying
                // or launching another window on display 4.
                showOverlayInternal()
            }
        } else {
            showOverlayInternal()
        }
        publishSnapshot()
    }

    /** Closes the Palco wherever it is showing (second screen and/or overlay). */
    fun closeNow() {
        if (released) return
        closePalcoQuietly()
        hideOverlayInternal()
        publishSnapshot(tr("Companion closed", "Companion fechado"))
    }

    /** Home header button behaviour: close if visible, otherwise open (2nd screen or overlay). */
    fun onPalcoButton() {
        if (released) return
        when {
            _overlayVisible.value -> hideOverlay()
            host.isPresentationShowing -> closeNow()
            else -> openNow()
        }
    }

    fun showOverlay() {
        if (released) return
        showOverlayInternal()
        publishSnapshot()
    }

    fun hideOverlay() {
        hideOverlayInternal()
        publishSnapshot()
    }

    fun toggleOverlay() {
        if (_overlayVisible.value) hideOverlay() else showOverlay()
    }

    // ---------------------------------------------------------------------------------------
    // Internals: display discovery + debounced open/close
    // ---------------------------------------------------------------------------------------

    private fun registerDisplayListener() {
        if (listenerRegistered) return
        runCatching { displayManager?.registerDisplayListener(displayListener, handler) }
            .onSuccess { listenerRegistered = true }
            .onFailure { Log.w(StageDisplays.TAG, "Não foi possível registrar DisplayListener", it) }
    }

    private fun unregisterDisplayListener() {
        if (!listenerRegistered) return
        runCatching { displayManager?.unregisterDisplayListener(displayListener) }
        listenerRegistered = false
    }

    private fun currentCandidate(): StageDisplayInfo? {
        if (released) return null
        val candidates = runCatching { StageDisplays.presentationCandidates(activity) }.getOrDefault(emptyList())
        return candidates.firstOrNull { it.state == Display.STATE_ON }
    }

    /**
     * Debounced display rescan. Display events arrive in bursts (power, rotation, hotplug); we
     * coalesce them into a single decision 350 ms later.
     */
    private fun scheduleRescan(reason: String) {
        if (released || !started) return
        cancelScheduledRescan()
        val runnable = Runnable {
            rescanRunnable = null
            refreshDisplays(reason = reason, autoOpen = started && enabled)
        }
        rescanRunnable = runnable
        handler.postDelayed(runnable, RESCAN_DEBOUNCE_MS)
    }

    private fun cancelScheduledRescan() {
        rescanRunnable?.let { handler.removeCallbacks(it) }
        rescanRunnable = null
    }

    /**
     * The single decision point: look at the display set once, open/close at most one window.
     * Never called from `onDisplayChanged` directly (always debounced or lifecycle/manual).
     */
    private fun refreshDisplays(reason: String, autoOpen: Boolean) {
        if (released) return
        val candidate = currentCandidate()
        val previousId = lastCandidateId
        lastCandidateId = candidate?.displayId
        if (candidate == null) {
            if (host.isPresentationShowing) closePalcoQuietly()
            if (previousId != null) publishSnapshot("Tela 2 desconectada")
            else publishSnapshot()
            return
        }
        val openId = host.presentationDisplayId
        if (host.isPresentationShowing && openId != null && openId != candidate.displayId) {
            // The host display changed: close the stale window first, then open on the new one.
            closePalcoQuietly()
        }
        if (autoOpen && enabled && !suppressAutoOpen && blockedDisplayId != candidate.displayId) {
            if (!(host.isPresentationShowing && host.presentationDisplayId == candidate.displayId)) {
                openOn(candidate, reason = reason, fromAuto = true)
            }
        }
        publishSnapshot()
    }

    /** Opens the Presentation on [candidate]. Returns false on failure (records lastError). */
    private fun openOn(candidate: StageDisplayInfo, reason: String, fromAuto: Boolean = false): Boolean {
        if (released) return false
        if (host.isPresentationShowing && host.presentationDisplayId == candidate.displayId) {
            publishSnapshot()
            return true
        }
        if (host.isPresentationShowing) closePalcoQuietly()
        Log.i(StageDisplays.TAG, "Palco: abrindo Presentation no display ${candidate.displayId} ($reason)")
        val ok = host.openPresentation(candidate.displayId)
        if (ok) {
            blockedDisplayId = null
            suppressAutoOpen = false
        } else {
            // One failed attempt blocks automatic retries for this display. The user can still
            // retry manually (openNow) or by re-toggling the preference; a re-added display clears it.
            blockedDisplayId = candidate.displayId
            suppressAutoOpen = true
            if (!fromAuto) {
                Log.w(StageDisplays.TAG, "Palco: falha ao abrir Presentation (${host.lastError})")
            }
        }
        publishSnapshot()
        return ok
    }

    /** Closes the Presentation without triggering the "unexpected dismiss" path. */
    private fun closePalcoQuietly() {
        if (!host.isPresentationShowing && host.presentationDisplayId == null) return
        runCatching { host.closePresentation() }
            .onFailure { Log.w(StageDisplays.TAG, "Falha ao fechar o Palco (ignorado)", it) }
    }

    private fun showOverlayInternal() {
        _overlayVisible.value = true
    }

    private fun hideOverlayInternal() {
        _overlayVisible.value = false
    }

    private fun publishSnapshot(statusOverride: String? = null) {
        if (released) return
        val candidate = currentCandidate()
        val openId = host.presentationDisplayId
        val showing = host.isPresentationShowing
        val displayId = openId ?: candidate?.displayId
        val info = when {
            displayId == null -> null
            candidate?.displayId == displayId -> candidate
            else -> runCatching { StageDisplays.all(activity).firstOrNull { it.displayId == displayId } }.getOrNull()
        }
        _snapshot.value = PalcoHostSnapshot(
            secondScreenAvailable = candidate != null,
            secondScreenEnabled = enabled,
            activeOnSecondScreen = showing,
            overlayVisible = _overlayVisible.value,
            displayId = displayId,
            displayName = info?.name ?: if (displayId == null) null else "Screen-${displayId}",
            widthPx = info?.widthPx ?: 0,
            heightPx = info?.heightPx ?: 0,
            lastError = host.lastError,
            status = statusOverride ?: host.status,
        )
    }

    companion object {
        /** Debounce for display hotplug/power events (never react to each event individually). */
        const val RESCAN_DEBOUNCE_MS = 350L
    }
}

// =============================================================================================
// Compose integration (for the shell in `ui/AccelaApp.kt`)
// =============================================================================================

/**
 * CompositionLocal for the app's single [PalcoController], so any screen (Home header, Biblioteca)
 * can trigger the Palco button without threading callbacks through every route. The shell
 * provides it once:
 * ```kotlin
 * val palco = rememberPalcoController()
 * CompositionLocalProvider(LocalPalcoController provides palco) { AppContent() }
 * ```
 */
val LocalPalcoController = staticCompositionLocalOf<PalcoController?> { null }

/**
 * Remembers a [PalcoController] bound to the current `ComponentActivity` (the app's single
 * Activity). Returns null outside an Activity (e.g. Compose previews).
 */
@Composable
fun rememberPalcoController(): PalcoController? {
    val context = LocalContext.current
    val activity = context as? ComponentActivity
    return remember(activity) { activity?.let { PalcoController(it) } }
}

/**
 * Wires a [PalcoController] into the Compose lifecycle and feeds it the shared state.
 *
 * Usage in the shell (inside `AccelaTheme`):
 * ```kotlin
 * val palco = rememberPalcoController()
 * val palcoState = rememberPalcoState(appController.state)   // AppUiState → PalcoUiState
 * PalcoHostEffect(palco, palcoState, enabled = appState.settings.secondScreenEnabled)
 * PalcoOverlay(palco)                                        // fullscreen fallback on screen 1
 * ```
 *
 * - `ON_START` → [PalcoController.onHostStart] (register display listener, open only if enabled);
 * - `ON_STOP` → [PalcoController.onHostStop] (close the Presentation so CocoonShell gets screen 2);
 * - `ON_DESTROY` → [PalcoController.onHostDestroy];
 * - `enabled` mirrors the "Usar a 2ª tela (Palco)" preference (default OFF / opt-in).
 */
@Composable
fun PalcoHostEffect(
    controller: PalcoController?,
    state: StateFlow<PalcoUiState>,
    enabled: Boolean = false,
) {
    if (controller == null) return
    val lifecycleOwner = LocalLifecycleOwner.current

    // Bind the state flow (re-binds only if the shell swaps the flow).
    LaunchedEffect(controller, state) {
        controller.bindState(state)
    }
    // Preference changes: opt-in opens once; turning it off closes the Palco.
    LaunchedEffect(controller, enabled) {
        controller.setEnabled(enabled)
    }
    DisposableEffect(controller, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> controller.onHostStart()
                Lifecycle.Event.ON_STOP -> controller.onHostStop()
                Lifecycle.Event.ON_DESTROY -> controller.onHostDestroy()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            controller.onHostStart()
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            controller.onHostStop()
        }
    }
}

/**
 * Fullscreen fallback on screen 1: renders the same [CompanionScreen] in a full-screen, edge-to-edge
 * [Dialog] whenever [PalcoController.overlayVisible] is true. Purely in-app Compose — no Activity
 * is launched and the secondary display is never touched.
 *
 * Add it once at the top of the shell (sibling of the main content):
 * ```kotlin
 * PalcoOverlay(palco)
 * ```
 */
@Composable
fun PalcoOverlay(
    controller: PalcoController?,
    modifier: Modifier = Modifier,
) {
    if (controller == null) return
    val visible by controller.overlayVisible.collectAsStateWithLifecycle()
    val state by controller.state.collectAsStateWithLifecycle()
    if (!visible) return

    Dialog(
        onDismissRequest = { controller.hideOverlay() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        AccelaTheme(
            mode = state.themeMode,
            accent = state.accent,
            pureBlack = state.pureBlack,
            brandTypography = false,
            hapticsEnabled = state.hapticsEnabled,
        ) {
            Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
                CompanionScreen(
                    state = state,
                    onClose = { controller.hideOverlay() },
                    modifier = Modifier.fillMaxSize(),
                    hostLabel = "Fullscreen",
                )
            }
        }
    }
}

@Composable
@Suppress("unused")
private fun MissingPalcoHost() {
    Text(text = "Palco indisponível")
}
