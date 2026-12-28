package com.tachibanalabs.accela.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion
import kotlin.math.roundToInt

/**
 * Pure interpolation for the container transform (JVM-tested).
 * `p = 0` → the origin card rect, `p = 1` → the full host rect.
 */
object ContainerTransformMath {
    fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    fun rectAt(origin: Rect, full: Rect, p: Float): Rect = Rect(
        left = lerp(origin.left, full.left, p),
        top = lerp(origin.top, full.top, p),
        right = lerp(origin.right, full.right, p),
        bottom = lerp(origin.bottom, full.bottom, p),
    )

    /** Content fades in over the second half of the expansion (and out over the first half of the collapse). */
    fun contentAlpha(p: Float): Float = ((p - 0.25f) / 0.55f).coerceIn(0f, 1f)

    /** When no origin is known, grow from a small rect at the host centre. */
    fun fallbackOrigin(full: Rect): Rect {
        val w = full.width * 0.4f
        val h = full.height * 0.3f
        return Rect(full.center.x - w / 2, full.center.y - h / 2, full.center.x + w / 2, full.center.y + h / 2)
    }
}

/**
 * Tracks the host's coordinates so a tapped card can report its bounds *relative to the host*
 * (works inside the scaled/translated tab pager).
 */
@Stable
class OriginTracker {
    private var host: LayoutCoordinates? = null
    var origin: Rect? by mutableStateOf(null)

    fun hostModifier(): Modifier = Modifier.onGloballyPositioned { host = it }

    /** Call from the tapped element with its own coordinates. */
    fun capture(coords: LayoutCoordinates?) {
        val h = host
        origin = if (h != null && coords != null && h.isAttached && coords.isAttached) {
            runCatching { h.localBoundingBoxOf(coords, clipBounds = false) }.getOrNull()
        } else {
            null
        }
    }
}

@Composable
fun rememberOriginTracker(): OriginTracker = remember { OriginTracker() }

/**
 * Material container transform: when [target] becomes non-null, a surface grows out of
 * [originBounds] (the tapped card) to fill the host, revealing [content] — the card *becomes* the
 * destination. Clearing [target] shrinks it back into the card. The underlying screen stays
 * composed (state preserved) and dims under a scrim.
 */
@Composable
fun <T : Any> ContainerTransform(
    target: T?,
    originBounds: Rect?,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.background,
    originCorner: Dp = 24.dp,
    /**
     * When the target clears while this is true, the destination is dropped at once instead of
     * collapsing back into the card — used when it already left the screen with the tab pager
     * (Download → Home hand-off), so nothing collapses off-screen or on the next visit.
     */
    releaseInstantly: Boolean = false,
    /** True while the settled destination hides everything under it, so nobody needs to draw that. */
    onCovered: (Boolean) -> Unit = {},
    content: @Composable (T) -> Unit,
) {
    val reduced = rememberReducedMotion()
    var held by remember { mutableStateOf(target) }
    if (target != null) held = target
    val progress = remember { Animatable(if (target != null) 1f else 0f) }
    val instant by rememberUpdatedState(releaseInstantly)
    val covered by rememberUpdatedState(onCovered)
    LaunchedEffect(target != null) {
        val goal = if (target != null) 1f else 0f
        if (goal == 0f) covered(false)
        if (goal == 0f && instant) {
            progress.snapTo(0f)
            held = null
            return@LaunchedEffect
        }
        progress.animateTo(
            goal,
            if (reduced) tween(120) else spring(dampingRatio = if (goal == 1f) 0.84f else 0.95f, stiffness = if (goal == 1f) 260f else 420f),
        )
        if (goal == 0f) held = null else covered(true)
    }
    val shown = held ?: return
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .drawBehind { drawRect(Color.Black.copy(alpha = 0.55f * progress.value.coerceIn(0f, 1f))) },
    ) {
        // Input shield BELOW the destination: blocks the screen underneath while leaving every
        // button/control in the destination fully clickable. The old parent-level Final-pass
        // consumer cancelled child clickables (Compose lets children inspect parent consumption on
        // the Final pass), which froze the detail screen — only system Back worked.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(PointerEventPass.Main).changes.forEach { it.consume() }
                        }
                    }
                },
        )
        val fullW = constraints.maxWidth.toFloat()
        val fullH = constraints.maxHeight.toFloat()
        val full = Rect(0f, 0f, fullW, fullH)
        val fullWDp = maxWidth
        val fullHDp = maxHeight
        val start = originBounds ?: ContainerTransformMath.fallbackOrigin(full)
        val cornerPx = with(androidx.compose.ui.platform.LocalDensity.current) { originCorner.toPx() }
        Box(
            modifier = Modifier
                .layout { measurable, c ->
                    val r = ContainerTransformMath.rectAt(start, full, progress.value.coerceIn(0f, 1f))
                    val w = r.width.roundToInt().coerceAtLeast(1)
                    val h = r.height.roundToInt().coerceAtLeast(1)
                    val placeable = measurable.measure(Constraints.fixed(w, h))
                    layout(c.maxWidth, c.maxHeight) { placeable.place(r.left.roundToInt(), r.top.roundToInt()) }
                }
                .graphicsLayer {
                    val p = progress.value
                    shape = RoundedCornerShape(ContainerTransformMath.lerp(cornerPx, 0f, p.coerceIn(0f, 1f)))
                    clip = true
                }
                .drawBehind { drawRect(containerColor) },
        ) {
            Box(
                modifier = Modifier
                    .wrapContentSize(align = Alignment.TopCenter, unbounded = true)
                    .requiredSize(fullWDp, fullHDp)
                    .graphicsLayer {
                        val p = progress.value
                        alpha = ContainerTransformMath.contentAlpha(p)
                        val s = 0.94f + 0.06f * p.coerceIn(0f, 1f)
                        scaleX = s
                        scaleY = s
                    },
            ) {
                content(shown)
            }
        }
    }
}
