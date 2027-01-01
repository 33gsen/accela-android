package com.tachibanalabs.accela.ui.home

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.paddingFromBaseline
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Dimension
import coil3.size.Size
import com.tachibanalabs.accela.data.discover.DiscoverGame
import com.tachibanalabs.accela.data.discover.DiscoverPick
import com.tachibanalabs.accela.ui.community.rankLabel
import com.tachibanalabs.accela.ui.components.AccelaWordmark
import com.tachibanalabs.accela.ui.components.CardArt
import com.tachibanalabs.accela.ui.components.CardLook
import com.tachibanalabs.accela.ui.components.DockDimens
import com.tachibanalabs.accela.ui.components.LainGif
import com.tachibanalabs.accela.ui.components.LainGifs
import com.tachibanalabs.accela.ui.components.LocalSideInsets
import com.tachibanalabs.accela.ui.components.OriginTracker
import com.tachibanalabs.accela.ui.components.PressDefaults
import com.tachibanalabs.accela.ui.components.accelaTopInset
import com.tachibanalabs.accela.ui.components.expressiveClickable
import com.tachibanalabs.accela.ui.components.isSingleScreen
import com.tachibanalabs.accela.ui.components.rememberOriginCard
import com.tachibanalabs.accela.ui.components.surfaceVisible
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.stage.GameMediaRepository
import com.tachibanalabs.accela.ui.state.RecentZip
import com.tachibanalabs.accela.ui.state.formatBytes
import com.tachibanalabs.accela.ui.theme.LocalAccelaColors
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Enough pages to never reach an end by hand. */
private const val LAPS = 200
private const val GAME_MS = 7_000L
private const val LAIN_MS = 3_000L

/** Where things are on the banner (JVM-tested): Lain is the first page, the games come round after her. */
internal object BannerMath {
    fun pages(games: Int): Int = 1 + games * LAPS

    /** Which of the [games] is on a [page] after the first. */
    fun gameAt(page: Int, games: Int): Int = (page - 1).mod(games)

    /** How long the banner stays on a [page] by itself. With a single game it goes to it and stays there. */
    fun stays(page: Int, games: Int): Long = when {
        page == 0 -> LAIN_MS
        games > 1 -> GAME_MS
        else -> Long.MAX_VALUE
    }

    /** 0 = on Lain, 1 = on a game. */
    fun travel(position: Float): Float = position.coerceIn(0f, 1f)

    /**
     * Where the games end. On Lain's page the banner ends at [lain]; a game's art goes on down to [wanted], and the
     * shelves step back that much. The title of the first shelf, [above] from the shelf's top and [line] high, is
     * then either whole over the dock or whole behind it: never cut by its edge, nor by its round corner, which only
     * covers the title from [corner] down.
     */
    fun gamesEnd(lain: Float, wanted: Float, least: Float, above: Float, line: Float, dockTop: Float, corner: Float): Float {
        val lowest = dockTop - line - above
        return when {
            wanted <= lowest -> wanted
            lowest >= lain + least -> lowest
            else -> maxOf(lain + least, dockTop + corner - above)
        }
    }
}

private val PagerState.position: Float get() = currentPage + currentPageOffsetFraction
private val PagerState.travel: Float get() = BannerMath.travel(position)

/**
 * The large part of Home. The app opens on Lain, with the two ways to start; after a moment, or a swipe, come
 * the games of the moment. On the way the wordmark goes up to its corner.
 */
