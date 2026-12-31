package com.tachibanalabs.accela.ui.stage

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.memory.MemoryCache
import coil3.request.SuccessResult
import com.tachibanalabs.accela.ui.home.SeamSide
import com.tachibanalabs.accela.ui.home.SpreadEdge
import com.tachibanalabs.accela.ui.home.heroRequest
import com.tachibanalabs.accela.ui.home.rememberCoverEdges
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.theme.AccelaMotion
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion

/*
 * The game behind its own download, on the main display: the same art as "Trending now", shown the same way.
 * Upright it is the standing cover, whole, with its edges spread over whatever it leaves free; lying down, the
 * wide art. It stays while the download becomes its result.
 */

/** The art of a job and how it is shown. */
internal data class JobPicture(
    val url: String,
    /** The art fills the window and the words go over it; otherwise it is shown whole, above them. */
    val lying: Boolean,
    /** Shape of the art when it is shown whole. */
    val ratio: Float = POSTER,
) {
    /** The covers have the game's name drawn on them: nothing repeats it. */
    val named: Boolean get() = !lying

    companion object {
        const val POSTER = 2f / 3f

        /** Steam's lying cover, for a game without a standing one. */
        const val HEADER = 460f / 215f
    }
}

/** What the page tells the art behind it. */
@Stable
internal class JobStage(
    val lying: Boolean,
    val picture: JobPicture?,
    /** How tall the words are; the art takes the rest. */
    words: MutableState<Dp>,
) {
    var words by words

    companion object {
        /** About what a running download takes, until it is measured. */
        val Words = 264.dp
    }
}

/** Null when there is no art of the game at all. */
@Composable
internal fun rememberJobPicture(scene: CompanionScene, lying: Boolean): JobPicture? {
    val poster = scene.store?.posterUrl
    val context = LocalContext.current
    // A game that came through its page has it here already; otherwise it changes once it can be shown.
    var ready by remember(poster) { mutableStateOf(poster != null && SingletonImageLoader.get(context).memoryCache?.get(MemoryCache.Key(poster)) != null) }
    LaunchedEffect(poster) {
        if (poster != null && !ready) ready = context.imageLoader.execute(posterRequest(context, poster)) is SuccessResult
    }
    val cover = scene.gallery.firstOrNull()
    return when {
        lying -> (scene.store?.heroUrl ?: scene.media?.backdropUrl ?: cover)?.let { JobPicture(it, lying = true) }
        ready && poster != null -> JobPicture(poster, lying = false)
        else -> cover?.let { JobPicture(it, lying = false, ratio = JobPicture.HEADER) }
    }
}

/** Where the art and its spread edges cross over. */
private val Seam = 30.dp

/** How far the art goes on behind the first of the words. */
private val Under = 8.dp

/** How far its lower edge runs down behind them. */
private val Tail = 210.dp

@Composable
internal fun JobArtwork(stage: JobStage, bottom: Dp, drained: Boolean, name: String, onOpen: () -> Unit) {
    val picture = stage.picture ?: return
    val reduced = rememberReducedMotion()
    val saturation by animateFloatAsState(if (drained) 0.08f else 1f, if (reduced) snap() else tween(1100, delayMillis = 260), label = "job-colour")
    val filter = if (saturation < 1f) ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(saturation) }) else null
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
        val windowHeight = maxHeight
        val room by animateDpAsState(
            (windowHeight - bottom - stage.words + Under).coerceIn(windowHeight * 0.28f, windowHeight),
            if (reduced) snap() else AccelaMotion.morph(),
            label = "job-art-room",
        )
        Crossfade(targetState = picture, animationSpec = if (reduced) snap() else tween(600), label = "job-art") { shown ->
            // The art stands still while the progress moves over it: Android keeps it drawn, and each frame only copies it.
            Box(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
                if (shown.lying) LyingArt(shown.url, name, filter) else WholeArt(shown, name, { room }, filter)
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(if (picture.lying) windowHeight else room - Under)
                .clickable(interactionSource = null, indication = null, onClickLabel = tr("Expand photos", "Ampliar fotos"), onClick = onOpen),
        )
    }
}

