@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.tachibanalabs.accela.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.outlined.ClearAll
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.toShape
import androidx.compose.ui.graphics.graphicsLayer
import com.tachibanalabs.accela.ui.theme.AccelaHaptic
import com.tachibanalabs.accela.ui.theme.LocalAccelaHaptics
import com.tachibanalabs.accela.ui.theme.console
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.tachibanalabs.accela.ui.components.AccelaChip
import com.tachibanalabs.accela.ui.components.ConsoleLines
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.stage.rememberStoreItem
import com.tachibanalabs.accela.ui.stage.steamHeaderOf
import com.tachibanalabs.accela.ui.state.JobStatus
import com.tachibanalabs.accela.ui.state.LogLevel
import com.tachibanalabs.accela.ui.state.LogLine
import com.tachibanalabs.accela.ui.state.QueueJob
import com.tachibanalabs.accela.ui.state.approxSize
import com.tachibanalabs.accela.ui.state.formatSpeed
import com.tachibanalabs.accela.ui.theme.LocalAccelaColors
import com.tachibanalabs.accela.ui.theme.monoSmall
import com.tachibanalabs.accela.ui.theme.PillShape
import com.tachibanalabs.accela.ui.theme.SheetShape

@Composable
internal fun SheetHandle() {
    Box(
        modifier = Modifier
            .padding(top = 10.dp, bottom = 6.dp)
            .width(38.dp)
            .height(4.dp)
            .clip(PillShape)
            .background(MaterialTheme.colorScheme.outlineVariant),
    )
}

/** Sheet header shared by Queue, Console and Library updates: expressive title + live subtitle + close. */
@Composable
internal fun SheetHeader(
    title: String,
    subtitle: String,
    badge: String?,
    closeLabel: String,
    onClose: () -> Unit,
    extra: @Composable () -> Unit = {},
) {
    val palette = MaterialTheme.colorScheme
    val haptics = LocalAccelaHaptics.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
                    color = palette.onSurface,
                    maxLines = 1,
                )
                if (badge != null) {
                    AnimatedContent(
                        targetState = badge,
                        transitionSpec = { (scaleIn(initialScale = 0.7f, animationSpec = spring(dampingRatio = 0.55f, stiffness = 500f)) + fadeIn()) togetherWith fadeOut() },
                        label = "sheet-badge",
                    ) { b ->
                        Box(
                            Modifier.size(30.dp).clip(MaterialShapes.Cookie6Sided.toShape()).background(palette.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(b, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = palette.onPrimaryContainer)
                        }
                    }
                }
            }
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = palette.onSurfaceVariant, maxLines = 2)
        }
        extra()
        FilledTonalIconButton(
            onClick = {
                haptics.perform(AccelaHaptic.Tap)
                onClose()
            },
            shapes = IconButtonDefaults.shapes(),
            modifier = Modifier.size(48.dp),
        ) {
            Icon(Icons.Outlined.Close, contentDescription = closeLabel)
        }
    }
}

private val GroupLeading = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp, topEnd = 6.dp, bottomEnd = 6.dp)
private val GroupMiddle = RoundedCornerShape(6.dp)
private val GroupTrailing = RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp, topEnd = 24.dp, bottomEnd = 24.dp)

/** Connected-list corners: big outer radii on the first/last item, tight inner radii. */
internal fun listShape(index: Int, total: Int): RoundedCornerShape {
    val big = 24.dp
    val small = 8.dp
    return when {
        total <= 1 -> RoundedCornerShape(big)
        index == 0 -> RoundedCornerShape(topStart = big, topEnd = big, bottomStart = small, bottomEnd = small)
        index == total - 1 -> RoundedCornerShape(topStart = small, topEnd = small, bottomStart = big, bottomEnd = big)
        else -> RoundedCornerShape(small)
    }
}

