package com.tachibanalabs.accela.ui.stage

import android.content.Context
import android.hardware.display.DisplayManager
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import android.view.Surface
import kotlin.math.roundToInt

/**
 * Snapshot of one display, sized in the display's current rotation, for diagnostics and for
 * choosing where the ACCELA stage ("Palco") goes.
 */
data class StageDisplayInfo(
    val displayId: Int,
    val name: String,
    val widthPx: Int,
    val heightPx: Int,
    val widthDp: Int,
    val heightDp: Int,
    val densityDpi: Int,
    val rotation: Int,
    val state: Int,
    val flags: Int,
    val isDefault: Boolean,
    val isPresentation: Boolean,
    val isPrivate: Boolean,
) {
    val isStageCandidate: Boolean get() = !isDefault && isPresentation && !isPrivate

    val flagsText: String
        get() = buildList {
            if (flags and Display.FLAG_PRESENTATION != 0) add("PRESENTATION")
            if (flags and Display.FLAG_PRIVATE != 0) add("PRIVATE")
            if (flags and Display.FLAG_SECURE != 0) add("SECURE")
            if (flags and Display.FLAG_SUPPORTS_PROTECTED_BUFFERS != 0) add("PROTECTED_BUFFERS")
            if (flags and Display.FLAG_ROUND != 0) add("ROUND")
        }.joinToString(" | ").ifEmpty { "none" }

    val stateText: String
        get() = when (state) {
            Display.STATE_ON -> "ON"
            Display.STATE_OFF -> "OFF"
            Display.STATE_DOZE -> "DOZE"
            Display.STATE_DOZE_SUSPEND -> "DOZE_SUSPEND"
            Display.STATE_VR -> "VR"
            Display.STATE_ON_SUSPEND -> "ON_SUSPEND"
            else -> "UNKNOWN($state)"
        }

    val rotationText: String
        get() = when (rotation) {
            Surface.ROTATION_0 -> "0°"
            Surface.ROTATION_90 -> "90°"
            Surface.ROTATION_180 -> "180°"
            Surface.ROTATION_270 -> "270°"
            else -> "$rotation"
        }

    /** "display 4 · Screen-2 · 1080×1240 px (468×538 dp) · 0° · ON" */
    fun summary(): String = "display $displayId · $name · ${widthPx}×${heightPx} px (${widthDp}×${heightDp} dp) · $rotationText · $stateText"

    fun shortTitle(): String = if (isDefault) "Tela principal" else "Tela 2 · $name"
}

/**
 * Display discovery for the AYN Thor dual-screen setup.
 *
 * The Thor exposes the secondary panel as `mDisplayId=4` ("Screen-2", 1080×1240, `FLAG_PRESENTATION`)
 * once it is powered on. `DISPLAY_CATEGORY_PRESENTATION` returns it; we also scan all displays so
 * diagnostics show the full picture and the stage still works if a future firmware changes flags.
 */
object StageDisplays {
    const val TAG = "ACCELA_DISPLAY"

    fun describe(display: Display): StageDisplayInfo {
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        display.getRealMetrics(metrics)
        val dpi = if (metrics.densityDpi > 0) metrics.densityDpi else 160
        val widthPx = metrics.widthPixels
        val heightPx = metrics.heightPixels
        return StageDisplayInfo(
            displayId = display.displayId,
            name = display.name.orEmpty().ifBlank { "display-${display.displayId}" },
            widthPx = widthPx,
            heightPx = heightPx,
            widthDp = (widthPx * 160f / dpi).roundToInt(),
            heightDp = (heightPx * 160f / dpi).roundToInt(),
            densityDpi = dpi,
            rotation = display.rotation,
            state = display.state,
            flags = display.flags,
            isDefault = display.displayId == Display.DEFAULT_DISPLAY,
            isPresentation = display.flags and Display.FLAG_PRESENTATION != 0,
            isPrivate = display.flags and Display.FLAG_PRIVATE != 0,
        )
    }

    /** Every display the system reports, default display first. */
    fun all(context: Context): List<StageDisplayInfo> {
        val manager = context.getSystemService(DisplayManager::class.java) ?: return emptyList()
        return manager.displays
            .map { describe(it) }
            .sortedWith(compareBy({ !it.isDefault }, { it.displayId }))
    }

    /**
     * Displays that can host the stage: the default display is excluded. Prefers the system's
     * `DISPLAY_CATEGORY_PRESENTATION` list and falls back to any non-default public display that
     * carries FLAG_PRESENTATION, so a firmware quirk in the category filter does not hide Screen-2.
     */
    fun presentationCandidates(context: Context): List<StageDisplayInfo> {
        val manager = context.getSystemService(DisplayManager::class.java) ?: return emptyList()
        val categoryIds = manager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
            .map { it.displayId }
            .toSet()
        val all = all(context)
        return all
            .filter { it.isStageCandidate && (it.displayId in categoryIds || it.isPresentation) }
            .sortedWith(compareBy({ it.displayId !in categoryIds }, { it.displayId }))
    }

    /** Logs the full display table with tag [TAG]; read with `adb logcat -s ACCELA_DISPLAY`. */
    fun log(context: Context, reason: String) {
        val all = all(context)
        val candidates = presentationCandidates(context)
        Log.i(TAG, "=== display scan ($reason) ===")
        all.forEach { info ->
            Log.i(
                TAG,
                "${info.summary()} flags=${info.flagsText} default=${info.isDefault} presentation=${info.isPresentation}",
            )
        }
        Log.i(
            TAG,
            "presentation candidates: " +
                candidates.joinToString(", ") { "display ${it.displayId} (${it.name})" }.ifEmpty { "<none>" },
        )
        Log.i(TAG, "stage target: ${candidates.firstOrNull()?.let { "display ${it.displayId} (${it.name})" } ?: "<none>"}")
    }
}
