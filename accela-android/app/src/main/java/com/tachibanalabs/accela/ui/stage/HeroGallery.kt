@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
)

package com.tachibanalabs.accela.ui.stage

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.carousel.CarouselState
import androidx.compose.material3.carousel.HorizontalCenteredHeroCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.tachibanalabs.accela.ui.components.PressDefaults
import com.tachibanalabs.accela.ui.components.FillFrom
import com.tachibanalabs.accela.ui.components.expressiveClickable
import com.tachibanalabs.accela.ui.components.builtAfter
import com.tachibanalabs.accela.ui.components.fillsIn
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.theme.AccelaHaptic
import com.tachibanalabs.accela.ui.theme.AccelaMotion
import com.tachibanalabs.accela.ui.theme.PillShape
import com.tachibanalabs.accela.ui.theme.readable
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion
import kotlinx.coroutines.launch

/*
 * The game's photos (cover + Steam screenshots), one language on every screen: the M3 Expressive
 * **centered hero carousel** — one large photo in focus, neighbours peeking in as masked slivers
 * that morph as you swipe. Tap the photo in focus → swipeable zoom lightbox; tap a sliver → it
 * glides to the centre. The photo in focus drives the backdrop and the cover-extracted accent.
 */

/** Carousel position shared by the photos, the counter and the pill indicator. */
@Stable
internal class HeroGalleryState(val carousel: CarouselState, initial: Int) {
    /**
     * The photo in focus, tracked from the carousel's own item geometry (the item drawn at full
     * size), which is exact for the centered-hero strategy while swiping.
     */
    var focused by mutableIntStateOf(initial)
}

@Composable
internal fun rememberHeroGalleryState(count: Int, selectedIndex: Int, onSelectMedia: (Int) -> Unit): HeroGalleryState {
    val initial = selectedIndex.coerceIn(0, (count - 1).coerceAtLeast(0))
    // Screenshots arrive after the cover (Steam appdetails): always read the latest count.
    val latestCount by rememberUpdatedState(count)
    val carousel = rememberCarouselState(initialItem = initial, itemCount = { latestCount })
    val state = remember(carousel) { HeroGalleryState(carousel, initial) }
    LaunchedEffect(state.focused, count) {
        if (count > 0 && state.focused in 0 until count && state.focused != selectedIndex) onSelectMedia(state.focused)
    }
    // Lightbox swipes change the selection from outside: follow them (never fight a live swipe).
    LaunchedEffect(selectedIndex, count) {
        if (count > 1 && selectedIndex in 0 until count && selectedIndex != state.focused && !carousel.isScrollInProgress) {
            carousel.scrollToItem(selectedIndex)
            state.focused = selectedIndex
        }
    }
    return state
}

private enum class PhotoMode { NONE, SINGLE, MANY }

/**
 * The photos themselves. [fillHeight] sizes them to the height they are given (second screen,
 * landscape); otherwise to the width. [bleed] lets the carousel run past the screen padding to the
 * edges. [minAspect] < 16:9 lets the photo grow taller instead of leaving a gap when the width is
 * what runs out.
 */
