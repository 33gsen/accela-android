@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package com.tachibanalabs.accela.ui.community

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SentimentDissatisfied
import androidx.compose.material.icons.rounded.SentimentNeutral
import androidx.compose.material.icons.rounded.SentimentSatisfied
import androidx.compose.material.icons.rounded.SentimentVeryDissatisfied
import androidx.compose.material.icons.rounded.SentimentVerySatisfied
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.tachibanalabs.accela.data.ConfigLaunchBlock
import com.tachibanalabs.accela.data.ConfigLaunchResult
import com.tachibanalabs.accela.data.GameNativeConfigFile
import com.tachibanalabs.accela.data.community.CommunityReport
import com.tachibanalabs.accela.data.community.EmuReadyApi
import com.tachibanalabs.accela.data.community.RunnerCatalog
import com.tachibanalabs.accela.data.community.RunnerChoice
import com.tachibanalabs.accela.ui.components.AccelaButton
import com.tachibanalabs.accela.ui.components.AccelaButtonStyle
import com.tachibanalabs.accela.ui.components.AccelaDialog
import com.tachibanalabs.accela.ui.components.LinkCopy
import com.tachibanalabs.accela.ui.components.MonospaceValuePanel
import com.tachibanalabs.accela.ui.components.PressDefaults
import com.tachibanalabs.accela.ui.components.copyText
import com.tachibanalabs.accela.ui.components.expressiveClickable
import com.tachibanalabs.accela.ui.home.SheetHandle
import com.tachibanalabs.accela.ui.home.SheetHeader
import com.tachibanalabs.accela.ui.home.listShape
import com.tachibanalabs.accela.ui.i18n.AppText
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.runner.copyByHandNote
import com.tachibanalabs.accela.ui.stage.SkeletonLines
import com.tachibanalabs.accela.ui.state.CommunityActions
import com.tachibanalabs.accela.ui.state.CommunityConfigState
import com.tachibanalabs.accela.ui.state.CommunityFocus
import com.tachibanalabs.accela.ui.state.formatBuildDate
import com.tachibanalabs.accela.ui.theme.AccelaHaptic
import com.tachibanalabs.accela.ui.theme.LocalAccelaColors
import com.tachibanalabs.accela.ui.theme.LocalAccelaHaptics
import com.tachibanalabs.accela.ui.theme.PillShape
import com.tachibanalabs.accela.ui.theme.SheetShape
import com.tachibanalabs.accela.ui.theme.readable
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * Community data on screen: one card in the game's reading column, one pill on the second screen's
 * photo view, and one page with every report. The page is a bottom sheet on the main display and
 * fills the window on the second screen, where dialogs cannot open.
 */

private fun rankIcon(rank: Int?): ImageVector = when (rank) {
    1 -> Icons.Rounded.SentimentVerySatisfied
    2 -> Icons.Rounded.SentimentSatisfied
    3 -> Icons.Rounded.SentimentNeutral
    4, 5 -> Icons.Rounded.SentimentDissatisfied
    6, 7, 8 -> Icons.Rounded.SentimentVeryDissatisfied
    else -> Icons.Rounded.Groups
}

