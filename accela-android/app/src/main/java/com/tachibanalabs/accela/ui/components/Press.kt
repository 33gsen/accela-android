package com.tachibanalabs.accela.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import com.tachibanalabs.accela.ui.theme.AccelaHaptic
import com.tachibanalabs.accela.ui.theme.AccelaHapticMapping
import com.tachibanalabs.accela.ui.theme.AccelaMotion
import com.tachibanalabs.accela.ui.theme.LocalAccelaHaptics
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion

/**
 * Press feedback defaults: how much a control "gives" under the finger.
 *  - buttons/icon buttons: 0.94 (small, very tactile)
 *  - cards/rows: 0.975 (large surfaces barely move — just enough to feel physical)
 */
object PressDefaults {
    const val Button = 0.94f
    const val Icon = 0.88f
    const val Chip = 0.95f
    const val Card = 0.975f
    const val Row = 0.985f

    /** Reduced motion keeps a 1% squeeze so the press is still acknowledged, without movement. */
    fun effective(pressedScale: Float, reduced: Boolean): Float =
        if (reduced) maxOf(pressedScale, 0.99f) else pressedScale
}

/**
 * Springy press squeeze driven by an [InteractionSource] (works with stock M3 components: pass the
 * same source to the component and to this modifier). The animated value is only read inside
 * `graphicsLayer`, so pressing never recomposes the caller.
 */
fun Modifier.pressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = PressDefaults.Button,
    enabled: Boolean = true,
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val reduced = rememberReducedMotion()
    val target = if (pressed && enabled) PressDefaults.effective(pressedScale, reduced) else 1f
    val scale by animateFloatAsState(
        targetValue = target,
        animationSpec = AccelaMotion.press,
        label = "press-scale",
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * The ACCELA tactile click: M3 ripple + springy press scale + one soft haptic on click.
 * Use for every custom interactive surface (cards, rows, tiles, covers).
 *
 * [shape] clips between the press scale and the ripple. Without it a rounded surface leaks: clipped
 * outside, its square corners show while it shrinks; not clipped, the ripple paints past them.
 */
fun Modifier.expressiveClickable(
    enabled: Boolean = true,
    role: Role? = Role.Button,
    haptic: AccelaHaptic? = AccelaHaptic.Tap,
    pressedScale: Float = PressDefaults.Card,
    onClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    shape: Shape? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val haptics = LocalAccelaHaptics.current
    val indication = LocalIndication.current
    this
        .pressScale(source, pressedScale, enabled)
        .then(if (shape != null) Modifier.clip(shape) else Modifier)
        .then(
            if (onLongClick != null) {
                Modifier.combinedClickable(
                    interactionSource = source,
                    indication = indication,
                    enabled = enabled,
                    role = role,
                    onClickLabel = onClickLabel,
                    onLongClick = {
                        haptics.perform(AccelaHaptic.LongPress)
                        onLongClick()
                    },
                    onClick = {
                        if (haptic != null) haptics.perform(haptic)
                        onClick()
                    },
                )
            } else {
                Modifier.clickable(
                    interactionSource = source,
                    indication = indication,
                    enabled = enabled,
                    role = role,
                    onClickLabel = onClickLabel,
                    onClick = {
                        if (haptic != null) haptics.perform(haptic)
                        onClick()
                    },
                )
            },
        )
}

/** Selectable (tab/segment/swatch) with press + Select haptic. */
fun Modifier.expressiveSelectable(
    selected: Boolean,
    enabled: Boolean = true,
    role: Role? = Role.Tab,
    pressedScale: Float = PressDefaults.Chip,
    onClick: () -> Unit,
): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val haptics = LocalAccelaHaptics.current
    this
        .pressScale(source, pressedScale, enabled)
        .selectable(
            selected = selected,
            interactionSource = source,
            indication = LocalIndication.current,
            enabled = enabled,
            role = role,
            onClick = {
                haptics.perform(AccelaHaptic.Select)
                onClick()
            },
        )
}

/** Toggleable row (whole settings row flips the switch) with toggle haptics. */
fun Modifier.expressiveToggleable(
    value: Boolean,
    enabled: Boolean = true,
    pressedScale: Float = PressDefaults.Row,
    onValueChange: (Boolean) -> Unit,
): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val haptics = LocalAccelaHaptics.current
    this
        .pressScale(source, pressedScale, enabled)
        .toggleable(
            value = value,
            interactionSource = source,
            indication = LocalIndication.current,
            enabled = enabled,
            role = Role.Switch,
            onValueChange = {
                haptics.perform(AccelaHapticMapping.toggle(it))
                onValueChange(it)
            },
        )
}

/** Wraps a click callback with a haptic (for stock M3 components that own their clickable). */
fun hapticClick(haptics: com.tachibanalabs.accela.ui.theme.AccelaHaptics, event: AccelaHaptic = AccelaHaptic.Tap, onClick: () -> Unit): () -> Unit = {
    haptics.perform(event)
    onClick()
}
