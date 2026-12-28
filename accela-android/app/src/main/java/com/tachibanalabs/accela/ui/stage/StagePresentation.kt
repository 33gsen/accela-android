package com.tachibanalabs.accela.ui.stage

import android.app.Presentation
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.util.Log
import android.view.Display
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.tachibanalabs.accela.R
import com.tachibanalabs.accela.ui.state.collectSlice
import com.tachibanalabs.accela.ui.theme.AccelaTheme
import com.tachibanalabs.accela.ui.theme.AccentPreset
import com.tachibanalabs.accela.ui.theme.ThemeMode
import kotlinx.coroutines.flow.StateFlow

/**
 * Second-screen host implemented as an Android [Presentation]: a Dialog window of type
 * `TYPE_PRESENTATION` attached to the given display (on the AYN Thor: `mDisplayId=4`, "Screen-2",
 * 1080×1240, `FLAG_PRESENTATION`).
 *
 * This is the **only** host for the Palco ACCELA (see `docs/PRODUCT_SPEC.md §9` and
 * `docs/INCIDENT_2026-12-16.md`): no Activity is ever launched on display 4.
 *
 * The window is full-bleed black (system bars hidden) and renders [CompanionScreen] with the shared
 * ACCELA theme. Compose needs lifecycle/saved-state/view-model owners on the Dialog's window;
 * [StageLifecycleOwner] provides them and is wired into the [ComposeView] with the `ViewTree*`
 * setters, the same way an Activity would. `PalcoUiState` is collected from the controller's
 * `StateFlow` so the window reflects the app in real time (and re-renders on display rotation:
 * portrait 1080×1240 ↔ landscape 1240×1080 through `LocalConfiguration`).
 */
class StagePresentation(
    hostActivity: android.app.Activity,
    display: Display,
    private val state: StateFlow<PalcoUiState>,
) : Presentation(hostActivity, display, R.style.Theme_Accela_Stage) {

    private val stageOwner = StageLifecycleOwner()
    private var ownerClosed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        stageOwner.restore(savedInstanceState)

        val dialogWindow = window
        if (dialogWindow == null) {
            Log.e(StageDisplays.TAG, "Presentation sem window — fechando")
            runCatching { dismiss() }
            return
        }
        // Full-bleed black window, edge-to-edge, system bars hidden (swipe brings them back).
        // Every window tweak is defensive: a Presentation failure must never take the app down.
        runCatching {
            dialogWindow.setBackgroundDrawable(ColorDrawable(AndroidColor.BLACK))
            dialogWindow.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
            WindowCompat.setDecorFitsSystemWindows(dialogWindow, false)
            WindowInsetsControllerCompat(dialogWindow, dialogWindow.decorView).apply {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            }
            // Controlled exclusively by the app/controller (no touch-outside, no back-dismiss):
            // the Palco is a status window, not a modal. Closing happens via the Host.
            setCanceledOnTouchOutside(false)
            setCancelable(false)
        }.onFailure { t ->
            Log.w(StageDisplays.TAG, "Ajustes da janela do Presentation falharam (seguindo)", t)
        }

        val info = StageDisplays.describe(display)
        val composeView = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setViewTreeLifecycleOwner(stageOwner)
            setViewTreeViewModelStoreOwner(stageOwner)
            setViewTreeSavedStateRegistryOwner(stageOwner)
            setContent {
                // The theme only follows its own fields: a download tick stays inside the scene.
                val look by state.collectSlice { StageLook(it.themeMode, it.accent, it.pureBlack, it.hapticsEnabled) }
                AccelaTheme(
                    mode = look.mode,
                    accent = look.accent,
                    pureBlack = look.pureBlack,
                    brandTypography = false,
                    hapticsEnabled = look.haptics,
                ) {
                    val scene by state.collectAsStateWithLifecycle()
                    CompanionScreen(
                        state = scene,
                        hostLabel = "Presentation",
                    )
                }
            }
        }
        setContentView(composeView)
        Log.i(
            StageDisplays.TAG,
            "Presentation onCreate: display ${info.displayId} (${info.name}) ${info.widthPx}×${info.heightPx} flags=${info.flagsText}",
        )
    }

    override fun onStart() {
        super.onStart()
        stageOwner.resume()
        Log.i(StageDisplays.TAG, "Presentation onStart: display ${display.displayId}")
    }

    override fun onStop() {
        stageOwner.pause()
        super.onStop()
        Log.i(StageDisplays.TAG, "Presentation onStop: display ${display.displayId}")
    }

    override fun dismiss() {
        try {
            super.dismiss()
        } catch (t: Throwable) {
            // Dismissing a window whose display vanished can throw; never propagate to the app.
            Log.w(StageDisplays.TAG, "dismiss do Presentation lançou (ignorado)", t)
        } finally {
            closeOwnerOnce()
            Log.i(StageDisplays.TAG, "Presentation dismissed: display ${display.displayId}")
        }
    }

    private fun closeOwnerOnce() {
        if (ownerClosed) return
        ownerClosed = true
        runCatching { stageOwner.destroy() }
            .onFailure { t -> Log.w(StageDisplays.TAG, "destroy do lifecycle owner do Palco falhou", t) }
    }
}

private data class StageLook(val mode: ThemeMode, val accent: AccentPreset, val pureBlack: Boolean, val haptics: Boolean)

/**
 * Minimal LifecycleOwner + SavedStateRegistryOwner + ViewModelStoreOwner for a Dialog-hosted
 * ComposeView. Mirrors what ComponentActivity/ComponentDialog would provide.
 *
 * All transitions are idempotent and never throw: the Presentation is an optional window, and a
 * bookkeeping error must not become an app crash. State changes are always posted on the main
 * thread (the Presentation lifecycle callbacks already run there).
 */
private class StageLifecycleOwner :
    LifecycleOwner,
    SavedStateRegistryOwner,
    ViewModelStoreOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()
    private var restored = false

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry
    override val viewModelStore: ViewModelStore get() = store

    fun restore(savedInstanceState: Bundle?) {
        if (restored) return
        restored = true
        runCatching {
            savedStateController.performAttach()
            savedStateController.performRestore(savedInstanceState)
            if (lifecycleRegistry.currentState != Lifecycle.State.CREATED) {
                lifecycleRegistry.currentState = Lifecycle.State.CREATED
            }
        }
    }

    fun resume() {
        if (lifecycleRegistry.currentState == Lifecycle.State.DESTROYED) return
        runCatching {
            if (lifecycleRegistry.currentState != Lifecycle.State.RESUMED) {
                lifecycleRegistry.currentState = Lifecycle.State.RESUMED
            }
        }
    }

    fun pause() {
        val current = lifecycleRegistry.currentState
        if (current == Lifecycle.State.DESTROYED || current == Lifecycle.State.INITIALIZED) return
        runCatching {
            if (current.isAtLeast(Lifecycle.State.CREATED)) {
                lifecycleRegistry.currentState = Lifecycle.State.CREATED
            }
        }
    }

    fun destroy() {
        if (lifecycleRegistry.currentState == Lifecycle.State.DESTROYED) return
        runCatching {
            lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        }
        runCatching { store.clear() }
    }
}
