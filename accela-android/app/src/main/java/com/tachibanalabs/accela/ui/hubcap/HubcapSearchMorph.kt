@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package com.tachibanalabs.accela.ui.hubcap

import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Tune
import com.tachibanalabs.accela.ui.ports.PlatformSwitch
import com.tachibanalabs.accela.ui.ports.onlyOnAndroid
import com.tachibanalabs.accela.ui.components.EmptyState
import com.tachibanalabs.accela.ui.components.AccelaButton
import com.tachibanalabs.accela.ui.components.AccelaButtonStyle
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
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tachibanalabs.accela.ui.components.AccelaChip
import com.tachibanalabs.accela.ui.components.AccelaSearchField
import com.tachibanalabs.accela.ui.components.AccelaSmallIconButton
import com.tachibanalabs.accela.ui.components.CardLook
import com.tachibanalabs.accela.ui.components.LainGif
import com.tachibanalabs.accela.ui.components.LainGifs
import com.tachibanalabs.accela.ui.components.LocalDockInsets
import com.tachibanalabs.accela.ui.components.besideRail
import com.tachibanalabs.accela.ui.components.LocalSurfaceVisible
import com.tachibanalabs.accela.ui.components.OnTabReselect
import com.tachibanalabs.accela.ui.components.OriginTracker
import com.tachibanalabs.accela.ui.components.rememberOriginCard
import com.tachibanalabs.accela.ui.components.PressDefaults
import com.tachibanalabs.accela.ui.components.accelaTopInset
import com.tachibanalabs.accela.ui.components.dockContentPadding
import com.tachibanalabs.accela.ui.components.expressiveClickable
import com.tachibanalabs.accela.ui.components.isSingleScreen
import com.tachibanalabs.accela.ui.components.pressScale
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.stage.cardArtOf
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

