@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package com.tachibanalabs.accela.ui.stage

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tachibanalabs.accela.ui.components.FillFrom
import com.tachibanalabs.accela.ui.components.fillsIn
import com.tachibanalabs.accela.ui.components.lands
import com.tachibanalabs.accela.ui.components.unfolds
import com.tachibanalabs.accela.ui.components.pressScale
import com.tachibanalabs.accela.ui.components.surfaceVisible
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.ports.PortCopy
import com.tachibanalabs.accela.ui.ports.PortView
import com.tachibanalabs.accela.ui.state.PortStep
import com.tachibanalabs.accela.ui.state.formatBytes
import com.tachibanalabs.accela.ui.theme.LocalAccelaColors
import com.tachibanalabs.accela.ui.theme.AccelaHaptic
import com.tachibanalabs.accela.ui.theme.LocalAccelaHaptics
import com.tachibanalabs.accela.ui.theme.PillShape
import com.tachibanalabs.accela.ui.theme.readable
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion

/*
 * Game-detail header + actions (Search/Hubcap focus, Thor Companion, amplified detail).
 *
 * 1.5.3 rework of "the top of the game page": the old composition was a stack of separate blocks
 * (accent dash + UPPERCASE eyebrow, huge title, a lone chip + size, a giant flat button). Now it is
 * one expressive M3E surface family:
 *
 *  - **Top bar**: tonal back button + a *source chip* (Hubcap / Library) — the context the eyebrow
 *    used to shout, said once, in sentence case, as a real M3E chip.
 *  - **Title** in the expressive display role, with a **live status chip row** whose status chip
 *    morphs with the action (Ready → Fetching → In your queue / Failed / In library…).
 *  - **Connected button group** (M3E): the primary half and one smaller half (trailer) share one
 *    rounded silhouette; pressing squeezes and opens the inner corners; the primary *becomes the
 *    progress surface* while the manifest downloads (fill + %), pops to ✓ when queued, and turns into
 *    Retry on failure. The trailer half steps aside while the primary is busy. When an installed
 *    game has an update, the primary is "Update" and the smaller half keeps Play / Open library.
 *  - **Live caption** under the group: what will happen / what is happening, from real state.
 */

/** Where the focus came from (shown as a chip, never as an uppercase overline). */
internal data class FocusSource(val label: String, val icon: ImageVector)

/** Status for the chip row, derived from the CTA so the two morph together. */
internal data class FocusStatusView(
    val label: String,
    val icon: ImageVector,
    val tone: Tone,
) {
    enum class Tone { ACCENT, NEUTRAL, BUSY, ERROR }
}

/** Visual + copy for one CTA state (pure mapping; strings localized via `tr`). */
internal data class FocusCtaView(
    val label: String,
    val icon: ImageVector?,
    val caption: String,
    /** Null when the button already says it. */
    val status: FocusStatusView?,
    /** Quieter words after the label, inside the button: the size of a download. */
    val detail: String? = null,
    /** [caption] is a warning about what the button does. */
    val warns: Boolean = false,
)

