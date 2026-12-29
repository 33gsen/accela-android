@file:OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.tachibanalabs.accela.ui.home

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tachibanalabs.accela.ui.components.expressiveClickable
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import com.tachibanalabs.accela.ui.components.dockPadding
import com.tachibanalabs.accela.ui.state.LogLine
import com.tachibanalabs.accela.ui.theme.AccelaHaptic
import com.tachibanalabs.accela.ui.theme.AccelaMotion
import com.tachibanalabs.accela.ui.theme.LocalAccelaHaptics
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion
import com.tachibanalabs.accela.ui.components.accelaTopInset
import com.tachibanalabs.accela.ui.components.isSingleScreen
import com.tachibanalabs.accela.ui.components.ScrollCenteredColumn
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Gamepad
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.ContentScale
import com.tachibanalabs.accela.ui.state.LogLevel
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tachibanalabs.accela.R
import com.tachibanalabs.accela.ui.stage.CompanionScreen
import com.tachibanalabs.accela.ui.stage.PalcoUiState
import com.tachibanalabs.accela.ui.theme.AccelaMono
import com.tachibanalabs.accela.ui.theme.AccelaTheme
import com.tachibanalabs.accela.ui.components.AccelaButton
import com.tachibanalabs.accela.ui.components.AccelaButtonStyle
import com.tachibanalabs.accela.ui.components.AccelaCard
import com.tachibanalabs.accela.ui.components.AccelaDot
import com.tachibanalabs.accela.ui.components.AccelaPill
import com.tachibanalabs.accela.ui.components.AccelaProgressBar
import com.tachibanalabs.accela.ui.components.AccelaScreenHeader
import com.tachibanalabs.accela.ui.components.AccelaSplitPill
import com.tachibanalabs.accela.ui.components.AccelaStatusButton
import com.tachibanalabs.accela.ui.components.AccelaWordmark
import com.tachibanalabs.accela.ui.components.CaptionLabel
import com.tachibanalabs.accela.ui.components.ConsolePanel
import com.tachibanalabs.accela.ui.components.EnterTheWired
import com.tachibanalabs.accela.ui.components.LainGif
import com.tachibanalabs.accela.ui.components.LainGifs
import com.tachibanalabs.accela.ui.components.LainHero
import com.tachibanalabs.accela.ui.components.MonospaceValuePanel
import com.tachibanalabs.accela.ui.components.CaptionLabel
import com.tachibanalabs.accela.ui.components.StageStepper
import com.tachibanalabs.accela.ui.components.StatusBadge
import com.tachibanalabs.accela.ui.components.copyText
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.AppController
import com.tachibanalabs.accela.ui.state.AppUiState
import com.tachibanalabs.accela.ui.state.HomeMode
import com.tachibanalabs.accela.ui.state.JobPhase
import com.tachibanalabs.accela.ui.state.JobSource
import com.tachibanalabs.accela.ui.state.JobStatus
import com.tachibanalabs.accela.ui.state.QueueJob
import com.tachibanalabs.accela.ui.state.formatBytes
import com.tachibanalabs.accela.ui.state.formatSpeed
import com.tachibanalabs.accela.ui.theme.AccelaRose
import com.tachibanalabs.accela.ui.theme.LocalAccelaColors
import com.tachibanalabs.accela.ui.theme.StatusTone
import com.tachibanalabs.accela.ui.theme.monoMeta
import com.tachibanalabs.accela.ui.theme.monoSmall
import com.tachibanalabs.accela.ui.theme.monoValue
import com.tachibanalabs.accela.ui.theme.numericDisplay
import com.tachibanalabs.accela.ui.theme.eyebrowSmall
import com.tachibanalabs.accela.ui.theme.eyebrow
import com.tachibanalabs.accela.ui.theme.stateTitle
import com.tachibanalabs.accela.util.StoragePaths
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Callbacks Home needs from the shell (navigation, Palco, snackbar). */
data class HomeActions(
    val onOpenHubcap: () -> Unit,
    val onOpenLibrary: () -> Unit,
    val onOpenStatus: () -> Unit,
    val onOpenPalco: () -> Unit,
    val onOpenSettings: () -> Unit,
    val onSnackbar: (String) -> Unit,
)

