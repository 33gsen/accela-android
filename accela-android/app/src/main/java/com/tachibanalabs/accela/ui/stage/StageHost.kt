package com.tachibanalabs.accela.ui.stage

import android.hardware.display.DisplayManager
import android.util.Log
import android.view.Display
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Owns the **Palco ACCELA** window on the second screen of the AYN Thor (display 4, "Screen-2").
 *
 * Safety rules (see `docs/PRODUCT_SPEC.md §9` and `docs/INCIDENT_2026-12-16.md`):
 *  - the Palco is hosted **only** by a `Presentation` ([StagePresentation]) on the secondary
 *    display; no Activity is ever launched on display 4 (`setLaunchDisplayId` was removed);
 *  - opening is idempotent: calling [openPresentation] for an already-open display is a no-op;
 *    there is a single show / single dismiss, never a show/dismiss loop;
 *  - failures are caught and reported through [lastError]/[status]; the caller decides whether to
 *    show a warning. Nothing is retried automatically here;
 *  - the default display can never be used as a Presentation target.
 *
 * [PalcoController] drives this class (display discovery, opt-in preference, lifecycle, debounce).
 * The legacy `openStageActivity` entry point is kept as an inert, documented no-op so old callers
 * still compile while the fallback is disabled.
 */
class StageHost(private val activity: ComponentActivity) {

    /** Human-readable state for diagnostics (Status screen / logs). */
    var status: String by mutableStateOf("Palco fechado")
        private set

    var lastError: String? by mutableStateOf(null)
        private set

    /** Display currently hosting the Palco, or null when closed. */
    var presentationDisplayId: Int? by mutableStateOf(null)
        private set

    /** Whether a Presentation window is currently shown. */
    val isPresentationShowing: Boolean
        get() = presentation?.isShowing == true

    private var presentation: StagePresentation? = null
    private var showing = false
    private var stateFlow: StateFlow<PalcoUiState> = MutableStateFlow(PalcoUiState())
    private var onUnexpectedDismiss: ((displayId: Int) -> Unit)? = null

    /** Feeds the state rendered by the Palco window (the controller's `StateFlow`). */
    fun bindState(flow: StateFlow<PalcoUiState>) {
        stateFlow = flow
    }

    /** Notified when the window is dismissed by the system (display removed / power off), not by us. */
    fun setOnUnexpectedDismiss(listener: ((displayId: Int) -> Unit)?) {
        onUnexpectedDismiss = listener
    }

    /**
     * Shows the Palco as a [StagePresentation] on [displayId]. Idempotent for the same display.
     *
     * Returns true when the Palco is (already) showing on that display. On any failure returns
     * false and records [lastError]; the caller must not loop-retry.
     */
    fun openPresentation(displayId: Int): Boolean {
        if (displayId == Display.DEFAULT_DISPLAY) {
            return fail("O Palco não pode cobrir a tela principal (display 0)")
        }
        val existing = presentation
        if (existing != null && existing.isShowing && existing.display?.displayId == displayId) {
            return true
        }
        if (showing) return false // re-entrancy guard: one show at a time
        if (activity.isFinishing || activity.isDestroyed) {
            return fail("Activity não está ativa")
        }
        val display = activity.getSystemService(DisplayManager::class.java)?.getDisplay(displayId)
        if (display == null) {
            return fail("Display $displayId não encontrado")
        }
        if (display.state != Display.STATE_ON) {
            return fail("Display $displayId está desligado")
        }
        if (display.flags and Display.FLAG_PRESENTATION == 0) {
            return fail("Display $displayId não aceita Presentation (sem FLAG_PRESENTATION)")
        }
        // A window for another display (or a stale one) must be gone before showing the new one.
        if (existing != null) closePresentation()

        showing = true
        return try {
            val stage = StagePresentation(activity, display, stateFlow)
            stage.setOnDismissListener {
                if (presentation === stage) {
                    presentation = null
                    presentationDisplayId = null
                    status = "Palco fechado (display $displayId)"
                    lastError = null
                    Log.i(StageDisplays.TAG, status)
                    onUnexpectedDismiss?.invoke(displayId)
                }
            }
            stage.show()
            presentation = stage
            presentationDisplayId = displayId
            lastError = null
            status = "Palco aberto no display $displayId (${display.name}) via Presentation"
            Log.i(StageDisplays.TAG, status)
            true
        } catch (t: Throwable) {
            presentation = null
            presentationDisplayId = null
            val detail = "${t.javaClass.simpleName}: ${t.message ?: "sem detalhe"}"
            lastError = detail
            status = "Falha no Presentation: $detail"
            Log.e(StageDisplays.TAG, "Falha ao abrir Presentation no display $displayId", t)
            false
        } finally {
            showing = false
        }
    }

    /** Closes the Presentation (if any). Never notifies [onUnexpectedDismiss]. */
    fun closePresentation() {
        val stage = presentation ?: return
        presentation = null
        presentationDisplayId = null
        try {
            stage.setOnDismissListener(null)
            stage.dismiss()
        } catch (t: Throwable) {
            Log.w(StageDisplays.TAG, "dismiss do Presentation falhou (ignorado)", t)
        }
        status = "Palco fechado"
    }

    /** Closes the Palco; safe to call when the host Activity is going away. */
    fun closeAll() {
        closePresentation()
    }

    private fun fail(reason: String): Boolean {
        lastError = reason
        status = "Palco: $reason"
        Log.w(StageDisplays.TAG, status)
        return false
    }
}
