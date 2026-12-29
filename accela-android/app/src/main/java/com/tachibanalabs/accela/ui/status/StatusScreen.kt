@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.tachibanalabs.accela.ui.status

import android.content.Intent
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Cast
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SdStorage
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.graphics.shapes.RoundedPolygon
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tachibanalabs.accela.R
import com.tachibanalabs.accela.ui.components.AccelaBackHeader
import com.tachibanalabs.accela.ui.components.ConsolePanel
import com.tachibanalabs.accela.ui.components.LainGif
import com.tachibanalabs.accela.ui.components.MonospaceValuePanel
import com.tachibanalabs.accela.ui.components.StatusBadge
import com.tachibanalabs.accela.ui.components.accelaTopInset
import com.tachibanalabs.accela.ui.components.copyText
import com.tachibanalabs.accela.ui.components.expressiveClickable
import com.tachibanalabs.accela.ui.components.isSingleScreen
import com.tachibanalabs.accela.ui.components.pressScale
import com.tachibanalabs.accela.ui.components.toneColor
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.onboarding.isIgnoringBatteryOptimizations
import com.tachibanalabs.accela.ui.onboarding.openBatteryOptimizationSettings
import com.tachibanalabs.accela.ui.state.AppController
import com.tachibanalabs.accela.ui.state.AppUiState
import com.tachibanalabs.accela.ui.state.HubcapStatus
import com.tachibanalabs.accela.ui.state.JobStatus
import com.tachibanalabs.accela.ui.state.formatBytes
import com.tachibanalabs.accela.ui.state.formatDuration
import com.tachibanalabs.accela.ui.state.formatSpeed
import com.tachibanalabs.accela.ui.state.formatWhen
import com.tachibanalabs.accela.ui.theme.AccelaHaptic
import com.tachibanalabs.accela.ui.theme.LocalAccelaColors
import com.tachibanalabs.accela.ui.theme.LocalAccelaHaptics
import com.tachibanalabs.accela.ui.theme.StatusTone
import com.tachibanalabs.accela.ui.theme.monoMeta
import com.tachibanalabs.accela.ui.theme.monoSmall
import com.tachibanalabs.accela.util.RootProbe
import com.tachibanalabs.accela.util.RootProbeResult
import com.tachibanalabs.accela.util.StoragePaths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Status / Diagnóstico (DESIGN_SPEC §10.6): last/current job with per-step checks, embedded engine
 * health, device + displays + storage + permissions, Hubcap account, versions, copy diagnostics
 * and export logs. Root probe is MANUAL only (button below) and never runs at launch.
 */
