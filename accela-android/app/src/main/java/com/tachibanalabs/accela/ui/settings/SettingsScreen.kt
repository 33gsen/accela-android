@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package com.tachibanalabs.accela.ui.settings

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Downloading
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Gif
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Update
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Badge
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tachibanalabs.accela.ui.components.AccelaButton
import com.tachibanalabs.accela.ui.components.AccelaButtonStyle
import com.tachibanalabs.accela.ui.components.AccelaChip
import com.tachibanalabs.accela.ui.components.AccelaDialog
import com.tachibanalabs.accela.ui.components.AccelaInputField
import com.tachibanalabs.accela.ui.components.AccelaNumberStepper
import com.tachibanalabs.accela.ui.components.AccelaSecretField
import com.tachibanalabs.accela.ui.components.AccelaSegmented
import com.tachibanalabs.accela.ui.components.DockSurfaceMode
import com.tachibanalabs.accela.ui.components.LainGif
import com.tachibanalabs.accela.ui.components.LainGifs
import com.tachibanalabs.accela.ui.components.LocalDockInsets
import com.tachibanalabs.accela.ui.components.LocalTabActive
import com.tachibanalabs.accela.ui.components.MonospaceValuePanel
import com.tachibanalabs.accela.ui.components.OnTabReselect
import com.tachibanalabs.accela.ui.components.PressDefaults
import com.tachibanalabs.accela.ui.components.SettingRow
import com.tachibanalabs.accela.ui.components.SettingSwitchRow
import com.tachibanalabs.accela.ui.components.SettingValueRow
import com.tachibanalabs.accela.ui.components.accelaTopInset
import com.tachibanalabs.accela.ui.components.expressiveSelectable
import com.tachibanalabs.accela.ui.components.heroGlow
import com.tachibanalabs.accela.ui.i18n.AppLanguage
import com.tachibanalabs.accela.ui.i18n.AppText
import com.tachibanalabs.accela.ui.hubcap.HubcapCopy
import com.tachibanalabs.accela.ui.hubcap.copiedHubcapKey
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.onboarding.isIgnoringBatteryOptimizations
import com.tachibanalabs.accela.ui.onboarding.openBatteryOptimizationSettings
import com.tachibanalabs.accela.ui.state.AppController
import com.tachibanalabs.accela.ui.state.AppUiState
import com.tachibanalabs.accela.ui.state.HubcapErrorKind
import com.tachibanalabs.accela.ui.state.HubcapStatus
import com.tachibanalabs.accela.ui.theme.StatusTone
import com.tachibanalabs.accela.ui.state.TestState
import com.tachibanalabs.accela.ui.state.formatBytes
import com.tachibanalabs.accela.ui.state.formatInt
import com.tachibanalabs.accela.ui.theme.AccelaHaptic
import com.tachibanalabs.accela.ui.theme.AccelaMotion
import com.tachibanalabs.accela.ui.theme.AccentPreset
import com.tachibanalabs.accela.ui.theme.LocalAccelaColors
import com.tachibanalabs.accela.ui.theme.LocalAccelaHaptics
import com.tachibanalabs.accela.ui.theme.ThemeMode
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion
import com.tachibanalabs.accela.util.StoragePaths
import kotlinx.coroutines.launch

/**
 * Settings — full M3E composition (2026-12-17 rework).
 *
 *  - Editorial hero: Lain art in a cookie, the page headline and live status tiles (Hubcap account /
 *    daily usage, free space, engine) instead of a page overline.
 *  - Portrait: one scrolling column with a sticky section navigator (chips follow the scroll; tap
 *    scrolls there). Landscape / Thor: list-detail — section list on the left, the chosen section
 *    morphs in on the right.
 *  - Every section is a large tonal card whose header carries the title + a summary of its current
 *    state; no section overlines, no hairlines. Dependent rows expand/collapse with springs.
 *  - Every feature from before is preserved (account, downloads, post-processing, colour,
 *    appearance, language, Companion on Thor, system, about, reset, folder picker) plus the new
 *    "Feel" controls (haptics, reduce dynamic blur).
 */