internal fun hubcapCtaView(cta: FocusCta, fetch: PalcoManifestFetch?, sizeLabel: String, version: PalcoGameVersion = PalcoGameVersion()): FocusCtaView {
    val pct = fetch?.fraction?.let(::formatPercent)
    return when (cta) {
        FocusCta.FETCHING -> FocusCtaView(
            label = if (pct != null) tr("Fetching · $pct", "Buscando · $pct") else tr("Fetching manifest", "Buscando manifest"),
            icon = null,
            caption = "",
            status = null,
        )
        FocusCta.QUEUED -> FocusCtaView(
            label = tr("Added to queue", "Na fila"),
            icon = Icons.Rounded.CheckCircle,
            caption = "",
            status = null,
        )
        FocusCta.RETRY -> FocusCtaView(
            label = tr("Try again", "Tentar de novo"),
            icon = Icons.Rounded.Refresh,
            caption = listOfNotNull(fetch?.failureTitle, fetch?.failureBody).joinToString(" · ")
                .ifBlank { tr("The manifest download failed.", "O download do manifest falhou.") },
            status = FocusStatusView(tr("Download failed", "Falha no download"), Icons.Rounded.ErrorOutline, FocusStatusView.Tone.ERROR),
        )
        FocusCta.OPEN_LIBRARY -> FocusCtaView(
            label = tr("Open library", "Abrir biblioteca"),
            icon = Icons.Rounded.LibraryMusic,
            caption = installedVersionLine(version) ?: tr("Already installed — it lives in your Library.", "Já instalado — está na sua Biblioteca."),
            status = FocusStatusView(tr("In library", "Na biblioteca"), Icons.Rounded.CheckCircle, FocusStatusView.Tone.ACCENT),
        )
        FocusCta.UNAVAILABLE -> FocusCtaView(
            label = tr("No manifest yet", "Sem manifest ainda"),
            icon = Icons.Rounded.CloudOff,
            caption = tr("Hubcap has no manifest for this game yet.", "O Hubcap ainda não tem manifest deste jogo."),
            status = null,
        )
        else -> FocusCtaView(
            label = tr("Download", "Baixar"),
            icon = Icons.Rounded.Download,
            caption = "",
            status = null,
            detail = sizeLabel.removePrefix("≈").trim().ifBlank { null },
        )
    }
}

/** The Android side of a page. What Hubcap is doing for the game reads the same on both sides. */
internal fun portCtaView(cta: FocusCta, port: PortView, fetch: PalcoManifestFetch?): FocusCtaView {
    val step = port.step
    val size = port.bytes?.let(::formatBytes)
    return when {
        step is PortStep.Working && cta == FocusCta.FETCHING && fetch == null ->
            FocusCtaView(label = PortCopy.working(step.work), icon = null, caption = PortCopy.caption(port), status = null)
        cta == FocusCta.RETRY && port.failure != null -> FocusCtaView(
            label = tr("Try again", "Tentar de novo"),
            icon = Icons.Rounded.Refresh,
            caption = "${port.failure.title.text}. ${port.failure.body.text}",
            status = null,
        )
        cta == FocusCta.DOWNLOAD -> FocusCtaView(
            label = tr("Download", "Baixar"),
            icon = Icons.Rounded.Download,
            caption = if (port.count > 1) "" else PortCopy.caption(port),
            status = null,
            detail = if (port.count > 1) PortCopy.versions(port.count) else size,
        )
        cta == FocusCta.INSTALL && step == PortStep.Replace -> FocusCtaView(
            label = PortCopy.replace(),
            icon = Icons.Rounded.DeleteOutline,
            caption = PortCopy.caption(port),
            status = null,
        )
        cta == FocusCta.INSTALL -> FocusCtaView(
            label = tr("Install", "Instalar"),
            icon = Icons.Rounded.InstallMobile,
            caption = PortCopy.caption(port),
            status = null,
        )
        cta == FocusCta.PLAY -> FocusCtaView(
            label = tr("Open", "Abrir"),
            icon = Icons.Rounded.PlayArrow,
            caption = PortCopy.caption(port),
            status = FocusStatusView(tr("Ready to play", "Pronto para jogar"), Icons.Rounded.CheckCircle, FocusStatusView.Tone.ACCENT),
        )
        else -> hubcapCtaView(cta, fetch, "")
    }
}

