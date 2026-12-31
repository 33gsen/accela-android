@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.tachibanalabs.accela.ui.library

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tachibanalabs.accela.data.HUBCAP_SITE_URL
import com.tachibanalabs.accela.ui.components.AccelaButton
import com.tachibanalabs.accela.ui.components.AccelaButtonStyle
import com.tachibanalabs.accela.ui.components.AccelaSmallIconButton
import com.tachibanalabs.accela.ui.components.AccelaSnackbarHost
import com.tachibanalabs.accela.ui.components.PressDefaults
import com.tachibanalabs.accela.ui.components.expressiveClickable
import com.tachibanalabs.accela.ui.components.offerLink
import com.tachibanalabs.accela.ui.components.openLink
import com.tachibanalabs.accela.ui.home.SheetHandle
import com.tachibanalabs.accela.ui.home.SheetHeader
import com.tachibanalabs.accela.ui.home.listShape
import com.tachibanalabs.accela.ui.hubcap.CloudflareScreen
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.GameUpdateRow
import com.tachibanalabs.accela.ui.state.UpdatesUiState
import com.tachibanalabs.accela.ui.theme.LocalAccelaColors
import com.tachibanalabs.accela.ui.theme.PillShape
import com.tachibanalabs.accela.ui.theme.SheetShape
import com.tachibanalabs.accela.ui.theme.monoSmall
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion
import kotlinx.coroutines.launch

/*
 * Versions and updates in the Library: one pill under the title, one line on each card, one panel
 * on the game page and one sheet with everything. All of them read the same [UpdateView].
 */

private fun UpdateTone.icon(): ImageVector = when (this) {
    UpdateTone.AVAILABLE, UpdateTone.BUSY -> Icons.Rounded.ArrowUpward
    UpdateTone.CURRENT -> Icons.Rounded.Check
    UpdateTone.FAILED -> Icons.Rounded.Warning
    UpdateTone.QUIET -> Icons.Rounded.History
}

@Composable
private fun UpdateTone.color(): Color = when (this) {
    UpdateTone.AVAILABLE, UpdateTone.BUSY -> MaterialTheme.colorScheme.primary
    UpdateTone.CURRENT -> LocalAccelaColors.current.success
    UpdateTone.FAILED -> LocalAccelaColors.current.warning
    UpdateTone.QUIET -> MaterialTheme.colorScheme.onSurfaceVariant
}

/** "Check for updates" → "Checking…" → "2 updates available". Opens the sheet. */
@Composable
internal fun UpdatesPill(ui: UpdatesUiState, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val reduced = rememberReducedMotion()
    val highlighted = ui.availableCount > 0 && !ui.checking
    val container by animateColorAsState(
        if (highlighted) scheme.primaryContainer else scheme.surfaceContainerHigh,
        if (reduced) snap() else tween(320),
        label = "updates-pill",
    )
    val content = if (highlighted) scheme.onPrimaryContainer else scheme.onSurfaceVariant
    val icon = when {
        highlighted -> Icons.Rounded.ArrowUpward
        ui.checkFailed -> Icons.Rounded.Warning
        ui.lastCheckedAtMs != null -> Icons.Rounded.Check
        else -> Icons.Rounded.History
    }
    Surface(
        color = container,
        shape = PillShape,
        modifier = modifier
            .clip(PillShape)
            .expressiveClickable(
                pressedScale = PressDefaults.Button,
                onClickLabel = tr("Open game updates", "Abrir atualizações dos jogos"),
                onClick = onClick,
            ),
    ) {
        AnimatedContent(
            targetState = Triple(updatesSummary(ui), icon, ui.checking),
            transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(110)) },
            label = "updates-pill-label",
        ) { (label, symbol, checking) ->
            Row(
                modifier = Modifier.heightIn(min = 48.dp).padding(start = 14.dp, end = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (checking) {
                    LoadingIndicator(modifier = Modifier.size(22.dp), color = scheme.primary)
                } else {
                    Icon(symbol, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
                }
                Text(label, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = content, maxLines = 1)
            }
        }
    }
}