/**
 * Full download queue: reorder with ↑/↓, remove queued, cancel the running one, add another zip.
 * With [nextOnly] the running one is left to the other screen, which already shows all of it.
 * Items animate on reorder (`animateItem`); the list is an M3E connected list.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSheet(
    jobs: List<QueueJob>,
    activeId: String?,
    nextOnly: Boolean,
    onDismiss: () -> Unit,
    onMoveUp: (String) -> Unit,
    onMoveDown: (String) -> Unit,
    onRemove: (String) -> Unit,
    onCancelActive: () -> Unit,
    onAddZip: () -> Unit,
    onClearQueue: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val palette = MaterialTheme.colorScheme
    val haptics = LocalAccelaHaptics.current
    val waiting = jobs.count { it.status == JobStatus.QUEUED }
    val shown = if (nextOnly) jobs.filter { it.id != activeId } else jobs
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = SheetShape,
        containerColor = palette.surfaceContainer,
        scrimColor = Color.Black.copy(alpha = 0.68f),
        dragHandle = { SheetHandle() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .animateContentSize(spring(dampingRatio = 0.9f, stiffness = 380f)),
        ) {
            SheetHeader(
                title = if (nextOnly) tr("Up next", "A seguir") else tr("Download queue", "Fila de downloads"),
                subtitle = when {
                    shown.isEmpty() -> tr("Nothing waiting", "Nada esperando")
                    waiting == 0 -> tr("Only the current download", "Só o download atual")
                    else -> tr("The next one starts when the current one ends", "O próximo começa quando o atual terminar")
                },
                badge = shown.size.takeIf { it > 0 }?.toString(),
                closeLabel = tr("Close queue", "Fechar fila"),
                onClose = onDismiss,
            )
            Spacer(Modifier.height(16.dp))
            if (shown.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        Modifier.size(72.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(palette.secondaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Outlined.Inbox, contentDescription = null, tint = palette.onSecondaryContainer, modifier = Modifier.size(32.dp))
                    }
                    Text(tr("Nothing in the queue", "Nada na fila"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = palette.onSurface)
                    Text(
                        text = tr("Choose a zip or download a manifest from Hubcap to get started.", "Escolha um zip ou baixe um manifest no Hubcap para começar."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    contentPadding = PaddingValues(bottom = 6.dp),
                ) {
                    itemsIndexed(shown, key = { _, job -> job.id }) { index, job ->
                        QueueRow(
                            job = job,
                            index = index,
                            total = shown.size,
                            isActive = job.id == activeId,
                            previousIsActive = index > 0 && shown[index - 1].id == activeId,
                            nextIsActive = index < shown.lastIndex && shown[index + 1].id == activeId,
                            onMoveUp = { onMoveUp(job.id) },
                            onMoveDown = { onMoveDown(job.id) },
                            onRemove = { onRemove(job.id) },
                            onCancelActive = onCancelActive,
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                FilledTonalButton(
                    onClick = {
                        haptics.perform(AccelaHaptic.Tap)
                        onAddZip()
                    },
                    shape = GroupLeading,
                    modifier = Modifier.weight(1.1f).height(52.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                ) {
                    Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(tr("Add zip", "Adicionar zip"), maxLines = 1)
                }
                OutlinedButton(
                    onClick = {
                        haptics.perform(AccelaHaptic.Reject)
                        onClearQueue()
                    },
                    enabled = waiting > 0,
                    shape = GroupTrailing,
                    modifier = Modifier.weight(0.9f).height(52.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                ) {
                    Icon(Icons.Outlined.ClearAll, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(tr("Clear queue", "Limpar fila"), maxLines = 1)
                }
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
private fun QueueRow(
    job: QueueJob,
    index: Int,
    total: Int,
    isActive: Boolean,
    previousIsActive: Boolean,
    nextIsActive: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
    onCancelActive: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = MaterialTheme.colorScheme
    val haptics = LocalAccelaHaptics.current
    val container by animateColorAsState(
        if (isActive) palette.primaryContainer.copy(alpha = 0.38f) else palette.surfaceContainerLow,
        tween(320),
        label = "queue-row",
    )
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = listShape(index, total),
        color = container,
    ) {
        if (!isActive) {
            WaitingRow(
                job = job,
                place = index + 1,
                upEnabled = index > 0 && !previousIsActive,
                downEnabled = index < total - 1 && !nextIsActive,
                onMoveUp = onMoveUp,
                onMoveDown = onMoveDown,
                onRemove = onRemove,
            )
            return@Surface
        }
        Column(modifier = Modifier.fillMaxWidth().animateContentSize().padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(MaterialShapes.Cookie9Sided.toShape())
                        .background(palette.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    LoadingIndicator(modifier = Modifier.size(26.dp), color = palette.onPrimaryContainer)
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = job.titleLabel,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    QueueSize(job)
                }
                FilledTonalIconButton(
                    onClick = {
                        haptics.perform(AccelaHaptic.Reject)
                        onCancelActive()
                    },
                    shapes = IconButtonDefaults.shapes(),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = palette.errorContainer, contentColor = palette.onErrorContainer),
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = tr("Cancel running job", "Cancelar job em andamento"))
                }
            }
            Spacer(Modifier.height(12.dp))
            val progress = job.progress
            if (progress != null) {
                val animated by animateFloatAsState(progress.coerceIn(0f, 1f), spring(stiffness = 120f), label = "queue-progress")
                LinearWavyProgressIndicator(progress = { animated }, modifier = Modifier.fillMaxWidth().height(10.dp))
            } else {
                LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth().height(10.dp))
            }
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${job.phase.label} · ${job.progress?.let { "${(it * 100).toInt()}%" } ?: "…"}",
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.onSurface,
                    maxLines = 1,
                )
                Spacer(Modifier.weight(1f))
                if (job.speedBps > 0) {
                    Text(
                        text = formatSpeed(job.speedBps),
                        style = MaterialTheme.typography.monoSmall.copy(fontSize = 12.sp),
                        color = palette.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** What a queued item weighs, or which version it goes to. File names are the console's business. */