/**
 * Home / Processamento — the heart of the app (DESIGN_SPEC §10.1): idle with the Lain hero and
 * the wordmark, live processing (phase GIF, `Processing: <file>`, stepper, %/speed, signature
 * progress bar, actions, queue peek, live console), success and error states.
 * Portrait follows the 1080×1920 mockups; landscape (main Thor orientation) switches to a
 * two-column layout.
 */
@Composable
fun HomeScreen(
    state: AppUiState,
    controller: AppController,
    snackbarHostState: SnackbarHostState,
    actions: HomeActions,
    modifier: Modifier = Modifier,
    palcoHint: String? = null,
    palcoActive: Boolean = false,
    companionState: PalcoUiState? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = LocalAccelaHaptics.current

    var showQueue by remember { mutableStateOf(false) }
    var showConsole by remember { mutableStateOf(false) }
    var showCancelDialog by remember { mutableStateOf(false) }

    fun notify(message: String) {
        scope.launch { snackbarHostState.showSnackbar(message) }
    }

    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            controller.addZipFromUri(uri, JobSource.ZIP_PICKER)
            haptics.perform(AccelaHaptic.Confirm)
            notify(tr("Zip added to queue", "Zip adicionado à fila"))
        }
    }
    val launchPicker: () -> Unit = {
        runCatching { zipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*")) }
    }

    val settings = state.settings
    val extra = LocalAccelaColors.current
    val reducedMotion = rememberReducedMotion()
    val phone = isSingleScreen()

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val landscape = maxWidth > maxHeight
        val boxMaxHeight = maxHeight
        val horizontal = if (landscape) 24.dp else 20.dp
        val topGap = if (landscape) 4.dp else 6.dp

        val embedJob = state.homeMode != HomeMode.IDLE && !palcoActive && companionState != null
        // Whole-surface state morph: idle ⇄ job ⇄ result never hard-cuts. Picking a zip makes
        // the idle hero recede (scale down + fade) while the job surface rises into place; the
        // embedded job screen handles processing → success/error itself, so it keeps one key.
        // The outgoing surface must keep rendering what it showed (not the new state).
        var heldJobState by remember { mutableStateOf(companionState) }
        if (embedJob) heldJobState = companionState
        val surfaceKey = when {
            embedJob -> "job"
            else -> state.homeMode.name
        }
        AnimatedContent(
            targetState = surfaceKey,
            transitionSpec = {
                if (reducedMotion) {
                    fadeIn(tween(120)) togetherWith fadeOut(tween(80))
                } else {
                    val towardsIdle = targetState == HomeMode.IDLE.name
                    (fadeIn(tween(260, delayMillis = 70)) +
                        scaleIn(initialScale = if (towardsIdle) 1.06f else 0.9f, animationSpec = AccelaMotion.morphScale) +
                        slideInVertically(AccelaMotion.morph()) { if (towardsIdle) -it / 14 else it / 10 }) togetherWith
                        (fadeOut(tween(140)) + scaleOut(targetScale = if (towardsIdle) 0.92f else 1.05f, animationSpec = tween(200)))
                }
            },
            label = "home-surface",
            modifier = Modifier.fillMaxSize().dockPadding(),
        ) { key ->
        val jobState = heldJobState
        val shownMode = if (key == "job") state.homeMode else HomeMode.valueOf(key)
        if (key == "job" && jobState != null) {
            // Companion off / single-screen: the same clean M3E job screen moves to the top
            // automatically (no old branded processing clutter), with its own console action.
            AccelaTheme(
                mode = state.settings.themeModeEnum(),
                accent = state.settings.accentPreset(),
                pureBlack = state.settings.pureBlack,
                brandTypography = false,
                hapticsEnabled = state.settings.hapticsEnabled,
            ) {
                CompanionScreen(
                    state = jobState,
                    embedded = true,
                    modifier = Modifier.fillMaxSize(),
                    // Phones: confirm before cancelling, reach the queue sheet, and leave the
                    // success/error result (Home would otherwise stay stuck on it).
                    onCancelJob = if (phone) ({ showCancelDialog = true }) else null,
                    onOpenQueue = if (phone) ({ showQueue = true }) else null,
                    onDismissResult = if (phone) ({ controller.dismissLast() }) else null,
                )
            }
        } else Column(
            modifier = Modifier
                .fillMaxSize()
                .accelaTopInset()
                .padding(horizontal = horizontal),
        ) {
            if (!(phone && shownMode == HomeMode.IDLE)) Spacer(Modifier.height(if (landscape) 14.dp else 16.dp))
            when (shownMode) {
                HomeMode.IDLE -> if (phone) PhoneHomeIdle(
                    recent = state.recentZip,
                    gifAnimated = settings.gifEnabled,
                    maxHeight = boxMaxHeight,
                    landscape = landscape,
                    onPickZip = launchPicker,
                    onOpenHubcap = actions.onOpenHubcap,
                    onRecentZip = { zip ->
                        controller.enqueueFile(zip.name, JobSource.RECENT_ZIP, zipPath = zip.path)
                        haptics.perform(AccelaHaptic.Confirm)
                        notify(tr("${zip.name} added to queue", "${zip.name} adicionado à fila"))
                    },
                ) else HomeIdle(
                    state = state,
                    landscape = landscape,
                    gifAnimated = settings.gifEnabled,
                    palcoHint = palcoHint,
                    onPickZip = launchPicker,
                    onOpenHubcap = actions.onOpenHubcap,
                    onOpenLibrary = actions.onOpenLibrary,
                    onRecentZip = { zip ->
                        controller.enqueueFile(zip.name, JobSource.RECENT_ZIP, zipPath = zip.path)
                        haptics.perform(AccelaHaptic.Confirm)
                        notify(tr("${zip.name} added to queue", "${zip.name} adicionado à fila"))
                    },
                    onPalcoClick = actions.onOpenPalco,
                )
                // Job states: with the Companion up, Home is its control surface; otherwise the
                // embedded M3E job workspace above takes over (key == "job"), so these only show
                // while the Companion is active.
                HomeMode.PROCESSING, HomeMode.SUCCESS, HomeMode.ERROR -> HomeCompanionControl(
                    state = state,
                    logs = controller.logs,
                    landscape = landscape,
                    onOpenQueue = { showQueue = true },
                    onOpenConsole = { showConsole = true },
                    onCopyConsole = {
                        copyText(context, controller.logsAsText(), "accela.log")
                        notify(tr("Console copied", "Console copiado"))
                    },
                    onPickZip = launchPicker,
                )
            }
        }
        }
    }

    // ---- Queue sheet ----
    if (showQueue) {
        QueueSheet(
            jobs = state.jobs,
            activeId = state.activeJob?.id,
            onDismiss = { showQueue = false },
            onMoveUp = { controller.moveUp(it) },
            onMoveDown = { controller.moveDown(it) },
            onRemove = { controller.removeQueued(it) },
            onCancelActive = {
                val update = state.activeJob?.isUpdate == true
                controller.cancelActiveJobQuietly()
                showQueue = false
                notify(if (update) tr("Update cancelled", "Atualização cancelada") else tr("Download cancelled", "Download cancelado"))
            },
            onAddZip = {
                showQueue = false
                launchPicker()
            },
            onClearQueue = { controller.clearQueue() },
        )
    }

    // ---- Console sheet ----
    if (showConsole) {
        val lines by controller.logs.collectAsStateWithLifecycle()
        ConsoleSheet(
            lines = lines,
            onDismiss = { showConsole = false },
            onCopyAll = {
                copyText(context, controller.logsAsText(), "accela.log")
                notify(tr("Console copied", "Console copiado"))
            },
            onShare = {
                val text = controller.logsAsText()
                runCatching {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "ACCELA — console")
                        putExtra(Intent.EXTRA_TEXT, text)
                    }
                    context.startActivity(Intent.createChooser(send, tr("Share console", "Compartilhar console")))
                }
            },
            onClear = { controller.clearLogs() },
        )
    }

    // ---- Cancel confirmation ----
    if (showCancelDialog) {
        val active = state.activeJob
        AccelaCancelDialog(
            // An update is known by its game; a download, by the zip the user picked.
            subject = active?.let { if (it.isUpdate) it.displayName else it.fileName } ?: tr("this download", "o download atual"),
            update = active?.isUpdate == true,
            onDismiss = { showCancelDialog = false },
            onConfirm = {
                showCancelDialog = false
                controller.cancelActiveJobQuietly()
                notify(if (active?.isUpdate == true) tr("Update cancelled", "Atualização cancelada") else tr("Download cancelled", "Download cancelado"))
            },
        )
    }
}

