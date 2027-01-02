@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.tachibanalabs.accela.ui.stage

import com.tachibanalabs.accela.ui.community.CommunityPill
import com.tachibanalabs.accela.ui.community.CommunityVerdict
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.DeleteOutline
import com.tachibanalabs.accela.ui.ports.PortCopy
import com.tachibanalabs.accela.ui.ports.PortView
import com.tachibanalabs.accela.ui.state.PortStep
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tachibanalabs.accela.R
import com.tachibanalabs.accela.ui.components.LainGifs
import com.tachibanalabs.accela.ui.components.PressDefaults
import com.tachibanalabs.accela.ui.components.expressiveClickable
import com.tachibanalabs.accela.ui.components.surfaceVisible
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.runner.nextStep
import com.tachibanalabs.accela.ui.runner.stageOpenLabel
import com.tachibanalabs.accela.ui.theme.AccelaHaptic
import com.tachibanalabs.accela.ui.theme.AccelaMotion
import com.tachibanalabs.accela.ui.theme.readable
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion
import kotlinx.coroutines.delay

/*
 * The life of a download: processing → success / error, on the second screen and in Home.
 *
 * Second screen (STAGE): Lain inside a wavy progress ring beside a very large percentage, the pipeline
 * rail and one connected row of numbers + cancel. Success folds the ring into a badge; error freezes it
 * where it stopped. The game itself (trailer, photos, name) is on the main display while Home is open;
 * on any other tab this screen adds the game's name and nothing else changes.
 *
 * Main display (PANORAMA / TALL): the game's art behind everything ([JobArtwork]), linear wavy progress and
 * the full action set (queue, console).
 */

@Composable
private fun arrangementFor(ctx: StageContext, width: Dp, height: Dp): StageArrangement = when {
    ctx.phone -> if (ctx.wide) StageArrangement.PANORAMA else StageArrangement.TALL
    ctx.job != null -> if (ctx.job.lying) StageArrangement.PANORAMA else StageArrangement.TALL
    else -> stageArrangementOf(width.value, height.value)
}

/** Status chip for a scene: in the Companion's top bar, or inside the scene when embedded. */
@Composable
internal fun stageStatusOf(scene: CompanionScene): FocusStatusView? = when (scene.moment) {
    CompanionMoment.PROCESSING -> if (scene.state.mode == PalcoMode.PAUSED) {
        FocusStatusView(tr("Paused", "Pausado"), Icons.Rounded.Pause, FocusStatusView.Tone.NEUTRAL)
    } else {
        val phase = scene.state.processing?.phase ?: PalcoPhase.DEPOTS
        FocusStatusView(jobPhaseLabel(phase, scene.state.processing?.isUpdate == true), Icons.Rounded.Download, FocusStatusView.Tone.BUSY)
    }
    CompanionMoment.SUCCESS ->
        FocusStatusView(scene.state.success?.let { s -> s.port?.let(::portTitle) ?: s.updatedLabel } ?: tr("Ready to play", "Pronto para jogar"), Icons.Rounded.CheckCircle, FocusStatusView.Tone.ACCENT)
    CompanionMoment.ERROR ->
        FocusStatusView(
            if (scene.state.error?.isUpdate == true) tr("Update failed", "Falha na atualização") else tr("Download failed", "Falha no download"),
            Icons.Rounded.ErrorOutline,
            FocusStatusView.Tone.ERROR,
        )
    CompanionMoment.DEPOTS -> depotsStatus()
    else -> null
}

// ---------------------------------------------------------------------------------------------
// Processing
// ---------------------------------------------------------------------------------------------

@Composable
internal fun ProcessingMoment(scene: CompanionScene, ctx: StageContext) {
    val state = scene.state
    val p = state.processing ?: state.paused ?: return
    val paused = state.mode == PalcoMode.PAUSED
    val reduced = rememberReducedMotion()
    // Ticks arrive in steps; the ring, the wave and the number glide between them together.
    val progress = animateFloatAsState(
        targetValue = p.progress?.coerceIn(0f, 1f) ?: 0f,
        animationSpec = if (reduced) snap() else AccelaMotion.progress,
        label = "job-progress",
    )
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        when (val arrangement = arrangementFor(ctx, maxWidth, maxHeight)) {
            StageArrangement.STAGE -> DownloadStage(scene, ctx, p, paused, progress)
            else -> ProcessingFrame(scene, ctx, p, paused, progress, panorama = arrangement == StageArrangement.PANORAMA)
        }
    }
}

