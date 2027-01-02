@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package com.tachibanalabs.accela.ui.dlc

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.tachibanalabs.accela.data.InstalledDlc
import com.tachibanalabs.accela.data.steamHeaderUrl
import com.tachibanalabs.accela.ui.components.AccelaButton
import com.tachibanalabs.accela.ui.components.AccelaButtonStyle
import com.tachibanalabs.accela.ui.components.expressiveClickable
import com.tachibanalabs.accela.ui.components.expressiveToggleable
import com.tachibanalabs.accela.ui.home.SheetHandle
import com.tachibanalabs.accela.ui.home.SheetHeader
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.DlcItem
import com.tachibanalabs.accela.ui.state.DlcQuestion
import com.tachibanalabs.accela.ui.state.approxSize
import com.tachibanalabs.accela.ui.theme.SheetShape

/** Texts of the DLC question (JVM-tested). */
internal object DlcCopy {
    fun title(count: Int): String = if (count == 1) tr("Want the DLC too?", "Quer a DLC também?") else tr("Choose the DLC", "Escolha as DLCs")
    fun toggleAll(anyLeft: Boolean): String = if (anyLeft) tr("All", "Todas") else tr("None", "Nenhuma")
    fun size(bytes: Long): String = approxSize(bytes).removePrefix("≈").trim()

    fun title(question: DlcQuestion): String = if (question.installed != null) "DLC" else title(question.items.size)

    /** What the button does with what is chosen now. */
    fun confirm(question: DlcQuestion, left: Set<String>): String {
        if (question.installed != null) return change(question, left)
        val alone = question.items.all { it.appId in left }
        val what = if (alone) tr("Just the game", "Só o jogo") else tr("Download", "Baixar")
        return what + question.bytes(left)?.let { " · ${size(it)}" }.orEmpty()
    }

    private fun change(question: DlcQuestion, left: Set<String>): String {
        fun size(items: List<DlcItem>): String? = DlcQuestion.sum(items)?.let(::size)
        val adding = question.adding(left)
        val removing = question.removing(left)
        return when {
            adding.isEmpty() && removing.isEmpty() -> tr("Done", "Pronto")
            removing.isEmpty() -> listOfNotNull(tr("Download", "Baixar"), size(adding)).joinToString(" · ")
            adding.isEmpty() -> listOfNotNull(tr("Remove", "Remover"), size(removing)).joinToString(" · ")
            else -> listOfNotNull(tr("Download", "Baixar"), size(adding)).joinToString(" ") + tr(" and remove ", " e remover ") + size(removing).orEmpty().ifEmpty { "${removing.size}" }
        }
    }

    /** Under the name of a DLC of an installed game: how it is now, or what is about to change. */
    fun state(item: DlcItem, question: DlcQuestion, chosen: Boolean): String? {
        val installed = question.installed ?: return null
        return when {
            item.appId in installed -> if (chosen) tr("Installed", "Instalada") else tr("Will be removed", "Vai sair")
            chosen -> tr("Will be added", "Vai entrar")
            else -> null
        }
    }

    /** "2 of 5 installed": the line of the game's page. */
    fun installed(have: Int, all: Int): String = when {
        have == 0 && all == 1 -> tr("1 available, not installed", "1 disponível, não instalada")
        have == 0 -> tr("$all available, none installed", "$all disponíveis, nenhuma instalada")
        have == all -> if (all == 1) tr("1 installed", "1 instalada") else tr("All $all installed", "Todas as $all instaladas")
        else -> tr("$have of $all installed", "$have de $all instaladas")
    }

    fun updatesToo(): String = tr("The game has an update, and it comes along.", "O jogo tem uma atualização, e ela vem junto.")

    fun name(item: DlcItem, loading: Boolean): String = item.name ?: if (loading) "" else tr("Extra content", "Conteúdo extra")
}

/**
 * The DLC of a game, asked for when Download is tapped: all of it is chosen, a tap leaves one out. The
 * shell shows it on the main display wherever the button was. Closing it is not downloading.
 */