@Composable
fun SettingsScreen(
    state: AppUiState,
    controller: AppController,
    snackbarHostState: SnackbarHostState,
    onOpenCredits: () -> Unit,
    onOpenStatus: () -> Unit,
    onOpenConsole: () -> Unit,
    onOpenHubcapSite: () -> Unit,
    onOpenPalcoFullscreen: () -> Unit,
    onTestPalco: () -> Unit,
    onRequestStorage: () -> Unit,
    onRequestNotifications: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onSnackbar: (String) -> Unit,
    onOpenOnboarding: () -> Unit = {},
    modifier: Modifier = Modifier,
    palcoActive: Boolean = false,
    palcoStatus: String? = null,
    /** Section to open from outside (the update notification); [onSectionOpened] clears it. */
    openSection: SettingsSectionId? = null,
    onSectionOpened: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = state.settings
    val stage = state.stageDisplay
    val stageAvailable = stage != null

    var keyInput by rememberSaveable { mutableStateOf(settings.hubcapApiKey) }
    var keyVisible by remember { mutableStateOf(false) }
    var showDestDialog by remember { mutableStateOf(false) }
    var showFolderPicker by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }
    var destInput by remember { mutableStateOf(settings.destination) }
    var batteryOk by remember { mutableStateOf(isIgnoringBatteryOptimizations(context)) }
    val defaultDestination = remember { StoragePaths.defaultDestination() }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        batteryOk = isIgnoringBatteryOptimizations(context)
    }
    LaunchedEffect(settings.hubcapApiKey) {
        if (settings.hubcapApiKey != keyInput && settings.hubcapApiKey.isNotEmpty()) keyInput = settings.hubcapApiKey
    }
    LaunchedEffect(settings.destination) { destInput = settings.destination }

    fun notify(message: String) {
        scope.launch { snackbarHostState.showSnackbar(message) }
    }

    var requested by remember { mutableStateOf<SettingsSectionId?>(null) }
    LaunchedEffect(openSection) {
        if (openSection != null) {
            requested = openSection
            onSectionOpened()
        }
    }

    val sections = remember(stageAvailable) { SettingsLayout.sections(stageAvailable) }
    val env = SettingsEnv(
        state = state,
        controller = controller,
        keyInput = keyInput,
        onKeyInput = { keyInput = it },
        keyVisible = keyVisible,
        onToggleKeyVisible = { keyVisible = !keyVisible },
        batteryOk = batteryOk,
        onBatteryRecheck = { batteryOk = isIgnoringBatteryOptimizations(context) },
        notify = ::notify,
        onEditDestination = {
            destInput = settings.destination
            showDestDialog = true
        },
        onReset = { showResetDialog = true },
        onOpenCredits = onOpenCredits,
        onOpenStatus = onOpenStatus,
        onOpenConsole = onOpenConsole,
        onOpenHubcapSite = onOpenHubcapSite,
        onOpenPalcoFullscreen = onOpenPalcoFullscreen,
        onTestPalco = onTestPalco,
        onRequestStorage = onRequestStorage,
        onRequestNotifications = onRequestNotifications,
        onOpenAppSettings = onOpenAppSettings,
        onOpenOnboarding = onOpenOnboarding,
        palcoActive = palcoActive,
        palcoStatus = palcoStatus,
        onOpenSection = { requested = it },
    )

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        if (SettingsLayout.twoPane(maxWidth.value, maxHeight.value)) {
            SettingsTwoPane(env, sections, requested, onOpened = { requested = null })
        } else {
            SettingsSingleColumn(env, sections, requested, onOpened = { requested = null })
        }
    }

    if (showDestDialog) {
        val extra = LocalAccelaColors.current
        val palette = MaterialTheme.colorScheme
        AccelaDialog(
            title = tr("Destination folder", "Pasta destino"),
            body = tr(
                "Where finished games are saved (one subfolder per game). Default is ${StoragePaths.displayPath(defaultDestination)}. Free now: ${state.storageFreeBytes?.let { formatBytes(it) } ?: "—"}.",
                "Onde os jogos prontos são salvos (um subdiretório por jogo). O padrão é ${StoragePaths.displayPath(defaultDestination)}. Livre agora: ${state.storageFreeBytes?.let { formatBytes(it) } ?: "—"}.",
            ),
            confirmLabel = tr("Save", "Salvar"),
            dismissLabel = tr("Cancel", "Cancelar"),
            icon = Icons.Outlined.FolderOpen,
            onConfirm = {
                controller.setDestination(destInput)
                showDestDialog = false
                notify(tr("Destination updated", "Destino atualizado"))
            },
            onDismiss = { showDestDialog = false },
            extraContent = {
                MonospaceValuePanel(
                    value = StoragePaths.displayPath(destInput.ifBlank { settings.destination }),
                    label = tr("Current folder", "Pasta atual"),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AccelaButton(
                        text = tr("Pick folder", "Escolher pasta"),
                        onClick = {
                            showDestDialog = false
                            showFolderPicker = true
                        },
                        icon = Icons.Outlined.FolderOpen,
                        style = AccelaButtonStyle.TONAL,
                        modifier = Modifier.weight(1.1f),
                        height = 44.dp,
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        textStyle = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                    )
                    AccelaButton(
                        text = tr("Use default", "Usar padrão"),
                        onClick = { destInput = defaultDestination },
                        style = AccelaButtonStyle.OUTLINED,
                        modifier = Modifier.weight(0.9f),
                        height = 44.dp,
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        textStyle = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                    )
                }
                AccelaInputField(
                    value = destInput,
                    onValueChange = { destInput = it },
                    placeholder = StoragePaths.displayPath(defaultDestination),
                    label = tr("Or type the path", "Ou digite o caminho"),
                    monospace = true,
                    shape = RoundedCornerShape(18.dp),
                    contentDescription = tr("Destination folder path", "Caminho da pasta destino"),
                )
                AnimatedVisibility(
                    visible = destInput.isNotBlank() && !StoragePaths.isUnderPrimary(StoragePaths.resolvePrimaryAlias(destInput)),
                    enter = expandVertically(AccelaMotion.morph()) + fadeIn(),
                    exit = shrinkVertically(AccelaMotion.morph()) + fadeOut(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(extra.warningContainer.copy(alpha = 0.45f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Outlined.Warning, contentDescription = null, tint = extra.warning, modifier = Modifier.size(16.dp))
                        Text(
                            text = tr(
                                "Folders outside primary storage are not visible to the engine. Prefer picking through the folder picker.",
                                "Pastas fora do armazenamento primário não ficam visíveis ao motor. Prefira escolher pelo seletor.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            },
        )
    }

    if (showFolderPicker) {
        FolderPickerDialog(
            initialPath = settings.destination,
            onDismiss = { showFolderPicker = false },
            onPick = { picked ->
                showFolderPicker = false
                controller.setDestination(picked)
                notify(tr("Destination: ${StoragePaths.displayPath(picked)}", "Destino: ${StoragePaths.displayPath(picked)}"))
            },
        )
    }

    if (showResetDialog) {
        AccelaDialog(
            title = tr("Restore default settings?", "Restaurar ajustes padrão?"),
            body = if (stageAvailable) {
                tr(
                    "Downloads, post-processing, appearance, haptics, blur, GIFs, community data, updates and Companion go back to defaults. Your Hubcap key and recent searches are kept.",
                    "Downloads, pós-processamento, aparência, vibração, desfoque, GIFs, dados da comunidade, atualizações e Companion voltam ao padrão. Sua chave do Hubcap e buscas recentes são mantidas.",
                )
            } else {
                tr(
                    "Downloads, post-processing, appearance, haptics, blur, GIFs, community data and updates go back to defaults. Your Hubcap key and recent searches are kept.",
                    "Downloads, pós-processamento, aparência, vibração, desfoque, GIFs, dados da comunidade e atualizações voltam ao padrão. Sua chave do Hubcap e buscas recentes são mantidas.",
                )
            },
            confirmLabel = tr("Restore", "Restaurar"),
            dismissLabel = tr("Cancel", "Cancelar"),
            destructive = true,
            icon = Icons.Outlined.Warning,
            onConfirm = {
                showResetDialog = false
                controller.resetSettings()
                notify(tr("Settings restored", "Ajustes restaurados"))
            },
            onDismiss = { showResetDialog = false },
        )
    }
}

/** Everything a section needs, gathered once (keeps section composables small and stable). */
private class SettingsEnv(
    val state: AppUiState,
    val controller: AppController,
    val keyInput: String,
    val onKeyInput: (String) -> Unit,
    val keyVisible: Boolean,
    val onToggleKeyVisible: () -> Unit,
    val batteryOk: Boolean,
    val onBatteryRecheck: () -> Unit,
    val notify: (String) -> Unit,
    val onEditDestination: () -> Unit,
    val onReset: () -> Unit,
    val onOpenCredits: () -> Unit,
    val onOpenStatus: () -> Unit,
    val onOpenConsole: () -> Unit,
    val onOpenHubcapSite: () -> Unit,
    val onOpenPalcoFullscreen: () -> Unit,
    val onTestPalco: () -> Unit,
    val onRequestStorage: () -> Unit,
    val onRequestNotifications: () -> Unit,
    val onOpenAppSettings: () -> Unit,
    val onOpenOnboarding: () -> Unit,
    val palcoActive: Boolean,
    val palcoStatus: String?,
    val onOpenSection: (SettingsSectionId) -> Unit,
)

// =============================================================================================
// Compositions
// =============================================================================================

/** Sticky chips: 40 dp chips + 8 dp above and below. */
private val NAVIGATOR_HEIGHT = 56.dp

@Composable
private fun SettingsSingleColumn(
    env: SettingsEnv,
    sections: List<SettingsSectionId>,
    requested: SettingsSectionId?,
    onOpened: () -> Unit,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val dock = LocalDockInsets.current
    val firstSectionIndex = 2 // hero, sticky navigator
    val navigatorPx = with(LocalDensity.current) { NAVIGATOR_HEIGHT.roundToPx() }
    val reduced = rememberReducedMotion()
    suspend fun show(id: SettingsSectionId) {
        val index = SettingsLayout.indexOf(id, sections, firstSectionIndex)
        if (reduced) listState.scrollToItem(index, -navigatorPx) else listState.animateScrollToItem(index, -navigatorPx)
    }
    val active by remember(sections, navigatorPx) {
        derivedStateOf {
            SettingsLayout.activeFor(
                // The navigator stays on top of the list: what is only visible behind it doesn't count.
                firstVisibleIndex = listState.layoutInfo.visibleItemsInfo
                    .firstOrNull { it.key != "nav" && it.offset + it.size > navigatorPx }?.index ?: 0,
                sections = sections,
                firstSectionIndex = firstSectionIndex,
                atEnd = !listState.canScrollForward && listState.firstVisibleItemIndex > 0,
            )
        }
    }
    OnTabReselect("settings") { listState.animateScrollToItem(0) }
    LaunchedEffect(requested) {
        if (requested != null) {
            try {
                show(requested)
            } finally {
                onOpened()
            }
        }
    }
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .accelaTopInset()
            .imePadding(),
        contentPadding = PaddingValues(bottom = dock.calculateBottomPadding() + 16.dp),
    ) {
        item(key = "hero") {
            Box(Modifier.padding(horizontal = 16.dp).padding(top = 12.dp, bottom = 12.dp)) {
                SettingsHero(env, compact = false)
            }
        }
        stickyHeader(key = "nav") {
            SectionNavigatorChips(
                sections = sections,
                active = active,
                updateAvailable = env.state.appUpdate.available,
                onSelect = { id -> scope.launch { show(id) } },
            )
        }
        sections.forEach { id ->
            item(key = id.name) {
                Box(Modifier.padding(horizontal = 16.dp).padding(top = 12.dp)) {
                    SectionCard(id, env)
                }
            }
        }
        item(key = "signoff") { SettingsSignOff(env) }
    }
}

@Composable
private fun SettingsTwoPane(
    env: SettingsEnv,
    sections: List<SettingsSectionId>,
    requested: SettingsSectionId?,
    onOpened: () -> Unit,
) {
    var selected by rememberSaveable { mutableStateOf(SettingsSectionId.ACCOUNT) }
    if (selected !in sections) selected = sections.first()
    LaunchedEffect(requested) {
        if (requested != null) {
            selected = requested
            onOpened()
        }
    }
    val reduced = rememberReducedMotion()
    val dock = LocalDockInsets.current
    OnTabReselect("settings") { selected = sections.first() }
    Row(
        modifier = Modifier
            .fillMaxSize()
            .accelaTopInset()
            .imePadding()
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Column(
            modifier = Modifier
                .weight(0.9f)
                .widthIn(max = 420.dp)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(top = 12.dp, bottom = dock.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SettingsHero(env, compact = true)
            SectionNavigatorList(sections = sections, active = selected, env = env, onSelect = { selected = it })
        }
        AnimatedContent(
            targetState = selected,
            transitionSpec = {
                if (reduced) {
                    fadeIn(tween(90)) togetherWith fadeOut(tween(60))
                } else {
                    val down = targetState.ordinal > initialState.ordinal
                    (fadeIn(tween(220, delayMillis = 50)) + slideInVertically(AccelaMotion.morph()) { if (down) it / 8 else -it / 8 } + scaleIn(initialScale = 0.97f)) togetherWith
                        (fadeOut(tween(110)) + slideOutVertically(tween(160)) { if (down) -it / 14 else it / 14 } + scaleOut(targetScale = 0.98f))
                }
            },
            label = "settings-detail",
            modifier = Modifier.weight(1.25f).fillMaxHeight(),
        ) { id ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(top = 12.dp, bottom = dock.calculateBottomPadding() + 16.dp),
            ) {
                SectionCard(id, env)
                if (id == SettingsSectionId.ABOUT) SettingsSignOff(env)
            }
        }
    }
}

// =============================================================================================
// Hero + navigators
// =============================================================================================

@Composable
private fun SettingsHero(env: SettingsEnv, compact: Boolean) {
    val palette = MaterialTheme.colorScheme
    val extra = LocalAccelaColors.current
    val state = env.state
    val account = state.hubcap.account
    Surface(
        shape = RoundedCornerShape(32.dp),
        color = palette.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(
                    modifier = Modifier
                        .size(if (compact) 64.dp else 76.dp)
                        .clip(MaterialShapes.Cookie9Sided.toShape())
                        .background(palette.primaryContainer)
                        // Clip first so the glow stays inside the cookie silhouette (previously it
                        // was drawn before the clip, leaving a dark square around the art).
                        .heroGlow(extra.glowRose, 0.35f),
                    contentAlignment = Alignment.Center,
                ) {
                    LainGif(
                        // Lain portrait (square crop) reads cleanly inside the cookie; the old wide
                        // NAVI logo got cropped mid-word inside a square.
                        gifRes = LainGifs.MAIN,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                        animated = state.settings.gifEnabled,
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = tr("Settings", "Ajustes"),
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
                        color = palette.onSurface,
                    )
                    Text(
                        text = "ACCELA v${state.versionName}" + if (state.appUpdate.available) " · ${appUpdateSummary(state.appUpdate)}" else "",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.onSurfaceVariant,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                val (accountLabel, accountTone) = when {
                    !state.settings.hasApiKey -> tr("No key", "Sem chave") to StatusTone.WARNING
                    account.status == HubcapStatus.ONLINE -> (account.username ?: tr("Online", "Online")) to StatusTone.SUCCESS
                    account.status == HubcapStatus.CHECKING -> tr("Checking…", "Verificando…") to StatusTone.NEUTRAL
                    account.status == HubcapStatus.OFFLINE || account.status == HubcapStatus.CLOUDFLARE -> tr("Offline", "Offline") to StatusTone.ERROR
                    else -> tr("Not checked", "Não verificado") to StatusTone.NEUTRAL
                }
                HeroTile(
                    icon = Icons.Outlined.AccountCircle,
                    label = "Hubcap",
                    value = accountLabel,
                    tone = accountTone,
                    progress = if (account.dailyLimit > 0) (account.dailyUsage.toFloat() / account.dailyLimit).coerceIn(0f, 1f) else null,
                    modifier = Modifier.weight(1f),
                )
                HeroTile(
                    icon = Icons.Outlined.Storage,
                    label = tr("Free", "Livre"),
                    value = state.storageFreeBytes?.let { formatBytes(it) } ?: "—",
                    tone = StatusTone.NEUTRAL,
                    modifier = Modifier.weight(1f),
                )
                HeroTile(
                    icon = Icons.Outlined.Memory,
                    label = tr("Engine", "Motor"),
                    value = if (state.engine.available) tr("Ready", "Pronto") else state.engine.label,
                    tone = state.engine.tone,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun HeroTile(
    icon: ImageVector,
    label: String,
    value: String,
    tone: StatusTone,
    modifier: Modifier = Modifier,
    progress: Float? = null,
) {
    val palette = MaterialTheme.colorScheme
    val extra = LocalAccelaColors.current
    val toneColor = when (tone) {
        StatusTone.SUCCESS -> extra.success
        StatusTone.WARNING -> extra.warning
        StatusTone.ERROR -> palette.error
        else -> palette.primary
    }
    Surface(shape = RoundedCornerShape(22.dp), color = palette.surfaceContainerHigh, modifier = modifier) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(icon, contentDescription = null, tint = toneColor, modifier = Modifier.size(16.dp))
                Text(label, style = MaterialTheme.typography.labelMedium, color = palette.onSurfaceVariant, maxLines = 1)
            }
            AnimatedContent(
                targetState = value,
                transitionSpec = { (fadeIn(tween(200)) + slideInVertically { it / 3 }) togetherWith (fadeOut(tween(120)) + slideOutVertically { -it / 3 }) },
                label = "hero-tile",
            ) { v ->
                Text(
                    text = v,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = palette.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (progress != null) {
                LinearWavyProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    color = toneColor,
                    trackColor = palette.surfaceContainerHighest,
                )
            }
        }
    }
}

@Composable
private fun sectionTitle(id: SettingsSectionId): String = when (id) {
    SettingsSectionId.ACCOUNT -> tr("Account", "Conta")
    SettingsSectionId.DOWNLOADS -> tr("Downloads", "Downloads")
    SettingsSectionId.PROCESSING -> tr("Post-processing", "Pós-processamento")
    SettingsSectionId.LOOK -> tr("Color & look", "Cor e visual")
    SettingsSectionId.FEEL -> tr("Feel", "Toque")
    SettingsSectionId.LANGUAGE -> tr("Language", "Idioma")
    SettingsSectionId.COMPANION -> tr("Companion", "Companion")
    SettingsSectionId.SYSTEM -> tr("System", "Sistema")
    SettingsSectionId.UPDATES -> tr("Updates", "Atualizações")
    SettingsSectionId.ABOUT -> tr("About", "Sobre")
}

private fun sectionIcon(id: SettingsSectionId): ImageVector = when (id) {
    SettingsSectionId.ACCOUNT -> Icons.Outlined.Key
    SettingsSectionId.DOWNLOADS -> Icons.Outlined.Downloading
    SettingsSectionId.PROCESSING -> Icons.Outlined.Security
    SettingsSectionId.LOOK -> Icons.Outlined.Palette
    SettingsSectionId.FEEL -> Icons.Outlined.Vibration
    SettingsSectionId.LANGUAGE -> Icons.Outlined.Language
    SettingsSectionId.COMPANION -> Icons.Outlined.Devices
    SettingsSectionId.SYSTEM -> Icons.Outlined.Tune
    SettingsSectionId.UPDATES -> Icons.Outlined.Update
    SettingsSectionId.ABOUT -> Icons.Outlined.Info
}

/** One-line summary of a section's current state (shown under its title and in the list). */
@Composable
private fun sectionSummary(id: SettingsSectionId, env: SettingsEnv): String {
    val s = env.state.settings
    val account = env.state.hubcap.account
    return when (id) {
        SettingsSectionId.ACCOUNT -> when {
            !s.hasApiKey -> tr("No Hubcap key yet", "Sem chave do Hubcap ainda")
            account.username != null -> tr("Signed in as ${account.username}", "Conectado como ${account.username}")
            else -> tr("Hubcap key saved", "Chave do Hubcap salva")
        }
        SettingsSectionId.DOWNLOADS -> tr("${s.maxDownloads} at a time · ", "${s.maxDownloads} por vez · ") + StoragePaths.displayPath(s.destination).substringAfterLast('/')
        SettingsSectionId.PROCESSING -> listOfNotNull(
            if (s.runSteamless) tr("preparation", "preparação") else null,
            if (s.autoSkipSingleChoice) tr("auto-skip", "pular auto") else null,
        ).ifEmpty { listOf(tr("No extra steps", "Sem etapas extras")) }.joinToString(" · ").replaceFirstChar { it.uppercase() }
        SettingsSectionId.LOOK -> if (s.themeModeEnum() == ThemeMode.DYNAMIC) "Material You" else accentName(s.accentPreset()) +
            if (s.pureBlack) tr(" · pure black", " · preto puro") else ""
        SettingsSectionId.FEEL -> listOf(
            if (s.hapticsEnabled) tr("Haptics on", "Vibração ligada") else tr("Haptics off", "Vibração desligada"),
            if (s.reduceDynamicBlur) tr("blur reduced", "desfoque reduzido") else tr("frosted dock", "dock fosco"),
        ).joinToString(" · ")
        SettingsSectionId.LANGUAGE -> AppText.language.nativeLabel
        SettingsSectionId.COMPANION -> if (s.secondScreenEnabled) tr("On · screen 2", "Ligado · tela 2") else tr("Off", "Desligado")
        SettingsSectionId.SYSTEM -> env.state.engine.label
        SettingsSectionId.UPDATES -> appUpdateSummary(env.state.appUpdate)
        SettingsSectionId.ABOUT -> "v${env.state.versionName}"
    }
}

@Composable
private fun accentName(preset: AccentPreset): String = when (preset) {
    AccentPreset.ROSE_LAIN -> "Lain"
    AccentPreset.CIANO_WIRED -> "Wired"
    AccentPreset.AMBER_SONIC -> tr("Amber", "Âmbar")
}

@Composable
private fun SectionNavigatorChips(
    sections: List<SettingsSectionId>,
    active: SettingsSectionId,
    updateAvailable: Boolean,
    onSelect: (SettingsSectionId) -> Unit,
) {
    val palette = MaterialTheme.colorScheme
    val scroll = rememberScrollState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.background.copy(alpha = 0.94f))
            .horizontalScroll(scroll)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        sections.forEach { id ->
            AccelaChip(
                text = sectionTitle(id),
                selected = id == active,
                onClick = { onSelect(id) },
                count = if (id == SettingsSectionId.UPDATES && updateAvailable) 1 else null,
                leadingIcon = if (id == active) null else sectionIcon(id),
                height = 40.dp,
            )
        }
    }
}

@Composable
private fun SectionNavigatorList(
    sections: List<SettingsSectionId>,
    active: SettingsSectionId,
    env: SettingsEnv,
    onSelect: (SettingsSectionId) -> Unit,
) {
    val palette = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(28.dp), color = palette.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            sections.forEach { id ->
                val selected = id == active
                val container by animateColorAsState(
                    if (selected) palette.secondaryContainer else Color.Transparent,
                    animationSpec = spring(stiffness = 600f),
                    label = "nav-container",
                )
                val corner by animateDpAsState(if (selected) 26.dp else 18.dp, spring(dampingRatio = 0.6f, stiffness = 500f), label = "nav-corner")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 60.dp)
                        .clip(RoundedCornerShape(corner))
                        .background(container)
                        .expressiveSelectable(selected = selected, pressedScale = PressDefaults.Row, onClick = { onSelect(id) })
                        .semantics { this.selected = selected }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        sectionIcon(id),
                        contentDescription = null,
                        tint = if (selected) palette.onSecondaryContainer else palette.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            sectionTitle(id),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold),
                            color = if (selected) palette.onSecondaryContainer else palette.onSurface,
                        )
                        Text(
                            sectionSummary(id, env),
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (id == SettingsSectionId.UPDATES && env.state.appUpdate.available) Badge(containerColor = palette.primary)
                }
            }
        }
    }
}

