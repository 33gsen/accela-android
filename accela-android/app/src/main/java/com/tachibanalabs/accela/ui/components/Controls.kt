@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
)

package com.tachibanalabs.accela.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.theme.AccelaBody
import com.tachibanalabs.accela.ui.theme.AccelaHaptic
import com.tachibanalabs.accela.ui.theme.AccelaHapticMapping
import com.tachibanalabs.accela.ui.theme.AccelaMono
import com.tachibanalabs.accela.ui.theme.GameCardShape
import com.tachibanalabs.accela.ui.theme.LocalAccelaColors
import com.tachibanalabs.accela.ui.theme.LocalAccelaHaptics
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first

/** Copies [text] to the Android clipboard (UI feedback is the caller's snackbar). */
fun copyText(context: Context, text: String, label: String = "ACCELA") {
    runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }
}

// =============================================================================================
// Buttons — real M3E buttons (ButtonDefaults.shapes() morph round → squircle on press) + springy
// press squeeze + one soft haptic per click.
// =============================================================================================

enum class AccelaButtonStyle { PRIMARY, TONAL, OUTLINED, DANGER, GHOST }

@Composable
fun AccelaButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    style: AccelaButtonStyle = AccelaButtonStyle.PRIMARY,
    enabled: Boolean = true,
    height: Dp = 48.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp),
    textStyle: TextStyle = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.sp),
    trailingIcon: ImageVector? = null,
) {
    val palette = MaterialTheme.colorScheme
    val haptics = LocalAccelaHaptics.current
    val source = remember { MutableInteractionSource() }
    val click = {
        haptics.perform(AccelaHaptic.Tap)
        onClick()
    }
    val shapes = ButtonDefaults.shapes()
    val mod = modifier.heightIn(min = height).pressScale(source, PressDefaults.Button, enabled)
    val label: @Composable RowScope.() -> Unit = {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = textStyle.copy(fontFamily = AccelaBody),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        if (trailingIcon != null) {
            Spacer(Modifier.width(6.dp))
            Icon(trailingIcon, contentDescription = null, modifier = Modifier.size(20.dp))
        }
    }
    when (style) {
        AccelaButtonStyle.PRIMARY -> Button(
            onClick = click, shapes = shapes, modifier = mod, enabled = enabled,
            contentPadding = contentPadding, interactionSource = source, content = label,
        )
        AccelaButtonStyle.TONAL -> FilledTonalButton(
            onClick = click, shapes = shapes, modifier = mod, enabled = enabled,
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = palette.surfaceContainerHighest,
                contentColor = LocalAccelaColors.current.accentText,
            ),
            contentPadding = contentPadding, interactionSource = source, content = label,
        )
        AccelaButtonStyle.OUTLINED -> OutlinedButton(
            onClick = click, shapes = shapes, modifier = mod, enabled = enabled,
            border = BorderStroke(1.dp, if (enabled) palette.outline else palette.outlineVariant),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.onSurface),
            contentPadding = contentPadding, interactionSource = source, content = label,
        )
        AccelaButtonStyle.DANGER -> Button(
            onClick = click, shapes = shapes, modifier = mod, enabled = enabled,
            colors = ButtonDefaults.buttonColors(containerColor = palette.errorContainer, contentColor = palette.onErrorContainer),
            contentPadding = contentPadding, interactionSource = source, content = label,
        )
        AccelaButtonStyle.GHOST -> TextButton(
            onClick = click, shapes = shapes, modifier = mod, enabled = enabled,
            colors = ButtonDefaults.textButtonColors(contentColor = palette.onSurfaceVariant),
            contentPadding = contentPadding, interactionSource = source, content = label,
        )
    }
}