@Composable
internal fun HomeBanner(
    picks: List<DiscoverPick>,
    pager: PagerState,
    sides: PaddingValues,
    landscape: Boolean,
    width: Dp,
    height: Dp,
    gifs: Boolean,
    recent: RecentZip?,
    list: LazyListState,
    open: Boolean,
    origin: OriginTracker,
    onOpen: (DiscoverGame) -> Unit,
    onPickZip: () -> Unit,
    onRecentZip: (RecentZip) -> Unit,
    onSearch: () -> Unit,
) {
    val reduced = rememberReducedMotion()
    val visible = surfaceVisible()
    // The list of recent zips is open: nothing moves away under it.
    var choosing by remember { mutableStateOf(false) }
    // New games of the day: back to the hottest one.
    val names = picks.map { it.game.appId }
    var shown by remember { mutableStateOf(names) }
    LaunchedEffect(names) {
        if (names != shown) {
            shown = names
            if (pager.currentPage > 0) pager.scrollToPage(1)
        }
    }
    val inSight by remember(list) { derivedStateOf { list.firstVisibleItemIndex == 0 } }
    // What its page says is asked for while the game is on screen, so the page has it when it opens.
    LaunchedEffect(pager.settledPage, visible, inSight, names) {
        if (!visible || !inSight || pager.settledPage == 0 || picks.isEmpty()) return@LaunchedEffect
        delay(900)
        GameMediaRepository.load(picks[BannerMath.gameAt(pager.settledPage, picks.size)].game.appId)
    }
    LaunchedEffect(visible, inSight, reduced, names, open, choosing) {
        if (!visible || !inSight || reduced || open || choosing || picks.isEmpty()) return@LaunchedEffect
        while (true) {
            val page = pager.settledPage
            val moved = withTimeoutOrNull(BannerMath.stays(page, picks.size)) {
                snapshotFlow { pager.isScrollInProgress || pager.settledPage != page }.first { it }
            }
            if (moved != null) {
                // Somebody is turning the page by hand: the time starts again where it stops.
                snapshotFlow { pager.isScrollInProgress }.first { !it }
                continue
            }
            try {
                pager.animateScrollToPage(page + 1, animationSpec = tween(780, easing = FastOutSlowInEasing))
            } catch (touched: CancellationException) {
                // A finger on the way takes over the page and the turn ends there: it is tried again, not given up.
                currentCoroutineContext().ensureActive()
            }
        }
    }
    val onGames by remember(pager) { derivedStateOf { pager.position >= 1f } }
    val places = remember { BannerPlaces() }
    val lain: @Composable (Modifier) -> Unit = { modifier ->
        LainPage(landscape, gifs, recent, pager, places, sides, modifier, { choosing = it }, onPickZip, onRecentZip, onSearch)
    }
    // Where Lain's page ends, and where the games do, from the top of the window.
    val top = topInset()
    val lainEnd = if (landscape) (height * 0.62f).coerceIn(210.dp, 420.dp) else top + UprightTop + uprightArt(width, height) + 34.dp
    val gamesEnd = BannerMath.gamesEnd(
        lain = lainEnd.value,
        wanted = if (landscape) (height * 0.75f).coerceAtMost(520.dp).value else lainEnd.value + UPRIGHT_MORE,
        least = LEAST_MORE,
        above = ShelfTitleTop.value,
        line = with(LocalDensity.current) { SHELF_TITLE_SP.sp.toDp().value },
        dockTop = dockTop(height).value,
        corner = DOCK_CORNER,
    ).dp
    // Lying down the art doesn't stop where the shelves begin: it goes on behind them, to the end of the window.
    val artEnd = if (landscape) maxOf(gamesEnd, height) else gamesEnd
    Box(
        modifier = Modifier
            .fillMaxWidth()
            // The pages keep their size: it is the shelves that step back as the first game comes in.
            .layout { measurable, constraints ->
                val placed = measurable.measure(constraints)
                layout(placed.width, lerp(lainEnd, gamesEnd, pager.travel).roundToPx()) { placed.place(0, 0) }
            }
            .height(artEnd)
            .onGloballyPositioned { places.banner = it },
    ) {
        if (landscape) {
            HorizontalPager(state = pager, beyondViewportPageCount = 1, verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxSize()) { page ->
                if (page == 0) lain(Modifier.fillMaxWidth().height(lainEnd)) else HeroPage(picks[BannerMath.gameAt(page, picks.size)], pager, page, sides, gamesEnd, artEnd, origin, onOpen)
            }
        } else {
            UprightHero(picks, pager, sides, minOf(width, uprightArt(width, height) * POSTER_RATIO), top + UprightTop, lainEnd, origin, onOpen, lain)
        }
        // Upright the art goes up to the top of the window, whatever its colour is.
        val under = if (landscape || picks.isEmpty()) null else picks[BannerMath.gameAt(pager.currentPage.coerceAtLeast(1), picks.size)].game.tallArt
        val ink = rememberMarkInk(under)
        Mark(
            height = if (landscape) 30.dp else 34.dp,
            ink = { ink.value },
            modifier = Modifier
                .accelaTopInset()
                .padding(sides)
                .padding(top = if (landscape) 16.dp else 14.dp)
                .offset(x = (-6).dp)
                .onGloballyPositioned { places.smallMark = places.of(it) }
                .graphicsLayer { alpha = if (pager.travel >= 1f) 1f else 0f }
                .then(if (onGames) Modifier else Modifier.clearAndSetSemantics { }),
        )
        Travellers(pager, places, { ink.value }, Modifier.matchParentSize())
    }
}

