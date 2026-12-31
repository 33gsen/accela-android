@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package com.tachibanalabs.accela.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.tachibanalabs.accela.ui.components.AccelaButton
import com.tachibanalabs.accela.ui.components.AccelaButtonStyle
import com.tachibanalabs.accela.ui.components.AccelaDialog
import com.tachibanalabs.accela.ui.components.AccelaInputField
import com.tachibanalabs.accela.ui.components.MonospaceValuePanel
import com.tachibanalabs.accela.ui.components.rememberOriginCard
import com.tachibanalabs.accela.ui.components.rememberOriginTracker
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.onboarding.isIgnoringBatteryOptimizations
import com.tachibanalabs.accela.ui.state.AppController
import com.tachibanalabs.accela.ui.state.AppUiState
import com.tachibanalabs.accela.ui.state.StorageCopy
import com.tachibanalabs.accela.util.StoragePaths
import kotlinx.coroutines.launch

/**
 * Settings: a short list.
 *
 *  - Portrait: a few rows, each with its value; a tapped one grows into its page. Landscape / Thor:
 *    the same rows on the left, the chosen one open on the right.
 *  - Under the rows, without opening anything: ACCELA's Discord and the version, with the button that
 *    checks, downloads and installs the next one.
 *  - A row says what it is and what it is set to. No explanation unless something is wrong or leaves
 *    the device.
 */
@Composable
fun SettingsScreen(
    state: AppUiState,
    controller: AppController,
    snackbarHostState: SnackbarHostState,
    onOpenCredits: () -> Unit,
    /** Diagnostics and the log console have no row here since 1.6.1; the shell still routes to them. */
    @Suppress("UNUSED_PARAMETER") onOpenStatus: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onOpenConsole: () -> Unit,
    onOpenHubcapSite: () -> Unit,
    /** Opens a web page outside the app and takes care of there being no browser. */
    onOpenLink: (String) -> Unit,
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
    val destGate = rememberDestinationGate()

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

    var open by rememberSaveable { mutableStateOf<SettingsSectionId?>(null) }
    val origin = rememberOriginTracker()
    val rowLook = settingsRowLook()
    val cards = SettingsSectionId.entries.associateWith { rememberOriginCard(origin, rowLook) }
    val openPage: (SettingsSectionId) -> Unit = { id ->
        cards[id]?.let(origin::capture)
        open = id
    }
    LaunchedEffect(openSection) {
        if (openSection != null) {
            openPage(openSection)
            onSectionOpened()
        }
    }

    val systemRows = SettingsLayout.systemRows(
        permissionsKnown = state.displays.isNotEmpty(),
        files = state.permission.storage || state.permission.allFiles,
        notifications = state.permission.notifications,
        batteryUnrestricted = batteryOk,
    )
    val sections = remember(stageAvailable, systemRows) { SettingsLayout.sections(stageAvailable, systemRows) }
    val env = SettingsEnv(
        state = state,
        controller = controller,
        keyInput = keyInput,
        onKeyInput = { keyInput = it },
        keyVisible = keyVisible,
        onToggleKeyVisible = { keyVisible = !keyVisible },
        systemRows = systemRows,
        onBatteryRecheck = { batteryOk = isIgnoringBatteryOptimizations(context) },
        notify = ::notify,
        onEditDestination = {
            destInput = settings.destination
            destGate.clear()
            showDestDialog = true
        },
        onReset = { showResetDialog = true },
        onOpenCredits = onOpenCredits,
        onOpenHubcapSite = onOpenHubcapSite,
        onOpenLink = onOpenLink,
        onOpenPalcoFullscreen = onOpenPalcoFullscreen,
        onTestPalco = onTestPalco,
        onRequestStorage = onRequestStorage,
        onRequestNotifications = onRequestNotifications,
        onOpenAppSettings = onOpenAppSettings,
        onOpenOnboarding = onOpenOnboarding,
        palcoActive = palcoActive,
        palcoStatus = palcoStatus,
        onOpenSection = openPage,
    )

    BoxWithConstraints(modifier = modifier.fillMaxSize().then(origin.hostModifier())) {
        if (SettingsLayout.twoPane(maxWidth.value, maxHeight.value)) {
            SettingsTwoPane(env, sections, selected = SettingsLayout.shown(open ?: sections.first(), sections), onSelect = { open = it })
        } else {
            SettingsSingleColumn(env, sections, open?.let { SettingsLayout.shown(it, sections) }, cards, origin, onClose = { open = null })
        }
    }

    if (showDestDialog) {
        AccelaDialog(
            title = tr("Destination folder", "Pasta destino"),
            body = tr(
                "Games are saved here, each in its own folder. It can be in the internal storage or on an SD card.",
                "Os jogos são salvos aqui, cada um na sua pasta. Pode ser no armazenamento interno ou em um cartão SD.",
            ),
            confirmLabel = if (destGate.checking) tr("Checking…", "Verificando…") else tr("Save", "Salvar"),
            dismissLabel = tr("Cancel", "Cancelar"),
            icon = Icons.Outlined.FolderOpen,
            onConfirm = {
                destGate.submit(destInput) { folder ->
                    controller.setDestination(folder)
                    showDestDialog = false
                    notify(tr("Destination updated", "Destino atualizado"))
                }
            },
            onDismiss = { showDestDialog = false },
            extraContent = {
                MonospaceValuePanel(
                    value = StoragePaths.displayPath(settings.destination),
                    label = tr("Current folder", "Pasta atual"),
                )
                Text(
                    text = StorageCopy.space(state),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (state.destination.missing) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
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
                        onClick = {
                            destInput = defaultDestination
                            destGate.clear()
                        },
                        style = AccelaButtonStyle.OUTLINED,
                        modifier = Modifier.weight(0.9f),
                        height = 44.dp,
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        textStyle = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                    )
                }
                AccelaInputField(
                    value = destInput,
                    onValueChange = {
                        destInput = it
                        destGate.clear()
                    },
                    placeholder = StoragePaths.displayPath(defaultDestination),
                    label = tr("Or type the path", "Ou digite o caminho"),
                    monospace = true,
                    shape = RoundedCornerShape(18.dp),
                    contentDescription = tr("Destination folder path", "Caminho da pasta destino"),
                )
                DestinationIssueCard(destGate)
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
internal class SettingsEnv(
    val state: AppUiState,
    val controller: AppController,
    val keyInput: String,
    val onKeyInput: (String) -> Unit,
    val keyVisible: Boolean,
    val onToggleKeyVisible: () -> Unit,
    val systemRows: List<SystemRow>,
    val onBatteryRecheck: () -> Unit,
    val notify: (String) -> Unit,
    val onEditDestination: () -> Unit,
    val onReset: () -> Unit,
    val onOpenCredits: () -> Unit,
    val onOpenHubcapSite: () -> Unit,
    val onOpenLink: (String) -> Unit,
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