/** Compact icon button: standard M3E IconButton (transparent) or FilledTonalIconButton. */
@Composable
fun AccelaSmallIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    container: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    @Suppress("UNUSED_PARAMETER") borderColor: Color = Color.Unspecified,
    size: Dp = 36.dp,
    iconSize: Dp = 18.dp,
    haptic: AccelaHaptic = AccelaHaptic.Tap,
) {
    val haptics = LocalAccelaHaptics.current
    val source = remember { MutableInteractionSource() }
    val click = {
        haptics.perform(haptic)
        onClick()
    }
    val mod = modifier.size(size).pressScale(source, PressDefaults.Icon, enabled)
    if (container == Color.Transparent) {
        IconButton(
            onClick = click,
            shapes = IconButtonDefaults.shapes(),
            modifier = mod,
            enabled = enabled,
            colors = IconButtonDefaults.iconButtonColors(contentColor = tint),
            interactionSource = source,
        ) { Icon(icon, contentDescription = contentDescription, modifier = Modifier.size(iconSize)) }
    } else {
        FilledTonalIconButton(
            onClick = click,
            shapes = IconButtonDefaults.shapes(),
            modifier = mod,
            enabled = enabled,
            colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = container, contentColor = tint),
            interactionSource = source,
        ) { Icon(icon, contentDescription = contentDescription, modifier = Modifier.size(iconSize)) }
    }
}

/** M3E split button: main action + trailing menu toggle (e.g. `Queue (N) ▾` on Home). */
@Composable
fun AccelaSplitPill(
    mainText: String,
    onMainClick: () -> Unit,
    onTrailingClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 50.dp,
    enabled: Boolean = true,
    trailingIcon: ImageVector = Icons.Outlined.ArrowDropDown,
    leadingBadge: String? = null,
    @Suppress("UNUSED_PARAMETER") container: Color = Color.Unspecified,
    @Suppress("UNUSED_PARAMETER") content: Color = Color.Unspecified,
    @Suppress("UNUSED_PARAMETER") borderColor: Color = Color.Unspecified,
    @Suppress("UNUSED_PARAMETER") trailingWidth: Dp = 48.dp,
    mainContent: (@Composable () -> Unit)? = null,
) {
    val haptics = LocalAccelaHaptics.current
    val mainSource = remember { MutableInteractionSource() }
    var menuChecked by remember { mutableStateOf(false) }
    SplitButtonLayout(
        modifier = modifier.heightIn(min = height),
        leadingButton = {
            SplitButtonDefaults.TonalLeadingButton(
                onClick = {
                    haptics.perform(AccelaHaptic.Tap)
                    onMainClick()
                },
                modifier = Modifier.heightIn(min = height).pressScale(mainSource, PressDefaults.Button, enabled),
                enabled = enabled,
                interactionSource = mainSource,
            ) {
                if (mainContent != null) {
                    mainContent()
                } else {
                    Text(
                        text = mainText,
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (leadingBadge != null) {
                        Spacer(Modifier.width(8.dp))
                        Text(text = leadingBadge, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
                    }
                }
            }
        },
        trailingButton = {
            SplitButtonDefaults.TonalTrailingButton(
                checked = menuChecked,
                onCheckedChange = {
                    haptics.perform(AccelaHaptic.Expand)
                    menuChecked = false
                    onTrailingClick()
                },
                modifier = Modifier.heightIn(min = height),
                enabled = enabled,
            ) {
                Icon(trailingIcon, contentDescription = tr("More options", "Mais opções"), modifier = Modifier.size(SplitButtonDefaults.TrailingIconSize))
            }
        },
    )
}

// =============================================================================================
// Chips & segmented (connected ToggleButton group = M3E segmented)
// =============================================================================================

@Composable
fun AccelaChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    count: Int? = null,
    leadingIcon: ImageVector? = null,
    height: Dp = 38.dp,
) {
    val palette = MaterialTheme.colorScheme
    val haptics = LocalAccelaHaptics.current
    val source = remember { MutableInteractionSource() }
    FilterChip(
        selected = selected,
        onClick = {
            haptics.perform(AccelaHaptic.Select)
            onClick()
        },
        label = {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium),
                maxLines = 1,
            )
            if (count != null) {
                Spacer(Modifier.width(6.dp))
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (selected) palette.onPrimaryContainer.copy(alpha = 0.8f) else palette.onSurfaceVariant,
                )
            }
        },
        modifier = modifier.height(height).pressScale(source, PressDefaults.Chip),
        leadingIcon = when {
            selected -> { { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) } }
            leadingIcon != null -> { { Icon(leadingIcon, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) } }
            else -> null
        },
        shape = CircleShape,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = palette.surfaceContainerHigh,
            labelColor = palette.onSurface,
            iconColor = palette.onSurfaceVariant,
            selectedContainerColor = palette.primaryContainer,
            selectedLabelColor = palette.onPrimaryContainer,
            selectedLeadingIconColor = palette.onPrimaryContainer,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = Color.Transparent,
            selectedBorderColor = Color.Transparent,
        ),
        interactionSource = source,
    )
}