/**
 * Whose job it is, on the second screen: said only while the main display is on something else (Search,
 * Library). On Home the game is up there, large, and the line folds away.
 */
@Composable
private fun JobOwner(name: String, scene: CompanionScene, modifier: Modifier = Modifier) {
    val reduced = rememberReducedMotion()
    AnimatedVisibility(
        visible = !scene.state.gameOnTop,
        enter = if (reduced) fadeIn(tween(90)) else fadeIn(tween(260, delayMillis = 80)) + expandVertically(AccelaMotion.morph()),
        exit = if (reduced) fadeOut(tween(60)) else fadeOut(tween(140)) + shrinkVertically(AccelaMotion.morph()),
        modifier = modifier,
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Second screen: how much, how fast, which step, cancel. One composition on every tab of the main display. */
@Composable
private fun DownloadStage(scene: CompanionScene, ctx: StageContext, p: PalcoProcessing, paused: Boolean, progress: State<Float>) {
    val art = if (paused) R.raw.fauux_eye else phaseArt(p.phase)
    val ring = if (p.progress == null && !paused) OrbRing.Busy else remember(paused, progress) { OrbRing.Progress(still = paused) { progress.value } }
    StageFill(textHeight = 128.dp) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            val orb = minOf(maxHeight, maxWidth * 0.46f, 250.dp)
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(26.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LainOrb(gifRes = art, ring = ring, tint = ctx.colors.accent, modifier = Modifier.size(orb))
                Column {
                    JobOwner(stageTitleOf(scene.state, scene.moment), scene)
                    Percent(known = p.progress != null, progress = progress, paused = paused, colors = ctx.colors, size = 84)
                    freshDetail(p)?.let { detail ->
                        Text(
                            text = detail,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        PhaseRail(p, ctx.colors, paused)
        Spacer(Modifier.height(10.dp))
        NumbersOrConfirm(p, ctx)
    }
}

/** Lain changes with the work: the NAVI unit reads the zip, she surfaces while it downloads… */
private fun phaseArt(phase: PalcoPhase): Int = when (phase) {
    PalcoPhase.ZIP -> LainGifs.LAIN2
    PalcoPhase.DEPOTS -> R.raw.fauux_lain
    PalcoPhase.STEAMLESS -> LainGifs.LAIN5
    PalcoPhase.GOLDBERG, PalcoPhase.DONE -> LainGifs.LAIN11
}

@Composable
private fun TitleAndPercent(scene: CompanionScene, ctx: StageContext, p: PalcoProcessing, paused: Boolean, progress: State<Float>) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            JobTitle(stageTitleOf(scene.state, scene.moment), scene.gameKey, size = 26, lines = 1)
            Spacer(Modifier.height(2.dp))
            val line = freshDetail(p) ?: scene.store?.tags?.takeIf { it.isNotEmpty() }?.joinToString(" · ")
            if (line != null) Text(
                text = line,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (ctx.embedded) CommunityPill(scene.state.jobCommunity, room = 130.dp, onClick = { ctx.onOpenCommunity(null) }, modifier = Modifier.padding(end = 16.dp))
        Percent(known = p.progress != null, progress = progress, paused = paused, colors = ctx.colors, size = 52)
    }
}

/** Upright: the number, and beside it what is being done. Always one line, so the art above holds still. */
@Composable
private fun PercentAndDetail(p: PalcoProcessing, ctx: StageContext, paused: Boolean, progress: State<Float>) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Percent(known = p.progress != null, progress = progress, paused = paused, colors = ctx.colors, size = 56)
        Column(Modifier.weight(1f).padding(start = 16.dp), horizontalAlignment = Alignment.End) {
            freshDetail(p)?.let { detail ->
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.82f),
                    textAlign = TextAlign.End,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ProcessingFrame(
    scene: CompanionScene,
    ctx: StageContext,
    p: PalcoProcessing,
    paused: Boolean,
    progress: State<Float>,
    panorama: Boolean,
) {
    val queueSize = scene.state.queue.size
    var confirming by rememberConfirm()
    JobPage(ctx, fallbackGif = if (paused) R.raw.fauux_eye else phaseArt(p.phase)) { named ->
        Column(modifier = Modifier.fillMaxWidth()) {
            if (ctx.embedded) {
                // The rail names the step; up here, only that it is paused and what comes after.
                val status = stageStatusOf(scene).takeIf { paused }
                val next = nextInQueue(scene.state.queue)
                if (status != null || next != null) {
                    val more = waitingAfterNext(scene.state.queue)
                    // Lying down this line may reach the top, where the way back is.
                    Box(Modifier.padding(start = if (panorama) 52.dp else 0.dp)) {
                        ChipRow(
                            status,
                            ctx.colors.accent,
                            listOfNotNull(next?.let { tr("Next: $it", "A seguir: $it") + if (more > 0) " +$more" else "" }),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
            val known = p.progress != null
            if (panorama) {
                // Short and wide: title and number share a line so the actions stay on screen.
                TitleAndPercent(scene, ctx, p, paused, progress)
                Spacer(Modifier.height(10.dp))
                WavyBar(known = known || paused, progress = progress, paused = paused, colors = ctx.colors)
                Spacer(Modifier.height(12.dp))
            } else {
                if (!named) {
                    JobTitle(stageTitleOf(scene.state, scene.moment), scene.gameKey)
                    Spacer(Modifier.height(6.dp))
                }
                PercentAndDetail(p, ctx, paused, progress)
                Spacer(Modifier.height(8.dp))
                WavyBar(known = known || paused, progress = progress, paused = paused, colors = ctx.colors)
                Spacer(Modifier.height(14.dp))
            }
            PhaseRail(p, ctx.colors, paused)
            Spacer(Modifier.height(10.dp))
            JobNumbers(p)
            if (ctx.embedded && !panorama) CommunityVerdict(scene.state.jobCommunity, onOpen = { ctx.onOpenCommunity(null) }, modifier = Modifier.padding(top = 10.dp))
            Spacer(Modifier.height(12.dp))
            ConfirmSwap(
                confirming = confirming,
                update = p.isUpdate,
                onKeep = { confirming = false },
                onCancel = ctx.onCancel,
            ) {
                JobActions(
                    primary = null,
                    secondary = buildList {
                        add(JobAction(tr("Cancel", "Cancelar"), Icons.Rounded.Close, { if (ctx.hostConfirmsCancel) ctx.onCancel() else confirming = true }))
                        ctx.onOpenQueue?.let { open ->
                            add(JobAction(if (queueSize > 1) tr("Queue · $queueSize", "Fila · $queueSize") else tr("Queue", "Fila"), Icons.AutoMirrored.Rounded.QueueMusic, open, AccelaHaptic.Expand))
                        }
                        if (ctx.embedded) add(consoleAction())
                    },
                    colors = ctx.colors,
                )
            }
        }
    }
}

@Composable
private fun consoleAction() = JobAction(tr("Console", "Console"), Icons.Rounded.Terminal, { PalcoActions.onOpenConsole() }, AccelaHaptic.Expand)

/** The line under the title. An update says which build it is bringing; the rail names the step. */
internal fun detailLine(p: PalcoProcessing): String {
    val phase = phaseLabel(p.phase)
    val detail = p.updateLabel ?: localizeDetail(p.detail)?.takeIf { it.isNotBlank() && it != phase }
    // "Content 1 of 2" already counts: the total is only added to lines that don't.
    val count = p.filesLabel.takeIf { p.updateLabel != null || detail == null }
    return listOfNotNull(detail ?: phase, count).joinToString(" · ")
}

/** [detailLine], when it says more than the step already named on the rail ("Content 1 of 2", "Connecting to the server"). */
internal fun freshDetail(p: PalcoProcessing): String? =
    detailLine(p).takeIf { line -> line.any(Char::isDigit) || !line.startsWith(jobPhaseLabel(p.phase, p.isUpdate)) }

private data class JobNumber(val value: String, val label: String, val weight: Float)

private fun numbersOf(p: PalcoProcessing): List<JobNumber> = listOf(
    JobNumber(p.speedBps?.takeIf { it > 0L }?.let(::fmtSpeed) ?: "—", tr("Speed", "Velocidade"), 1f),
    // Before the first byte the only thing known is how big it is. The byte count is the longest.
    JobNumber(progressBytesLabel(p.bytesDone, p.bytesTotal), if (p.bytesDone > 0L) tr("Downloaded", "Baixado") else tr("Size", "Tamanho"), 1.4f),
    JobNumber(etaSeconds(p.progress, p.bytesTotal, p.speedBps)?.let(::formatDuration) ?: "—", tr("Remaining", "Restante"), 1f),
)

/** The number you read from across the room; "Preparing" while there is no honest number yet. */
@Composable
private fun Percent(known: Boolean, progress: State<Float>, paused: Boolean, colors: StageColors, size: Int) {
    val c = MaterialTheme.colorScheme
    val reduced = rememberReducedMotion()
    AnimatedContent(
        targetState = known,
        transitionSpec = {
            if (reduced) {
                fadeIn(tween(90)) togetherWith fadeOut(tween(60))
            } else {
                ((fadeIn(tween(220)) + slideInVertically { it / 3 }) togetherWith (fadeOut(tween(120)) + slideOutVertically { -it / 3 }))
                    .using(SizeTransform(clip = false))
            }
        },
        label = "job-percent",
    ) { determinate ->
        Text(
            text = if (determinate) formatPercent(progress.value) else tr("Preparing", "Preparando"),
            style = MaterialTheme.typography.displayMedium.copy(
                fontSize = if (determinate) size.sp else (size * 0.5f).sp,
                lineHeight = (size + 4).sp,
                fontFeatureSettings = "tnum",
                letterSpacing = (-1).sp,
            ),
            fontWeight = FontWeight.Black,
            color = if (paused) c.onSurfaceVariant else colors.accent.readable(),
            maxLines = 1,
        )
    }
}

@Composable
private fun WavyBar(known: Boolean, progress: State<Float>, paused: Boolean, colors: StageColors) {
    val reduced = rememberReducedMotion()
    val modifier = Modifier.fillMaxWidth().height(14.dp)
    val track = colors.accent.copy(alpha = 0.18f)
    if (known) {
        LinearWavyProgressIndicator(
            progress = { progress.value },
            modifier = modifier,
            color = colors.accent.readable(),
            trackColor = track,
            amplitude = { if (paused || reduced || it <= 0.03f || it >= 0.97f) 0f else 1f },
            waveSpeed = if (surfaceVisible()) WavyProgressIndicatorDefaults.LinearDeterminateWavelength else 0.dp,
        )
    } else {
        LinearWavyProgressIndicator(modifier = modifier, color = colors.accent.readable(), trackColor = track)
    }
}

// ---------------------------------------------------------------------------------------------
// Pipeline rail
// ---------------------------------------------------------------------------------------------

private fun phaseIcon(phase: PalcoPhase): ImageVector = when (phase) {
    PalcoPhase.ZIP -> Icons.Rounded.FolderZip
    PalcoPhase.DEPOTS -> Icons.Rounded.Download
    PalcoPhase.STEAMLESS -> Icons.Rounded.LockOpen
    PalcoPhase.GOLDBERG -> Icons.Rounded.Extension
    PalcoPhase.DONE -> Icons.Rounded.Flag
}

/** Share of the rail for the active step: long names get more room so they are read whole. */
internal fun railWeight(label: String): Float = if (label.length > 11) 4f else 2.6f

/**
 * Zip → download → preparation → compatibility → finish, as one connected bar. The step being worked on
 * is the wide one with its name; when the job moves on, the width travels to the next step.
 */
@Composable
private fun PhaseRail(p: PalcoProcessing, colors: StageColors, paused: Boolean) {
    val c = MaterialTheme.colorScheme
    val reduced = rememberReducedMotion()
    val steps = remember(p.phase, p.steamlessPlanned, p.goldbergPlanned) { phaseSteps(p.phase, p.steamlessPlanned, p.goldbergPlanned) }
    val at = steps.indexOfFirst { it.state == PhaseStep.State.ACTIVE } + 1
    val current = jobPhaseLabel(p.phase, p.isUpdate)
    val spoken = tr("Step $at of ${steps.size}: $current", "Etapa $at de ${steps.size}: $current")
    Row(
        modifier = Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = spoken },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        steps.forEachIndexed { i, step ->
            val active = step.state == PhaseStep.State.ACTIVE
            val done = step.state == PhaseStep.State.DONE
            val weight by animateFloatAsState(if (active) railWeight(current) else 1f, if (reduced) snap() else AccelaMotion.spatial, label = "rail-weight")
            val glow by animateFloatAsState(
                when {
                    active && !paused -> 0.92f
                    active -> 0.40f
                    done -> 0.26f
                    else -> 0f
                },
                if (reduced) snap() else tween(320),
                label = "rail-fill",
            )
            val fill = colors.accent.copy(alpha = glow).compositeOver(c.surfaceContainerHigh.copy(alpha = 0.7f))
            val ink = when {
                active && !paused -> colors.onAccent
                done -> colors.accent
                else -> c.onSurfaceVariant.copy(alpha = 0.72f)
            }
            Surface(
                modifier = Modifier.weight(weight).height(34.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)),
                shape = connectedShape(i, steps.lastIndex, outer = 17.dp, inner = 6.dp),
                color = fill,
                contentColor = ink,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(if (done) Icons.Rounded.Check else phaseIcon(step.phase), contentDescription = null, modifier = Modifier.size(18.dp))
                    AnimatedVisibility(
                        visible = active,
                        enter = if (reduced) fadeIn(tween(90)) else fadeIn(tween(220, delayMillis = 80)) + expandHorizontally(AccelaMotion.morph()),
                        exit = if (reduced) fadeOut(tween(60)) else fadeOut(tween(90)) + shrinkHorizontally(AccelaMotion.morph()),
                    ) {
                        Text(
                            text = jobPhaseLabel(step.phase, p.isUpdate),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Numbers + cancel
// ---------------------------------------------------------------------------------------------

/** "Cancel?" steps back by itself: a second screen is easily brushed by a hand. */
private const val CONFIRM_MS = 8_000L

@Composable
private fun rememberConfirm(): MutableState<Boolean> {
    val confirming = remember { mutableStateOf(false) }
    LaunchedEffect(confirming.value) {
        if (confirming.value) {
            delay(CONFIRM_MS)
            confirming.value = false
        }
    }
    return confirming
}

/** The whole row turns into the question (and back), instead of a dialog over the scene. */
@Composable
private fun ConfirmSwap(confirming: Boolean, update: Boolean, onKeep: () -> Unit, onCancel: () -> Unit, resting: @Composable () -> Unit) {
    val reduced = rememberReducedMotion()
    AnimatedContent(
        targetState = confirming,
        transitionSpec = {
            if (reduced) {
                fadeIn(tween(90)) togetherWith fadeOut(tween(60))
            } else {
                ((fadeIn(tween(200, delayMillis = 60)) + scaleIn(AccelaMotion.morphScale, initialScale = 0.94f)) togetherWith
                    (fadeOut(tween(110)) + scaleOut(tween(110), targetScale = 0.97f))).using(SizeTransform(clip = false))
            }
        },
        label = "cancel-confirm",
    ) { asking ->
        if (!asking) {
            resting()
        } else {
            val c = MaterialTheme.colorScheme
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                ConfirmPart(if (update) tr("Keep updating", "Continuar atualizando") else tr("Keep downloading", "Continuar baixando"), Icons.Rounded.Download, c.surfaceContainerHighest, c.onSurface, 0, AccelaHaptic.Tap, onKeep)
                ConfirmPart(cancelLabel(update), Icons.Rounded.Close, c.errorContainer, c.onErrorContainer, 1, AccelaHaptic.Reject, onCancel)
            }
        }
    }
}

private fun cancelLabel(update: Boolean): String =
    if (update) tr("Cancel update", "Cancelar atualização") else tr("Cancel download", "Cancelar download")

@Composable
private fun RowScope.ConfirmPart(
    label: String,
    icon: ImageVector,
    container: Color,
    content: Color,
    index: Int,
    haptic: AccelaHaptic,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier.weight(1f).expressiveClickable(pressedScale = PressDefaults.Card, haptic = haptic, shape = connectedShape(index, 1), onClick = onClick),
        shape = connectedShape(index, 1),
        color = container,
        contentColor = content,
    ) {
        Row(
            modifier = Modifier.heightIn(min = 60.dp).padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 2)
        }
    }
}

/** Speed · downloaded · remaining as one connected group; [tail] adds more parts to it. */
@Composable
private fun JobNumbers(p: PalcoProcessing, tailParts: Int = 0, tail: @Composable (last: Int) -> Unit = {}) {
    val c = MaterialTheme.colorScheme
    val numbers = numbersOf(p)
    val last = numbers.lastIndex + tailParts
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        numbers.forEachIndexed { i, n ->
            Surface(
                modifier = Modifier.weight(n.weight).height(partHeight()),
                shape = connectedShape(i, last),
                color = c.surfaceContainerHigh.copy(alpha = 0.62f),
                contentColor = c.onSurface,
            ) {
                Column(
                    modifier = Modifier.padding(start = if (i == 0) 14.dp else 11.dp, end = 4.dp).semantics(mergeDescendants = true) {},
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = n.value,
                        style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum", letterSpacing = 0.sp),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(n.label, style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        tail(last)
    }
}

@Composable
private fun partHeight(): Dp = 60.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)

/** Second screen: the numbers and cancel in one row that can turn into the question. */
@Composable
private fun NumbersOrConfirm(p: PalcoProcessing, ctx: StageContext) {
    var confirming by rememberConfirm()
    ConfirmSwap(confirming, p.isUpdate, onKeep = { confirming = false }, onCancel = ctx.onCancel) {
        JobNumbers(p, tailParts = 1) { last ->
            IconPart(Icons.Rounded.Close, cancelLabel(p.isUpdate), last, last, AccelaHaptic.Tap) {
                if (ctx.hostConfirmsCancel) ctx.onCancel() else confirming = true
            }
        }
    }
}

@Composable
private fun IconPart(icon: ImageVector, label: String, index: Int, last: Int, haptic: AccelaHaptic, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .width(56.dp)
            .height(partHeight())
            .expressiveClickable(role = Role.Button, haptic = haptic, shape = connectedShape(index, last), onClick = onClick),
        shape = connectedShape(index, last),
        color = c.surfaceContainerHighest.copy(alpha = 0.86f),
        contentColor = c.onSurface,
    ) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, contentDescription = label, modifier = Modifier.size(22.dp)) }
    }
}

// ---------------------------------------------------------------------------------------------
// Success
// ---------------------------------------------------------------------------------------------

@Composable
internal fun SuccessMoment(scene: CompanionScene, ctx: StageContext) {
    val s = scene.state.success ?: return
    val game = PalcoLibraryFocus(
        gameName = s.gameName,
        appId = s.appId,
        sizeBytes = s.sizeBytes,
        goldberg = s.goldbergApplied,
        steamless = s.steamlessApplied,
        ready = true,
        path = s.path,
    )
    // Only the outcome: how the game was made ready stays in the console.
    val facts = listOfNotNull(s.sizeBytes.takeIf { it > 0L }?.let(::fmtBytes))
    val port = s.port
    val open = if (port != null) portAction(port) else JobAction(
        stageOpenLabel(scene.state.runners, scene.state.choosingRunner, ctx.embedded),
        Icons.Rounded.PlayArrow,
        { PalcoActions.onOpenGame(game) },
        AccelaHaptic.Confirm,
    )
    val library = JobAction(tr("Library", "Biblioteca"), Icons.Rounded.LibraryMusic, { PalcoActions.onOpenLibrary() })
    val done = JobAction(tr("Done", "Concluir"), Icons.Rounded.Check, ctx.onDismiss, AccelaHaptic.Confirm)

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val arrangement = arrangementFor(ctx, maxWidth, maxHeight)
        when (arrangement) {
            StageArrangement.STAGE -> StageFill(textHeight = 180.dp) {
                BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    LainBadge(LainGifs.LAIN11, ctx, minOf(maxHeight, 220.dp), done = true)
                }
                Spacer(Modifier.height(16.dp))
                JobOwner(s.gameName, scene)
                JobTitle(port?.let(::portTitle) ?: s.updatedLabel ?: tr("Ready to play", "Pronto para jogar"), gameKey = null, size = 32, lines = 1)
                Spacer(Modifier.height(10.dp))
                if (port != null) {
                    Text(portText(port), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
                } else {
                    ChipRow(null, ctx.colors.accent, facts)
                }
                Spacer(Modifier.height(16.dp))
                JobActions(open, listOf(library, done), ctx.colors)
            }
            else -> JobPage(ctx, LainGifs.LAIN11) { named ->
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (named) {
                        // The art says which game; the words say how it went.
                        JobTitle(stageStatusOf(scene)?.label.orEmpty(), gameKey = null)
                    } else {
                        ChipRow(stageStatusOf(scene), ctx.colors.accent, facts)
                        Spacer(Modifier.height(12.dp))
                        JobTitle(s.gameName, scene.gameKey, lines = 3)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        port?.let(::portText) ?: nextStep(scene.state.runners, updated = s.updatedLabel != null),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(22.dp))
                    JobActions(open, if (ctx.embedded) listOf(library, done, consoleAction()) else listOf(library, done), ctx.colors)
                }
            }
        }
    }
}

/** The files arrived; what is left for the Android version to open. */
private fun portAction(port: PortView): JobAction {
    val step = port.step
    val act = { PalcoActions.onPort(port.appId, PortAction.MAIN) }
    return when {
        port.failure != null -> JobAction(tr("Try again", "Tentar de novo"), Icons.Rounded.Refresh, act, AccelaHaptic.Confirm)
        step is PortStep.Working -> JobAction(PortCopy.working(step.work), Icons.Rounded.HourglassTop, {}, enabled = false)
        step is PortStep.Get -> JobAction(tr("Get the app", "Baixar o app"), Icons.Rounded.Download, act, AccelaHaptic.Confirm)
        step == PortStep.Install -> JobAction(tr("Install", "Instalar"), Icons.Rounded.InstallMobile, act, AccelaHaptic.Confirm)
        step == PortStep.Replace -> JobAction(PortCopy.replace(), Icons.Rounded.DeleteOutline, act, AccelaHaptic.Confirm)
        else -> JobAction(tr("Open", "Abrir"), Icons.Rounded.PlayArrow, act, AccelaHaptic.Confirm)
    }
}

private fun portText(port: PortView): String = port.failure?.let { "${it.title.text}. ${it.body.text}" } ?: PortCopy.caption(port)

private fun portTitle(port: PortView): String = when (port.step) {
    PortStep.Open -> tr("Ready to play", "Pronto para jogar")
    is PortStep.Working -> tr("Almost there", "Quase lá")
    else -> tr("One step left", "Falta um passo")
}

// ---------------------------------------------------------------------------------------------
// Error
// ---------------------------------------------------------------------------------------------

@Composable
internal fun ErrorMoment(scene: CompanionScene, ctx: StageContext) {
    val e = scene.state.error ?: return
    val c = MaterialTheme.colorScheme
    val retry = JobAction(tr("Try again", "Tentar de novo"), Icons.Rounded.Refresh, { PalcoActions.onRetryLast() }, AccelaHaptic.Confirm)
    val dismiss = JobAction(tr("Dismiss", "Descartar"), Icons.Rounded.Close, ctx.onDismiss)
    // 0 % and 100 % say nothing about where it stopped.
    val stoppedAt = e.stoppedAt?.takeIf { it in 0.01f..0.995f }
    val headline = e.title
    val stopped = stoppedAt?.let { tr("Stopped at ${formatPercent(it)}", "Parou em ${formatPercent(it)}") }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val arrangement = arrangementFor(ctx, maxWidth, maxHeight)
        when (arrangement) {
            StageArrangement.STAGE -> StageFill(textHeight = 200.dp) {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    LainOrb(R.raw.fauux_eye, OrbRing.Stopped(stoppedAt), c.error, Modifier.size(minOf(maxHeight, 240.dp)))
                }
                Spacer(Modifier.height(14.dp))
                e.gameName?.let { JobOwner(it, scene) }
                JobTitle(headline, gameKey = null, size = 28, lines = 2)
                Spacer(Modifier.height(4.dp))
                Text(e.message, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(10.dp))
                ChipRow(null, ctx.colors.accent, listOfNotNull(stopped), mono = e.technical?.takeIf { it.length <= 28 })
                Spacer(Modifier.height(14.dp))
                JobActions(retry, listOf(dismiss), ctx.colors)
            }
            else -> JobPage(ctx, R.raw.fauux_eye) { named ->
                Column(modifier = Modifier.fillMaxWidth()) {
                    ChipRow(stageStatusOf(scene), ctx.colors.accent, listOfNotNull(e.gameName.takeUnless { named }, stopped), mono = e.technical?.takeIf { it.length <= 28 })
                    Spacer(Modifier.height(12.dp))
                    JobTitle(headline, gameKey = null)
                    Spacer(Modifier.height(12.dp))
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = c.errorContainer.copy(alpha = 0.32f).compositeOver(c.surfaceContainerLow.copy(alpha = 0.7f)),
                        border = BorderStroke(1.dp, c.error.copy(alpha = 0.22f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = e.message,
                            style = MaterialTheme.typography.bodyLarge,
                            color = c.onSurface,
                            maxLines = 6,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                        )
                    }
                    Spacer(Modifier.height(20.dp))
                    JobActions(retry, listOf(consoleAction(), dismiss), ctx.colors)
                }
            }
        }
    }
}
