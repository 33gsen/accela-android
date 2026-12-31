@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.tachibanalabs.accela.ui.hubcap

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tachibanalabs.accela.ui.components.AccelaSegmented
import com.tachibanalabs.accela.ui.components.SettingSwitchRow
import com.tachibanalabs.accela.ui.home.SheetHandle
import com.tachibanalabs.accela.ui.home.SheetHeader
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.HubcapUiState
import com.tachibanalabs.accela.ui.state.SearchSort
import com.tachibanalabs.accela.ui.theme.SheetShape

/** "Sort and filter": what Search needs once in a while. Changes show in the results behind it. */
@Composable
internal fun SearchOptionsSheet(
    hubcap: HubcapUiState,
    onSort: (SearchSort) -> Unit,
    onToggleGamesOnly: () -> Unit,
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
                subtitle = hubcap.lastSearchedQuery,
                badge = null,
                closeLabel = tr("Close", "Fechar"),
                onClose = onDismiss,
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr("Order", "Ordem"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                AccelaSegmented(
                    options = SearchSort.entries,
                    selected = hubcap.sort,
                    onSelect = onSort,
                    label = { it.label },
                    height = 48.dp,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            SettingSwitchRow(
                title = tr("Games only", "Só jogos"),
                subtitle = tr("Hides soundtracks, DLC and demos", "Esconde trilhas sonoras, DLC e demos"),
                checked = !hubcap.includeHidden,
                onCheckedChange = { onToggleGamesOnly() },
            )
        }
    }
}