@Composable
fun StatusScreen(
    state: AppUiState,
    controller: AppController,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onOpenConsole: () -> Unit,
    onOpenLibrary: () -> Unit,
    onRequestStorage: () -> Unit,
    onRequestNotifications: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenOnboarding: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = MaterialTheme.colorScheme
    val haptics = LocalAccelaHaptics.current

    var rootResult by remember { mutableStateOf<RootProbeResult?>(null) }
    var rootRunning by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var batteryOk by remember { mutableStateOf(isIgnoringBatteryOptimizations(context)) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        batteryOk = isIgnoringBatteryOptimizations(context)
        scope.launch { controller.refreshDevice() }
    }

    fun notify(msg: String) {
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

    // Single-screen phones have no Companion: keep the copied diagnostics free of it too.
    val phoneDiag = isSingleScreen()
    fun diagnosticsText(): String = buildString {
        appendLine(tr("ACCELA — diagnostics", "ACCELA — diagnóstico"))
        appendLine(tr("when: ${formatWhen(System.currentTimeMillis())}", "quando: ${formatWhen(System.currentTimeMillis())}"))
        appendLine(tr("version: ${state.versionName} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}", "versão: ${state.versionName} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}"))
        appendLine(tr("package: ${context.packageName} · targetSdk ${state.permission.targetSdk}", "pacote: ${context.packageName} · targetSdk ${state.permission.targetSdk}"))
        appendLine()
        appendLine("[engine] ${state.engine.label} (${state.engine.tone.name})")
        state.engine.lines.forEach { appendLine("  $it") }
        appendLine()
        appendLine(tr("[device]", "[aparelho]"))
        state.displays.forEach { d ->
            appendLine("  ${if (d.isDefault) tr("screen 1", "tela 1") else tr("screen ${d.displayId} (${d.name})", "tela ${d.displayId} (${d.name})")}: ${d.widthPx}×${d.heightPx} × ${d.densityDpi}dpi · ${if (d.isPresentation) "PRESENTATION" else "flags ${d.flags}"} · ${d.stateText}")
        }
        appendLine(tr("  storage: ${state.storageFreeBytes?.let { formatBytes(it) } ?: "—"} free of ${state.storageTotalBytes?.let { formatBytes(it) } ?: "—"}", "  armazenamento: ${state.storageFreeBytes?.let { formatBytes(it) } ?: "—"} livres de ${state.storageTotalBytes?.let { formatBytes(it) } ?: "—"}"))
        appendLine(tr("  destination: ${StoragePaths.displayPath(state.settings.destination)}", "  destino: ${StoragePaths.displayPath(state.settings.destination)}"))
        appendLine(tr("  permissions: files=${state.permission.storage || state.permission.allFiles} (allFiles=${state.permission.allFiles}) · notifications=${state.permission.notifications} · battery=${if (batteryOk) "unrestricted" else "optimized"}", "  permissões: arquivos=${state.permission.storage || state.permission.allFiles} (allFiles=${state.permission.allFiles}) · notificações=${state.permission.notifications} · bateria=${if (batteryOk) "sem otimização" else "otimizada"}"))
        appendLine()
        appendLine(tr("[hubcap] status=${state.hubcap.account.status} · user=${state.hubcap.account.username ?: "—"} · usage=${state.hubcap.account.dailyUsage}/${state.hubcap.account.dailyLimit} · total=${state.hubcap.account.totalCalls} · expires=${state.hubcap.account.expiresAt ?: "—"}", "[hubcap] status=${state.hubcap.account.status} · user=${state.hubcap.account.username ?: "—"} · uso=${state.hubcap.account.dailyUsage}/${state.hubcap.account.dailyLimit} · total=${state.hubcap.account.totalCalls} · expira=${state.hubcap.account.expiresAt ?: "—"}"))
        appendLine(tr("  hubcap key: ${if (state.settings.hasApiKey) state.settings.maskedKey() else "not configured"}", "  chave do hubcap: ${if (state.settings.hasApiKey) state.settings.maskedKey() else "não configurada"}"))
        appendLine()
        if (!phoneDiag) appendLine(tr("[companion] second screen=${if (state.settings.secondScreenEnabled) "enabled" else "off (opt-in)"} · display=${state.stageDisplay?.let { "${it.displayId} ${it.widthPx}×${it.heightPx}" } ?: "not detected"}", "[companion] 2ª tela=${if (state.settings.secondScreenEnabled) "ligada" else "desligada (opt-in)"} · display=${state.stageDisplay?.let { "${it.displayId} ${it.widthPx}×${it.heightPx}" } ?: "não detectada"}"))
        appendLine()
        appendLine(tr("[library] ${state.library.count} games · ${formatBytes(state.library.totalBytes)} · ${state.library.root}", "[biblioteca] ${state.library.count} jogos · ${formatBytes(state.library.totalBytes)} · ${state.library.root}"))
        appendLine()
        appendLine(tr("[queue] active=${state.activeJob?.fileName ?: "—"} · ${state.jobs.size} jobs · last=${state.lastFinished?.let { "${it.fileName} (${it.status})" } ?: "—"}", "[fila] ativo=${state.activeJob?.fileName ?: "—"} · ${state.jobs.size} jobs · último=${state.lastFinished?.let { "${it.fileName} (${it.status})" } ?: "—"}"))
        rootResult?.let { appendLine(tr("  manual root: ${it.summary}", "  root manual: ${it.summary}")) }
    }

    val engineReady = state.engine.available
    val acc = state.hubcap.account
    val filesOk = state.permission.storage || state.permission.allFiles
    val missingPerms = listOf(filesOk, state.permission.notifications, batteryOk).count { !it }
    val runRoot: () -> Unit = {
        if (!rootRunning) {
            rootRunning = true
            scope.launch {
                val result = withContext(Dispatchers.IO) { RootProbe.probe() }
                rootResult = result
                rootRunning = false
                notify(
                    if (result.available) tr("Root available to the app (uid=0)", "Root disponível pelo app (uid=0)")
                    else tr("Root not available to the app", "Root não disponível pelo app"),
                )
            }
        }
    }
    val exportLogs: () -> Unit = {
        val logs = controller.logsAsText()
        val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(java.util.Date())
        val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "logs").apply { mkdirs() }
        val file = File(dir, "accela-$stamp.log")
        runCatching {
            file.writeText(
                tr(
                    "ACCELA v${state.versionName} — log exported at ${formatWhen(System.currentTimeMillis())}\n\n",
                    "ACCELA v${state.versionName} — log exportado em ${formatWhen(System.currentTimeMillis())}\n\n",
                ) + logs + "\n\n--- ${tr("diagnostics", "diagnóstico")} ---\n" + diagnosticsText(),
            )
        }
        runCatching {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "ACCELA — log $stamp")
                putExtra(Intent.EXTRA_TEXT, logs.take(200_000).ifBlank { tr("(empty console)", "(console vazio)") })
            }
            context.startActivity(Intent.createChooser(send, tr("Export ACCELA logs", "Exportar logs do ACCELA")))
        }
        notify(tr("Log saved to ${file.absolutePath}", "Log salvo em ${file.absolutePath}"))
    }

    // ---- Blocks ---------------------------------------------------------------------------------
    val healthTiles: @Composable () -> Unit = {
        HealthGrid(
            tiles = listOf(
                HealthTileSpec(
                    icon = Icons.Outlined.Memory,
                    shape = MaterialShapes.Cookie9Sided,
                    label = tr("Engine", "Motor"),
                    value = if (engineReady) tr("Ready", "Pronto") else tr("Pending", "Pendente"),
                    tone = if (engineReady) StatusTone.SUCCESS else state.engine.tone,
                ),
                HealthTileSpec(
                    icon = Icons.Outlined.Cloud,
                    shape = MaterialShapes.Clover4Leaf,
                    label = "Hubcap",
                    value = when (acc.status) {
                        HubcapStatus.ONLINE -> "Online"
                        HubcapStatus.CHECKING -> tr("Checking", "Verificando")
                        HubcapStatus.OFFLINE -> "Offline"
                        HubcapStatus.CLOUDFLARE -> "Cloudflare"
                        HubcapStatus.NO_KEY -> tr("No key", "Sem chave")
                        HubcapStatus.KEY_REFUSED -> tr("Key refused", "Chave recusada")
                        HubcapStatus.UNKNOWN -> tr("Not checked", "Não verificado")
                    },
                    tone = when (acc.status) {
                        HubcapStatus.ONLINE -> StatusTone.SUCCESS
                        HubcapStatus.CHECKING -> StatusTone.WARNING
                        HubcapStatus.OFFLINE, HubcapStatus.KEY_REFUSED, HubcapStatus.CLOUDFLARE -> StatusTone.ERROR
                        else -> StatusTone.NEUTRAL
                    },
                ),
                HealthTileSpec(
                    icon = Icons.Outlined.SdStorage,
                    shape = MaterialShapes.Sunny,
                    label = tr("Free space", "Espaço livre"),
                    value = state.storageFreeBytes?.let { formatBytes(it) } ?: "—",
                    tone = if ((state.storageFreeBytes ?: Long.MAX_VALUE) < 4L * 1024 * 1024 * 1024) StatusTone.WARNING else StatusTone.ROSE,
                ),
                HealthTileSpec(
                    icon = Icons.Outlined.Security,
                    shape = MaterialShapes.Cookie6Sided,
                    label = tr("Permissions", "Permissões"),
                    value = if (missingPerms == 0) tr("All set", "Tudo certo") else tr("$missingPerms to fix", "$missingPerms a ajustar"),
                    tone = if (missingPerms == 0) StatusTone.SUCCESS else StatusTone.WARNING,
                    onClick = onOpenOnboarding,
                ),
            ),
        )
    }
    val lastJob: @Composable () -> Unit = { LastJobCard(state = state, onOpenConsole = onOpenConsole, onOpenLibrary = onOpenLibrary) }
    val engineSection: @Composable () -> Unit = {
        StatusSection(icon = Icons.Outlined.Memory, title = tr("Engine", "Motor"), trailing = {
            StatusBadge(text = if (engineReady) "OK" else tr("Pending", "Pendente"), tone = state.engine.tone)
        }) {
            Text(state.engine.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
            if (state.engine.lines.isNotEmpty()) {
                // Engine check, one line per thing it does ([EngineCopy.health]): monospace inside a tonal well.
                Surface(shape = RoundedCornerShape(18.dp), color = palette.surfaceContainerHighest.copy(alpha = 0.7f), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        state.engine.lines.forEach { line ->
                            Text(line, style = MaterialTheme.typography.monoSmall.copy(fontSize = 11.5.sp, lineHeight = 17.sp), color = palette.onSurfaceVariant)
                        }
                    }
                }
            }
            ConnectedActions(
                listOf(
                    StatusAction(tr("Rescan engine", "Reescanear motor"), Icons.Outlined.Refresh) {
                        scope.launch {
                            controller.refreshEngine()
                            notify(tr("Engine rescanned", "Motor reescaneado"))
                        }
                    },
                    StatusAction(if (rootRunning) tr("Testing root…", "Testando root…") else tr("Test root", "Testar root"), Icons.Outlined.Terminal, enabled = !rootRunning, onClick = runRoot),
                ),
            )
            AnimatedVisibility(visible = rootRunning || rootResult != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (rootRunning) {
                        LoadingIndicator(modifier = Modifier.size(22.dp), color = palette.primary)
                        Text(tr("Running root check…", "Executando teste de root…"), style = MaterialTheme.typography.bodyMedium, color = palette.onSurfaceVariant)
                    } else rootResult?.let { result ->
                        MonospaceValuePanel(
                            label = if (result.available) tr("Root available", "Root disponível") else tr("Root unavailable", "Root indisponível"),
                            value = result.summary,
                        )
                    }
                }
            }
            Text(
                tr(
                    "The root test is optional and only runs when you tap it — nothing runs at launch.",
                    "O teste de root é opcional e só roda quando você toca — nada roda no launch.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = palette.onSurfaceVariant,
            )
        }
    }
    val deviceSection: @Composable () -> Unit = {
        StatusSection(icon = Icons.Outlined.PhoneAndroid, title = tr("Device", "Aparelho")) {
            val defaultDisplay = state.displays.firstOrNull { it.isDefault }
            val stage = state.stageDisplay
            DetailRow(Icons.Outlined.Smartphone, tr("Screen", "Tela"), defaultDisplay?.let { "${it.widthDp}×${it.heightDp} dp · ${it.densityDpi} dpi · ${it.rotationText}" } ?: "—")
            // The Companion row only exists on dual-screen handhelds (AYN Thor).
            stage?.let { display ->
                DetailRow(
                    Icons.Outlined.Cast,
                    tr("Companion screen", "Tela Companion"),
                    tr(
                        "${display.widthPx}×${display.heightPx} · ${display.stateText} · ${if (state.settings.secondScreenEnabled) "enabled" else "opt-in off"}",
                        "${display.widthPx}×${display.heightPx} · ${display.stateText} · ${if (state.settings.secondScreenEnabled) "ligada" else "opt-in desligado"}",
                    ),
                )
            }
            DetailRow(
                Icons.Outlined.SdStorage,
                tr("Storage", "Armazenamento"),
                tr("${state.storageFreeBytes?.let { formatBytes(it) } ?: "—"} free of ${state.storageTotalBytes?.let { formatBytes(it) } ?: "—"}", "${state.storageFreeBytes?.let { formatBytes(it) } ?: "—"} livres de ${state.storageTotalBytes?.let { formatBytes(it) } ?: "—"}"),
            )
            DetailRow(Icons.Outlined.FolderOpen, tr("Destination", "Destino"), StoragePaths.displayPath(state.settings.destination), mono = true)
            PermissionRow(
                icon = Icons.Outlined.FolderOpen,
                label = tr("Files", "Arquivos"),
                detail = when {
                    state.permission.allFiles -> tr("All files", "Todos os arquivos")
                    state.permission.storage -> tr("Legacy storage", "Armazenamento legado")
                    else -> tr("Denied", "Negado")
                },
                ok = filesOk,
                onGrant = onRequestStorage,
            )
            PermissionRow(
                icon = Icons.Outlined.Notifications,
                label = tr("Notifications", "Notificações"),
                detail = if (state.permission.notifications) tr("Granted", "Concedida") else tr("Denied", "Negada"),
                ok = state.permission.notifications,
                onGrant = onRequestNotifications,
            )
            PermissionRow(
                icon = Icons.Outlined.BatteryChargingFull,
                label = tr("Battery", "Bateria"),
                detail = if (batteryOk) tr("Unrestricted · long downloads keep running", "Sem otimização · downloads longos seguem") else tr("Optimized · long downloads may pause", "Otimizada · downloads longos podem pausar"),
                ok = batteryOk,
                onGrant = {
                    openBatteryOptimizationSettings(context)
                    batteryOk = isIgnoringBatteryOptimizations(context)
                },
            )
            if (onOpenOnboarding != null) {
                ConnectedActions(listOf(StatusAction(tr("First-run setup", "Configuração inicial"), Icons.Outlined.Security, onClick = onOpenOnboarding)))
            }
        }
    }
    val hubcapSection: @Composable () -> Unit = {
        StatusSection(icon = Icons.Outlined.Cloud, title = "Hubcap") {
            DetailRow(Icons.Outlined.Person, tr("Account", "Conta"), acc.username ?: "—")
            if (acc.dailyLimit > 0) DetailRow(Icons.Outlined.Speed, tr("Today", "Hoje"), "${acc.dailyUsage} / ${acc.dailyLimit}")
            DetailRow(Icons.Outlined.Schedule, tr("Last health check", "Último health check"), acc.lastCheck ?: "—")
            DetailRow(Icons.Outlined.Key, tr("Hubcap key", "Chave do Hubcap"), if (state.settings.hasApiKey) state.settings.maskedKey() else tr("Not configured", "Não configurada"), mono = state.settings.hasApiKey)
        }
    }
    val versionsSection: @Composable () -> Unit = {
        StatusSection(icon = Icons.Outlined.Info, title = tr("Versions", "Versões")) {
            DetailRow(Icons.Outlined.Apps, "ACCELA", "v${state.versionName} · ${context.packageName}", mono = true)
            DetailRow(Icons.Outlined.Android, "Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}")
            DetailRow(Icons.Outlined.Build, "Build", "targetSdk ${state.permission.targetSdk} · arm64-v8a · Compose M3E", mono = true)
        }
    }
    val diagnosticsActions: @Composable () -> Unit = {
        ConnectedActions(
            listOf(
                StatusAction(tr("Copy diagnostics", "Copiar diagnóstico"), Icons.Outlined.ContentCopy) {
                    copyText(context, diagnosticsText(), tr("ACCELA diagnostics", "ACCELA diagnóstico"))
                    notify(tr("Diagnostics copied", "Diagnóstico copiado"))
                },
                StatusAction(tr("Export logs", "Exportar logs"), Icons.Outlined.Share, onClick = exportLogs),
            ),
            height = 52.dp,
        )
    }
    val console: @Composable () -> Unit = {
        val lines by controller.logs.collectAsStateWithLifecycle()
        ConsolePanel(
            lines = lines,
            height = 200.dp,
            onExpand = onOpenConsole,
            onCopy = {
                copyText(context, controller.logsAsText(), "accela.log")
                notify(tr("Console copied", "Console copiado"))
            },
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .accelaTopInset()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(6.dp))
        AccelaBackHeader(
            title = tr("Status & diagnostics", "Status e diagnóstico"),
            subtitle = "ACCELA v${state.versionName} · Android ${Build.VERSION.RELEASE} · ${Build.MODEL}",
            onBack = onBack,
            actions = {
                FilledTonalIconButton(
                    onClick = {
                        if (!refreshing) {
                            haptics.perform(AccelaHaptic.Tap)
                            refreshing = true
                            scope.launch {
                                controller.refreshAll()
                                refreshing = false
                                notify(tr("Diagnostics refreshed", "Diagnóstico atualizado"))
                            }
                        }
                    },
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.size(48.dp),
                ) {
                    if (refreshing) LoadingIndicator(modifier = Modifier.size(24.dp)) else Icon(Icons.Outlined.Refresh, contentDescription = tr("Refresh diagnostics", "Atualizar diagnóstico"))
                }
            },
        )
        Spacer(Modifier.height(14.dp))
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            if (maxWidth >= 720.dp) {
                // Thor / wide: health + job + console on the left, the detailed sections on the right.
                Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Column(
                        modifier = Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        healthTiles()
                        lastJob()
                        diagnosticsActions()
                        console()
                        Spacer(Modifier.height(8.dp))
                    }
                    Column(
                        modifier = Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        engineSection()
                        deviceSection()
                        hubcapSection()
                        versionsSection()
                        Spacer(Modifier.height(8.dp))
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    healthTiles()
                    lastJob()
                    engineSection()
                    deviceSection()
                    hubcapSection()
                    versionsSection()
                    diagnosticsActions()
                    console()
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Building blocks (M3E): health tiles with expressive shapes, section cards, detail/permission rows
// ---------------------------------------------------------------------------------------------

private data class HealthTileSpec(
    val icon: ImageVector,
    val shape: RoundedPolygon,
    val label: String,
    val value: String,
    val tone: StatusTone,
    val onClick: (() -> Unit)? = null,
)

/** 2×2 connected grid of health tiles (one row of four when there is room). */
@Composable
private fun HealthGrid(tiles: List<HealthTileSpec>) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val perRow = if (maxWidth >= 560.dp) 4 else 2
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            tiles.chunked(perRow).forEachIndexed { rowIndex, row ->
                val rows = (tiles.size + perRow - 1) / perRow
                Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.forEachIndexed { i, tile ->
                        val outer = 28.dp
                        val inner = 8.dp
                        val shape = RoundedCornerShape(
                            topStart = if (rowIndex == 0 && i == 0) outer else inner,
                            topEnd = if (rowIndex == 0 && i == row.lastIndex) outer else inner,
                            bottomStart = if (rowIndex == rows - 1 && i == 0) outer else inner,
                            bottomEnd = if (rowIndex == rows - 1 && i == row.lastIndex) outer else inner,
                        )
                        HealthTile(tile, shape, Modifier.weight(1f).fillMaxHeight())
                    }
                }
            }
        }
    }
}

