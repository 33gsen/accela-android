@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.tachibanalabs.accela.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Update
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tachibanalabs.accela.R
import com.tachibanalabs.accela.ui.components.AccelaBackHeader
import com.tachibanalabs.accela.ui.components.AccelaButton
import com.tachibanalabs.accela.ui.components.AccelaButtonStyle
import com.tachibanalabs.accela.ui.components.AccelaProgressBar
import com.tachibanalabs.accela.ui.components.AccelaSmallIconButton
import com.tachibanalabs.accela.ui.components.CardLook
import com.tachibanalabs.accela.ui.components.ContainerTransform
import com.tachibanalabs.accela.ui.components.DISCORD_INVITE_URL
import com.tachibanalabs.accela.ui.components.LocalTabActive
import com.tachibanalabs.accela.ui.components.LockTabSwipe
import com.tachibanalabs.accela.ui.components.OnTabReselect
import com.tachibanalabs.accela.ui.components.OriginCard
import com.tachibanalabs.accela.ui.components.OriginTracker
import com.tachibanalabs.accela.ui.components.PressDefaults
import com.tachibanalabs.accela.ui.components.accelaTopInset
import com.tachibanalabs.accela.ui.components.dockPadding
import com.tachibanalabs.accela.ui.components.expressiveClickable
import com.tachibanalabs.accela.ui.components.expressiveSelectable
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.state.HubcapStatus
import com.tachibanalabs.accela.ui.state.StorageCopy
import com.tachibanalabs.accela.ui.theme.AccelaMotion
import com.tachibanalabs.accela.ui.theme.ThemeMode
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion
import com.tachibanalabs.accela.util.DestinationIssue
import com.tachibanalabs.accela.util.StoragePaths

/** What the panel under a row that opens looks like: the row's own color and corner. */
@Composable
internal fun settingsRowLook() = CardLook(corner = 24.dp, color = MaterialTheme.colorScheme.surfaceContainer)

// =============================================================================================
// Compositions
// =============================================================================================

/** Portrait: the list, and the page its tapped row grows into. */
@Composable
internal fun SettingsSingleColumn(
    env: SettingsEnv,
    sections: List<SettingsSectionId>,
    open: SettingsSectionId?,
    cards: Map<SettingsSectionId, OriginCard>,
    origin: OriginTracker,
    onClose: () -> Unit,
) {
    val scroll = rememberScrollState()
    BackHandler(enabled = LocalTabActive.current && open != null, onBack = onClose)
    LockTabSwipe(open != null)
    OnTabReselect("settings") { if (open != null) onClose() else scroll.animateScrollTo(0) }
    BoxWithConstraints(Modifier.fillMaxSize().accelaTopInset()) {
        val room = maxHeight
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                // Discord and the version sit at the foot of the window, however few rows there are.
                .heightIn(min = room)
                .dockPadding()
                .padding(horizontal = 16.dp)
                .padding(top = 28.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(
                    text = tr("Settings", "Ajustes"),
                    style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(start = 6.dp, bottom = 22.dp).semantics { heading() },
                )
                SettingsGroup {
                    sections.forEach { id ->
                        item(cards.getValue(id).modifier) { SectionRow(id, env, selected = null, onClick = { env.onOpenSection(id) }) }
                    }
                }
            }
            Column(Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                VersionCard(env, cards.getValue(SettingsSectionId.UPDATES).modifier)
                DiscordCard(onOpen = { env.onOpenLink(DISCORD_INVITE_URL) })
            }
        }
    }
    ContainerTransform(
        target = open,
        originBounds = origin.origin,
        originCorner = 24.dp,
        card = origin,
        onCovered = { if (!it) origin.refresh() },
        onReleased = { origin.release() },
    ) { id ->
        val page = rememberScrollState()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .accelaTopInset()
                .imePadding()
                .verticalScroll(page)
                .dockPadding()
                .padding(horizontal = 16.dp)
                .padding(top = 12.dp, bottom = 16.dp),
        ) {
            AccelaBackHeader(title = sectionTitle(id), onBack = onClose, modifier = Modifier.padding(bottom = 20.dp))
            SectionPage(id, env)
        }
    }
}

