@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.tachibanalabs.accela.ui.stage

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tachibanalabs.accela.R
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.EngineCopy
import com.tachibanalabs.accela.ui.theme.AccelaMotion
import com.tachibanalabs.accela.ui.theme.PillShape
import com.tachibanalabs.accela.ui.theme.readable
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion
import kotlin.math.abs

/*
 * Depot selection, mirrored live. The checkboxes are on the main screen; this scene shows what the
 * choice amounts to: every tick there adds a row here, moves the total and re-cuts the bar.
 */

internal fun depotsStatus() =
    FocusStatusView(tr("Choosing content", "Escolhendo conteúdo"), Icons.Rounded.Tune, FocusStatusView.Tone.NEUTRAL)

@Composable
internal fun DepotsMoment(scene: CompanionScene, ctx: StageContext) {
    val d = scene.state.depots ?: return
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val arrangement = if (ctx.phone && !ctx.wide) StageArrangement.TALL else stageArrangementOf(maxWidth.value, maxHeight.value)
        if (arrangement == StageArrangement.TALL) {
            DepotsTall(scene, ctx, d)
        } else {
            StageFill(textHeight = 200.dp) {
                Row(modifier = Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        if (ctx.embedded) {
                            ChipRow(depotsStatus(), ctx.colors.accent, emptyList())
                            Spacer(Modifier.height(12.dp))
                        }
                        StagePhoto(scene, ctx, R.raw.fauux_lain, Modifier.fillMaxWidth().weight(1f))
                        Spacer(Modifier.height(14.dp))
                        JobTitle(d.gameName, scene.gameKey, size = 24, lines = 2)
                    }
                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        DepotTotal(d, ctx)
                        Spacer(Modifier.height(14.dp))
                        DepotList(d, Modifier.fillMaxWidth().weight(1f))
                    }
                }
                Spacer(Modifier.height(14.dp))
                DepotBar(d, ctx)
                Spacer(Modifier.height(12.dp))
                MainScreenHint()
            }
        }
    }
}

@Composable
private fun DepotsTall(scene: CompanionScene, ctx: StageContext, d: PalcoDepotSelection) {
    JobFrame(panorama = false, art = { m -> StagePhoto(scene, ctx, R.raw.fauux_lain, m) }) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (ctx.embedded) {
                ChipRow(depotsStatus(), ctx.colors.accent, emptyList())
                Spacer(Modifier.height(12.dp))
            }
            JobTitle(d.gameName, scene.gameKey)
            Spacer(Modifier.height(6.dp))
            DepotTotal(d, ctx)
            Spacer(Modifier.height(14.dp))
            DepotBar(d, ctx)
            Spacer(Modifier.height(16.dp))
            if (d.selected.isEmpty()) {
                NothingSelected(Modifier.fillMaxWidth())
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    d.selected.forEachIndexed { i, chip -> key(chip.id) { DepotRow(chip, i, d.selected.lastIndex) } }
                }
            }
            Spacer(Modifier.height(16.dp))
            MainScreenHint()
        }
    }
}

