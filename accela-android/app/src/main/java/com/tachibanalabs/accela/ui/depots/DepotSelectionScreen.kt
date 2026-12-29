@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.tachibanalabs.accela.ui.depots

import android.app.Application
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.toShape
import androidx.compose.ui.graphics.graphicsLayer
import com.tachibanalabs.accela.ui.components.TypingField
import com.tachibanalabs.accela.ui.components.PressDefaults
import com.tachibanalabs.accela.ui.components.pressScale
import com.tachibanalabs.accela.ui.theme.AccelaHaptic
import com.tachibanalabs.accela.ui.theme.LocalAccelaHaptics
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion
import com.tachibanalabs.accela.ui.theme.AccelaBody
import com.tachibanalabs.accela.ui.components.accelaTopInset
import com.tachibanalabs.accela.ui.state.DestinationState
import com.tachibanalabs.accela.util.StoragePaths
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.tachibanalabs.accela.R
import com.tachibanalabs.accela.ui.components.AccelaBackHeader
import com.tachibanalabs.accela.ui.components.AccelaButton
import com.tachibanalabs.accela.ui.components.AccelaButtonStyle
import com.tachibanalabs.accela.ui.components.AccelaDialog
import com.tachibanalabs.accela.ui.components.AccelaSnackbarHost
import com.tachibanalabs.accela.ui.components.EmptyState
import com.tachibanalabs.accela.ui.components.LainGif
import com.tachibanalabs.accela.ui.components.StatusBadge
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.EngineCopy
import com.tachibanalabs.accela.ui.stage.PalcoBridge
import com.tachibanalabs.accela.ui.stage.PalcoDepotChip
import com.tachibanalabs.accela.ui.stage.PalcoDepotSelection
import com.tachibanalabs.accela.ui.stage.formatBytes
import com.tachibanalabs.accela.ui.stage.formatCount
import com.tachibanalabs.accela.ui.stage.monogramFor
import com.tachibanalabs.accela.ui.theme.AccelaMono
import com.tachibanalabs.accela.ui.theme.DepotItemShape
import com.tachibanalabs.accela.ui.theme.LocalAccelaColors
import com.tachibanalabs.accela.ui.theme.PillShape
import com.tachibanalabs.accela.ui.theme.StatusTone
import com.tachibanalabs.accela.ui.state.AccelaRuntime
import com.tachibanalabs.accela.ui.theme.WindowShape
import com.tachibanalabs.accela.ui.theme.eyebrowSmall
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * **Seleção de depots** — parity with the desktop `DepotSelectionDialog` plus the smart
 * pre-selection and destination picker (DESIGN_SPEC §10.3).
 *
 * Plug into the shell's NavHost (route `"depots"` / `"depots/{jobId}"`):
 * ```kotlin
 * DepotSelectionRoute(
 *     jobId = "1002300",                    // AppID with a saved manifest; default = recent zip
 *     onConfirm = { result -> controller.enqueue(result) }, // enqueues selected depots
 *     onCancel = { nav.popBackStack() },
 *     onOpenSettings = { nav.navigate("settings") },
 *     onPickZip = { pickZipLauncher.launch(arrayOf("application/zip")) },
 * )
 * ```
 * Depots and sizes come from the zip and from Steam ([ZipDepotJobSource]); the `1002300.zip` demo
 * only appears in previews and builds without a real engine.
 *
 * While open, the selected depots are mirrored to the Palco (`PalcoBridge.depotSelection`) so the
 * second screen shows the game + marked depots + total, as specified.
 */