// =============================================================================================
// Section cards
// =============================================================================================

@Composable
private fun SectionCard(id: SettingsSectionId, env: SettingsEnv) {
    SettingsCard(
        title = sectionTitle(id),
        summary = sectionSummary(id, env),
        icon = sectionIcon(id),
    ) {
        when (id) {
            SettingsSectionId.ACCOUNT -> AccountSection(env)
            SettingsSectionId.DOWNLOADS -> DownloadsSection(env)
            SettingsSectionId.PROCESSING -> ProcessingSection(env)
            SettingsSectionId.LOOK -> LookSection(env)
            SettingsSectionId.FEEL -> FeelSection(env)
            SettingsSectionId.LANGUAGE -> LanguageSection(env)
            SettingsSectionId.COMPANION -> CompanionSection(env)
            SettingsSectionId.SYSTEM -> SystemSection(env)
            SettingsSectionId.UPDATES -> UpdatesSection(env.state, env.controller, env.notify, env.onRequestNotifications)
            SettingsSectionId.ABOUT -> AboutSection(env)
        }
    }
}

/** Large tonal M3E card; the header (cookie icon + title + live summary) replaces overlines. */
@Composable
private fun SettingsCard(
    title: String,
    summary: String,
    icon: ImageVector,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(32.dp),
        color = palette.surfaceContainerLow,
    ) {
        Column(Modifier.padding(vertical = 8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(MaterialShapes.Cookie6Sided.toShape())
                        .background(palette.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = palette.onPrimaryContainer, modifier = Modifier.size(22.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
                        color = palette.onSurface,
                    )
                    AnimatedContent(
                        targetState = summary,
                        transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) },
                        label = "section-summary",
                    ) { text ->
                        Text(
                            text,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            content()
        }
    }
}

@Composable
private fun AccountSection(env: SettingsEnv) {
    val palette = MaterialTheme.colorScheme
    val extra = LocalAccelaColors.current
    val state = env.state
    val settings = state.settings
    val account = state.hubcap.account
    val context = LocalContext.current
    val testing = state.hubcap.testState == TestState.TESTING
    val pasting = env.keyInput.isBlank() && !testing
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AnimatedVisibility(
            visible = !settings.hasApiKey,
            enter = expandVertically(AccelaMotion.morph()) + fadeIn(),
            exit = shrinkVertically(AccelaMotion.morph()) + fadeOut(),
        ) {
            Text(HubcapCopy.accountIntro(), style = MaterialTheme.typography.bodyMedium, color = palette.onSurfaceVariant)
        }
        AccelaSecretField(
            value = env.keyInput,
            onValueChange = env.onKeyInput,
            visible = env.keyVisible,
            onToggleVisible = env.onToggleKeyVisible,
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            AccelaButton(
                text = if (testing) HubcapCopy.testing() else if (pasting) HubcapCopy.pasteKey() else HubcapCopy.saveAndTest(),
                onClick = {
                    if (pasting) {
                        val copied = context.copiedHubcapKey()
                        if (copied != null) env.onKeyInput(copied) else env.notify(HubcapCopy.nothingToPaste())
                    } else {
                        env.controller.saveAndTestKey(env.keyInput)
                    }
                },
                icon = if (pasting) Icons.Outlined.ContentPaste else Icons.Outlined.Key,
                enabled = !testing,
                modifier = Modifier.weight(1f),
                height = 48.dp,
                contentPadding = PaddingValues(horizontal = 10.dp),
                textStyle = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
            )
            AccelaButton(
                text = HubcapCopy.openHubcap(),
                onClick = env.onOpenHubcapSite,
                trailingIcon = Icons.AutoMirrored.Outlined.OpenInNew,
                style = AccelaButtonStyle.TONAL,
                modifier = Modifier.weight(0.9f),
                height = 48.dp,
                contentPadding = PaddingValues(horizontal = 10.dp),
                textStyle = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
            )
        }
        Text(
            text = if (settings.hasApiKey) HubcapCopy.accountSiteNote() else HubcapCopy.accountHowTo(),
            style = MaterialTheme.typography.bodySmall,
            color = palette.onSurfaceVariant,
        )
        // Test result morphs in under the actions (never a jump).
        val testMessage = state.hubcap.testMessage
        AnimatedVisibility(
            visible = testMessage != null,
            enter = expandVertically(AccelaMotion.morph()) + fadeIn(),
            exit = shrinkVertically(AccelaMotion.morph()) + fadeOut(),
        ) {
            val isError = state.hubcap.testState == TestState.ERROR
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (isError) palette.errorContainer.copy(alpha = 0.45f) else extra.successContainer.copy(alpha = 0.6f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    if (isError) Icons.Outlined.Warning else Icons.Outlined.Check,
                    contentDescription = null,
                    tint = if (isError) palette.error else extra.success,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = testMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (settings.hasApiKey) {
            Surface(shape = RoundedCornerShape(22.dp), color = palette.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val statusColor = when (account.status) {
                            HubcapStatus.ONLINE -> extra.success
                            HubcapStatus.CHECKING -> extra.warning
                            HubcapStatus.OFFLINE, HubcapStatus.CLOUDFLARE -> palette.error
                            else -> palette.onSurfaceVariant
                        }
                        Box(Modifier.size(10.dp).clip(CircleShape).background(statusColor))
                        Text(
                            text = when (account.status) {
                                HubcapStatus.ONLINE -> tr("Online", "Online")
                                HubcapStatus.CHECKING -> tr("Checking…", "Verificando…")
                                HubcapStatus.OFFLINE -> tr("Offline", "Offline")
                                HubcapStatus.CLOUDFLARE -> tr("Cloudflare check", "Verificação Cloudflare")
                                HubcapStatus.NO_KEY -> tr("No key", "Sem chave")
                                HubcapStatus.UNKNOWN -> tr("Not checked", "Não verificado")
                            },
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = palette.onSurface,
                        )
                        if (account.username != null) {
                            Text(
                                text = "· ${account.username}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                    if (account.dailyLimit > 0) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(tr("Daily usage", "Uso diário"), style = MaterialTheme.typography.bodyMedium, color = palette.onSurfaceVariant)
                            Spacer(Modifier.weight(1f))
                            Text(
                                text = "${account.dailyUsage} / ${account.dailyLimit}",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                                color = palette.onSurface,
                            )
                        }
                        LinearWavyProgressIndicator(
                            progress = { (account.dailyUsage.toFloat() / account.dailyLimit.toFloat()).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                            color = palette.primary,
                            trackColor = palette.surfaceContainerHighest,
                        )
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = tr("${formatInt(account.totalCalls)} calls in total", "${formatInt(account.totalCalls)} chamadas no total"),
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.onSurfaceVariant,
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                text = if (account.expiresAt != null) tr("Expires ${account.expiresAt}", "Expira ${account.expiresAt}") else tr("Never expires", "Não expira"),
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.onSurfaceVariant,
                            )
                        }
                    }
                    if (account.errorTitle != null && account.errorKind != HubcapErrorKind.NONE) {
                        Text(
                            text = "${account.errorTitle} — ${account.errorBody.orEmpty()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.error,
                        )
                    }
                }
            }
            AccelaButton(
                text = tr("Remove Hubcap key", "Remover chave do Hubcap"),
                onClick = {
                    env.controller.clearApiKey()
                    env.onKeyInput("")
                    env.notify(tr("Hubcap key removed", "Chave do Hubcap removida"))
                },
                icon = Icons.Outlined.Delete,
                style = AccelaButtonStyle.GHOST,
                height = 44.dp,
                contentPadding = PaddingValues(horizontal = 10.dp),
                textStyle = MaterialTheme.typography.labelLarge.copy(fontSize = 13.5.sp, color = palette.error),
            )
        }
    }
}

