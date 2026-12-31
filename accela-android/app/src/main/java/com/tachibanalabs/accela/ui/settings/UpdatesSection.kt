@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.tachibanalabs.accela.ui.settings

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tachibanalabs.accela.BuildConfig
import com.tachibanalabs.accela.data.update.AppUpdateConfig
import com.tachibanalabs.accela.data.update.ReleaseNotes
import com.tachibanalabs.accela.data.update.UpdateInfo
import com.tachibanalabs.accela.ui.components.AccelaButton
import com.tachibanalabs.accela.ui.components.AccelaButtonStyle
import com.tachibanalabs.accela.ui.components.AccelaProgressBar
import com.tachibanalabs.accela.ui.components.SettingSwitchRow
import com.tachibanalabs.accela.ui.components.SettingRow
import com.tachibanalabs.accela.ui.components.openLink
import com.tachibanalabs.accela.ui.i18n.AppLanguage
import com.tachibanalabs.accela.ui.i18n.AppText
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.AppController
import com.tachibanalabs.accela.ui.state.AppUpdateCoordinator
import com.tachibanalabs.accela.ui.state.AppUiState
import com.tachibanalabs.accela.ui.theme.AccelaMotion
import com.tachibanalabs.accela.ui.theme.LocalAccelaColors
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion
import com.tachibanalabs.accela.ui.update.NoteLine

/** What the version card under the list opens: the whole update, then the choices around it. */
@Composable
internal fun UpdatesSection(
    state: AppUiState,
    controller: AppController,
    notify: (String) -> Unit,
    onRequestNotifications: () -> Unit,
) {
    val context = LocalContext.current
    val updater = controller.appUpdate
    val settings = state.settings
    fun open(url: String, fallback: String? = null) {
        if (!context.openLink(url) && (fallback == null || !context.openLink(fallback))) {
            notify(tr("No app can open this link", "Nenhum app consegue abrir este link"))
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        UpdateCard(
            view = appUpdateView(state.appUpdate, gameJobRunning = state.hasActive),
            onAction = { it.run(updater) },
            onOpenUrl = { open(it) },
            onOpenUpdate = updater::openUpdate,
        )
        SettingsGroup {
            item {
                SettingSwitchRow(tr("Check by itself", "Verificar sozinho"), checked = settings.autoCheckUpdates, onCheckedChange = controller::setAutoCheckUpdates)
            }
            item {
                SettingSwitchRow(
                    title = tr("Notify me", "Me avisar"),
                    subtitle = if (settings.autoCheckUpdates && !state.permission.notifications) tr("Notifications are off for ACCELA in Android", "As notificações do ACCELA estão desligadas no Android") else null,
                    checked = settings.notifyUpdates,
                    enabled = settings.autoCheckUpdates,
                    onCheckedChange = { on ->
                        controller.setNotifyUpdates(on)
                        if (on && !state.permission.notifications) onRequestNotifications()
                    },
                )
            }
        }
        SettingsGroup {
            if (state.appUpdate.ownNotes != null) {
                item { SettingRow(title = tr("What's new in ${BuildConfig.VERSION_NAME}", "Novidades da ${BuildConfig.VERSION_NAME}"), onClick = updater::openWhatsNew) }
            }
            item { SettingRow(title = tr("All versions on GitHub", "Todas as versões no GitHub"), onClick = { open(AppUpdateConfig.RELEASES_URL) }) }
            item { SettingRow(title = tr("Add to Obtainium", "Adicionar ao Obtainium"), onClick = { open(AppUpdateConfig.OBTAINIUM_URL, AppUpdateConfig.OBTAINIUM_FALLBACK_URL) }) }
        }
        Text(
            // What a bug report asks for.
            text = listOfNotNull(
                "ACCELA ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                state.appUpdate.engineVersion?.let { tr("engine $it", "motor $it") },
                deviceName(),
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp),
        )
    }
}

@Composable
private fun UpdateCard(view: AppUpdateView, onAction: (AppUpdateAction) -> Unit, onOpenUrl: (String) -> Unit, onOpenUpdate: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val reduced = rememberReducedMotion()
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = scheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.animateContentSize(if (reduced) snap() else AccelaMotion.morph()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                ToneMark(view.tone)
                AnimatedContent(
                    targetState = view,
                    // The percentage changes many times: only a new state is a transition.
                    contentKey = { it.title },
                    transitionSpec = {
                        (fadeIn(tween(200)) togetherWith fadeOut(tween(110))).using(SizeTransform(clip = false) { _, _ -> if (reduced) snap() else AccelaMotion.morph() })
                    },
                    label = "update-status",
                    modifier = Modifier.weight(1f),
                ) { shown ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            shown.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = scheme.onSurface,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                        if (shown.body.isNotEmpty()) {
                            Text(shown.body, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                        }
                    }
                }
            }
            AnimatedVisibility(
                visible = view.showProgress,
                enter = expandVertically(AccelaMotion.morph()) + fadeIn(),
                exit = shrinkVertically(AccelaMotion.morph()) + fadeOut(),
            ) {
                AccelaProgressBar(progress = view.progress, modifier = Modifier.fillMaxWidth())
            }
            view.release?.let { ReleaseDetails(it, onOpenUrl, onOpenUpdate) }
            view.action?.let { action ->
                AccelaButton(
                    text = action.label(),
                    onClick = { onAction(action) },
                    icon = action.icon(),
                    style = when (action) {
                        AppUpdateAction.DOWNLOAD, AppUpdateAction.INSTALL, AppUpdateAction.ALLOW -> AccelaButtonStyle.PRIMARY
                        else -> AccelaButtonStyle.TONAL
                    },
                    enabled = view.actionEnabled,
                    modifier = Modifier.fillMaxWidth(),
                    height = 52.dp,
                )
            }
            view.release?.let { release ->
                AccelaButton(
                    text = tr("View on GitHub", "Ver no GitHub"),
                    onClick = { onOpenUrl(AppUpdateConfig.releaseUrl(release.tag)) },
                    icon = Icons.AutoMirrored.Rounded.OpenInNew,
                    style = AccelaButtonStyle.GHOST,
                    modifier = Modifier.fillMaxWidth(),
                    height = 48.dp,
                )
            }
        }
    }
}