@Composable
fun DepotSelectionRoute(
    modifier: Modifier = Modifier,
    jobId: String? = null,
    controller: DepotSelectionController? = null,
    onConfirm: ((DepotSelectionResult) -> Unit)? = null,
    onCancel: (() -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
    onPickZip: (() -> Unit)? = null,
    snackbarHostState: SnackbarHostState? = null,
    contentInsets: Boolean = false,
    destinationRoot: String = StoragePaths.defaultDestination(),
    destination: DestinationState = DestinationState(),
    freeBytes: Long? = null,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val ownsController = controller == null
    val inspection = LocalInspectionMode.current
    val ctrl = controller ?: remember {
        val app = if (inspection) null else (context.applicationContext as? Application)?.let(AccelaRuntime::shared)
        DepotSelectionController(
            // Demo depots only where there is no engine that could download them.
            source = app?.takeIf { it.engine.capabilities.realEngine }?.let(::ZipDepotJobSource) ?: DemoDepotJobSource(),
            destinationRoot = destinationRoot,
            freeBytes = freeBytes,
        )
    }
    val state by ctrl.state.collectAsStateWithLifecycle()
    val internalSnackbar = remember { SnackbarHostState() }
    val snackbar = snackbarHostState ?: internalSnackbar
    var showEditDestination by remember { mutableStateOf(false) }
    var confirmedResult by remember { mutableStateOf<DepotSelectionResult?>(null) }

    LaunchedEffect(ctrl, destinationRoot, destination, freeBytes) {
        if (ownsController) ctrl.setDestination(destinationRoot, destination, freeBytes)
    }
    LaunchedEffect(ctrl, jobId) {
        if (ownsController || state.job == null) ctrl.load(jobId)
    }
    DisposableEffect(ctrl) {
        onDispose {
            if (ownsController) ctrl.release()
            PalcoBridge.clearDepotSelection()
        }
    }
    // Collect controller events (confirmed / messages) → callbacks + snackbar.
    LaunchedEffect(ctrl) {
        ctrl.events.collectLatest { event ->
            when (event) {
                is DepotEvent.Confirmed -> {
                    confirmedResult = event.result
                    PalcoBridge.clearDepotSelection()
                    if (onConfirm != null) {
                        onConfirm(event.result)
                    } else {
                        snackbar.showSnackbar(
                            tr(
                                "Queue: ${EngineCopy.contentCount(event.result.selectedDepotIds.size)} from ${event.result.gameName} · ${state.selectedSizeLabel}",
                                "Fila: ${EngineCopy.contentCount(event.result.selectedDepotIds.size)} de ${event.result.gameName} · ${state.selectedSizeLabel}",
                            ),
                        )
                    }
                }
                is DepotEvent.Message -> snackbar.showSnackbar(event.text)
            }
        }
    }
    // Mirror the live selection to the Palco (2nd screen: game + marked depots + total).
    LaunchedEffect(state.job?.jobId, state.selectedIds, state.selectedBytes, state.loading) {
        val job = state.job
        if (job != null && !state.loading && state.error == null && confirmedResult == null) {
            PalcoBridge.showDepotSelection(
                PalcoDepotSelection(
                    gameName = job.gameName,
                    appId = job.appId.takeIf { it.isNotBlank() },
                    headerUrl = job.headerUrl,
                    selected = state.selectedDepots.map { d ->
                        PalcoDepotChip(
                            id = d.id,
                            sizeBytes = d.sizeBytes,
                            caption = listOf(d.osLabel, d.languageLabel).filter { it.isNotBlank() }.joinToString(" · "),
                        )
                    },
                    totalDepots = job.depots.size,
                    totalBytes = state.selectedBytes,
                    awaitingConfirmation = true,
                ),
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .then(
                if (contentInsets) {
                    Modifier.windowInsetsPadding(WindowInsets.safeDrawing)
                } else {
                    // The shell renders routes edge-to-edge; Depots is full-screen (no dock), so it
                    // owns both insets: header clears the status bar, bottom clears the gesture bar.
                    Modifier.accelaTopInset().navigationBarsPadding()
                },
            ),
    ) {
        val phase = when {
            state.loading -> 0
            state.error != null || state.job == null -> 1
            else -> 2
        }
        val reducedMotion = rememberReducedMotion()
        AnimatedContent(
            targetState = phase,
            transitionSpec = {
                if (reducedMotion) {
                    fadeIn(tween(90)) togetherWith fadeOut(tween(60))
                } else {
                    (fadeIn(tween(260, delayMillis = 60)) + scaleIn(initialScale = 0.96f, animationSpec = spring(dampingRatio = 0.86f, stiffness = 380f))) togetherWith
                        (fadeOut(tween(140)) + scaleOut(targetScale = 1.02f))
                }
            },
            label = "depot-phase",
        ) { shownPhase ->
        when {
            shownPhase == 0 -> DepotLoadingState(onCancel = onCancel)
            shownPhase == 1 && state.error != null -> DepotErrorState(
                message = state.error ?: tr("Couldn't list the game's content.", "Não foi possível listar o conteúdo do jogo."),
                onBack = onCancel,
                onRetry = { ctrl.retry() },
                onPickZip = onPickZip,
            )
            shownPhase == 1 || state.job == null -> DepotErrorState(
                message = tr("No game open.", "Nenhum jogo aberto."),
                onBack = onCancel,
                onRetry = { ctrl.load(jobId) },
                onPickZip = onPickZip,
            )
            else -> {
                val job = state.job!!
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val landscape = maxWidth > maxHeight
                    if (landscape) {
                        DepotLandscape(
                            state = state,
                            job = job,
                            onBack = { onCancel?.invoke() },
                            onToggle = ctrl::toggle,
                            onApplyRecommended = ctrl::applyRecommended,
                            onClear = ctrl::clearSelection,
                            onShowOthers = ctrl::setShowOthers,
                            onEditDestination = { showEditDestination = true },
                            onOpenSettings = onOpenSettings,
                            onConfirm = ctrl::confirm,
                        )
                    } else {
                        DepotPortrait(
                            state = state,
                            job = job,
                            onBack = { onCancel?.invoke() },
                            onToggle = ctrl::toggle,
                            onApplyRecommended = ctrl::applyRecommended,
                            onClear = ctrl::clearSelection,
                            onShowOthers = ctrl::setShowOthers,
                            onEditDestination = { showEditDestination = true },
                            onOpenSettings = onOpenSettings,
                            onConfirm = ctrl::confirm,
                        )
                    }
                }
            }
        }
        }
        if (snackbarHostState == null) {
            AccelaSnackbarHost(
                hostState = internalSnackbar,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = if (state.job != null && state.error == null) 130.dp else 12.dp),
            )
        }
        if (showEditDestination && state.job != null) {
            DestinationEditDialog(
                currentFolder = state.folderName,
                root = StoragePaths.displayPath(state.destinationRoot),
                fallbackId = state.job?.appId,
                onDismiss = { showEditDestination = false },
                onSave = { raw ->
                    ctrl.applyFolderName(raw)
                    showEditDestination = false
                },
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// States
// ---------------------------------------------------------------------------------------------

@Composable
private fun DepotLoadingState(onCancel: (() -> Unit)?) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        AccelaBackHeader(title = tr("Game content", "Conteúdo do jogo"), onBack = { onCancel?.invoke() })
        Column(
            modifier = Modifier.fillMaxWidth().weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            androidx.compose.material3.LoadingIndicator(color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(14.dp))
            Text(
                text = tr("Reading the zip…", "Lendo o zip…"),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = tr(
                    "ACCELA lists what's inside and recommends what to install on this device.",
                    "O ACCELA lista o que tem dentro e recomenda o que instalar neste aparelho.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun DepotErrorState(
    message: String,
    onBack: (() -> Unit)?,
    onRetry: () -> Unit,
    onPickZip: (() -> Unit)?,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        AccelaBackHeader(title = tr("Game content", "Conteúdo do jogo"), onBack = { onBack?.invoke() })
        Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            EmptyState(
                gifRes = R.raw.downloading_lain6,
                title = tr("The engine could not read the zip", "O motor não conseguiu ler o zip"),
                body = message,
                gifHeight = 140.dp,
                action = {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AccelaButton(text = tr("Try again", "Tentar de novo"), onClick = onRetry, icon = Icons.Rounded.Refresh, style = AccelaButtonStyle.PRIMARY)
                        if (onPickZip != null) {
                            AccelaButton(text = tr("Pick another zip", "Escolher outro zip"), onClick = onPickZip, style = AccelaButtonStyle.TONAL)
                        }
                    }
                },
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Portrait
// ---------------------------------------------------------------------------------------------

@Composable
private fun DepotPortrait(
    state: DepotSelectionUiState,
    job: DepotJob,
    onBack: () -> Unit,
    onToggle: (String) -> Unit,
    onApplyRecommended: () -> Unit,
    onClear: () -> Unit,
    onShowOthers: (Boolean) -> Unit,
    onEditDestination: () -> Unit,
    onOpenSettings: (() -> Unit)?,
    onConfirm: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(8.dp))
        AccelaBackHeader(
            title = tr("Game content", "Conteúdo do jogo"),
            onBack = onBack,
            actions = {
                StatusBadge(
                    text = state.selectedCountLabel,
                    tone = if (state.selectedIds.isEmpty()) StatusTone.WARNING else StatusTone.ROSE,
                )
            },
        )
        Spacer(Modifier.height(10.dp))
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            item(key = "hero") { DepotHeroCard(job = job, compact = false) }
            item(key = "recommendation") {
                RecommendationStrip(
                    state = state,
                    onApplyRecommended = onApplyRecommended,
                    onClear = onClear,
                )
            }
            if (state.baseDepots.isNotEmpty()) {
                item(key = "base_header") { DepotSectionHeader(label = tr("Base game", "Jogo base"), count = state.baseDepots.size) }
                items(state.baseDepots, key = { "base_${it.id}" }) { depot ->
                    DepotCard(
                        depot = depot,
                        selected = depot.id in state.selectedIds,
                        recommended = depot.id in state.recommendedIds,
                        onToggle = { onToggle(depot.id) },
                    )
                }
            }
            if (state.dlcDepots.isNotEmpty()) {
                item(key = "dlc_header") { DepotSectionHeader(label = tr("DLC & extras", "DLC e extras"), count = state.dlcDepots.size) }
                items(state.dlcDepots, key = { "dlc_${it.id}" }) { depot ->
                    DepotCard(
                        depot = depot,
                        selected = depot.id in state.selectedIds,
                        recommended = false,
                        onToggle = { onToggle(depot.id) },
                    )
                }
            }
            if (state.otherDepots.isNotEmpty()) {
                item(key = "others_toggle") {
                    OthersToggle(
                        count = state.otherDepots.size,
                        expanded = state.showOthers,
                        onToggle = { onShowOthers(!state.showOthers) },
                    )
                }
                if (state.showOthers) {
                    items(state.otherDepots, key = { "other_${it.id}" }) { depot ->
                        DepotCard(
                            depot = depot,
                            selected = depot.id in state.selectedIds,
                            recommended = false,
                            onToggle = { onToggle(depot.id) },
                        )
                    }
                }
            }
            if (state.warnings.isNotEmpty()) {
                item(key = "warnings") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        state.warnings.forEach { w ->
                            StatusBadge(text = w, tone = StatusTone.WARNING, icon = Icons.Rounded.AutoAwesome)
                        }
                    }
                }
            }
        }
        DepotBottomBar(
            state = state,
            onEditDestination = onEditDestination,
            onOpenSettings = onOpenSettings,
            onConfirm = onConfirm,
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Landscape (2 panes: list + sticky summary; mockup 11 layout language)
// ---------------------------------------------------------------------------------------------

@Composable
private fun DepotLandscape(
    state: DepotSelectionUiState,
    job: DepotJob,
    onBack: () -> Unit,
    onToggle: (String) -> Unit,
    onApplyRecommended: () -> Unit,
    onClear: () -> Unit,
    onShowOthers: (Boolean) -> Unit,
    onEditDestination: () -> Unit,
    onOpenSettings: (() -> Unit)?,
    onConfirm: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 8.dp)) {
        AccelaBackHeader(
            title = tr("Game content", "Conteúdo do jogo"),
            onBack = onBack,
            actions = {
                StatusBadge(
                    text = state.selectedCountLabel,
                    tone = if (state.selectedIds.isEmpty()) StatusTone.WARNING else StatusTone.ROSE,
                )
            },
        )
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth().weight(1f),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            LazyColumn(
                modifier = Modifier.weight(1.25f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 12.dp),
            ) {
                item(key = "hero") { DepotHeroCard(job = job, compact = true) }
                item(key = "recommendation") {
                    RecommendationStrip(state = state, onApplyRecommended = onApplyRecommended, onClear = onClear)
                }
                if (state.baseDepots.isNotEmpty()) {
                    item(key = "base_header") { DepotSectionHeader(label = tr("Base game", "Jogo base"), count = state.baseDepots.size) }
                    items(state.baseDepots, key = { "base_${it.id}" }) { depot ->
                        DepotCard(
                            depot = depot,
                            selected = depot.id in state.selectedIds,
                            recommended = depot.id in state.recommendedIds,
                            onToggle = { onToggle(depot.id) },
                        )
                    }
                }
                if (state.dlcDepots.isNotEmpty()) {
                    item(key = "dlc_header") { DepotSectionHeader(label = tr("DLC & extras", "DLC e extras"), count = state.dlcDepots.size) }
                    items(state.dlcDepots, key = { "dlc_${it.id}" }) { depot ->
                        DepotCard(
                            depot = depot,
                            selected = depot.id in state.selectedIds,
                            recommended = false,
                            onToggle = { onToggle(depot.id) },
                        )
                    }
                }
                if (state.otherDepots.isNotEmpty()) {
                    item(key = "others_toggle") {
                        OthersToggle(
                            count = state.otherDepots.size,
                            expanded = state.showOthers,
                            onToggle = { onShowOthers(!state.showOthers) },
                        )
                    }
                    if (state.showOthers) {
                        items(state.otherDepots, key = { "other_${it.id}" }) { depot ->
                            DepotCard(
                                depot = depot,
                                selected = depot.id in state.selectedIds,
                                recommended = false,
                                onToggle = { onToggle(depot.id) },
                            )
                        }
                    }
                }
            }
            DepotSummaryPanel(
                state = state,
                onEditDestination = onEditDestination,
                onOpenSettings = onOpenSettings,
                onConfirm = onConfirm,
                onApplyRecommended = onApplyRecommended,
                onClear = onClear,
                modifier = Modifier.width(310.dp).fillMaxHeight(),
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Hero / recommendation / sections
// ---------------------------------------------------------------------------------------------

@Composable
private fun DepotHeroCard(job: DepotJob, compact: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val extra = LocalAccelaColors.current
    val shape = RoundedCornerShape(24.dp)
    var coverFailed by remember(job.headerUrl) { mutableStateOf(false) }
    val context = LocalContext.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (compact) 128.dp else 150.dp)
            .clip(shape)
            .background(scheme.surfaceContainerLow),
    ) {
        val url = job.headerUrl
        if (!url.isNullOrBlank() && !coverFailed) {
            AsyncImage(
                model = remember(url, context) { ImageRequest.Builder(context).data(url).crossfade(280).build() },
                contentDescription = tr("Cover of ${job.gameName}", "Capa de ${job.gameName}"),
                contentScale = ContentScale.Crop,
                onError = { coverFailed = true },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            // Hand-made fallback: Lain 8 frame + monogram + dither glow (never a generic folder icon).
            Box(
                modifier = Modifier.fillMaxSize().background(
                    Brush.linearGradient(listOf(scheme.primaryContainer.copy(alpha = 0.55f), scheme.surfaceContainerHigh, Color.Black)),
                ),
            ) {
                // Lain 8 first frame via the shared GIF composable (painterResource does not
                // accept raw GIF resources and would crash the fallback path).
                LainGif(
                    gifRes = R.raw.downloading_lain8,
                    contentScale = ContentScale.Crop,
                    alpha = 0.38f,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(if (compact) 58.dp else 68.dp)
                        .clip(MaterialShapes.Cookie9Sided.toShape())
                        .background(scheme.surfaceContainerHigh.copy(alpha = 0.92f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = monogramFor(job.gameName),
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Black),
                        color = scheme.primaryFixedDim,
                    )
                }
            }
        }
        // Scrim for legibility over any Steam header.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.10f),
                        0.45f to Color.Black.copy(alpha = 0.35f),
                        1f to Color.Black.copy(alpha = 0.92f),
                    ),
                ),
        )
        Column(
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = job.gameName,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold, fontSize = if (compact) 21.sp else 24.sp, lineHeight = if (compact) 25.sp else 28.sp),
                color = Color(0xFFF5E9ED),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = buildList {
                    job.appId.takeIf { it.isNotBlank() }?.let { add("AppID $it") }
                    add(EngineCopy.itemCount(job.depots.size))
                    if (job.totalBytes > 0L) add(formatBytes(job.totalBytes))
                }.joinToString(" · "),
                style = TextStyle(fontFamily = AccelaMono, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 15.sp, fontFeatureSettings = "tnum"),
                color = Color(0xFFCBB3BA),
                maxLines = 1,
            )
        }
        // Zip file name on the hero (raw file name → monospace data inside an M3E chip).
        Surface(
            modifier = Modifier.align(Alignment.TopStart).padding(10.dp).widthIn(max = 260.dp),
            shape = PillShape,
            color = Color.Black.copy(alpha = 0.55f),
            contentColor = Color(0xFFF5E9ED),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Rounded.FolderZip, contentDescription = null, modifier = Modifier.size(14.dp))
                Text(
                    text = job.zipName ?: job.jobId,
                    style = TextStyle(fontFamily = AccelaMono, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp, fontFeatureSettings = "tnum"),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun RecommendationStrip(
    state: DepotSelectionUiState,
    onApplyRecommended: () -> Unit,
    onClear: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalAccelaHaptics.current
    val canApply = state.selectedIds != state.recommendedIds
    val canClear = state.selectedIds.isNotEmpty()
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = scheme.surfaceContainerLow,
    ) {
        Column(modifier = Modifier.animateContentSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier.size(40.dp).clip(MaterialShapes.Sunny.toShape()).background(scheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = scheme.onPrimaryContainer, modifier = Modifier.size(20.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Recommended for Android", "Recomendado para Android"),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface,
                    )
                    Text(
                        text = tr("Windows + PT/EN · base game, no DLC or other OSes", "Windows + PT/EN · jogo base, sem DLC nem outros SOs"),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 2,
                    )
                }
            }
            if (canApply || canClear) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (canApply) {
                        FilledTonalButton(
                            onClick = {
                                haptics.perform(AccelaHaptic.Confirm)
                                onApplyRecommended()
                            },
                            shape = if (canClear) DepotLeading else PillShape,
                            modifier = Modifier.weight(1.3f).height(44.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr("Apply recommended", "Aplicar recomendados"), maxLines = 1)
                        }
                    }
                    if (canClear) {
                        OutlinedButton(
                            onClick = {
                                haptics.perform(AccelaHaptic.Tap)
                                onClear()
                            },
                            shape = if (canApply) DepotTrailing else PillShape,
                            modifier = Modifier.weight(0.7f).height(44.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                        ) { Text(tr("Clear", "Limpar"), maxLines = 1) }
                    }
                }
            }
        }
    }
}

private val DepotLeading = RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp, topEnd = 6.dp, bottomEnd = 6.dp)
private val DepotTrailing = RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp, topEnd = 22.dp, bottomEnd = 22.dp)

