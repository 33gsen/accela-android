package com.tachibanalabs.accela.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import kotlin.math.roundToInt

/** Pure maths behind [collapseUp] (JVM-tested). */
object CollapseMath {
    fun height(full: Int, progress: Float): Int = (full * (1f - progress.coerceIn(0f, 1f))).roundToInt()
    fun alpha(progress: Float): Float = (1f - progress.coerceIn(0f, 1f) * 1.6f).coerceIn(0f, 1f)
    fun scale(progress: Float): Float = 1f - 0.14f * progress.coerceIn(0f, 1f)
}

/**
 * Whole-layout morph primitive: collapses a section upward as [progress] goes 0 → 1 — its height
 * shrinks (everything below reflows up in the same frame), the content lifts, fades and scales.
 * Progress is read in the layout phase only (no recomposition per frame).
 */
fun Modifier.collapseUp(progress: () -> Float): Modifier = this
    .clipToBounds()
    .layout { measurable, constraints ->
        val placeable = measurable.measure(constraints.copy(minHeight = 0))
        val p = progress()
        val h = CollapseMath.height(placeable.height, p)
        layout(placeable.width, h) {
            placeable.placeRelativeWithLayer(0, h - placeable.height) {
                alpha = CollapseMath.alpha(p)
                val s = CollapseMath.scale(p)
                scaleX = s
                scaleY = s
            }
        }
    }