@Composable
internal fun RankTone.color(): Color = when (this) {
    RankTone.GOOD -> LocalAccelaColors.current.success
    RankTone.FAIR, RankTone.POOR -> LocalAccelaColors.current.warning
    RankTone.BAD -> MaterialTheme.colorScheme.error
    RankTone.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
private fun sizeSpec(): FiniteAnimationSpec<IntSize> =
    if (rememberReducedMotion()) snap() else MaterialTheme.motionScheme.defaultSpatialSpec()

// ---------------------------------------------------------------------------------------------
// Card
// ---------------------------------------------------------------------------------------------

/**
 * "Community" card: the verdict for this device, the runner filter and the closest reports.
 * [previews] = 0 keeps only the verdict (second screen). It is on screen from the start, so the
 * answer grows inside it instead of pushing a new block in.
 */
@Composable
internal fun CommunityCard(
    focus: CommunityFocus,
    actions: CommunityActions,
    accent: Color,
    previews: Int,
    /** Opens the page, on one report or on the list (null). */
    onOpen: (reportId: String?) -> Unit,
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.58f),
    border: BorderStroke? = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
) {
    val c = MaterialTheme.colorScheme
    val size = sizeSpec()
    Surface(modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp), color = container, border = border) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = tr("Community", "Comunidade"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = accent.readable(),
            )
            Spacer(Modifier.height(12.dp))
            AnimatedContent(
                targetState = phaseOf(focus),
                transitionSpec = { fadeIn(tween(220, delayMillis = 60)) togetherWith fadeOut(tween(110)) using SizeTransform(clip = false) { _, _ -> size } },
                label = "community-phase",
            ) { phase ->
                when (phase) {
                    CommunityPhase.LOADING -> SkeletonLines(lines = 2, reduced = rememberReducedMotion())
                    CommunityPhase.EMPTY -> Column {
                        Text(text = emptyText(focus), style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceVariant)
                        if (focus.state.game?.nextCursor != null) {
                            Spacer(Modifier.height(10.dp))
                            LoadMore(focus, actions, accent)
                        }
                        Attribution(focus, actions, accent, Modifier.padding(top = 4.dp))
                    }
                    CommunityPhase.UNAVAILABLE -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(failureText(focus.state.failure), style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceVariant)
                        ActionPill(tr("Try again", "Tentar de novo"), Icons.Rounded.Refresh, accent) { actions.retry(focus.appId) }
                    }
                    CommunityPhase.DATA -> CardData(focus, actions, accent, previews, onOpen)
                }
            }
        }
    }
}

@Composable
private fun CardData(focus: CommunityFocus, actions: CommunityActions, accent: Color, previews: Int, onOpen: (String?) -> Unit) {
    val game = focus.state.game ?: return
    val listing = remember(game, focus.runner, focus.device, focus.installed) { listingOf(focus) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Verdict(focus)
        if (previews > 0) {
            RunnerChips(focus, listing, actions, accent)
            AnimatedContent(
                targetState = listing.reports.take(previews),
                contentKey = { shown -> shown.map { it.id } },
                transitionSpec = { fadeIn(tween(220, delayMillis = 60)) togetherWith fadeOut(tween(110)) },
                label = "community-previews",
            ) { shown ->
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    shown.forEachIndexed { i, report ->
                        ReportRow(
                            report = report,
                            focus = focus,
                            accent = accent,
                            shape = listShape(i, shown.size),
                            onClickLabel = tr("Open this report", "Abrir este relato"),
                            onClick = { onOpen(report.id) },
                        )
                    }
                }
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            // The preview may already be everything there is, but settings live on the page.
            ActionPill(
                label = openListLabel(focus),
                icon = null,
                accent = accent,
            ) { onOpen(null) }
            Attribution(focus, actions, accent)
        }
        staleNote(focus)?.let { Note(it) }
    }
}

/** The verdict of a game's page on its own, for the page of its download. Nothing while there is none. */
@Composable
internal fun CommunityVerdict(focus: CommunityFocus?, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val known = focus?.takeIf { it.state.game?.verdict != null }
    var shown by remember { mutableStateOf(known) }
    if (known != null) shown = known
    val reduced = rememberReducedMotion()
    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = known != null,
        enter = if (reduced) fadeIn(tween(90)) else fadeIn(tween(320, delayMillis = 80)) + expandVertically(motion.defaultSpatialSpec()),
        exit = if (reduced) fadeOut(tween(60)) else fadeOut(tween(120)) + shrinkVertically(motion.fastSpatialSpec()),
        modifier = modifier,
    ) {
        val shape = RoundedCornerShape(28.dp)
        Surface(
            modifier = Modifier.fillMaxWidth().expressiveClickable(
                shape = shape,
                haptic = AccelaHaptic.Expand,
                onClickLabel = tr("Open community reports", "Abrir relatos da comunidade"),
                onClick = onOpen,
            ),
            shape = shape,
            color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.72f),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
        ) {
            Box(Modifier.padding(start = 12.dp, top = 10.dp, end = 20.dp, bottom = 10.dp)) { shown?.let { Verdict(it, notes = false) } }
        }
    }
}