@Composable
private fun DepotSectionHeader(label: String, count: Int) {
    // M3E list subheader: sentence-case title + a tonal count badge (no `+ //`, no hairline).
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp, start = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.primary,
        )
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun OthersToggle(count: Int, expanded: Boolean, onToggle: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val extra = LocalAccelaColors.current
    val haptics = LocalAccelaHaptics.current
    val chevron by animateFloatAsState(if (expanded) 180f else 0f, spring(dampingRatio = 0.7f, stiffness = 400f), label = "others-chevron")
    Surface(
        onClick = {
            haptics.perform(AccelaHaptic.Expand)
            onToggle()
        },
        modifier = Modifier.fillMaxWidth().semantics {
            contentDescription = if (expanded) {
                tr("Hide not recommended", "Ocultar não recomendados")
            } else {
                tr("Show not recommended", "Mostrar não recomendados")
            }
        },
        shape = RoundedCornerShape(20.dp),
        color = scheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp).graphicsLayer { rotationZ = chevron },
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (expanded) {
                        tr("Hide not recommended", "Ocultar não recomendados")
                    } else {
                        tr("Show not recommended ($count)", "Mostrar não recomendados ($count)")
                    },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.onSurface,
                )
                Text(
                    text = tr(
                        "Other OSes / languages and blacklist — select manually if needed",
                        "Outros SOs / idiomas e blacklist — marque manualmente se precisar",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Depot card + checkbox
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DepotCard(
    depot: DepotUi,
    selected: Boolean,
    recommended: Boolean,
    onToggle: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val extra = LocalAccelaColors.current
    val container by animateColorAsState(
        targetValue = if (selected) scheme.primaryContainer.copy(alpha = 0.24f) else scheme.surfaceContainerLow,
        animationSpec = tween(200),
        label = "depot_bg",
    )
    val border by animateColorAsState(
        targetValue = if (selected) scheme.primary.copy(alpha = 0.68f) else Color.Transparent,
        animationSpec = tween(200),
        label = "depot_border",
    )
    val haptics = LocalAccelaHaptics.current
    val corner by animateDpAsState(if (selected) 26.dp else 16.dp, spring(dampingRatio = 0.6f, stiffness = 420f), label = "depot_corner")
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = {
            haptics.perform(if (selected) AccelaHaptic.Tap else AccelaHaptic.Select)
            onToggle()
        },
        interactionSource = interaction,
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(interaction, PressDefaults.Card)
            .semantics {
                contentDescription = tr(
                    "Content ${depot.id}${if (selected) ", selected" else ""}",
                    "Conteúdo ${depot.id}${if (selected) ", selecionado" else ""}",
                )
            },
        shape = RoundedCornerShape(corner),
        color = container,
        border = BorderStroke(1.dp, border),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            DepotCheckbox(checked = selected)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Text(
                        text = EngineCopy.contentLabel(depot.id),
                        style = TextStyle(fontFamily = AccelaMono, fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 18.sp, fontFeatureSettings = "tnum"),
                        color = scheme.onSurface,
                        maxLines = 1,
                    )
                    if (recommended) {
                        StatusBadge(text = tr("Recommended", "Recomendado"), tone = StatusTone.TEAL, icon = Icons.Rounded.Check)
                    } else if (DepotPreselect.isBlocked(depot)) {
                        StatusBadge(text = tr("ACCELA blacklist", "Blacklist ACCELA"), tone = StatusTone.WARNING)
                    } else if (depot.isDlc) {
                        StatusBadge(text = "DLC", tone = StatusTone.ROSE)
                    }
                }
                val description = EngineCopy.contentDescription(depot.description)
                if (description.isNotBlank()) {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, lineHeight = 17.sp),
                        color = scheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(2.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    DepotTag(text = depot.osLabel, tone = if (depot.isWindowsLike) StatusTone.TEAL else StatusTone.WARNING)
                    DepotTag(text = depot.languageLabel, tone = if (depot.isPreferredLanguage) StatusTone.NEUTRAL else StatusTone.WARNING)
                    DepotTag(text = depot.sizeLabel, tone = StatusTone.ROSE, mono = true)
                }
                val meta = buildList {
                    manifestFingerprint(depot.manifestId)?.let { add("manifest $it") }
                    depot.fileCount?.let { add(formatCount(it, tr("file", "arquivo"), tr("files", "arquivos"))) }
                    depot.dlcAppId?.takeIf { it.isNotBlank() }?.let { add("DLC appid $it") }
                }.joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = TextStyle(fontFamily = AccelaMono, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp, fontFeatureSettings = "tnum"),
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun DepotTag(text: String, tone: StatusTone, mono: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    val extra = LocalAccelaColors.current
    val color = tone.color(scheme, extra)
    val container = tone.container(scheme, extra)
    Row(
        modifier = Modifier
            .clip(PillShape)
            .background(container)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (!mono) {
            Box(
                modifier = Modifier
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(color),
            )
        }
        Text(
            text = text,
            style = TextStyle(
                fontFamily = if (mono) AccelaMono else MaterialTheme.typography.labelSmall.fontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.5.sp,
                lineHeight = 14.sp,
                letterSpacing = if (mono) 0.2.sp else 0.1.sp,
                fontFeatureSettings = if (mono) "tnum" else null,
            ),
            color = scheme.onSurface,
            maxLines = 1,
        )
    }
}

/** M3 checkbox (the row itself is the click target, so the box is display-only). */
@Composable
private fun DepotCheckbox(checked: Boolean, modifier: Modifier = Modifier) {
    androidx.compose.material3.Checkbox(
        checked = checked,
        onCheckedChange = null,
        modifier = modifier.semantics { contentDescription = if (checked) tr("Selected", "Selecionado") else tr("Not selected", "Não selecionado") },
    )
}

// ---------------------------------------------------------------------------------------------
// Bottom bar (portrait) / summary panel (landscape)
// ---------------------------------------------------------------------------------------------

@Composable
private fun DestinationRow(
    state: DepotSelectionUiState,
    onEditDestination: () -> Unit,
    onOpenSettings: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val extra = LocalAccelaColors.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(scheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = scheme.onSecondaryContainer, modifier = Modifier.size(18.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = state.destination.label?.takeIf { state.destination.removable }
                    ?.let { tr("Saving to $it", "Salvando em $it") } ?: tr("Saving to", "Salvando em"),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
            )
            Text(
                text = StoragePaths.displayPath(state.destinationPath),
                style = TextStyle(fontFamily = AccelaMono, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 15.sp, fontFeatureSettings = "tnum"),
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
        }
        val haptics = LocalAccelaHaptics.current
        FilledTonalIconButton(
            onClick = {
                haptics.perform(AccelaHaptic.Expand)
                onEditDestination()
            },
            shapes = IconButtonDefaults.shapes(),
            modifier = Modifier.size(44.dp),
        ) {
            Icon(Icons.Rounded.Edit, contentDescription = tr("Change destination", "Alterar destino"), modifier = Modifier.size(20.dp))
        }
        if (onOpenSettings != null) {
            IconButton(
                onClick = {
                    haptics.perform(AccelaHaptic.Tap)
                    onOpenSettings()
                },
                shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.size(44.dp),
            ) {
                Icon(Icons.Rounded.Settings, contentDescription = tr("Settings", "Ajustes"), tint = scheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun TotalsLine(state: DepotSelectionUiState, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val extra = LocalAccelaColors.current
    val mono = TextStyle(fontFamily = AccelaMono, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, fontFeatureSettings = "tnum")
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = tr(
                    "Total: ${EngineCopy.itemCount(state.selectedIds.size)} · ${state.selectedSizeLabel}",
                    "Total: ${EngineCopy.itemCount(state.selectedIds.size)} · ${state.selectedSizeLabel}",
                ),
                style = mono.copy(fontWeight = FontWeight.Bold),
                color = if (state.selectedIds.isEmpty()) extra.warning else scheme.onSurface,
                maxLines = 1,
            )
            state.freeBytes?.let { free ->
                Text(
                    text = tr("free ${formatBytes(free)}", "livre ${formatBytes(free)}"),
                    style = mono,
                    color = extra.dimText,
                    maxLines = 1,
                )
            }
        }
        state.spaceWarning?.let { warning ->
            Text(
                text = warning,
                style = MaterialTheme.typography.bodySmall,
                color = extra.warning,
                maxLines = 2,
            )
        }
    }
}

@Composable
private fun ConfirmButton(
    state: DepotSelectionUiState,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalAccelaHaptics.current
    val count = state.selectedIds.size
    val label = when {
        state.confirming -> tr("Starting…", "Iniciando…")
        count == 0 -> tr("Select the content", "Selecione o conteúdo")
        else -> tr("Download content", "Baixar conteúdo") + if (state.selectedBytes > 0L) " · ${state.selectedSizeLabel}" else ""
    }
    Button(
        onClick = {
            haptics.perform(AccelaHaptic.Confirm)
            onConfirm()
        },
        enabled = state.canConfirm,
        shapes = ButtonDefaults.shapes(),
        modifier = modifier.height(58.dp),
    ) {
        AnimatedContent(
            targetState = state.confirming to label,
            contentKey = { it.first },
            transitionSpec = { (fadeIn(tween(200)) + scaleIn(initialScale = 0.9f)) togetherWith fadeOut(tween(100)) },
            label = "depot-confirm",
        ) { (confirming, text) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (confirming) {
                    androidx.compose.material3.LoadingIndicator(modifier = Modifier.size(24.dp), color = MaterialTheme.colorScheme.onPrimary)
                } else {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(10.dp))
                Text(text, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun DepotBottomBar(
    state: DepotSelectionUiState,
    onEditDestination: () -> Unit,
    onOpenSettings: (() -> Unit)?,
    onConfirm: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val extra = LocalAccelaColors.current
    Surface(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        shape = RoundedCornerShape(28.dp),
        color = scheme.surfaceContainer,
        shadowElevation = 8.dp,
    ) {
        Column(
            modifier = Modifier.animateContentSize().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DestinationRow(state = state, onEditDestination = onEditDestination, onOpenSettings = onOpenSettings)
            TotalsLine(state = state)
            ConfirmButton(state = state, onConfirm = onConfirm, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun DepotSummaryPanel(
    state: DepotSelectionUiState,
    onEditDestination: () -> Unit,
    onOpenSettings: (() -> Unit)?,
    onConfirm: () -> Unit,
    onApplyRecommended: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val extra = LocalAccelaColors.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        color = scheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = tr("Summary", "Resumo"),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.primary,
            )
            Text(
                text = state.job?.gameName ?: "—",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 24.sp),
                color = scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = state.selectedCountLabel,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = if (state.selectedIds.isEmpty()) extra.warning else scheme.primaryFixedDim,
            )
            if (state.selectedDepots.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    state.selectedDepots.forEach { d ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = EngineCopy.contentLabel(d.id),
                                style = TextStyle(fontFamily = AccelaMono, fontWeight = FontWeight.Medium, fontSize = 12.sp, fontFeatureSettings = "tnum"),
                                color = scheme.onSurface,
                                maxLines = 1,
                            )
                            Text(
                                text = d.sizeLabel,
                                style = TextStyle(fontFamily = AccelaMono, fontWeight = FontWeight.Medium, fontSize = 12.sp, fontFeatureSettings = "tnum"),
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = tr(
                        "Nothing selected. Use “Apply recommended” or choose the content yourself.",
                        "Nada marcado. Use “Aplicar recomendados” ou marque o conteúdo manualmente.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(extra.hairline))
            DestinationRow(state = state, onEditDestination = onEditDestination, onOpenSettings = onOpenSettings)
            TotalsLine(state = state)
            state.warnings.forEach { w ->
                Text(
                    text = "· $w",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.warning,
                )
            }
            Spacer(Modifier.weight(1f))
            ConfirmButton(state = state, onConfirm = onConfirm, modifier = Modifier.fillMaxWidth())
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TextButton(
                    onClick = onApplyRecommended,
                    enabled = state.selectedIds != state.recommendedIds,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                ) {
                    Text(tr("Apply recommended", "Aplicar recomendados"), style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
                }
                TextButton(
                    onClick = onClear,
                    enabled = state.selectedIds.isNotEmpty(),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                ) {
                    Text(tr("Clear", "Limpar"), style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Destination edit dialog
// ---------------------------------------------------------------------------------------------

@Composable
private fun DestinationEditDialog(
    currentFolder: String,
    root: String,
    fallbackId: String?,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var draft by remember(currentFolder) { mutableStateOf(currentFolder) }
    AccelaDialog(
        title = tr("Change destination", "Alterar destino"),
        body = tr(
            "The game folder inside $root. Invalid characters are removed; if it stays empty, we use Jogo_${fallbackId ?: "accela"}.",
            "A pasta do jogo dentro de $root. Caracteres inválidos são removidos; se ficar vazio, usamos Jogo_${fallbackId ?: "accela"}.",
        ),
        confirmLabel = tr("Save", "Salvar"),
        onConfirm = { onSave(draft) },
        dismissLabel = tr("Cancel", "Cancelar"),
        onDismiss = onDismiss,
        extraContent = {
            TypingField { typing ->
                androidx.compose.material3.OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.take(80) },
                    modifier = typing.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(tr("Game folder", "Pasta do jogo")) },
                    supportingText = {
                        Text(
                            text = "${root.trimEnd('/')}/${sanitizeGameFolder(draft, fallbackId)}",
                            style = TextStyle(fontFamily = AccelaMono, fontSize = 12.sp),
                            maxLines = 1,
                            overflow = TextOverflow.MiddleEllipsis,
                        )
                    },
                    shape = RoundedCornerShape(18.dp),
                    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        focusedLabelColor = MaterialTheme.colorScheme.primary,
                        cursorColor = MaterialTheme.colorScheme.primary,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                )
            }
        },
    )
}
