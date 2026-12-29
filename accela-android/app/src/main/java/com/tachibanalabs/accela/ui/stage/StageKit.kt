@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.tachibanalabs.accela.ui.stage

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.decode.BitmapFactoryDecoder
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.crossfade
import com.tachibanalabs.accela.ui.components.LainGif
import com.tachibanalabs.accela.ui.components.PressDefaults
import com.tachibanalabs.accela.ui.components.expressiveClickable
import com.tachibanalabs.accela.ui.components.surfaceVisible
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.theme.AccelaMotion
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion
import kotlinx.coroutines.delay

/*
 * Building blocks shared by every Companion scene: colours that animate without recomposing the
 * screen, the photo/title/orb that travel between scenes, the Lain art, and the fullscreen overlay
 * motion (lightbox, trailer).
 */

internal val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

/**
 * The game's colours. [accent]/[onAccent] ease over ~720 ms and are read where they are *drawn*,
 * so a palette change recomposes chips and buttons — not the carousel, the scenes or the host.
 * [target] is the settled colour, for things that should not follow the animation (photo tiles).
 */
@Stable
internal class StageColors(
    private val accentState: State<Color>,
    private val onAccentState: State<Color>,
    private val targetState: State<Color>,
) {
    val accent: Color get() = accentState.value
    val onAccent: Color get() = onAccentState.value
    val target: Color get() = targetState.value
}

/** What a scene needs from its host. Remembered, so state ticks don't invalidate every scene. */
@Immutable
internal class StageContext(
    /** Lives inside the main display (Home job workspace, amplified detail) instead of screen 2. */
    val embedded: Boolean,
    /** Single-screen phone layout. */
    val phone: Boolean,
    val wide: Boolean,
    /** The host draws a back bar that already names the source. */
    val detailBar: Boolean,
    val colors: StageColors,
    /** Companion top bar (null when embedded). */
    val chrome: StageChrome?,
    /** The host asks before cancelling; otherwise the scene confirms inline. */
    val hostConfirmsCancel: Boolean,
    val onCancel: () -> Unit,
    val onOpenQueue: (() -> Unit)?,
    val onDismiss: () -> Unit,
    val onDownload: (PalcoHubcapFocus) -> Unit,
    val onSelectMedia: (Int) -> Unit,
    val onOpenImage: (Int) -> Unit,
    val onPlayTrailer: (String) -> Unit,
    /** Every community report of the game in focus; opens on one of them when given its ID. */
    val onOpenCommunity: (reportId: String?) -> Unit,
)

/** Lets a scene hand its headline to the top bar once it scrolled away. */
@Stable
internal class StageChrome {
    var collapsedTitle by mutableStateOf<String?>(null)
    var onReturn: () -> Unit = {}
}

// ---------------------------------------------------------------------------------------------
// Shared elements
// ---------------------------------------------------------------------------------------------

@Immutable
internal data class StageMorph(val shared: SharedTransitionScope, val visibility: AnimatedVisibilityScope)

/** Present only inside scenes that can hand their art to one another. */
internal val LocalStageMorph = compositionLocalOf<StageMorph?> { null }

/**
 * Marks content as *the same object* in two scenes. While the scenes swap it travels and resizes
 * from one place to the other above everything else. [shape] clips it on the way (null for text:
 * a line that is changing size must never be cut). No-op with reduced motion or without a [key].
 */
@Composable
internal fun Modifier.stageShared(
    key: String?,
    shape: Shape?,
    zIndex: Float = 0f,
    contentScale: ContentScale = ContentScale.Crop,
): Modifier {
    val morph = LocalStageMorph.current
    val reduced = rememberReducedMotion()
    if (key == null || morph == null || reduced) return this
    return with(morph.shared) {
        this@stageShared.sharedBounds(
            sharedContentState = rememberSharedContentState(key),
            animatedVisibilityScope = morph.visibility,
            // The arriving side fades in over the leaving one, which only lets go once covered:
            // the object never turns see-through halfway.
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(200, delayMillis = 140)),
            boundsTransform = { _, _ -> AccelaMotion.morph() },
            resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(contentScale),
            clipInOverlayDuringTransition = if (shape != null) OverlayClip(shape) else Unclipped,
            zIndexInOverlay = zIndex,
        )
    }
}