// ---------------------------------------------------------------------------------------------
// Lain's page
// ---------------------------------------------------------------------------------------------

/** Where the wordmark is on Lain's page and in the corner, on the banner itself. */
private class BannerPlaces {
    var banner: LayoutCoordinates? = null
    var bigMark: Rect? by mutableStateOf(null)
    var smallMark: Rect? by mutableStateOf(null)

    fun of(coords: LayoutCoordinates): Rect? = banner?.takeIf { it.isAttached && coords.isAttached }?.localBoundingBoxOf(coords, clipBounds = false)

    /** Of something on Lain's page as if the page had not moved. */
    fun atRest(coords: LayoutCoordinates, pager: PagerState): Rect? =
        of(coords)?.let { it.translate((banner?.size?.width ?: 0) * pager.position, 0f) }
}

/** The first page: Lain, the name, and how to start. */
@Composable
private fun LainPage(
    landscape: Boolean,
    gifs: Boolean,
    recent: RecentZip?,
    pager: PagerState,
    places: BannerPlaces,
    sides: PaddingValues,
    modifier: Modifier,
    onChoosing: (Boolean) -> Unit,
    onPickZip: () -> Unit,
    onRecentZip: (RecentZip) -> Unit,
    onSearch: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    // What travels is drawn over the pages while it does.
    val stays = Modifier.graphicsLayer { alpha = if (pager.position <= 0f) 1f else 0f }
    val mark: @Composable (Dp) -> Unit = { AccelaWordmark(height = it, modifier = Modifier.onGloballyPositioned { at -> places.bigMark = places.atRest(at, pager) }.then(stays)) }
    // Out of the wordmark's way before it gets here.
    val leaves = Modifier.graphicsLayer { alpha = (1f - pager.travel * 3.5f).coerceIn(0f, 1f) }
    val words: @Composable () -> Unit = {
        Text(
            modifier = leaves,
            text = tr("Download a game", "Baixe um jogo"),
            style = MaterialTheme.typography.headlineSmall.copy(fontSize = 26.sp, lineHeight = 32.sp, letterSpacing = (-0.3).sp),
            color = c.onBackground,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = tr("Pick a .zip or search for a title to get started.", "Escolha um .zip ou busque um título para começar."),
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 21.sp),
            color = c.onSurfaceVariant,
            modifier = leaves,
        )
    }
    val zip: @Composable (Modifier) -> Unit = { size ->
        ZipMenu(recent, onChoosing, onPickZip, onRecentZip, size) { choose ->
            Button(onClick = choose, modifier = Modifier.fillMaxSize().then(leaves)) {
                Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(tr("Choose .zip", "Escolher .zip"), style = MaterialTheme.typography.labelLarge.copy(fontSize = 16.sp), maxLines = 1)
            }
        }
    }
    val search: @Composable (Modifier) -> Unit = { size ->
        FilledTonalButton(onClick = onSearch, modifier = size.then(leaves), contentPadding = PaddingValues(horizontal = 12.dp)) {
            Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(tr("Search games", "Buscar jogos"), style = MaterialTheme.typography.labelLarge.copy(fontSize = 16.sp), maxLines = 1, softWrap = false)
        }
    }
    if (landscape) {
        Row(
            modifier = modifier.padding(sides).padding(top = 14.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(0.9f), horizontalAlignment = Alignment.CenterHorizontally) {
                LainGif(LainGifs.MAIN, Modifier.weight(1f, fill = false).fillMaxWidth().height(300.dp), animated = gifs)
                Spacer(Modifier.height(4.dp))
                mark(30.dp)
            }
            Column(modifier = Modifier.weight(1.1f)) {
                words()
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    zip(Modifier.weight(1f, fill = false).widthIn(max = 230.dp).fillMaxWidth().height(52.dp))
                    search(Modifier.weight(1f, fill = false).widthIn(max = 230.dp).fillMaxWidth().height(52.dp))
                }
            }
        }
        return
    }
    Column(modifier = modifier.padding(sides).padding(bottom = 36.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        LainGif(LainGifs.MAIN, Modifier.weight(1f, fill = false).fillMaxWidth().height(300.dp), animated = gifs)
        Spacer(Modifier.height(6.dp))
        mark(40.dp)
        Spacer(Modifier.height(26.dp))
        Column(modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth()) {
            words()
            Spacer(Modifier.height(18.dp))
            zip(Modifier.fillMaxWidth().height(56.dp))
            Spacer(Modifier.height(12.dp))
            search(Modifier.fillMaxWidth().height(56.dp))
        }
    }
}