/** M3E connected button group (single choice). Shapes morph on press/check; Select haptic. */
@Composable
fun <T> AccelaSegmented(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    height: Dp = 40.dp,
    enabled: Boolean = true,
    icon: ((T) -> ImageVector)? = null,
    accent: Color = MaterialTheme.colorScheme.primary,
    onAccent: Color = MaterialTheme.colorScheme.onPrimary,
    /** How much of the width an option takes, against the others. */
    share: (T) -> Float = { 1f },
) {
    val haptics = LocalAccelaHaptics.current
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { index, option ->
            val checked = option == selected
            ToggleButton(
                checked = checked,
                onCheckedChange = {
                    if (!checked) {
                        haptics.perform(AccelaHaptic.Select)
                        onSelect(option)
                    }
                },
                modifier = Modifier
                    .weight(share(option))
                    .heightIn(min = height)
                    .semantics { role = Role.RadioButton },
                enabled = enabled,
                shapes = when {
                    options.size == 1 -> ToggleButtonDefaults.shapesFor(height)
                    index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    index == options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                colors = ToggleButtonDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    checkedContainerColor = accent,
                    checkedContentColor = onAccent,
                ),
                contentPadding = PaddingValues(horizontal = 8.dp),
            ) {
                if (icon != null) {
                    Icon(icon(option), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = label(option),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// =============================================================================================
// Inputs — M3 OutlinedTextField with expressive shape, keyboard-aware bring-into-view (C2)
// =============================================================================================

/**
 * When the field gains focus, waits for the IME to finish opening and then scrolls the field
 * (plus [extraSpace] for its CTA underneath) into view — so the surrounding screen reflows
 * around the keyboard instead of the keyboard covering the field.
 */
@OptIn(ExperimentalLayoutApi::class)
fun Modifier.imeBringIntoView(extraSpace: Dp = 72.dp): Modifier = composed {
    val requester = remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }
    var size by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val density = LocalDensity.current
    val ime = WindowInsets.ime
    LaunchedEffect(focused) {
        if (!focused) return@LaunchedEffect
        // Let the IME inset animation settle (or time out quickly if no IME appears).
        kotlinx.coroutines.withTimeoutOrNull(600) {
            snapshotFlow { ime.getBottom(density) }.distinctUntilChanged().filter { it > 0 }.first()
        }
        delay(160)
        val extra = with(density) { extraSpace.toPx() }
        runCatching {
            requester.bringIntoView(
                androidx.compose.ui.geometry.Rect(0f, 0f, size.width.toFloat(), size.height + extra),
            )
        }
    }
    this
        .onSizeChanged { size = it }
        .bringIntoViewRequester(requester)
        .onFocusChanged { focused = it.isFocused }
}

@Composable
private fun inputFieldColors(): TextFieldColors {
    val palette = MaterialTheme.colorScheme
    return OutlinedTextFieldDefaults.colors(
        focusedContainerColor = palette.surfaceContainerHigh,
        unfocusedContainerColor = palette.surfaceContainer,
        disabledContainerColor = palette.surfaceContainerLow,
        focusedBorderColor = palette.primary,
        unfocusedBorderColor = Color.Transparent,
        disabledBorderColor = Color.Transparent,
        cursorColor = palette.primary,
    )
}

@Composable
fun AccelaInputField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    leadingIcon: ImageVector? = null,
    leadingTint: Color = MaterialTheme.colorScheme.primary,
    trailing: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    height: Dp = 56.dp,
    shape: Shape = RoundedCornerShape(28.dp),
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    monospace: Boolean = false,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge.copy(
        fontSize = if (monospace) 14.sp else 16.sp,
        fontFamily = if (monospace) AccelaMono else AccelaBody,
    ),
    contentDescription: String? = null,
    label: String? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    bringIntoView: Boolean = true,
    /** On the text itself, not around it: who asks for the focus or follows it. */
    fieldModifier: Modifier = Modifier,
) {
    val palette = MaterialTheme.colorScheme
    TypingField(modifier.fillMaxWidth(), shape, enabled) { typing ->
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = fieldModifier
                .then(typing)
                .fillMaxWidth()
                .heightIn(min = height)
                .then(if (bringIntoView) Modifier.imeBringIntoView() else Modifier)
                .semantics { if (contentDescription != null) this.contentDescription = contentDescription },
            enabled = enabled,
            singleLine = true,
            textStyle = textStyle,
            label = label?.let { { Text(it) } },
            placeholder = if (placeholder.isNotEmpty()) {
                { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis, style = textStyle) }
            } else {
                null
            },
            leadingIcon = leadingContent ?: leadingIcon?.let { { Icon(it, contentDescription = null, tint = if (enabled) leadingTint else palette.outline) } },
            trailingIcon = trailing,
            visualTransformation = visualTransformation,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            shape = shape,
            colors = inputFieldColors(),
        )
    }
}

/** The same field for whoever keeps the cursor and the selection too. */
@Composable
private fun AccelaInputField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier,
    fieldModifier: Modifier,
    placeholder: String,
    leadingIcon: @Composable () -> Unit,
    trailing: (@Composable () -> Unit)?,
    enabled: Boolean,
    height: Dp,
    shape: Shape,
    keyboardOptions: KeyboardOptions,
    keyboardActions: KeyboardActions,
) {
    val textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, fontFamily = AccelaBody)
    TypingField(modifier.fillMaxWidth(), shape, enabled) { typing ->
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = fieldModifier
                .then(typing)
                .fillMaxWidth()
                .heightIn(min = height)
                .semantics { contentDescription = placeholder },
            enabled = enabled,
            singleLine = true,
            textStyle = textStyle,
            placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis, style = textStyle) },
            leadingIcon = leadingIcon,
            trailingIcon = trailing,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            shape = shape,
            colors = inputFieldColors(),
        )
    }
}

