package com.tachibanalabs.accela.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.takeOrElse
import com.tachibanalabs.accela.ui.theme.AccelaMotion
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion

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

    /**
     * The container itself fades over the first stretch, so the tapped card turns into it instead of
     * being hidden by a blank panel (and, on the way back, is already there when the panel is gone).
     */
    fun containerAlpha(p: Float): Float = (p / 0.16f).coerceIn(0f, 1f)

    /**
     * The destination's opacity when it grows out of a real card. The card stays opaque underneath, so
     * no moment of the way shows an empty panel, and it is alone again well before the spring's slow
     * last stretch: what comes to rest is the card itself.
     */
    fun pageAlpha(p: Float): Float = ((p - 0.10f) / 0.35f).coerceIn(0f, 1f)

    /**
     * Where the full-size page goes inside the [window] cut for it. Out of a card it is scaled to cover
     * the window, so it travels whole; out of a plain panel it is only cropped by it.
     */
    fun pageAt(window: Rect, full: Rect, p: Float, fromCard: Boolean): PagePlacement {
        if (fromCard) {
            val s = maxOf(window.width / full.width, window.height / full.height)
            return PagePlacement(s, window.center.x - full.width * s / 2f, window.top)
        }
        val s = 0.94f + 0.06f * p
        return PagePlacement(s, window.center.x - full.width * s / 2f, window.top + full.height * (1f - s) / 2f)
    }

    /** When no origin is known, grow from a small rect at the host centre. */
    fun fallbackOrigin(full: Rect): Rect {
        val w = full.width * 0.4f
        val h = full.height * 0.3f
        return Rect(full.center.x - w / 2, full.center.y - h / 2, full.center.x + w / 2, full.center.y + h / 2)
    }
}


/** Scale and top-left corner of the page, in host pixels. */
data class PagePlacement(val scale: Float, val left: Float, val top: Float)

/** The part of the host that is showing. Cut while drawing: nothing is laid out again on the way. */
private data class WindowShape(val window: Rect, val corner: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(window, CornerRadius(corner)))
}

/**
 * How the panel under a travelling card continues it. The panel gets taller than the card on the way, so
 * its color, corner and outline have to be the card's own. Unset = the usual unselected card.
 */
@Immutable
data class CardLook(
    val corner: Dp = Dp.Unspecified,
    val color: Color = Color.Unspecified,
    /** Follows the panel's edge. The card leaves its own out while it is [OriginCard.travelling]. */
    val border: BorderStroke? = null,
)

/**
 * A card that can become a page: where it is and, while it is the one travelling, what it looks like.
 * One that marks its [title] or its [tags], or says what its art is, is taken apart instead: the card is only the art, which turns
 * into the backdrop, and the texts fly to their places on the page (see [PageEntrance]).
 */
@Stable
class OriginCard internal constructor(private val tracker: OriginTracker) {
    internal var coords: LayoutCoordinates? = null
    internal var titleCoords: LayoutCoordinates? = null
    internal var tagsCoords: LayoutCoordinates? = null

    val title: Modifier = Modifier.photographed(this, tracker.title, { !tracker.textsFly }) { titleCoords = it }
    val tags: Modifier = Modifier.photographed(this, tracker.tags, { !tracker.textsFly }) { tagsCoords = it }

    /** On what is stamped over the art (size, status, a button): it stays behind and fades meanwhile. */
    val stamps: Modifier = Modifier.composed {
        val alpha by animateFloatAsState(if (travelling) 0f else 1f, tween(140), label = "stamps")
        graphicsLayer { this.alpha = alpha }
    }

    /** Only the card that travels is recorded, and only while it does. */
    var travelling by mutableStateOf(false)
        internal set

    internal var look by mutableStateOf(CardLook())

    /** On the card itself, outside its own press scale. */
    val modifier: Modifier = Modifier
        .onGloballyPositioned { coords = it }
        .drawWithContent {
            if (travelling) {
                tracker.picture.record { this@drawWithContent.drawContent() }
                drawLayer(tracker.picture)
            } else {
                drawContent()
            }
        }
}