@Composable
internal fun SearchMorphSurface(
    mode: SearchMode,
    state: AppUiState,
    controller: AppController,
    palcoActive: Boolean,
    selectedAppId: String?,
    origin: OriginTracker,
    fieldState: SearchFieldState,
    fieldFocused: Boolean,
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
    onShowOptions: () -> Unit,
    onExitActive: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduced = rememberReducedMotion()
    val palette = MaterialTheme.colorScheme
    val glow = LocalAccelaColors.current.glowRose
    // All three are only read while measuring or drawing: a frame of the morph recomposes nothing.
    @Composable
    fun amount(on: Boolean, label: String): State<Float> = animateFloatAsState(
        targetValue = if (on) 1f else 0f,
        animationSpec = if (reduced) snap() else if (on) AccelaMotion.settle else AccelaMotion.settleBack,
        label = label,
    )
    val open = amount(mode != SearchMode.LANDING, "search-open")
    val results = amount(mode == SearchMode.RESULTS, "search-results")
    val editing = amount(mode == SearchMode.RESULTS && fieldFocused, "search-editing")

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            // The results column is already as wide as it will be while it slides in from the right.
            .clipToBounds()
            // The hero "recedes into" this ambient light: the glow at the top brightens as the GIF goes.
            .drawBehind {
                val a = 0.05f + 0.11f * open.value + 0.05f * results.value + 0.08f * editing.value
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
        // Lain stays composed while she is out of sight (she comes back), but has nothing to play for.
        val surface = LocalSurfaceVisible.current
        val heroVisible = remember(surface, landscape) {
            derivedStateOf { surface.value && (if (landscape) results.value else open.value) < 0.6f }
        }
        SearchStage(
            wide = landscape,
            toResults = mode == SearchMode.RESULTS,
            open = { open.value },
            results = { results.value },
            editing = { editing.value },
            dock = LocalDockInsets.current,
            modifier = Modifier
                .fillMaxSize()
                .accelaTopInset()
                .besideRail()
                .padding(horizontal = if (landscape) 24.dp else 20.dp),
            hero = {
                CompositionLocalProvider(LocalSurfaceVisible provides heroVisible) {
                    LainGif(
                        gifRes = LainGifs.LAIN5,
                        animated = state.settings.gifEnabled,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                    )
                }
            },
            title = {
                Column(Modifier.fillMaxWidth()) {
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
            },
            field = {
                SearchFieldMorph(
                    mode = mode,
                    state = state,
                    controller = controller,
                    fieldState = fieldState,
                    lit = { editing.value },
                    clearFocus = clearFocus,
                    onFocusChange = onFieldFocusChange,
                    onExitActive = onExitActive,
                )
            },
            extras = {
                Column(Modifier.fillMaxWidth()) {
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
            },
            area = {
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
                            wide = landscape || !isSingleScreen(),
                            onSelect = onSelect,
                            onOpenDetail = onOpenDetail,
                            onDownload = onDownload,
                            onOpenCloudflare = onOpenCloudflare,
                            onPickZip = onPickZip,
                            onOpenBrowser = onOpenBrowser,
                            onOpenSettings = onOpenSettings,
                            onCopy = onCopy,
                            onShowOptions = onShowOptions,
                            clearFocus = clearFocus,
                        )
                        else -> SuggestionsPane(
                            state = state,
                            controller = controller,
                            clearFocus = clearFocus,
                            onPickZip = onPickZip,
                        )
                    }
                }
            },
        )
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
    fieldState: SearchFieldState,
    lit: () -> Float,
    clearFocus: () -> Unit,
    onFocusChange: (Boolean) -> Unit,
    onExitActive: () -> Unit,
) {
    val hubcap = state.hubcap
    val haptics = LocalAccelaHaptics.current
    val extra = LocalAccelaColors.current
    val glow = MaterialTheme.colorScheme.primary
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
                value = fieldState.value,
                onValueChange = { next ->
                    val typed = next.text != fieldState.value.text
                    fieldState.value = next
                    // Moving the cursor is not a new search.
                    if (typed) controller.onSearchQueryChange(next.text)
                },
                placeholder = tr("Search a game…", "Buscar um jogo…"),
                onSearch = submitSearch,
                modifier = Modifier
                    .weight(1f)
                    // Typing over old results: a soft light around the field says where the text goes.
                    .drawBehind {
                        val e = lit()
                        if (e > 0f) {
                            val spread = 6.dp.toPx() * e
                            drawRoundRect(
                                color = glow,
                                alpha = 0.22f * e,
                                topLeft = Offset(-spread, -spread),
                                size = Size(size.width + 2 * spread, size.height + 2 * spread),
                                cornerRadius = CornerRadius(size.height / 2 + spread),
                            )
                        }
                    },
                fieldModifier = Modifier
                    .focusRequester(fieldState.focus)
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
private fun RecentChipsRow(state: AppUiState, controller: AppController, clearFocus: () -> Unit, modifier: Modifier = Modifier) {
    val hubcap = state.hubcap
    val chips = if (hubcap.recentQueries.isNotEmpty()) hubcap.recentQueries else listOf("fear", "hollow knight", "resident evil")
    Row(
        modifier = modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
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
) {
    val hubcap = state.hubcap
    val palette = MaterialTheme.colorScheme
    val recents = if (hubcap.recentQueries.isNotEmpty()) hubcap.recentQueries else listOf("fear", "hollow knight", "resident evil")
    val typed = hubcap.query.trim()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = dockContentPadding(PaddingValues(top = 12.dp, bottom = 16.dp)),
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


/** RESULTS mode: PC/Android and sort/filter toolbar + cover grid (or loading/error body). */
@Composable
private fun ResultsPane(
    state: AppUiState,
    controller: AppController,
    palcoActive: Boolean,
    selectedAppId: String?,
    origin: OriginTracker,
    wide: Boolean,
    onSelect: (HubcapResult) -> Unit,
    onOpenDetail: (HubcapResult) -> Unit,
    onDownload: (HubcapResult) -> Unit,
    onOpenCloudflare: () -> Unit,
    onPickZip: () -> Unit,
    onOpenBrowser: () -> Unit,
    onOpenSettings: () -> Unit,
    onCopy: (String) -> Unit,
    onShowOptions: () -> Unit,
    clearFocus: () -> Unit,
) {
    val hubcap = state.hubcap
    val palette = MaterialTheme.colorScheme
    val phone = isSingleScreen()
    val gridState = rememberLazyGridState()
    OnTabReselect("hubcap") { gridState.animateScrollToItem(0) }
    // Reaching for the results puts the keyboard away.
    LaunchedEffect(gridState) {
        gridState.interactionSource.interactions.collect { if (it is DragInteraction.Start) clearFocus() }
    }
    val androidOnly = state.ports.searchAndroid
    val found = rememberSearchResults(state)
    // Games the PC side can't list: it says how many there are.
    val onlyAndroid = remember(hubcap.lastSearchedQuery, hubcap.searchState, androidOnly, state.ports.games) { state.onlyOnAndroid() }
    LaunchedEffect(hubcap.lastSearchedQuery, hubcap.sort, androidOnly) { if (gridState.firstVisibleItemIndex > 0) gridState.scrollToItem(0) }
    // ACCELA's own list doesn't wait for Hubcap.
    val resultsReady = (hubcap.searchState == SearchState.SUCCESS || androidOnly) && found.isNotEmpty()
    val focusedId = if (palcoActive) {
        (found.firstOrNull { it.appId == selectedAppId }
            ?: found.firstOrNull { it.appId == hubcap.downloadingAppId }
            ?: found.firstOrNull())?.appId
    } else null
    LazyVerticalGrid(
        state = gridState,
        columns = if (wide) GridCells.Adaptive(minSize = 200.dp) else GridCells.Adaptive(minSize = 150.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = dockContentPadding(PaddingValues(top = 12.dp, bottom = 16.dp)),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "toolbar", span = { GridItemSpan(maxLineSpan) }) {
            ResultsToolbar(state, controller, onShowOptions)
        }
        if (resultsReady) {
            gridItems(found, key = { it.appId }, contentType = { "game" }) { result ->
                val card = rememberOriginCard(origin, CardLook(corner = 22.dp))
                HubcapGameCard(
                    result = result,
                    selected = palcoActive && focusedId == result.appId,
                    selectMode = palcoActive,
                    downloading = hubcap.downloadingAppId == result.appId,
                    onClick = {
                        if (palcoActive) {
                            // What is already on the second screen doesn't open again.
                            if (focusedId != result.appId) onSelect(result)
                        } else {
                            origin.capture(card, cardArtOf(result.appId))
                            onOpenDetail(result)
                        }
                    },
                    modifier = Modifier.animateItem(),
                    coverModifier = card.modifier,
                    nameModifier = card.title,
                    stampsModifier = card.stamps,
                    androidMark = !androidOnly && result.appId in state.ports.games,
                )
            }
            item(key = "footer", span = { GridItemSpan(maxLineSpan) }) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (onlyAndroid > 0) {
                        AccelaButton(
                            text = if (onlyAndroid == 1) tr("1 more game on Android", "Mais 1 jogo no Android") else tr("$onlyAndroid more games on Android", "Mais $onlyAndroid jogos no Android"),
                            onClick = { controller.ports.setSearchAndroid(true) },
                            icon = Icons.Rounded.Android,
                            style = AccelaButtonStyle.TONAL,
                            height = 48.dp,
                        )
                    }
                    HubcapResultsFooter(hubcap, found.size.takeIf { androidOnly })
                }
            }
        } else if (androidOnly && hubcap.searchState == SearchState.SUCCESS && hubcap.results.isNotEmpty()) {
            item(key = "no-android", span = { GridItemSpan(maxLineSpan) }) {
                EmptyState(
                    gifRes = LainGifs.LAIN9,
                    title = tr("No Android version", "Sem versão para Android"),
                    body = tr("These games only have the PC version for now.", "Por enquanto, estes jogos só têm a versão de PC."),
                    gifHeight = 136.dp,
                    modifier = Modifier.padding(top = 12.dp),
                    action = {
                        AccelaButton(
                            text = tr("See PC games", "Ver jogos de PC"),
                            onClick = { controller.ports.setSearchAndroid(false) },
                            icon = Icons.Rounded.Computer,
                            style = AccelaButtonStyle.TONAL,
                            height = 48.dp,
                        )
                    },
                )
            }
        } else if (onlyAndroid > 0 && hubcap.searchState == SearchState.SUCCESS) {
            item(key = "no-pc", span = { GridItemSpan(maxLineSpan) }) {
                EmptyState(
                    gifRes = LainGifs.LAIN9,
                    title = tr("No PC version", "Sem versão de PC"),
                    body = tr("There is an Android version of what you searched for.", "O que você buscou tem versão para Android."),
                    gifHeight = 136.dp,
                    modifier = Modifier.padding(top = 12.dp),
                    action = {
                        AccelaButton(
                            text = tr("See Android games", "Ver jogos de Android"),
                            onClick = { controller.ports.setSearchAndroid(true) },
                            icon = Icons.Rounded.Android,
                            style = AccelaButtonStyle.TONAL,
                            height = 48.dp,
                        )
                    },
                )
            }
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

/** Which games to list, and the way to what changes less often: order and filter. */
@Composable
private fun ResultsToolbar(state: AppUiState, controller: AppController, onShowOptions: () -> Unit) {
    val palette = MaterialTheme.colorScheme
    // Something in the sheet is not as it comes: the button says so.
    val changed = state.hubcap.includeHidden || state.hubcap.sort != SearchSort.RELEVANCE
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        PlatformSwitch(
            android = state.ports.searchAndroid,
            onChange = controller.ports::setSearchAndroid,
            modifier = Modifier.width(216.dp),
        )
        AccelaSmallIconButton(
            icon = Icons.Rounded.Tune,
            contentDescription = tr("Sort and filter", "Ordenar e filtrar"),
            onClick = onShowOptions,
            container = if (changed) palette.secondaryContainer else palette.surfaceContainerHigh,
            tint = if (changed) palette.onSecondaryContainer else palette.onSurface,
            size = 48.dp,
            iconSize = 22.dp,
            haptic = AccelaHaptic.Expand,
        )
    }
}
