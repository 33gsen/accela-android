@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.tachibanalabs.accela.ui.hubcap

import com.tachibanalabs.accela.ui.components.expressiveClickable
import com.tachibanalabs.accela.ui.components.pressScale
import com.tachibanalabs.accela.ui.components.PressDefaults
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import com.tachibanalabs.accela.ui.components.ContainerTransform
import com.tachibanalabs.accela.ui.components.LocalTabActive
import com.tachibanalabs.accela.ui.components.LockTabSwipe
import com.tachibanalabs.accela.ui.components.HideDock
import com.tachibanalabs.accela.ui.components.OnTabReselect
import com.tachibanalabs.accela.ui.components.dockPadding
import com.tachibanalabs.accela.ui.components.rememberOriginTracker
import com.tachibanalabs.accela.ui.theme.AccelaMotion
import com.tachibanalabs.accela.ui.components.accelaTopInset
import com.tachibanalabs.accela.ui.components.isSingleScreen
import com.tachibanalabs.accela.ui.components.ScrollCenteredColumn
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import com.tachibanalabs.accela.data.steamHeaderUrl
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.SubcomposeAsyncImage
import coil3.compose.SubcomposeAsyncImageContent
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.tachibanalabs.accela.R
import com.tachibanalabs.accela.ui.components.AccelaButton
import com.tachibanalabs.accela.ui.components.AccelaButtonStyle
import com.tachibanalabs.accela.ui.components.AccelaCard
import com.tachibanalabs.accela.ui.components.AccelaChip
import com.tachibanalabs.accela.ui.components.AccelaDialog
import com.tachibanalabs.accela.ui.components.AccelaDot
import com.tachibanalabs.accela.ui.components.AccelaLoadingLine
import com.tachibanalabs.accela.ui.components.AccelaPill
import com.tachibanalabs.accela.ui.components.AccelaProgressBar
import com.tachibanalabs.accela.ui.components.AccelaScreenHeader
import com.tachibanalabs.accela.ui.components.AccelaSearchField
import com.tachibanalabs.accela.ui.components.AccelaSecretField
import com.tachibanalabs.accela.ui.components.AccelaSegmented
import com.tachibanalabs.accela.ui.components.AccelaSmallIconButton
import com.tachibanalabs.accela.ui.components.EmptyState
import com.tachibanalabs.accela.ui.components.Hairline
import com.tachibanalabs.accela.ui.components.LainGif
import com.tachibanalabs.accela.ui.components.LainGifs
import com.tachibanalabs.accela.ui.components.LainTile
import com.tachibanalabs.accela.ui.components.MiniProgressBar
import com.tachibanalabs.accela.ui.components.CaptionLabel
import com.tachibanalabs.accela.ui.components.SettingSwitchRow
import com.tachibanalabs.accela.ui.components.StatusBadge
import com.tachibanalabs.accela.ui.components.copyText
import com.tachibanalabs.accela.ui.components.tonalPlaceholder
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.stage.CompanionScreen
import com.tachibanalabs.accela.ui.stage.PalcoMode
import com.tachibanalabs.accela.ui.stage.PalcoUiState
import com.tachibanalabs.accela.ui.theme.AccelaTheme
import com.tachibanalabs.accela.ui.stage.PalcoBridge
import com.tachibanalabs.accela.ui.stage.PalcoHubcapFocus
import com.tachibanalabs.accela.ui.stage.PalcoManifestFetch
import com.tachibanalabs.accela.ui.stage.DownloadHandoffPolicy
import com.tachibanalabs.accela.ui.stage.manifestFetch
import com.tachibanalabs.accela.ui.stage.toPalcoFocus
import com.tachibanalabs.accela.ui.stage.withVersion
import com.tachibanalabs.accela.ui.state.AppController
import com.tachibanalabs.accela.ui.state.AppUiState
import com.tachibanalabs.accela.ui.state.HubcapErrorKind
import com.tachibanalabs.accela.ui.state.HubcapFailure
import com.tachibanalabs.accela.ui.state.HubcapResult
import com.tachibanalabs.accela.ui.state.HubcapStatus
import com.tachibanalabs.accela.ui.state.HubcapUiState
import com.tachibanalabs.accela.ui.state.JobSource
import com.tachibanalabs.accela.ui.state.SearchSort
import com.tachibanalabs.accela.ui.state.SearchState
import com.tachibanalabs.accela.ui.state.TestState
import com.tachibanalabs.accela.ui.state.communityOf
import com.tachibanalabs.accela.ui.state.formatInt
import com.tachibanalabs.accela.ui.theme.GameCardShape
import com.tachibanalabs.accela.ui.theme.LocalAccelaColors
import com.tachibanalabs.accela.ui.theme.PillShape
import com.tachibanalabs.accela.ui.theme.StatusTone
import com.tachibanalabs.accela.ui.theme.monoMeta
import com.tachibanalabs.accela.ui.theme.monoSmall
import com.tachibanalabs.accela.ui.theme.eyebrow
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import com.tachibanalabs.accela.ui.theme.AccelaHaptic
import com.tachibanalabs.accela.ui.theme.LocalAccelaHaptics
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion

private const val HUBCAP_URL = "https://hubcapmanifest.com"