/** The wordmark between Lain's page and the corner. Only drawn, and only on the way. */
@Composable
private fun Travellers(pager: PagerState, places: BannerPlaces, ink: () -> Color, modifier: Modifier) {
    val moving by remember(pager) { derivedStateOf { pager.position > 0f && pager.position < 1f } }
    if (!moving) return
    val big = places.bigMark ?: return
    val small = places.smallMark ?: return
    Box(modifier = modifier.clearAndSetSemantics { }) {
        Mark(
            height = with(LocalDensity.current) { big.height.toDp() },
            // It takes on the tone it needs up there as the cover comes in under it.
            ink = { ink().let { it.copy(alpha = it.alpha * pager.travel) } },
            modifier = Modifier.graphicsLayer {
                val at = lerp(big, small, pager.travel)
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = at.height / big.height
                scaleY = scaleX
                translationX = at.left
                translationY = at.top
            },
        )
    }
}

/** The wordmark, with [ink] over its own colours as far as its alpha says. */
@Composable
private fun Mark(height: Dp, ink: () -> Color, modifier: Modifier) {
    Box(
        modifier = modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(ink(), blendMode = BlendMode.SrcAtop)
            },
    ) { AccelaWordmark(height = height) }
}

@Composable
private fun rememberMarkInk(url: String?): State<Color> {
    val known = rememberCoverEdges(url, tall = true)
    // Between two covers it keeps the last tone.
    var last by remember { mutableStateOf(MarkInk.ROSE) }
    LaunchedEffect(url, known) { if (url == null) last = MarkInk.ROSE else if (known != null) last = known.ink }
    val target = if (last == MarkInk.ROSE) last.color.copy(alpha = 0f) else last.color
    return animateColorAsState(target, if (rememberReducedMotion()) snap() else tween(420), label = "mark-ink")
}

// ---------------------------------------------------------------------------------------------
// The games
// ---------------------------------------------------------------------------------------------

/** From the top of the window to Lain's page, or to where a game's art may begin: room for the wordmark. */
private val UprightTop = 58.dp
private const val POSTER_RATIO = 2f / 3f

/** How much further down the games go than Lain's page: at the least, and upright where the window has the room. */
private const val LEAST_MORE = 28f
private const val UPRIGHT_MORE = 64f

/** How far down the dock's round corner still shows what is behind it, at the shelves' margin. */
private const val DOCK_CORNER = 20f

/** Upright a game's art comes a little closer than the window is wide. Its name still fits. */
private const val CLOSER = 1.04f

/** On a wide upright window (a tablet, an open foldable) the art stops growing before it takes the shelves away. */
private fun uprightArt(width: Dp, height: Dp): Dp = minOf(width / POSTER_RATIO, height * 0.70f)

/** The same room as [accelaTopInset]. */
@Composable
private fun topInset(): Dp {
    val bars = WindowInsets.statusBars
    return (if (isSingleScreen()) bars.union(WindowInsets.displayCutout) else bars).asPaddingValues().calculateTopPadding()
}

