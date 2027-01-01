@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.tachibanalabs.accela.ui.update

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tachibanalabs.accela.BuildConfig
import com.tachibanalabs.accela.data.update.AppUpdateConfig
import com.tachibanalabs.accela.ui.components.AccelaButton
import com.tachibanalabs.accela.ui.components.AccelaButtonStyle
import com.tachibanalabs.accela.ui.components.AccelaProgressBar
import com.tachibanalabs.accela.ui.components.ContainerTransform
import com.tachibanalabs.accela.ui.components.DockDimens
import com.tachibanalabs.accela.ui.components.LainGif
import com.tachibanalabs.accela.ui.components.LainGifs
import com.tachibanalabs.accela.ui.components.accelaTopInset
import com.tachibanalabs.accela.ui.components.heroGlow
import com.tachibanalabs.accela.ui.components.isSingleScreen
import com.tachibanalabs.accela.ui.components.openLink
import com.tachibanalabs.accela.ui.i18n.AppLanguage
import com.tachibanalabs.accela.ui.i18n.AppText
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.settings.AppUpdateAction
import com.tachibanalabs.accela.ui.settings.SettingsLayout
import com.tachibanalabs.accela.ui.settings.icon
import com.tachibanalabs.accela.ui.settings.label
import com.tachibanalabs.accela.ui.settings.run
import com.tachibanalabs.accela.ui.state.AppController
import com.tachibanalabs.accela.ui.state.AppUpdateMoment
import com.tachibanalabs.accela.ui.state.collectSlice
import com.tachibanalabs.accela.ui.theme.AccelaMotion
import com.tachibanalabs.accela.ui.theme.LocalAccelaColors
import com.tachibanalabs.accela.ui.theme.heroTitle
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion

/**
 * ACCELA talking about itself on the whole main screen: a new version to install, or what changed in
 * the one that was just installed. It grows out of the point [from] (the dock, or the row that opened
 * it) and shrinks back there.
 */
@Composable
internal fun UpdateMomentLayer(
    moment: AppUpdateMoment?,
    from: () -> TransformOrigin,
    controller: AppController,
    gifEnabled: Boolean,
    notify: (String) -> Unit,
    onCovered: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Read once per opening: [from] follows every touch, which must not recompose anything.
        val origin = remember(moment != null, constraints) {
            val point = Snapshot.withoutReadObservation(from)
            with(density) {
                MomentMotion.origin(
                    x = point.pivotFractionX,
                    y = point.pivotFractionY,
                    width = constraints.maxWidth.toFloat(),
                    height = constraints.maxHeight.toFloat(),
                    pillWidth = DockDimens.MaxWidth.toPx(),
                    pillHeight = DockDimens.BarHeight.toPx(),
                    margin = DockDimens.Margin.toPx(),
                )
            }
        }
        ContainerTransform(
            target = moment,
            originBounds = origin,
            modifier = modifier,
            // It starts with the dock's tone and turns into the page while it grows.
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            originCorner = DockDimens.BarHeight / 2,
            onCovered = onCovered,
        ) { shown -> UpdateMomentPage(shown, controller, gifEnabled, notify) }
    }
}

