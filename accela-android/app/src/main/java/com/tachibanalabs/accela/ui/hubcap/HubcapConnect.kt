@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.tachibanalabs.accela.ui.hubcap

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tachibanalabs.accela.ui.components.AccelaButton
import com.tachibanalabs.accela.ui.components.AccelaButtonStyle
import com.tachibanalabs.accela.ui.components.AccelaLoadingLine
import com.tachibanalabs.accela.ui.components.AccelaSecretField
import com.tachibanalabs.accela.ui.components.AccelaSmallIconButton
import com.tachibanalabs.accela.ui.components.LainGif
import com.tachibanalabs.accela.ui.components.LainGifs
import com.tachibanalabs.accela.ui.components.ScrollCenteredColumn
import com.tachibanalabs.accela.ui.components.accelaTopInset
import com.tachibanalabs.accela.ui.components.besideRail
import com.tachibanalabs.accela.ui.components.dockPadding
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.theme.AccelaMotion
import com.tachibanalabs.accela.ui.theme.LocalAccelaColors
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion

/**
 * The Search tab while there is no working Hubcap key. One composition with two states that morph
 * into each other: [ConnectStep.INTRO] says what Hubcap is and how to get a key, [ConnectStep.KEY]
 * takes it. The three slots stay put (story, main button, two side doors), so opening the site and
 * coming back lands on the same screen, now asking for the key. A local .zip is always one tap away.
 */