/** The dock's upper edge when it is on screen; with the rail there is nothing at the bottom. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun dockTop(height: Dp): Dp {
    if (LocalSideInsets.current.rail.calculateStartPadding(LocalLayoutDirection.current) >= DockDimens.RailWidth) return height
    return height - WindowInsets.navigationBarsIgnoringVisibility.asPaddingValues().calculateBottomPadding() - DockDimens.Margin - DockDimens.BarHeight
}

/**
 * Upright: the large art again, in the shape the studio drew for a standing window. It is shown whole, as
 * wide as the window; cutting the lying art to this shape would cut whoever is on it. It brings the game's
 * name along, so nothing repeats it.
 */
@Composable
private fun UprightHero(
    picks: List<DiscoverPick>,
    pager: PagerState,
    sides: PaddingValues,
    /** How wide the art would be standing whole in the window. */
    art: Dp,
    /** Where Lain's page begins, and the art at the earliest. */
    top: Dp,
    lainEnd: Dp,
    origin: OriginTracker,
    onOpen: (DiscoverGame) -> Unit,
    lain: @Composable (Modifier) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    Box(modifier = Modifier.fillMaxSize()) {
        HorizontalPager(state = pager, beyondViewportPageCount = 1, verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxSize()) { page ->
            if (page == 0) lain(Modifier.fillMaxWidth().padding(top = top).height(lainEnd - top))
            else UprightHeroPage(picks[BannerMath.gameAt(page, picks.size)], pager, page, sides, art, top, origin, onOpen)
        }
        // It stays while the games go by.
        if (picks.isNotEmpty()) Text(
            text = trendingTitle(),
            style = MaterialTheme.typography.headlineSmall.copy(fontSize = 26.sp, lineHeight = 32.sp, letterSpacing = (-0.3).sp),
            color = c.onBackground,
            maxLines = 1,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(sides)
                .paddingFromBaseline(bottom = Baseline)
                .graphicsLayer { alpha = (pager.travel * 2f - 1f).coerceIn(0f, 1f) }
                .semantics { heading() },
        )
    }
}

/** Where the art and what goes on above it cross over. */
private val Seam = 28.dp

/** The end of a standing page, [height] high: into the dark under the words, over the dock. */
private fun Density.intoTheDark(height: Float, dark: Color): Array<Pair<Float, Color>> = arrayOf(
    1f - 190.dp.toPx() / height to dark.copy(alpha = 0f),
    1f - 60.dp.toPx() / height to dark.copy(alpha = 0.66f),
    1f - 22.dp.toPx() / height to dark.copy(alpha = 0.90f),
    1f to dark,
)

/** Lying down: how much of the window is art before its lower edge is spread over the rest. */
private const val HERO_ART = 0.80f

/** And there the crossing is long: whoever is on the art is often cut by its lower edge. */
private val HeroSeam = 96.dp

/** How far the art lags behind its page. */
private const val DRIFT = 0.28f

/** From the end of the art up to the line everything on it is written on. */
private val Baseline = 26.dp

internal fun trendingTitle(): String = tr("Trending now", "Em alta agora")

private val DiscoverGame.tallArt: String get() = posterUrl ?: headerUrl

