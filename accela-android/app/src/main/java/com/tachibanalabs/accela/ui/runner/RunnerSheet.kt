@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
)

package com.tachibanalabs.accela.ui.runner

import com.tachibanalabs.accela.ui.ports.PortView
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SportsEsports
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.tachibanalabs.accela.data.runner.RunnerGame
import com.tachibanalabs.accela.data.runner.RunnerReadiness
import com.tachibanalabs.accela.ui.components.AccelaButton
import com.tachibanalabs.accela.ui.components.AccelaButtonStyle
import com.tachibanalabs.accela.ui.components.AccelaSmallIconButton
import com.tachibanalabs.accela.ui.components.LinkCopy
import com.tachibanalabs.accela.ui.components.MonospaceValuePanel
import com.tachibanalabs.accela.ui.components.PressDefaults
import com.tachibanalabs.accela.ui.components.copyText
import com.tachibanalabs.accela.ui.components.expressiveClickable
import com.tachibanalabs.accela.ui.components.openLink
import com.tachibanalabs.accela.ui.home.SheetHandle
import com.tachibanalabs.accela.ui.home.SheetHeader
import com.tachibanalabs.accela.ui.home.listShape
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.RunnerCoordinator
import com.tachibanalabs.accela.ui.state.RunnerGuide
import com.tachibanalabs.accela.ui.state.RunnerRow
import com.tachibanalabs.accela.ui.state.RunnerSheetState
import com.tachibanalabs.accela.ui.theme.AccelaHaptic
import com.tachibanalabs.accela.ui.theme.LocalAccelaColors
import com.tachibanalabs.accela.ui.theme.SheetShape
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * "Open in…": the installed runners and, one step in, how to get the game into one of them. The
 * shell shows it on the main display wherever the game was tapped, so the second screen never
 * opens a window of its own.
 */
@Composable
internal fun RunnerSheet(
    sheet: RunnerSheetState,
    runners: RunnerCoordinator,
    /** Android version of the game that is ready to open too. */
    port: PortView? = null,
    onOpenPort: (PortView) -> Unit = {},
) {
    ModalBottomSheet(
        onDismissRequest = runners::dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = SheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        scrimColor = Color.Black.copy(alpha = 0.68f),
        dragHandle = { SheetHandle() },
    ) {
        val reduced = rememberReducedMotion()
        AnimatedContent(
            targetState = sheet,
            // Coming back with the game added, or with a runner just installed, turns the page too.
            contentKey = { Triple(it.rows.isEmpty() && port == null, it.guide?.row, it.guide?.failed) },
            transitionSpec = {
                if (reduced) {
                    fadeIn(tween(90)) togetherWith fadeOut(tween(60)) using SizeTransform { _, _ -> snap() }
                } else {
                    val forward = if (targetState.guide != null) 1 else -1
                    (fadeIn(tween(220, delayMillis = 60)) + slideInHorizontally(spring(dampingRatio = 0.86f, stiffness = 380f)) { forward * it / 6 }) togetherWith
                        (fadeOut(tween(110)) + slideOutHorizontally(tween(160)) { -forward * it / 8 }) using
                        SizeTransform(clip = false) { _, _ -> spring(dampingRatio = 0.9f, stiffness = 380f) }
                }
            },
            label = "runner-sheet",
        ) { shown ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(start = 20.dp, end = 20.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                val guide = shown.guide
                when {
                    guide != null -> GuidePage(shown, guide, runners)
                    shown.rows.isEmpty() && port == null -> NoRunnerPage(shown.game, runners)
                    else -> ListPage(shown, runners, port, onOpenPort)
                }
            }
        }
    }
}

@Composable
private fun ListPage(sheet: RunnerSheetState, runners: RunnerCoordinator, port: PortView?, onOpenPort: (PortView) -> Unit) {
    SheetHeader(
        title = openLabel(null),
        subtitle = sheet.game.name,
        badge = null,
        closeLabel = tr("Close", "Fechar"),
        onClose = runners::dismiss,
    )
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        val first = if (port != null) 1 else 0
        val total = sheet.rows.size + first
        if (port != null) PortItem(port, listShape(0, total)) { onOpenPort(port) }
        sheet.rows.forEachIndexed { i, row ->
            RunnerItem(row, listShape(i + first, total), onOpen = { runners.pick(row.runner) }, onHelp = { runners.guide(row.runner) })
        }
    }
}