/** Landscape and the Thor's top screen: the list on the left, the chosen page on the right. */
@Composable
internal fun SettingsTwoPane(
    env: SettingsEnv,
    sections: List<SettingsSectionId>,
    selected: SettingsSectionId,
    onSelect: (SettingsSectionId) -> Unit,
) {
    val reduced = rememberReducedMotion()
    OnTabReselect("settings") { onSelect(sections.first()) }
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
                .dockPadding()
                .padding(top = 8.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SettingsGroup {
                sections.forEach { id -> item(selected = id == selected) { SectionRow(id, env, selected = id == selected, onClick = { onSelect(id) }) } }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                VersionRow(env, selected = selected == SettingsSectionId.UPDATES)
                DiscordRow(onOpen = { env.onOpenLink(DISCORD_INVITE_URL) })
            }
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
                    .dockPadding()
                    .padding(top = 8.dp, bottom = 16.dp),
            ) {
                SectionPage(id, env)
            }
        }
    }
}

// =============================================================================================
// Rows
// =============================================================================================

/** Rows that belong together: each on its own piece, the outer corners larger than the ones between them. */
@Composable
internal fun SettingsGroup(modifier: Modifier = Modifier, rows: SettingsGroupScope.() -> Unit) {
    val items = SettingsGroupScope().apply(rows).items
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        items.forEachIndexed { i, row ->
            val palette = MaterialTheme.colorScheme
            val top by animateDpAsState(if (i == 0 || row.selected) 24.dp else 8.dp, spring(dampingRatio = 0.7f, stiffness = 500f), label = "row-top")
            val bottom by animateDpAsState(if (i == items.lastIndex || row.selected) 24.dp else 8.dp, spring(dampingRatio = 0.7f, stiffness = 500f), label = "row-bottom")
            val color by animateColorAsState(if (row.selected) palette.secondaryContainer else palette.surfaceContainer, spring(stiffness = 600f), label = "row-color")
            Surface(
                modifier = row.modifier.fillMaxWidth(),
                shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom),
                color = color,
                content = row.content,
            )
        }
    }
}

internal class SettingsGroupScope {
    internal class Item(val modifier: Modifier, val selected: Boolean, val content: @Composable () -> Unit)

    internal val items = mutableListOf<Item>()

    fun item(modifier: Modifier = Modifier, selected: Boolean = false, content: @Composable () -> Unit) {
        items += Item(modifier, selected, content)
    }
}

/** [selected] is null where a tap opens the page over the list. */
@Composable
private fun SectionRow(id: SettingsSectionId, env: SettingsEnv, selected: Boolean?, onClick: () -> Unit) {
    val palette = MaterialTheme.colorScheme
    val urgent = needsAttention(id, env)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = if (selected == null) 68.dp else 48.dp)
            .then(
                if (selected == null) {
                    Modifier.expressiveClickable(pressedScale = PressDefaults.Row, onClick = onClick)
                } else {
                    Modifier.expressiveSelectable(selected = selected, pressedScale = PressDefaults.Row, onClick = onClick)
                },
            )
            .padding(start = 20.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(sectionIcon(id), contentDescription = null, tint = if (urgent) palette.error else palette.primary, modifier = Modifier.size(24.dp))
        Text(
            text = sectionTitle(id),
            style = (if (selected == null) MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp) else MaterialTheme.typography.titleMedium).copy(fontWeight = FontWeight.SemiBold),
            color = if (selected == true) palette.onSecondaryContainer else palette.onSurface,
            maxLines = 1,
        )
        Text(
            text = sectionValue(id, env),
            style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
            color = if (urgent) palette.error else palette.onSurfaceVariant,
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (selected == null) Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = palette.onSurfaceVariant, modifier = Modifier.size(22.dp))
    }
}

@Composable
internal fun sectionTitle(id: SettingsSectionId): String = when (id) {
    SettingsSectionId.ACCOUNT -> tr("Account", "Conta")
    SettingsSectionId.DOWNLOADS -> tr("Downloads", "Downloads")
    SettingsSectionId.LOOK -> tr("Look & feel", "Visual e toque")
    SettingsSectionId.COMPANION -> tr("Second screen", "Segunda tela")
    SettingsSectionId.SYSTEM -> tr("Permissions", "Permissões")
    SettingsSectionId.UPDATES -> tr("Updates", "Atualizações")
    SettingsSectionId.ABOUT -> tr("About", "Sobre")
}

private fun sectionIcon(id: SettingsSectionId): ImageVector = when (id) {
    SettingsSectionId.ACCOUNT -> Icons.Rounded.Key
    SettingsSectionId.DOWNLOADS -> Icons.Rounded.Download
    SettingsSectionId.LOOK -> Icons.Rounded.Palette
    SettingsSectionId.COMPANION -> Icons.Rounded.Devices
    SettingsSectionId.SYSTEM -> Icons.Rounded.Security
    SettingsSectionId.UPDATES -> Icons.Rounded.Update
    SettingsSectionId.ABOUT -> Icons.Rounded.Info
}

