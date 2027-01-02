@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package com.tachibanalabs.accela.ui.protection

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tachibanalabs.accela.ui.components.AccelaButton
import com.tachibanalabs.accela.ui.components.AccelaButtonStyle
import com.tachibanalabs.accela.ui.home.SheetHandle
import com.tachibanalabs.accela.ui.home.SheetHeader
import com.tachibanalabs.accela.ui.home.listShape
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.ProtectionWarning
import com.tachibanalabs.accela.ui.theme.LocalAccelaColors
import com.tachibanalabs.accela.ui.theme.SheetShape

/**
 * What a PC game has that will probably keep it from running, before a single byte of it. The shell shows
 * it on the main display wherever the download was started. Closing it is not downloading.
 */
@Composable
internal fun ProtectionSheet(warning: ProtectionWarning, onDismiss: () -> Unit, onDownload: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = SheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        scrimColor = Color.Black.copy(alpha = 0.68f),
        dragHandle = { SheetHandle() },
    ) {
        ProtectionContent(warning, onDismiss, onDownload)
    }
}

@Composable
internal fun ProtectionContent(warning: ProtectionWarning, onDismiss: () -> Unit, onDownload: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val extra = LocalAccelaColors.current
    val protection = warning.protection
    Column(
        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        SheetHeader(
            title = ProtectionCopy.sheetTitle(),
            subtitle = warning.name,
            badge = null,
            closeLabel = tr("Close", "Fechar"),
            onClose = onDismiss,
        )
        // The text gives way on a low window; the answer is always on screen.
        Column(
            modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(
                    modifier = Modifier.size(56.dp).clip(MaterialShapes.Cookie6Sided.toShape()).background(extra.warning.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Warning, contentDescription = null, tint = extra.warning, modifier = Modifier.size(28.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(ProtectionCopy.title(protection), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = c.onSurface)
                    Text(ProtectionCopy.odds(protection), style = MaterialTheme.typography.bodyLarge, color = extra.warning)
                }
            }
            val count = listOf(protection.denuvo, protection.antiCheat).count { it }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (protection.denuvo) Reason(Icons.Rounded.Lock, "Denuvo", ProtectionCopy.denuvo(), 0, count)
                if (protection.antiCheat) Reason(Icons.Rounded.GppBad, ProtectionCopy.antiCheatTitle(protection), ProtectionCopy.antiCheat(protection), count - 1, count)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            AccelaButton(
                text = ProtectionCopy.downloadAnyway(),
                onClick = onDownload,
                style = AccelaButtonStyle.GHOST,
                modifier = Modifier.weight(1.2f),
                height = 56.dp,
                contentPadding = PaddingValues(horizontal = 8.dp),
            )
            AccelaButton(
                text = ProtectionCopy.goBack(),
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
                height = 56.dp,
                contentPadding = PaddingValues(horizontal = 8.dp),
            )
        }
    }
}

@Composable
private fun Reason(icon: ImageVector, title: String, text: String, index: Int, count: Int) {
    val c = MaterialTheme.colorScheme
    Surface(modifier = Modifier.fillMaxWidth(), shape = listShape(index, count), color = c.surfaceContainerHigh) {
        Row(
            modifier = Modifier.padding(16.dp).semantics(mergeDescendants = true) {},
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(icon, contentDescription = null, tint = c.onSurfaceVariant, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = c.onSurface)
                Text(text, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
            }
        }
    }
}
