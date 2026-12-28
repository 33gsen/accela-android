package com.tachibanalabs.accela.ui.components

import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.LogLevel
import com.tachibanalabs.accela.ui.state.LogLine
import com.tachibanalabs.accela.ui.theme.LocalAccelaColors
import com.tachibanalabs.accela.ui.theme.PillShape
import com.tachibanalabs.accela.ui.theme.console
import com.tachibanalabs.accela.ui.theme.monoSmall
import com.tachibanalabs.accela.ui.theme.eyebrow
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion
import kotlinx.coroutines.launch

@Composable
fun logLevelColor(level: LogLevel): Color {
    val extra = LocalAccelaColors.current
    val scheme = MaterialTheme.colorScheme
    return when (level) {
        LogLevel.DEBUG -> extra.consoleMeta
        LogLevel.INFO -> extra.consoleInfo
        LogLevel.OK -> extra.consoleOk
        LogLevel.WARN -> extra.consoleWarn
        LogLevel.ERROR -> extra.consoleErr
        LogLevel.RAW -> extra.consoleText
    }
}

/**
 * Monospace live log feed: timestamps, module, coloured level and message. Auto-follows the tail
 * only while the user is at the bottom; if they scroll up a "↓ Seguir" pill appears.
 */
@Composable
fun ConsoleLines(
    lines: List<LogLine>,
    modifier: Modifier = Modifier,
    autoScroll: Boolean = true,
    followPill: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
    fontSize: Int = 12,
    lineHeight: Int = 18,
) {
    if (lines.isEmpty()) {
        Box(modifier = modifier, contentAlignment = Alignment.TopStart) {
            Text(
                text = tr("Waiting for engine events…", "Aguardando eventos do motor…"),
                style = MaterialTheme.typography.console.copy(fontSize = 12.sp, lineHeight = 18.sp),
                color = LocalAccelaColors.current.consoleMeta,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
        return
    }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val atBottom by remember(lines.size) {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index
            lastVisible == null || lastVisible >= lines.lastIndex
        }
    }
    var initial by remember { mutableStateOf(true) }
    LaunchedEffect(lines.size) {
        if (lines.isEmpty()) return@LaunchedEffect
        if (initial || (autoScroll && atBottom)) {
            initial = false
            listState.animateScrollToItem(lines.lastIndex)
        }
    }
    Box(modifier = modifier) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            itemsIndexed(lines, key = { _, line -> line.id }) { index, line ->
                ConsoleLogRow(
                    line = line,
                    isLatest = index == lines.lastIndex,
                    fontSize = fontSize,
                    lineHeight = lineHeight,
                    modifier = Modifier.animateItem(),
                )
            }
        }
        if (followPill && !atBottom) {
            Surface(
                onClick = { scope.launch { listState.animateScrollToItem(lines.lastIndex) } },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
                shape = PillShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.primary,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                shadowElevation = 4.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(Icons.Outlined.ExpandMore, contentDescription = null, modifier = Modifier.size(15.dp))
                    Text(tr("Follow", "Seguir"), style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp))
                }
            }
        }
    }
}

@Composable
private fun ConsoleLogRow(
    line: LogLine,
    isLatest: Boolean,
    fontSize: Int,
    lineHeight: Int,
    modifier: Modifier = Modifier,
) {
    val reduced = rememberReducedMotion()
    val extra = LocalAccelaColors.current
    var flash by remember(line.id) { mutableStateOf(isLatest) }
    LaunchedEffect(line.id) {
        if (isLatest) {
            flash = true
            kotlinx.coroutines.delay(90)
            flash = false
        }
    }
    val bg by animateFloatAsState(
        targetValue = if (flash && !reduced) 1f else 0f,
        animationSpec = tween(650),
        label = "log-flash",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f * bg))
            .padding(vertical = 1.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = line.time,
            style = MaterialTheme.typography.console.copy(fontSize = (fontSize - 1).sp, lineHeight = lineHeight.sp),
            color = extra.consoleMeta,
        )
        Spacer(Modifier.width(7.dp))
        Text(
            text = line.module,
            style = MaterialTheme.typography.console.copy(fontSize = (fontSize - 1).sp, lineHeight = lineHeight.sp),
            color = extra.consoleMeta,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(84.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = line.level.tag,
            style = MaterialTheme.typography.console.copy(
                fontSize = (fontSize - 1).sp,
                lineHeight = lineHeight.sp,
                fontWeight = FontWeight.Bold,
            ),
            color = logLevelColor(line.level),
            maxLines = 1,
            modifier = Modifier.width(38.dp),
        )
        Spacer(Modifier.width(2.dp))
        Text(
            text = line.message,
            style = MaterialTheme.typography.console.copy(fontSize = fontSize.sp, lineHeight = lineHeight.sp),
            color = extra.consoleText,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * Console peek used on Home: `// CONSOLE` header with copy/expand actions, hairline divider and
 * the live feed (≥4–6 lines visible). Tapping the header or expand opens the full console sheet.
 */
@Composable
fun ConsolePanel(
    lines: List<LogLine>,
    modifier: Modifier = Modifier,
    height: Dp = 156.dp,
    onExpand: (() -> Unit)? = null,
    onCopy: (() -> Unit)? = null,
    autoScroll: Boolean = true,
    title: String = "Console",
) {
    val palette = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth().height(height),
        shape = RoundedCornerShape(24.dp),
        color = palette.surfaceContainerLowest,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .then(if (onExpand != null) Modifier.expressiveClickable { onExpand() } else Modifier)
                    .padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Terminal,
                    contentDescription = null,
                    tint = palette.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = com.tachibanalabs.accela.ui.components.LabelCase.sentence(title),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = palette.onSurface,
                )
                Spacer(Modifier.weight(1f))
                if (onCopy != null) {
                    ConsoleHeaderAction(icon = Icons.Outlined.ContentCopy, description = tr("Copy console", "Copiar console"), onClick = onCopy)
                }
                if (onExpand != null) {
                    ConsoleHeaderAction(icon = Icons.Outlined.OpenInFull, description = tr("Expand console", "Expandir console"), onClick = onExpand)
                }
            }
            Hairline(color = palette.outlineVariant.copy(alpha = 0.8f))
            ConsoleLines(
                lines = lines,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                autoScroll = autoScroll,
                followPill = true,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun ConsoleHeaderAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .expressiveClickable(pressedScale = PressDefaults.Icon, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}