private fun needsAttention(id: SettingsSectionId, env: SettingsEnv): Boolean = when (id) {
    SettingsSectionId.ACCOUNT -> env.state.settings.hasApiKey && env.state.hubcap.account.status == HubcapStatus.KEY_REFUSED
    SettingsSectionId.DOWNLOADS -> env.state.destination.missing
    SettingsSectionId.SYSTEM -> true
    else -> false
}

/** What the row is set to, in a word or two. */
@Composable
private fun sectionValue(id: SettingsSectionId, env: SettingsEnv): String {
    val s = env.state.settings
    val account = env.state.hubcap.account
    return when (id) {
        SettingsSectionId.ACCOUNT -> AccountCopy.short(s.hasApiKey, account)
        SettingsSectionId.DOWNLOADS -> if (env.state.destination.missing) StorageCopy.title(DestinationIssue.VOLUME_MISSING) else folderName(env)
        SettingsSectionId.LOOK -> if (s.themeModeEnum() == ThemeMode.DYNAMIC) "Material You" else accentName(s.accentPreset())
        SettingsSectionId.COMPANION -> if (s.secondScreenEnabled) tr("On", "Ligada") else tr("Off", "Desligada")
        SettingsSectionId.SYSTEM -> tr("Pending", "Pendente")
        SettingsSectionId.UPDATES, SettingsSectionId.ABOUT -> ""
    }
}

/** "Games/Pc", or the card's name. */
internal fun folderName(env: SettingsEnv): String = env.state.settings.destination.let { path ->
    val shown = StoragePaths.displayPath(path)
    if (shown.startsWith("/sdcard/")) shown.removePrefix("/sdcard/") else StoragePaths.shortName(path, env.state.destination.label)
}

// =============================================================================================
// Under the list: the version and Discord, nothing to open
// =============================================================================================

/** Where people get help, report bugs and hear about a new version first. In the color of the buttons (user). */
@Composable
private fun DiscordCard(onOpen: () -> Unit) {
    val palette = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(palette.secondaryContainer)
            .expressiveClickable(pressedScale = PressDefaults.Row, onClickLabel = tr("Open the ACCELA Discord", "Abrir o Discord do ACCELA"), onClick = onOpen)
            .padding(start = 22.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text("Discord", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = palette.onSecondaryContainer, maxLines = 1)
            Text(tr("Help, bugs and ideas", "Ajuda, bugs e ideias"), style = MaterialTheme.typography.bodyMedium, color = palette.onSecondaryContainer.copy(alpha = 0.74f), maxLines = 1)
        }
        Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_discord), contentDescription = null, tint = palette.onSecondaryContainer, modifier = Modifier.size(28.dp))
        }
    }
}

/** The version you have and everything a new one needs: check, download, install. A tap opens the rest. */
@Composable
private fun VersionCard(env: SettingsEnv, modifier: Modifier) {
    val palette = MaterialTheme.colorScheme
    val reduced = rememberReducedMotion()
    val update = env.state.appUpdate
    val view = appUpdateView(update, gameJobRunning = env.state.hasActive)
    val fresh = view.tone == AppUpdateTone.NEW
    val container by animateColorAsState(if (fresh) palette.primaryContainer else palette.surfaceContainer, tween(320), label = "version-color")
    val content = if (fresh) palette.onPrimaryContainer else palette.onSurface
    val action = view.action
    val wide = action != null && action != AppUpdateAction.CHECK
    Surface(modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp), color = container) {
        Column(
            modifier = Modifier
                .expressiveClickable(pressedScale = PressDefaults.Row, onClickLabel = tr("Open updates", "Abrir atualizações"), onClick = { env.onOpenSection(SettingsSectionId.UPDATES) })
                .animateContentSize(if (reduced) snap() else AccelaMotion.morph())
                .padding(start = 22.dp, end = 16.dp, top = 18.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                AnimatedContent(
                    targetState = versionLines(env.state.versionName, view),
                    contentKey = { it.first },
                    transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(110)) },
                    label = "version-lines",
                    modifier = Modifier.weight(1f),
                ) { (title, line) ->
                    Column {
                        Text(title, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp), color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(line, style = MaterialTheme.typography.bodyLarge, color = content.copy(alpha = 0.74f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (!wide) VersionButton(view, env)
            }
            if (view.showProgress) AccelaProgressBar(progress = view.progress, modifier = Modifier.fillMaxWidth().padding(end = 6.dp))
            if (wide) {
                AccelaButton(
                    text = action.label(),
                    onClick = { action.run(env.controller.appUpdate) },
                    icon = action.icon(),
                    style = if (fresh) AccelaButtonStyle.PRIMARY else AccelaButtonStyle.TONAL,
                    enabled = view.actionEnabled,
                    modifier = Modifier.fillMaxWidth().padding(end = 6.dp),
                    height = 52.dp,
                )
            }
        }
    }
}

/** What is happening to the version, and its button while that is only "check". */
@Composable
private fun VersionButton(view: AppUpdateView, env: SettingsEnv) {
    val palette = MaterialTheme.colorScheme
    val action = view.action
    Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
        if (action == null) {
            LoadingIndicator(modifier = Modifier.size(40.dp), color = palette.primary)
        } else {
            AccelaSmallIconButton(
                icon = action.icon() ?: Icons.Rounded.Update,
                contentDescription = action.label(),
                onClick = { action.run(env.controller.appUpdate) },
                enabled = view.actionEnabled,
                tint = palette.onSecondaryContainer,
                container = palette.secondaryContainer,
                size = 52.dp,
                iconSize = 24.dp,
            )
        }
    }
}