@Composable
internal fun DlcSheet(question: DlcQuestion, onDismiss: () -> Unit, onConfirm: (left: Set<String>) -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = SheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        scrimColor = Color.Black.copy(alpha = 0.68f),
        dragHandle = { SheetHandle() },
    ) {
        DlcChoices(question, onDismiss, onConfirm)
    }
}

@Composable
internal fun DlcChoices(question: DlcQuestion, onDismiss: () -> Unit, onConfirm: (left: Set<String>) -> Unit) {
    var left by remember(question.appId) { mutableStateOf(question.left) }
    val items = question.items
    Column(
        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SheetHeader(
            title = DlcCopy.title(question),
            subtitle = question.name,
            badge = null,
            closeLabel = tr("Close", "Fechar"),
            onClose = onDismiss,
            extra = {
                if (items.size > 1) {
                    AccelaButton(
                        text = DlcCopy.toggleAll(left.isNotEmpty()),
                        onClick = { left = if (left.isNotEmpty()) emptySet() else items.map { it.appId }.toSet() },
                        style = AccelaButtonStyle.GHOST,
                        height = 40.dp,
                        contentPadding = PaddingValues(horizontal = 14.dp),
                    )
                }
            },
        )
        // The list gives way; the button that goes on is always on screen.
        LazyVerticalGrid(
            columns = remember(items.size) { DlcColumns(items.size) },
            modifier = Modifier.weight(1f, fill = false).clip(RoundedCornerShape(20.dp)),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(items, key = { it.appId }) { item ->
                DlcCard(
                    modifier = Modifier.animateItem(),
                    item = item,
                    gameArt = steamHeaderUrl(question.appId),
                    loading = question.loading,
                    beside = items.size == 1 && LocalConfiguration.current.screenHeightDp < 600,
                    alone = items.size == 1,
                    chosen = item.appId !in left,
                    state = DlcCopy.state(item, question, chosen = item.appId !in left),
                    onChange = { take -> left = if (take) left - item.appId else left + item.appId },
                )
            }
        }
        val adds = question.installed == null || question.adding(left).isNotEmpty()
        val removes = question.installed != null && question.removing(left).isNotEmpty()
        AnimatedVisibility(visible = question.updates && adds) {
            Text(DlcCopy.updatesToo(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AccelaButton(
            text = DlcCopy.confirm(question, left),
            onClick = { if (adds || removes) onConfirm(left) else onDismiss() },
            icon = when {
                adds -> Icons.Rounded.Download
                removes -> Icons.Rounded.Delete
                else -> Icons.Rounded.Check
            },
            style = if (removes && !adds) AccelaButtonStyle.DANGER else AccelaButtonStyle.PRIMARY,
            modifier = Modifier.fillMaxWidth(),
            height = 60.dp,
            contentPadding = PaddingValues(horizontal = 16.dp),
        )
    }
}

/** As many covers side by side as fit, and never an empty place beside the last one of a short list. */
private class DlcColumns(private val count: Int) : GridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> {
        val fit = (availableSize + spacing) / (150.dp.roundToPx() + spacing)
        val columns = fit.coerceIn(1, count.coerceAtLeast(1))
        val room = availableSize - spacing * (columns - 1)
        return List(columns) { room / columns + if (it < room % columns) 1 else 0 }
    }
}

/** [beside]: the only DLC in a low window has its name next to the cover, or nobody would see it. */
@Composable
private fun DlcCard(modifier: Modifier, item: DlcItem, gameArt: String, loading: Boolean, beside: Boolean, alone: Boolean, chosen: Boolean, state: String?, onChange: (Boolean) -> Unit) {
    val c = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val context = LocalContext.current
    val container by animateColorAsState(if (chosen) c.secondaryContainer else c.surfaceContainerHigh, motion.defaultEffectsSpec(), label = "dlc-card")
    val edge by animateColorAsState(if (chosen) c.primary else Color.Transparent, motion.defaultEffectsSpec(), label = "dlc-edge")
    val life by animateFloatAsState(if (chosen) 1f else 0f, motion.defaultEffectsSpec(), label = "dlc-art")
    val shape = RoundedCornerShape(20.dp)
    Surface(
        shape = shape,
        color = container,
        contentColor = if (chosen) c.onSecondaryContainer else c.onSurfaceVariant,
        border = BorderStroke(2.dp, edge),
        modifier = modifier.fillMaxWidth().clip(shape).expressiveToggleable(value = chosen, onValueChange = onChange),
    ) {
        val cover: @Composable (Modifier) -> Unit = { place ->
            Box(modifier = place.aspectRatio(460f / 215f).background(c.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                // Not every DLC has a cover: the game's own stands behind the symbol then.
                val own = item.imageUrl
                if (own != null || !loading) {
                    val url = own ?: gameArt
                    AsyncImage(
                        model = remember(url, context) { ImageRequest.Builder(context).data(url).crossfade(220).build() },
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        colorFilter = if (life < 1f) ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(life) }) else null,
                        modifier = Modifier.fillMaxSize().graphicsLayer { alpha = (0.4f + 0.6f * life) * (if (own == null) 0.35f else 1f) },
                    )
                }
                if (own == null) Icon(Icons.Rounded.Extension, contentDescription = null, modifier = Modifier.size(30.dp))
                if (!beside) Mark(life, Modifier.align(Alignment.TopEnd).padding(8.dp))
            }
        }
        val words: @Composable (Modifier) -> Unit = { place ->
            Column(place, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    DlcCopy.name(item, loading),
                    style = if (beside) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = if (beside) 3 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(listOfNotNull(item.sizeBytes?.let(DlcCopy::size), state).joinToString(" · "), overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, maxLines = 1)
            }
        }
        if (beside) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                cover(Modifier.weight(0.46f))
                words(Modifier.weight(0.54f).padding(start = 16.dp, end = 12.dp))
                Mark(life, Modifier.padding(end = 16.dp))
            }
        } else {
            // As tall as two lines of name and the size, so that the cards of a row match.
            val text = if (alone) 0.dp else with(LocalDensity.current) { 58.sp.toDp() }
            Column {
                cover(Modifier.fillMaxWidth())
                words(Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 11.dp).heightIn(min = text))
            }
        }
    }
}