// =============================================================================================
// IDLE
// =============================================================================================

@Composable
private fun HomeIdle(
    state: AppUiState,
    landscape: Boolean,
    gifAnimated: Boolean,
    palcoHint: String?,
    onPickZip: () -> Unit,
    onOpenHubcap: () -> Unit,
    onOpenLibrary: () -> Unit,
    onRecentZip: (com.tachibanalabs.accela.ui.state.RecentZip) -> Unit,
    onPalcoClick: () -> Unit,
) {
    val recent = state.recentZip
    if (landscape) {
        Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(
                modifier = Modifier.weight(0.95f).fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                // Native GIF: no rounded frame, no scanlines, no box — it sits straight on the page.
                LainGif(
                    gifRes = LainGifs.MAIN,
                    animated = gifAnimated,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().height(286.dp),
                )
                Spacer(Modifier.height(4.dp))
                AccelaWordmark(height = 38.dp)
            }
            Column(
                modifier = Modifier.weight(1.05f).fillMaxSize().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.Center,
            ) {
                CleanIdleActions(
                    recent = recent,
                    compact = true,
                    onPickZip = onPickZip,
                    onOpenHubcap = onOpenHubcap,
                    onRecentZip = onRecentZip,
                )
            }
        }
        return
    }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(4.dp))
        LainGif(
            gifRes = LainGifs.MAIN,
            animated = gifAnimated,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxWidth().height(250.dp),
        )
        Spacer(Modifier.height(4.dp))
        AccelaWordmark(height = 46.dp)
        Spacer(Modifier.height(18.dp))
        CleanIdleActions(
            recent = recent,
            compact = false,
            onPickZip = onPickZip,
            onOpenHubcap = onOpenHubcap,
            onRecentZip = onRecentZip,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(16.dp))
    }
}