/**
 * Hubcap / Fetch Manifest (DESIGN_SPEC §10.2): API key setup, health+stats rail, search (≥2 chars,
 * debounced), recent suggestion chips, ACCELA filter caption + relevance/A–Z sort, result cards
 * with 460×215 Steam headers (Coil), typed error states (401/403/404/429/500/network) and the
 * dedicated Cloudflare challenge state with "Abrir verificação" + "Já tenho o zip" fallback.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun HubcapScreen(
    state: AppUiState,
    controller: AppController,
    snackbarHostState: SnackbarHostState,
    onOpenSettings: () -> Unit,
    onOpenCloudflare: () -> Unit,
    onGoHome: () -> Unit,
    onSnackbar: (String) -> Unit,
    onOpenPalco: () -> Unit,
    onOpenStatus: () -> Unit,
    modifier: Modifier = Modifier,
    palcoActive: Boolean = false,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val palette = MaterialTheme.colorScheme
    val hubcap = state.hubcap
    val settings = state.settings
    val phone = isSingleScreen()
    val tabActive = LocalTabActive.current

    var showFilterInfo by remember { mutableStateOf(false) }
    var selectedAppId by rememberSaveable { mutableStateOf<String?>(null) }
    // No Companion: tapping a result opens an amplified game detail on the main screen (with an
    // explicit Download button) instead of starting a download on tap.
    var detailResult by remember { mutableStateOf<HubcapResult?>(null) }
    // Download → Home hand-off (see DownloadHandoffPolicy): the game whose zip was just queued from
    // the detail (CTA shows ✓), and whether the detail is riding away with the pager.
    var handoffAppId by remember { mutableStateOf<String?>(null) }
    var handingOff by remember { mutableStateOf(false) }
    val reducedMotion = rememberReducedMotion()
    val haptics = LocalAccelaHaptics.current
    val openDetail: (HubcapResult) -> Unit = { result ->
        // Never leave the search field focused / the IME up underneath the amplified detail.
        focusManager.clearFocus()
        handingOff = false
        handoffAppId = null
        // A stale failure from an earlier visit shouldn't greet the user as "Download failed".
        if (controller.state.value.hubcap.downloadFailureAppId != null) controller.dismissDownloadFailure()
        detailResult = result
    }
    var keyInput by rememberSaveable { mutableStateOf(settings.hubcapApiKey) }
    var keyVisible by remember { mutableStateOf(false) }

    LaunchedEffect(settings.hubcapApiKey) {
        if (settings.hubcapApiKey.isNotEmpty() && keyInput.isEmpty()) keyInput = settings.hubcapApiKey
    }

    // Publish the focused Hubcap result to the Companion (screen 2). Hubcap has no persistent
    // selection: the result currently being downloaded (if any) wins, otherwise the first result.
    // Updates whenever the result list, query, sort or search state changes.
    LaunchedEffect(
        hubcap.searchState,
        hubcap.results,
        hubcap.query,
        hubcap.lastSearchedQuery,
        hubcap.sort,
        hubcap.downloadingAppId,
        selectedAppId,
        tabActive,
    ) {
        if (!tabActive) {
            PalcoBridge.clearHubcapFocus()
            return@LaunchedEffect
        }
        val results = hubcap.results
        val focused = if (palcoActive) {
            results.firstOrNull { it.appId == selectedAppId }
                ?: results.firstOrNull { it.appId == hubcap.downloadingAppId }
                ?: results.firstOrNull()
        } else {
            results.firstOrNull { it.appId == hubcap.downloadingAppId } ?: results.firstOrNull()
        }
        if (hubcap.searchState == SearchState.SUCCESS && focused != null) {
            PalcoBridge.focusHubcap(focused.toPalcoFocus())
        } else {
            PalcoBridge.clearHubcapFocus()
        }
    }
    DisposableEffect(Unit) {
        onDispose { PalcoBridge.clearHubcapFocus() }
    }

    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            controller.addZipFromUri(uri, JobSource.ZIP_PICKER)
            onSnackbar(tr("Zip added to queue", "Zip adicionado à fila"))
            onGoHome()
        }
    }
    val pickZipFallback: () -> Unit = {
        runCatching { zipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*")) }
    }

    val needsKeySetup = !settings.hasApiKey ||
        (hubcap.testState == TestState.ERROR && (hubcap.account.errorKind == HubcapErrorKind.UNAUTHORIZED || hubcap.account.errorKind == HubcapErrorKind.MISSING_KEY))

    val openBrowser = {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(HUBCAP_URL))) }
        Unit
    }
    val handleDownload: (HubcapResult) -> Unit = { result ->
        controller.downloadFromHubcap(result) { ok ->
            if (ok) {
                onSnackbar(tr("${result.name} added to queue", "${result.name} adicionado à fila"))
                onGoHome()
            } else {
                onSnackbar(tr("Failed to download the zip from Hubcap", "Falha ao baixar o zip do Hubcap"))
            }
        }
    }

    val origin = rememberOriginTracker()
    var fieldFocused by remember { mutableStateOf(false) }
    val clearFocus: () -> Unit = { focusManager.clearFocus() }
    val mode = SearchModePolicy.resolve(searchIdle = hubcap.searchState == SearchState.IDLE, fieldFocused = fieldFocused)
    val exitToLanding: () -> Unit = {
        clearFocus()
        if (hubcap.searchState != SearchState.IDLE) {
            PalcoBridge.clearHubcapFocus()
            controller.clearSearch()
        }
    }

    // Keyboard dismissed while results are showing → the field lets go (no phantom focus).
    val imeVisible = WindowInsets.isImeVisible
    var imeWasVisible by remember { mutableStateOf(false) }
    LaunchedEffect(imeVisible) {
        if (imeWasVisible && !imeVisible && fieldFocused && mode == SearchMode.RESULTS) clearFocus()
        imeWasVisible = imeVisible
    }
    // Leaving the tab (swipe/dock) never keeps a focused field or an open keyboard behind.
    LaunchedEffect(tabActive) { if (!tabActive) clearFocus() }

    LockTabSwipe(detailResult != null || fieldFocused)
    HideDock(detailResult != null)
    OnTabReselect("hubcap") {
        if (detailResult != null) detailResult = null else if (fieldFocused) clearFocus()
    }
    // Back order: detail → leave the field (keyboard) → leave results → (shell) leave the tab.
    BackHandler(enabled = tabActive && detailResult != null) { detailResult = null }
    BackHandler(enabled = tabActive && detailResult == null && SearchModePolicy.backConsumes(mode, fieldFocused)) {
        if (fieldFocused) clearFocus() else exitToLanding()
    }

    // Live result (not the snapshot taken on tap): "In library" re-derives from the Library scan
    // while the detail is open (job finished/failed, game deleted, search refreshed).
    val detail = detailResult?.let { snap -> hubcap.results.firstOrNull { it.appId == snap.appId } ?: snap }

    // Download from the detail: the CTA morphs at once (manifest progress from the controller), the
    // ✓ confirmation holds for a beat, then ONE navigation — the pager carries the still-opaque
    // detail away with the Search page while Home's job workspace slides in. (Before: no visible
    // state while fetching, then two navigations + the detail collapsing into its card mid-slide.)
    val startDetailDownload: (PalcoHubcapFocus) -> Unit = { focus ->
        val result = controller.state.value.hubcap.results.firstOrNull { it.appId == focus.appId }
            ?: detailResult?.takeIf { it.appId == focus.appId }
        if (result != null) {
            controller.downloadFromHubcap(result) { ok ->
                if (!ok) {
                    haptics.perform(AccelaHaptic.Reject)
                    return@downloadFromHubcap
                }
                haptics.perform(AccelaHaptic.Confirm)
                handoffAppId = result.appId
                val queuedBehind = controller.state.value.activeJob?.appId?.let { it != result.appId } == true
                scope.launch {
                    delay(DownloadHandoffPolicy.holdMillis(reducedMotion))
                    if (DownloadHandoffPolicy.shouldHandoff(queued = true, detailOpen = detailResult?.appId == result.appId)) {
                        handingOff = true
                        onGoHome()
                        if (queuedBehind) onSnackbar(tr("${result.name} added to queue", "${result.name} adicionado à fila"))
                    } else {
                        // The user left the detail while the zip was downloading: just confirm.
                        handoffAppId = null
                        onSnackbar(tr("${result.name} added to queue", "${result.name} adicionado à fila"))
                    }
                }
            }
        }
    }
    // The pager settled on Home: release the detail off-screen (no collapse into the search card).
    LaunchedEffect(tabActive, handingOff) {
        if (handingOff && !tabActive) {
            detailResult = null
            handoffAppId = null
        }
    }

    Box(modifier = modifier.fillMaxSize().then(origin.hostModifier())) {
        AnimatedContent(
            targetState = needsKeySetup,
            transitionSpec = {
                (fadeIn(tween(260, delayMillis = 80)) + scaleIn(initialScale = 0.96f, animationSpec = AccelaMotion.morph())) togetherWith
                    (fadeOut(tween(140)) + scaleOut(targetScale = 1.03f))
            },
            label = "hubcap-key-morph",
            modifier = Modifier.fillMaxSize(),
        ) { keySetup ->
            if (keySetup) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .accelaTopInset()
                        .imePadding()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp)
                        .dockPadding(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(Modifier.height(16.dp))
                    Box(Modifier.widthIn(max = 640.dp)) {
                        HubcapKeySetup(
                            keyInput = keyInput,
                            onKeyChange = { keyInput = it },
                            visible = keyVisible,
                            onToggleVisible = { keyVisible = !keyVisible },
                            testState = hubcap.testState,
                            testMessage = hubcap.testMessage,
                            onSaveAndTest = {
                                focusManager.clearFocus()
                                if (keyInput.isNotBlank()) {
                                    controller.saveAndTestKey(keyInput)
                                    scope.launch {
                                        kotlinx.coroutines.delay(900)
                                        if (state.settings.hasApiKey && state.hubcap.account.status == HubcapStatus.ONLINE) {
                                            snackbarHostState.showSnackbar(tr("Connected as ${state.hubcap.account.username ?: tr("user", "usuário")}", "Conectado como ${state.hubcap.account.username ?: "usuário"}"))
                                        }
                                    }
                                } else {
                                    controller.testHubcap()
                                }
                            },
                            onOpenSettings = onOpenSettings,
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                }
            } else {
                SearchMorphSurface(
                    mode = mode,
                    state = state,
                    controller = controller,
                    palcoActive = palcoActive,
                    selectedAppId = selectedAppId,
                    origin = origin,
                    onFieldFocusChange = { fieldFocused = it },
                    clearFocus = clearFocus,
                    onSelect = { selectedAppId = it.appId },
                    onOpenDetail = openDetail,
                    onDownload = handleDownload,
                    onOpenCloudflare = onOpenCloudflare,
                    onPickZip = pickZipFallback,
                    onOpenBrowser = openBrowser,
                    onOpenSettings = onOpenSettings,
                    onCopy = { text -> copyText(context, text); onSnackbar(tr("Copied", "Copiado")) },
                    onShowFilterInfo = { showFilterInfo = true },
                    onExitActive = exitToLanding,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        // The tapped cover *becomes* the amplified detail (container transform), and shrinks back.
        ContainerTransform(
            target = detail,
            originBounds = origin.origin,
            containerColor = palette.background,
            originCorner = 22.dp,
            releaseInstantly = DownloadHandoffPolicy.releaseWithoutCollapse(handingOff),
        ) { shown ->
            // Installed → its build and update state come along, live (same mapping as the Companion).
            val focus = state.withVersion(shown.toPalcoFocus())
            val fetch = if (handoffAppId == shown.appId) {
                PalcoManifestFetch(appId = shown.appId, stage = PalcoManifestFetch.Stage.QUEUED)
            } else {
                hubcap.manifestFetch()
            }
            val gifs = state.settings.gifEnabled
            val community = state.communityOf(shown.appId)
            val embedState = remember(focus, fetch, gifs, community) {
                PalcoUiState(mode = PalcoMode.IDLE, hubcapFocus = focus, manifestFetch = fetch, community = community, gifsEnabled = gifs)
            }
            AccelaTheme(
                mode = state.settings.themeModeEnum(),
                accent = state.settings.accentPreset(),
                pureBlack = state.settings.pureBlack,
                brandTypography = false,
                hapticsEnabled = state.settings.hapticsEnabled,
            ) {
                CompanionScreen(
                    state = embedState,
                    embedded = true,
                    onBack = { detailResult = null },
                    onDownloadHubcap = startDetailDownload,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }

    if (showFilterInfo) {
        AccelaDialog(
            title = tr("What the filter hides", "O que o filtro esconde"),
            body = tr(
                "ACCELA applies the same filters as the desktop before showing results: it removes OSTs/soundtracks, DLCs, demos, servers, tools, artbooks and trailers; drops media variants and entries without a manifest; removes duplicate names and sorts by relevance (or A–Z). The Hubcap total still shows in the footer.",
                "O ACCELA aplica os mesmos filtros do desktop antes de mostrar os resultados: remove OST/soundtracks, DLCs, demos, servidores, tools, artbooks e trailers; descarta variantes de mídia e entradas sem manifest; remove duplicatas por nome e ordena por relevância (ou A–Z). O total do Hubcap continua aparecendo no rodapé.",
            ),
            confirmLabel = tr("Got it", "Entendi"),
            dismissLabel = null,
            icon = Icons.Outlined.Info,
            onConfirm = { showFilterInfo = false },
            onDismiss = { showFilterInfo = false },
            extraContent = {
                SettingSwitchRow(
                    title = tr("Show OST/DLC/demos", "Mostrar OST/DLC/demos"),
                    subtitle = tr("Turns off the ACCELA filter for this search (opt-in)", "Desliga o filtro ACCELA nesta busca (opt-in)"),
                    icon = Icons.Outlined.Info,
                    checked = hubcap.includeHidden,
                    onCheckedChange = {
                        controller.toggleIncludeHidden()
                        showFilterInfo = false
                    },
                    divider = false,
                )
            },
        )
    }
}

// =============================================================================================
// API key setup
// =============================================================================================

@Composable
private fun HubcapKeySetup(
    keyInput: String,
    onKeyChange: (String) -> Unit,
    visible: Boolean,
    onToggleVisible: () -> Unit,
    testState: TestState,
    testMessage: String?,
    onSaveAndTest: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val palette = MaterialTheme.colorScheme
    val extra = LocalAccelaColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = GameCardShape,
        color = palette.surfaceContainerLow,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LainTile(gifRes = LainGifs.LAIN5, modifier = Modifier.size(64.dp), shape = RoundedCornerShape(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    CaptionLabel(label = "API", color = palette.primary)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = tr("Connect your API key", "Conecte sua API key"),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 20.sp),
                        color = palette.onSurface,
                    )
                    Text(
                        text = tr("Hubcap search uses the Morrenus API key. It stays on this device only and never appears in logs.", "A busca no Hubcap usa a API key do Morrenus. Ela fica só neste aparelho e nunca aparece em logs."),
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, lineHeight = 17.sp),
                        color = palette.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            AccelaSecretField(
                value = keyInput,
                onValueChange = onKeyChange,
                visible = visible,
                onToggleVisible = onToggleVisible,
                placeholder = tr("Paste your Morrenus API key", "Cole sua API key do Morrenus"),
            )
            if (testState == TestState.ERROR && !testMessage.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(palette.errorContainer.copy(alpha = 0.4f)).padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Outlined.Warning, contentDescription = null, tint = palette.error, modifier = Modifier.size(16.dp))
                    Text(
                        text = testMessage,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
                        color = palette.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AccelaButton(
                    text = if (testState == TestState.TESTING) tr("Testing…", "Testando…") else tr("Test and save", "Testar e salvar"),
                    onClick = onSaveAndTest,
                    icon = if (testState == TestState.TESTING) null else Icons.Outlined.Key,
                    enabled = testState != TestState.TESTING && keyInput.isNotBlank(),
                    modifier = Modifier.weight(1f),
                    height = 46.dp,
                    contentPadding = PaddingValues(horizontal = 10.dp),
                )
                AccelaButton(
                    text = tr("Open Settings", "Abrir Ajustes"),
                    onClick = onOpenSettings,
                    style = AccelaButtonStyle.TONAL,
                    modifier = Modifier.weight(0.9f),
                    height = 46.dp,
                    contentPadding = PaddingValues(horizontal = 10.dp),
                )
            }
            if (testState == TestState.TESTING) {
                Spacer(Modifier.height(8.dp))
                AccelaLoadingLine()
            }
        }
    }
}

// =============================================================================================
// Account / status rail
// =============================================================================================

// =============================================================================================
// Search + chips + filter/sort
// =============================================================================================

// =============================================================================================
// Search home — clean, centred, GIF kept and unboxed
// =============================================================================================

private data class HubcapQuickPick(val name: String, val query: String, val appId: String)

// =============================================================================================
// Results / empty / loading / error
// =============================================================================================

@Composable
internal fun HubcapBody(
    state: AppUiState,
    controller: AppController,
    palcoActive: Boolean = false,
    selectedAppId: String? = null,
    onSelect: (HubcapResult) -> Unit = {},
    onOpenDetail: (HubcapResult) -> Unit = {},
    onDownload: (HubcapResult) -> Unit,
    onOpenCloudflare: () -> Unit,
    onPickZip: () -> Unit,
    onOpenBrowser: () -> Unit,
    onOpenSettings: () -> Unit,
    onRetry: () -> Unit,
    onClear: () -> Unit,
    onCopy: (String) -> Unit,
) {
    val hubcap = state.hubcap
    val palette = MaterialTheme.colorScheme
    val extra = LocalAccelaColors.current

    when (hubcap.searchState) {
        SearchState.IDLE -> {
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LainGif(gifRes = LainGifs.LAIN5, modifier = Modifier.height(132.dp))
                Text(
                    text = tr("Search for a game on Hubcap", "Busque um jogo no Hubcap"),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 20.sp),
                    color = palette.onSurface,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = tr("Type at least 2 characters or tap a suggestion. The manifest zip goes straight to the ACCELA queue.", "Digite pelo menos 2 caracteres ou toque em uma sugestão. O zip do manifest vem direto para a fila do ACCELA."),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 19.sp),
                    color = palette.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 18.dp),
                )
                Spacer(Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                ) {
                    AccelaButton(
                        text = tr("Choose zip from device", "Escolher zip do aparelho"),
                        onClick = onPickZip,
                        icon = Icons.Outlined.FolderOpen,
                        style = AccelaButtonStyle.TONAL,
                        height = 42.dp,
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        textStyle = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                    )
                }
                Text(
                    text = tr("Tip: fear · hollow knight · resident evil", "Dica: fear · hollow knight · resident evil"),
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.sp),
                    color = extra.dimText,
                )
            }
        }
        SearchState.LOADING -> HubcapLoading()
        SearchState.SUCCESS -> {
            if (hubcap.results.isEmpty()) {
                EmptyState(
                    gifRes = LainGifs.LAIN9,
                    title = tr("Nothing here", "Nada por aqui"),
                    body = tr("No game passed the ACCELA filters for “${hubcap.lastSearchedQuery}”. Try another term or show OST/DLC/demos in the filter.", "Nenhum jogo passou pelos filtros do ACCELA para “${hubcap.lastSearchedQuery}”. Tente outro termo ou mostre OST/DLC/demos no filtro."),
                    gifHeight = 136.dp,
                    modifier = Modifier.padding(top = 12.dp),
                    action = {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AccelaButton(
                                text = tr("Show everything", "Mostrar tudo"),
                                onClick = { controller.toggleIncludeHidden() },
                                style = AccelaButtonStyle.TONAL,
                                height = 42.dp,
                                contentPadding = PaddingValues(horizontal = 14.dp),
                                textStyle = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                            )
                            AccelaButton(
                                text = tr("Clear search", "Limpar busca"),
                                onClick = onClear,
                                style = AccelaButtonStyle.OUTLINED,
                                height = 42.dp,
                                contentPadding = PaddingValues(horizontal = 14.dp),
                                textStyle = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                            )
                        }
                    },
                )
            } else {
                Column(modifier = Modifier.fillMaxWidth()) {
                    val focused = if (palcoActive) {
                        hubcap.results.firstOrNull { it.appId == selectedAppId }
                            ?: hubcap.results.firstOrNull { it.appId == hubcap.downloadingAppId }
                            ?: hubcap.results.firstOrNull()
                    } else null
                    hubcap.results.forEach { result ->
                        HubcapResultCard(
                            result = result,
                            downloading = hubcap.downloadingAppId == result.appId,
                            downloadFraction = hubcap.downloadFraction,
                            anyDownloading = hubcap.downloadingAppId != null,
                            selectMode = palcoActive,
                            selected = focused?.appId == result.appId,
                            detailMode = !palcoActive,
                            onSelect = { onSelect(result) },
                            onOpenDetail = { onOpenDetail(result) },
                            onDownload = { onDownload(result) },
                            onCopyAppId = { onCopy(result.appId) },
                            onOpenWeb = onOpenBrowser,
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = buildString {
                            append(tr("Showing ${hubcap.results.size} of ${hubcap.totalCount}", "Mostrando ${hubcap.results.size} de ${hubcap.totalCount}"))
                            if (hubcap.hiddenCount > 0) append(tr(" · ${hubcap.hiddenCount} filtered", " · ${hubcap.hiddenCount} filtrados"))
                            else if (hubcap.includeHidden) append(tr(" · filter off", " · filtro desativado"))
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = extra.dimText,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    )
                }
            }
        }
        SearchState.ERROR -> {
            val failure = hubcap.failure
            if (failure == null) {
                HubcapLoading()
            } else {
                val isCf = failure.kind == HubcapErrorKind.CLOUDFLARE
                Column(modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = GameCardShape,
                        color = palette.surfaceContainerLow,
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(132.dp)
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(palette.surfaceContainerLowest)
                                    .tonalPlaceholder(if (isCf) extra.warning else palette.error, 0.2f),
                                contentAlignment = Alignment.Center,
                            ) {
                                LainGif(
                                    gifRes = if (isCf) LainGifs.LAIN6 else if (failure.kind == HubcapErrorKind.NETWORK) LainGifs.LAIN10 else LainGifs.LAIN6,
                                    modifier = Modifier.fillMaxSize().padding(horizontal = 60.dp, vertical = 6.dp),
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                StatusBadge(
                                    text = when (failure.kind) {
                                        HubcapErrorKind.CLOUDFLARE -> "Cloudflare"
                                        HubcapErrorKind.UNAUTHORIZED -> "HTTP 401"
                                        HubcapErrorKind.FORBIDDEN -> "HTTP 403"
                                        HubcapErrorKind.NOT_FOUND -> "HTTP 404"
                                        HubcapErrorKind.RATE_LIMITED -> "HTTP 429"
                                        HubcapErrorKind.SERVER -> "HTTP 500"
                                        HubcapErrorKind.NETWORK -> tr("network", "rede")
                                        HubcapErrorKind.MISSING_KEY -> tr("no key", "sem chave")
                                        HubcapErrorKind.NONE -> tr("error", "erro")
                                    },
                                    tone = if (isCf || failure.kind == HubcapErrorKind.RATE_LIMITED) StatusTone.WARNING else StatusTone.ERROR,
                                )
                                if (isCf) {
                                    StatusBadge("API key ok", tone = StatusTone.SUCCESS, icon = Icons.Outlined.Check)
                                }
                            }
                            Text(
                                text = failure.title,
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 20.sp),
                                color = palette.onSurface,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = failure.body,
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp, lineHeight = 19.sp),
                                color = palette.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            if (!failure.technical.isNullOrBlank()) {
                                Text(
                                    text = failure.technical,
                                    style = MaterialTheme.typography.monoSmall.copy(fontSize = 10.5.sp),
                                    color = extra.dimText,
                                    textAlign = TextAlign.Center,
                                )
                            }
                            Spacer(Modifier.height(2.dp))
                            val actions: List<Pair<String, () -> Unit>> = when (failure.kind) {
                                HubcapErrorKind.CLOUDFLARE -> listOf(
                                    tr("Open verification", "Abrir verificação") to onOpenCloudflare,
                                    tr("I already have the zip", "Já tenho o zip") to onPickZip,
                                )
                                HubcapErrorKind.UNAUTHORIZED, HubcapErrorKind.MISSING_KEY -> listOf(
                                    tr("Review key", "Revisar chave") to onOpenSettings,
                                    tr("Test again", "Testar de novo") to onRetry,
                                )
                                HubcapErrorKind.FORBIDDEN -> listOf(
                                    tr("Open in browser", "Abrir no navegador") to onOpenBrowser,
                                    tr("Try again", "Tentar de novo") to onRetry,
                                )
                                HubcapErrorKind.NOT_FOUND -> listOf(tr("Back to search", "Voltar à busca") to onClear)
                                HubcapErrorKind.RATE_LIMITED -> listOf(
                                    tr("Try again", "Tentar de novo") to onRetry,
                                    tr("Open in browser", "Abrir no navegador") to onOpenBrowser,
                                )
                                HubcapErrorKind.SERVER, HubcapErrorKind.NETWORK -> listOf(tr("Try again", "Tentar de novo") to onRetry)
                                HubcapErrorKind.NONE -> listOf(tr("Try again", "Tentar de novo") to onRetry)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                actions.forEachIndexed { index, (label, action) ->
                                    // Icons follow the action role (not the localized label text).
                                    val icon = when {
                                        failure.kind == HubcapErrorKind.CLOUDFLARE -> if (index == 0) Icons.Outlined.Shield else Icons.Outlined.FolderOpen
                                        failure.kind == HubcapErrorKind.UNAUTHORIZED || failure.kind == HubcapErrorKind.MISSING_KEY ->
                                            if (index == 0) Icons.Outlined.Key else Icons.Outlined.Refresh
                                        failure.kind == HubcapErrorKind.FORBIDDEN ->
                                            if (index == 0) Icons.Outlined.OpenInBrowser else Icons.Outlined.Refresh
                                        failure.kind == HubcapErrorKind.NOT_FOUND -> Icons.Outlined.Search
                                        failure.kind == HubcapErrorKind.RATE_LIMITED ->
                                            if (index == 0) Icons.Outlined.Refresh else Icons.Outlined.OpenInBrowser
                                        else -> Icons.Outlined.Refresh
                                    }
                                    AccelaButton(
                                        text = label,
                                        onClick = action,
                                        icon = icon,
                                        style = if (index == 0) AccelaButtonStyle.PRIMARY else AccelaButtonStyle.TONAL,
                                        modifier = Modifier.weight(1f),
                                        height = 46.dp,
                                        contentPadding = PaddingValues(horizontal = 8.dp),
                                        textStyle = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                                    )
                                }
                            }
                            if (failure.kind == HubcapErrorKind.CLOUDFLARE) {
                                Text(
                                    text = tr("The Cloudflare challenge is unrelated to your API key. Solve the verification in the WebView and ACCELA tries again with the same session.", "O desafio Cloudflare não tem relação com a sua API key. Resolva a verificação no WebView e o ACCELA tenta de novo com a mesma sessão."),
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp, lineHeight = 16.sp),
                                    color = extra.dimText,
                                    textAlign = TextAlign.Center,
                                )
                                Row(
                                    modifier = Modifier
                                        .clip(PillShape)
                                        .expressiveClickable(onClick = onOpenBrowser)
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Icon(Icons.Outlined.OpenInBrowser, contentDescription = null, tint = palette.primary, modifier = Modifier.size(14.dp))
                                    Text(
                                        text = tr("Open in browser", "Abrir no navegador"),
                                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                                        color = palette.primary,
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun HubcapLoading() {
    val palette = MaterialTheme.colorScheme
    val extra = LocalAccelaColors.current
    Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LoadingIndicator(modifier = Modifier.size(20.dp), color = palette.primary)
            Text(
                text = tr("Querying Hubcap…", "Consultando o Hubcap…"),
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp),
                color = palette.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "GET /library",
                style = MaterialTheme.typography.monoSmall.copy(fontSize = 10.5.sp),
                color = extra.dimText,
            )
        }
        repeat(3) { index ->
            Surface(
                modifier = Modifier.fillMaxWidth().height(98.dp),
                shape = GameCardShape,
                color = palette.surfaceContainerLow,
            ) {
                Row(modifier = Modifier.fillMaxSize().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(
                        modifier = Modifier
                            .width(140.dp)
                            .height(72.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(palette.surfaceContainerHigh)
                            .tonalPlaceholder(palette.primary, 0.14f),
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.fillMaxWidth(0.72f - index * 0.08f).height(14.dp).clip(RoundedCornerShape(7.dp)).background(palette.surfaceContainerHigh))
                        Box(Modifier.fillMaxWidth(0.48f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(palette.surfaceContainerHigh))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.width(118.dp).height(34.dp).clip(PillShape).background(palette.primary.copy(alpha = 0.28f)))
                            Box(Modifier.width(52.dp).height(34.dp).clip(PillShape).background(palette.surfaceContainerHigh))
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        AccelaLoadingLine(modifier = Modifier.padding(top = 2.dp))
    }
}

// =============================================================================================
// Result card
// =============================================================================================

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
/** Cover-first game card for the Search chooser/results grid. Tap selects (Companion on) or opens
 * the amplified detail (Companion off); downloading is always an explicit action elsewhere. */