/** Collects the updater's state on its own: download progress redraws this page and nothing else. */
@Composable
private fun UpdateMomentPage(moment: AppUpdateMoment, controller: AppController, gifEnabled: Boolean, notify: (String) -> Unit) {
    val context = LocalContext.current
    val updater = controller.appUpdate
    val ui by controller.state.collectSlice { it.appUpdate }
    val portuguese = AppText.language == AppLanguage.PT_BR
    val open: (String) -> Unit = { url ->
        if (!context.openLink(url)) notify(tr("No app can open this link", "Nenhum app consegue abrir este link"))
    }
    when (moment) {
        AppUpdateMoment.WHATS_NEW -> {
            val hero = whatsNewHero(BuildConfig.VERSION_NAME)
            MomentPage(
                title = "${hero.headline} ${hero.version}",
                hero = hero,
                gifEnabled = gifEnabled,
                notes = { NotesStory(ui.ownNotes?.text(portuguese).orEmpty(), open, Modifier.fillMaxWidth()) },
                panel = {
                    AccelaButton(
                        text = tr("Continue", "Continuar"),
                        onClick = updater::close,
                        modifier = Modifier.fillMaxWidth(),
                        height = 56.dp,
                    )
                },
            )
        }

        AppUpdateMoment.UPDATE -> {
            val gameJobRunning by controller.state.collectSlice { it.hasActive }
            // While it closes because the release was taken back, the last answer stays on screen.
            val last = remember { arrayOfNulls<UpdateMomentView>(1) }
            val view = updateMomentView(ui, BuildConfig.VERSION_NAME, gameJobRunning)?.also { last[0] = it } ?: last[0] ?: return
            val release = view.flow.release ?: return
            MomentPage(
                title = tr("ACCELA update", "Atualização do ACCELA"),
                hero = view.hero,
                gifEnabled = gifEnabled,
                notes = {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        NotesStory(release.notes(portuguese).ifEmpty { noNotes() }, open, Modifier.fillMaxWidth())
                        if (!view.githubOnly) {
                            AccelaButton(
                                text = tr("View on GitHub", "Ver no GitHub"),
                                onClick = { open(AppUpdateConfig.releaseUrl(release.tag)) },
                                icon = Icons.AutoMirrored.Rounded.OpenInNew,
                                style = AccelaButtonStyle.GHOST,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                },
                panel = {
                    UpdatePanel(
                        view = view,
                        onAction = { it.run(updater) },
                        onGitHub = { open(AppUpdateConfig.releaseUrl(release.tag)) },
                        onClose = updater::close,
                    )
                },
            )
        }
    }
}

/**
 * The composition both moments share. Portrait: art, version and notes in one scroll over a fixed
 * panel. Wide (landscape phone, Thor main): art, version and panel on the left, notes on the right.
 */
@Composable
private fun MomentPage(
    title: String,
    hero: MomentHero,
    gifEnabled: Boolean,
    notes: @Composable () -> Unit,
    panel: @Composable () -> Unit,
) {
    val reduced = rememberReducedMotion()
    val scheme = MaterialTheme.colorScheme
    val enter = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = 150f)) }
    val rise = Modifier.graphicsLayer {
        translationY = (1f - enter.value) * 56.dp.toPx()
        alpha = enter.value.coerceIn(0f, 1f)
    }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background)
            .semantics { paneTitle = title },
    ) {
        val wide = SettingsLayout.twoPane(maxWidth.value, maxHeight.value)
        val insets = Modifier
            .fillMaxSize()
            .heroGlow(LocalAccelaColors.current.glowRose, alpha = 0.26f, center = if (wide) Offset(0.22f, 0.36f) else Offset(0.5f, 0.16f), radiusFactor = if (wide) 0.5f else 0.62f)
            .accelaTopInset()
            .navigationBarsPadding()
            .then(if (isSingleScreen()) Modifier.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)) else Modifier)
        if (wide) {
            Row(insets.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                Column(
                    modifier = Modifier.weight(0.9f).fillMaxHeight().padding(vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // The art takes whatever the text and the panel leave.
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        val compact = maxHeight < 340.dp
                        val text = (if (compact) 140.dp else 172.dp) * LocalDensity.current.fontScale
                        val art = (maxHeight - text).coerceIn(0.dp, 280.dp)
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            Hero(hero, art = art, compact = compact, gifEnabled = gifEnabled, enter = { enter.value })
                        }
                    }
                    Box(Modifier.widthIn(max = 520.dp)) { panel() }
                }
                Column(
                    modifier = Modifier.weight(1.1f).fillMaxHeight().verticalScroll(rememberScrollState()).then(rise).padding(vertical = 24.dp),
                ) { notes() }
            }
        } else {
            val art = (maxHeight * 0.28f).coerceAtMost(248.dp)
            Column(insets, horizontalAlignment = Alignment.CenterHorizontally) {
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(Modifier.height(20.dp))
                    Hero(hero, art = art, compact = false, gifEnabled = gifEnabled, enter = { enter.value })
                    Spacer(Modifier.height(32.dp))
                    Box(Modifier.widthIn(max = 640.dp).then(rise)) { notes() }
                    Spacer(Modifier.height(24.dp))
                }
                Box(Modifier.widthIn(max = 640.dp).padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 12.dp)) { panel() }
            }
        }
    }
}