/** On the page of an installed game: how much of its DLC is there, and the way to change it. */
@Composable
internal fun DlcRow(dlc: List<InstalledDlc>, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(28.dp)
    Surface(shape = shape, color = c.surfaceContainerHigh, modifier = modifier.fillMaxWidth().clip(shape).expressiveClickable(enabled = enabled, onClick = onClick)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(14.dp)).background(c.primary.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Extension, contentDescription = null, tint = c.primary, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("DLC", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = c.onSurface)
                Text(DlcCopy.installed(dlc.count { it.installed }, dlc.size), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = c.onSurfaceVariant)
        }
    }
}

/** The tick on a cover: full when the DLC comes, an empty outline when it stays. */
@Composable
private fun Mark(life: Float, modifier: Modifier) {
    val c = MaterialTheme.colorScheme
    val cookie = MaterialShapes.Cookie6Sided.toShape()
    Surface(
        shape = cookie,
        color = androidx.compose.ui.graphics.lerp(Color.Black.copy(alpha = 0.55f), c.primary, life),
        border = BorderStroke(1.5.dp, androidx.compose.ui.graphics.lerp(Color.White.copy(alpha = 0.7f), c.primary, life)),
        modifier = modifier.size(28.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = null,
                tint = c.onPrimary,
                modifier = Modifier.size(18.dp).graphicsLayer {
                    alpha = life
                    scaleX = 0.5f + 0.5f * life
                    scaleY = scaleX
                },
            )
        }
    }
}