/** Search field: search icon, animated clear button, IME search action. */
@Composable
fun AccelaSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = tr("Search…", "Buscar…"),
    enabled: Boolean = true,
    onSearch: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    height: Dp = 56.dp,
    shape: Shape = RoundedCornerShape(28.dp),
    leadingContent: (@Composable () -> Unit)? = null,
    bringIntoView: Boolean = true,
    /** On the text itself, not around it: who asks for the focus or follows it. */
    fieldModifier: Modifier = Modifier,
) {
    AccelaInputField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        fieldModifier = fieldModifier,
        placeholder = placeholder,
        leadingContent = leadingContent,
        bringIntoView = bringIntoView,
        leadingIcon = Icons.Outlined.Search,
        leadingTint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        enabled = enabled,
        height = height,
        shape = shape,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch?.invoke() }),
        contentDescription = placeholder,
        trailing = trailing ?: if (value.isNotEmpty()) {
            {
                AccelaSmallIconButton(
                    icon = Icons.Outlined.Close,
                    contentDescription = tr("Clear search", "Limpar busca"),
                    onClick = { onValueChange("") },
                    container = Color.Transparent,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    size = 40.dp,
                    iconSize = 20.dp,
                )
            }
        } else {
            null
        },
    )
}

/**
 * [AccelaSearchField] for a screen that also moves the cursor or the selection (Search). It never asks to be
 * scrolled into view: the screen keeps it above the keyboard.
 */
@Composable
fun AccelaSearchField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = tr("Search…", "Buscar…"),
    enabled: Boolean = true,
    onSearch: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    height: Dp = 56.dp,
    shape: Shape = RoundedCornerShape(28.dp),
    leadingContent: (@Composable () -> Unit)? = null,
    /** On the text itself, not around it: who asks for the focus or follows it. */
    fieldModifier: Modifier = Modifier,
) {
    AccelaInputField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        fieldModifier = fieldModifier,
        placeholder = placeholder,
        leadingIcon = leadingContent ?: {
            Icon(Icons.Outlined.Search, contentDescription = null, tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
        },
        enabled = enabled,
        height = height,
        shape = shape,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch?.invoke() }),
        trailing = trailing ?: if (value.text.isNotEmpty()) {
            {
                AccelaSmallIconButton(
                    icon = Icons.Outlined.Close,
                    contentDescription = tr("Clear search", "Limpar busca"),
                    onClick = { onValueChange(TextFieldValue()) },
                    container = Color.Transparent,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    size = 40.dp,
                    iconSize = 20.dp,
                )
            }
        } else {
            null
        },
    )
}