@Composable
private fun HealthTile(spec: HealthTileSpec, shape: Shape, modifier: Modifier) {
    val c = MaterialTheme.colorScheme
    val tone = spec.tone.toneColor()
    Surface(
        modifier = modifier.then(if (spec.onClick != null) Modifier.clip(shape).expressiveClickable(onClick = spec.onClick) else Modifier),
        shape = shape,
        color = tone.copy(alpha = 0.10f).compositeOver(c.surfaceContainerLow),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Box(
                modifier = Modifier.size(44.dp).clip(spec.shape.toShape()).background(tone.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(spec.icon, contentDescription = null, tint = tone, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.height(14.dp))
            Text(spec.value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(spec.label, style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Section card: tonal icon well + title, then content. */
@Composable
private fun StatusSection(
    icon: ImageVector,
    title: String,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(28.dp), color = c.surfaceContainerLow, modifier = Modifier.fillMaxWidth().animateContentSize()) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier.size(36.dp).clip(CircleShape).background(c.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = c.onPrimaryContainer, modifier = Modifier.size(20.dp))
                }
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = c.onSurface, modifier = Modifier.weight(1f))
                trailing?.invoke()
            }
            content()
        }
    }
}

/** Label over value; monospace only for raw technical values (paths, ids, keys). */
@Composable
private fun DetailRow(icon: ImageVector, label: String, value: String, mono: Boolean = false) {
    val c = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(icon, contentDescription = null, tint = c.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant)
            Text(
                value,
                style = if (mono) MaterialTheme.typography.monoMeta.copy(fontSize = 13.sp, lineHeight = 18.sp) else MaterialTheme.typography.bodyLarge,
                color = c.onSurface,
            )
        }
    }
}

