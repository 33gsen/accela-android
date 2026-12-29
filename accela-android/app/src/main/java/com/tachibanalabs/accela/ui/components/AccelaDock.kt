@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.tachibanalabs.accela.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.RemoveRedEye
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.RemoveRedEye
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.theme.AccelaHaptic
import com.tachibanalabs.accela.ui.theme.AccelaMotion
import com.tachibanalabs.accela.ui.theme.LocalAccelaHaptics
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlin.math.roundToInt

/** Top-level destinations of the ACCELA shell (the same four live in the dock, in pager order). */
enum class AppDestination(
    val route: String,
    val overline: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
) {
    HOME("home", "HOME", Icons.Outlined.Home, Icons.Rounded.Home),
    HUBCAP("hubcap", "SEARCH", Icons.Outlined.Search, Icons.Rounded.Search),
    LIBRARY("library", "LIBRARY", Icons.Outlined.LibraryBooks, Icons.Rounded.LibraryBooks),
    SETTINGS("settings", "SETTINGS", Icons.Outlined.WbSunny, Icons.Rounded.WbSunny),
    ;

    val label: String
        get() = when (this) {
            HOME -> tr("Home", "Início")
            HUBCAP -> tr("Search", "Buscar")
            LIBRARY -> tr("Library", "Biblioteca")
            SETTINGS -> tr("Settings", "Ajustes")
        }

    companion object {
        fun fromRoute(route: String?): AppDestination? = entries.firstOrNull { it.route == route }
    }
}

/** Dock geometry shared with the shell (content insets) — keep in one place. */
object DockDimens {
    val BarHeight: Dp = 72.dp
    val RailWidth: Dp = 84.dp
    val Margin: Dp = 12.dp
    val ItemInset: Dp = 6.dp
    val CompanionSize: Dp = 64.dp
    val MaxWidth: Dp = 520.dp
}

/**
 * The ACCELA dock — a floating, frosted, translucent Material 3 Expressive capsule.
 *
 *  - **Glass**: Haze live blur of whatever scrolls behind it (Android 12+) under an M3 tonal tint
 *    and a light rim; Android ≤ 11 or "Reduce dynamic blur" → translucent tonal surface.
 *  - **Indicator**: a primary-container pill that is positioned from the continuous tab
 *    [position] (pager page + offset), so it rides the swipe in real time and stretches/squashes
 *    while travelling between tabs (springy, elastic).
 *  - **Scrub**: drag a finger along the dock — the indicator (and the pager behind it) follows,
 *    each tab boundary gives a soft tick; release settles on the nearest tab.
 *    Nothing here recomposes while it moves: pill, icons and labels read [position] as they draw.
 *  - **Tap**: select with a Select haptic; tapping the active tab fires [onReselect] (scroll to top).
 *    Five taps on an already-active Home = "Let's all love Lain".
 *  - **Thor**: optional Companion eye as a sibling glass button; Home carries the queue badge.
 */