private val Unclipped = object : SharedTransitionScope.OverlayClip {
    override fun getClipPath(
        sharedContentState: SharedTransitionScope.SharedContentState,
        bounds: Rect,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Path? = null
}

internal val StagePhotoShape = RoundedCornerShape(28.dp)

internal fun photoKey(gameKey: String?): String? = gameKey?.let { "photo:$it" }
internal fun titleKey(gameKey: String?): String? = gameKey?.let { "title:$it" }

/** The Lain orb/badge is the same character in every job scene, whatever the game. */
internal const val ORB_KEY = "orb"

// ---------------------------------------------------------------------------------------------
// Art
// ---------------------------------------------------------------------------------------------

/** Settings → GIFs, mirrored to the second screen. */
internal val LocalStageGifs = staticCompositionLocalOf { true }

/**
 * Lain/fauux art. With GIFs off or reduced motion it shows the GIF's own first frame, so the
 * scene keeps its art instead of falling back to a logo.
 */
@Composable
internal fun StageLain(gifRes: Int, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Fit) {
    if (LocalStageGifs.current && !rememberReducedMotion()) {
        LainGif(gifRes = gifRes, modifier = modifier, contentScale = contentScale)
        return
    }
    val context = LocalContext.current
    AsyncImage(
        model = remember(gifRes, context) {
            ImageRequest.Builder(context)
                .data(gifRes)
                .decoderFactory(BitmapFactoryDecoder.Factory())
                .memoryCacheKey("accela-still-$gifRes")
                .build()
        },
        contentDescription = null,
        contentScale = contentScale,
        modifier = modifier,
    )
}

private const val SLIDE_MS = 9_000L

/**
 * The game's photo in job/depot/result scenes. It starts on the photo that was in focus and, with
 * [slideshow], drifts through the game's screenshots while the download runs; each one is decoded
 * *before* the crossfade, so the frame never blinks empty. [drained] lets the colour bleed out
 * (error). Without photos the Lain art stands in, unboxed.
 */
@Composable
internal fun StagePhoto(
    scene: CompanionScene,
    ctx: StageContext,
    fallbackGif: Int,
    modifier: Modifier = Modifier,
    slideshow: Boolean = false,
    drained: Boolean = false,
) {
    val images = scene.gallery
    if (images.isEmpty()) {
        StageLain(gifRes = fallbackGif, modifier = modifier, contentScale = ContentScale.Fit)
        return
    }
    val c = MaterialTheme.colorScheme
    val context = LocalContext.current
    val reduced = rememberReducedMotion()
    var index by remember(images) { mutableIntStateOf(scene.selectedIndex.coerceIn(0, images.lastIndex)) }
    fun request(url: String) = ImageRequest.Builder(context).data(url).size(960, 540).crossfade(false).build()

    val visible = surfaceVisible()
    LaunchedEffect(images, slideshow, reduced, visible) {
        if (!slideshow || reduced || !visible || images.size < 2) return@LaunchedEffect
        while (true) {
            delay(SLIDE_MS)
            val next = (index + 1) % images.size
            // A photo that fails to load is skipped, not shown as a hole.
            var candidate = next
            while (candidate != index && context.imageLoader.execute(request(images[candidate])) !is SuccessResult) {
                candidate = (candidate + 1) % images.size
            }
            index = candidate
        }
    }
    // Swiping inside the lightbox brings the photo along.
    LaunchedEffect(scene.selectedIndex) { index = scene.selectedIndex.coerceIn(0, images.lastIndex) }
    val saturation = remember { Animatable(1f) }
    LaunchedEffect(drained) {
        val goal = if (drained) 0.08f else 1f
        if (reduced) saturation.snapTo(goal) else saturation.animateTo(goal, tween(1100, delayMillis = 260))
    }
    val title = stageTitleOf(scene.state, scene.moment)
    Box(
        modifier = modifier
            .stageShared(photoKey(scene.gameKey), StagePhotoShape)
            .expressiveClickable(
                pressedScale = PressDefaults.Row,
                onClickLabel = tr("Expand photos", "Ampliar fotos"),
                shape = StagePhotoShape,
            ) { ctx.onOpenImage(index) }
            .background(ctx.colors.target.copy(alpha = 0.10f).compositeOver(c.surfaceContainerLow))
            .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)), StagePhotoShape),
    ) {
        Crossfade(
            targetState = images[index],
            animationSpec = if (reduced) snap() else tween(900),
            label = "stage-photo",
        ) { url ->
            AsyncImage(
                model = remember(url, context) { request(url) },
                contentDescription = tr("Artwork of $title", "Arte de $title"),
                contentScale = ContentScale.Crop,
                colorFilter = if (saturation.value < 1f) {
                    ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(saturation.value) })
                } else {
                    null
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Fullscreen overlays
// ---------------------------------------------------------------------------------------------

/**
 * Lightbox / trailer motion: the room goes dark and the overlay grows out of the photo area, then
 * settles back into it. It lives in the same window (a Presentation cannot host dialogs), swallows
 * touches meant for the scene below, and keeps its last content while it leaves.
 */
@Composable
internal fun <T : Any> StageOverlay(target: T?, content: @Composable (T) -> Unit) {
    val reduced = rememberReducedMotion()
    var held by remember { mutableStateOf(target) }
    if (target != null) held = target
    AnimatedVisibility(
        visible = target != null,
        enter = fadeIn(tween(if (reduced) 90 else 200)),
        exit = fadeOut(tween(if (reduced) 60 else 200)),
        label = "stage-overlay",
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { detectTapGestures { } }) {
            Box(
                modifier = if (reduced) {
                    Modifier.fillMaxSize()
                } else {
                    Modifier.fillMaxSize().animateEnterExit(
                        enter = scaleIn(AccelaMotion.morphScale, initialScale = 0.88f),
                        exit = scaleOut(tween(200), targetScale = 0.94f),
                    )
                },
            ) { held?.let { content(it) } }
        }
    }
}