@Composable
fun rememberOriginCard(tracker: OriginTracker, look: CardLook = CardLook()): OriginCard {
    val card = remember(tracker) { OriginCard(tracker) }
    card.look = look
    DisposableEffect(card) { onDispose { tracker.release(card) } }
    return card
}

/**
 * Tracks the host's coordinates so a tapped card can report its bounds *relative to the host*
 * (works inside the scaled/translated tab pager).
 */
@Stable
class OriginTracker(internal val picture: GraphicsLayer, internal val title: FlightPart, internal val tags: FlightPart) {
    internal val parts = listOf(title, tags)

    /** What the art of the card that travels grows into. */
    internal var art: CardArt? by mutableStateOf(null)
        private set

    /** The card that travels already is the screen's own backdrop (Home's large game), from edge to edge. */
    internal var bleeds by mutableStateOf(false)
        private set

    /** The card that travels is taken apart. */
    internal val flight: Boolean get() = bleeds || art != null || title.from != null || tags.from != null

    /** Where the card is this very moment: it may still be coming back from the press. */
    internal fun here(): Rect? = boundsOf(source) ?: origin

    /** The card's texts are the ones flying over the page that opens, so they aren't on the card. */
    internal var textsFly by mutableStateOf(false)

    /** A page is open over the screen, or on its way in or out. */
    internal var open by mutableStateOf(false)

    private var host: LayoutCoordinates? = null
    private var source: LayoutCoordinates? = null
    var origin: Rect? by mutableStateOf(null)

    /** The card that is travelling. */
    internal var card: OriginCard? by mutableStateOf(null)
        private set

    fun hostModifier(): Modifier = Modifier.onGloballyPositioned { host = it }

    /** Call from the tapped element with its own coordinates. */
    fun capture(coords: LayoutCoordinates?) {
        source = coords
        origin = boundsOf(coords)
        parts.forEach {
            it.from = null
            it.to = null
        }
    }

    fun capture(from: OriginCard, art: CardArt? = null, bleeds: Boolean = false) {
        capture(from.coords)
        this.art = art
        this.bleeds = bleeds
        title.from = boundsOf(from.titleCoords)
        tags.from = boundsOf(from.tagsCoords)
        card?.travelling = false
        from.travelling = true
        card = from
    }

    /** The card is home again, or it left the screen ([only] = just if it is still that one). */
    fun release(only: OriginCard? = card) {
        if (card !== only) return
        card?.travelling = false
        card = null
    }

    /**
     * Looks at the card again before going back into it: the keyboard, the dock or a rotation may have
     * moved it meanwhile. A card that is gone keeps its last place.
     */
    fun refresh() {
        boundsOf(source)?.let { origin = it }
        val from = card ?: return
        boundsOf(from.titleCoords)?.let { title.from = it }
        boundsOf(from.tagsCoords)?.let { tags.from = it }
    }

    internal fun boundsOf(coords: LayoutCoordinates?): Rect? {
        val h = host
        return if (h != null && coords != null && h.isAttached && coords.isAttached) {
            runCatching { h.localBoundingBoxOf(coords, clipBounds = false) }.getOrNull()
        } else {
            null
        }
    }
}