/** Second line of a Library card: a newer version, or how big the game is. Always one line, so a check never moves the grid. */
@Composable
internal fun CardVersionLine(view: UpdateView, size: String, newApp: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val loud = newApp || view.tone == UpdateTone.AVAILABLE || view.tone == UpdateTone.BUSY
    AnimatedContent(
        targetState = when {
            newApp -> tr("Update available", "Nova versão")
            loud -> view.title
            else -> size
        } to loud,
        transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(110)) },
        label = "card-version",
    ) { (text, accent) ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (accent) Icon(Icons.Rounded.ArrowUpward, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(14.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = if (accent) FontWeight.SemiBold else FontWeight.Normal),
                color = if (accent) scheme.primary else scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Version panel of the game page: status, builds, size and the one thing to do about it. */
@Composable
internal fun GameVersionPanel(view: UpdateView, enabled: Boolean, onAction: (UpdateAction) -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val reduced = rememberReducedMotion()
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = scheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .animateContentSize(if (reduced) snap() else spring(dampingRatio = 0.9f, stiffness = 380f))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ToneSymbol(view, size = 40.dp)
                VersionText(view, modifier = Modifier.weight(1f), titleSize = 16)
            }
            UpdateProgress(view)
            view.action?.let { action ->
                AccelaButton(
                    text = action.label(),
                    onClick = { onAction(action) },
                    icon = action.icon(),
                    style = if (action == UpdateAction.UPDATE) AccelaButtonStyle.PRIMARY else AccelaButtonStyle.TONAL,
                    enabled = enabled || action == UpdateAction.CANCEL,
                    modifier = Modifier.fillMaxWidth(),
                    height = 48.dp,
                )
            }
        }
    }
}

private fun UpdateAction.icon(): ImageVector? = when (this) {
    UpdateAction.UPDATE -> Icons.Rounded.ArrowUpward
    UpdateAction.RETRY -> Icons.Rounded.Refresh
    UpdateAction.CANCEL -> Icons.Rounded.Close
    UpdateAction.VERIFY, UpdateAction.OPEN_SETTINGS -> null
}

@Composable
private fun ToneSymbol(view: UpdateView, size: Dp) {
    val tint = view.tone.color()
    Box(
        modifier = Modifier.size(size).clip(RoundedCornerShape(14.dp)).background(tint.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        if (view.busy) {
            LoadingIndicator(modifier = Modifier.size(size * 0.64f), color = tint)
        } else {
            Icon(view.tone.icon(), contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.5f))
        }
    }
}

@Composable
private fun VersionText(view: UpdateView, modifier: Modifier = Modifier, titleSize: Int, name: String? = null) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (name != null) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = view.title,
            style = if (name == null) {
                MaterialTheme.typography.titleMedium.copy(fontSize = titleSize.sp, fontWeight = FontWeight.Bold)
            } else {
                MaterialTheme.typography.bodyMedium
            },
            color = when {
                name == null -> scheme.onSurface
                view.tone == UpdateTone.QUIET || view.tone == UpdateTone.CURRENT -> scheme.onSurfaceVariant
                else -> view.tone.color()
            },
        )
        view.builds?.let {
            Text(it, style = MaterialTheme.typography.monoSmall.copy(fontSize = 12.sp, lineHeight = 17.sp), color = scheme.onSurfaceVariant)
        }
        view.note?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun UpdateProgress(view: UpdateView) {
    if (!view.busy) return
    val progress = view.progress
    if (progress == null) {
        LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth().height(10.dp))
    } else {
        val animated by animateFloatAsState(progress.coerceIn(0f, 1f), spring(stiffness = 120f), label = "update-progress")
        LinearWavyProgressIndicator(progress = { animated }, modifier = Modifier.fillMaxWidth().height(10.dp))
    }
}