@Composable
fun AccelaDock(
    current: () -> AppDestination,
    position: () -> Float,
    onSelect: (AppDestination) -> Unit,
    onReselect: (AppDestination) -> Unit,
    onScrubStart: () -> Unit,
    onScrub: (Float) -> Unit,
    onScrubEnd: (Int) -> Unit,
    queueCount: Int,
    hazeState: HazeState?,
    surfaceMode: DockSurfaceMode,
    modifier: Modifier = Modifier,
    vertical: Boolean = false,
    /** On every button: where a controller goes from here (see [TabFocus.dock]). */
    itemFocus: Modifier = Modifier,
    showCompanion: Boolean = false,
    companionActive: Boolean = false,
    onCompanionClick: (() -> Unit)? = null,
    onLainSecret: (() -> Unit)? = null,
) {
    val entries = AppDestination.entries
    val count = entries.size
    val haptics = LocalAccelaHaptics.current
    val reduced = rememberReducedMotion()
    val density = LocalDensity.current
    val shape: Shape = if (vertical) RoundedCornerShape(36.dp) else CircleShape

    // Scrub (drag along the dock) state — local, so the indicator follows the finger instantly.
    var scrubbing by remember { mutableStateOf(false) }
    var scrubPos by remember { mutableFloatStateOf(0f) }
    var lengthPx by remember { mutableFloatStateOf(0f) }
    var homeTaps by remember { mutableIntStateOf(0) }
    val latestPosition by rememberUpdatedState(position)
    val indicatorPosition: () -> Float = { if (scrubbing) scrubPos else latestPosition() }

    val dragModifier = Modifier.pointerInput(count, vertical) {
        val onStart: (androidx.compose.ui.geometry.Offset) -> Unit = { offset ->
            scrubbing = true
            scrubPos = DockMath.positionAt(if (vertical) offset.y else offset.x, lengthPx, count)
            haptics.perform(AccelaHaptic.DragStart)
            onScrubStart()
            onScrub(scrubPos)
        }
        val onMove: (Float) -> Unit = { along ->
            val next = DockMath.positionAt(along, lengthPx, count)
            if (DockMath.crossedTab(scrubPos, next, count)) haptics.perform(AccelaHaptic.DragTick)
            scrubPos = next
            onScrub(next)
        }
        val onEnd: () -> Unit = {
            val target = DockMath.nearest(scrubPos, count)
            scrubbing = false
            haptics.perform(AccelaHaptic.Select)
            onScrubEnd(target)
        }
        if (vertical) {
            detectVerticalDragGestures(
                onDragStart = onStart,
                onDragEnd = onEnd,
                onDragCancel = onEnd,
                onVerticalDrag = { change, _ ->
                    change.consume()
                    onMove(change.position.y)
                },
            )
        } else {
            detectHorizontalDragGestures(
                onDragStart = onStart,
                onDragEnd = onEnd,
                onDragCancel = onEnd,
                onHorizontalDrag = { change, _ ->
                    change.consume()
                    onMove(change.position.x)
                },
            )
        }
    }

    // The dock can leave under the finger (keyboard, a new screen): that drag ends here, or the shell
    // would wait for it forever.
    val latestScrubEnd by rememberUpdatedState(onScrubEnd)
    DisposableEffect(Unit) {
        onDispose { if (scrubbing) latestScrubEnd(DockMath.nearest(scrubPos, count)) }
    }

    val onItemClick: (AppDestination) -> Unit = { dest ->
        if (dest == current()) {
            if (dest == AppDestination.HOME) {
                homeTaps++
                if (homeTaps >= 5) {
                    homeTaps = 0
                    haptics.perform(AccelaHaptic.Confirm)
                    onLainSecret?.invoke()
                }
            }
            haptics.perform(AccelaHaptic.Tap)
            onReselect(dest)
        } else {
            homeTaps = 0
            haptics.perform(AccelaHaptic.Select)
            onSelect(dest)
        }
    }

    val bar: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .then(if (vertical) Modifier.width(DockDimens.RailWidth).fillMaxHeight() else Modifier.height(DockDimens.BarHeight).fillMaxWidth())
                .dockGlass(hazeState, surfaceMode, shape)
                .padding(DockDimens.ItemInset)
                .onSizeChanged { lengthPx = if (vertical) it.height.toFloat() else it.width.toFloat() }
                .then(dragModifier),
        ) {
            // Travelling pill (drawn behind the items; position/stretch read at layout/draw time only).
            val slotPx = if (count > 0) lengthPx / count else 0f
            val slotDp = with(density) { slotPx.toDp() }
            if (slotPx > 0f) {
                Box(
                    modifier = Modifier
                        .then(
                            if (vertical) {
                                Modifier.fillMaxWidth().height(slotDp)
                            } else {
                                Modifier.fillMaxHeight().width(slotDp)
                            },
                        )
                        .offset {
                            val p = indicatorPosition()
                            val along = (p * slotPx).roundToInt()
                            if (vertical) IntOffset(0, along) else IntOffset(along, 0)
                        }
                        .graphicsLayer {
                            val p = indicatorPosition()
                            val stretch = if (reduced) 1f else DockMath.stretch(p)
                            val squash = if (reduced) 1f else DockMath.squash(p)
                            if (vertical) {
                                scaleY = stretch
                                scaleX = squash
                            } else {
                                scaleX = stretch
                                scaleY = squash
                            }
                        }
                        .padding(2.dp)
                        .clip(if (vertical) RoundedCornerShape(28.dp) else CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                )
            }
            if (vertical) {
                Column(Modifier.fillMaxSize()) {
                    entries.forEach { dest ->
                        DockItem(
                            destination = dest,
                            index = dest.ordinal,
                            position = indicatorPosition,
                            selected = { dest == current() },
                            badge = if (dest == AppDestination.HOME && queueCount > 0) queueCount else null,
                            onClick = { onItemClick(dest) },
                            modifier = Modifier.fillMaxWidth().weight(1f).then(itemFocus),
                        )
                    }
                }
            } else {
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    entries.forEach { dest ->
                        DockItem(
                            destination = dest,
                            index = dest.ordinal,
                            position = indicatorPosition,
                            selected = { dest == current() },
                            badge = if (dest == AppDestination.HOME && queueCount > 0) queueCount else null,
                            onClick = { onItemClick(dest) },
                            modifier = Modifier.fillMaxHeight().weight(1f).then(itemFocus),
                        )
                    }
                }
            }
        }
    }

    if (vertical) {
        Column(
            modifier = modifier,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.weight(1f)) { bar() }
            if (showCompanion && onCompanionClick != null) {
                CompanionGlassButton(companionActive, hazeState, surfaceMode, onCompanionClick, itemFocus)
            }
        }
    } else {
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.weight(1f)) { bar() }
            if (showCompanion && onCompanionClick != null) {
                CompanionGlassButton(companionActive, hazeState, surfaceMode, onCompanionClick, itemFocus)
            }
        }
    }
}

/**
 * One tab. Its idle and selected looks are both here and cross-fade with the pill's distance, so an
 * item lights up exactly as the pill (finger, swipe or tap) reaches it.
 */