/** Clean Home call-to-action: just download a game — no Hubcap word, no stat cards, no clutter. */
@Composable
private fun CleanIdleActions(
    recent: com.tachibanalabs.accela.ui.state.RecentZip?,
    compact: Boolean,
    onPickZip: () -> Unit,
    onOpenHubcap: () -> Unit,
    onRecentZip: (com.tachibanalabs.accela.ui.state.RecentZip) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = tr("Download a game", "Baixe um jogo"),
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = if (compact) 28.sp else 25.sp,
                lineHeight = if (compact) 34.sp else 31.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.4).sp,
            ),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = tr("Pick a .zip or search for a title to get started.", "Escolha um .zip ou busque um título para começar."),
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = if (compact) 14.sp else 15.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(if (compact) 16.dp else 14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AccelaButton(
                text = tr("Choose .zip", "Escolher .zip"),
                onClick = onPickZip,
                icon = Icons.Outlined.FolderOpen,
                modifier = Modifier.weight(1f),
                height = 50.dp,
            )
            AccelaButton(
                text = tr("Search games", "Buscar jogos"),
                onClick = onOpenHubcap,
                icon = Icons.Outlined.Search,
                style = AccelaButtonStyle.TONAL,
                modifier = Modifier.weight(1f),
                height = 50.dp,
            )
        }
        if (recent != null) {
            Spacer(Modifier.height(12.dp))
            RecentZipChip(
                recent = recent,
                onRecentClick = onRecentZip,
                onPickZip = onPickZip,
            )
        }
    }
}