@Composable
private fun PermissionRow(icon: ImageVector, label: String, detail: String, ok: Boolean, onGrant: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val extra = LocalAccelaColors.current
    val haptics = LocalAccelaHaptics.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(
            modifier = Modifier.size(20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (ok) Icons.Outlined.CheckCircle else icon, contentDescription = null, tint = if (ok) extra.success else c.error, modifier = Modifier.size(20.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant)
            Text(detail, style = MaterialTheme.typography.bodyLarge, color = c.onSurface)
        }
        if (!ok) {
            FilledTonalButton(
                onClick = {
                    haptics.perform(AccelaHaptic.Tap)
                    onGrant()
                },
                shapes = ButtonDefaults.shapes(),
                contentPadding = PaddingValues(horizontal = 16.dp),
                modifier = Modifier.height(40.dp),
            ) { Text(tr("Grant", "Conceder")) }
        }
    }
}

private class StatusAction(val label: String, val icon: ImageVector, val enabled: Boolean = true, val onClick: () -> Unit)

/** M3E connected button group (outer corners round, inner tight). */
@Composable
private fun ConnectedActions(actions: List<StatusAction>, height: androidx.compose.ui.unit.Dp = 48.dp) {
    val haptics = LocalAccelaHaptics.current
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        actions.forEachIndexed { i, action ->
            val outer = height / 2
            val inner = 8.dp
            val source = remember { MutableInteractionSource() }
            FilledTonalButton(
                onClick = {
                    haptics.perform(AccelaHaptic.Tap)
                    action.onClick()
                },
                enabled = action.enabled,
                interactionSource = source,
                shape = RoundedCornerShape(
                    topStart = if (i == 0) outer else inner,
                    bottomStart = if (i == 0) outer else inner,
                    topEnd = if (i == actions.lastIndex) outer else inner,
                    bottomEnd = if (i == actions.lastIndex) outer else inner,
                ),
                contentPadding = PaddingValues(horizontal = 10.dp),
                modifier = Modifier.weight(1f).height(height).pressScale(source),
            ) {
                Icon(action.icon, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(action.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun LastJobCard(
    state: AppUiState,
    onOpenConsole: () -> Unit,
    onOpenLibrary: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val job = state.activeJob ?: state.lastFinished
    Surface(shape = RoundedCornerShape(28.dp), color = c.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        if (job == null) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(Modifier.size(72.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(Color.Black), contentAlignment = Alignment.Center) {
                    LainGif(gifRes = R.raw.fauux_cables, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(tr("No downloads yet", "Nenhum download ainda"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = c.onSurface)
                    Text(
                        tr("Once you download a game, every step of the job shows up here.", "Quando você baixar um jogo, cada etapa do job aparece aqui."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.onSurfaceVariant,
                    )
                }
            }
            return@Surface
        }
        val isActive = job.status == JobStatus.RUNNING
        val tone = when (job.status) {
            JobStatus.DONE -> StatusTone.SUCCESS
            JobStatus.FAILED, JobStatus.CANCELLED -> StatusTone.ERROR
            JobStatus.RUNNING -> StatusTone.ROSE
            else -> StatusTone.NEUTRAL
        }
        val title = when (job.status) {
            JobStatus.DONE -> if (job.isUpdate) tr("Updated", "Atualizado") else tr("Completed", "Concluído")
            JobStatus.FAILED -> tr("Failed", "Falhou")
            JobStatus.CANCELLED -> tr("Cancelled", "Cancelado")
            JobStatus.RUNNING -> tr("In progress", "Em andamento")
            else -> tr("Waiting", "Aguardando")
        }
        val whenText = if (isActive) tr("now", "agora") else formatWhen(System.currentTimeMillis() - (job.elapsedMs.takeIf { it > 0 } ?: 1_000L))
        Column(modifier = Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatusBadge(text = title, tone = tone, icon = if (job.status == JobStatus.DONE) Icons.Outlined.CheckCircle else null)
                Text(
                    text = listOfNotNull(whenText, (job.bytesTotal.takeIf { it > 0L } ?: job.totalBytes).takeIf { it > 0L }?.let(::formatBytes)).joinToString(" · "),
                    style = MaterialTheme.typography.labelLarge,
                    color = c.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            Text(job.displayName, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, color = c.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
            // The pipeline as a connected M3E segment row (done / pending / skipped).
            val done = job.status == JobStatus.DONE
            JobSteps(
                listOf(
                    JobStep(tr("Zip", "Zip"), done || job.progress != null || job.phase.stepIndex > 0),
                    JobStep(tr("Content", "Conteúdo") + " ${job.depotsDone}/${job.depotsTotal.coerceAtLeast(1)}", done || job.phase.stepIndex > 1),
                    JobStep(tr("Preparation", "Preparação"), done || job.phase.stepIndex > 2, skipped = !state.settings.runSteamless && job.update?.keepSteamless != true),
                    JobStep(tr("Compatibility", "Compatibilidade"), done || job.phase.stepIndex > 3, skipped = false),
                ),
            )
            if (isActive) {
                val p = job.progress
                if (p != null) {
                    LinearWavyProgressIndicator(progress = { p.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                } else {
                    LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
            Text(
                text = buildList {
                    add(tr("Took ${formatDuration(job.elapsedMs)}", "Levou ${formatDuration(job.elapsedMs)}").takeIf { !isActive } ?: tr("Running for ${formatDuration(job.elapsedMs)}", "Rodando há ${formatDuration(job.elapsedMs)}"))
                    if (job.speedBps > 0) add(tr("${formatSpeed(job.speedBps)} avg", "${formatSpeed(job.speedBps)} médio"))
                    job.errorCode?.let { add(it) }
                }.joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = c.onSurfaceVariant,
            )
            Text(job.updateLabel ?: job.fileName, style = MaterialTheme.typography.monoSmall, color = c.onSurfaceVariant.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            ConnectedActions(
                listOf(
                    StatusAction(tr("Console", "Console"), Icons.Outlined.Terminal, onClick = onOpenConsole),
                    StatusAction(tr("Library", "Biblioteca"), Icons.Outlined.LibraryBooks, onClick = onOpenLibrary),
                ),
            )
        }
    }
}

private data class JobStep(val label: String, val ok: Boolean, val skipped: Boolean = false)

@Composable
private fun JobSteps(steps: List<JobStep>) {
    val c = MaterialTheme.colorScheme
    val extra = LocalAccelaColors.current
    Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        steps.forEachIndexed { i, step ->
            val outer = 18.dp
            val inner = 6.dp
            val container = when {
                step.skipped -> c.surfaceContainerHigh.copy(alpha = 0.5f)
                step.ok -> extra.success.copy(alpha = 0.18f).compositeOver(c.surfaceContainerHigh)
                else -> c.surfaceContainerHigh
            }
            Surface(
                // Room by the longest word, so no step name is cut in the middle.
                modifier = Modifier.weight(step.label.split(' ').maxOf { it.length }.coerceAtLeast(5).toFloat()).fillMaxHeight(),
                shape = RoundedCornerShape(
                    topStart = if (i == 0) outer else inner,
                    bottomStart = if (i == 0) outer else inner,
                    topEnd = if (i == steps.lastIndex) outer else inner,
                    bottomEnd = if (i == steps.lastIndex) outer else inner,
                ),
                color = container,
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = when {
                            step.skipped -> Icons.Outlined.Remove
                            step.ok -> Icons.Outlined.CheckCircle
                            else -> Icons.Outlined.Schedule
                        },
                        contentDescription = null,
                        tint = when {
                            step.skipped -> c.onSurfaceVariant.copy(alpha = 0.6f)
                            step.ok -> extra.success
                            else -> c.onSurfaceVariant
                        },
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (step.skipped) "${step.label} · ${tr("off", "off")}" else step.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (step.ok) c.onSurface else c.onSurfaceVariant,
                        maxLines = 2,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}