@Composable
internal fun HeroPhotos(
    state: HeroGalleryState,
    images: List<String>,
    title: String,
    fallbackRes: Int,
    placeholder: Color,
    onOpenImage: (Int) -> Unit,
    bleed: Dp,
    fillHeight: Boolean,
    modifier: Modifier = Modifier,
    peek: Dp = 44.dp,
    minAspect: Float = 16f / 9f,
    /** First and last photo stop at the screen padding (in line with the title) instead of the edge. */
    alignEnds: Boolean = false,
) {
    val c = MaterialTheme.colorScheme
    val context = LocalContext.current
    val reduced = rememberReducedMotion()
    val scope = rememberCoroutineScope()
    val shape = StagePhotoShape
    val itemSpacing = 8.dp
    val tile = placeholder.copy(alpha = 0.10f).compositeOver(c.surfaceContainerLow.copy(alpha = 0.55f))
    val photo: @Composable (String) -> Unit = { url ->
        Box(modifier = Modifier.fillMaxSize().background(tile)) {
            AsyncImage(
                model = remember(url, context) { ImageRequest.Builder(context).data(url).crossfade(260).build() },
                contentDescription = tr("Photo of $title", "Foto de $title"),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
    BoxWithConstraints(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val boxWidth = maxWidth
        val boxHeight = maxHeight
        val mode = when (images.size) {
            0 -> PhotoMode.NONE
            1 -> PhotoMode.SINGLE
            else -> PhotoMode.MANY
        }
        // The cover is there at once; when Steam's screenshots land, the single card opens up into
        // the carousel instead of being swapped for it.
        AnimatedContent(
            targetState = mode,
            transitionSpec = {
                if (reduced) {
                    fadeIn(tween(90)) togetherWith fadeOut(tween(60))
                } else {
                    (fadeIn(tween(320)) togetherWith fadeOut(tween(220, delayMillis = 120)))
                        .using(SizeTransform(clip = false) { _, _ -> AccelaMotion.morph() })
                }
            },
            contentAlignment = Alignment.Center,
            label = "hero-photos",
        ) { shown ->
            when (shown) {
                PhotoMode.NONE -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (fillHeight) Modifier.height(boxHeight) else Modifier.aspectRatio(16f / 9f)),
                    contentAlignment = Alignment.Center,
                ) {
                    StageLain(gifRes = fallbackRes, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                }
                PhotoMode.SINGLE -> {
                    val natural = boxWidth * (9f / 16f)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (fillHeight) minOf(boxWidth / minAspect, boxHeight) else natural)
                            .expressiveClickable(pressedScale = PressDefaults.Row, onClickLabel = tr("Expand", "Ampliar"), shape = shape) { onOpenImage(0) }
                            .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)), shape),
                    ) { images.firstOrNull()?.let { photo(it) } }
                }
                PhotoMode.MANY -> {
                    val (heroWidth, heroHeight) = heroPhotoSize(
                        widthDp = (boxWidth + bleed * 2).value,
                        heightDp = if (fillHeight) boxHeight.value else Float.MAX_VALUE,
                        peekDp = peek.value,
                        spacingDp = itemSpacing.value,
                        minAspect = minAspect,
                    )
                    HorizontalCenteredHeroCarousel(
                        state = state.carousel,
                        preferredItemWidth = heroWidth.dp,
                        itemSpacing = itemSpacing,
                        maxSmallItemWidth = peek,
                        contentPadding = PaddingValues(horizontal = if (alignEnds) bleed else 0.dp),
                        modifier = Modifier.bleedHorizontally(bleed).height(heroHeight.dp),
                    ) { index ->
                        val info = carouselItemDrawInfo
                        val isHero by remember(info) {
                            derivedStateOf { info.maxSize > 0f && info.size >= info.maxSize * 0.92f }
                        }
                        LaunchedEffect(isHero) { if (isHero) state.focused = index }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .maskClip(shape)
                                .maskBorder(BorderStroke(1.dp, Color.White.copy(alpha = if (isHero) 0.16f else 0.08f)), shape)
                                .expressiveClickable(
                                    pressedScale = PressDefaults.Row,
                                    onClickLabel = if (isHero) tr("Expand", "Ampliar") else tr("Show", "Mostrar"),
                                ) {
                                    if (isHero) onOpenImage(index) else scope.launch { state.carousel.animateScrollToItem(index) }
                                },
                        ) { images.getOrNull(index)?.let { photo(it) } }
                    }
                }
            }
        }
    }
}

