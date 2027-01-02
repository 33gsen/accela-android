package com.tachibanalabs.accela.ui.components

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import coil3.size.Dimension
import coil3.size.Size as CoilSize

/*
 * How a game's page puts itself together, wherever its card was (Home, Search, Library). The card's art
 * keeps growing until it is the page's own backdrop, and the name and the genres fly to their places on
 * the page. Then the page fills in, one thing after the other. All of it is geometry read while drawing:
 * the page is composed and laid out once.
 */

/** Pure timing and geometry of the entrance (JVM-tested). */
object EntranceMath {
    /** How long a page takes to fill in. */
    const val FILL_MS = 1_250

    private const val FIRST = 0.18f
    private const val STEP = 0.08f
    private const val LASTS = 0.40f
    private const val WINDOW_OPEN = 0.70f
    private val decelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

    /** The [order]-th thing of the page, [clock] of the way (0..1) through the filling. */
    fun fill(clock: Float, order: Int): Float {
        val start = minOf(FIRST + STEP * order, 1f - LASTS)
        return decelerate.transform(((clock - start) / LASTS).coerceIn(0f, 1f))
    }

    /** Home's large art is alone for this long before the page writes over it. */
    const val BLEED_WAIT_MS = 20

    /** The window is open well before the spring's slow last stretch, and before the art goes out of focus in it. */
    fun window(p: Float): Float = (p / WINDOW_OPEN).coerceIn(0f, 1f)

    /** A small cover is relieved on the way by the same game's large art, which can fill the window. */
    fun sharpAlpha(p: Float): Float = smooth((p - 0.06f) / 0.34f)

    /** A page that grows out of the screen's own art comes up over that art, in the same place... */
    fun bleedAlpha(p: Float): Float = smooth(p / 0.26f)

    /** ...and only then does the art come closer: two of it in two sizes would show as a double image. */
    fun bleedGrowth(p: Float): Float = smooth((p - 0.20f) / 0.80f)

    /**
     * How far the art is in becoming the backdrop (0..1). Not before it fills the window: out of focus beside
     * the sharp screen under it, its edge would be a cut.
     */
    fun settling(p: Float, bleeds: Boolean): Float {
        val start = if (bleeds) 0.52f else WINDOW_OPEN
        return ((p - start) / (0.985f - start)).coerceIn(0f, 1f)
    }

    /** Out of focus in two steps laid over the sharp art, then all of it lets the page's own backdrop through. */
    fun softAlpha(settling: Float): Float = smooth(settling / 0.38f)
    fun softerAlpha(settling: Float): Float = smooth((settling - 0.18f) / 0.36f)
    fun artAlpha(settling: Float): Float = 1f - smooth((settling - 0.44f) / 0.56f)

    /** Going back, what filled in steps aside before the art takes the page over. */
    fun leavingAlpha(p: Float): Float = smooth((p - 0.72f) / 0.28f)

    /** What flew here from the other screen hands over to the page's own text, already in the same place. */
    fun ownAlpha(p: Float): Float = smooth((p - 0.10f) / 0.35f)
    fun flownAlpha(p: Float): Float = 1f - smooth((p - 0.35f) / 0.40f)

    /** The screen's own art coming closer until it covers the [full] window, in its own proportions. */
    fun grown(from: Rect, full: Rect, t: Float): Rect {
        if (from.width <= 0f || from.height <= 0f) return full
        val s = maxOf(BLEED_CLOSER, full.width / from.width, full.height / from.height)
        val to = Size(from.width * s, from.height * s).let { Rect(Offset(full.center.x - it.width / 2f, full.center.y - it.height / 2f), it) }
        return ContainerTransformMath.rectAt(from, to, t)
    }

    /** How much closer it comes at the least. */
    private const val BLEED_CLOSER = 1.12f

    private fun smooth(t: Float): Float = t.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
}

/** The large art of a card's game: what its small cover turns into while it grows, on an upright or a lying window. */
@Immutable
data class CardArt(val tall: String?, val wide: String?)