@Composable
private fun DownloadsSection(env: SettingsEnv) {
    val state = env.state
    val settings = state.settings
    SettingValueRow(
        title = tr("Destination folder", "Pasta destino"),
        value = StoragePaths.displayPath(settings.destination),
        subtitle = tr("Pick a folder or type the path", "Escolher pasta ou digitar o caminho"),
        icon = Icons.Outlined.FolderOpen,
        onClick = env.onEditDestination,
    )
    SettingRow(
        title = tr("Simultaneous downloads", "Downloads simultâneos"),
        subtitle = tr("More downloads = more bandwidth and battery", "Mais downloads = mais banda e bateria"),
        icon = Icons.Outlined.Downloading,
        trailing = {
            AccelaNumberStepper(value = settings.maxDownloads, onValueChange = { env.controller.setMaxDownloads(it) })
        },
    )
    SettingSwitchRow(
        title = tr("Progress notifications", "Notificações de progresso"),
        subtitle = if (state.permission.notifications) {
            tr("We let you know when the download finishes", "Avisamos quando o download terminar")
        } else {
            tr("Notification permission pending", "Permissão de notificações pendente")
        },
        icon = Icons.Outlined.Notifications,
        checked = settings.notificationsEnabled && state.permission.notifications,
        onCheckedChange = { enabled ->
            if (enabled && !state.permission.notifications) env.onRequestNotifications() else env.controller.setNotifications(enabled)
        },
    )
}