internal fun libraryCtaView(cta: FocusCta, openLabel: String, extras: List<String>, version: PalcoGameVersion = PalcoGameVersion()): FocusCtaView = if (cta == FocusCta.PLAY) {
    FocusCtaView(
        label = openLabel,
        icon = Icons.Rounded.PlayArrow,
        caption = installedVersionLine(version) ?: extras.joinToString(" · ").ifBlank { tr("Installed and ready.", "Instalado e pronto.") },
        status = FocusStatusView(tr("Ready to play", "Pronto para jogar"), Icons.Rounded.CheckCircle, FocusStatusView.Tone.ACCENT),
    )
} else {
    FocusCtaView(
        label = tr("Not ready yet", "Ainda não está pronto"),
        icon = Icons.Rounded.Schedule,
        caption = tr("Post-processing hasn't finished for this game.", "O pós-processamento deste jogo não terminou."),
        status = FocusStatusView(tr("Not ready yet", "Ainda não está pronto"), Icons.Rounded.Schedule, FocusStatusView.Tone.NEUTRAL),
    )
}

// ---------------------------------------------------------------------------------------------
// Top bar
// ---------------------------------------------------------------------------------------------

/** Tonal back button + source chip — the detail's M3E top app bar (no overline). */
@Composable
internal fun FocusTopBar(onBack: () -> Unit, source: FocusSource?, accent: Color, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val haptics = LocalAccelaHaptics.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        FilledTonalIconButton(
            onClick = {
                haptics.perform(AccelaHaptic.Tap)
                onBack()
            },
            modifier = Modifier.fillsIn(order = 1, from = FillFrom.PLACE).size(48.dp),
            shapes = IconButtonDefaults.shapes(),
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = c.surfaceContainerHigh.copy(alpha = 0.78f),
                contentColor = c.onSurface,
            ),
        ) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = tr("Back", "Voltar"))
        }
        if (source != null) SourceChip(source, accent)
    }
}

@Composable
internal fun SourceChip(source: FocusSource, accent: Color, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.heightIn(min = 32.dp),
        shape = PillShape,
        color = accent.copy(alpha = 0.14f).compositeOver(c.surfaceContainerHigh.copy(alpha = 0.72f)),
        contentColor = c.onSurface,
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(source.icon, contentDescription = null, tint = accent.readable(), modifier = Modifier.size(18.dp))
            Text(source.label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Title + live status chips
// ---------------------------------------------------------------------------------------------

@Composable
internal fun FocusHeadline(
    title: String,
    status: FocusStatusView?,
    metaChips: List<String>,
    accent: Color,
    titleSize: Int,
    titleLines: Int,
    /** Thor Companion: no top bar, so the source rides at the head of the chip row. */
    inlineSource: FocusSource? = null,
    /** Where height is short, the last tags give way to the photos. */
    chipLines: Int = Int.MAX_VALUE,
    modifier: Modifier = Modifier,
) {
    val c = MaterialTheme.colorScheme
    androidx.compose.foundation.layout.Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.displaySmall.copy(
                fontSize = titleSize.sp,
                lineHeight = (titleSize + 4).sp,
                letterSpacing = (-0.6).sp,
            ),
            fontWeight = FontWeight.ExtraBold,
            color = c.onBackground,
            maxLines = titleLines,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.lands(order = 0, part = { it.title }, grows = true),
        )
        // The tags come from Steam a moment after the title: the row opens for them.
        AnimatedVisibility(
            visible = inlineSource != null || status != null || metaChips.isNotEmpty(),
            enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) + expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()),
            exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) + shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec()),
        ) {
            FlowRow(
                modifier = Modifier.padding(top = 12.dp).lands(order = 1, part = { it.tags }).animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
                maxLines = chipLines,
            ) {
                if (inlineSource != null) SourceChip(inlineSource, accent)
                if (status != null) StatusChip(status, accent)
                metaChips.forEach { MetaChip(it) }
            }
        }
    }
}