/** Something that flies from the tapped card to its place on the page: where it was, what it looked like. */
@Stable
class FlightPart internal constructor(internal val picture: GraphicsLayer) {
    internal var from: Rect? by mutableStateOf(null)
    /** Its place on the page. Null until there is one. */
    internal var to: Rect? by mutableStateOf(null)
    /** Size of its text on the page over its size on the card. */
    internal var scale by mutableStateOf(1f)
}

/** The page that is opening. Only there for the pages that put themselves together. */
@Stable
class PageEntrance internal constructor(
    /** 0 = still the card, 1 = the page. */
    internal val travel: () -> Float,
    internal val clock: Animatable<Float, *>,
    internal val leaving: () -> Boolean,
    /** Null when nothing flies in (a card that turns into the page by itself, the second screen). */
    internal val origin: OriginTracker?,
) {
    internal val flies: Boolean get() = origin?.flight == true

    /** The button is on its way in: the first large thing in the game's colour. */
    internal val coloured: Boolean get() = EntranceMath.fill(clock.value, 2) > 0f

    /** How much is left of what filled in. */
    internal fun presence(): Float = if (leaving()) EntranceMath.leavingAlpha(travel()) else 1f
}

val LocalPageEntrance = compositionLocalOf<PageEntrance?> { null }

/** Runs the filling in on its own: for a page nobody else is opening. */
suspend fun PageEntrance.play(delayMs: Int = 0) {
    clock.snapTo(0f)
    clock.animateTo(1f, tween(EntranceMath.FILL_MS, delayMillis = delayMs, easing = LinearEasing))
}

/** From where a thing comes when the page fills in. */
enum class FillFrom { BELOW, END, PLACE }

/**
 * False for the first [frames] frames of a page that fills in. The page's heavy parts aren't seen yet
 * then, and putting all of them together in the same frame is what makes the trip stumble at its start.
 */
@Composable
internal fun builtAfter(frames: Int): Boolean {
    val entrance = LocalPageEntrance.current ?: return true
    var built by remember(entrance) { mutableStateOf(entrance.clock.value > 0f) }
    if (!built) LaunchedEffect(entrance) {
        repeat(frames) { withFrameNanos { } }
        built = true
    }
    return built
}

/** The [order]-th thing to arrive. Nothing happens on pages that open whole. */
fun Modifier.fillsIn(order: Int, from: FillFrom = FillFrom.BELOW): Modifier = composed {
    val entrance = LocalPageEntrance.current ?: return@composed this
    graphicsLayer {
        val t = EntranceMath.fill(entrance.clock.value, order)
        alpha = (t * 1.25f).coerceAtMost(1f) * entrance.presence()
        if (t >= 1f) return@graphicsLayer
        when (from) {
            FillFrom.BELOW -> translationY = (1f - t) * 36.dp.toPx()
            FillFrom.END -> {
                translationX = (1f - t) * 132.dp.toPx()
                scaleX = 0.94f + 0.06f * t
                scaleY = scaleX
            }
            FillFrom.PLACE -> {
                scaleX = 0.6f + 0.4f * t
                scaleY = scaleX
            }
        }
    }
}

/** A row that opens from a circle at its start to its full width. */
fun Modifier.unfolds(order: Int): Modifier = composed {
    val entrance = LocalPageEntrance.current ?: return@composed this
    graphicsLayer {
        val t = EntranceMath.fill(entrance.clock.value, order)
        alpha = (t * 3f).coerceAtMost(1f) * entrance.presence()
        if (t >= 1f) return@graphicsLayer
        shape = Unfolding(t)
        clip = true
    }
}

private data class Unfolding(val t: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val width = minOf(size.height, size.width) + (size.width - minOf(size.height, size.width)) * t
        val left = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
        return Outline.Rounded(RoundRect(Rect(Offset(left, 0f), Size(width, size.height)), CornerRadius(size.height / 2f)))
    }
}

/**
 * The place on the page of the name, or of the genres, that flew here. [order] is for when nothing did.
 * [grows] is for the same text in another size: it gets there as wide as it is on the page.
 */