@Composable
internal fun HubcapGameCard(
    result: HubcapResult,
    selected: Boolean,
    selectMode: Boolean,
    downloading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = MaterialTheme.colorScheme
    val extra = LocalAccelaColors.current
    val context = LocalContext.current
    val monogram = result.name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1).uppercase() }
    val request = remember(result.headerUrl) {
        ImageRequest.Builder(context).data(result.headerUrl).crossfade(true).build()
    }
    val haptics = com.tachibanalabs.accela.ui.theme.LocalAccelaHaptics.current
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    // M3E shape morph on press: the cover card's corners round further while held.
    val corner by androidx.compose.animation.core.animateDpAsState(
        targetValue = if (pressed) 30.dp else 22.dp,
        animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.6f, stiffness = 500f),
        label = "card-corner",
    )
    Surface(
        onClick = {
            haptics.perform(com.tachibanalabs.accela.ui.theme.AccelaHaptic.Tap)
            onClick()
        },
        modifier = modifier
            .fillMaxWidth()
            .pressScale(source, PressDefaults.Card),
        shape = RoundedCornerShape(corner),
        color = if (selected) palette.secondaryContainer else palette.surfaceContainerLow,
        border = when {
            selected -> BorderStroke(2.dp, palette.primary)
            downloading -> BorderStroke(1.5.dp, palette.primary.copy(alpha = 0.55f))
            else -> null
        },
        interactionSource = source,
        shadowElevation = 0.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(palette.surfaceContainerLowest),
            ) {
                SubcomposeAsyncImage(
                    model = request,
                    contentDescription = tr("Cover of ${result.name}", "Capa de ${result.name}"),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    loading = { Box(Modifier.fillMaxSize().tonalPlaceholder(palette.primary, 0.16f)) },
                    error = {
                        Box(
                            modifier = Modifier.fillMaxSize().tonalPlaceholder(palette.primary, 0.22f),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = monogram,
                                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Black),
                                color = extra.accentText.copy(alpha = 0.9f),
                            )
                        }
                    },
                    success = { SubcomposeAsyncImageContent() },
                )
                Row(
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (selected) {
                        Surface(shape = CircleShape, color = palette.primary) {
                            Icon(
                                Icons.Outlined.Check,
                                contentDescription = tr("Focused on Companion", "Em foco no Companion"),
                                tint = palette.onPrimary,
                                modifier = Modifier.padding(4.dp).size(15.dp),
                            )
                        }
                    }
                    if (result.downloaded) {
                        Surface(shape = RoundedCornerShape(50), color = Color.Black.copy(alpha = 0.62f)) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(Icons.Outlined.Check, contentDescription = null, tint = extra.success, modifier = Modifier.size(13.dp))
                                Text(
                                    text = tr("In library", "Na biblioteca"),
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = Color.White,
                                )
                            }
                        }
                    }
                }
                if (downloading) {
                    androidx.compose.material3.LinearWavyProgressIndicator(
                        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                        color = palette.primary,
                        trackColor = Color.Black.copy(alpha = 0.45f),
                    )
                }
                // Real game size. It floats over the cover, so arriving late moves nothing.
                androidx.compose.animation.AnimatedVisibility(
                    visible = !downloading && result.sizeLabel.isNotBlank(),
                    enter = androidx.compose.animation.fadeIn(),
                    exit = androidx.compose.animation.fadeOut(),
                    modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
                ) {
                    Surface(shape = RoundedCornerShape(50), color = Color.Black.copy(alpha = 0.62f)) {
                        Text(
                            text = result.sizeLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }
            Text(
                text = result.name,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold, lineHeight = 19.sp),
                color = palette.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            )
        }
    }
}