/** The game's own Android version: no app in between. */
@Composable
private fun PortItem(port: PortView, shape: RoundedCornerShape, onOpen: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val name = port.version.name
    Surface(modifier = Modifier.fillMaxWidth(), shape = shape, color = c.surfaceContainerHigh) {
        Row(
            modifier = Modifier
                .expressiveClickable(
                    pressedScale = PressDefaults.Row,
                    haptic = AccelaHaptic.Confirm,
                    onClickLabel = tr("Open $name", "Abrir $name"),
                    onClick = onOpen,
                )
                .heightIn(min = 76.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            AppIcon(port.version.packageName, 44.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(tr("Android version", "Versão para Android"), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun RunnerItem(row: RunnerRow, shape: RoundedCornerShape, onOpen: () -> Unit, onHelp: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val name = row.runner.name
    Surface(modifier = Modifier.fillMaxWidth(), shape = shape, color = c.surfaceContainerHigh) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 10.dp)) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .expressiveClickable(
                        pressedScale = PressDefaults.Row,
                        haptic = AccelaHaptic.Confirm,
                        onClickLabel = tr("Open in $name", "Abrir no $name"),
                        onClick = onOpen,
                    )
                    .heightIn(min = 76.dp)
                    .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                AppIcon(row.runner.packageName, 44.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(runnerLine(row), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                }
            }
            AccelaSmallIconButton(
                icon = Icons.AutoMirrored.Rounded.HelpOutline,
                contentDescription = tr("How to play in $name", "Como jogar no $name"),
                onClick = onHelp,
                size = 48.dp,
                iconSize = 22.dp,
                haptic = AccelaHaptic.Expand,
            )
        }
    }
}

@Composable
private fun GuidePage(sheet: RunnerSheetState, guide: RunnerGuide, runners: RunnerCoordinator) {
    val c = MaterialTheme.colorScheme
    val runner = guide.row.runner
    val text = guideText(guide)
    // The name alone always fits the one-line header; the sentence goes where it can wrap.
    SheetHeader(
        title = runner.name,
        subtitle = sheet.game.name,
        badge = null,
        closeLabel = tr("Close", "Fechar"),
        onClose = runners::dismiss,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        AppIcon(runner.packageName, 52.dp)
        Column(
            modifier = Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(text.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = if (guide.failed) c.error else c.onSurface)
            Text(text.intro, style = MaterialTheme.typography.bodyLarge, color = c.onSurfaceVariant)
        }
    }
    // The way out comes before the instructions: on a low screen those are below the edge.
    val warns = runner.kind.experimental && !guide.failed
    val ready = guide.row.readiness == RunnerReadiness.READY && !guide.failed
    if (warns) ExperimentalChoice(sheet, guide.row, runners) else if (ready) OpenChoice(sheet, guide, runners)
    if (text.steps.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            text.stepsTitle?.let { Text(it, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = c.onSurface) }
            text.steps.forEachIndexed { i, step -> Step(i + 1, step) }
        }
    }
    if (runner.needsGameId && !guide.failed) PasteId(guide, runners)
    GameFolder(sheet.game, runners)
    if (text.steps.isNotEmpty()) {
        Text(handsOffNote(runner.name), style = MaterialTheme.typography.bodySmall, color = LocalAccelaColors.current.dimText)
    }
    if (!warns && !ready) OpenChoice(sheet, guide, runners)
}

/** The list again, or this runner. */
@Composable
private fun OpenChoice(sheet: RunnerSheetState, guide: RunnerGuide, runners: RunnerCoordinator) {
    val runner = guide.row.runner
    val opensGame = guide.row.readiness == RunnerReadiness.READY || guide.row.readiness == RunnerReadiness.IF_IN_LIBRARY
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        if (sheet.rows.size > 1) {
            AccelaButton(
                text = tr("Other apps", "Outros apps"),
                onClick = runners::backToList,
                style = AccelaButtonStyle.GHOST,
                modifier = Modifier.weight(1f),
                height = 52.dp,
                contentPadding = PaddingValues(horizontal = 8.dp),
            )
        }
        AccelaButton(
            text = when {
                guide.failed -> tr("Try again", "Tentar de novo")
                opensGame -> tr("Open the game", "Abrir o jogo")
                else -> tr("Open ${runner.name}", "Abrir o ${runner.name}")
            },
            onClick = { if (opensGame || guide.failed) runners.pick(runner) else runners.openApp(runner) },
            icon = Icons.Rounded.PlayArrow,
            modifier = Modifier.weight(1.5f),
            height = 52.dp,
            contentPadding = PaddingValues(horizontal = 8.dp),
        )
    }
}