internal fun Modifier.lands(order: Int, part: (OriginTracker) -> FlightPart, grows: Boolean = false): Modifier = composed {
    val entrance = LocalPageEntrance.current ?: return@composed this
    val origin = entrance.origin ?: return@composed fillsIn(order)
    // A card that travels whole brings no text along, but the page it becomes already has its name.
    if (!entrance.flies) return@composed this
    val flight = part(origin)
    if (flight.from == null) return@composed fillsIn(order)
    onGloballyPositioned { at: LayoutCoordinates ->
        val to = origin.boundsOf(at)
        val from = flight.from
        flight.to = to
        flight.scale = if (grows && to != null && from != null && from.width > 0f) to.width / from.width else 1f
    }.graphicsLayer {
        val p = entrance.travel().coerceIn(0f, 1f)
        if (p >= 1f) return@graphicsLayer
        val from = flight.from ?: return@graphicsLayer
        val to = flight.to ?: return@graphicsLayer
        alpha = EntranceMath.ownAlpha(p)
        transformOrigin = TransformOrigin(0f, 0f)
        scaleX = ContainerTransformMath.lerp(1f / flight.scale, 1f, p)
        scaleY = scaleX
        translationX = (from.left - to.left) * (1f - p)
        translationY = (from.top - to.top) * (1f - p)
    }
}

/** What flew in, above the page: no scrolling column on it can cut it on the way. */
@Composable
internal fun FlightOverlay(origin: OriginTracker, travel: () -> Float) {
    Canvas(Modifier.fillMaxSize()) {
        val p = travel().coerceIn(0f, 1f)
        val alpha = EntranceMath.flownAlpha(p)
        if (alpha <= 0f) return@Canvas
        origin.parts.forEach { part ->
            val from = part.from ?: return@forEach
            if (part.picture.size.width <= 0) return@forEach
            // Without a place on the page it fades where it was.
            val to = part.to ?: from
            val s = if (part.to == null) 1f else ContainerTransformMath.lerp(1f, part.scale, p)
            part.picture.alpha = alpha
            withTransform({
                translate(ContainerTransformMath.lerp(from.left, to.left, p), ContainerTransformMath.lerp(from.top, to.top, p))
                scale(s, s, pivot = Offset.Zero)
            }) { drawLayer(part.picture) }
        }
    }
}

/** The card's art over the page's backdrop and under everything else on it. */
@Composable
internal fun ArrivingArt() {
    val entrance = LocalPageEntrance.current ?: return
    val origin = entrance.origin ?: return
    if (!entrance.flies) return
    BoxWithConstraints(Modifier.fillMaxSize()) { GrowingArt(entrance, origin, tall = maxHeight > maxWidth) }
}