@Composable
private fun QueueSize(job: QueueJob, modifier: Modifier = Modifier) {
    val text = listOfNotNull(job.updateLabel, job.totalBytes.takeIf { it > 0L }?.let(::approxSize)).joinToString(" · ")
    if (text.isEmpty()) {
        Spacer(modifier)
    } else {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
    }
}

@Composable
private fun WaitingRow(
    job: QueueJob,
    place: Int,
    upEnabled: Boolean,
    downEnabled: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
) {
    val palette = MaterialTheme.colorScheme
    val haptics = LocalAccelaHaptics.current
    val art = rememberStoreItem(job.appId)?.posterUrl ?: steamHeaderOf(job.appId)
    Row(
        modifier = Modifier.fillMaxWidth().padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier.size(52.dp, 78.dp).clip(RoundedCornerShape(14.dp)).background(palette.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            if (art == null) {
                Text(place.toString(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = palette.onSurfaceVariant)
            } else {
                AsyncImage(model = art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = job.titleLabel,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = palette.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                QueueSize(job, Modifier.weight(1f))
                FilledTonalIconButton(
                    onClick = {
                        haptics.perform(AccelaHaptic.DragTick)
                        onMoveUp()
                    },
                    enabled = upEnabled,
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.size(40.dp),
                ) { Icon(Icons.Outlined.ArrowUpward, contentDescription = tr("Move up", "Mover para cima"), modifier = Modifier.size(20.dp)) }
                FilledTonalIconButton(
                    onClick = {
                        haptics.perform(AccelaHaptic.DragTick)
                        onMoveDown()
                    },
                    enabled = downEnabled,
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.size(40.dp),
                ) { Icon(Icons.Outlined.ArrowDownward, contentDescription = tr("Move down", "Mover para baixo"), modifier = Modifier.size(20.dp)) }
                IconButton(
                    onClick = {
                        haptics.perform(AccelaHaptic.Reject)
                        onRemove()
                    },
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.size(40.dp),
                ) { Icon(Icons.Outlined.Delete, contentDescription = tr("Remove from queue", "Remover da fila"), tint = palette.error, modifier = Modifier.size(20.dp)) }
            }
        }
    }
}

/**
 * Expanded console sheet: filters (All/Warnings/Errors), full log feed with auto-follow, copy,
 * share and clear. Log lines stay monospace (technical data) inside M3E containers.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConsoleSheet(
    lines: List<LogLine>,
    onDismiss: () -> Unit,
    onCopyAll: () -> Unit,
    onShare: () -> Unit,
    onClear: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val palette = MaterialTheme.colorScheme
    val extra = LocalAccelaColors.current
    val haptics = LocalAccelaHaptics.current
    var filter by remember { mutableIntStateOf(0) }
    val warnings = remember(lines) { lines.count { it.level == LogLevel.WARN } }
    val errors = remember(lines) { lines.count { it.level == LogLevel.ERROR } }
    val filtered = remember(lines, filter) {
        when (filter) {
            1 -> lines.filter { it.level == LogLevel.WARN || it.level == LogLevel.ERROR }
            2 -> lines.filter { it.level == LogLevel.ERROR }
            else -> lines
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = SheetShape,
        containerColor = palette.surfaceContainer,
        scrimColor = Color.Black.copy(alpha = 0.68f),
        dragHandle = { SheetHandle() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
        ) {
            SheetHeader(
                title = tr("Console", "Console"),
                subtitle = tr(
                    "accela.log · ${lines.size} ${if (lines.size == 1) "line" else "lines"}",
                    "accela.log · ${lines.size} ${if (lines.size == 1) "linha" else "linhas"}",
                ),
                badge = null,
                closeLabel = tr("Close console", "Fechar console"),
                onClose = onDismiss,
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                AccelaChip(text = tr("All", "Tudo"), selected = filter == 0, onClick = { filter = 0 }, count = lines.size, height = 40.dp)
                AccelaChip(text = tr("Warnings", "Avisos"), selected = filter == 1, onClick = { filter = 1 }, count = warnings, height = 40.dp)
                AccelaChip(text = tr("Errors", "Erros"), selected = filter == 2, onClick = { filter = 2 }, count = errors, height = 40.dp)
            }
            Spacer(Modifier.height(12.dp))
            Surface(
                modifier = Modifier.fillMaxWidth().weight(1f),
                shape = RoundedCornerShape(24.dp),
                color = palette.surfaceContainerLowest,
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val pulse = rememberInfiniteTransition(label = "live-dot")
                        val dotAlpha by pulse.animateFloat(
                            initialValue = 1f,
                            targetValue = 0.35f,
                            animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
                            label = "live-dot-alpha",
                        )
                        Box(Modifier.size(8.dp).graphicsLayer { alpha = if (lines.isEmpty()) 0.4f else dotAlpha }.clip(CircleShape).background(palette.primary))
                        Text(tr("Live", "Ao vivo"), style = MaterialTheme.typography.labelLarge, color = palette.primary)
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = tr("Auto-follow", "Acompanhando"),
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.onSurfaceVariant,
                        )
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(extra.hairline))
                    AnimatedContent(
                        targetState = filtered.isEmpty(),
                        transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) },
                        label = "console-empty",
                        modifier = Modifier.fillMaxSize(),
                    ) { empty ->
                        if (empty) {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                // Same room either way; an invisible indicator would keep animating.
                                if (lines.isEmpty()) LoadingIndicator(modifier = Modifier.size(40.dp), color = palette.primary) else Spacer(Modifier.size(40.dp))
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = if (lines.isEmpty()) {
                                        tr("Waiting for engine events…", "Aguardando eventos do motor…")
                                    } else {
                                        tr("No lines in this filter", "Nenhuma linha neste filtro")
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.onSurfaceVariant,
                                )
                            }
                        } else {
                            ConsoleLines(
                                lines = filtered,
                                modifier = Modifier.fillMaxSize(),
                                autoScroll = true,
                                followPill = true,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                FilledTonalButton(
                    onClick = {
                        haptics.perform(AccelaHaptic.Confirm)
                        onCopyAll()
                    },
                    shape = GroupLeading,
                    modifier = Modifier.weight(1f).height(52.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                ) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr("Copy", "Copiar"), maxLines = 1)
                }
                FilledTonalButton(
                    onClick = {
                        haptics.perform(AccelaHaptic.Tap)
                        onShare()
                    },
                    shape = GroupMiddle,
                    modifier = Modifier.weight(1f).height(52.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                ) {
                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr("Share", "Compartilhar"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = {
                        haptics.perform(AccelaHaptic.Reject)
                        onClear()
                    },
                    enabled = lines.isNotEmpty(),
                    shape = GroupTrailing,
                    modifier = Modifier.weight(0.8f).height(52.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                ) { Text(tr("Clear", "Limpar"), maxLines = 1) }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
