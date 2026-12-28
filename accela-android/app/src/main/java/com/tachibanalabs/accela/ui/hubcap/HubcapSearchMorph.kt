@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package com.tachibanalabs.accela.ui.hubcap

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.NorthWest
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tachibanalabs.accela.ui.components.AccelaButton
import com.tachibanalabs.accela.ui.components.AccelaChip
import com.tachibanalabs.accela.ui.components.AccelaSearchField
import com.tachibanalabs.accela.ui.components.AccelaSegmented
import com.tachibanalabs.accela.ui.components.AccelaSmallIconButton
import com.tachibanalabs.accela.ui.components.LainGif
import com.tachibanalabs.accela.ui.components.LainGifs
import com.tachibanalabs.accela.ui.components.LocalDockInsets
import com.tachibanalabs.accela.ui.components.LocalSurfaceVisible
import com.tachibanalabs.accela.ui.components.OnTabReselect
import com.tachibanalabs.accela.ui.components.OriginTracker
import com.tachibanalabs.accela.ui.components.PressDefaults
import com.tachibanalabs.accela.ui.components.accelaTopInset
import com.tachibanalabs.accela.ui.components.collapseUp
import com.tachibanalabs.accela.ui.components.expressiveClickable
import com.tachibanalabs.accela.ui.components.isSingleScreen
import com.tachibanalabs.accela.ui.components.pressScale
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.AppController
import com.tachibanalabs.accela.ui.state.AppUiState
import com.tachibanalabs.accela.ui.state.HubcapResult
import com.tachibanalabs.accela.ui.state.SearchSort
import com.tachibanalabs.accela.ui.state.SearchState
import com.tachibanalabs.accela.ui.theme.AccelaHaptic
import com.tachibanalabs.accela.ui.theme.AccelaMotion
import com.tachibanalabs.accela.ui.theme.LocalAccelaColors
import com.tachibanalabs.accela.ui.theme.LocalAccelaHaptics
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion

/**
 * The three intents the Search tab morphs between (one continuous composition, never a hard swap):
 *  - [LANDING]: the 1.2.3 landing the user likes — big Lain GIF hero, "Find a game", compact field,
 *    recent chips, "or choose a .zip".
 *  - [ACTIVE]: the user tapped the field — the hero recedes into the ambient glow, the field
 *    anchors to the top with a back arrow, and recent searches/actions fill the space above the IME.
 *  - [RESULTS]: searching/results/error — field stays anchored, results grid takes the screen.
 */
enum class SearchMode { LANDING, ACTIVE, RESULTS }

/** Pure decision (JVM-tested): which morph state the Search tab is in. */
object SearchModePolicy {
    fun resolve(searchIdle: Boolean, fieldFocused: Boolean): SearchMode = when {
        !searchIdle -> SearchMode.RESULTS
        fieldFocused -> SearchMode.ACTIVE
        else -> SearchMode.LANDING
    }

    /** Back press order: leave the field → leave results → (shell) leave the tab. */
    fun backConsumes(mode: SearchMode, fieldFocused: Boolean): Boolean = fieldFocused || mode == SearchMode.RESULTS
}

private const val EPS = 0.0001f