/** Status chip that morphs (container colour + icon/label) as the action state changes. */
@Composable
internal fun StatusChip(status: FocusStatusView, accent: Color) {
    val c = MaterialTheme.colorScheme
    val reduced = rememberReducedMotion()
    val colorSpec = if (reduced) snap<Color>() else tween<Color>(durationMillis = 320)
    val container by animateColorAsState(
        when (status.tone) {
            FocusStatusView.Tone.ACCENT -> accent.copy(alpha = 0.22f).compositeOver(c.surfaceContainerHigh)
            FocusStatusView.Tone.BUSY -> accent.copy(alpha = 0.12f).compositeOver(c.surfaceContainerHigh)
            FocusStatusView.Tone.ERROR -> c.errorContainer
            FocusStatusView.Tone.NEUTRAL -> c.surfaceContainerHigh.copy(alpha = 0.78f)
        },
        colorSpec,
        label = "status-container",
    )
    val tint by animateColorAsState(
        when (status.tone) {
            FocusStatusView.Tone.ACCENT, FocusStatusView.Tone.BUSY -> accent.readable()
            FocusStatusView.Tone.ERROR -> c.onErrorContainer
            FocusStatusView.Tone.NEUTRAL -> c.onSurfaceVariant
        },
        colorSpec,
        label = "status-tint",
    )
    Surface(shape = PillShape, color = container, contentColor = if (status.tone == FocusStatusView.Tone.ERROR) c.onErrorContainer else c.onSurface) {
        AnimatedContent(
            targetState = status,
            contentKey = { it.label },
            transitionSpec = {
                if (reduced) {
                    fadeIn(tween(90)) togetherWith fadeOut(tween(60))
                } else {
                    (fadeIn(tween(200, delayMillis = 60)) + slideInVertically { it / 2 }) togetherWith
                        (fadeOut(tween(120)) + slideOutVertically { -it / 2 }) using SizeTransform(clip = false)
                }
            },
            label = "status-chip",
        ) { s ->
            Row(
                modifier = Modifier.padding(start = 10.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (s.tone == FocusStatusView.Tone.BUSY) {
                    LoadingIndicator(modifier = Modifier.size(18.dp), color = tint)
                } else {
                    Icon(s.icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                }
                Text(s.label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun MetaChip(text: String) {
    val c = MaterialTheme.colorScheme
    Surface(
        shape = PillShape,
        color = Color.Transparent,
        border = BorderStroke(1.dp, c.outlineVariant.copy(alpha = 0.7f)),
        contentColor = c.onSurfaceVariant,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Connected button group: morphing primary + one smaller half
// ---------------------------------------------------------------------------------------------

/**
 * M3E connected button group. [fill] (0..1) turns the primary into a progress surface; `null` with
 * a busy [cta] sweeps an indeterminate band. [fillWidth] = phone (primary stretches); otherwise
 * the group wraps its content (Thor title row). [side] is the smaller half; when it changes role
 * (Play → Cancel while an update is being fetched) the button stays and its content morphs.
 */
@Composable
internal fun FocusActionGroup(
    cta: FocusCta,
    view: FocusCtaView,
    fill: Float?,
    accent: Color,
    onAccent: Color,
    enabled: Boolean,
    onPrimary: () -> Unit,
    height: Dp,
    fillWidth: Boolean,
    modifier: Modifier = Modifier,
    /** Least width of the button when nothing is beside it. */
    aloneWidth: Dp = 180.dp,
    side: FocusSide? = null,
    onSide: (FocusSide) -> Unit = {},
) {
    val c = MaterialTheme.colorScheme
    val reduced = rememberReducedMotion()
    val haptics = LocalAccelaHaptics.current
    val busy = FocusCtaPolicy.isBusy(cta)
    val full = height / 2
    val inner = 10.dp
    val primarySource = remember { MutableInteractionSource() }
    val primaryPressed by primarySource.collectIsPressedAsState()
    val cornerSpec = if (reduced) snap<Dp>() else spring<Dp>(dampingRatio = 0.62f, stiffness = 520f)
    // Inner corners: small when connected; they round out on press (the M3E squeeze) or once the
    // smaller half has stepped aside.
    val primaryInner by animateDpAsState(if (side == null || (primaryPressed && enabled)) full else inner, cornerSpec, label = "cta-inner")
    val primaryScale by animateFloatAsState(
        if (primaryPressed && enabled && !reduced) 0.965f else 1f,
        if (reduced) snap() else spring(dampingRatio = 0.55f, stiffness = 600f),
        label = "cta-scale",
    )

    val colorSpec = if (reduced) snap<Color>() else tween<Color>(durationMillis = 280)
    val idleContainer = if (enabled || busy) accent else c.surfaceContainerHighest.copy(alpha = 0.82f)
    val base by animateColorAsState(
        when {
            cta == FocusCta.QUEUED -> accent
            busy -> lerp(c.surfaceContainerHigh, accent, 0.22f)
            cta == FocusCta.RETRY -> c.errorContainer.copy(alpha = 0.9f).compositeOver(c.surfaceContainerHigh)
            else -> idleContainer
        },
        colorSpec,
        label = "cta-base",
    )
    val content by animateColorAsState(
        when {
            cta == FocusCta.QUEUED -> onAccent
            busy -> c.onSurface
            cta == FocusCta.RETRY -> c.onErrorContainer
            enabled -> onAccent
            else -> c.onSurfaceVariant
        },
        colorSpec,
        label = "cta-content",
    )
    val fillColor = lerp(c.surfaceContainerHigh, accent, 0.62f)
    val fillAnim by animateFloatAsState(
        targetValue = fill ?: 0f,
        animationSpec = if (reduced) snap() else spring(dampingRatio = 0.9f, stiffness = 180f),
        label = "cta-fill",
    )
    // Only for the short fetches: a job can take an hour, and its progress is on its own screen.
    val indeterminate = (cta == FocusCta.FETCHING || cta == FocusCta.UPDATE_FETCHING) && fill == null
    // Read while drawing: the band moves without recomposing the button.
    val sweep: State<Float>? = if (indeterminate && !reduced && surfaceVisible()) {
        val t = rememberInfiniteTransition(label = "cta-sweep")
        t.animateFloat(0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart), label = "sweep")
    } else {
        null
    }

    Row(
        modifier = modifier.unfolds(order = 2).then(if (fillWidth) Modifier.fillMaxWidth() else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val shape = RoundedCornerShape(topStart = full, bottomStart = full, topEnd = primaryInner, bottomEnd = primaryInner)
        Box(
            modifier = Modifier
                .then(if (fillWidth) Modifier.weight(1f) else Modifier.widthIn(min = if (side == null) aloneWidth else if (side == FocusSide.TRAILER) 180.dp else 148.dp))
                .height(height)
                .graphicsLayer {
                    scaleX = primaryScale
                    scaleY = primaryScale
                }
                .clip(shape)
                .drawBehind {
                    drawRect(base)
                    if (busy && fillAnim > 0f) {
                        drawRect(fillColor, size = Size(size.width * fillAnim.coerceIn(0f, 1f), size.height))
                    }
                    if (indeterminate) {
                        val band = size.width * 0.42f
                        val x = -band + (size.width + band) * (sweep?.value ?: 0f)
                        drawRect(
                            brush = Brush.horizontalGradient(
                                listOf(fillColor.copy(alpha = 0f), fillColor, fillColor.copy(alpha = 0f)),
                                startX = x,
                                endX = x + band,
                            ),
                            topLeft = Offset(x, 0f),
                            size = Size(band, size.height),
                        )
                    }
                }
                .semantics {
                    if (busy) {
                        stateDescription = view.label
                        progressBarRangeInfo = if (fill != null) ProgressBarRangeInfo(fill, 0f..1f) else ProgressBarRangeInfo.Indeterminate
                    }
                }
                .clickable(
                    interactionSource = primarySource,
                    indication = LocalIndication.current,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = {
                        haptics.perform(AccelaHaptic.Tap)
                        onPrimary()
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = cta to view,
                contentKey = { it.first },
                transitionSpec = {
                    if (reduced) {
                        fadeIn(tween(90)) togetherWith fadeOut(tween(60))
                    } else {
                        (fadeIn(tween(220, delayMillis = 70)) + scaleIn(initialScale = 0.86f, animationSpec = spring(dampingRatio = 0.6f, stiffness = 420f))) togetherWith
                            (fadeOut(tween(110)) + scaleOut(targetScale = 1.08f, animationSpec = tween(140))) using SizeTransform(clip = false)
                    }
                },
                label = "cta-content",
            ) { (state, shown) ->
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    if (state == FocusCta.FETCHING || shown.icon == null) {
                        LoadingIndicator(modifier = Modifier.size(26.dp), color = content)
                    } else {
                        Icon(shown.icon, contentDescription = null, tint = content, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    LabelAndDetail(
                        label = {
                            Text(
                                // Same key → recomposed in place: the % ticks without re-running the morph.
                                text = shown.label,
                                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                fontWeight = FontWeight.Bold,
                                color = content,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        detail = {
                            if (shown.detail != null) Text(
                                text = shown.detail,
                                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                color = content.copy(alpha = 0.74f),
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(start = 10.dp),
                            )
                        },
                    )
                }
            }
        }
        // What the half showed last, so it keeps its icon while it steps aside.
        var lastSide by remember { mutableStateOf(side) }
        if (side != null) lastSide = side
        AnimatedVisibility(
            visible = side != null,
            enter = if (reduced) fadeIn(tween(90)) else fadeIn(tween(200, delayMillis = 80)) + expandHorizontally(spring(dampingRatio = 0.8f, stiffness = 380f), expandFrom = Alignment.Start),
            exit = if (reduced) fadeOut(tween(60)) else fadeOut(tween(120)) + shrinkHorizontally(spring(dampingRatio = 0.9f, stiffness = 420f), shrinkTowards = Alignment.Start),
        ) {
            lastSide?.let { SideHalf(it, accent, height, inner, cornerSpec, reduced) { onSide(it) } }
        }
    }
}

private fun FocusSide.icon(): ImageVector = when (this) {
    FocusSide.TRAILER -> Icons.Rounded.Movie
    FocusSide.PLAY -> Icons.Rounded.SportsEsports
    FocusSide.RUNNERS -> Icons.Rounded.KeyboardArrowDown
    FocusSide.LIBRARY -> Icons.Rounded.LibraryMusic
    FocusSide.CANCEL_UPDATE, FocusSide.CANCEL_APP -> Icons.Rounded.Close
    FocusSide.VERSIONS -> Icons.Rounded.SwapHoriz
    FocusSide.PAGE -> Icons.AutoMirrored.Rounded.OpenInNew
    FocusSide.UPDATE_APP -> Icons.Rounded.SystemUpdateAlt
}

private fun FocusSide.spoken(): String = when (this) {
    FocusSide.TRAILER -> tr("Watch trailer", "Ver trailer")
    FocusSide.PLAY -> tr("Open the game", "Abrir o jogo")
    FocusSide.RUNNERS -> tr("Ways to open the game", "Formas de abrir o jogo")
    FocusSide.LIBRARY -> tr("Open library", "Abrir biblioteca")
    FocusSide.CANCEL_UPDATE -> tr("Cancel this update", "Cancelar esta atualização")
    FocusSide.VERSIONS -> tr("Other versions", "Outras versões")
    FocusSide.PAGE -> tr("Open its page", "Abrir a página")
    FocusSide.UPDATE_APP -> tr("Update the app", "Atualizar o app")
    FocusSide.CANCEL_APP -> tr("Cancel", "Cancelar")
}

@Composable
private fun SideHalf(
    side: FocusSide,
    accent: Color,
    height: Dp,
    inner: Dp,
    cornerSpec: FiniteAnimationSpec<Dp>,
    reduced: Boolean,
    onClick: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val haptics = LocalAccelaHaptics.current
    val full = height / 2
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val innerCorner by animateDpAsState(if (pressed) full else inner, cornerSpec, label = "side-inner")
    Box(
        modifier = Modifier
            .height(height)
            .widthIn(min = height + 6.dp)
            .pressScale(source, pressedScale = 0.92f)
            .clip(RoundedCornerShape(topStart = innerCorner, bottomStart = innerCorner, topEnd = full, bottomEnd = full))
            .drawBehind { drawRect(accent.copy(alpha = 0.22f).compositeOver(c.surfaceContainerHigh)) }
            .semantics { contentDescription = side.spoken() }
            .clickable(
                interactionSource = source,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = {
                    haptics.perform(AccelaHaptic.Tap)
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = side,
            transitionSpec = {
                if (reduced) {
                    fadeIn(tween(90)) togetherWith fadeOut(tween(60))
                } else {
                    (fadeIn(tween(200, delayMillis = 60)) + scaleIn(initialScale = 0.7f, animationSpec = spring(dampingRatio = 0.6f, stiffness = 420f))) togetherWith
                        (fadeOut(tween(100)) + scaleOut(targetScale = 0.7f, animationSpec = tween(120))) using SizeTransform(clip = false)
                }
            },
            contentAlignment = Alignment.Center,
            label = "side-content",
        ) { shown ->
            if (shown == FocusSide.PLAY) {
                Row(
                    modifier = Modifier.padding(start = 16.dp, end = 20.dp).clearAndSetSemantics {},
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Icon(shown.icon(), contentDescription = null, tint = c.onSurface, modifier = Modifier.size(22.dp))
                    Text(tr("Play", "Jogar"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = c.onSurface, maxLines = 1)
                }
            } else {
                Icon(shown.icon(), contentDescription = null, tint = c.onSurface, modifier = Modifier.size(if (shown == FocusSide.TRAILER) height * 0.46f else 24.dp))
            }
        }
    }
}

/** One live line under the action group (what happens next / what is happening). */
@Composable
internal fun FocusCaption(
    text: String,
    error: Boolean,
    modifier: Modifier = Modifier,
    indent: Dp = 8.dp,
    align: TextAlign = TextAlign.Start,
    maxLines: Int = 2,
    warning: Boolean = false,
) {
    val c = MaterialTheme.colorScheme
    val tone = if (warning) LocalAccelaColors.current.warning else c.onSurfaceVariant
    val reduced = rememberReducedMotion()
    AnimatedContent(
        targetState = text,
        transitionSpec = {
            if (reduced) fadeIn(tween(90)) togetherWith fadeOut(tween(60))
            else (fadeIn(tween(220, delayMillis = 60)) + slideInVertically { it / 3 }) togetherWith fadeOut(tween(110))
        },
        label = "focus-caption",
        modifier = modifier.fillMaxWidth(),
    ) { t ->
        Text(
            text = t,
            style = MaterialTheme.typography.bodyMedium,
            color = if (error) c.error else tone,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            textAlign = align,
            modifier = Modifier.fillMaxWidth().padding(horizontal = indent),
        )
    }
}

/** What a button does, whole, and beside it what comes with it, only where both fit. */
@Composable
private fun LabelAndDetail(label: @Composable () -> Unit, detail: @Composable () -> Unit) {
    Layout(contents = listOf(label, detail)) { (labels, details), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val name = labels.first().measure(loose)
        val extra = details.firstOrNull()?.takeIf { name.width + it.maxIntrinsicWidth(name.height) <= constraints.maxWidth }?.measure(loose)
        val height = maxOf(name.height, extra?.height ?: 0)
        layout(name.width + (extra?.width ?: 0), height) {
            name.placeRelative(0, (height - name.height) / 2)
            extra?.placeRelative(name.width, (height - extra.height) / 2)
        }
    }
}