@Composable
private fun GrowingArt(entrance: PageEntrance, origin: OriginTracker, tall: Boolean) {
    val context = LocalContext.current
    val bleeds = origin.bleeds
    val url = origin.art?.let { if (tall) it.tall ?: it.wide else it.wide ?: it.tall }
    val large = rememberAsyncImagePainter(remember(url, context) { ImageRequest.Builder(context).data(url).size(CoilSize(Dimension.Undefined, Dimension.Pixels(LARGE_PX))).build() })
    val state by large.state.collectAsState()
    val arrived = state is AsyncImagePainter.State.Success
    // It may arrive halfway: then it comes up quickly instead of cutting in.
    val here by animateFloatAsState(if (arrived) 1f else 0f, tween(160), label = "large-art")
    val background = MaterialTheme.colorScheme.background
    val soft = rememberSoftCopy(smaller = 4, blur = 11.dp)
    val softer = rememberSoftCopy(smaller = 10, blur = 34.dp)
    Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = EntranceMath.artAlpha(EntranceMath.settling(entrance.travel().coerceIn(0f, 1f), bleeds)) }) {
        val p = entrance.travel().coerceIn(0f, 1f)
        val from = (if (bleeds) origin.here() else origin.origin) ?: return@Canvas
        if (p >= 1f) return@Canvas
        val full = size.toRect()
        /** The art [at] this moment of the way. */
        fun DrawScope.art(at: Float) {
            if (bleeds) {
                // Where it ends it already is the page's own dark: there is no edge to see.
                drawRect(background)
                drawCover(origin.picture, EntranceMath.grown(from, full, EntranceMath.bleedGrowth(at)))
                return
            }
            val window = ContainerTransformMath.rectAt(from, full, EntranceMath.window(at))
            drawCover(origin.picture, window)
            val clear = EntranceMath.sharpAlpha(at) * here
            val art = large.intrinsicSize
            if (clear > 0f && art.isSpecified && art.width > 0f && art.height > 0f) {
                val s = maxOf(window.width / art.width, window.height / art.height)
                val covering = Size(art.width * s, art.height * s)
                translate(window.center.x - covering.width / 2f, window.center.y - covering.height / 2f) {
                    with(large) { draw(covering, alpha = clear) }
                }
            }
        }
        val settling = EntranceMath.settling(p, bleeds)
        val softerAlpha = EntranceMath.softerAlpha(settling)
        // Each one covers what is under it, so nothing that is hidden is drawn.
        if (softerAlpha < 1f) {
            if (EntranceMath.softAlpha(settling) < 1f) art(p)
            soft.draw(this, EntranceMath.softAlpha(settling), arrived) { art(1f) }
        }
        softer.draw(this, softerAlpha, arrived) { art(1f) }
    }
}

/**
 * The art as it will fill the page, small and out of focus. Taken once and only faded after that: a blur that
 * changes its radius on every frame is worked out again on every frame, and flickers.
 */
private class SoftCopy(private val layer: GraphicsLayer, private val smaller: Int, private val blurPx: Float) {
    private var taken: Any? = null

    fun draw(scope: DrawScope, alpha: Float, of: Any, art: DrawScope.() -> Unit) = with(scope) {
        if (alpha <= 0f) return@with
        val small = IntSize((size.width / smaller).roundToInt().coerceAtLeast(1), (size.height / smaller).roundToInt().coerceAtLeast(1))
        if (taken != small to of) {
            val whole = size
            layer.compositingStrategy = CompositingStrategy.Offscreen
            val radius = blurPx / smaller
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) layer.renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
            layer.record(small) {
                withTransform({ scale(small.width / whole.width, small.height / whole.height, pivot = Offset.Zero) }) {
                    val outer = drawContext.size
                    drawContext.size = whole
                    art()
                    drawContext.size = outer
                }
            }
            taken = small to of
        }
        layer.alpha = alpha
        withTransform({ scale(size.width / small.width, size.height / small.height, pivot = Offset.Zero) }) { drawLayer(layer) }
    }
}

@Composable
private fun rememberSoftCopy(smaller: Int, blur: Dp): SoftCopy {
    val layer = rememberGraphicsLayer()
    val blurPx = with(LocalDensity.current) { blur.toPx() }
    return remember(layer, smaller, blurPx) { SoftCopy(layer, smaller, blurPx) }
}

private const val LARGE_PX = 1_000

/** [picture] covering [window], from its centre. */
internal fun DrawScope.drawCover(picture: GraphicsLayer, window: Rect) {
    if (picture.size.width <= 0 || picture.size.height <= 0) return
    val s = maxOf(window.width / picture.size.width, window.height / picture.size.height)
    withTransform({
        translate(window.center.x - picture.size.width * s / 2f, window.center.y - picture.size.height * s / 2f)
        scale(s, s, pivot = Offset.Zero)
    }) { drawLayer(picture) }
}

/** Keeps a picture of this while its card travels; the card goes on drawing itself. */
internal fun Modifier.photographed(card: OriginCard, part: FlightPart, inPlace: () -> Boolean, onPlace: (LayoutCoordinates) -> Unit): Modifier =
    onGloballyPositioned(onPlace).drawWithContent {
        if (card.travelling) part.picture.record { this@drawWithContent.drawContent() }
        if (!card.travelling || inPlace()) drawContent()
    }