@Composable
private fun RecentZipChip(
    recent: com.tachibanalabs.accela.ui.state.RecentZip?,
    onRecentClick: (com.tachibanalabs.accela.ui.state.RecentZip) -> Unit,
    onPickZip: () -> Unit,
) {
    val palette = MaterialTheme.colorScheme
    val extra = LocalAccelaColors.current
    val shape = RoundedCornerShape(50)
    if (recent == null) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .clip(shape)
                .background(palette.surfaceContainerLow)
                .expressiveClickable(onClick = onPickZip)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Outlined.FolderOpen, contentDescription = null, tint = extra.dimText, modifier = Modifier.size(17.dp))
            Text(
                text = tr("No zip in Downloads — tap to choose", "Nenhum zip em Downloads — toque para escolher"),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                color = palette.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        return
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(shape)
            .background(palette.surfaceContainerLow)
            .expressiveClickable { onRecentClick(recent) }
            .padding(start = 14.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AccelaDot(color = palette.primary, size = 8.dp)
        Spacer(Modifier.width(9.dp))
        Text(
            text = tr("Most recent ZIP:", "ZIP mais recente:"),
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
            color = palette.onSurfaceVariant,
            maxLines = 1,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = recent.name,
            style = MaterialTheme.typography.monoMeta.copy(fontWeight = FontWeight.Medium, fontSize = 13.sp),
            color = palette.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "· ${formatBytes(recent.sizeBytes)}",
            style = MaterialTheme.typography.monoSmall.copy(fontSize = 11.sp),
            color = extra.dimText,
            maxLines = 1,
        )
        Spacer(Modifier.weight(1f))
        Icon(
            Icons.Outlined.ChevronRight,
            contentDescription = tr("Use this zip", "Usar este zip"),
            tint = palette.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * Single-screen phone Home: the Lain GIF as a native, unboxed hero (scaled to the screen), the
 * ACCELA wordmark, then one clear task — choose a .zip (primary) or search (tonal) — as full-width
 * 56 dp M3E buttons, and the most recent zip as a tappable card. Centred on tall phones, scrolls on
 * short ones; landscape puts the art beside the actions.
 */
@Composable
private fun PhoneHomeIdle(
    recent: com.tachibanalabs.accela.ui.state.RecentZip?,
    gifAnimated: Boolean,
    maxHeight: Dp,
    landscape: Boolean,
    onPickZip: () -> Unit,
    onOpenHubcap: () -> Unit,
    onRecentZip: (com.tachibanalabs.accela.ui.state.RecentZip) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val actions: @Composable () -> Unit = {
        Column(modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp)) {
            Text(
                text = tr("Download a game", "Baixe um jogo"),
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontSize = 26.sp,
                    lineHeight = 32.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                ),
                color = c.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = tr("Pick a .zip or search for a title to get started.", "Escolha um .zip ou busque um título para começar."),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 21.sp),
                color = c.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))
            Button(onClick = onPickZip, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(tr("Choose .zip", "Escolher .zip"), style = MaterialTheme.typography.labelLarge.copy(fontSize = 16.sp), maxLines = 1)
            }
            Spacer(Modifier.height(12.dp))
            FilledTonalButton(onClick = onOpenHubcap, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(tr("Search games", "Buscar jogos"), style = MaterialTheme.typography.labelLarge.copy(fontSize = 16.sp), maxLines = 1)
            }
            if (recent != null) {
                Spacer(Modifier.height(16.dp))
                Surface(
                    onClick = { onRecentZip(recent) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = c.surfaceContainerLow,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier.size(40.dp).clip(CircleShape).background(c.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Outlined.PlayArrow, contentDescription = null, tint = c.onPrimaryContainer, modifier = Modifier.size(20.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Most recent zip · tap to queue", "Zip mais recente · toque para enfileirar"),
                                style = MaterialTheme.typography.labelMedium,
                                color = c.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = recent.name,
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = c.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.MiddleEllipsis,
                            )
                            Text(
                                text = formatBytes(recent.sizeBytes),
                                style = MaterialTheme.typography.bodySmall,
                                color = c.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        Icon(Icons.Outlined.ChevronRight, contentDescription = tr("Use this zip", "Usar este zip"), tint = c.onSurfaceVariant)
                    }
                }
            }
        }
    }
    if (landscape) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(0.9f).fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                LainGif(
                    gifRes = LainGifs.MAIN,
                    animated = gifAnimated,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().height((maxHeight * 0.62f).coerceIn(140.dp, 260.dp)),
                )
                Spacer(Modifier.height(6.dp))
                AccelaWordmark(height = 30.dp)
            }
            ScrollCenteredColumn(modifier = Modifier.weight(1.1f).fillMaxHeight()) {
                actions()
            }
        }
        return
    }
    ScrollCenteredColumn(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(8.dp))
        LainGif(
            gifRes = LainGifs.MAIN,
            animated = gifAnimated,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxWidth().height((maxHeight * 0.34f).coerceIn(170.dp, 300.dp)),
        )
        Spacer(Modifier.height(4.dp))
        AccelaWordmark(height = 40.dp)
        Spacer(Modifier.height(28.dp))
        actions()
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun StatusRail(
    state: AppUiState,
    onOpenLibrary: () -> Unit,
    onOpenHubcap: () -> Unit,
) {
    val palette = MaterialTheme.colorScheme
    val extra = LocalAccelaColors.current
    val library = state.library
    val account = state.hubcap.account
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AccelaCard(
            modifier = Modifier.weight(1f).height(78.dp),
            shape = RoundedCornerShape(20.dp),
            onClick = onOpenLibrary,
        ) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    CaptionLabel(tr("Library", "Biblioteca"))
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = tr("${library.count} ${if (library.count == 1) "game" else "games"}", "${library.count} jogos"),
                        style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
                        color = palette.onSurface,
                        maxLines = 1,
                    )
                    Text(
                        // Games whose size could not be read are "unknown", not empty.
                        text = if (library.totalBytes > 0L || library.count == 0) formatBytes(library.totalBytes) else "—",
                        style = MaterialTheme.typography.monoSmall.copy(fontSize = 11.5.sp),
                        color = extra.dimText,
                        maxLines = 1,
                    )
                }
                Icon(
                    Icons.Outlined.LibraryBooks,
                    contentDescription = null,
                    tint = extra.accentText.copy(alpha = 0.85f),
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        val (statusColor, statusText, usageText) = when (account.status) {
            com.tachibanalabs.accela.ui.state.HubcapStatus.ONLINE -> Triple(
                extra.success,
                "online",
                if (account.dailyLimit > 0) {
                    tr("${account.dailyUsage} / ${account.dailyLimit} today", "${account.dailyUsage} / ${account.dailyLimit} hoje")
                } else {
                    tr("connected", "conectado")
                },
            )
            com.tachibanalabs.accela.ui.state.HubcapStatus.CHECKING -> Triple(extra.warning, tr("checking…", "verificando…"), "health + stats")
            com.tachibanalabs.accela.ui.state.HubcapStatus.OFFLINE -> Triple(palette.error, "offline", tr("check the network", "verifique a rede"))
            com.tachibanalabs.accela.ui.state.HubcapStatus.KEY_REFUSED -> Triple(palette.error, tr("key refused", "chave recusada"), tr("check it in Settings", "confira em Ajustes"))
            com.tachibanalabs.accela.ui.state.HubcapStatus.CLOUDFLARE -> Triple(extra.warning, tr("verification", "verificação"), "Cloudflare")
            com.tachibanalabs.accela.ui.state.HubcapStatus.NO_KEY -> Triple(extra.dimText, tr("no key", "sem chave"), tr("set it up in Settings", "configure em Ajustes"))
            com.tachibanalabs.accela.ui.state.HubcapStatus.UNKNOWN -> Triple(extra.dimText, "Hubcap", tr("tap to set up", "toque para configurar"))
        }
        AccelaCard(
            modifier = Modifier.weight(1f).height(78.dp),
            shape = RoundedCornerShape(20.dp),
            onClick = onOpenHubcap,
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                CaptionLabel("HUBCAP")
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    AccelaDot(color = statusColor, size = 9.dp, pulsing = account.status == com.tachibanalabs.accela.ui.state.HubcapStatus.CHECKING)
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
                        color = palette.onSurface,
                        maxLines = 1,
                    )
                }
                Text(
                    text = usageText,
                    style = MaterialTheme.typography.monoSmall.copy(fontSize = 11.5.sp),
                    color = extra.dimText,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun StageHint(
    state: AppUiState,
    palcoHint: String?,
    onPalcoClick: () -> Unit,
) {
    // Single-screen phones have no secondary display: the Companion/Palco row is hidden there.
    val display = state.stageDisplay ?: return
    val palette = MaterialTheme.colorScheme
    val extra = LocalAccelaColors.current
    val text = palcoHint ?: tr(
        "ACCELA Companion: screen 2 detected · ${display.widthPx}×${display.heightPx} · tap to open",
        "Palco ACCELA: tela 2 detectada · ${display.widthPx}×${display.heightPx} · toque para abrir",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .expressiveClickable(onClick = onPalcoClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Icon(Icons.Outlined.Devices, contentDescription = null, tint = palette.primary, modifier = Modifier.size(18.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = palette.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = extra.dimText, modifier = Modifier.size(15.dp))
    }
}

// =============================================================================================
// PROCESSING
// =============================================================================================

/**
 * When the Companion is visible on the second screen, the main screen stops duplicating the job
 * hero/progress/actions and becomes the technical workspace: queue + live console. The Companion
 * owns the progress, result and primary actions; this split means each screen has its own job.
 */
@Composable
private fun HomeCompanionControl(
    state: AppUiState,
    logs: StateFlow<List<LogLine>>,
    landscape: Boolean,
    onOpenQueue: () -> Unit,
    onOpenConsole: () -> Unit,
    onCopyConsole: () -> Unit,
    onPickZip: () -> Unit,
) {
    val tail by logs.collectAsStateWithLifecycle()
    val c = MaterialTheme.colorScheme
    val queueCard: @Composable (Modifier) -> Unit = { m ->
        Surface(
            modifier = m,
            shape = RoundedCornerShape(28.dp),
            color = c.surfaceContainerLow,
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = tr("Queue", "Fila"),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = c.onSurface,
                    )
                    Spacer(Modifier.weight(1f))
                    if (state.jobs.isNotEmpty()) {
                        Text(
                            text = "${state.jobs.size}",
                            style = MaterialTheme.typography.labelLarge,
                            color = c.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (state.jobs.isEmpty()) {
                    Text(
                        text = tr("No jobs in the queue yet.", "Nenhum job na fila ainda."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.onSurfaceVariant,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.jobs.take(6).forEach { job ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp),
                                color = c.surfaceContainerHigh,
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = job.titleLabel,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = c.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (job.status == JobStatus.RUNNING && job.progress != null) {
                                            Spacer(Modifier.height(5.dp))
                                            LinearProgressIndicator(
                                                progress = { job.progress.coerceIn(0f, 1f) },
                                                modifier = Modifier.fillMaxWidth().height(4.dp),
                                                color = c.primary,
                                                trackColor = c.outlineVariant.copy(alpha = 0.4f),
                                            )
                                        }
                                    }
                                    Text(
                                        text = when (job.status) {
                                            JobStatus.RUNNING -> tr("running", "baixando")
                                            JobStatus.QUEUED -> tr("queued", "na fila")
                                            JobStatus.DONE -> tr("done", "pronto")
                                            JobStatus.FAILED -> tr("failed", "falhou")
                                            JobStatus.CANCELLED -> tr("cancelled", "cancelado")
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = when (job.status) {
                                            JobStatus.FAILED -> c.error
                                            JobStatus.RUNNING -> c.primary
                                            else -> c.onSurfaceVariant
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = onOpenQueue, modifier = Modifier.fillMaxWidth()) {
                        Text(tr("Open queue", "Abrir fila"), maxLines = 1)
                    }
                    Button(onClick = onPickZip, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(tr("Choose .zip", "Escolher .zip"), maxLines = 1)
                    }
                }
            }
        }
    }
    val consoleCard: @Composable (Modifier) -> Unit = { m ->
        Surface(
            modifier = m,
            shape = RoundedCornerShape(28.dp),
            color = c.surfaceContainerLow,
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = tr("Console", "Console"),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = c.onSurface,
                    )
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = onCopyConsole) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = tr("Copy console", "Copiar console"), tint = c.onSurfaceVariant, modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = onOpenConsole) {
                        Icon(Icons.Outlined.OpenInFull, contentDescription = tr("Expand console", "Expandir console"), tint = c.onSurfaceVariant, modifier = Modifier.size(20.dp))
                    }
                }
                Spacer(Modifier.height(4.dp))
                val lines = tail.takeLast(if (landscape) 9 else 7)
                if (lines.isEmpty()) {
                    Text(
                        text = tr("Waiting for the engine…", "Aguardando o motor…"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.onSurfaceVariant,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        lines.forEach { line ->
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = line.time,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = AccelaMono),
                                    color = c.onSurfaceVariant.copy(alpha = 0.7f),
                                )
                                Text(
                                    text = line.message,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = AccelaMono, fontSize = 10.5.sp, lineHeight = 14.sp),
                                    color = when (line.level) {
                                        LogLevel.ERROR -> c.error
                                        LogLevel.WARN -> c.tertiary
                                        else -> c.onSurfaceVariant
                                    },
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    if (landscape) {
        Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            queueCard(Modifier.weight(0.86f).fillMaxHeight())
            consoleCard(Modifier.weight(1.14f).fillMaxHeight())
        }
    } else {
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            queueCard(Modifier.fillMaxWidth().weight(0.8f))
            consoleCard(Modifier.fillMaxWidth().weight(1.2f))
        }
    }
}

@Composable
private fun AccelaCancelDialog(
    subject: String,
    update: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    com.tachibanalabs.accela.ui.components.AccelaDialog(
        title = if (update) tr("Cancel this update?", "Cancelar esta atualização?") else tr("Cancel this download?", "Cancelar este download?"),
        body = if (update) {
            // Same fact the controller reports: the game stays, half updated, until it is run again.
            tr(
                "$subject stays installed, but the update will be incomplete. Update it again to finish.",
                "$subject continua instalado, mas a atualização fica incompleta. Atualize de novo para terminar.",
            )
        } else {
            tr("Current progress for $subject will be lost. You can download it again later.", "O progresso atual de $subject será perdido. Você pode baixar de novo depois.")
        },
        confirmLabel = if (update) tr("Cancel update", "Cancelar atualização") else tr("Cancel download", "Cancelar download"),
        dismissLabel = if (update) tr("Keep updating", "Continuar atualizando") else tr("Keep downloading", "Continuar baixando"),
        destructive = true,
        icon = Icons.Outlined.Warning,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}