/** The total counts up/down with the ticks; the count says how much of the game that is. */
@Composable
private fun DepotTotal(d: PalcoDepotSelection, ctx: StageContext) {
    val c = MaterialTheme.colorScheme
    val reduced = rememberReducedMotion()
    // Sizes may be unknown (not in the zip): then the count is the headline, never "0 B".
    val sized = d.totalBytes > 0L || d.selected.isEmpty()
    AnimatedContent(
        targetState = if (sized) d.totalBytes else -d.selected.size.toLong(),
        transitionSpec = {
            if (reduced) {
                fadeIn(tween(90)) togetherWith fadeOut(tween(60))
            } else {
                val dir = if (abs(targetState) > abs(initialState)) 1 else -1
                ((fadeIn(tween(200)) + slideInVertically { it / 2 * dir }) togetherWith (fadeOut(tween(120)) + slideOutVertically { -it / 2 * dir }))
                    .using(SizeTransform(clip = false))
            }
        },
        label = "depot-total",
    ) { bytes ->
        Text(
            text = if (bytes >= 0L) fmtBytes(bytes) else "${-bytes}",
            style = MaterialTheme.typography.displaySmall.copy(fontSize = 44.sp, lineHeight = 48.sp, letterSpacing = (-1).sp, fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Black,
            color = if (bytes != 0L) ctx.colors.accent.readable() else c.onSurfaceVariant,
            maxLines = 1,
        )
    }
    Text(
        text = if (sized) {
            val count = depotCountLabel(d.selected.size, d.totalDepots)
            if (depotTotalIsPartial(d.selected.map { it.sizeBytes })) "$count · ${tr("some sizes unknown", "alguns sem tamanho")}" else count
        } else tr("of ", "de ") + EngineCopy.contentCount(d.totalDepots),
        style = MaterialTheme.typography.bodyMedium,
        color = c.onSurfaceVariant,
        maxLines = 1,
    )
}

@Composable
private fun DepotList(d: PalcoDepotSelection, modifier: Modifier) {
    if (d.selected.isEmpty()) {
        NothingSelected(modifier)
        return
    }
    val reduced = rememberReducedMotion()
    LazyColumn(modifier = modifier.clip(RoundedCornerShape(24.dp)), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        itemsIndexed(d.selected, key = { _, chip -> chip.id }) { i, chip ->
            DepotRow(
                chip = chip,
                index = i,
                last = d.selected.lastIndex,
                modifier = if (reduced) Modifier else Modifier.animateItem(placementSpec = AccelaMotion.morph()),
            )
        }
    }
}

@Composable
private fun DepotRow(chip: PalcoDepotChip, index: Int, last: Int, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val outer = 24.dp
    val inner = 8.dp
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(
            topStart = if (index == 0) outer else inner,
            topEnd = if (index == 0) outer else inner,
            bottomStart = if (index == last) outer else inner,
            bottomEnd = if (index == last) outer else inner,
        ),
        color = c.surfaceContainerHigh.copy(alpha = 0.60f),
        contentColor = c.onSurface,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp).semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = chip.caption.ifBlank { tr("Shared files", "Arquivos comuns") },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = chip.id,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = c.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            if (chip.sizeBytes > 0L) {
                Spacer(Modifier.width(8.dp))
                Text(fmtBytes(chip.sizeBytes), style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"), maxLines = 1)
            }
        }
    }
}

@Composable
private fun NothingSelected(modifier: Modifier) {
    val c = MaterialTheme.colorScheme
    Surface(modifier = modifier, shape = RoundedCornerShape(24.dp), color = c.surfaceContainerHigh.copy(alpha = 0.40f), contentColor = c.onSurfaceVariant) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(modifier = Modifier.size(84.dp).clip(CircleShape).background(Color.Black), contentAlignment = Alignment.Center) {
                StageLain(gifRes = R.raw.fauux_wired_eye, modifier = Modifier.size(60.dp))
            }
            Spacer(Modifier.height(10.dp))
            Text(tr("Nothing selected yet", "Nada selecionado ainda"), style = MaterialTheme.typography.titleSmall, color = c.onSurface)
        }
    }
}

/** One bar, cut by size: which depot is the heavy one is visible at a glance. */
@Composable
private fun DepotBar(d: PalcoDepotSelection, ctx: StageContext) {
    val c = MaterialTheme.colorScheme
    val reduced = rememberReducedMotion()
    val shares = remember(d.selected) { depotShares(d.selected.map { it.sizeBytes }) }
    Row(
        // The same numbers are in the list: decorative for TalkBack.
        modifier = Modifier.fillMaxWidth().height(14.dp).clip(PillShape).background(c.surfaceContainerHigh.copy(alpha = 0.5f)).clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        d.selected.forEachIndexed { i, chip ->
            key(chip.id) {
                val share by animateFloatAsState(shares[i], if (reduced) snap() else AccelaMotion.spatial, label = "depot-share")
                Box(
                    modifier = Modifier
                        .weight(share.coerceAtLeast(0.001f))
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(4.dp))
                        .background(ctx.colors.accent.copy(alpha = if (i % 2 == 0) 0.95f else 0.55f)),
                )
            }
        }
    }
}

@Composable
private fun MainScreenHint() {
    val c = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.TouchApp, contentDescription = null, tint = c.onSurfaceVariant, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            tr("Choose and confirm on the main screen", "Escolha e confirme na tela principal"),
            style = MaterialTheme.typography.bodyMedium,
            color = c.onSurfaceVariant,
        )
    }
}