@Composable
private fun UprightHeroPage(
    pick: DiscoverPick,
    pager: PagerState,
    page: Int,
    sides: PaddingValues,
    art: Dp,
    top: Dp,
    origin: OriginTracker,
    onOpen: (DiscoverGame) -> Unit,
) {
    val context = LocalContext.current
    val reduced = rememberReducedMotion()
    val dark = MaterialTheme.colorScheme.background
    val clear = dark.copy(alpha = 0f)
    val game = pick.game
    val card = rememberOriginCard(origin, CardLook(corner = 0.dp))
    fun offset() = (pager.currentPage - page + pager.currentPageOffsetFraction).coerceIn(-1f, 1f)
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .expressiveClickable(pressedScale = PressDefaults.Row, onClickLabel = tr("Open ${game.name}", "Abrir ${game.name}")) {
                // The same picture all the way: two different ones would cross over each other.
                origin.capture(card, CardArt(tall = game.tallArt, wide = game.heroUrl))
                onOpen(game)
            },
    ) {
        val tall = minOf(art * CLOSER / POSTER_RATIO, maxHeight - top)
        val wide = minOf(maxWidth, tall * POSTER_RATIO)
        // What the art leaves free goes above it, for the wordmark, and below it, for the words.
        val above = maxOf(top, (maxHeight - tall) * 0.58f)
        val below = maxHeight - above - tall
        val whole = wide >= maxWidth
        val edges = rememberCoverEdges(game.tallArt, tall = true)
        // The art lags behind its page while the games go by, as it does lying down.
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .width(wide)
                .fillMaxHeight()
                .graphicsLayer { if (!reduced) translationX = offset() * size.width * DRIFT }
                .drawWithCache {
                    val end = Brush.verticalGradient(*intoTheDark(size.height, dark))
                    // A window wider than the art: its sides go into the dark too.
                    val side = 58.dp.toPx() / size.width
                    val sidesEnd = if (whole) null else Brush.horizontalGradient(0f to dark, side to clear, 1f - side to clear, 1f to dark)
                    onDrawWithContent {
                        drawContent()
                        drawRect(end)
                        if (sidesEnd != null) drawRect(sidesEnd)
                    }
                },
        ) {
            AsyncImage(
                model = remember(game, context) { ImageRequest.Builder(context).data(game.tallArt).crossfade(320).build() },
                contentDescription = game.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .padding(top = above)
                    .fillMaxWidth()
                    .height(tall)
                    // What travels to the game's page is the art without its edges.
                    .then(card.modifier),
            )
            SpreadEdge(edges?.above, SeamSide.BOTTOM, Seam, Modifier.fillMaxWidth().height(above + Seam))
            SpreadEdge(edges?.below, SeamSide.TOP, Seam, Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(below + Seam))
        }
        HeroRank(
            pick,
            Modifier
                .align(Alignment.BottomEnd)
                .padding(sides)
                .paddingFromBaseline(bottom = Baseline)
                .graphicsLayer { alpha = (1f - abs(offset()) * 1.6f).coerceIn(0f, 1f) }
                .then(card.stamps),
        )
    }
}

@Composable
private fun HeroPage(
    pick: DiscoverPick,
    pager: PagerState,
    page: Int,
    sides: PaddingValues,
    /** Where the shelves begin, and where the art ends behind them. */
    end: Dp,
    artEnd: Dp,
    origin: OriginTracker,
    onOpen: (DiscoverGame) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val context = LocalContext.current
    val reduced = rememberReducedMotion()
    val game = pick.game
    val card = rememberOriginCard(origin, CardLook(corner = 0.dp, color = c.background))
    fun offset() = (pager.currentPage - page + pager.currentPageOffsetFraction).coerceIn(-1f, 1f)
    val below = artEnd * (1f - HERO_ART)
    Box(
        // What is behind the shelves is only art: a tap between two covers doesn't open it.
        modifier = Modifier
            .fillMaxWidth()
            .height(end)
            .expressiveClickable(pressedScale = PressDefaults.Row, onClickLabel = tr("Open ${game.name}", "Abrir ${game.name}")) {
                origin.capture(card)
                onOpen(game)
            },
    ) {
        // The art is what grows into the game's page; the name and the genres fly there on their own.
        Box(modifier = Modifier.fillMaxWidth().wrapContentHeight(Alignment.Top, unbounded = true).height(artEnd).then(card.modifier).clipToBounds()) {
            val edges = rememberCoverEdges(game.heroUrl, tall = false)
            Box(
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    if (!reduced) {
                        translationX = offset() * size.width * DRIFT
                        scaleX = 1.02f
                        scaleY = 1.02f
                    }
                },
            ) {
                AsyncImage(
                    model = remember(game.heroUrl, context) { heroRequest(context, game.heroUrl) },
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    // A low, wide window takes from the bottom, where the art dissolves: never from a head.
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize().padding(bottom = below),
                )
                // The art doesn't stop at once: its lower edge goes on, behind the shelves.
                SpreadEdge(edges?.below, SeamSide.TOP, HeroSeam, Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(below + HeroSeam), slow = true)
            }
            Box(
                modifier = Modifier.fillMaxSize().drawBehind {
                    drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.74f), 0.16f to Color.Black.copy(alpha = 0.52f), 0.42f to Color.Transparent))
                    drawRect(Brush.horizontalGradient(0f to c.background.copy(alpha = 0.78f), 0.55f to Color.Transparent))
                    // Dark enough for the name, then into the page only at the very end.
                    val name = end.toPx() / size.height
                    drawRect(Brush.verticalGradient(name * 0.52f to Color.Transparent, name * 0.86f to c.background.copy(alpha = 0.40f), name.coerceAtMost(0.98f) to c.background.copy(alpha = 0.56f), 1f to c.background))
                },
            )
        }
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(sides)
                .padding(bottom = 16.dp)
                .graphicsLayer { alpha = (1f - abs(offset()) * 1.6f).coerceIn(0f, 1f) },
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f, fill = false).widthIn(max = 560.dp).alignBy(LastBaseline)) {
                Text(
                    text = trendingTitle(),
                    style = MaterialTheme.typography.titleMedium,
                    color = c.onBackground,
                    maxLines = 1,
                )
                Text(
                    text = game.name,
                    style = MaterialTheme.typography.displaySmall.copy(fontSize = HERO_NAME_SP.sp, lineHeight = (HERO_NAME_SP + 4).sp, letterSpacing = (-0.6).sp),
                    fontWeight = FontWeight.ExtraBold,
                    color = c.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = card.title,
                )
            }
            HeroRank(pick, Modifier.alignBy(LastBaseline).padding(start = 24.dp).then(card.stamps))
        }
    }
}