@Composable
internal fun SearchMorphSurface(
    mode: SearchMode,
    state: AppUiState,
    controller: AppController,
    palcoActive: Boolean,
    selectedAppId: String?,
    origin: OriginTracker,
    onFieldFocusChange: (Boolean) -> Unit,
    clearFocus: () -> Unit,
    onSelect: (HubcapResult) -> Unit,
    onOpenDetail: (HubcapResult) -> Unit,
    onDownload: (HubcapResult) -> Unit,
    onOpenCloudflare: () -> Unit,
    onPickZip: () -> Unit,
    onOpenBrowser: () -> Unit,
    onOpenSettings: () -> Unit,
    onCopy: (String) -> Unit,
    onShowFilterInfo: () -> Unit,
    onExitActive: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduced = rememberReducedMotion()
    val palette = MaterialTheme.colorScheme
    val glow = LocalAccelaColors.current.glowRose
    val dock = LocalDockInsets.current
    val progress by animateFloatAsState(
        targetValue = if (mode == SearchMode.LANDING) 0f else 1f,
        animationSpec = if (reduced) snap() else AccelaMotion.morph(),
        label = "search-morph",
    )
    // Spring specs overshoot 1f slightly; layout values (weights/padding/heights) must never go
    // negative or Compose throws ("Padding must be non-negative" / invalid weight). Raw `progress`
    // is fine for alpha/glow, layout uses the clamped value.
    val p = { progress.coerceIn(0f, 1f) }
    val lp = p()
    // The hero stays composed while results are up (it grows back), but it has nothing to play for.
    val surface = LocalSurfaceVisible.current
    val heroVisible = remember(surface) { derivedStateOf { surface.value && progress < 0.999f } }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            // The hero "recedes into" this ambient light: the glow at the top brightens as the GIF goes.
            .drawBehind {
                val a = 0.05f + 0.16f * progress
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(glow.copy(alpha = a), Color.Transparent),
                        center = Offset(size.width * 0.5f, 0f),
                        radius = size.maxDimension * 0.7f,
                    ),
                )
            },
    ) {
        val landscape = maxWidth > maxHeight
        val boxHeight = maxHeight
        val hPad = if (landscape) 24.dp else 20.dp
        val bottomInset = dock.calculateBottomPadding().coerceAtLeast(0.dp)

        val field: @Composable () -> Unit = {
            SearchFieldMorph(
                mode = mode,
                state = state,
                controller = controller,
                clearFocus = clearFocus,
                onFocusChange = onFieldFocusChange,
                onExitActive = onExitActive,
            )
        }
        val landingExtras: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth().collapseUp(p)) {
                Spacer(Modifier.height(10.dp))
                RecentChipsRow(state, controller, clearFocus)
                Spacer(Modifier.height(4.dp))
                androidx.compose.material3.TextButton(onClick = onPickZip, contentPadding = PaddingValues(horizontal = 4.dp)) {
                    Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = tr("or choose a .zip from this device", "ou escolha um .zip deste aparelho"),
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.5.sp),
                    )
                }
            }
        }
        val title: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth().collapseUp(p)) {
                Text(
                    text = tr("Find a game", "Encontre um jogo"),
                    style = MaterialTheme.typography.headlineMedium.copy(fontSize = if (landscape) 29.sp else 27.sp, lineHeight = 34.sp, letterSpacing = (-0.4).sp),
                    color = palette.onSurface,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = tr(
                        "Type a name and the manifest zip goes straight to ACCELA.",
                        "Digite um nome e o zip do manifest vai direto para o ACCELA.",
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.onSurfaceVariant,
                )
                Spacer(Modifier.height(16.dp))
            }
        }
        val activeArea: @Composable () -> Unit = {
            AnimatedContent(
                targetState = mode,
                transitionSpec = {
                    if (reduced) {
                        fadeIn(tween(90)) togetherWith fadeOut(tween(60))
                    } else {
                        (fadeIn(tween(220, delayMillis = 60)) + slideInVertically(AccelaMotion.morph()) { it / 10 }) togetherWith
                            (fadeOut(tween(120)) + slideOutVertically(tween(160)) { -it / 16 })
                    }
                },
                contentKey = { if (it == SearchMode.LANDING) SearchMode.ACTIVE else it },
                label = "search-area",
                modifier = Modifier.fillMaxSize(),
            ) { m ->
                when (m) {
                    SearchMode.RESULTS -> ResultsPane(
                        state = state,
                        controller = controller,
                        palcoActive = palcoActive,
                        selectedAppId = selectedAppId,
                        origin = origin,
                        bottomInset = bottomInset,
                        wide = landscape || !isSingleScreen(),
                        onSelect = onSelect,
                        onOpenDetail = onOpenDetail,
                        onDownload = onDownload,
                        onOpenCloudflare = onOpenCloudflare,
                        onPickZip = onPickZip,
                        onOpenBrowser = onOpenBrowser,
                        onOpenSettings = onOpenSettings,
                        onCopy = onCopy,
                        onShowFilterInfo = onShowFilterInfo,
                        clearFocus = clearFocus,
                    )
                    else -> SuggestionsPane(
                        state = state,
                        controller = controller,
                        clearFocus = clearFocus,
                        onPickZip = onPickZip,
                        bottomInset = 16.dp,
                    )
                }
            }
        }

        if (landscape) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .accelaTopInset()
                    .imePadding()
                    .padding(horizontal = hPad),
                horizontalArrangement = Arrangement.spacedBy((24f * (1f - lp)).dp),
            ) {
                // Lain hero: holds the left half at rest, slides away and gives the width to search.
                Box(
                    modifier = Modifier
                        .weight(EPS + 0.95f * (1f - lp))
                        .fillMaxHeight()
                        .graphicsLayer {
                            alpha = (1f - lp * 1.4f).coerceIn(0f, 1f)
                            val s = 1f - 0.2f * lp
                            scaleX = s
                            scaleY = s
                            translationX = -size.width * 0.25f * lp
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    CompositionLocalProvider(LocalSurfaceVisible provides heroVisible) {
                        LainGif(
                            gifRes = LainGifs.LAIN5,
                            modifier = Modifier.fillMaxWidth().height(if (boxHeight < 420.dp) 250.dp else 310.dp),
                            contentScale = ContentScale.Fit,
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .weight(1.05f)
                        .fillMaxHeight()
                        .padding(bottom = bottomInset * (1f - lp)),
                ) {
                    Spacer(Modifier.weight(EPS + (1f - lp)))
                    Spacer(Modifier.height((12f * lp).dp))
                    title()
                    Box(Modifier.fillMaxWidth().widthIn(max = 720.dp)) { field() }
                    landingExtras()
                    Box(Modifier.weight(EPS + lp).fillMaxWidth()) { activeArea() }
                    Spacer(Modifier.weight(EPS + (1f - lp)))
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .accelaTopInset()
                    .imePadding()
                    .padding(horizontal = hPad)
                    .padding(bottom = bottomInset * (1f - lp)),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.weight(EPS + (1f - lp)))
                Spacer(Modifier.height((12f * lp).dp))
                // Lain hero: scales with the phone; collapses upward into the ambient glow.
                Box(Modifier.fillMaxWidth().collapseUp(p), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Spacer(Modifier.height(8.dp))
                        CompositionLocalProvider(LocalSurfaceVisible provides heroVisible) {
                            LainGif(
                                gifRes = LainGifs.LAIN5,
                                modifier = Modifier.fillMaxWidth().height((boxHeight * 0.32f).coerceIn(160.dp, 280.dp)),
                                contentScale = ContentScale.Fit,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
                Column(Modifier.fillMaxWidth().widthIn(max = 560.dp)) {
                    title()
                    field()
                    landingExtras()
                }
                Box(Modifier.weight(EPS + lp).fillMaxWidth()) { activeArea() }
                Spacer(Modifier.weight(EPS + (1f - lp)))
            }
        }
    }
}

/**
 * The one persistent search field (same instance in every mode, so focus and the IME survive the
 * morph). Leading icon morphs search ↔ back; the round submit action springs.
 */
@Composable
private fun SearchFieldMorph(
    mode: SearchMode,
    state: AppUiState,
    controller: AppController,
    clearFocus: () -> Unit,
    onFocusChange: (Boolean) -> Unit,
    onExitActive: () -> Unit,
) {
    val hubcap = state.hubcap
    val haptics = LocalAccelaHaptics.current
    val extra = LocalAccelaColors.current
    val submitSearch = {
        clearFocus()
        if (hubcap.query.trim().length >= 2) {
            haptics.perform(AccelaHaptic.Confirm)
            controller.submitSearch()
        }
    }
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AccelaSearchField(
                value = hubcap.query,
                onValueChange = { controller.onSearchQueryChange(it) },
                placeholder = tr("Search a game…", "Buscar um jogo…"),
                onSearch = submitSearch,
                bringIntoView = false,
                modifier = Modifier
                    .weight(1f)
                    .onFocusChanged { onFocusChange(it.hasFocus || it.isFocused) },
                leadingContent = {
                    AnimatedContent(
                        targetState = mode != SearchMode.LANDING,
                        transitionSpec = {
                            (fadeIn(tween(140)) + scaleIn(initialScale = 0.6f, animationSpec = spring(dampingRatio = 0.55f, stiffness = 700f))) togetherWith
                                (fadeOut(tween(100)) + scaleOut(targetScale = 0.6f))
                        },
                        label = "search-leading",
                    ) { back ->
                        if (back) {
                            AccelaSmallIconButton(
                                icon = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = tr("Back", "Voltar"),
                                onClick = onExitActive,
                                container = Color.Transparent,
                                tint = MaterialTheme.colorScheme.onSurface,
                                size = 40.dp,
                                iconSize = 22.dp,
                            )
                        } else {
                            Icon(Icons.Outlined.Search, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                },
            )
            val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
            FilledIconButton(
                onClick = {
                    haptics.perform(AccelaHaptic.Tap)
                    submitSearch()
                },
                enabled = hubcap.query.trim().length >= 2,
                shapes = IconButtonDefaults.shapes(),
                interactionSource = source,
                modifier = Modifier.size(56.dp).pressScale(source, PressDefaults.Icon),
            ) {
                Icon(Icons.Outlined.Search, contentDescription = tr("Search", "Buscar"), modifier = Modifier.size(24.dp))
            }
        }
        if (hubcap.query.isNotEmpty() && hubcap.query.trim().length < 2) {
            Spacer(Modifier.height(5.dp))
            Text(
                text = tr("Type at least 2 characters to search.", "Digite pelo menos 2 caracteres para buscar."),
                style = MaterialTheme.typography.bodySmall,
                color = extra.warning,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }
    }
}

@Composable
private fun RecentChipsRow(state: AppUiState, controller: AppController, clearFocus: () -> Unit) {
    val hubcap = state.hubcap
    val chips = if (hubcap.recentQueries.isNotEmpty()) hubcap.recentQueries else listOf("fear", "hollow knight", "resident evil")
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        chips.forEach { chip ->
            AccelaChip(
                text = chip,
                selected = hubcap.lastSearchedQuery.equals(chip, ignoreCase = true) || hubcap.query.equals(chip, ignoreCase = true),
                onClick = {
                    clearFocus()
                    controller.selectRecentSearch(chip)
                },
                leadingIcon = Icons.Outlined.History,
                height = 40.dp,
            )
        }
    }
}

/** ACTIVE mode: the space freed by the hero (and shaped by the IME) becomes recent searches + actions. */
@Composable
private fun SuggestionsPane(
    state: AppUiState,
    controller: AppController,
    clearFocus: () -> Unit,
    onPickZip: () -> Unit,
    bottomInset: androidx.compose.ui.unit.Dp,
) {
    val hubcap = state.hubcap
    val palette = MaterialTheme.colorScheme
    val recents = if (hubcap.recentQueries.isNotEmpty()) hubcap.recentQueries else listOf("fear", "hollow knight", "resident evil")
    val typed = hubcap.query.trim()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 12.dp, bottom = bottomInset),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (typed.length >= 2) {
            item(key = "submit") {
                SuggestionRow(
                    icon = Icons.Outlined.TravelExplore,
                    text = tr("Search “$typed” on Hubcap", "Buscar “$typed” no Hubcap"),
                    emphasized = true,
                    onClick = {
                        clearFocus()
                        controller.submitSearch()
                    },
                    modifier = Modifier.animateItem(),
                )
            }
        }
        item(key = "recent-title") {
            Text(
                text = tr("Recent searches", "Buscas recentes"),
                style = MaterialTheme.typography.titleSmall,
                color = palette.primary,
                modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 4.dp).animateItem(),
            )
        }
        items(recents.filter { typed.isEmpty() || it.contains(typed, ignoreCase = true) || typed.length < 2 }, key = { "r-$it" }) { q ->
            SuggestionRow(
                icon = Icons.Outlined.History,
                text = q,
                onClick = {
                    clearFocus()
                    controller.selectRecentSearch(q)
                },
                trailing = {
                    AccelaSmallIconButton(
                        icon = Icons.Outlined.NorthWest,
                        contentDescription = tr("Use “$q”", "Usar “$q”"),
                        onClick = { controller.onSearchQueryChange(q) },
                        container = Color.Transparent,
                        size = 40.dp,
                        iconSize = 18.dp,
                    )
                },
                modifier = Modifier.animateItem(),
            )
        }
        item(key = "zip") {
            SuggestionRow(
                icon = Icons.Outlined.FolderOpen,
                text = tr("Choose a .zip from this device", "Escolher um .zip deste aparelho"),
                onClick = {
                    clearFocus()
                    onPickZip()
                },
                modifier = Modifier.padding(top = 6.dp).animateItem(),
            )
        }
    }
}

@Composable
private fun SuggestionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    val palette = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
            .expressiveClickable(pressedScale = PressDefaults.Row, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(if (emphasized) palette.primaryContainer else palette.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = if (emphasized) palette.onPrimaryContainer else palette.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = if (emphasized) FontWeight.SemiBold else FontWeight.Normal),
            color = palette.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) trailing()
    }
}