/** Phone loading placeholder shaped like [HubcapGameCard] (cover 16:9 + title line). */
@Composable
internal fun HubcapCardSkeleton() {
    val palette = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = palette.surfaceContainerLow,
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(palette.surfaceContainerHigh)
                    .tonalPlaceholder(palette.primary, 0.12f),
            )
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.fillMaxWidth(0.8f).height(13.dp).clip(RoundedCornerShape(7.dp)).background(palette.surfaceContainerHigh))
                Box(Modifier.fillMaxWidth(0.45f).height(13.dp).clip(RoundedCornerShape(7.dp)).background(palette.surfaceContainerHigh))
            }
        }
    }
}

@Composable
internal fun HubcapResultsFooter(hubcap: HubcapUiState) {
    val extra = LocalAccelaColors.current
    Text(
        text = buildString {
            append(tr("Showing ${hubcap.results.size} of ${hubcap.totalCount}", "Mostrando ${hubcap.results.size} de ${hubcap.totalCount}"))
            if (hubcap.hiddenCount > 0) append(tr(" · ${hubcap.hiddenCount} filtered", " · ${hubcap.hiddenCount} filtrados"))
            else if (hubcap.includeHidden) append(tr(" · filter off", " · filtro desativado"))
        },
        style = MaterialTheme.typography.labelMedium,
        color = extra.dimText,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
    )
}