/** How a game runs in one word, with its face. */
@Composable
internal fun RankMark(rank: Int, modifier: Modifier = Modifier) {
    val tone = rankTone(rank).color()
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(rankIcon(rank), contentDescription = null, tint = tone, modifier = Modifier.size(22.dp))
        Text(rankLabel(rank, ""), style = MaterialTheme.typography.titleMedium, color = tone, maxLines = 1)
    }
}

/** Face, sentence, sample. Without a verdict it only says how many people reported. */
@Composable
private fun Verdict(focus: CommunityFocus, notes: Boolean = true) {
    val c = MaterialTheme.colorScheme
    val game = focus.state.game ?: return
    val verdict = game.verdict
    val tone = rankTone(verdict?.rank).color()
    Row(
        modifier = Modifier.semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier.size(52.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(tone.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(rankIcon(verdict?.rank), contentDescription = null, tint = tone, modifier = Modifier.size(28.dp))
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = verdict?.let { verdictTitle(it, focus.device) } ?: reportCount(game.total),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = c.onSurface,
            )
            if (verdict != null) {
                Text(verdictDetail(verdict), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                if (notes) scopeNote(verdict, focus.device)?.let { Note(it) }
            }
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** "All" plus the runners people used for this game. A single runner needs no filter. */
@Composable
private fun RunnerChips(focus: CommunityFocus, listing: CommunityListing, actions: CommunityActions, accent: Color, contentPadding: PaddingValues = PaddingValues(0.dp)) {
    if (listing.options.size < 2) return
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(contentPadding),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RunnerChip(tr("All", "Todos"), listing.runner == null, accent) { actions.chooseRunner(RunnerChoice.All) }
        listing.options.forEach { option ->
            RunnerChip(option.runner, listing.runner == option.runner, accent) { actions.chooseRunner(RunnerChoice.Only(option.runner)) }
        }
    }
}

/** M3E filter chip in the game's own accent, like the other controls of the focus. */
@Composable
private fun RunnerChip(label: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val haptics = LocalAccelaHaptics.current
    FilterChip(
        selected = selected,
        onClick = {
            haptics.perform(AccelaHaptic.Select)
            onClick()
        },
        label = { Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1) },
        leadingIcon = if (selected) ({ Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }) else null,
        shape = PillShape,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = c.surfaceContainerHigh,
            labelColor = c.onSurface,
            selectedContainerColor = accent.copy(alpha = 0.26f).compositeOver(c.surfaceContainerHigh),
            selectedLabelColor = c.onSurface,
            selectedLeadingIconColor = accent.readable(),
        ),
        border = null,
    )
}

/** Tonal pill in the game's accent. */
@Composable
private fun ActionPill(label: String, icon: ImageVector?, accent: Color, modifier: Modifier = Modifier, haptic: AccelaHaptic = AccelaHaptic.Tap, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.clip(PillShape).expressiveClickable(pressedScale = PressDefaults.Button, haptic = haptic, onClick = onClick),
        shape = PillShape,
        color = accent.copy(alpha = 0.20f).compositeOver(c.surfaceContainerHigh),
        contentColor = c.onSurface,
    ) {
        Row(
            modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (icon != null) Icon(icon, contentDescription = null, tint = accent.readable(), modifier = Modifier.size(18.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Where the data comes from, always one tap from the source. */
@Composable
private fun Attribution(focus: CommunityFocus, actions: CommunityActions, accent: Color, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val link = rememberCommunityLink(actions)
    Row(
        modifier = modifier
            .clip(PillShape)
            .expressiveClickable(pressedScale = PressDefaults.Chip, onClickLabel = tr("Open EmuReady", "Abrir o EmuReady")) {
                link.open(EmuReadyApi.gameUrl(focus.state.game?.gameId))
            }
            .heightIn(min = 48.dp)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(if (link.copied) LinkCopy.copied() else tr("Community data: EmuReady", "Dados da comunidade: EmuReady"), style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant)
        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = accent.readable(), modifier = Modifier.size(16.dp))
    }
}

/**
 * The verdict on the second screen's photo view: one quiet pill between the photo marks and
 * "About", so the photo keeps its size. Only shown when there is something to say. With less [room]
 * the sentence becomes one word, then just the face.
 */
@Composable
internal fun CommunityPill(focus: CommunityFocus?, room: Dp, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val rank = focus?.state?.game?.takeIf { it.total > 0 }?.verdict?.rank
    var shown by remember { mutableStateOf(rank) }
    if (rank != null) shown = rank
    val reduced = rememberReducedMotion()
    AnimatedVisibility(
        visible = rank != null,
        enter = fadeIn(tween(if (reduced) 90 else 260)),
        exit = fadeOut(tween(90)),
        modifier = modifier,
    ) {
        val r = shown ?: return@AnimatedVisibility
        val c = MaterialTheme.colorScheme
        val text = when {
            room >= 200.dp -> rankSentence(r)
            room >= 124.dp -> rankLabel(r, "")
            else -> null
        }
        Row(
            modifier = Modifier
                .expressiveClickable(
                    pressedScale = PressDefaults.Chip,
                    haptic = AccelaHaptic.Expand,
                    onClickLabel = tr("Open community reports", "Abrir relatos da comunidade"),
                    onClick = onClick,
                )
                .clip(PillShape)
                .background(c.surfaceContainerHigh.copy(alpha = 0.78f))
                .height(40.dp)
                .padding(start = 10.dp, end = if (text != null) 14.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(rankIcon(r), contentDescription = if (text == null) rankSentence(r) else null, tint = rankTone(r).color(), modifier = Modifier.size(20.dp))
            if (text != null) Text(text, style = MaterialTheme.typography.labelLarge, color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// One report
// ---------------------------------------------------------------------------------------------

@Composable
private fun ReportRow(
    report: CommunityReport,
    focus: CommunityFocus,
    accent: Color,
    shape: Shape,
    onClickLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Null = the row leads somewhere else; true/false = it opens in place. */
    expanded: Boolean? = null,
    details: @Composable () -> Unit = {},
) {
    val c = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val container by animateColorAsState(
        if (expanded == true) c.surfaceContainerHighest else c.surfaceContainerHigh.copy(alpha = 0.72f),
        motion.defaultEffectsSpec(),
        label = "report-container",
    )
    val state = when (expanded) {
        true -> tr("Expanded", "Aberto")
        false -> tr("Collapsed", "Fechado")
        null -> null
    }
    Surface(modifier = modifier.fillMaxWidth(), shape = shape, color = container) {
        Column {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .expressiveClickable(
                        pressedScale = PressDefaults.Row,
                        haptic = if (expanded == null) AccelaHaptic.Tap else AccelaHaptic.Expand,
                        onClickLabel = onClickLabel,
                        onClick = onClick,
                    )
                    .then(if (state != null) Modifier.semantics { stateDescription = state } else Modifier)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ReportHeader(report, focus, accent)
                if (report.notes.isNotBlank()) {
                    Text(
                        text = report.notes,
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.onSurface.copy(alpha = 0.9f),
                        maxLines = if (expanded == true) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.animateContentSize(sizeSpec()),
                    )
                }
                val facts = remember(report) { highlights(report) }
                if (facts.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        facts.forEach { Fact(it) }
                    }
                }
            }
            AnimatedVisibility(
                visible = expanded == true,
                enter = fadeIn(motion.defaultEffectsSpec()) + expandVertically(sizeSpec()),
                exit = fadeOut(motion.fastEffectsSpec()) + shrinkVertically(sizeSpec()),
            ) { details() }
        }
    }
}

@Composable
private fun ReportHeader(report: CommunityReport, focus: CommunityFocus, accent: Color) {
    val c = MaterialTheme.colorScheme
    val tone = rankTone(report.rank).color()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(rankIcon(report.rank), contentDescription = null, tint = tone, modifier = Modifier.size(28.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${rankLabel(report.rank, report.label)} · ${runnerLine(report)}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = c.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = reportDeviceLine(report),
                style = MaterialTheme.typography.bodySmall,
                color = c.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            closenessLabel(report, focus.device)?.let {
                Text(it, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = accent.readable(), maxLines = 1)
            }
            report.createdAtMs?.let {
                Text(formatBuildDate(it / 1000L), style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

@Composable
private fun Fact(text: String) {
    val c = MaterialTheme.colorScheme
    Surface(shape = PillShape, color = c.onSurface.copy(alpha = 0.08f), contentColor = c.onSurfaceVariant) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

/** What the person set, and for GameNative the configuration EmuReady derives from it. */
@Composable
private fun ReportDetails(
    report: CommunityReport,
    game: String,
    focus: CommunityFocus,
    actions: CommunityActions,
    accent: Color,
    dialogs: Boolean,
) {
    val config = focus.configs[report.id]
    val c = MaterialTheme.colorScheme
    val rows = remember(report) { settingRows(report) }
    val gameNative = RunnerCatalog.canApplyConfig(report.runner)
    if (gameNative) LaunchedEffect(report.id) { actions.loadConfig(report.id) }
    Column(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Before the settings: they fill several screens.
        val ready = config as? CommunityConfigState.Ready
        if (gameNative && ready != null) UseConfig(game, report, ready.json, focus, actions, dialogs)
        if (rows.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rows.forEach { (label, value) ->
                    Row(modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(label, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, modifier = Modifier.weight(1f))
                        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = c.onSurface, modifier = Modifier.weight(1.2f))
                    }
                }
            }
        } else if (!gameNative) {
            Note(tr("No settings here. The full report may have more.", "Sem ajustes por aqui. O relato completo pode ter mais."))
        }
        if (rows.isNotEmpty() && !gameNative) Note(copyByHandNote(report.runner))
        if (gameNative) GameNativeConfig(report.id, config, actions, accent)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            if (rows.isNotEmpty()) CopyPill(tr("Copy settings", "Copiar ajustes"), accent) { settingsForClipboard(game, report, rows) }
            val link = rememberCommunityLink(actions)
            ActionPill(
                label = if (link.copied) LinkCopy.copied() else tr("Open on EmuReady", "Abrir no EmuReady"),
                icon = Icons.AutoMirrored.Rounded.OpenInNew,
                accent = accent,
            ) { link.open(EmuReadyApi.reportUrl(report.id)) }
            if (report.upVotes > 0) {
                val votes = report.upVotes
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp).semantics(mergeDescendants = true) {},
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Rounded.ThumbUp, contentDescription = tr("Helpful votes", "Votos de útil"), tint = c.onSurfaceVariant, modifier = Modifier.size(16.dp))
                    Text("$votes", style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun GameNativeConfig(reportId: String, config: CommunityConfigState?, actions: CommunityActions, accent: Color) {
    var shown by rememberSaveable(reportId) { mutableStateOf(false) }
    AnimatedContent(
        targetState = config,
        contentKey = { it?.javaClass },
        transitionSpec = { fadeIn(tween(200, delayMillis = 60)) togetherWith fadeOut(tween(110)) },
        label = "community-config",
    ) { state ->
        when (state) {
            null, CommunityConfigState.Loading -> SkeletonLines(lines = 2, reduced = rememberReducedMotion())
            is CommunityConfigState.Ready -> if (!shown) {
                ActionPill(tr("See the config file", "Ver o arquivo da config"), Icons.Rounded.ExpandMore, accent, haptic = AccelaHaptic.Expand) { shown = true }
            } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val text = remember(state.json) { prettyConfig(state.json) }
                MonospaceValuePanel(value = text, label = tr("GameNative configuration, from EmuReady", "Configuração do GameNative, do EmuReady"))
                Note(
                    tr(
                        "To set it by hand, use it as a guide in the game's container settings.",
                        "Para ajustar à mão, use como guia nos ajustes de container do jogo.",
                    ),
                )
            }
            is CommunityConfigState.Unavailable -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) { Note(tr("GameNative configuration unavailable.", "Configuração do GameNative indisponível.")) }
                if (state.retry) ActionPill(tr("Try again", "Tentar de novo"), Icons.Rounded.Refresh, accent) { actions.loadConfig(reportId) }
            }
        }
    }
}

/**
 * Takes this report's configuration to GameNative. The main display explains it in a dialog; the
 * second screen can't open one ([dialogs] false), so there the button itself turns into the steps.
 */
@Composable
private fun UseConfig(
    game: String,
    report: CommunityReport,
    configJson: String,
    focus: CommunityFocus,
    actions: CommunityActions,
    dialogs: Boolean,
) {
    val c = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val haptics = LocalAccelaHaptics.current
    var asking by rememberSaveable(report.id) { mutableStateOf(false) }
    var opening by remember(report.id) { mutableStateOf(false) }
    var failure by remember(report.id) { mutableStateOf<ConfigLaunchResult?>(null) }
    val complete = remember(configJson) { GameNativeConfigFile.complete(configJson) }
    // GameNative may have been installed, updated or given this game while ACCELA was away.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { actions.checkLaunch(focus.appId) }
    val launch = focus.launch
    if (launch == null || launch.block == ConfigLaunchBlock.NOT_IN_LIBRARY) return
    val added = launch.block != ConfigLaunchBlock.NOT_REGISTERED

    fun open() {
        asking = false
        opening = true
        scope.launch {
            val result = actions.openWithConfig(focus.appId, report.id)
            failure = result.takeIf { it != ConfigLaunchResult.Opened }
            haptics.perform(if (failure == null) AccelaHaptic.Confirm else AccelaHaptic.Reject)
            opening = false
        }
    }

    Column(modifier = Modifier.fillMaxWidth().animateContentSize(sizeSpec()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val reason = if (complete) launch.block?.let(::blockReason) else incompleteConfigNote()
        when {
            reason != null -> Surface(shape = PillShape, color = c.surfaceContainerHighest, contentColor = c.onSurfaceVariant) {
                Row(
                    modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 18.dp, vertical = 8.dp).semantics(mergeDescendants = true) {},
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text(reason, style = MaterialTheme.typography.bodyMedium)
                }
            }
            asking && !dialogs -> Surface(shape = RoundedCornerShape(24.dp), color = c.surfaceContainerHighest) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(reportIdentity(report), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = c.onSurface)
                    Note(configExplanation())
                    ConfigSteps(game, added)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AccelaButton(text = tr("Open GameNative", "Abrir o GameNative"), onClick = ::open, icon = Icons.Rounded.PlayArrow, modifier = Modifier.weight(1f), height = 48.dp)
                        AccelaButton(
                            text = tr("Cancel", "Cancelar"),
                            onClick = { asking = false },
                            style = AccelaButtonStyle.TONAL,
                            modifier = Modifier.weight(1f),
                            height = 48.dp,
                        )
                    }
                }
            }
            else -> AccelaButton(
                text = tr("Use this config", "Usar esta config"),
                onClick = {
                    failure = null
                    asking = true
                },
                icon = Icons.Rounded.PlayArrow,
                enabled = !opening,
                modifier = Modifier.fillMaxWidth(),
                height = 52.dp,
            )
        }
        failure?.let(::launchError)?.let { message ->
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                color = c.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }

    if (asking && dialogs) {
        AccelaDialog(
            title = tr("Use this config", "Usar esta config"),
            body = configExplanation(),
            onDismiss = { asking = false },
            confirmLabel = tr("Open GameNative", "Abrir o GameNative"),
            onConfirm = ::open,
            icon = Icons.Rounded.PlayArrow,
            extraContent = {
                Text(reportIdentity(report), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = c.onSurface)
                ConfigSteps(game, added)
            },
        )
    }
}

@Composable
private fun ConfigSteps(game: String, added: Boolean) {
    val c = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        configSteps(game, added).forEachIndexed { i, step ->
            Row(Modifier.semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${i + 1}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = c.primary)
                Text(step, style = MaterialTheme.typography.bodyMedium, color = c.onSurface)
            }
        }
        Note(configMissingPartsNote())
    }
}

/** Opens a page, or copies its address when no browser can: a sheet and the second screen have no snackbar. */
private class CommunityLink(private val actions: CommunityActions, private val copy: (String) -> Unit) {
    var copied by mutableStateOf(false)
    fun open(url: String) {
        if (actions.openLink(url)) return
        copy(url)
        copied = true
    }
}

@Composable
private fun rememberCommunityLink(actions: CommunityActions): CommunityLink {
    val context = LocalContext.current
    val link = remember(actions, context) { CommunityLink(actions) { copyText(context, it) } }
    LaunchedEffect(link.copied) {
        if (link.copied) {
            delay(3_000)
            link.copied = false
        }
    }
    return link
}

/** Copies, and says so itself: the second screen has no snackbar. */
@Composable
private fun CopyPill(label: String, accent: Color, text: () -> String) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(0) }
    LaunchedEffect(copied) {
        if (copied > 0) {
            delay(2_000)
            copied = 0
        }
    }
    ActionPill(
        label = if (copied > 0) tr("Copied", "Copiado") else label,
        icon = if (copied > 0) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
        accent = accent,
        modifier = Modifier.animateContentSize(sizeSpec()),
        haptic = AccelaHaptic.Confirm,
    ) {
        copyText(context, text())
        copied++
    }
}

// ---------------------------------------------------------------------------------------------
// Page
// ---------------------------------------------------------------------------------------------

/** Every report of one game. [initialReport] is opened (and scrolled to) on arrival. */
@Composable
internal fun CommunityPage(
    focus: CommunityFocus,
    title: String,
    actions: CommunityActions,
    accent: Color,
    initialReport: String?,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    /** False on the second screen, which cannot open dialogs. */
    dialogs: Boolean = false,
) {
    val game = focus.state.game ?: return
    val listing = remember(game, focus.runner, focus.device, focus.installed) { listingOf(focus) }
    var openId by rememberSaveable(focus.appId) { mutableStateOf(initialReport) }
    val list = rememberLazyListState()
    LaunchedEffect(Unit) {
        val index = listing.reports.indexOfFirst { it.id == initialReport }
        if (index > 0) list.scrollToItem(index + 1)
    }
    Column(modifier = modifier) {
        SheetHeader(
            title = tr("Community", "Comunidade"),
            subtitle = "$title · ${listCaption(focus)}",
            badge = null,
            closeLabel = tr("Close community", "Fechar comunidade"),
            onClose = onClose,
        )
        Spacer(Modifier.height(16.dp))
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
            verticalArrangement = Arrangement.spacedBy(3.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            item(key = "verdict") {
                Column(modifier = Modifier.padding(bottom = 13.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Verdict(focus)
                    (staleNote(focus) ?: deviceLine(focus.device))?.let { Note(it) }
                    RunnerChips(focus, listing, actions, accent)
                }
            }
            itemsIndexed(listing.reports, key = { _, r -> r.id }) { i, report ->
                val open = openId == report.id
                ReportRow(
                    report = report,
                    focus = focus,
                    accent = accent,
                    shape = listShape(i, listing.reports.size),
                    onClickLabel = if (open) tr("Hide settings", "Ocultar ajustes") else tr("Show settings", "Ver ajustes"),
                    onClick = { openId = if (open) null else report.id },
                    expanded = open,
                    modifier = Modifier.animateItem(),
                ) { ReportDetails(report, title, focus, actions, accent, dialogs) }
            }
            item(key = "end") {
                Column(modifier = Modifier.fillMaxWidth().padding(top = 13.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (game.nextCursor != null) LoadMore(focus, actions, accent)
                    Attribution(focus, actions, accent)
                }
            }
        }
    }
}

/** On request only: a popular game has hundreds of reports and the closest ones are already first. */
@Composable
private fun LoadMore(focus: CommunityFocus, actions: CommunityActions, accent: Color) {
    if (focus.state.loadingMore) {
        Box(Modifier.height(48.dp), contentAlignment = Alignment.Center) { LoadingIndicator(color = accent.readable(), modifier = Modifier.size(40.dp)) }
        return
    }
    if (focus.state.moreFailed) {
        Note(tr("Couldn't load more reports.", "Não deu para carregar mais relatos."))
        Spacer(Modifier.height(8.dp))
    }
    ActionPill(tr("Load more", "Carregar mais"), null, accent) { actions.loadMore(focus.appId) }
}

/** The page as an M3E bottom sheet (main display). */
@Composable
internal fun CommunitySheet(
    focus: CommunityFocus,
    title: String,
    actions: CommunityActions,
    accent: Color,
    initialReport: String?,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = SheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        scrimColor = Color.Black.copy(alpha = 0.68f),
        dragHandle = { SheetHandle() },
    ) {
        CommunityPage(
            focus = focus,
            title = title,
            actions = actions,
            accent = accent,
            initialReport = initialReport,
            onClose = onDismiss,
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp),
            dialogs = true,
        )
    }
}