@Composable
internal fun HubcapConnect(
    step: ConnectStep,
    onStep: (ConnectStep) -> Unit,
    keyInput: String,
    onKeyChange: (String) -> Unit,
    keyVisible: Boolean,
    onToggleKeyVisible: () -> Unit,
    testing: Boolean,
    error: String?,
    gifAnimated: Boolean,
    onOpenSite: () -> Unit,
    onPaste: () -> Unit,
    onSaveAndTest: () -> Unit,
    onPickZip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduced = rememberReducedMotion()
    val glow = LocalAccelaColors.current.glowRose
    val typing = WindowInsets.isImeVisible

    val story: @Composable () -> Unit = { ConnectStory(step, reduced, onBack = { onStep(ConnectStep.INTRO) }) }
    val middle: @Composable () -> Unit = {
        AnimatedContent(targetState = step, transitionSpec = { connectSwap(reduced) }, label = "connect-middle", modifier = Modifier.fillMaxWidth()) { shown ->
            when (shown) {
                ConnectStep.INTRO -> ConnectSteps()
                ConnectStep.KEY -> KeyEntry(keyInput, onKeyChange, keyVisible, onToggleKeyVisible, testing, error, reduced, onSaveAndTest)
            }
        }
    }
    val actions: @Composable () -> Unit = {
        ConnectActions(step, keyInput, testing, reduced, onStep, onOpenSite, onPaste, onSaveAndTest, onPickZip)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            // Same ambient light as the search this screen turns into.
            .drawBehind {
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(glow.copy(alpha = 0.12f), Color.Transparent),
                        center = Offset(size.width * 0.5f, 0f),
                        radius = size.maxDimension * 0.7f,
                    ),
                )
            },
    ) {
        val landscape = maxWidth > maxHeight
        // Portrait: Lain takes what the text leaves (short phones keep the buttons in reach) and
        // steps aside for the keyboard.
        val heroTarget: Dp = when {
            landscape -> (maxHeight * 0.4f).coerceIn(96.dp, 240.dp)
            typing -> 0.dp
            step == ConnectStep.INTRO -> (maxHeight - 670.dp).coerceIn(72.dp, 220.dp)
            else -> (maxHeight * 0.22f).coerceIn(96.dp, 200.dp)
        }
        val heroHeight by animateDpAsState(heroTarget, if (reduced) snap() else AccelaMotion.morph(), label = "connect-hero")
        val hero: @Composable () -> Unit = {
            LainGif(
                gifRes = LainGifs.LAIN5,
                animated = gifAnimated,
                // The spring can pass below zero for a frame.
                modifier = Modifier.fillMaxWidth().height(heroHeight.coerceAtLeast(0.dp)),
            )
        }
        val page = Modifier.fillMaxSize().accelaTopInset().besideRail().imePadding().dockPadding()

        if (landscape) {
            Row(
                modifier = page.padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ScrollCenteredColumn(modifier = Modifier.weight(0.95f).fillMaxHeight()) {
                    hero()
                    Spacer(Modifier.height(10.dp))
                    story()
                }
                ScrollCenteredColumn(modifier = Modifier.weight(1.05f).fillMaxHeight()) {
                    Spacer(Modifier.height(12.dp))
                    middle()
                    Spacer(Modifier.height(14.dp))
                    actions()
                    Spacer(Modifier.height(12.dp))
                }
            }
        } else {
            ScrollCenteredColumn(modifier = page.padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.fillMaxWidth().widthIn(max = 560.dp)) {
                    Spacer(Modifier.height(8.dp))
                    hero()
                    Spacer(Modifier.height(8.dp))
                    story()
                    Spacer(Modifier.height(16.dp))
                    middle()
                    Spacer(Modifier.height(14.dp))
                    actions()
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}

private fun connectSwap(reduced: Boolean): ContentTransform = if (reduced) {
    fadeIn(tween(90)) togetherWith fadeOut(tween(60))
} else {
    (fadeIn(tween(220, delayMillis = 60)) + slideInVertically(AccelaMotion.morph()) { it / 10 }) togetherWith
        (fadeOut(tween(120)) + slideOutVertically(tween(160)) { -it / 16 })
}

@Composable
private fun ConnectStory(step: ConnectStep, reduced: Boolean, onBack: () -> Unit) {
    val palette = MaterialTheme.colorScheme
    AnimatedContent(targetState = step, transitionSpec = { connectSwap(reduced) }, label = "connect-story", modifier = Modifier.fillMaxWidth()) { shown ->
        val key = shown == ConnectStep.KEY
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (key) {
                    AccelaSmallIconButton(
                        icon = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = tr("Back to what Hubcap is", "Voltar para o que é o Hubcap"),
                        onClick = onBack,
                        container = Color.Transparent,
                        tint = palette.onSurface,
                        size = 48.dp,
                        iconSize = 22.dp,
                    )
                }
                Text(
                    text = if (key) HubcapCopy.keyTitle() else HubcapCopy.introTitle(),
                    style = MaterialTheme.typography.headlineMedium.copy(fontSize = 27.sp, lineHeight = 33.sp, letterSpacing = (-0.4).sp),
                    color = palette.onSurface,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (key) HubcapCopy.keyBody() else HubcapCopy.introBody(),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSurfaceVariant,
            )
        }
    }
}

/** How to get a key: an M3E connected list, numbered because the order matters. */
@Composable
private fun ConnectSteps() {
    val palette = MaterialTheme.colorScheme
    val steps = HubcapCopy.steps()
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        steps.forEachIndexed { index, (title, line) ->
            val top = if (index == 0) 24.dp else 6.dp
            val bottom = if (index == steps.lastIndex) 24.dp else 6.dp
            Surface(
                shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom),
                color = palette.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.semantics(mergeDescendants = true) {}.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        Modifier.size(38.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(palette.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("${index + 1}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = palette.onPrimaryContainer)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = palette.onSurface)
                        Text(line, style = MaterialTheme.typography.bodySmall, color = palette.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun KeyEntry(
    keyInput: String,
    onKeyChange: (String) -> Unit,
    keyVisible: Boolean,
    onToggleKeyVisible: () -> Unit,
    testing: Boolean,
    error: String?,
    reduced: Boolean,
    onSaveAndTest: () -> Unit,
) {
    val palette = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth()) {
        AccelaSecretField(
            value = keyInput,
            onValueChange = onKeyChange,
            visible = keyVisible,
            onToggleVisible = onToggleKeyVisible,
            placeholder = HubcapCopy.keyPlaceholder(),
            enabled = !testing,
            keyboardActions = KeyboardActions(onDone = { onSaveAndTest() }),
        )
        AnimatedVisibility(
            visible = testing,
            enter = expandVertically(if (reduced) snap() else AccelaMotion.morph()) + fadeIn(),
            exit = shrinkVertically(if (reduced) snap() else AccelaMotion.morph()) + fadeOut(),
        ) {
            AccelaLoadingLine(Modifier.padding(top = 10.dp))
        }
        AnimatedVisibility(
            visible = error != null && !testing,
            enter = expandVertically(if (reduced) snap() else AccelaMotion.morph()) + fadeIn(),
            exit = shrinkVertically(if (reduced) snap() else AccelaMotion.morph()) + fadeOut(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(palette.errorContainer.copy(alpha = 0.45f))
                    .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Outlined.Warning, contentDescription = null, tint = palette.error, modifier = Modifier.size(18.dp))
                Text(error.orEmpty(), style = MaterialTheme.typography.bodySmall, color = palette.onSurface, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ConnectActions(
    step: ConnectStep,
    keyInput: String,
    testing: Boolean,
    reduced: Boolean,
    onStep: (ConnectStep) -> Unit,
    onOpenSite: () -> Unit,
    onPaste: () -> Unit,
    onSaveAndTest: () -> Unit,
    onPickZip: () -> Unit,
) {
    val tight = PaddingValues(horizontal = 10.dp)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AnimatedContent(
            targetState = HubcapConnectPolicy.action(step, keyInput),
            transitionSpec = { connectSwap(reduced) },
            label = "connect-action",
            modifier = Modifier.fillMaxWidth(),
        ) { action ->
            when (action) {
                ConnectAction.OPEN_SITE -> AccelaButton(
                    text = HubcapCopy.openSite(),
                    onClick = onOpenSite,
                    trailingIcon = Icons.AutoMirrored.Outlined.OpenInNew,
                    height = 56.dp,
                    modifier = Modifier.fillMaxWidth(),
                )
                ConnectAction.PASTE -> AccelaButton(
                    text = HubcapCopy.pasteKey(),
                    onClick = onPaste,
                    icon = Icons.Outlined.ContentPaste,
                    height = 56.dp,
                    modifier = Modifier.fillMaxWidth(),
                )
                ConnectAction.TEST -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AccelaButton(
                        text = if (testing) HubcapCopy.testing() else HubcapCopy.saveAndTest(),
                        onClick = onSaveAndTest,
                        icon = if (testing) null else Icons.Outlined.Key,
                        enabled = !testing,
                        height = 56.dp,
                        contentPadding = tight,
                        modifier = Modifier.weight(1.5f),
                    )
                    AccelaButton(
                        text = HubcapCopy.paste(),
                        onClick = onPaste,
                        style = AccelaButtonStyle.TONAL,
                        enabled = !testing,
                        height = 56.dp,
                        contentPadding = tight,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AnimatedContent(
                targetState = step,
                transitionSpec = { connectSwap(reduced) },
                label = "connect-side",
                modifier = Modifier.weight(1f),
            ) { shown ->
                if (shown == ConnectStep.INTRO) {
                    AccelaButton(
                        text = HubcapCopy.haveKey(),
                        onClick = { onStep(ConnectStep.KEY) },
                        style = AccelaButtonStyle.TONAL,
                        height = 52.dp,
                        contentPadding = tight,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    AccelaButton(
                        text = HubcapCopy.openHubcap(),
                        onClick = onOpenSite,
                        style = AccelaButtonStyle.TONAL,
                        trailingIcon = Icons.AutoMirrored.Outlined.OpenInNew,
                        height = 52.dp,
                        contentPadding = tight,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            AccelaButton(
                text = HubcapCopy.chooseZip(),
                onClick = onPickZip,
                style = AccelaButtonStyle.TONAL,
                icon = Icons.Outlined.FolderOpen,
                height = 52.dp,
                contentPadding = tight,
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            text = HubcapCopy.zipNote(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
