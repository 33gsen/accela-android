@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.tachibanalabs.accela.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tachibanalabs.accela.data.discover.DiscoverCategory
import com.tachibanalabs.accela.data.discover.DiscoverGame
import com.tachibanalabs.accela.ui.components.LocalSideInsets
import com.tachibanalabs.accela.ui.components.OriginTracker
import com.tachibanalabs.accela.ui.components.accelaTopInset
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.CategoryUiState
import com.tachibanalabs.accela.ui.state.DiscoverUiState
import com.tachibanalabs.accela.ui.theme.AccelaHaptic
import com.tachibanalabs.accela.ui.theme.LocalAccelaHaptics

/** How many covers before the end the next ones are asked for. */
private const val AHEAD = 18

internal fun categoryTitle(category: DiscoverCategory, discover: DiscoverUiState): String = when (category) {
    DiscoverCategory.RunsWell -> runsWellTitle(discover.feed, discover.deviceName)
    is DiscoverCategory.Genre -> category.tag.label
    DiscoverCategory.All -> tr("More games", "Mais jogos")
}

/** Everything there is of one shelf. It goes on by itself for as long as there are games. */
@Composable
internal fun CategoryPage(
    state: CategoryUiState,
    title: String,
    landscape: Boolean,
    width: Dp,
    poster: Dp,
    grid: LazyGridState,
    selected: String?,
    origin: OriginTracker,
    onOpen: (DiscoverGame) -> Unit,
    onMore: () -> Unit,
    onBack: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val haptics = LocalAccelaHaptics.current
    val direction = LocalLayoutDirection.current
    val cutout = LocalSideInsets.current.cutout
    val margin = if (landscape) 28.dp else 20.dp
    val start = cutout.calculateStartPadding(direction) + margin
    val end = cutout.calculateEndPadding(direction) + margin
    val columns = posterColumns(width - start - end, landscape, poster)
    val more by rememberUpdatedState(onMore)
    val waiting by rememberUpdatedState(state.loading || state.failed || state.ended)
    LaunchedEffect(grid) {
        snapshotFlow {
            val info = grid.layoutInfo
            info.totalItemsCount to (!waiting && (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - AHEAD)
        }.collect { (_, near) -> if (near) more() }
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        state = grid,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = start, end = end, bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp),
        horizontalArrangement = Arrangement.spacedBy(ShelfGap),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "title", span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.accelaTopInset().padding(top = if (landscape) 16.dp else 20.dp, bottom = 6.dp)) {
                FilledTonalIconButton(
                    onClick = {
                        haptics.perform(AccelaHaptic.Tap)
                        onBack()
                    },
                    modifier = Modifier.size(48.dp),
                    shapes = IconButtonDefaults.shapes(),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = c.surfaceContainerHigh, contentColor = c.onSurface),
                ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = tr("Back", "Voltar")) }
                Spacer(Modifier.height(16.dp))
                Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, color = c.onBackground, modifier = Modifier.semantics { heading() })
            }
        }
        items(state.picks, key = { it.game.appId }, contentType = { "game" }) { pick ->
            PosterCard(pick, Modifier.fillMaxWidth(), pick.game.appId == selected, origin, onOpen)
        }
        item(key = "end", span = { GridItemSpan(maxLineSpan) }, contentType = "end") {
            Box(Modifier.fillMaxWidth().heightIn(min = 96.dp).padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                when {
                    state.failed -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            tr("The next games didn't load.", "Os próximos jogos não carregaram."),
                            style = MaterialTheme.typography.bodyMedium,
                            color = c.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        FilledTonalButton(onClick = {
                            haptics.perform(AccelaHaptic.Tap)
                            onMore()
                        }) { Text(tr("Try again", "Tentar de novo")) }
                    }
                    state.ended -> Text(
                        if (state.picks.isEmpty()) tr("No games here yet.", "Ainda não há jogos aqui.") else tr("That's all of them.", "Esses são todos."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.onSurfaceVariant,
                    )
                    // Nothing turns while nobody is waiting for it.
                    state.loading -> LoadingIndicator(Modifier.size(48.dp))
                }
            }
        }
    }
}