@Composable
private fun HubcapResultCard(
    result: HubcapResult,
    downloading: Boolean,
    downloadFraction: Float?,
    anyDownloading: Boolean,
    selectMode: Boolean = false,
    selected: Boolean = false,
    detailMode: Boolean = false,
    onSelect: () -> Unit = {},
    onOpenDetail: () -> Unit = {},
    onDownload: () -> Unit,
    onCopyAppId: () -> Unit,
    onOpenWeb: () -> Unit,
) {
    val palette = MaterialTheme.colorScheme
    val extra = LocalAccelaColors.current
    val context = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    val monogram = result.name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1).uppercase() }
    val request = remember(result.headerUrl) {
        ImageRequest.Builder(context)
            .data(result.headerUrl)
            .crossfade(true)
            .build()
    }

    Surface(
        onClick = {
            when {
                selectMode -> onSelect()
                detailMode -> onOpenDetail()
                !downloading && !anyDownloading -> onDownload()
            }
        },
        enabled = selectMode || detailMode || (!downloading && !anyDownloading),
        modifier = Modifier.fillMaxWidth(),
        shape = GameCardShape,
        color = if (selected) palette.secondaryContainer else palette.surfaceContainerLow,
        border = when {
            selected -> BorderStroke(2.dp, palette.primary)
            downloading -> BorderStroke(1.5.dp, palette.primary.copy(alpha = 0.55f))
            else -> null
        },
        shadowElevation = 0.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(11.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(13.dp),
            ) {
                // Steam header 460×215 (Coil); fallback = dither + monogram (never a generic icon).
                Box(
                    modifier = Modifier
                        .width(140.dp)
                        .height(74.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.surfaceContainerLowest),
                ) {
                    SubcomposeAsyncImage(
                        model = request,
                        contentDescription = tr("Cover of ${result.name}", "Capa de ${result.name}"),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                        loading = {
                            Box(Modifier.fillMaxSize().tonalPlaceholder(palette.primary, 0.16f))
                        },
                        error = {
                            Box(
                                modifier = Modifier.fillMaxSize().tonalPlaceholder(palette.primary, 0.22f),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = monogram,
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Black),
                                    color = extra.accentText.copy(alpha = 0.9f),
                                )
                            }
                        },
                        success = {
                            SubcomposeAsyncImageContent()
                        },
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = result.name,
                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.5.sp, fontWeight = FontWeight.Bold, lineHeight = 21.sp, letterSpacing = (-0.1).sp),
                            color = palette.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (selected) {
                            Icon(
                                Icons.Outlined.CheckCircle,
                                contentDescription = tr("Focused on Companion", "Em foco no Companion"),
                                tint = palette.primary,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                        if (result.downloaded) {
                            Icon(Icons.Outlined.Check, contentDescription = tr("Downloaded", "Baixado"), tint = extra.success, modifier = Modifier.size(15.dp))
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = listOf("AppID ${result.appId}", result.sizeLabel).filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.monoMeta.copy(fontSize = 12.sp),
                        color = palette.onSurfaceVariant,
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(7.dp))
                    if (selectMode) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                if (selected) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = if (selected) palette.primary else palette.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = if (selected) tr("Focused on Companion", "Em foco no Companion") else tr("Tap to focus", "Toque para focar"),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) palette.onSecondaryContainer else palette.onSurfaceVariant,
                            )
                        }
                    } else Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (downloading) {
                            Surface(
                                modifier = Modifier.weight(1.55f).height(38.dp),
                                shape = PillShape,
                                color = palette.primaryContainer,
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    LoadingIndicator(modifier = Modifier.size(15.dp), color = palette.primary)
                                    Spacer(Modifier.width(7.dp))
                                    Text(
                                        text = tr("Downloading… ${downloadFraction?.let { "${(it * 100).toInt()}%" } ?: ""}", "Baixando… ${downloadFraction?.let { "${(it * 100).toInt()}%" } ?: ""}"),
                                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold),
                                        color = palette.onPrimaryContainer,
                                        maxLines = 1,
                                    )
                                }
                            }
                        } else {
                            AccelaButton(
                                text = if (result.downloaded) tr("Download again", "Baixar de novo") else tr("Download zip", "Baixar zip"),
                                onClick = onDownload,
                                enabled = !anyDownloading,
                                modifier = Modifier.weight(1.55f),
                                height = 38.dp,
                                contentPadding = PaddingValues(horizontal = 8.dp),
                                textStyle = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                            )
                        }
                        Box(modifier = Modifier.weight(1f).height(38.dp)) {
                            Surface(
                                onClick = { menuOpen = true },
                                enabled = !downloading,
                                modifier = Modifier.fillMaxSize(),
                                shape = PillShape,
                                color = palette.surfaceContainerHigh,
                                contentColor = palette.onSurfaceVariant,
                            ) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Outlined.ArrowDropDown, contentDescription = tr("More actions for ${result.name}", "Mais ações para ${result.name}"), modifier = Modifier.size(22.dp))
                                }
                            }
                            DropdownMenu(
                                expanded = menuOpen,
                                onDismissRequest = { menuOpen = false },
                                containerColor = palette.surfaceContainerHigh,
                                shape = RoundedCornerShape(18.dp),
                            ) {
                                DropdownMenuItem(
                                    text = { Text(tr("Copy AppID", "Copiar AppID"), style = MaterialTheme.typography.bodyMedium) },
                                    leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                    onClick = {
                                        menuOpen = false
                                        onCopyAppId()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(tr("Open in Hubcap", "Abrir no Hubcap"), style = MaterialTheme.typography.bodyMedium) },
                                    leadingIcon = { Icon(Icons.Outlined.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                    onClick = {
                                        menuOpen = false
                                        onOpenWeb()
                                    },
                                )
                            }
                        }
                    }
                    if (downloading) {
                        Spacer(Modifier.height(7.dp))
                        MiniProgressBar(
                            progress = downloadFraction ?: 0f,
                            modifier = Modifier.fillMaxWidth(),
                            height = 5.dp,
                        )
                    }
                }
            }
        }
    }
}
