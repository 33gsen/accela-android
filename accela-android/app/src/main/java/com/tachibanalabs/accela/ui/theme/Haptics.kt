package com.tachibanalabs.accela.ui.theme

import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat

/**
 * Semantic haptic events (ACCELA tactile language).
 *
 * Every control speaks one of these instead of raw vibration constants, so the whole app feels
 * consistent and soft: presses are a light "virtual key" click, selections a segment tick, drags
 * the lightest frequent tick. Nothing here ever plays a long or strong vibration.
 */
enum class AccelaHaptic {
    /** Ordinary button / card / row press (on click, never on scroll-touch). */
    Tap,

    /** Selecting a tab, chip, segment, swatch, or the dock settling on a destination. */
    Select,
    ToggleOn,
    ToggleOff,

    /** Positive completion: save, add to queue, copy, download started. */
    Confirm,

    /** Negative/destructive: delete, cancel job, invalid input. */
    Reject,
    LongPress,

    /** Finger picks up the dock pill / starts a drag gesture. */
    DragStart,

    /** Crossing a tab boundary while dragging/swiping (very light). */
    DragTick,

    /** Gesture passed its commit threshold (edge back, dismiss). */
    DragSnap,

    /** Opening/expanding a surface (sheet, section, focus). */
    Expand,

    /** Pager/lightbox page change. */
    PageTick,
}

/** Pure mapping to AndroidX constants (JVM-testable; constants are compile-time ints). */
object AccelaHapticMapping {
    fun constantFor(event: AccelaHaptic): Int = when (event) {
        AccelaHaptic.Tap -> HapticFeedbackConstantsCompat.VIRTUAL_KEY
        AccelaHaptic.Select -> HapticFeedbackConstantsCompat.SEGMENT_TICK
        AccelaHaptic.ToggleOn -> HapticFeedbackConstantsCompat.TOGGLE_ON
        AccelaHaptic.ToggleOff -> HapticFeedbackConstantsCompat.TOGGLE_OFF
        AccelaHaptic.Confirm -> HapticFeedbackConstantsCompat.CONFIRM
        AccelaHaptic.Reject -> HapticFeedbackConstantsCompat.REJECT
        AccelaHaptic.LongPress -> HapticFeedbackConstantsCompat.LONG_PRESS
        AccelaHaptic.DragStart -> HapticFeedbackConstantsCompat.DRAG_START
        AccelaHaptic.DragTick -> HapticFeedbackConstantsCompat.SEGMENT_FREQUENT_TICK
        AccelaHaptic.DragSnap -> HapticFeedbackConstantsCompat.GESTURE_THRESHOLD_ACTIVATE
        AccelaHaptic.Expand -> HapticFeedbackConstantsCompat.CONTEXT_CLICK
        AccelaHaptic.PageTick -> HapticFeedbackConstantsCompat.CLOCK_TICK
    }

    fun toggle(on: Boolean): AccelaHaptic = if (on) AccelaHaptic.ToggleOn else AccelaHaptic.ToggleOff

    /** Compose [HapticFeedbackType] → ACCELA event (used to route stock M3 components). */
    fun fromCompose(type: HapticFeedbackType): AccelaHaptic? = when (type) {
        HapticFeedbackType.LongPress -> AccelaHaptic.LongPress
        HapticFeedbackType.TextHandleMove -> AccelaHaptic.DragTick
        HapticFeedbackType.Confirm -> AccelaHaptic.Confirm
        HapticFeedbackType.Reject -> AccelaHaptic.Reject
        HapticFeedbackType.ToggleOn -> AccelaHaptic.ToggleOn
        HapticFeedbackType.ToggleOff -> AccelaHaptic.ToggleOff
        HapticFeedbackType.SegmentTick -> AccelaHaptic.Select
        HapticFeedbackType.SegmentFrequentTick -> AccelaHaptic.DragTick
        HapticFeedbackType.VirtualKey -> AccelaHaptic.Tap
        HapticFeedbackType.ContextClick -> AccelaHaptic.Expand
        HapticFeedbackType.GestureThresholdActivate -> AccelaHaptic.DragSnap
        HapticFeedbackType.KeyboardTap -> AccelaHaptic.Tap
        else -> null
    }
}

/**
 * Anti double-buzz gate: the same event within [windowMs] is swallowed (e.g. a wrapper and a
 * stock component both reacting to one press), and drag ticks are rate-limited so a fast fling
 * across the dock never turns into a buzz. Pure logic, unit tested.
 */
class HapticGate(
    private val windowMs: Long = 45L,
    private val tickWindowMs: Long = 28L,
) {
    private var lastEvent: AccelaHaptic? = null
    private var lastAt: Long = Long.MIN_VALUE / 2

    fun allow(event: AccelaHaptic, nowMs: Long): Boolean {
        val window = if (event == AccelaHaptic.DragTick || event == AccelaHaptic.PageTick) tickWindowMs else windowMs
        val duplicate = event == lastEvent && nowMs - lastAt < window
        if (duplicate) return false
        lastEvent = event
        lastAt = nowMs
        return true
    }
}

/** App-wide haptics engine. `enabled = false` (Settings → Haptics) → never buzzes. */
@Stable
class AccelaHaptics internal constructor(
    private val view: View?,
    val enabled: Boolean,
) {
    private val gate = HapticGate()

    fun perform(event: AccelaHaptic) {
        if (!enabled) return
        val v = view ?: return
        if (!gate.allow(event, android.os.SystemClock.uptimeMillis())) return
        // Respects the system "touch feedback" setting (no FLAG_IGNORE_GLOBAL_SETTING) and
        // falls back to the nearest supported constant on older APIs (Compat).
        runCatching { ViewCompat.performHapticFeedback(v, AccelaHapticMapping.constantFor(event)) }
    }

    fun tap() = perform(AccelaHaptic.Tap)
    fun select() = perform(AccelaHaptic.Select)
    fun toggle(on: Boolean) = perform(AccelaHapticMapping.toggle(on))
    fun confirm() = perform(AccelaHaptic.Confirm)
    fun reject() = perform(AccelaHaptic.Reject)

    companion object {
        /** No-op instance (previews, Presentation windows without a host view). */
        val None = AccelaHaptics(view = null, enabled = false)
    }
}

val LocalAccelaHaptics = staticCompositionLocalOf { AccelaHaptics.None }

/** Convenience accessor: `val haptics = rememberHaptics()`. */
@Composable
fun rememberHaptics(): AccelaHaptics = LocalAccelaHaptics.current

/**
 * Installs the ACCELA haptics engine and reroutes Compose's [LocalHapticFeedback] through it, so
 * stock Material 3 components (switch, slider, long-press text, etc.) obey the same user switch
 * and the same soft vocabulary.
 */
@Composable
fun ProvideAccelaHaptics(enabled: Boolean, content: @Composable () -> Unit) {
    val view = LocalView.current
    val haptics = remember(view, enabled) { AccelaHaptics(view, enabled) }
    val fallback = LocalHapticFeedback.current
    val composeBridge = remember(haptics, fallback) {
        object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                if (!haptics.enabled) return
                val event = AccelaHapticMapping.fromCompose(hapticFeedbackType)
                if (event != null) haptics.perform(event) else fallback.performHapticFeedback(hapticFeedbackType)
            }
        }
    }
    CompositionLocalProvider(
        LocalAccelaHaptics provides haptics,
        LocalHapticFeedback provides composeBridge,
        content = content,
    )
}