/** Masked API-key field with show/hide eye (monospace = authentic technical data). */
@Composable
fun AccelaSecretField(
    value: String,
    onValueChange: (String) -> Unit,
    visible: Boolean,
    onToggleVisible: () -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = tr("Your Hubcap key", "Sua chave do Hubcap"),
    enabled: Boolean = true,
    height: Dp = 56.dp,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    AccelaInputField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        placeholder = placeholder,
        enabled = enabled,
        height = height,
        shape = RoundedCornerShape(20.dp),
        monospace = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        keyboardActions = keyboardActions,
        trailing = {
            AccelaSmallIconButton(
                icon = if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                contentDescription = if (visible) tr("Hide Hubcap key", "Ocultar chave do Hubcap") else tr("Show Hubcap key", "Mostrar chave do Hubcap"),
                onClick = onToggleVisible,
                container = Color.Transparent,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                size = 40.dp,
                iconSize = 20.dp,
            )
        },
        contentDescription = tr("Hubcap key", "Chave do Hubcap"),
    )
}

// =============================================================================================
// Cards / rows
// =============================================================================================

/** M3E filled card (tonal, no hairline unless [borderColor] is given). Clickable cards squeeze + tap haptic. */
@Composable
fun AccelaCard(
    modifier: Modifier = Modifier,
    shape: Shape = GameCardShape,
    color: Color = MaterialTheme.colorScheme.surfaceContainer,
    borderColor: Color = Color.Unspecified,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val border = if (borderColor != Color.Unspecified && borderColor != Color.Transparent) BorderStroke(1.dp, borderColor) else null
    val colors = CardDefaults.cardColors(containerColor = color)
    if (onClick != null) {
        val haptics = LocalAccelaHaptics.current
        val source = remember { MutableInteractionSource() }
        Card(
            onClick = {
                haptics.perform(AccelaHaptic.Tap)
                onClick()
            },
            modifier = modifier.fillMaxWidth().pressScale(source, PressDefaults.Card),
            shape = shape,
            colors = colors,
            border = border,
            interactionSource = source,
        ) {
            Column(modifier = Modifier.padding(contentPadding), content = content)
        }
    } else {
        Card(modifier = modifier.fillMaxWidth(), shape = shape, colors = colors, border = border) {
            Column(modifier = Modifier.padding(contentPadding), content = content)
        }
    }
}

/**
 * M3E list row: tonal icon well + title/supporting + trailing. Whole row is the touch target
 * (ripple, squeeze, haptic). No hairline dividers — grouping is done by cards and spacing.
 */
@Composable
fun SettingRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    iconContainer: Color = MaterialTheme.colorScheme.primaryContainer,
    @Suppress("UNUSED_PARAMETER") divider: Boolean = true,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val palette = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .then(if (onClick != null) Modifier.expressiveClickable(enabled = enabled, pressedScale = PressDefaults.Row, onClick = onClick) else Modifier)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (icon != null) {
            IconWell(icon = icon, tint = iconTint, container = iconContainer, size = 40.dp, shape = CircleShape)
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = palette.onSurface,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.onSurfaceVariant,
                )
            }
        }
        if (trailing != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), content = trailing)
        } else if (onClick != null) {
            Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = palette.onSurfaceVariant, modifier = Modifier.size(22.dp))
        }
    }
}

/** Switch row: the whole row toggles (a11y: one toggleable node), switch shows thumb icons. */
@Composable
fun SettingSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    @Suppress("UNUSED_PARAMETER") divider: Boolean = true,
    enabled: Boolean = true,
) {
    val palette = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .expressiveToggleable(value = checked, enabled = enabled, onValueChange = onCheckedChange)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (icon != null) {
            IconWell(icon = icon, size = 40.dp, shape = CircleShape)
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, color = palette.onSurface)
            if (!subtitle.isNullOrBlank()) {
                Text(text = subtitle, style = MaterialTheme.typography.bodyMedium, color = palette.onSurfaceVariant)
            }
        }
        AccelaSwitch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
