package com.tachibanalabs.accela.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.tachibanalabs.accela.data.discover.DiscoverFeed
import com.tachibanalabs.accela.data.discover.DiscoverGame
import com.tachibanalabs.accela.data.discover.DiscoverPick
import com.tachibanalabs.accela.ui.community.rankLabel
import com.tachibanalabs.accela.ui.components.CardArt
import com.tachibanalabs.accela.ui.components.CardLook
import com.tachibanalabs.accela.ui.components.LocalSideInsets
import com.tachibanalabs.accela.ui.components.OriginTracker
import com.tachibanalabs.accela.ui.components.dockContentPadding
import com.tachibanalabs.accela.ui.components.expressiveClickable
import com.tachibanalabs.accela.ui.components.rememberOriginCard
import com.tachibanalabs.accela.ui.components.tonalPlaceholder
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.DiscoverUiState
import com.tachibanalabs.accela.ui.state.RecentZip
import com.tachibanalabs.accela.ui.theme.LocalAccelaColors

/*
 * Home with nothing downloading: the games of the moment, large, and under them what runs on this
 * device. Everything on it is alive (see DiscoverCoordinator); nothing here names a game.
 */

private val PosterShape = RoundedCornerShape(22.dp)

/** The whole card's touch shape: round like the cover on top, nearly square under the text so no letter is cut. */
private val PosterCardShape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 5.dp, bottomEnd = 5.dp)
private val ShelfGap = 12.dp

/** Above a shelf's title, and the title itself. */
internal val ShelfTitleTop = 20.dp
internal const val SHELF_TITLE_SP = 28