/** Takes the ID copied in the runner. Only read when tapped: Android tells the user about every look at the clipboard. */
@Composable
private fun PasteId(guide: RunnerGuide, runners: RunnerCoordinator) {
    val context = LocalContext.current
    val runner = guide.row.runner
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AccelaButton(
            text = pasteId(),
            onClick = { runners.paste(runner, copiedText(context)) },
            icon = Icons.Rounded.ContentPaste,
            style = AccelaButtonStyle.TONAL,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 8.dp),
        )
        if (guide.badId) {
            Text(
                badIdNote(runner.name),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

private fun copiedText(context: Context): String? = runCatching {
    context.getSystemService(ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
}.getOrNull()

/** GameNative, or this one in spite of the warning above. */
@Composable
private fun ExperimentalChoice(sheet: RunnerSheetState, row: RunnerRow, runners: RunnerCoordinator) {
    val recommended = sheet.rows.firstOrNull { it.runner.kind.recommended }?.runner
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        AccelaButton(
            text = openAnyway(),
            onClick = { if (row.readiness == RunnerReadiness.APP_ONLY) runners.openApp(row.runner) else runners.pick(row.runner) },
            style = AccelaButtonStyle.GHOST,
            modifier = Modifier.weight(1f),
            height = 52.dp,
            contentPadding = PaddingValues(horizontal = 8.dp),
        )
        if (recommended != null) {
            AccelaButton(
                text = useRecommended(recommended.name),
                onClick = { runners.pick(recommended) },
                icon = Icons.Rounded.PlayArrow,
                modifier = Modifier.weight(1.3f),
                height = 52.dp,
                contentPadding = PaddingValues(horizontal = 8.dp),
            )
        } else {
            GetGameNative(Modifier.weight(1.3f))
        }
    }
}

/** Opens GameNative's site. Without a browser the address is copied, and the button says so. */
@Composable
private fun GetGameNative(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    AccelaButton(
        text = if (copied) LinkCopy.copied() else getGameNative(),
        onClick = {
            if (!context.openLink(GAMENATIVE_SITE)) {
                copyText(context, GAMENATIVE_SITE)
                copied = true
            }
        },
        icon = Icons.Rounded.Download,
        modifier = modifier,
        height = 52.dp,
        contentPadding = PaddingValues(horizontal = 8.dp),
    )
}

@Composable
private fun NoRunnerPage(game: RunnerGame, runners: RunnerCoordinator) {
    SheetHeader(
        title = openLabel(null),
        subtitle = game.name,
        badge = null,
        closeLabel = tr("Close", "Fechar"),
        onClose = runners::dismiss,
    )
    Text(noRunnerTitle(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
    Text(noRunnerText(), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    GetGameNative(Modifier.fillMaxWidth())
    GameFolder(game, runners)
}

@Composable
private fun Step(number: Int, text: String) {
    val c = MaterialTheme.colorScheme
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
        modifier = Modifier.semantics(mergeDescendants = true) {},
    ) {
        Box(Modifier.size(26.dp).clip(CircleShape).background(c.primaryContainer), contentAlignment = Alignment.Center) {
            Text("$number", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = c.onPrimaryContainer)
        }
        Text(text, style = MaterialTheme.typography.bodyMedium, color = c.onSurface, modifier = Modifier.weight(1f).padding(top = 3.dp))
    }
}

/** Where the files are, to add them by hand. */
@Composable
private fun GameFolder(game: RunnerGame, runners: RunnerCoordinator) {
    if (game.path.isBlank()) return
    val context = LocalContext.current
    var copied by remember(game) { mutableStateOf(false) }
    var folderFailed by remember(game) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MonospaceValuePanel(value = game.path, label = tr("Game folder", "Pasta do jogo"), onCopied = { copied = true })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            AccelaButton(
                text = if (copied) tr("Copied", "Copiado") else tr("Copy path", "Copiar caminho"),
                onClick = {
                    copyText(context, game.path, tr("ACCELA — path", "ACCELA — caminho"))
                    copied = true
                },
                icon = Icons.Rounded.ContentCopy,
                style = AccelaButtonStyle.TONAL,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 8.dp),
            )
            AccelaButton(
                text = tr("Open folder", "Abrir pasta"),
                onClick = { folderFailed = !runners.openFolder(game) },
                icon = Icons.Rounded.FolderOpen,
                style = AccelaButtonStyle.TONAL,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 8.dp),
            )
        }
        if (folderFailed) {
            Text(
                tr("Couldn't open the folder.", "Não deu para abrir a pasta."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

/** The app's own icon: it is what the user sees on the home screen, whatever name the variant uses. */
@Composable
private fun AppIcon(packageName: String, size: Dp) {
    val context = LocalContext.current
    val c = MaterialTheme.colorScheme
    val icon by produceState<ImageBitmap?>(null, packageName) { value = appIcon(context, packageName) }
    val shape = MaterialShapes.Cookie9Sided.toShape()
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        val shown = icon
        if (shown != null) {
            Image(shown, contentDescription = null, modifier = Modifier.size(size).clip(RoundedCornerShape(size * 0.3f)))
        } else {
            Box(Modifier.size(size).clip(shape).background(c.primaryContainer), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.SportsEsports, contentDescription = null, tint = c.onPrimaryContainer, modifier = Modifier.size(size * 0.5f))
            }
        }
    }
}

private const val ICON_PX = 160

private suspend fun appIcon(context: Context, packageName: String): ImageBitmap? = withContext(Dispatchers.IO) {
    runCatching { context.packageManager.getApplicationIcon(packageName).toBitmap(ICON_PX, ICON_PX).asImageBitmap() }.getOrNull()
}