/** Size of the game's name, the same as on its page. */
private const val HERO_NAME_SP = 34

/** The art is six times wider than what a phone shows of it: only the height decides. */
internal fun heroRequest(context: Context, url: String?): ImageRequest =
    ImageRequest.Builder(context).data(url).size(Size(Dimension.Undefined, Dimension.Pixels(HERO_PX))).crossfade(320).build()

private const val HERO_PX = 1_000

/** How it runs here, the one thing to know at a glance. On the same line as the name across from it. */
@Composable
private fun HeroRank(pick: DiscoverPick, modifier: Modifier) {
    val rank = pick.rank ?: return
    val colors = LocalAccelaColors.current
    Text(
        text = rankLabel(rank, ""),
        style = MaterialTheme.typography.titleMedium.copy(lineHeight = 32.sp),
        color = if (rank <= 2) colors.success else colors.warning,
        maxLines = 1,
        modifier = modifier,
    )
}

// ---------------------------------------------------------------------------------------------
// .zip
// ---------------------------------------------------------------------------------------------

/** The other way to start a download. With a recent zip around it offers that one first. */
@Composable
private fun ZipMenu(
    recent: RecentZip?,
    onChoosing: (Boolean) -> Unit,
    onPick: () -> Unit,
    onRecent: (RecentZip) -> Unit,
    modifier: Modifier = Modifier,
    button: @Composable (choose: () -> Unit) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(open) { onChoosing(open) }
    Box(modifier) {
        button { if (recent == null) onPick() else open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, shape = RoundedCornerShape(22.dp), containerColor = c.surfaceContainerHigh) {
            if (recent != null) {
                DropdownMenuItem(
                    leadingIcon = { Icon(Icons.Rounded.FolderZip, contentDescription = null) },
                    text = {
                        Column(modifier = Modifier.widthIn(max = 230.dp)) {
                            Text(recent.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                            Text(
                                tr("Most recent · ${formatBytes(recent.sizeBytes)}", "Mais recente · ${formatBytes(recent.sizeBytes)}"),
                                style = MaterialTheme.typography.bodySmall,
                                color = c.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    },
                    onClick = {
                        open = false
                        onRecent(recent)
                    },
                )
            }
            DropdownMenuItem(
                leadingIcon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null) },
                text = { Text(tr("Choose another", "Escolher outro"), style = MaterialTheme.typography.bodyLarge) },
                onClick = {
                    open = false
                    onPick()
                },
            )
        }
    }
}
