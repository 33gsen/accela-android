@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.tachibanalabs.accela.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tachibanalabs.accela.ui.theme.AccelaHaptic
import com.tachibanalabs.accela.ui.theme.LocalAccelaColors
import com.tachibanalabs.accela.ui.theme.LocalAccelaHaptics
import com.tachibanalabs.accela.ui.theme.StatusTone
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion

// =============================================================================================
// ACCELA × Material 3 Expressive foundations.
//
// The legacy pixel/terminal chrome (Trixie overlines with `+ //`, scanlines, Bayer dither, pixel
// corner ticks, crosshair marks, hairline "window frames", dither placeholders) is retired.
// What remains is pure M3E: tonal containers, expressive shapes, wavy progress, and ACCELA's
// own lighting (radial rose glow) which is art direction, not chrome.
// =============================================================================================

// ---------------------------------------------------------------------------------------------
// Tone helpers
// ---------------------------------------------------------------------------------------------

@Composable
fun StatusTone.toneColor(): Color = color(MaterialTheme.colorScheme, LocalAccelaColors.current)

@Composable
fun StatusTone.toneContainer(): Color = container(MaterialTheme.colorScheme, LocalAccelaColors.current)

@Composable
fun StatusTone.toneOnContainer(): Color = onContainer(MaterialTheme.colorScheme, LocalAccelaColors.current)

// ---------------------------------------------------------------------------------------------
// Dots, pills, badges (tonal M3E containers, no hairlines)
// ---------------------------------------------------------------------------------------------

/** Filled status dot with optional pulse (processing). Respects reduced motion. */
@Composable
fun AccelaDot(
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 9.dp,
    pulsing: Boolean = false,
) {
    val reduced = rememberReducedMotion()
    if (pulsing && !reduced && surfaceVisible()) {
        val t = rememberInfiniteTransition(label = "dot-pulse")
        val a = t.animateFloat(
            initialValue = 0.45f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
            label = "dot-alpha",
        )
        Box(
            modifier = modifier
                .size(size)
                .drawBehind { drawCircle(color.copy(alpha = a.value)) },
        )
    } else {
        Box(modifier = modifier.size(size).clip(CircleShape).background(color))
    }
}

/** Small tonal pill with text (M3E label container). [borderColor] is accepted for source compatibility and ignored. */
@Composable
fun AccelaPill(
    text: String,
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.primaryContainer,
    content: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    @Suppress("UNUSED_PARAMETER") borderColor: Color? = null,
    textStyle: TextStyle = MaterialTheme.typography.labelMedium,
    leading: (@Composable () -> Unit)? = null,
    maxLines: Int = 1,
) {
    Surface(modifier = modifier, shape = CircleShape, color = container, contentColor = content) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (leading != null) leading()
            Text(
                text = text,
                style = textStyle.copy(fontFamily = MaterialTheme.typography.labelMedium.fontFamily),
                color = content,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Semantic badge (`Goldberg`, `Steamless`, `Ready`, `Pending`…): M3E tonal pill, optional icon.
 */
@Composable
fun StatusBadge(
    text: String,
    modifier: Modifier = Modifier,
    tone: StatusTone = StatusTone.NEUTRAL,
    icon: ImageVector? = null,
    filled: Boolean = false,
) {
    val toneColor = tone.toneColor()
    val container = if (filled) toneColor else tone.toneContainer()
    val content = if (filled) {
        when (tone) {
            StatusTone.SUCCESS -> LocalAccelaColors.current.onSuccess
            StatusTone.WARNING -> LocalAccelaColors.current.onWarning
            StatusTone.ROSE -> MaterialTheme.colorScheme.onPrimary
            StatusTone.ERROR -> MaterialTheme.colorScheme.onError
            StatusTone.TEAL -> MaterialTheme.colorScheme.onTertiary
            StatusTone.NEUTRAL -> MaterialTheme.colorScheme.onSurface
        }
    } else {
        tone.toneOnContainer()
    }
    Surface(modifier = modifier, shape = CircleShape, color = container, contentColor = content) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(14.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.1.sp),
                color = content,
                maxLines = 1,
            )
        }
    }
}

/**
 * Small M3E caption label (replaces the retired Trixie `+ // LABEL` overline). Sans, label role,
 * accent colour. Used only *inside* cards/sheets — never as a section overline on top of a tab.
 */
@Composable
fun CaptionLabel(
    label: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    Text(
        text = LabelCase.sentence(label.removePrefix("//").removePrefix("+").trim().removePrefix("//").trim()),
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.2.sp),
        color = color,
        modifier = modifier,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Group title inside Status/Credits/Onboarding (M3E titleSmall in accent). */
@Composable
fun SectionLabel(
    label: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        CaptionLabel(label = label, color = color, modifier = Modifier.weight(1f, fill = false))
        if (trailing != null) trailing()
    }
}