/** Every game with its installed and latest build. Checking is free; only "Update" uses Hubcap. */
@Composable
internal fun LibraryUpdatesSheet(
    ui: UpdatesUiState,
    viewOf: (GameUpdateRow) -> UpdateView,
    onCheckAll: () -> Unit,
    onAction: (GameUpdateRow, UpdateAction) -> Unit,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = SheetShape,
        containerColor = scheme.surfaceContainer,
        scrimColor = Color.Black.copy(alpha = 0.68f),
        dragHandle = { SheetHandle() },
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp)) {
            SheetHeader(
                title = tr("Game updates", "Atualizações"),
                subtitle = lastCheckedLabel(ui),
                badge = ui.availableCount.takeIf { it > 0 }?.toString(),
                closeLabel = tr("Close updates", "Fechar atualizações"),
                onClose = onDismiss,
            )
            Spacer(Modifier.height(16.dp))
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                itemsIndexed(ui.rows, key = { _, row -> row.game.path }) { index, row ->
                    UpdateRow(
                        row = row,
                        view = viewOf(row),
                        shape = listShape(index, ui.rows.size),
                        // One manifest at a time: the others wait for the fetch, not for the queue.
                        enabled = ui.preparing == null,
                        onAction = { onAction(row, it) },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            AccelaButton(
                text = if (ui.checking) tr("Checking", "Verificando") else tr("Check all", "Verificar todos"),
                onClick = onCheckAll,
                icon = Icons.Rounded.Refresh,
                style = AccelaButtonStyle.TONAL,
                enabled = !ui.checking,
                modifier = Modifier.fillMaxWidth(),
                height = 52.dp,
            )
            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
private fun UpdateRow(
    row: GameUpdateRow,
    view: UpdateView,
    shape: RoundedCornerShape,
    enabled: Boolean,
    onAction: (UpdateAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val action = view.action
    Surface(modifier = modifier.fillMaxWidth(), shape = shape, color = scheme.surfaceContainerLow) {
        Column(
            modifier = Modifier.fillMaxWidth().animateContentSize().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ToneSymbol(view, size = 42.dp)
                VersionText(view, modifier = Modifier.weight(1f), titleSize = 14, name = row.game.name)
                when (action) {
                    UpdateAction.UPDATE -> AccelaButton(
                        text = action.label(),
                        onClick = { onAction(action) },
                        enabled = enabled,
                        height = 44.dp,
                        contentPadding = PaddingValues(horizontal = 16.dp),
                    )
                    UpdateAction.CANCEL -> AccelaSmallIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = tr("Cancel this update", "Cancelar esta atualização"),
                        onClick = { onAction(action) },
                        size = 44.dp,
                        iconSize = 20.dp,
                    )
                    else -> Unit
                }
            }
            UpdateProgress(view)
            if (action != null && action != UpdateAction.UPDATE && action != UpdateAction.CANCEL) {
                AccelaButton(
                    text = action.label(),
                    onClick = { onAction(action) },
                    icon = action.icon(),
                    style = AccelaButtonStyle.TONAL,
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                    height = 44.dp,
                )
            }
        }
    }
}

/** Cloudflare check opened from an update; the update continues by itself once it is solved. */
@Composable
internal fun UpdateVerificationDialog(onClose: () -> Unit, onVerified: () -> Unit, onPickZip: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // The app's own snackbar is behind this window.
    val snackbar = remember { SnackbarHostState() }
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false),
    ) {
        Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize()) {
                CloudflareScreen(
                    onClose = onClose,
                    onVerified = onVerified,
                    onPickZip = onPickZip,
                    onOpenBrowser = { if (!context.openLink(HUBCAP_SITE_URL)) scope.launch { snackbar.offerLink(context, HUBCAP_SITE_URL) } },
                )
                AccelaSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 8.dp))
            }
        }
    }
}
