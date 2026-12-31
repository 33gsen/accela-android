@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.tachibanalabs.accela.ui.stage

import com.tachibanalabs.accela.ui.components.expressiveClickable
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.theme.readable
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

/**
 * Fullscreen image lightbox: **swipe left/right between photos** (wraps around like the arrows),
 * pinch-to-zoom, pan while zoomed and double-tap zoom (centred on the tapped point). Rendered as
 * an in-window overlay (never a Dialog) so it works inside the Companion's Presentation window on
 * the Thor and on the phone's amplified detail.
 *
 * Gesture contract: at scale ≈ 1 a one-finger horizontal drag belongs to the pager (pages);
 * two fingers always zoom; once zoomed, a one-finger drag pans the enlarged image and paging is
 * disabled until the image is back to 1× (pinch out / double-tap). Zoom resets on page change.
 *
 * [onIndexChange] reports the photo in view so the host can keep its accent/backdrop/gallery in
 * step with the lightbox.
 */
@Composable
fun ImageLightbox(
    title: String,
    images: List<String>,
    initialIndex: Int,
    accent: Color,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onIndexChange: (Int) -> Unit = {},
) {
    if (images.isEmpty()) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reduced = rememberReducedMotion()
    val motion = MaterialTheme.motionScheme
    val count = images.size
    val latestOnIndexChange by rememberUpdatedState(onIndexChange)

    var index by remember { mutableIntStateOf(initialIndex.coerceIn(0, count - 1)) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    // Read in composition only through this derived flag, so pinching doesn't recompose per frame.
    val canPage by remember { derivedStateOf { GalleryPaging.swipePages(scale) } }

    fun reset() {
        scale = 1f
        offset = Offset.Zero
    }

    fun clampOffset(candidate: Offset, nextScale: Float): Offset {
        if (boxSize.width == 0 || boxSize.height == 0) return Offset.Zero
        val maxX = (boxSize.width * (nextScale - 1f)) / 2f
        val maxY = (boxSize.height * (nextScale - 1f)) / 2f
        return Offset(candidate.x.coerceIn(-maxX, maxX), candidate.y.coerceIn(-maxY, maxY))
    }

    // The Companion lives in an Android Presentation window, which provides no
    // OnBackPressedDispatcherOwner; only register BackHandler when the host has one.
    if (LocalOnBackPressedDispatcherOwner.current != null) {
        BackHandler { onDismiss() }
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.97f))
            // Claims the hit test so taps on the overlay chrome never reach the focus screen behind
            // (also on the Thor's Presentation, which has no opaque stage under the lightbox).
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        // The screenshots can arrive while the lightbox is open: rebuild the looping pager for the
        // new count, keeping the photo in view.
        key(count) {
            val pagerState = rememberPagerState(initialPage = GalleryPaging.startPage(index, count)) {
                GalleryPaging.virtualPageCount(count)
            }
            LaunchedEffect(pagerState) {
                snapshotFlow { pagerState.currentPage }.collect { page ->
                    val i = GalleryPaging.wrap(page, count)
                    if (i != index) {
                        index = i
                        reset()
                        latestOnIndexChange(i)
                    }
                }
            }
            val goTo: (Int) -> Unit = { virtualPage ->
                reset()
                scope.launch {
                    if (reduced) pagerState.scrollToPage(virtualPage) else pagerState.animateScrollToPage(virtualPage)
                }
            }

            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(start = 8.dp),
                    )
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color.White.copy(alpha = 0.12f),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AnimatedContent(
                                targetState = index + 1,
                                transitionSpec = {
                                    val dir = if (targetState > initialState) 1 else -1
                                    (slideInVertically(motion.fastSpatialSpec()) { it * dir } + fadeIn(motion.fastEffectsSpec()))
                                        .togetherWith(slideOutVertically(motion.fastSpatialSpec()) { -it * dir } + fadeOut(motion.fastEffectsSpec()))
                                },
                                label = "lightbox-counter",
                            ) { n ->
                                Text(
                                    text = "$n",
                                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.Bold,
                                    color = accent.readable(),
                                )
                            }
                            Text(
                                text = " / $count",
                                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                color = Color.White.copy(alpha = 0.78f),
                            )
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = tr("Close image", "Fechar imagem"), tint = Color.White)
                    }
                }

                HorizontalPager(
                    state = pagerState,
                    // Paging only while not zoomed; zoomed drags pan the image instead.
                    userScrollEnabled = count > 1 && canPage,
                    beyondViewportPageCount = 1,
                    pageSpacing = 16.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clipToBounds()
                        .onSizeChanged { boxSize = it },
                ) { page ->
                    val url = images[GalleryPaging.wrap(page, count)]
                    val isCurrent = page == pagerState.currentPage
                    var loaded by remember(url) { mutableStateOf(false) }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            // Depth while swiping: neighbours sit slightly back and dimmer.
                            .graphicsLayer {
                                val off = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction)
                                    .absoluteValue.coerceIn(0f, 1f)
                                val s = 1f - 0.08f * off
                                scaleX = s
                                scaleY = s
                                alpha = 1f - 0.45f * off
                            }
                            .pointerInput(url) {
                                detectTapGestures(
                                    onDoubleTap = { tap ->
                                        if (scale > GalleryPaging.ZOOM_EPSILON) {
                                            reset()
                                        } else {
                                            // Zoom into the tapped point (it stays under the finger).
                                            val target = 2.6f
                                            val center = Offset(size.width / 2f, size.height / 2f)
                                            scale = target
                                            offset = clampOffset((tap - center) * (1f - target), target)
                                        }
                                    },
                                )
                            }
                            .pointerInput(url) {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                    do {
                                        val event = awaitPointerEvent()
                                        val fingers = event.changes.count { it.pressed }
                                        // One finger at 1× is left untouched for the pager (swipe =
                                        // next/previous). Two fingers zoom; zoomed drags pan.
                                        if (fingers >= 2 || !GalleryPaging.swipePages(scale)) {
                                            val zoom = event.calculateZoom()
                                            val pan = event.calculatePan()
                                            val next = (scale * zoom).coerceIn(1f, 5f)
                                            if (next <= GalleryPaging.ZOOM_EPSILON) {
                                                scale = 1f
                                                offset = Offset.Zero
                                            } else {
                                                scale = next
                                                offset = clampOffset(offset + pan, next)
                                            }
                                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                                        }
                                    } while (event.changes.any { it.pressed })
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        AsyncImage(
                            model = remember(url, context) {
                                ImageRequest.Builder(context).data(url).crossfade(180).build()
                            },
                            contentDescription = tr("Game artwork", "Arte do jogo"),
                            contentScale = ContentScale.Fit,
                            onSuccess = { loaded = true },
                            onError = { loaded = true },
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    if (isCurrent) {
                                        scaleX = scale
                                        scaleY = scale
                                        translationX = offset.x
                                        translationY = offset.y
                                    }
                                },
                        )
                        if (!loaded) LoadingIndicator(color = accent.readable())
                    }
                }

                if (count > 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        IconButton(onClick = { goTo(pagerState.targetPage - 1) }) {
                            Icon(Icons.Rounded.ChevronLeft, contentDescription = tr("Previous image", "Imagem anterior"), tint = Color.White)
                        }
                        GalleryPills(
                            count = count,
                            selected = index,
                            accent = accent,
                            idle = Color.White.copy(alpha = 0.34f),
                            onSelect = { i -> goTo(GalleryPaging.pageForIndex(pagerState.currentPage, i, count)) },
                            modifier = Modifier.padding(horizontal = 8.dp),
                        )
                        IconButton(onClick = { goTo(pagerState.targetPage + 1) }) {
                            Icon(Icons.Rounded.ChevronRight, contentDescription = tr("Next image", "Próxima imagem"), tint = Color.White)
                        }
                    }
                }
            }
        }
    }
}