@Composable
fun rememberOriginTracker(): OriginTracker {
    val picture = rememberGraphicsLayer()
    val title = rememberGraphicsLayer()
    val tags = rememberGraphicsLayer()
    return remember(picture, title, tags) { OriginTracker(picture, FlightPart(title), FlightPart(tags)) }
}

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
     * Tracker of the [OriginCard] the page grows out of. With it the card itself travels and turns into
     * the page; without it a plain panel in [containerColor] does.
     */
    card: OriginTracker? = null,
    /**
     * When the target clears while this is true, the destination is dropped at once instead of
     * collapsing back into the card — used when it already left the screen with the tab pager
     * (Download → Home hand-off), so nothing collapses off-screen or on the next visit.
     */
    releaseInstantly: Boolean = false,
    /**
     * When the target clears while this is true, the page fades where it is: what it leaves behind is
     * already another screen and there is no card to go back into (Home, once the download started).
     */
    dissolve: Boolean = false,
    /** The page puts itself together once it is open ([PageEntrance]) instead of arriving whole. */
    fillsIn: Boolean = false,
    /** The dock leaves as the page opens, and comes back with the screen under it, not before. */
    hidesDock: Boolean = false,
    /** True while the settled destination hides everything under it, so nobody needs to draw that. */
    onCovered: (Boolean) -> Unit = {},
    /** The way back ended and the destination is gone. */
    onReleased: () -> Unit = {},
    content: @Composable (T) -> Unit,
) {
    val reduced = rememberReducedMotion()
    var held by remember { mutableStateOf(target) }
    if (target != null) held = target
    val progress = remember { Animatable(if (target != null) 1f else 0f) }
    val fade = remember { Animatable(1f) }
    val clock = remember { Animatable(if (target != null) 1f else 0f) }
    val leaving by rememberUpdatedState(target == null)
    val entrance = remember(card, fillsIn, reduced) { if (fillsIn && !reduced) PageEntrance({ progress.value }, clock, { leaving }, card) else null }
    val instant by rememberUpdatedState(releaseInstantly)
    val dissolves by rememberUpdatedState(dissolve)
    val covered by rememberUpdatedState(onCovered)
    val released by rememberUpdatedState(onReleased)
    LaunchedEffect(target != null, entrance) {
        if (entrance == null || target == null) return@LaunchedEffect
        // The art has the screen to itself for a moment before anything is written over it.
        val wait = if (card?.bleeds == true && clock.value == 0f) EntranceMath.BLEED_WAIT_MS else 0
        clock.animateTo(1f, tween((EntranceMath.FILL_MS * (1f - clock.value)).toInt(), delayMillis = wait, easing = LinearEasing))
    }
    fun inPartsNow() = entrance?.flies == true
    var settled by remember { mutableStateOf(target != null) }
    if (card != null) DisposableEffect(card) { onDispose { card.open = false } }
    LaunchedEffect(target != null) {
        val goal = if (target != null) 1f else 0f
        if (goal == 1f) card?.open = true else settled = false
        if (goal == 0f) covered(false)
        if (goal == 0f && dissolves) fade.animateTo(0f, tween(if (reduced) 120 else 360))
        if (goal == 0f && (instant || dissolves)) {
            progress.snapTo(0f)
            clock.snapTo(0f)
            if (held != null) released()
            held = null
            card?.open = false
            return@LaunchedEffect
        }
        fade.snapTo(1f)
        // Its first frame is the heaviest: the trip begins after it (until then it looks like the card).
        if (goal == 1f && inPartsNow()) repeat(2) { withFrameNanos { } }
        progress.animateTo(
            goal,
            when {
                reduced -> tween(120)
                inPartsNow() -> if (goal == 0f) AccelaMotion.voyageBack else AccelaMotion.voyage
                else -> if (goal == 0f) AccelaMotion.settleBack else AccelaMotion.settle
            },
        )
        if (goal == 0f) {
            clock.snapTo(0f)
            if (held != null) released()
            held = null
            card?.open = false
        } else {
            settled = true
            covered(true)
        }
    }
    if (hidesDock) {
        // Put together with the first frame of the way back, when nothing moves yet, and seen near its end.
        val dock = LocalDockHideRequests.current
        val late = held != null && !dissolve && !releaseInstantly
        SideEffect { dock?.late = late }
        HideDock(!dissolve && !releaseInstantly && target != null)
    }
    val shown = held ?: return
    val inParts = entrance?.flies == true
    val bleeds = inParts && card?.bleeds == true
    val fromCard = card != null && !inParts
    val plainCard = MaterialTheme.colorScheme.surfaceContainerLow
    fun window(size: Size, p: Float): Rect {
        val full = size.toRect()
        if (bleeds) return full
        return ContainerTransformMath.rectAt(originBounds ?: ContainerTransformMath.fallbackOrigin(full), full, if (inParts) EntranceMath.window(p) else p)
    }
    fun Density.cornerAt(p: Float): Float =
        ContainerTransformMath.lerp((card?.card?.look?.corner ?: Dp.Unspecified).takeOrElse { originCorner }.toPx(), 0f, p)
    // Everything below reads the progress while drawing, never while composing or measuring: the page
    // is laid out once, at its final size, and the geometry isn't rounded to whole pixels (the slow end
    // of the spring would advance in visible steps).
    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = fade.value
                if (!reduced && fade.value < 1f) {
                    scaleX = 1f + 0.04f * (1f - fade.value)
                    scaleY = scaleX
                }
            }
            .drawBehind {
                // Settled, the destination hides it all: don't fill the screen twice.
                val p = progress.value
                if (p < 1f && !bleeds) drawRect(Color.Black, alpha = 0.55f * p.coerceIn(0f, 1f))
            },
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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = progress.value.coerceIn(0f, 1f)
                    alpha = when {
                        reduced -> p
                        // It comes up over the same art in the same place: only what was written on it dissolves.
                        bleeds -> EntranceMath.bleedAlpha(p)
                        fromCard || inParts -> 1f
                        else -> ContainerTransformMath.containerAlpha(p)
                    }
                    if (!reduced && p < 1f && !bleeds) {
                        shape = WindowShape(window(size, p), cornerAt(p))
                    }
                    clip = true
                }
                .drawBehind {
                    if (reduced || !fromCard) {
                        drawRect(containerColor)
                        return@drawBehind
                    }
                    val p = progress.value.coerceIn(0f, 1f)
                    val look = card.card?.look
                    if (look == null || ContainerTransformMath.pageAlpha(p) >= 1f) return@drawBehind
                    val window = window(size, p)
                    val picture = card.picture
                    drawRect(look.color.takeOrElse { plainCard }, topLeft = window.topLeft, size = window.size)
                    if (picture.size.width > 0) {
                        val s = window.width / picture.size.width
                        withTransform({
                            translate(window.left, window.top)
                            scale(s, s, pivot = Offset.Zero)
                        }) { drawLayer(picture) }
                    }
                    look.border?.let { border ->
                        val w = border.width.toPx()
                        drawRoundRect(
                            brush = border.brush,
                            topLeft = window.topLeft + Offset(w / 2f, w / 2f),
                            size = Size(window.width - w, window.height - w),
                            cornerRadius = CornerRadius((cornerAt(p) - w / 2f).coerceAtLeast(0f)),
                            style = Stroke(w),
                        )
                    }
                },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        // Reduced motion: the whole page fades in place.
                        if (reduced) return@graphicsLayer
                        // In parts: the page is where it will be from the start, and the window opens over it.
                        if (inParts) return@graphicsLayer
                        val p = progress.value.coerceIn(0f, 1f)
                        val at = ContainerTransformMath.pageAt(window(size, p), size.toRect(), p, fromCard)
                        alpha = if (fromCard) ContainerTransformMath.pageAlpha(p) else ContainerTransformMath.contentAlpha(p)
                        transformOrigin = TransformOrigin(0f, 0f)
                        scaleX = at.scale
                        scaleY = at.scale
                        translationX = at.left
                        translationY = at.top
                    }
                    .drawBehind { if (fromCard && !reduced) drawRect(containerColor) }
                    .then(if (settled) Modifier else Modifier.clearAndSetSemantics { }),
            ) {
                CompositionLocalProvider(LocalPageEntrance provides entrance) { content(shown) }
            }
        }
        // Outside the window that opens: on most cards the name is under the art, not over it.
        if (inParts && card != null) {
            DisposableEffect(card) {
                card.textsFly = true
                onDispose { card.textsFly = false }
            }
            FlightOverlay(card) { progress.value }
        }
    }
}

/**
 * The screen under [page]: while a page is over it there is nothing on it to read out. Android also goes
 * through everything a screen has whenever something moves, if any accessibility service is on (handhelds
 * come with one), and that took frames from the trip.
 */
internal fun Modifier.unreadUnder(vararg page: OriginTracker): Modifier = composed {
    if (page.any { it.open }) Modifier.clearAndSetSemantics { } else Modifier
}