/** Lain in a cookie that changes with every step, over the version. */
@Composable
private fun Hero(hero: MomentHero, art: Dp, compact: Boolean, gifEnabled: Boolean, enter: () -> Float) {
    val reduced = rememberReducedMotion()
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        // Too short for a portrait: the version alone is better than a stamp.
        if (art >= 72.dp) {
            AnimatedContent(
                targetState = hero.art,
                transitionSpec = {
                    if (reduced) {
                        fadeIn(tween(90)) togetherWith fadeOut(tween(60))
                    } else {
                        (scaleIn(spring(dampingRatio = 0.62f, stiffness = 300f), initialScale = 0.6f) + fadeIn(tween(160))) togetherWith
                            (scaleOut(tween(160), targetScale = 0.8f) + fadeOut(tween(140)))
                    }
                },
                label = "moment-art",
                modifier = Modifier.graphicsLayer {
                    val p = enter()
                    val s = 0.72f + 0.28f * p
                    scaleX = s
                    scaleY = s
                    rotationZ = -18f * (1f - p)
                },
            ) { gif ->
                Box(
                    modifier = Modifier.size(art).clip(artShape(gif)).background(scheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    LainGif(gifRes = gif, animated = gifEnabled, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
            }
            Spacer(Modifier.height(if (compact) 8.dp else 16.dp))
        }
        AnimatedContent(
            targetState = hero.headline to hero.problem,
            transitionSpec = {
                if (reduced) {
                    fadeIn(tween(90)) togetherWith fadeOut(tween(60)) using SizeTransform { _, _ -> snap() }
                } else {
                    (fadeIn(tween(220, delayMillis = 60)) + slideInVertically(AccelaMotion.morph()) { it / 2 }) togetherWith
                        (fadeOut(tween(110)) + slideOutVertically(tween(160)) { -it / 2 }) using
                        SizeTransform(clip = false) { _, _ -> AccelaMotion.morph() }
                }
            },
            contentAlignment = Alignment.Center,
            label = "moment-headline",
        ) { (headline, problem) ->
            Text(
                headline,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = if (problem) LocalAccelaColors.current.warning else scheme.primary,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics {
                    heading()
                    liveRegion = LiveRegionMode.Polite
                },
            )
        }
        val size = MomentMotion.versionSize(hero.version, compact)
        Text(
            hero.version,
            style = MaterialTheme.typography.heroTitle.copy(fontSize = size.sp, lineHeight = (size * 1.08f).sp, fontWeight = FontWeight.Black, letterSpacing = (-size * 0.04f).sp),
            color = scheme.onBackground,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.graphicsLayer {
                val p = enter()
                translationY = (1f - p) * 28.dp.toPx()
                alpha = p.coerceIn(0f, 1f)
            },
        )
        Text(
            hero.facts,
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun artShape(gif: Int) = when (gif) {
    LainGifs.LAIN3 -> MaterialShapes.Cookie9Sided
    LainGifs.LAIN5 -> MaterialShapes.Sunny
    LainGifs.LAIN6 -> MaterialShapes.Cookie6Sided
    else -> MaterialShapes.Cookie12Sided
}.toShape()

/** What can be done now. It grows, tints and swaps its buttons with each step of the update. */
@Composable
private fun UpdatePanel(view: UpdateMomentView, onAction: (AppUpdateAction) -> Unit, onGitHub: () -> Unit, onClose: () -> Unit) {
    val reduced = rememberReducedMotion()
    val scheme = MaterialTheme.colorScheme
    val container by animateColorAsState(
        if (view.hero.problem) LocalAccelaColors.current.warningContainer else scheme.surfaceContainerHigh,
        if (reduced) snap() else tween(320),
        label = "panel-container",
    )
    Surface(shape = RoundedCornerShape(32.dp), color = container, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.animateContentSize(if (reduced) snap() else AccelaMotion.morph()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            view.status?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (view.hero.problem) LocalAccelaColors.current.onWarningContainer else scheme.onSurface,
                    modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 6.dp),
                )
            }
            AnimatedVisibility(
                visible = view.flow.showProgress,
                enter = expandVertically(AccelaMotion.morph()) + fadeIn(),
                exit = shrinkVertically(AccelaMotion.morph()) + fadeOut(),
            ) {
                AccelaProgressBar(progress = view.flow.progress, modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp))
            }
            val action = view.flow.action
            val alone = action == null && !view.githubOnly
            // Android's installer is asking: nothing to press here.
            if (!alone || view.closeLabel != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                view.closeLabel?.let { label ->
                    AccelaButton(
                        text = label,
                        onClick = onClose,
                        style = if (alone) AccelaButtonStyle.TONAL else AccelaButtonStyle.GHOST,
                        modifier = if (alone) Modifier.weight(1f) else Modifier,
                        height = 56.dp,
                    )
                }
                if (view.githubOnly) {
                    AccelaButton(
                        text = tr("Get it on GitHub", "Baixar pelo GitHub"),
                        onClick = onGitHub,
                        icon = Icons.AutoMirrored.Rounded.OpenInNew,
                        modifier = Modifier.weight(1f),
                        height = 56.dp,
                    )
                } else if (action != null) {
                    AccelaButton(
                        text = action.label(),
                        onClick = { onAction(action) },
                        icon = action.icon(),
                        style = if (action == AppUpdateAction.CANCEL) AccelaButtonStyle.TONAL else AccelaButtonStyle.PRIMARY,
                        enabled = view.flow.actionEnabled,
                        modifier = Modifier.weight(1f),
                        height = 56.dp,
                    )
                }
            }
        }
    }
}