/** "3 / 9", the number rolling in the direction of the swipe. */
@Composable
internal fun PhotoCounter(focused: Int, count: Int, colors: StageColors, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    Surface(
        modifier = modifier,
        shape = PillShape,
        color = c.surfaceContainerHigh.copy(alpha = 0.72f),
        contentColor = c.onSurface,
    ) {
        Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            AnimatedContent(
                targetState = focused.coerceIn(0, (count - 1).coerceAtLeast(0)) + 1,
                transitionSpec = {
                    val dir = if (targetState > initialState) 1 else -1
                    (slideInVertically(motion.fastSpatialSpec()) { it * dir } + fadeIn(motion.fastEffectsSpec()))
                        .togetherWith(slideOutVertically(motion.fastSpatialSpec()) { -it * dir } + fadeOut(motion.fastEffectsSpec()))
                },
                label = "gallery-counter",
            ) { n ->
                Text(
                    text = "$n",
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold,
                    color = colors.accent.readable(),
                )
            }
            Text(
                text = " / $count",
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                color = c.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun PhotoPills(state: HeroGalleryState, count: Int, colors: StageColors, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    GalleryPills(
        count = count,
        selected = state.focused.coerceIn(0, (count - 1).coerceAtLeast(0)),
        accent = colors.accent,
        onSelect = { i -> scope.launch { state.carousel.animateScrollToItem(i) } },
        modifier = modifier,
    )
}

/** Small tonal pill with a direction ("About ⌄", "Photos ⌃"): glides within the scene. */
@Composable
internal fun GlidePill(label: String, icon: ImageVector = Icons.Rounded.ExpandMore, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .expressiveClickable(pressedScale = PressDefaults.Chip, haptic = AccelaHaptic.Expand, shape = PillShape, onClick = onClick)
            .background(c.surfaceContainerHigh.copy(alpha = 0.78f))
            .height(40.dp)
            .padding(start = 16.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = c.onSurface, maxLines = 1)
        Spacer(Modifier.width(2.dp))
        Icon(icon, contentDescription = null, tint = c.onSurface, modifier = Modifier.size(20.dp))
    }
}

/**
 * Phone gallery: "Gallery · n / N" header with the expand button, the photos and the pills.
 * [bleed] lets the portrait carousel run edge to edge; [fillHeight] is the landscape split.
 */
@Composable
internal fun PhoneGallery(
    images: List<String>,
    fallbackRes: Int,
    title: String,
    selectedIndex: Int,
    ctx: StageContext,
    bleed: Dp,
    fillHeight: Boolean,
) {
    if (!builtAfter(3)) return
    val c = MaterialTheme.colorScheme
    val count = images.size
    val state = rememberHeroGalleryState(count, selectedIndex, ctx.onSelectMedia)
    Row(modifier = Modifier.fillsIn(order = 3).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = tr("Gallery", "Galeria"),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = c.onBackground,
            modifier = Modifier.weight(1f),
        )
        if (count > 1) PhotoCounter(state.focused, count, ctx.colors)
        if (count > 0) {
            Spacer(Modifier.width(4.dp))
            IconButton(onClick = { ctx.onOpenImage(state.focused.coerceIn(0, count - 1)) }) {
                Icon(
                    Icons.Rounded.OpenInFull,
                    contentDescription = tr("Expand photos", "Ampliar fotos"),
                    tint = c.onSurface,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    // In landscape the parent Column hands down the remaining height; leave room for the pills.
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val room = if (count > 1) maxHeight - 34.dp else maxHeight
        val byWidth = (if (count > 1) maxWidth + bleed * 2 - (44.dp + 8.dp) * 2 else maxWidth) * (9f / 16f)
        Column(modifier = Modifier.fillMaxWidth()) {
            HeroPhotos(
                state = state,
                images = images,
                title = title,
                fallbackRes = fallbackRes,
                placeholder = ctx.colors.target,
                onOpenImage = ctx.onOpenImage,
                bleed = bleed,
                fillHeight = fillHeight,
                modifier = Modifier.fillsIn(order = 3, from = FillFrom.END).then(if (fillHeight) Modifier.height(minOf(room, byWidth).coerceAtLeast(1.dp)) else Modifier),
            )
            if (count > 1) {
                Spacer(Modifier.height(10.dp))
                Box(modifier = Modifier.fillsIn(order = 5).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    PhotoPills(state, count, ctx.colors)
                }
            }
        }
    }
}

/** Lets a child run past its parent's horizontal padding by [bleed] on each side (edge to edge). */
private fun Modifier.bleedHorizontally(bleed: Dp): Modifier =
    if (bleed <= 0.dp) this.fillMaxWidth() else this.layout { measurable, constraints ->
        val extra = (bleed * 2).roundToPx()
        val width = constraints.maxWidth + extra
        val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
        layout(constraints.maxWidth, placeable.height) { placeable.place(-extra / 2, 0) }
    }