fun SettingValueRow(
    title: String,
    value: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    divider: Boolean = true,
    onClick: (() -> Unit)? = null,
    valueColor: Color = MaterialTheme.colorScheme.primary,
) {
    SettingRow(
        title = title,
        subtitle = subtitle,
        icon = icon,
        modifier = modifier,
        divider = divider,
        onClick = onClick,
        trailing = {
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 160.dp),
            )
            if (onClick != null) {
                Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
            }
        },
    )
}

/** M3E switch with Check/Close thumb icons; toggling fires ToggleOn/ToggleOff haptics. */
@Composable
fun AccelaSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val palette = MaterialTheme.colorScheme
    val haptics = LocalAccelaHaptics.current
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange?.let { cb ->
            { value: Boolean ->
                haptics.perform(AccelaHapticMapping.toggle(value))
                cb(value)
            }
        },
        modifier = modifier,
        enabled = enabled,
        thumbContent = {
            Icon(
                imageVector = if (checked) Icons.Rounded.Check else Icons.Outlined.Close,
                contentDescription = null,
                modifier = Modifier.size(SwitchDefaults.IconSize),
            )
        },
        colors = SwitchDefaults.colors(
            checkedThumbColor = palette.onPrimary,
            checkedTrackColor = palette.primary,
            checkedIconColor = palette.primary,
            uncheckedThumbColor = palette.outline,
            uncheckedTrackColor = palette.surfaceContainerHighest,
            uncheckedBorderColor = palette.outline,
            uncheckedIconColor = palette.surfaceContainerHighest,
        ),
    )
}

/** M3E stepper: two tonal icon buttons around a tabular value, segment-tick haptics. */
@Composable
fun AccelaNumberStepper(
    value: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    min: Int = 1,
    max: Int = 16,
) {
    val palette = MaterialTheme.colorScheme
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        AccelaSmallIconButton(
            icon = Icons.Outlined.Remove,
            contentDescription = tr("Decrease", "Diminuir"),
            onClick = { onValueChange((value - 1).coerceAtLeast(min)) },
            enabled = value > min,
            container = palette.surfaceContainerHighest,
            tint = palette.onSurface,
            size = 40.dp,
            haptic = AccelaHaptic.Select,
        )
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
            color = palette.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(32.dp),
        )
        AccelaSmallIconButton(
            icon = Icons.Outlined.Add,
            contentDescription = tr("Increase", "Aumentar"),
            onClick = { onValueChange((value + 1).coerceAtMost(max)) },
            enabled = value < max,
            container = palette.surfaceContainerHighest,
            tint = palette.onSurface,
            size = 40.dp,
            haptic = AccelaHaptic.Select,
        )
    }
}

/** Copyable technical value (paths, AppIDs): M3E tonal container; monospace only for the raw value. */
@Composable
fun MonospaceValuePanel(
    value: String,
    modifier: Modifier = Modifier,
    label: String? = null,
    onCopied: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val palette = MaterialTheme.colorScheme
    val context = LocalContext.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = palette.surfaceContainerHighest,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (label != null) {
                    Text(text = LabelCase.sentence(label), style = MaterialTheme.typography.labelMedium, color = palette.primary)
                }
                Text(
                    text = value,
                    style = TextStyle(fontFamily = AccelaMono, fontSize = 12.5.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
                    color = palette.onSurface,
                )
            }
            if (trailing != null) {
                trailing()
            } else {
                AccelaSmallIconButton(
                    icon = Icons.Outlined.ContentCopy,
                    contentDescription = tr("Copy", "Copiar"),
                    onClick = {
                        copyText(context, value)
                        onCopied?.invoke()
                    },
                    container = Color.Transparent,
                    tint = palette.onSurfaceVariant,
                    size = 40.dp,
                    iconSize = 18.dp,
                    haptic = AccelaHaptic.Confirm,
                )
            }
        }
    }
}

/** Standard card section used in Status and empty states. */
@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    AccelaCard(modifier = modifier, shape = GameCardShape, contentPadding = contentPadding, content = content)
}

/**
 * Empty / error state: Lain GIF floating in an ambient rose glow inside a soft M3E cookie halo,
 * headline + body + action, with an expressive entrance (scale/fade spring).
 */
