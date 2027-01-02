package com.tachibanalabs.accela.ui.theme

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext

/**
 * ACCELA motion tokens (DESIGN_SPEC §5). Built on Material 3 Expressive's MotionScheme for the
 * built-in components; custom choreography (hero shrink, stepper, console, route changes) uses
 * these springs so everything shares the same weight.
 */
object AccelaMotion {
    /**
     * A 0..1 spring stops when it is this close to the end. Compose's own default is 0.01, which on a
     * full-screen morph is a visible jump of several dp on the last frame.
     */
    const val SETTLE = 0.0005f

    /**
     * Layout morphs and container transforms. No bounce on purpose: their geometry can't go past the
     * end, so an overshoot would hit it at full speed and stop dead.
     */
    val settle = spring(dampingRatio = 1f, stiffness = 340f, visibilityThreshold = SETTLE)
    val settleBack = spring(dampingRatio = 1f, stiffness = 460f, visibilityThreshold = SETTLE)

    /** [settle] for the longest way there is: from a game's card to its page. */
    val voyage = spring(dampingRatio = 1f, stiffness = 105f, visibilityThreshold = SETTLE)

    /** The same way back. It knows where it is going, so it takes less. */
    val voyageBack = spring(dampingRatio = 1f, stiffness = 190f, visibilityThreshold = SETTLE)

    /** Spatial: position/size, hero shrink, panel entry. */
    val spatial = spring<Float>(dampingRatio = 0.82f, stiffness = 380f, visibilityThreshold = 0.001f)

    /** Gentle progress: never "jump" on each chunk. */
    val progress = spring<Float>(dampingRatio = 0.9f, stiffness = 120f, visibilityThreshold = 0.001f)

    /** Snappy list reorder / chip morph. */
    val list = spring<Float>(dampingRatio = 0.85f, stiffness = 500f, visibilityThreshold = 0.001f)

    /** Success pop (Sunny/check). */
    val pop = spring<Float>(dampingRatio = 0.55f, stiffness = 300f, visibilityThreshold = 0.001f)

    /** Press feedback: quick, slightly bouncy squeeze (Metrolist-like "real button" feel). */
    const val PRESS_DAMPING = 0.6f
    const val PRESS_STIFFNESS = 500f
    val press = spring<Float>(dampingRatio = PRESS_DAMPING, stiffness = PRESS_STIFFNESS, visibilityThreshold = 0.001f)

    /** Dock pill travel: lively but settles without wobble. */
    val pill = spring<Float>(dampingRatio = 0.74f, stiffness = 380f, visibilityThreshold = 0.001f)

    /** Whole-layout morphs (search activation, job workspace, filter mode). */
    fun <T> morph() = spring<T>(dampingRatio = 0.86f, stiffness = 320f)

    /** [morph] for a surface that only scales a little: ends on the exact size. */
    val morphScale = spring<Float>(dampingRatio = 0.86f, stiffness = 320f, visibilityThreshold = SETTLE)

    /** Fast spatial (chips reflow, small containers). */
    fun <T> fastSpatial() = spring<T>(dampingRatio = 0.8f, stiffness = 700f)

    val easeOut = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val easeInOut = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)

    const val HERO_FADE_MS = 400
    const val ROUTE_MS = 240

    /** Shared-axis-Z-ish route entrance: scale 0.97→1 + fade. */
    fun routeEnter(reduced: Boolean, fromIndex: Int, toIndex: Int): ContentTransform {
        if (reduced) {
            return fadeIn(tween(90)) togetherWith fadeOut(tween(60))
        }
        val forward = toIndex >= fromIndex
        return (fadeIn(tween(ROUTE_MS)) +
            scaleIn(initialScale = 0.97f, animationSpec = tween(ROUTE_MS, easing = easeOut)) +
            slideInHorizontally(animationSpec = tween(ROUTE_MS, easing = easeOut)) { if (forward) 20 else -20 }) togetherWith
            (fadeOut(tween(150)) + scaleOut(targetScale = 1.02f, animationSpec = tween(150)) +
                slideOutHorizontally(animationSpec = tween(150)) { if (forward) -14 else 14 })
    }

    /** Content swap (status → processing etc.): vertical 12 dp + fade. */
    fun contentEnter(reduced: Boolean): ContentTransform {
        if (reduced) return fadeIn(tween(80)) togetherWith fadeOut(tween(60))
        return (fadeIn(tween(260)) + slideInVertically(animationSpec = spring(dampingRatio = 0.85f, stiffness = 420f)) { it / 22 }) togetherWith
            (fadeOut(tween(140)) + slideOutVertically(animationSpec = tween(140)) { -it / 40 })
    }
}

/**
 * Reduced-motion helper: follows the system animation scale and (API 33+) the accessibility
 * "remove animations" toggle. When true, decorative loops (shimmer, pulses, Ken Burns) are off
 * and transitions collapse to short fades.
 */
@Composable
fun rememberReducedMotion(): Boolean {
    val provided = LocalReducedMotion.current
    if (provided != null) return provided
    val context = LocalContext.current
    return remember(context) { isReducedMotion(context) }
}

/** Provided once by [AccelaTheme] so every component reads the same reduced-motion decision. */
val LocalReducedMotion = staticCompositionLocalOf<Boolean?> { null }

fun isReducedMotion(context: Context): Boolean {
    val scale = runCatching {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }.getOrDefault(1f)
    if (scale == 0f) return true
    val transitionScale = runCatching {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f)
    }.getOrDefault(1f)
    if (transitionScale == 0f) return true
    // System "Remove animations" accessibility toggle also disables ValueAnimator globally (API 26+).
    if (!runCatching { android.animation.ValueAnimator.areAnimatorsEnabled() }.getOrDefault(true)) return true
    return false
}

/** Spring-or-tween helper that collapses to a snap when reduced motion is requested. */
fun <T> motionSpec(reduced: Boolean, spec: FiniteAnimationSpec<T>): FiniteAnimationSpec<T> =
    if (reduced) tween(0) else spec

