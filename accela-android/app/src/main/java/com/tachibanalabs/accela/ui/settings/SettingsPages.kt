@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.tachibanalabs.accela.ui.settings

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tachibanalabs.accela.ui.components.AccelaButton
import com.tachibanalabs.accela.ui.components.AccelaButtonStyle
import com.tachibanalabs.accela.ui.components.AccelaNumberStepper
import com.tachibanalabs.accela.ui.components.AccelaSecretField
import com.tachibanalabs.accela.ui.components.AccelaSegmented
import com.tachibanalabs.accela.ui.components.DockSurfaceMode
import com.tachibanalabs.accela.ui.components.LainGif
import com.tachibanalabs.accela.ui.components.LainGifs
import com.tachibanalabs.accela.ui.components.PressDefaults
import com.tachibanalabs.accela.ui.components.SettingRow
import com.tachibanalabs.accela.ui.components.SettingSwitchRow
import com.tachibanalabs.accela.ui.components.SettingValueRow
import com.tachibanalabs.accela.ui.components.expressiveSelectable
import com.tachibanalabs.accela.ui.hubcap.HubcapCopy
import com.tachibanalabs.accela.ui.hubcap.copiedHubcapKey
import com.tachibanalabs.accela.ui.i18n.AppLanguage
import com.tachibanalabs.accela.ui.i18n.AppText
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.onboarding.openBatteryOptimizationSettings
import com.tachibanalabs.accela.ui.state.HubcapErrorKind
import com.tachibanalabs.accela.ui.state.HubcapStatus
import com.tachibanalabs.accela.ui.state.StorageCopy
import com.tachibanalabs.accela.ui.state.TestState
import com.tachibanalabs.accela.ui.theme.AccelaHaptic
import com.tachibanalabs.accela.ui.theme.AccelaMotion
import com.tachibanalabs.accela.ui.theme.AccentPreset
import com.tachibanalabs.accela.ui.theme.LocalAccelaColors
import com.tachibanalabs.accela.ui.theme.LocalAccelaHaptics
import com.tachibanalabs.accela.ui.theme.ThemeMode