@Composable
private fun ToneMark(tone: AppUpdateTone) {
    val scheme = MaterialTheme.colorScheme
    val extra = LocalAccelaColors.current
    val tint = when (tone) {
        AppUpdateTone.QUIET -> scheme.onSurfaceVariant
        AppUpdateTone.GOOD -> extra.success
        AppUpdateTone.NEW, AppUpdateTone.BUSY -> scheme.primary
        AppUpdateTone.PROBLEM -> extra.warning
    }
    Box(
        modifier = Modifier.size(52.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(tint.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        if (tone == AppUpdateTone.BUSY) {
            LoadingIndicator(modifier = Modifier.size(34.dp), color = tint)
        } else {
            Icon(tone.icon(), contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
        }
    }
}

private fun AppUpdateTone.icon(): ImageVector = when (this) {
    AppUpdateTone.QUIET, AppUpdateTone.BUSY -> Icons.Rounded.History
    AppUpdateTone.GOOD -> Icons.Rounded.Check
    AppUpdateTone.NEW -> Icons.Rounded.ArrowUpward
    AppUpdateTone.PROBLEM -> Icons.Rounded.Warning
}

internal fun AppUpdateAction.icon(): ImageVector? = when (this) {
    AppUpdateAction.CHECK, AppUpdateAction.RETRY, AppUpdateAction.DOWNLOAD_AGAIN -> Icons.Rounded.Refresh
    AppUpdateAction.DOWNLOAD -> Icons.Rounded.Download
    AppUpdateAction.INSTALL -> Icons.Rounded.ArrowUpward
    AppUpdateAction.CANCEL -> Icons.Rounded.Close
    AppUpdateAction.ALLOW -> null
}

internal fun AppUpdateAction.run(updater: AppUpdateCoordinator) = when (this) {
    AppUpdateAction.CHECK -> updater.check()
    AppUpdateAction.DOWNLOAD -> updater.download()
    AppUpdateAction.CANCEL -> updater.cancelDownload()
    AppUpdateAction.INSTALL -> updater.install()
    AppUpdateAction.RETRY, AppUpdateAction.DOWNLOAD_AGAIN, AppUpdateAction.ALLOW -> updater.retry()
}

private const val NOTES_PREVIEW = 4

/** The start of the release notes in the app's language; all of them are on the update's own screen. */
@Composable
private fun ReleaseDetails(release: UpdateInfo, onOpenUrl: (String) -> Unit, onOpenUpdate: () -> Unit) {
    val notes = release.notes(portuguese = AppText.language == AppLanguage.PT_BR)
    val blocks = remember(notes) { ReleaseNotes.parse(notes) }
    val scheme = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(20.dp), color = scheme.surfaceContainerHighest, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (blocks.isNotEmpty()) {
                Text(
                    tr("What's new", "Novidades"),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = scheme.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
                blocks.take(NOTES_PREVIEW).forEach { NoteLine(it, onOpenUrl) }
            }
            AccelaButton(
                text = tr("See the whole update", "Ver a atualização completa"),
                onClick = onOpenUpdate,
                style = AccelaButtonStyle.GHOST,
                modifier = Modifier.fillMaxWidth(),
                height = 48.dp,
            )
        }
    }
}

private fun deviceName(): String {
    val maker = Build.MANUFACTURER.orEmpty().replaceFirstChar { it.uppercase() }
    val model = Build.MODEL.orEmpty()
    return (if (model.startsWith(maker, ignoreCase = true)) model else "$maker $model").trim()
}