/** M3 divider (kept as `Hairline` for call-site compatibility). */
@Composable
fun Hairline(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
) {
    HorizontalDivider(modifier = modifier.fillMaxWidth(), thickness = 1.dp, color = color)
}

// ---------------------------------------------------------------------------------------------
// ACCELA lighting (art direction, not chrome)
// ---------------------------------------------------------------------------------------------

/** Radial rose glow drawn behind the content (ambient light under Lain art / heroes). */
fun Modifier.heroGlow(
    color: Color,
    alpha: Float = 0.34f,
    center: Offset = Offset(0.5f, 0.42f),
    radiusFactor: Float = 0.92f,
): Modifier = drawBehind {
    val r = size.maxDimension * radiusFactor
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(color.copy(alpha = alpha), color.copy(alpha = alpha * 0.35f), Color.Transparent),
            center = Offset(size.width * center.x, size.height * center.y),
            radius = r,
        ),
    )
}

@Composable
fun GlowBackground(
    modifier: Modifier = Modifier,
    color: Color = LocalAccelaColors.current.glowRose,
    alpha: Float = 0.26f,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier = modifier.heroGlow(color = color, alpha = alpha), content = content)
}

// ---------------------------------------------------------------------------------------------
// Icon buttons (M3E FilledTonalIconButton with shape morph + press + haptic)
// ---------------------------------------------------------------------------------------------

/** Circular tonal action button (header actions, Companion eye, back). */
@Composable
fun AccelaIconCircleButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 46.dp,
    container: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    @Suppress("UNUSED_PARAMETER") borderColor: Color = Color.Unspecified,
    content: @Composable BoxScope.() -> Unit,
) {
    val haptics = LocalAccelaHaptics.current
    val source = remember { MutableInteractionSource() }
    FilledTonalIconButton(
        onClick = {
            haptics.perform(AccelaHaptic.Tap)
            onClick()
        },
        shapes = IconButtonDefaults.shapes(),
        modifier = modifier.size(size).pressScale(source, PressDefaults.Icon),
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = container,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        interactionSource = source,
    ) {
        Box(contentAlignment = Alignment.Center, content = content)
    }
}

/** Round tonal icon button for headers: renders the icon at 22 dp. */
@Composable
fun AccelaHeaderIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.primary,
    highlighted: Boolean = false,
    size: Dp = 46.dp,
) {
    AccelaIconCircleButton(
        onClick = onClick,
        modifier = modifier,
        size = size,
        container = if (highlighted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(22.dp))
    }
}

/** Round status button: filled dot with semantic tone, gentle pulse while processing. */
@Composable
fun AccelaStatusButton(
    tone: StatusTone,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    pulsing: Boolean = false,
    size: Dp = 46.dp,
) {
    AccelaIconCircleButton(onClick = onClick, modifier = modifier, size = size) {
        AccelaDot(color = tone.toneColor(), size = 14.dp, pulsing = pulsing)
    }
}

// ---------------------------------------------------------------------------------------------
// Icon wells & loading
// ---------------------------------------------------------------------------------------------

/** Tonal icon container (settings rows, onboarding steps). [shape] can be an M3E MaterialShape. */
@Composable
fun IconWell(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    container: Color = MaterialTheme.colorScheme.primaryContainer,
    size: Dp = 40.dp,
    shape: Shape = RoundedCornerShape(14.dp),
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(container),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.5f))
    }
}

/** Indeterminate inline loader: M3E wavy progress (flat line under reduced motion). */
@Composable
fun AccelaLoadingLine(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    val reduced = rememberReducedMotion()
    if (reduced) {
        androidx.compose.material3.LinearProgressIndicator(
            modifier = modifier.fillMaxWidth().height(4.dp),
            color = color,
            trackColor = color.copy(alpha = 0.2f),
        )
        return
    }
    LinearWavyProgressIndicator(
        modifier = modifier.fillMaxWidth(),
        color = color,
        trackColor = color.copy(alpha = 0.2f),
    )
}

/**
 * Tonal image placeholder (loading/fallback behind covers & screenshots): an M3E container tint
 * with a soft accent bloom — replaces the retired Bayer dither.
 */
fun Modifier.tonalPlaceholder(color: Color, alpha: Float = 0.14f): Modifier = drawBehind {
    drawRect(color.copy(alpha = alpha * 0.6f))
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(color.copy(alpha = alpha), Color.Transparent),
            center = Offset(size.width * 0.5f, size.height * 0.38f),
            radius = size.maxDimension * 0.75f,
        ),
    )
}
