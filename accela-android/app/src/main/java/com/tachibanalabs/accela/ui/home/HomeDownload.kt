package com.tachibanalabs.accela.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.tachibanalabs.accela.ui.components.expressiveClickable
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.stage.formatPercent
import com.tachibanalabs.accela.ui.stage.rememberStoreItem
import com.tachibanalabs.accela.ui.stage.steamHeaderOf
import com.tachibanalabs.accela.ui.state.JobStatus
import com.tachibanalabs.accela.ui.state.QueueJob
import com.tachibanalabs.accela.ui.theme.AccelaMotion
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion

internal val PillHeight = 64.dp

/** The download while Home shows its games: how far it is, and the way back to it. */
@Composable
internal fun DownloadPill(
    job: QueueJob,
    /** The second screen has the numbers: here only whose download it is. */
    quiet: Boolean,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MaterialTheme.colorScheme
    val running = job.status == JobStatus.RUNNING
    val failed = job.status == JobStatus.FAILED
    val progress by animateFloatAsState(job.progress?.coerceIn(0f, 1f) ?: 0f, if (rememberReducedMotion()) snap() else AccelaMotion.progress, label = "pill-progress")
    val shape = RoundedCornerShape(22.dp)
    Surface(
        modifier = modifier.height(PillHeight).expressiveClickable(shape = shape, onClickLabel = tr("Show the download", "Mostrar o download"), onClick = onOpen),
        shape = shape,
        color = c.surfaceContainerHigh,
        contentColor = c.onSurface,
        shadowElevation = 6.dp,
    ) {
        Row(Modifier.fillMaxSize().padding(8.dp).padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val art = rememberStoreItem(job.appId)?.let { it.headerUrl } ?: steamHeaderOf(job.appId)
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(c.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                if (art != null) AsyncImage(model = art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                else Icon(Icons.Rounded.Download, contentDescription = null, tint = c.onSurfaceVariant)
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(job.titleLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (running && !quiet && job.progress != null) {
                        Text(formatPercent(progress), style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold, color = c.primary, maxLines = 1)
                    }
                }
                if (running && !quiet && job.progress != null) {
                    Spacer(Modifier.height(7.dp))
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(4.dp), color = c.primary, trackColor = c.primary.copy(alpha = 0.18f), drawStopIndicator = {})
                } else {
                    Text(
                        when {
                            failed && job.readsAsUpdate -> tr("Update failed", "Falha na atualização")
                            failed -> tr("Download failed", "Falha no download")
                            !running -> tr("Done", "Pronto")
                            quiet -> tr("Downloading", "Baixando")
                            else -> tr("Preparing", "Preparando")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (failed) c.error else c.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
            if (!running) Icon(if (failed) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle, contentDescription = null, tint = if (failed) c.error else c.primary)
        }
    }
}