@Composable
private fun ProcessingSection(env: SettingsEnv) {
    val settings = env.state.settings
    SettingSwitchRow(
        title = tr("Prepare the game", "Preparar o jogo"),
        subtitle = tr("Gets the game's files ready to run, when needed", "Deixa os arquivos do jogo prontos para rodar, quando necessário"),
        icon = Icons.Outlined.Tune,
        checked = settings.runSteamless,
        onCheckedChange = { env.controller.setRunSteamless(it) },
    )
    SettingSwitchRow(
        title = tr("Skip selection with a single option", "Pular seleção com uma opção"),
        subtitle = tr("If only one content item is recommended, go straight to the queue", "Se houver só um item de conteúdo recomendado, vai direto para a fila"),
        icon = Icons.Outlined.Refresh,
        checked = settings.autoSkipSingleChoice,
        onCheckedChange = { env.controller.setAutoSkip(it) },
    )
}

@Composable
private fun LookSection(env: SettingsEnv) {
    val settings = env.state.settings
    val mode = settings.themeModeEnum()
    val accent = settings.accentPreset()
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AccelaSegmented(
            options = listOf(ThemeMode.ACCELA, ThemeMode.DYNAMIC),
            selected = mode,
            onSelect = { env.controller.setThemeMode(it) },
            label = { if (it == ThemeMode.DYNAMIC) "Material You" else "Lain" },
            height = 48.dp,
            modifier = Modifier.fillMaxWidth(),
        )
        // Accent swatches only exist for the Lain scheme: they fold away under Material You.
        AnimatedVisibility(
            visible = mode != ThemeMode.DYNAMIC,
            enter = expandVertically(AccelaMotion.morph()) + fadeIn(),
            exit = shrinkVertically(AccelaMotion.morph()) + fadeOut(),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AccentPreset.entries.forEach { preset ->
                    AccentSwatch(
                        preset = preset,
                        label = accentName(preset),
                        selected = preset == accent,
                        onClick = { env.controller.setAccent(preset) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        PalettePreview()
        Text(
            text = tr(
                "Lain rose is the default. Material You follows your wallpaper.",
                "Rosa Lain é o padrão. Material You segue o papel de parede.",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    SettingSwitchRow(
        title = tr("Pure black background", "Fundo preto puro"),
        subtitle = tr("Keeps #000000 as the background even on Material You", "Mantém #000000 como fundo mesmo no Material You"),
        icon = Icons.Outlined.DarkMode,
        checked = settings.pureBlack,
        onCheckedChange = { env.controller.setPureBlack(it) },
    )
    SettingSwitchRow(
        title = tr("Lain GIFs in the hero", "GIFs da Lain no herói"),
        subtitle = tr("Off uses a static fallback; respects reduce motion", "Desligado usa fallback estático; respeita reduzir animações"),
        icon = Icons.Outlined.Gif,
        checked = settings.gifEnabled,
        onCheckedChange = { env.controller.setGifEnabled(it) },
    )
    SettingSwitchRow(
        title = tr("ACCELA sounds", "Sons do ACCELA"),
        subtitle = tr("Optional etw/lall; never looping and never on silent mode", "etw/lall opcionais; nunca em loop e nunca no silencioso"),
        icon = Icons.Outlined.MusicNote,
        checked = settings.soundEnabled,
        onCheckedChange = { env.controller.setSound(it) },
    )
}

/** M3E colour swatch: the selected accent morphs from a circle into a cookie with a check. */
@Composable
private fun AccentSwatch(
    preset: AccentPreset,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = MaterialTheme.colorScheme
    val scale by animateFloatAsState(if (selected) 1f else 0.86f, AccelaMotion.press, label = "swatch-scale")
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(if (selected) palette.secondaryContainer else palette.surfaceContainerHigh)
            .expressiveSelectable(selected = selected, role = Role.RadioButton, pressedScale = PressDefaults.Chip, onClick = onClick)
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AnimatedContent(
            targetState = selected,
            transitionSpec = { (fadeIn(tween(160)) + scaleIn(initialScale = 0.7f, animationSpec = spring(dampingRatio = 0.5f, stiffness = 600f))) togetherWith fadeOut(tween(90)) },
            label = "swatch-shape",
        ) { sel ->
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .clip(if (sel) MaterialShapes.Cookie9Sided.toShape() else CircleShape)
                    .background(preset.primary),
                contentAlignment = Alignment.Center,
            ) {
                if (sel) Icon(Icons.Outlined.Check, contentDescription = null, tint = preset.primaryContainer, modifier = Modifier.size(20.dp))
            }
        }
        Text(
            label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
            color = if (selected) palette.onSecondaryContainer else palette.onSurfaceVariant,
        )
    }
}

/** Live preview of the current scheme's tonal roles (real colours, not decoration). */
@Composable
private fun PalettePreview() {
    val palette = MaterialTheme.colorScheme
    val roles = listOf(
        palette.primary,
        palette.primaryContainer,
        palette.secondaryContainer,
        palette.tertiaryContainer,
        palette.surfaceContainerHighest,
    )
    Row(
        modifier = Modifier.fillMaxWidth().height(28.dp).clip(RoundedCornerShape(14.dp)),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        roles.forEachIndexed { i, c ->
            val color by animateColorAsState(c, tween(720), label = "preview-$i")
            Box(Modifier.weight(if (i == 0) 1.6f else 1f).fillMaxHeight().background(color))
        }
    }
}

@Composable
private fun FeelSection(env: SettingsEnv) {
    val settings = env.state.settings
    val haptics = LocalAccelaHaptics.current
    val blurSupported = Build.VERSION.SDK_INT >= DockSurfaceMode.MIN_BLUR_SDK
    SettingSwitchRow(
        title = tr("Haptics", "Vibração"),
        subtitle = tr(
            "Soft taps on buttons, toggles and the dock; follows the system setting",
            "Toques suaves em botões, chaves e no dock; segue o ajuste do sistema",
        ),
        icon = Icons.Outlined.Vibration,
        checked = settings.hapticsEnabled,
        onCheckedChange = { enabled ->
            env.controller.setHapticsEnabled(enabled)
            // Turning it on answers with one confirm tick (the provider updates next frame).
            if (enabled) haptics.perform(AccelaHaptic.Confirm)
        },
    )
    SettingSwitchRow(
        title = tr("Reduce dynamic blur", "Reduzir desfoque dinâmico"),
        subtitle = if (blurSupported) {
            tr(
                "Swaps the frosted dock for a solid tonal one (saves GPU and battery)",
                "Troca o dock fosco por um tonal sólido (poupa GPU e bateria)",
            )
        } else {
            tr(
                "This Android version always uses the solid tonal dock",
                "Esta versão do Android sempre usa o dock tonal sólido",
            )
        },
        icon = Icons.Outlined.BlurOn,
        checked = settings.reduceDynamicBlur || !blurSupported,
        enabled = blurSupported,
        onCheckedChange = { env.controller.setReduceDynamicBlur(it) },
    )
}

@Composable
private fun LanguageSection(env: SettingsEnv) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AccelaSegmented(
            options = AppLanguage.entries,
            selected = AppText.language,
            onSelect = { lang ->
                AppText.setLanguage(context, lang)
                env.notify(
                    if (lang == AppLanguage.EN) tr("Language set to English", "Idioma definido: English") else tr("Language set to Português (Brasil)", "Idioma definido: Português (Brasil)"),
                )
            },
            label = { it.nativeLabel },
            height = 48.dp,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = tr("English is the default. The change applies immediately.", "Inglês é o padrão. A troca vale na hora."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 6.dp),
        )
    }
}

@Composable
private fun CompanionSection(env: SettingsEnv) {
    val display = env.state.stageDisplay ?: return
    val settings = env.state.settings
    SettingSwitchRow(
        title = tr("Companion (second screen)", "Companion (segunda tela)"),
        subtitle = tr(
            "Second screen detected · ${display.widthPx}×${display.heightPx} · Presentation",
            "Tela 2 detectada · ${display.widthPx}×${display.heightPx} · Presentation",
        ),
        icon = Icons.Outlined.Devices,
        checked = settings.secondScreenEnabled,
        onCheckedChange = { env.controller.setSecondScreenEnabled(it) },
    )
    SettingValueRow(
        title = tr("Test Companion now", "Testar Companion agora"),
        value = if (env.palcoActive) tr("Active", "Ativo") else tr("Open", "Abrir"),
        subtitle = env.palcoStatus,
        icon = Icons.Outlined.Devices,
        onClick = env.onTestPalco,
    )
    SettingValueRow(
        title = tr("Open Companion full screen", "Abrir Companion em tela cheia"),
        value = tr("Screen 1", "Tela 1"),
        subtitle = tr("In-app fallback when the second screen is off, or for testing", "Fallback no app quando a 2ª tela está desligada, ou para testar"),
        icon = Icons.Outlined.Info,
        onClick = env.onOpenPalcoFullscreen,
    )
}

@Composable
private fun SystemSection(env: SettingsEnv) {
    val context = LocalContext.current
    val state = env.state
    SettingValueRow(
        title = tr("Status / Diagnostics", "Status / Diagnóstico"),
        value = tr("Open", "Abrir"),
        subtitle = tr("Permissions, storage, displays, engine, versions", "Permissões, armazenamento, telas, motor, versões"),
        icon = Icons.Outlined.Info,
        onClick = env.onOpenStatus,
    )
    LogConsoleRow(env)
    SettingValueRow(
        title = tr("Permissions", "Permissões"),
        value = buildString {
            append(tr("Files ", "Arquivos "))
            append(if (state.permission.storage || state.permission.allFiles) "✓" else "—")
            append(tr(" · Alerts ", " · Avisos "))
            append(if (state.permission.notifications) "✓" else "—")
        },
        subtitle = tr("Tap to grant whatever is pending", "Toque para conceder o que estiver pendente"),
        icon = Icons.Outlined.Key,
        onClick = {
            when {
                !state.permission.storage -> env.onRequestStorage()
                !state.permission.notifications -> env.onRequestNotifications()
                else -> env.onOpenAppSettings()
            }
        },
    )
    SettingValueRow(
        title = tr("First-run setup / Permissions", "Configuração inicial / Permissões"),
        value = tr("Reopen", "Reabrir"),
        subtitle = tr("Review permissions, battery and destination folder", "Reveja permissões, bateria e pasta destino"),
        icon = Icons.Outlined.Security,
        onClick = env.onOpenOnboarding,
    )
    SettingValueRow(
        title = tr("Battery", "Bateria"),
        value = if (env.batteryOk) tr("Unrestricted", "Sem otimização") else tr("Optimized", "Otimizada"),
        subtitle = tr("Background downloads (FGS) work better without optimization", "Downloads em segundo plano (FGS) funcionam melhor sem otimização"),
        icon = Icons.Outlined.BatteryChargingFull,
        onClick = {
            openBatteryOptimizationSettings(context)
            env.onBatteryRecheck()
        },
    )
    SettingValueRow(
        title = tr("Embedded engine", "Motor embutido"),
        value = state.engine.label,
        subtitle = tr("Downloads the games and gets them ready", "Baixa os jogos e deixa tudo pronto"),
        icon = Icons.Outlined.Memory,
        onClick = env.onOpenStatus,
    )
    SettingSwitchRow(
        title = tr("Community (EmuReady)", "Comunidade (EmuReady)"),
        subtitle = tr(
            "How games run on your device, from emuready.com. Sends only the game's AppID and your device's brand and model. Off: nothing is sent and saved reports are erased.",
            "Como os jogos rodam no seu aparelho, do emuready.com. Envia só o AppID do jogo e a marca e o modelo do aparelho. Desligado: nada é enviado e os relatos salvos são apagados.",
        ),
        icon = Icons.Outlined.Groups,
        checked = state.settings.communityEnabled,
        onCheckedChange = { env.controller.setCommunityEnabled(it) },
    )
}

/** On its own so the line count only redraws this row. */
@Composable
private fun LogConsoleRow(env: SettingsEnv) {
    val lines by env.controller.logs.collectAsStateWithLifecycle()
    SettingValueRow(
        title = tr("Log console", "Console de logs"),
        value = tr("${lines.size} lines", "${lines.size} linhas"),
        subtitle = tr("accela.log live", "accela.log ao vivo"),
        icon = Icons.Outlined.Terminal,
        onClick = env.onOpenConsole,
    )
}

@Composable
private fun AboutSection(env: SettingsEnv) {
    SettingValueRow(
        title = tr("Credits", "Créditos"),
        value = tr("Open", "Abrir"),
        subtitle = "Lain Iwakura · fauux · Enter The Wired",
        icon = Icons.Outlined.Info,
        onClick = env.onOpenCredits,
    )
    SettingValueRow(
        title = tr("Version", "Versão"),
        value = if (env.state.appUpdate.available) appUpdateSummary(env.state.appUpdate) else "v${env.state.versionName}",
        subtitle = tr("Unofficial community port of ACCELA desktop", "Port comunitário não oficial do ACCELA desktop"),
        icon = Icons.Outlined.Terminal,
        onClick = { env.onOpenSection(SettingsSectionId.UPDATES) },
    )
    SettingValueRow(
        title = tr("Restore default settings", "Restaurar ajustes padrão"),
        value = tr("Reset", "Resetar"),
        subtitle = tr("Keeps your Hubcap key and recent searches", "Mantém a chave do Hubcap e as buscas recentes"),
        icon = Icons.Outlined.Refresh,
        onClick = env.onReset,
        valueColor = MaterialTheme.colorScheme.error,
    )
}

/** Subtle Lain sign-off at the very end (the editorial close, like the focus rework). */
@Composable
private fun SettingsSignOff(env: SettingsEnv) {
    val extra = LocalAccelaColors.current
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        LainGif(
            gifRes = LainGifs.MAIN,
            modifier = Modifier.size(width = 120.dp, height = 72.dp),
            contentScale = ContentScale.Fit,
            animated = env.state.settings.gifEnabled,
            alpha = 0.85f,
        )
        Text(
            text = "ACCELA ${env.state.versionName} · Enter The Wired",
            style = MaterialTheme.typography.labelMedium,
            color = extra.dimText,
        )
    }
}
