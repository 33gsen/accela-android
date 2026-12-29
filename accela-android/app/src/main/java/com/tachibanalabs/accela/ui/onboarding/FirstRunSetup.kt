@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.tachibanalabs.accela.ui.onboarding

import com.tachibanalabs.accela.ui.components.accelaTopInset
import com.tachibanalabs.accela.ui.components.isSingleScreen
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import com.tachibanalabs.accela.ui.theme.AccelaHaptic
import com.tachibanalabs.accela.ui.theme.LocalAccelaHaptics
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.tachibanalabs.accela.ui.components.LainGifs
import com.tachibanalabs.accela.ui.components.LainGif
import com.tachibanalabs.accela.ui.components.AccelaSegmented
import com.tachibanalabs.accela.ui.components.StatusBadge
import com.tachibanalabs.accela.ui.i18n.AppLanguage
import com.tachibanalabs.accela.ui.i18n.AppText
import com.tachibanalabs.accela.ui.hubcap.HubcapCopy
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.settings.FolderPickerDialog
import com.tachibanalabs.accela.ui.state.AppController
import com.tachibanalabs.accela.ui.state.AppUiState
import com.tachibanalabs.accela.ui.theme.LocalAccelaColors
import com.tachibanalabs.accela.ui.theme.StatusTone
import com.tachibanalabs.accela.ui.theme.monoSmall
import com.tachibanalabs.accela.util.StoragePaths
import com.tachibanalabs.accela.util.StorageProbe
import com.tachibanalabs.accela.util.StorageVolumes
import com.tachibanalabs.accela.util.VolumeInfo
import com.tachibanalabs.accela.util.DestinationIssue
import com.tachibanalabs.accela.ui.state.StorageCopy
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import com.tachibanalabs.accela.ui.state.formatBytes

// ---------------------------------------------------------------------------------------------
// Onboarding flag + battery helpers (shared with Ajustes / Status)
// ---------------------------------------------------------------------------------------------

private const val PREFS_ONBOARDING = "accela_onboarding"
private const val KEY_ONBOARDING_DONE = "done"

/** Whether the first-run setup was already completed (or skipped) on this device. */
fun isOnboardingDone(context: Context): Boolean =
    context.getSharedPreferences(PREFS_ONBOARDING, Context.MODE_PRIVATE).getBoolean(KEY_ONBOARDING_DONE, false)

/** Persists that the first-run setup was completed; it will not be shown automatically again. */
fun markOnboardingDone(context: Context) {
    context.getSharedPreferences(PREFS_ONBOARDING, Context.MODE_PRIVATE).edit().putBoolean(KEY_ONBOARDING_DONE, true).commit()
}

/** True when Android is not optimizing battery for ACCELA (long background downloads are allowed). */
fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
    return runCatching { pm.isIgnoringBatteryOptimizations(context.packageName) }.getOrDefault(false)
}

