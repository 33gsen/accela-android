@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.tachibanalabs.accela.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tachibanalabs.accela.ui.components.AccelaSegmented
import com.tachibanalabs.accela.ui.components.PressDefaults
import com.tachibanalabs.accela.ui.components.expressiveClickable
import com.tachibanalabs.accela.ui.home.SheetHandle
import com.tachibanalabs.accela.ui.home.SheetHeader
import com.tachibanalabs.accela.ui.home.listShape
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.UpdatesUiState
import com.tachibanalabs.accela.ui.theme.SheetShape
import com.tachibanalabs.accela.util.StoragePaths

/** "Sort and filter" of the Library, like the one in Search, plus what is done to the whole of it once in a while. */
@Composable
internal fun LibraryOptionsSheet(
    state: LibraryUiState,
    /** Null while there is no game to check. */
    updates: UpdatesUiState?,
    onSort: (LibrarySort) -> Unit,
    onFilter: (LibraryFilter) -> Unit,
    onUpdates: () -> Unit,
    onRescan: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = SheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        scrimColor = Color.Black.copy(alpha = 0.5f),
        dragHandle = { SheetHandle() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            SheetHeader(
                title = tr("Sort and filter", "Ordenar e filtrar"),
                subtitle = state.summary,
                badge = null,
                closeLabel = tr("Close", "Fechar"),
                onClose = onDismiss,
            )
            Choice(tr("Order", "Ordem"), LibrarySort.entries, state.sort, { it.label }, onSort)
            // With every game ready there is nothing to tell apart.
            if (state.filters.size > 1) Choice(tr("Show", "Mostrar"), state.filters, state.filter, { it.label }, onFilter)
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                val rows = if (updates != null) 2 else 1
                if (updates != null) {
                    Action(Icons.Rounded.SystemUpdateAlt, tr("Game updates", "Atualizações dos jogos"), lastCheckedLabel(updates), 0, rows, onUpdates)
                }
                Action(Icons.Rounded.Refresh, tr("Look for games again", "Procurar jogos de novo"), StoragePaths.displayPath(state.root), rows - 1, rows, onRescan)
            }
        }
    }
}

@Composable
private fun <T> Choice(title: String, options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        AccelaSegmented(options = options, selected = selected, onSelect = onSelect, label = { label(it) }, height = 48.dp, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun Action(icon: ImageVector, title: String, about: String, index: Int, total: Int, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Surface(shape = listShape(index, total), color = c.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.expressiveClickable(pressedScale = PressDefaults.Row, onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(icon, contentDescription = null, tint = c.primary, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = c.onSurface)
                Text(about, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            }
        }
    }
}