/**
 * M3 Expressive page indicator: the active photo is an elongated accent pill, the others small
 * dots; width and colour animate as the selection moves. Shared by the lightbox, the phone
 * carousel and the Thor/Companion pager. Shows at most [maxVisible] marks.
 */
@Composable
internal fun GalleryPills(
    count: Int,
    selected: Int,
    accent: Color,
    modifier: Modifier = Modifier,
    idle: Color = Color.White.copy(alpha = 0.30f),
    maxVisible: Int = 12,
    onSelect: ((Int) -> Unit)? = null,
) {
    if (count <= 1) return
    val motion = MaterialTheme.motionScheme
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        (0 until count).take(maxVisible).forEach { i ->
            val active = i == selected
            val w by animateDpAsState(if (active) 22.dp else 6.dp, motion.fastSpatialSpec(), label = "pill-w")
            val color by animateColorAsState(if (active) accent else idle, motion.fastEffectsSpec(), label = "pill-c")
            val label = tr("Photo ${i + 1} of $count", "Foto ${i + 1} de $count")
            Box(
                modifier = Modifier
                    .semantics {
                        contentDescription = label
                        this.selected = active
                    }
                    // Generous touch target around a small mark.
                    .then(if (onSelect != null) Modifier.expressiveClickable { onSelect(i) } else Modifier)
                    .padding(vertical = 8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(w)
                        .height(6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(color),
                )
            }
        }
    }
}