/** Opens the system prompt to whitelist ACCELA from battery optimization (with a fallback list). */
fun openBatteryOptimizationSettings(context: Context): Boolean {
    val pkg = context.packageName
    val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$pkg"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (runCatching { context.startActivity(direct) }.isSuccess) return true
    return runCatching {
        context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess
}

/** Abre a tela de notificações do ACCELA nas configurações do sistema. */
fun openNotificationSettings(context: Context) {
    runCatching {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        }
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** Opens this app's system settings page (used when a permission was permanently denied). */
fun openAppSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

private fun hasNotificationPermission(context: Context): Boolean {
    val enabled = runCatching { NotificationManagerCompat.from(context).areNotificationsEnabled() }.getOrDefault(true)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return enabled
    val targetSdk = context.applicationInfo.targetSdkVersion
    return if (targetSdk >= Build.VERSION_CODES.TIRAMISU) {
        enabled && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    } else {
        // targetSdk 28 no Android 13: não há diálogo de runtime para POST_NOTIFICATIONS; o
        // estado real é o appops/areNotificationsEnabled() (default allow em instalação nova).
        enabled
    }
}

/**
 * First-run setup (and "Configuração inicial" when reopened from Ajustes/Status):
 *  - explains the ACCELA pipeline in one breath and asks for the three permissions the download
 *    flow needs: notifications (foreground service), storage (read zip / write games) and
 *    battery (long background downloads). On the very first open they are requested
 *    automatically, one after the other, skipping whatever is already granted;
 *  - lets the user review/redo any denied permission and open the app settings;
 *  - lets the user pick the destination folder (default `<primário>/Games/ACCELA`, preserving a
 *    previously saved custom destination) with the same directory picker used in Ajustes;
 *  - "Começar" (or "Continuar") saves the destination and marks onboarding as done.
 *
 * It never starts any service itself; the foreground service is owned by the app (lead).
 */
@Composable
fun FirstRunSetup(
    state: AppUiState,
    controller: AppController,
    autoRequest: Boolean,
    isReopen: Boolean,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = MaterialTheme.colorScheme
    val extra = LocalAccelaColors.current
    val defaultDestination = remember { StoragePaths.defaultDestination() }
    // targetSdk 28 + Android 13: o diálogo de notificações é disparado pelo sistema quando o app
    // cria o primeiro canal (feito no Application), e não por requestPermissions (que é negado em
    // silêncio). Para targetSdk >= 33, pedimos explicitamente como de costume.
    val runtimeNotifRequest = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        context.applicationInfo.targetSdkVersion >= Build.VERSION_CODES.TIRAMISU

    var notifOk by remember { mutableStateOf(hasNotificationPermission(context)) }
    var storageOk by remember { mutableStateOf(StorageProbe.hasStorageAccess(context)) }
    var batteryOk by remember { mutableStateOf(isIgnoringBatteryOptimizations(context)) }
    var dest by rememberSaveable { mutableStateOf(state.settings.destination.ifBlank { defaultDestination }) }
    // The saved destination may arrive a beat after the first frame (DataStore); adopt it unless
    // the user already changed the folder here. This preserves a custom folder like /sdcard/Games/Pc.
    var destTouched by remember { mutableStateOf(false) }
    LaunchedEffect(state.settings.destination) {
        val saved = state.settings.destination
        if (!destTouched && saved.isNotBlank() && saved != dest) dest = saved
    }
    // The volume of the folder shown here, which may not be the saved one yet.
    var destVolume by remember { mutableStateOf<VolumeInfo?>(null) }
    var destMissing by remember { mutableStateOf(false) }
    LaunchedEffect(dest, state.destination) {
        val (volume, missing) = withContext(Dispatchers.IO) { StorageVolumes.of(context, dest) to StoragePaths.isVolumeMissing(dest) }
        destVolume = volume
        destMissing = missing
    }
    var showPicker by remember { mutableStateOf(false) }
    var notifTried by remember { mutableStateOf(false) }
    var storageTried by remember { mutableStateOf(false) }
    // 0 = idle (reopen); 1 = storage; 2 = battery; 3 = notifications; 4 = done.
    // No targetSdk 28 (Android 13) não existe diálogo de runtime para notificações: abrimos a
    // tela de notificações do app no fim da sequência (o usuário liga "Permitir notificações").
    var autoStage by remember { mutableIntStateOf(if (autoRequest) 1 else 0) }

    fun refreshLocal() {
        notifOk = hasNotificationPermission(context)
        storageOk = StorageProbe.hasStorageAccess(context)
        batteryOk = isIgnoringBatteryOptimizations(context)
        scope.launch { controller.refreshDevice() }
    }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        notifTried = true
        refreshLocal()
        if (autoStage == 3) autoStage = 4
    }
    val storageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        storageTried = true
        refreshLocal()
        if (autoStage == 1) autoStage = 2
    }

    // Automatic, sequential permission requests on first launch (one at a time, only if missing).
    LaunchedEffect(autoStage) {
        when (autoStage) {
            1 -> {
                if (storageOk) {
                    autoStage = 2
                } else {
                    delay(350)
                    runCatching { storageLauncher.launch(StorageProbe.LEGACY_PERMISSIONS) }
                        .onFailure { autoStage = 2 }
                }
            }
            2 -> {
                if (batteryOk) {
                    autoStage = 3
                } else {
                    delay(350)
                    val opened = openBatteryOptimizationSettings(context)
                    // 5 = aguardando o usuário voltar das configurações de bateria (ON_RESUME);
                    // só então abrimos a tela de notificações, para não empilhar Activities.
                    autoStage = if (opened) 5 else 3
                }
            }
            3 -> {
                if (notifOk) {
                    autoStage = 4
                } else if (runtimeNotifRequest) {
                    delay(350)
                    runCatching { notifLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) }
                        .onFailure { autoStage = 4 }
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    // targetSdk 28 no Android 13: abre a tela de notificações do app para o
                    // usuário ligar o switch (não há diálogo de runtime).
                    delay(350)
                    openNotificationSettings(context)
                    autoStage = 4
                } else {
                    autoStage = 4
                }
            }
            5 -> Unit // aguardando ON_RESUME das configurações de bateria
            else -> Unit
        }
    }

    // Returning from the battery/system settings: refresh the checklist e segue o fluxo.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        refreshLocal()
        if (autoStage == 5) autoStage = 3
    }

    val phone = isSingleScreen()

    fun finish() {
        controller.setDestination(dest)
        markOnboardingDone(context)
        onDone()
    }

    val haptics = LocalAccelaHaptics.current
    val readyCount = listOf(notifOk, storageOk, batteryOk).count { it }
    val readyFraction by animateFloatAsState(
        targetValue = readyCount / 3f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 260f),
        label = "ready-fraction",
    )
    val headline: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            // Lain in an M3E cookie — brand art, not chrome.
            Box(
                modifier = Modifier
                    .size(if (phone) 84.dp else 96.dp)
                    .clip(MaterialShapes.Cookie12Sided.toShape())
                    .background(palette.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                LainGif(
                    gifRes = LainGifs.MAIN,
                    animated = state.settings.gifEnabled,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = if (isReopen) tr("First-run setup", "Configuração inicial") else tr("Before you start", "Antes de começar"),
                    style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
                    color = palette.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = tr("Three permissions and a folder. That's it.", "Três permissões e uma pasta. Só isso."),
                    style = MaterialTheme.typography.bodyLarge,
                    color = palette.onSurfaceVariant,
                )
            }
            if (isReopen) {
                FilledTonalIconButton(
                    onClick = {
                        haptics.perform(AccelaHaptic.Tap)
                        onDone()
                    },
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = tr("Close first-run setup", "Fechar configuração inicial"))
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background)
            .accelaTopInset()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(10.dp))
        headline()
        Spacer(Modifier.height(14.dp))
        // Language first, before any permission prompt (persisted by AppText).
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Outlined.Translate, contentDescription = null, tint = palette.onSurfaceVariant, modifier = Modifier.size(20.dp))
            AccelaSegmented(
                options = AppLanguage.entries,
                selected = AppText.language,
                onSelect = { AppText.setLanguage(context, it) },
                label = { it.nativeLabel },
                height = 44.dp,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(12.dp))

        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
        ) {
            Text(
                text = tr(
                    "ACCELA downloads the game from the zip and gets it ready to open in GameNative, GameHub or DroidDeck.",
                    "O ACCELA baixa o jogo a partir do zip e deixa tudo pronto para abrir no GameNative, no GameHub ou no DroidDeck.",
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))

            // ---------- Permissions: readiness header + connected tiles ----------
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = tr("Permissions", "Permissões"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = palette.onSurface,
                    modifier = Modifier.weight(1f),
                )
                AnimatedContent(
                    targetState = readyCount == 3,
                    transitionSpec = { (scaleIn(initialScale = 0.8f) + fadeIn()) togetherWith fadeOut() },
                    label = "ready-badge",
                ) { allSet ->
                    if (allSet) {
                        StatusBadge(tr("All set", "Tudo pronto"), tone = StatusTone.SUCCESS, icon = Icons.Outlined.Check)
                    } else {
                        StatusBadge(tr("$readyCount of 3 ready", "$readyCount de 3 prontas"), tone = StatusTone.WARNING)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            LinearWavyProgressIndicator(
                progress = { readyFraction },
                modifier = Modifier.fillMaxWidth().height(10.dp),
                color = if (readyCount == 3) extra.success else palette.primary,
                trackColor = palette.surfaceContainerHighest,
            )
            Spacer(Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                PermissionTile(
                    position = 0,
                    icon = Icons.Outlined.Notifications,
                    title = tr("Notifications", "Notificações"),
                    subtitle = tr(
                        "Required for the foreground service (FGS): lets you know about progress and download completion even with the app in the background.",
                        "Obrigatória para o serviço em primeiro plano (FGS): avisa do progresso e da conclusão do download mesmo com o app em segundo plano.",
                    ),
                    ok = notifOk,
                    okLabel = tr("Granted", "Concedida"),
                    actionLabel = when {
                        runtimeNotifRequest -> if (notifTried) tr("Try again", "Tentar de novo") else tr("Allow", "Permitir")
                        else -> tr("Open settings", "Abrir ajustes")
                    },
                    onAction = {
                        notifTried = true
                        if (runtimeNotifRequest) {
                            runCatching { notifLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) }
                        } else {
                            openNotificationSettings(context)
                        }
                    },
                )
                PermissionTile(
                    position = 1,
                    icon = Icons.Outlined.FolderOpen,
                    title = tr("Storage", "Armazenamento"),
                    subtitle = tr(
                        "Reads the chosen (or received) zip and writes games to the destination folder.",
                        "Lê o zip escolhido (ou recebido) e grava os jogos na pasta destino.",
                    ),
                    ok = storageOk,
                    okLabel = tr("Granted", "Concedida"),
                    actionLabel = if (storageTried) tr("Try again", "Tentar de novo") else tr("Allow", "Permitir"),
                    onAction = {
                        storageTried = true
                        runCatching { storageLauncher.launch(StorageProbe.LEGACY_PERMISSIONS) }
                    },
                )
                PermissionTile(
                    position = 2,
                    icon = Icons.Outlined.BatteryChargingFull,
                    title = tr("Battery", "Bateria"),
                    subtitle = tr(
                        "Keeps Android from interrupting long background downloads. Opens the system battery optimization settings.",
                        "Evita que o Android interrompa downloads longos em segundo plano. Abre os ajustes de otimização de bateria do sistema.",
                    ),
                    ok = batteryOk,
                    okLabel = tr("Unrestricted", "Liberada"),
                    actionLabel = tr("Open settings", "Abrir ajustes"),
                    onAction = { openBatteryOptimizationSettings(context) },
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.Info, contentDescription = null, tint = palette.onSurfaceVariant, modifier = Modifier.size(16.dp))
                Text(
                    text = tr(
                        "Android asks one at a time. Denied something? Retry here or in Settings → System.",
                        "O Android pede uma por vez. Negou alguma? Repita aqui ou em Ajustes → Sistema.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = {
                        haptics.perform(AccelaHaptic.Tap)
                        openAppSettings(context)
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Outlined.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr("App settings", "Ajustes do app"), maxLines = 1)
                }
            }
            Spacer(Modifier.height(18.dp))

            // ---------- Destination ----------
            Text(
                text = tr("Where games go", "Onde os jogos ficam"),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = palette.onSurface,
            )
            Spacer(Modifier.height(10.dp))
            Surface(shape = RoundedCornerShape(28.dp), color = palette.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Box(
                            Modifier.size(48.dp).clip(MaterialShapes.Cookie6Sided.toShape()).background(palette.secondaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Outlined.FolderOpen, contentDescription = null, tint = palette.onSecondaryContainer)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                when {
                                    destMissing -> StorageCopy.title(DestinationIssue.VOLUME_MISSING)
                                    dest == defaultDestination -> tr("Default folder", "Pasta padrão")
                                    else -> destVolume?.takeIf { !it.isPrimary }?.label ?: tr("Custom folder", "Pasta personalizada")
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.onSurface,
                            )
                            // Raw path = technical data → monospace inside the M3E container.
                            AnimatedContent(
                                targetState = StoragePaths.displayPath(dest),
                                transitionSpec = { (fadeIn(tween(220)) + slideInVertically { it / 3 }) togetherWith fadeOut(tween(120)) },
                                label = "dest-path",
                            ) { path ->
                                Text(
                                    "$path/<${tr("Game", "Jogo")}>",
                                    style = MaterialTheme.typography.monoSmall,
                                    color = palette.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            destVolume?.freeBytes?.let { free ->
                                Text(
                                    tr("${formatBytes(free)} free", "${formatBytes(free)} livres"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                        FilledTonalButton(
                            onClick = {
                                haptics.perform(AccelaHaptic.Expand)
                                showPicker = true
                            },
                            shape = ConnectedLeading,
                            modifier = Modifier.weight(1.1f).height(48.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                        ) {
                            Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(tr("Pick folder", "Escolher pasta"), maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                haptics.perform(AccelaHaptic.Tap)
                                destTouched = true
                                dest = defaultDestination
                            },
                            enabled = dest != defaultDestination,
                            shape = ConnectedTrailing,
                            modifier = Modifier.weight(0.9f).height(48.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                        ) {
                            Text(tr("Use default", "Usar padrão"), maxLines = 1)
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.Search, contentDescription = null, tint = extra.dimText, modifier = Modifier.size(16.dp))
                Text(
                    text = HubcapCopy.firstRunNote(),
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.dimText,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(16.dp))
        }

        // ---------- Bottom actions: M3E connected group ----------
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        ) {
            if (!isReopen) {
                FilledTonalButton(
                    onClick = {
                        haptics.perform(AccelaHaptic.Tap)
                        finish()
                    },
                    shape = ConnectedLeading,
                    modifier = Modifier.weight(1f).height(if (phone) 60.dp else 54.dp),
                ) {
                    Text(tr("Continue", "Continuar"), style = MaterialTheme.typography.titleSmall, maxLines = 1)
                }
            }
            Button(
                onClick = {
                    haptics.perform(AccelaHaptic.Confirm)
                    finish()
                },
                shape = if (isReopen) CircleShape else ConnectedTrailing,
                modifier = Modifier.weight(1.2f).height(if (phone) 60.dp else 54.dp),
            ) {
                Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    if (isReopen) tr("Finish", "Concluir") else tr("Get started", "Começar"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
        if (!isReopen) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = tr("“Continue” saves the folder and leaves permissions for later.", "“Continuar” salva a pasta e deixa as permissões para depois."),
                style = MaterialTheme.typography.bodySmall,
                color = extra.dimText,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(10.dp))
    }

    if (showPicker) {
        FolderPickerDialog(
            initialPath = dest,
            onDismiss = { showPicker = false },
            onPick = { picked ->
                destTouched = true
                dest = picked
                showPicker = false
            },
        )
    }
}

/** One permission as a tile in an M3E connected list; granted → the action morphs into a check. */
@Composable
private fun PermissionTile(
    position: Int,
    icon: ImageVector,
    title: String,
    subtitle: String,
    ok: Boolean,
    okLabel: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    val palette = MaterialTheme.colorScheme
    val extra = LocalAccelaColors.current
    val haptics = LocalAccelaHaptics.current
    val phone = isSingleScreen()
    val big = 24.dp
    val small = 6.dp
    val shape = when (position) {
        0 -> RoundedCornerShape(topStart = big, topEnd = big, bottomStart = small, bottomEnd = small)
        2 -> RoundedCornerShape(topStart = small, topEnd = small, bottomStart = big, bottomEnd = big)
        else -> RoundedCornerShape(small)
    }
    val container by animateColorAsState(
        if (ok) palette.surfaceContainerLow else palette.surfaceContainer,
        tween(320),
        label = "perm-container",
    )
    Surface(shape = shape, color = container, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth().animateContentSize(spring(dampingRatio = 0.86f, stiffness = 420f)).padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                AnimatedContent(
                    targetState = ok,
                    transitionSpec = { (scaleIn(initialScale = 0.6f, animationSpec = spring(dampingRatio = 0.55f, stiffness = 400f)) + fadeIn()) togetherWith (scaleOut(targetScale = 0.8f) + fadeOut()) },
                    label = "perm-icon",
                ) { granted ->
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(if (granted) MaterialShapes.Cookie9Sided.toShape() else RoundedCornerShape(16.dp))
                            .background(if (granted) extra.successContainer else palette.primaryContainer.copy(alpha = 0.7f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (granted) Icons.Outlined.Check else icon,
                            contentDescription = null,
                            tint = if (granted) extra.success else palette.onPrimaryContainer,
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = palette.onSurface, maxLines = 1)
                    Text(
                        if (ok) okLabel else subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (ok) extra.success else palette.onSurfaceVariant,
                    )
                }
                if (!ok && !phone) {
                    FilledTonalButton(
                        onClick = {
                            haptics.perform(AccelaHaptic.Tap)
                            onAction()
                        },
                        shapes = ButtonDefaults.shapes(),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        modifier = Modifier.height(44.dp),
                    ) { Text(actionLabel, maxLines = 1) }
                }
            }
            if (!ok && phone) {
                // Phones: the action sits under the text so the explanation is not squeezed.
                Spacer(Modifier.height(10.dp))
                FilledTonalButton(
                    onClick = {
                        haptics.perform(AccelaHaptic.Tap)
                        onAction()
                    },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth().padding(start = 62.dp).height(44.dp),
                ) { Text(actionLabel, maxLines = 1) }
            }
        }
    }
}

private val ConnectedLeading = RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp, topEnd = 8.dp, bottomEnd = 8.dp)
private val ConnectedTrailing = RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp, topEnd = 28.dp, bottomEnd = 28.dp)