@Composable
private fun DockItem(
    destination: AppDestination,
    index: Int,
    position: () -> Float,
    selected: () -> Boolean,
    badge: Int?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = MaterialTheme.colorScheme
    val reduced = rememberReducedMotion()
    val lit: () -> Float = { DockMath.lit(index, position()) }
    val latestSelected by rememberUpdatedState(selected)
    // The little jump of the icon when its tab is reached.
    val pop = remember { Animatable(1f) }
    LaunchedEffect(reduced) {
        if (reduced) return@LaunchedEffect
        snapshotFlow { latestSelected() }.drop(1).collectLatest { reached ->
            if (reached) pop.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 600f, visibilityThreshold = 0.001f), initialVelocity = 3.4f) else pop.snapTo(1f)
        }
    }
    Column(
        modifier = modifier
            .clip(CircleShape)
            .expressiveClickable(role = Role.Tab, haptic = null, pressedScale = 0.9f, onClick = onClick)
            .clearAndSetSemantics {
                this.selected = latestSelected()
                contentDescription = destination.label
                if (badge != null) stateDescription = tr("$badge in the queue", "$badge na fila")
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        BadgedBox(
            badge = {
                if (badge != null) {
                    Badge(containerColor = palette.primary, contentColor = palette.onPrimary) {
                        Text(badge.coerceAtMost(99).toString())
                    }
                }
            },
        ) {
            Box(
                Modifier.graphicsLayer {
                    val s = (if (reduced) 1f else 1f + 0.08f * lit()) * pop.value
                    scaleX = s
                    scaleY = s
                },
            ) {
                Icon(destination.icon, contentDescription = null, tint = palette.onSurfaceVariant, modifier = Modifier.size(24.dp).graphicsLayer { alpha = 1f - lit() })
                Icon(destination.selectedIcon, contentDescription = null, tint = palette.onPrimaryContainer, modifier = Modifier.size(24.dp).graphicsLayer { alpha = lit() })
            }
        }
        Spacer(Modifier.height(3.dp))
        val label = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, letterSpacing = 0.1.sp)
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = destination.label,
                style = label.copy(fontWeight = FontWeight.Medium),
                color = palette.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.graphicsLayer { alpha = 1f - lit() },
            )
            Text(
                text = destination.label,
                style = label.copy(fontWeight = FontWeight.Bold),
                color = palette.onPrimaryContainer,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.graphicsLayer { alpha = lit() },
            )
        }
    }
}

/** Thor only: the Companion (second screen) eye as a sibling glass circle. */
@Composable
private fun CompanionGlassButton(
    active: Boolean,
    hazeState: HazeState?,
    surfaceMode: DockSurfaceMode,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val haptics = LocalAccelaHaptics.current
    val container by animateColorAsState(
        targetValue = if (active) palette.primaryContainer else Color.Transparent,
        animationSpec = AccelaMotion.fastSpatial(),
        label = "eye-container",
    )
    Box(
        modifier = modifier
            .size(DockDimens.CompanionSize)
            .pressScale(source, PressDefaults.Icon)
            .dockGlass(hazeState, surfaceMode, CircleShape)
            .background(container)
            .clickable(interactionSource = source, indication = LocalIndication.current, role = Role.Button) {
                haptics.perform(com.tachibanalabs.accela.ui.theme.AccelaHapticMapping.toggle(!active))
                onClick()
            }
            .semantics {
                contentDescription = if (active) {
                    tr("Close ACCELA Companion", "Fechar Companion ACCELA")
                } else {
                    tr("Open ACCELA Companion", "Abrir Companion ACCELA")
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (active) Icons.Rounded.RemoveRedEye else Icons.Outlined.RemoveRedEye,
            contentDescription = null,
            tint = if (active) palette.onPrimaryContainer else palette.primary,
            modifier = Modifier.size(26.dp),
        )
    }
}

/**
 * Frosted glass surface: Haze live blur + M3 tonal tint + light rim (FrostedBlur), or a translucent
 * tonal surface (TonalScrim) on Android ≤ 11 / "Reduce dynamic blur".
 */
@Composable
fun Modifier.dockGlass(hazeState: HazeState?, mode: DockSurfaceMode, shape: Shape): Modifier {
    val palette = MaterialTheme.colorScheme
    val tint = palette.surfaceContainer
    val style = remember(tint, palette.surface) {
        HazeBlurStyle {
            blurRadius(22.dp)
            noiseFactor(0.05f)
            backgroundColor(palette.surface)
            colorEffects(listOf(HazeColorEffect.tint(tint.copy(alpha = 0.58f))))
            fallbackColorEffect(HazeColorEffect.tint(tint.copy(alpha = 0.92f)))
        }
    }
    val rim = remember(palette.onSurface) {
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.18f), Color.White.copy(alpha = 0.04f)))
    }
    val surface = if (mode == DockSurfaceMode.FrostedBlur && hazeState != null) {
        // Performance profile: cheaper blur sampling — important on the Thor and mid-range phones.
        this.clip(shape).hazeBlur(
            input = HazeInput.Backdrop(hazeState),
            style = style,
            performanceMode = HazePerformanceMode.Performance,
        )
    } else {
        this.clip(shape).background(tint.copy(alpha = 0.94f))
    }
    return surface.border(1.dp, rim, shape)
}