/** RESULTS mode: compact sort/filter/recent toolbar + cover grid (or loading/error body). */
@Composable
private fun ResultsPane(
    state: AppUiState,
    controller: AppController,
    palcoActive: Boolean,
    selectedAppId: String?,
    origin: OriginTracker,
    bottomInset: androidx.compose.ui.unit.Dp,
    wide: Boolean,
    onSelect: (HubcapResult) -> Unit,
    onOpenDetail: (HubcapResult) -> Unit,
    onDownload: (HubcapResult) -> Unit,
    onOpenCloudflare: () -> Unit,
    onPickZip: () -> Unit,
    onOpenBrowser: () -> Unit,
    onOpenSettings: () -> Unit,
    onCopy: (String) -> Unit,
    onShowFilterInfo: () -> Unit,
    clearFocus: () -> Unit,
) {
    val hubcap = state.hubcap
    val palette = MaterialTheme.colorScheme
    val phone = isSingleScreen()
    val gridState = rememberLazyGridState()
    OnTabReselect("hubcap") { gridState.animateScrollToItem(0) }
    LaunchedEffect(hubcap.lastSearchedQuery, hubcap.sort) { if (gridState.firstVisibleItemIndex > 0) gridState.scrollToItem(0) }
    val resultsReady = hubcap.searchState == SearchState.SUCCESS && hubcap.results.isNotEmpty()
    val focusedId = if (palcoActive) {
        (hubcap.results.firstOrNull { it.appId == selectedAppId }
            ?: hubcap.results.firstOrNull { it.appId == hubcap.downloadingAppId }
            ?: hubcap.results.firstOrNull())?.appId
    } else null
    LazyVerticalGrid(
        state = gridState,
        columns = if (wide) GridCells.Adaptive(minSize = 200.dp) else GridCells.Adaptive(minSize = 150.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 12.dp, bottom = bottomInset + 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "toolbar", span = { GridItemSpan(maxLineSpan) }) {
            ResultsToolbar(state, controller, onShowFilterInfo, clearFocus)
        }
        if (resultsReady) {
            gridItems(hubcap.results, key = { it.appId }, contentType = { "game" }) { result ->
                val holder = remember { arrayOfNulls<LayoutCoordinates>(1) }
                HubcapGameCard(
                    result = result,
                    selected = palcoActive && focusedId == result.appId,
                    selectMode = palcoActive,
                    downloading = hubcap.downloadingAppId == result.appId,
                    onClick = {
                        if (palcoActive) {
                            onSelect(result)
                        } else {
                            origin.capture(holder[0])
                            onOpenDetail(result)
                        }
                    },
                    modifier = Modifier
                        .animateItem()
                        .onGloballyPositioned { holder[0] = it },
                )
            }
            item(key = "footer", span = { GridItemSpan(maxLineSpan) }) { HubcapResultsFooter(hubcap) }
        } else if (phone && (hubcap.searchState == SearchState.LOADING || (hubcap.searchState == SearchState.ERROR && hubcap.failure == null))) {
            item(key = "loading-caption", span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(vertical = 4.dp),
                ) {
                    LoadingIndicator(modifier = Modifier.size(28.dp), color = palette.primary)
                    Text(
                        text = tr("Searching Hubcap…", "Buscando no Hubcap…"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.onSurfaceVariant,
                    )
                }
            }
            gridItems(List(6) { it }, key = { "skeleton-$it" }) { HubcapCardSkeleton() }
        } else {
            item(key = "body", span = { GridItemSpan(maxLineSpan) }) {
                HubcapBody(
                    state = state,
                    controller = controller,
                    palcoActive = palcoActive,
                    selectedAppId = selectedAppId,
                    onSelect = onSelect,
                    onOpenDetail = onOpenDetail,
                    onDownload = onDownload,
                    onOpenCloudflare = onOpenCloudflare,
                    onPickZip = onPickZip,
                    onOpenBrowser = onOpenBrowser,
                    onOpenSettings = onOpenSettings,
                    onRetry = { controller.refreshSearch() },
                    onClear = {
                        com.tachibanalabs.accela.ui.stage.PalcoBridge.clearHubcapFocus()
                        controller.clearSearch()
                    },
                    onCopy = onCopy,
                )
            }
        }
    }
}

/** Sort (connected button group) + ACCELA filter chip + recent searches, in one scrollable row. */
@Composable
private fun ResultsToolbar(
    state: AppUiState,
    controller: AppController,
    onShowFilterInfo: () -> Unit,
    clearFocus: () -> Unit,
) {
    val hubcap = state.hubcap
    val extra = LocalAccelaColors.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AccelaSegmented(
                options = SearchSort.entries,
                selected = hubcap.sort,
                onSelect = { controller.setSort(it) },
                label = { it.label },
                height = 44.dp,
                modifier = Modifier.width(176.dp),
            )
            AccelaChip(
                text = if (hubcap.includeHidden) tr("Filter off", "Filtro off") else tr("ACCELA filter", "Filtro ACCELA"),
                selected = !hubcap.includeHidden,
                onClick = onShowFilterInfo,
                leadingIcon = Icons.Outlined.Info,
                height = 44.dp,
            )
        }
        if (hubcap.includeHidden) {
            Text(
                text = tr("Showing OST/DLC/demos too", "Mostrando OST/DLC/demos também"),
                style = MaterialTheme.typography.bodySmall,
                color = extra.warning,
            )
        }
        RecentChipsRow(state, controller, clearFocus)
    }
}