/** What is inside a row. A line under a title only when something is wrong or it can't be told otherwise. */
@Composable
internal fun SectionPage(id: SettingsSectionId, env: SettingsEnv) {
    when (id) {
        SettingsSectionId.ACCOUNT -> AccountSection(env)
        SettingsSectionId.DOWNLOADS -> DownloadsSection(env)
        SettingsSectionId.LOOK -> LookSection(env)
        SettingsSectionId.COMPANION -> CompanionSection(env)
        SettingsSectionId.SYSTEM -> SystemSection(env)
        SettingsSectionId.UPDATES -> UpdatesSection(env.state, env.controller, env.notify, env.onRequestNotifications)
        SettingsSectionId.ABOUT -> AboutSection(env)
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
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (settings.hasApiKey) {
            Surface(shape = RoundedCornerShape(24.dp), color = palette.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val statusColor = when (account.status) {
                            HubcapStatus.ONLINE -> extra.success
                            HubcapStatus.CHECKING -> extra.warning
                            HubcapStatus.OFFLINE, HubcapStatus.KEY_REFUSED, HubcapStatus.CLOUDFLARE -> palette.error
                            else -> palette.onSurfaceVariant
                        }
                        Box(Modifier.size(10.dp).clip(CircleShape).background(statusColor))
                        Text(
                            text = AccountCopy.status(account.status),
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
                            Text(tr("Used today", "Usado hoje"), style = MaterialTheme.typography.bodyMedium, color = palette.onSurfaceVariant)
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
                            // Nothing is going on: a moving wave would redraw the window for as long as this pane exists.
                            waveSpeed = 0.dp,
                        )
                        account.expiresAt?.let { Text(tr("Key expires $it", "A chave expira $it"), style = MaterialTheme.typography.bodyMedium, color = palette.onSurfaceVariant) }
                    }
                    account.failure?.takeIf { it.kind != HubcapErrorKind.NONE }?.let { failure ->
                        Text(
                            text = failure.sentence.text,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.error,
                        )
                    }
                }
            }
        }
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
        if (!settings.hasApiKey) Text(HubcapCopy.accountHowTo(), style = MaterialTheme.typography.bodyMedium, color = palette.onSurfaceVariant)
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
                    text = testMessage?.text.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (settings.hasApiKey) {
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
    SettingsGroup {
        item {
            SettingValueRow(
                title = tr("Folder", "Pasta"),
                value = folderName(env),
                subtitle = StorageCopy.space(state),
                onClick = env.onEditDestination,
                valueColor = if (state.destination.missing) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
        }
        item {
            SettingRow(
                title = tr("At a time", "Por vez"),
                trailing = { AccelaNumberStepper(value = settings.maxDownloads, onValueChange = { env.controller.setMaxDownloads(it) }) },
            )
        }
        item {
            SettingSwitchRow(
                title = tr("Notifications", "Notificações"),
                subtitle = if (state.permission.notifications) null else tr("Off for ACCELA in Android", "Desligadas para o ACCELA no Android"),
                checked = settings.notificationsEnabled && state.permission.notifications,
                onCheckedChange = { enabled ->
                    if (enabled && !state.permission.notifications) env.onRequestNotifications() else env.controller.setNotifications(enabled)
                },
            )
        }
        item {
            SettingSwitchRow(
                title = tr("Keep the Wi-Fi on while downloading", "Manter o Wi-Fi ligado durante o download"),
                checked = settings.keepWifi,
                onCheckedChange = { env.controller.setKeepWifi(it) },
            )
        }
        item {
            SettingSwitchRow(
                title = tr("Prepare the game", "Preparar o jogo"),
                checked = settings.runSteamless,
                onCheckedChange = { env.controller.setRunSteamless(it) },
            )
        }
        item {
            SettingSwitchRow(
                title = tr("Skip the choice when there is only one", "Pular a escolha quando só há uma"),
                checked = settings.autoSkipSingleChoice,
                onCheckedChange = { env.controller.setAutoSkip(it) },
            )
        }
    }
}

@Composable
private fun LookSection(env: SettingsEnv) {
    val context = LocalContext.current
    val haptics = LocalAccelaHaptics.current
    val settings = env.state.settings
    val mode = settings.themeModeEnum()
    val accent = settings.accentPreset()
    val blurSupported = Build.VERSION.SDK_INT >= DockSurfaceMode.MIN_BLUR_SDK
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column {
            AccelaSegmented(
                options = listOf(ThemeMode.ACCELA, ThemeMode.DYNAMIC),
                selected = mode,
                onSelect = { env.controller.setThemeMode(it) },
                label = { if (it == ThemeMode.DYNAMIC) "Material You" else "Lain" },
                height = 52.dp,
                modifier = Modifier.fillMaxWidth(),
            )
            // Accent swatches only exist for the Lain scheme: they fold away under Material You.
            AnimatedVisibility(
                visible = mode != ThemeMode.DYNAMIC,
                enter = expandVertically(AccelaMotion.morph()) + fadeIn(),
                exit = shrinkVertically(AccelaMotion.morph()) + fadeOut(),
            ) {
                Row(modifier = Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
        }
        SettingsGroup {
            item {
                SettingSwitchRow(tr("Pure black", "Preto puro"), checked = settings.pureBlack, onCheckedChange = { env.controller.setPureBlack(it) })
            }
            item {
                SettingSwitchRow(tr("Animated Lain", "Lain animada"), checked = settings.gifEnabled, onCheckedChange = { env.controller.setGifEnabled(it) })
            }
            item {
                SettingSwitchRow(
                    title = tr("Haptics", "Vibração"),
                    checked = settings.hapticsEnabled,
                    onCheckedChange = { enabled ->
                        env.controller.setHapticsEnabled(enabled)
                        // Turning it on answers with one confirm tick (the provider updates next frame).
                        if (enabled) haptics.perform(AccelaHaptic.Confirm)
                    },
                )
            }
            // An Android without the blur has nothing to choose.
            if (blurSupported) {
                item {
                    SettingSwitchRow(tr("Less blur", "Menos desfoque"), checked = settings.reduceDynamicBlur, onCheckedChange = { env.controller.setReduceDynamicBlur(it) })
                }
            }
        }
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
            height = 52.dp,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
internal fun accentName(preset: AccentPreset): String = when (preset) {
    AccentPreset.ROSE_LAIN -> "Lain"
    AccentPreset.CIANO_WIRED -> "Wired"
    AccentPreset.AMBER_SONIC -> tr("Amber", "Âmbar")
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

@Composable
private fun CompanionSection(env: SettingsEnv) {
    val settings = env.state.settings
    SettingsGroup {
        item {
            SettingSwitchRow(tr("Use the second screen", "Usar a segunda tela"), checked = settings.secondScreenEnabled, onCheckedChange = { env.controller.setSecondScreenEnabled(it) })
        }
        item {
            SettingValueRow(
                title = tr("Open it now", "Abrir agora"),
                value = if (env.palcoActive) tr("Active", "Ativa") else tr("Open", "Abrir"),
                subtitle = env.palcoStatus.takeIf { !env.palcoActive },
                onClick = env.onTestPalco,
            )
        }
        item {
            SettingValueRow(title = tr("Show it on this screen", "Mostrar nesta tela"), value = tr("Open", "Abrir"), onClick = env.onOpenPalcoFullscreen)
        }
    }
}

/** Only what is still pending ([SettingsLayout.systemRows]). */
@Composable
private fun SystemSection(env: SettingsEnv) {
    val context = LocalContext.current
    val permission = env.state.permission
    val files = permission.storage || permission.allFiles
    SettingsGroup {
        env.systemRows.forEach { row ->
            item {
                when (row) {
                    SystemRow.PERMISSIONS -> SettingValueRow(
                        title = when {
                            files -> tr("Notifications", "Notificações")
                            permission.notifications -> tr("Files", "Arquivos")
                            else -> tr("Files and notifications", "Arquivos e notificações")
                        },
                        value = tr("Allow", "Permitir"),
                        onClick = { if (files) env.onRequestNotifications() else env.onRequestStorage() },
                    )
                    SystemRow.BATTERY -> SettingValueRow(
                        title = tr("Download with the screen off", "Baixar com a tela apagada"),
                        value = tr("Allow", "Permitir"),
                        onClick = {
                            openBatteryOptimizationSettings(context)
                            env.onBatteryRecheck()
                        },
                    )
                    SystemRow.SETUP -> SettingValueRow(title = tr("First-run setup", "Configuração inicial"), value = tr("Reopen", "Reabrir"), onClick = env.onOpenOnboarding)
                }
            }
        }
    }
}

@Composable
private fun AboutSection(env: SettingsEnv) {
    val palette = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text = tr(
                "ACCELA is early in development: an experimental project kept by one person. Expect rough edges.",
                "O ACCELA ainda está no começo: um projeto experimental, mantido por uma pessoa só. Espere falhas.",
            ),
            style = MaterialTheme.typography.bodyLarge,
            color = palette.onSurface,
            modifier = Modifier.padding(horizontal = 6.dp),
        )
        SettingsGroup {
            item { SettingRow(title = tr("Credits", "Créditos"), onClick = env.onOpenCredits) }
            item {
                // What leaves the device is always said here.
                SettingSwitchRow(
                    title = tr("Community data", "Dados da comunidade"),
                    subtitle = tr(
                        "How games run for other people. Sends EmuReady the games' IDs and your device's brand and model.",
                        "Como os jogos rodam para outras pessoas. Envia ao EmuReady os IDs dos jogos e a marca e o modelo do aparelho.",
                    ),
                    checked = env.state.settings.communityEnabled,
                    onCheckedChange = { env.controller.setCommunityEnabled(it) },
                )
            }
            item {
                SettingValueRow(title = tr("Restore defaults", "Restaurar o padrão"), value = tr("Reset", "Resetar"), onClick = env.onReset, valueColor = palette.error)
            }
        }
        LainGif(
            gifRes = LainGifs.MAIN,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp).size(width = 150.dp, height = 90.dp),
            contentScale = ContentScale.Fit,
            animated = env.state.settings.gifEnabled,
            alpha = 0.85f,
        )
    }
}