@Composable
internal fun HomeShelves(
    state: DiscoverUiState,
    recent: RecentZip?,
    landscape: Boolean,
    /** Width of the window. */
    width: Dp,
    /** Height of the window. */
    height: Dp,
    list: LazyListState,
    /** Which page of the banner is on: Lain, then the games of the moment. */
    banner: PagerState,
    gifs: Boolean,
    /** The game the second screen is showing. */
    selected: String?,
    /** A game is open over this: the large one stays where it was tapped. */
    open: Boolean,
    origin: OriginTracker,
    onOpen: (DiscoverGame) -> Unit,
    onPickZip: () -> Unit,
    onRecentZip: (RecentZip) -> Unit,
    onSearch: () -> Unit,
) {
    val feed = state.feed
    val rail = LocalSideInsets.current.rail
    val direction = LocalLayoutDirection.current
    val margin = if (landscape) 28.dp else 20.dp
    val sides = PaddingValues(
        start = rail.calculateStartPadding(direction) + margin,
        end = rail.calculateEndPadding(direction) + margin,
    )
    val poster = if (landscape) (height * 0.26f).coerceIn(100.dp, 132.dp) else 128.dp
    val room = width - sides.calculateStartPadding(direction) - sides.calculateEndPadding(direction)
    // Three covers side by side on an upright phone, as many as the shelves' size allows elsewhere.
    val columns = ((room + ShelfGap) / ((if (landscape) poster else 94.dp) + ShelfGap)).toInt().coerceAtLeast(2)
    val rows = remember(feed.more, columns) { feed.more.chunked(columns) }

    LazyColumn(
        state = list,
        modifier = Modifier.fillMaxSize(),
        contentPadding = dockContentPadding(remember { PaddingValues(bottom = 20.dp) }),
    ) {
        item(key = "hero") {
            HomeBanner(feed.trending, banner, sides, landscape, width, height, gifs, recent, list, open, origin, onOpen, onPickZip, onRecentZip, onSearch)
        }
        if (feed.isEmpty) {
            item(key = "waiting") { PlaceholderShelf(sides, poster) }
        }
        if (feed.runsWell.isNotEmpty()) {
            item(key = "runs-title") { ShelfTitle(runsWellTitle(feed, state.deviceName), sides) }
            item(key = "runs") { Shelf(feed.runsWell, sides, poster, selected, origin, onOpen) }
        }
        feed.genres.forEachIndexed { i, shelf ->
            item(key = "genre-title-${shelf.genre.id}") {
                ShelfTitle(if (i == 0) tr("Today: ${shelf.genre.en}", "Hoje: ${shelf.genre.pt}") else shelf.genre.label, sides)
            }
            item(key = "genre-${shelf.genre.id}") { Shelf(shelf.picks, sides, poster, selected, origin, onOpen) }
        }
        if (rows.isNotEmpty()) {
            item(key = "more-title") { ShelfTitle(tr("More games", "Mais jogos"), sides) }
            items(rows, key = { "more-${it.first().game.appId}" }, contentType = { "more" }) { row ->
                Row(modifier = Modifier.fillMaxWidth().padding(sides).padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(ShelfGap)) {
                    row.forEach { pick -> PosterCard(pick, Modifier.weight(1f), pick.game.appId == selected, origin, onOpen) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

internal fun runsWellTitle(feed: DiscoverFeed, device: String?): String = when {
    !feed.aboutThisDevice -> tr("Runs great on Android", "Roda bem no Android")
    device != null -> tr("Runs great on your $device", "Roda bem no seu $device")
    else -> tr("Runs great on your device", "Roda bem no seu aparelho")
}

// ---------------------------------------------------------------------------------------------
// Shelves
// ---------------------------------------------------------------------------------------------

@Composable
private fun ShelfTitle(text: String, sides: PaddingValues) {
    val c = MaterialTheme.colorScheme
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        color = c.onBackground,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().padding(sides).padding(top = ShelfTitleTop, bottom = 12.dp).semantics { heading() },
    )
}

@Composable
private fun Shelf(
    picks: List<DiscoverPick>,
    sides: PaddingValues,
    width: Dp,
    selected: String?,
    origin: OriginTracker,
    onOpen: (DiscoverGame) -> Unit,
) {
    LazyRow(contentPadding = sides, horizontalArrangement = Arrangement.spacedBy(ShelfGap)) {
        items(picks, key = { it.game.appId }) { pick -> PosterCard(pick, Modifier.width(width), pick.game.appId == selected, origin, onOpen) }
    }
}

@Composable
private fun PosterCard(pick: DiscoverPick, modifier: Modifier, selected: Boolean, origin: OriginTracker, onOpen: (DiscoverGame) -> Unit) {
    val c = MaterialTheme.colorScheme
    val context = LocalContext.current
    val game = pick.game
    val card = rememberOriginCard(origin, CardLook(corner = 22.dp))
    Column(
        modifier = modifier.expressiveClickable(onClickLabel = tr("Open ${game.name}", "Abrir ${game.name}"), shape = PosterCardShape) {
            origin.capture(card, CardArt(tall = game.posterUrl, wide = game.heroUrl))
            onOpen(game)
        },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .then(card.modifier)
                .clip(PosterShape)
                .background(c.surfaceContainerLow)
                .tonalPlaceholder(c.primary)
                .then(if (selected) Modifier.border(3.dp, c.primary, PosterShape) else Modifier),
        ) {
            AsyncImage(
                model = remember(game.posterUrl, context) { ImageRequest.Builder(context).data(game.posterUrl).crossfade(220).build() },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(game.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = card.title)
        val colors = LocalAccelaColors.current
        // Under the cover, where it hides no part of the game's own art.
        Text(
            text = buildAnnotatedString {
                pick.rank?.let { rank ->
                    withStyle(SpanStyle(color = if (rank <= 2) colors.success else colors.warning, fontWeight = FontWeight.SemiBold)) { append(rankLabel(rank, "")) }
                }
                game.tags.firstOrNull()?.label?.let { tag ->
                    if (length > 0) append("  ")
                    append(tag)
                }
            },
            style = MaterialTheme.typography.bodySmall,
            color = c.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = card.stamps.padding(bottom = 5.dp),
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Waiting for the first answer
// ---------------------------------------------------------------------------------------------

@Composable
private fun PlaceholderShelf(sides: PaddingValues, width: Dp) {
    val c = MaterialTheme.colorScheme
    Row(modifier = Modifier.fillMaxWidth().clipToBounds().padding(sides).padding(top = 28.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(3) {
            Box(Modifier.width(width).aspectRatio(2f / 3f).clip(PosterShape).background(c.surfaceContainerLow).tonalPlaceholder(c.primary))
        }
    }
}
