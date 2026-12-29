package com.tachibanalabs.accela.ui.components

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure geometry/decision helpers for the floating dock + tab pager (JVM unit-tested).
 *
 * "Position" is a continuous tab coordinate: 0.0 = first tab, 1.0 = second, 2.4 = 40 % of the way
 * from the third to the fourth. The pager, the dock indicator and the dock drag all speak it.
 */
object DockMath {
    /** Pager → continuous position (page + offsetFraction), clamped to the tab range. */
    fun position(page: Int, offsetFraction: Float, count: Int): Float =
        (page + offsetFraction).coerceIn(0f, (count - 1).coerceAtLeast(0).toFloat())

    /** Tab under a finger at [offsetPx] along a dock of [lengthPx] with [count] equal slots. */
    fun indexAt(offsetPx: Float, lengthPx: Float, count: Int): Int {
        if (count <= 0 || lengthPx <= 0f) return 0
        val slot = lengthPx / count
        return floor(offsetPx / slot).toInt().coerceIn(0, count - 1)
    }

    /** Continuous position for a finger at [offsetPx] (slot centres map to whole numbers). */
    fun positionAt(offsetPx: Float, lengthPx: Float, count: Int): Float {
        if (count <= 1 || lengthPx <= 0f) return 0f
        val slot = lengthPx / count
        return (offsetPx / slot - 0.5f).coerceIn(0f, (count - 1).toFloat())
    }

    /** Nearest whole tab for a continuous position. */
    fun nearest(position: Float, count: Int): Int =
        position.roundToInt().coerceIn(0, (count - 1).coerceAtLeast(0))

    /** True when moving from [from] to [to] crossed a tab midpoint (→ one soft tick). */
    fun crossedTab(from: Float, to: Float, count: Int): Boolean = nearest(from, count) != nearest(to, count)

    /**
     * Pager split for `scrollToPage(page, fraction)`: Compose wants the fraction in
     * [-0.5, 0.5] relative to the nearest page.
     */
    fun pagerTarget(position: Float, count: Int): Pair<Int, Float> {
        val page = nearest(position, count)
        val fraction = (position - page).coerceIn(-0.5f, 0.5f)
        return page to fraction
    }

    /** 0 at a tab, 1 exactly between two tabs. Drives the pill's stretch while it travels. */
    fun travel(position: Float): Float {
        val f = position - floor(position)
        return sin(PI * f).toFloat().coerceIn(0f, 1f)
    }

    /** Indicator length multiplier: stretches up to [maxStretch] mid-travel (BitChord-like elasticity). */
    fun stretch(position: Float, maxStretch: Float = 0.22f): Float = 1f + maxStretch * travel(position)

    /** Indicator thickness multiplier: squashes slightly while stretched (volume-ish preservation). */
    fun squash(position: Float, maxSquash: Float = 0.1f): Float = 1f - maxSquash * travel(position)

    /** Emphasis (0..1) of tab [index] for a given indicator [position] — drives icon/label colour & scale. */
    fun emphasis(index: Int, position: Float): Float = (1f - abs(position - index)).coerceIn(0f, 1f)

    /**
     * How much of its selected look tab [index] shows with the pill at [position]: the change happens
     * around the halfway point, while the pill's edge crosses the icon.
     */
    fun lit(index: Int, position: Float): Float {
        val t = ((emphasis(index, position) - 0.25f) / 0.5f).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** Page transform for the tab pager: |distance| from the visible page in [0, 1]. */
    fun pageDistance(page: Int, currentPage: Int, offsetFraction: Float): Float =
        abs((currentPage - page) + offsetFraction).coerceIn(0f, 1f)
}

/** How the dock surface is drawn. */
enum class DockSurfaceMode {
    /** Live frosted blur of the content behind (Haze, RenderEffect — Android 12+). */
    FrostedBlur,

    /** Translucent tonal surface without live blur (Android ≤ 11 or "Reduce dynamic blur"). */
    TonalScrim,
    ;

    companion object {
        const val MIN_BLUR_SDK = 31

        fun resolve(sdkInt: Int, reduceDynamicBlur: Boolean): DockSurfaceMode =
            if (!reduceDynamicBlur && sdkInt >= MIN_BLUR_SDK) FrostedBlur else TonalScrim
    }
}

/**
 * Whether the top-level tab pager may be swiped by the user.
 * Locked while a secondary route, an in-page overlay (focus/detail), or the keyboard is up.
 */
object TabSwipePolicy {
    fun enabled(secondaryRouteOpen: Boolean, pageLocks: Int, imeVisible: Boolean, dockScrubbing: Boolean): Boolean =
        !secondaryRouteOpen && pageLocks == 0 && !imeVisible && !dockScrubbing
}