/** The cover, whole, as large as the room above the words allows. Its own edges fill what it leaves free. */
@Composable
private fun WholeArt(picture: JobPicture, name: String, roomOf: () -> Dp, filter: ColorFilter?) {
    val context = LocalContext.current
    val dark = MaterialTheme.colorScheme.background
    val edges = rememberCoverEdges(picture.url, tall = picture.ratio < 1f)
    val room = roomOf()
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .drawWithContent {
                drawContent()
                // Into the dark under the words.
                val end = (room + Tail).toPx()
                fun at(dp: Dp) = ((room + dp).toPx() / end).coerceIn(0f, 1f)
                drawRect(
                    Brush.verticalGradient(
                        at(-(Under + 46.dp)) to dark.copy(alpha = 0f),
                        at(-Under) to dark.copy(alpha = 0.38f),
                        at(30.dp) to dark.copy(alpha = 0.66f),
                        at(110.dp) to dark.copy(alpha = 0.87f),
                        1f to dark,
                        endY = end,
                    ),
                )
            },
    ) {
        val tall = minOf(maxWidth / picture.ratio, room)
        val wide = tall * picture.ratio
        val side = (maxWidth - wide) / 2
        val above = (room - tall) * 0.58f
        AsyncImage(
            model = remember(picture.url, context) { posterRequest(context, picture.url) },
            contentDescription = tr("Artwork of $name", "Arte de $name"),
            contentScale = ContentScale.Crop,
            colorFilter = filter,
            modifier = Modifier.align(Alignment.TopCenter).offset(y = above).size(wide, tall),
        )
        if (side > 0.dp) {
            SpreadEdge(edges?.left, SeamSide.RIGHT, Seam, Modifier.align(Alignment.TopStart).width(side + Seam).height(room), filter)
            SpreadEdge(edges?.right, SeamSide.LEFT, Seam, Modifier.align(Alignment.TopEnd).width(side + Seam).height(room), filter)
        }
        if (above > 0.dp) SpreadEdge(edges?.above, SeamSide.BOTTOM, Seam, Modifier.fillMaxWidth().height(above + Seam), filter)
        SpreadEdge(edges?.below, SeamSide.TOP, Seam, Modifier.offset(y = above + tall - Seam).fillMaxWidth().height(room - above - tall + Seam + Tail), filter)
    }
}

/** What the wide art leaves free under it, and how long it takes to turn into its spread edge there. */
private val LyingBelow = 52.dp
private val LyingSeam = 96.dp

/** The wide art over the whole window, dark on the side of the words. */
@Composable
private fun LyingArt(url: String, name: String, filter: ColorFilter?) {
    val context = LocalContext.current
    val background = MaterialTheme.colorScheme.background
    val edges = rememberCoverEdges(url, tall = false)
    Box(Modifier.fillMaxSize()) {
        AsyncImage(
            model = remember(url, context) { heroRequest(context, url) },
            contentDescription = tr("Artwork of $name", "Arte de $name"),
            contentScale = ContentScale.Crop,
            // It takes from the bottom, where the art dissolves: never from a head.
            alignment = Alignment.TopCenter,
            colorFilter = filter,
            modifier = Modifier.fillMaxSize().padding(bottom = LyingBelow),
        )
        SpreadEdge(edges?.below, SeamSide.TOP, LyingSeam, Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(LyingBelow + LyingSeam), filter, slow = true)
        Box(
            Modifier.fillMaxSize().drawBehind {
                drawRect(Brush.horizontalGradient(0f to background.copy(alpha = 0.90f), 0.42f to background.copy(alpha = 0.66f), 0.74f to Color.Transparent))
                drawRect(Brush.verticalGradient(0.55f to Color.Transparent, 1f to background.copy(alpha = 0.86f)))
            },
        )
    }
}

/**
 * The words of a job. Over its art they sit at the bottom; a game without any has Lain above (or beside) them.
 * [words] is told whether the art already says the game's name.
 */
@Composable
internal fun JobPage(ctx: StageContext, fallbackGif: Int, words: @Composable (named: Boolean) -> Unit) {
    val stage = ctx.job
    val picture = stage?.picture
    if (picture == null) {
        JobFrame(
            panorama = stage?.lying == true,
            shape = JobArt.LAIN,
            art = { m -> StageLain(gifRes = fallbackGif, modifier = m, contentScale = ContentScale.Fit) },
        ) { words(false) }
        return
    }
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = if (picture.lying) Alignment.BottomStart else Alignment.BottomCenter) {
        val width = if (picture.lying) Modifier.width(minOf(maxWidth * 0.58f, 560.dp)) else Modifier.widthIn(max = 600.dp).fillMaxWidth()
        Column(width.heightIn(max = maxHeight).verticalScroll(rememberScrollState())) {
            Box(Modifier.fillMaxWidth().onSizeChanged { stage.words = with(density) { it.height.toDp() } }) { words(picture.named) }
        }
    }
}