@Composable
fun EmptyState(
    gifRes: Int,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    gifHeight: Dp = 150.dp,
    animated: Boolean = true,
    action: (@Composable () -> Unit)? = null,
) {
    val reduced = rememberReducedMotion()
    val enter = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 260f)) }
    // Native art, straight on the page like on Home: no box, no glow behind it.
    val art: @Composable (Modifier) -> Unit = { LainGif(gifRes = gifRes, animated = animated, modifier = it.height(gifHeight)) }
    val words: @Composable ColumnScope.(TextAlign) -> Unit = { align ->
        Text(title, Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.headlineSmall, textAlign = align)
        Text(body, Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, textAlign = align)
        if (action != null) {
            Spacer(Modifier.height(4.dp))
            action()
        }
    }
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .graphicsLayer {
                alpha = enter.value
                val s = 0.94f + 0.06f * enter.value
                scaleX = s
                scaleY = s
            },
    ) {
        if (maxWidth >= 600.dp) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                art(Modifier.weight(0.95f))
                Column(Modifier.weight(1.05f), verticalArrangement = Arrangement.spacedBy(10.dp)) { words(TextAlign.Start) }
            }
        } else {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                art(Modifier.fillMaxWidth())
                words(TextAlign.Center)
            }
        }
    }
}

// =============================================================================================
// Dialogs & snackbar
// =============================================================================================

/**
 * M3E dialog: BasicAlertDialog with an expressive container entrance (spring scale from 0.88 +
 * fade), icon inside an M3E cookie shape, headline, body, optional extra content and connected
 * actions. The dialog scrolls when the screen is short (phone landscape).
 */
@Composable
fun AccelaDialog(
    title: String,
    body: String,
    onDismiss: () -> Unit,
    confirmLabel: String,
    onConfirm: () -> Unit,
    @Suppress("UNUSED_PARAMETER") overline: String = "ACCELA",
    dismissLabel: String? = tr("Cancel", "Cancelar"),
    destructive: Boolean = false,
    icon: ImageVector? = null,
    extraContent: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val palette = MaterialTheme.colorScheme
    val haptics = LocalAccelaHaptics.current
    val reduced = rememberReducedMotion()
    val enter = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        haptics.perform(AccelaHaptic.Expand)
        enter.animateTo(1f, if (reduced) tween(0) else spring(dampingRatio = 0.78f, stiffness = 420f))
    }
    BasicAlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = true),
        modifier = Modifier.padding(horizontal = 24.dp).widthIn(max = 520.dp),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    alpha = enter.value.coerceIn(0f, 1f)
                    val s = 0.88f + 0.12f * enter.value
                    scaleX = s
                    scaleY = s
                },
            shape = MaterialTheme.shapes.extraLarge,
            color = AlertDialogDefaults.containerColor,
            tonalElevation = AlertDialogDefaults.TonalElevation,
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (icon != null) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(MaterialShapes.Cookie6Sided.toShape())
                            .background(if (destructive) palette.errorContainer else palette.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            icon,
                            contentDescription = null,
                            tint = if (destructive) palette.onErrorContainer else palette.onPrimaryContainer,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = palette.onSurface,
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                    color = palette.onSurfaceVariant,
                )
                if (extraContent != null) {
                    extraContent()
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (dismissLabel != null) {
                        AccelaButton(
                            text = dismissLabel,
                            onClick = onDismiss,
                            style = AccelaButtonStyle.GHOST,
                            height = 44.dp,
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            textStyle = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    AccelaButton(
                        text = confirmLabel,
                        onClick = onConfirm,
                        style = if (destructive) AccelaButtonStyle.DANGER else AccelaButtonStyle.PRIMARY,
                        height = 44.dp,
                        contentPadding = PaddingValues(horizontal = 18.dp),
                        textStyle = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }
        }
    }
}

/** M3 snackbar host: tonal container, accent action, expressive shape. */
@Composable
fun AccelaSnackbarHost(hostState: SnackbarHostState, modifier: Modifier = Modifier) {
    val palette = MaterialTheme.colorScheme
    SnackbarHost(hostState = hostState, modifier = modifier) { data: SnackbarData ->
        Snackbar(
            snackbarData = data,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            shape = RoundedCornerShape(20.dp),
            containerColor = palette.surfaceContainerHighest,
            contentColor = palette.onSurface,
            actionColor = palette.primary,
            dismissActionContentColor = palette.onSurfaceVariant,
        )
    }
}
