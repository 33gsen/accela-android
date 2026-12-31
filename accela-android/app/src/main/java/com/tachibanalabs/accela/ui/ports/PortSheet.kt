@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.tachibanalabs.accela.ui.ports

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.StarRate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tachibanalabs.accela.data.ports.PortNeed
import com.tachibanalabs.accela.data.ports.PortVersion
import com.tachibanalabs.accela.ui.components.AccelaButton
import com.tachibanalabs.accela.ui.components.PressDefaults
import com.tachibanalabs.accela.ui.components.expressiveClickable
import com.tachibanalabs.accela.ui.home.SheetHandle
import com.tachibanalabs.accela.ui.home.SheetHeader
import com.tachibanalabs.accela.ui.home.listShape
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.PortStep
import com.tachibanalabs.accela.ui.state.formatBytes
import com.tachibanalabs.accela.ui.theme.AccelaHaptic
import com.tachibanalabs.accela.ui.theme.PillShape
import com.tachibanalabs.accela.ui.theme.SheetShape

/** The Android versions of one game. */
data class PortSheetState(
    val appId: String,
    val name: String,
    /** The version the page is about. */
    val current: String,
    val rows: List<PortView>,
    val twoScreens: Boolean,
)

/**
 * The Android versions of a game, asked for when Download is tapped. The shell shows it on the main
 * display wherever the button was, like "Open in…".
 */
@Composable
internal fun PortSheet(sheet: PortSheetState, onDismiss: () -> Unit, onConfirm: (PortVersion) -> Unit) {
    var chosen by remember(sheet.appId) { mutableStateOf(sheet.current) }
    val port = sheet.rows.firstOrNull { it.version.repo == chosen } ?: sheet.rows.firstOrNull() ?: return
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = SheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        scrimColor = Color.Black.copy(alpha = 0.68f),
        dragHandle = { SheetHandle() },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SheetHeader(
                title = if (sheet.rows.size > 1) tr("Choose a version", "Escolha uma versão") else tr("Android version", "Versão para Android"),
                subtitle = sheet.name,
                badge = null,
                closeLabel = tr("Close", "Fechar"),
                onClose = onDismiss,
            )
            // The list gives way; the button that goes on is always on screen.
            Column(
                modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                sheet.rows.forEachIndexed { i, row ->
                    VersionRow(row, row === port, sheet.twoScreens, listShape(i, sheet.rows.size)) { chosen = row.version.repo }
                }
            }
            AccelaButton(
                text = confirmLabel(port),
                onClick = { onConfirm(port.version) },
                icon = confirmIcon(port),
                enabled = port.step !is PortStep.Working,
                modifier = Modifier.fillMaxWidth(),
                height = 60.dp,
                contentPadding = PaddingValues(horizontal = 16.dp),
            )
        }
    }
}

private fun confirmLabel(port: PortView): String = when (val step = port.step) {
    is PortStep.Get -> tr("Download", "Baixar") + port.bytes?.let { " · ${formatBytes(it)}" }.orEmpty()
    is PortStep.Working -> PortCopy.working(step.work)
    PortStep.Install -> tr("Install", "Instalar")
    PortStep.Replace -> PortCopy.replace()
    PortStep.Open -> tr("Open", "Abrir")
}

private fun confirmIcon(port: PortView): ImageVector? = when (port.step) {
    is PortStep.Get -> Icons.Rounded.Download
    is PortStep.Working -> null
    PortStep.Install -> Icons.Rounded.InstallMobile
    PortStep.Replace -> Icons.Rounded.DeleteOutline
    PortStep.Open -> Icons.Rounded.PlayArrow
}

@Composable
private fun VersionRow(port: PortView, selected: Boolean, twoScreens: Boolean, shape: RoundedCornerShape, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val container by animateColorAsState(if (selected) c.secondaryContainer else c.surfaceContainerHigh, spring(stiffness = 500f), label = "version-row")
    val text = if (selected) c.onSecondaryContainer else c.onSurface
    val soft = if (selected) c.onSecondaryContainer.copy(alpha = 0.82f) else c.onSurfaceVariant
    val version = port.version
    Surface(modifier = Modifier.fillMaxWidth(), shape = shape, color = container) {
        Row(
            modifier = Modifier
                .expressiveClickable(pressedScale = PressDefaults.Row, haptic = AccelaHaptic.Select, role = Role.RadioButton, onClick = onClick)
                .semantics { this.selected = selected }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                PortCopy.badges(port, twoScreens)?.let {
                    Text(it, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = if (selected) c.onSecondaryContainer else c.primary)
                }
                Text(version.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(PortCopy.line(version), style = MaterialTheme.typography.bodyMedium, color = soft)
                Needs(version, text, Modifier.padding(vertical = 4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(top = 2.dp)) {
                    Count(Icons.Rounded.StarRate, version.stars.toLong(), tr("stars", "estrelas"), soft)
                    if (version.downloads > 0) Count(Icons.Rounded.Download, version.downloads.toLong(), tr("downloads", "downloads"), soft)
                }
                PortCopy.notice(version)?.let {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                        Icon(Icons.Rounded.Info, contentDescription = null, tint = text, modifier = Modifier.padding(top = 1.dp).size(18.dp))
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = text)
                    }
                }
            }
            Box(Modifier.size(26.dp), contentAlignment = Alignment.Center) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = selected,
                    enter = fadeIn() + scaleIn(initialScale = 0.4f, animationSpec = spring(dampingRatio = 0.55f, stiffness = 600f)),
                    exit = fadeOut() + scaleOut(targetScale = 0.6f),
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = c.primary, modifier = Modifier.size(26.dp))
                }
            }
        }
    }
}

/** Which copy of the game it runs on: what tells a version that just works from one that asks for a ROM. */
@Composable
private fun Needs(version: PortVersion, color: Color, modifier: Modifier) {
    Surface(modifier = modifier, shape = PillShape, color = color.copy(alpha = 0.10f), contentColor = color) {
        Row(
            modifier = Modifier.padding(start = 9.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(needsIcon(version), contentDescription = null, modifier = Modifier.size(16.dp))
            Text(PortCopy.needs(version), style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

private fun needsIcon(version: PortVersion): ImageVector = when (version.need) {
    PortNeed.GAME -> Icons.Rounded.Computer
    PortNeed.OWN -> if (version.isConsole) Icons.Rounded.SportsEsports else Icons.Rounded.Inventory2
    PortNeed.ACCOUNT -> Icons.Rounded.Person
    PortNeed.PAGE -> Icons.AutoMirrored.Rounded.OpenInNew
    PortNeed.NOTHING -> Icons.Rounded.Android
}

@Composable
private fun Count(icon: ImageVector, n: Long, what: String, color: Color) {
    val short = PortCopy.count(n)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.clearAndSetSemantics { contentDescription = "$short $what" },
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
        Text(short, style = MaterialTheme.typography.labelLarge, color = color)
    }
}