/** The version you have while it is the news; the state of the next one when there is one. */
private fun versionLines(current: String, view: AppUpdateView): Pair<String, String> = when (view.tone) {
    AppUpdateTone.GOOD -> "ACCELA $current" to tr("Up to date", "Atualizado")
    AppUpdateTone.QUIET -> "ACCELA $current" to view.title
    AppUpdateTone.BUSY -> if (view.release == null) "ACCELA $current" to view.title else view.title to view.body
    AppUpdateTone.NEW, AppUpdateTone.PROBLEM -> view.title to view.body
}

@Composable
private fun DiscordRow(onOpen: () -> Unit) {
    val palette = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(palette.secondaryContainer)
            .expressiveClickable(pressedScale = PressDefaults.Row, onClickLabel = tr("Open the ACCELA Discord", "Abrir o Discord do ACCELA"), onClick = onOpen)
            .padding(start = 20.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(painterResource(R.drawable.ic_discord), contentDescription = null, tint = palette.onSecondaryContainer, modifier = Modifier.size(24.dp))
        Text("Discord", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = palette.onSecondaryContainer, maxLines = 1)
    }
}

@Composable
private fun VersionRow(env: SettingsEnv, selected: Boolean) {
    val palette = MaterialTheme.colorScheme
    val update = env.state.appUpdate
    val view = appUpdateView(update, gameJobRunning = env.state.hasActive)
    val fresh = view.tone == AppUpdateTone.NEW
    val container by animateColorAsState(if (fresh) palette.primaryContainer else if (selected) palette.secondaryContainer else palette.surfaceContainer, tween(320), label = "version-color")
    val content = if (fresh) palette.onPrimaryContainer else palette.onSurface
    val action = view.action
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(container)
            .expressiveSelectable(selected = selected, pressedScale = PressDefaults.Row, onClick = { env.onOpenSection(SettingsSectionId.UPDATES) })
            .padding(start = 20.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "ACCELA " + (update.latest?.versionName?.takeIf { update.available } ?: env.state.versionName),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = content,
            maxLines = 1,
        )
        Text(
            text = versionWord(view, update.available),
            style = MaterialTheme.typography.bodyMedium,
            color = content.copy(alpha = 0.74f),
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            if (action == null) {
                LoadingIndicator(modifier = Modifier.size(32.dp), color = palette.primary)
            } else {
                AccelaSmallIconButton(
                    icon = action.icon() ?: Icons.Rounded.Update,
                    contentDescription = action.label(),
                    onClick = { action.run(env.controller.appUpdate) },
                    enabled = view.actionEnabled,
                    tint = if (fresh) palette.onPrimary else palette.onSecondaryContainer,
                    container = if (fresh) palette.primary else palette.secondaryContainer,
                    size = 40.dp,
                    iconSize = 20.dp,
                )
            }
        }
    }
}

private fun versionWord(view: AppUpdateView, available: Boolean): String = when (view.tone) {
    AppUpdateTone.GOOD -> tr("Up to date", "Atualizado")
    AppUpdateTone.QUIET -> tr("Check now", "Verificar")
    AppUpdateTone.BUSY -> view.progress?.let { "${(it * 100).toInt()}%" } ?: tr("One moment", "Um momento")
    AppUpdateTone.NEW -> if (view.action == AppUpdateAction.INSTALL) tr("Install it", "Instalar") else tr("New version", "Versão nova")
    AppUpdateTone.PROBLEM -> if (available) tr("Didn't work", "Não deu certo") else tr("Try again", "Tente de novo")
}
