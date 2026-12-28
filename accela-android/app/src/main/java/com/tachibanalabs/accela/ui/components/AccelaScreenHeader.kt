package com.tachibanalabs.accela.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.RemoveRedEye
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tachibanalabs.accela.ui.i18n.tr
import com.tachibanalabs.accela.ui.theme.LocalAccelaColors
import com.tachibanalabs.accela.ui.theme.StatusTone
import com.tachibanalabs.accela.ui.theme.eyebrow

/**
 * M3E screen header: big sans title + the Companion (eye) action. The retired terminal overline
 * (`+ // HOME`) is no longer drawn; [overline] stays only for call-site compatibility.
 */
@Composable
fun AccelaScreenHeader(
    @Suppress("UNUSED_PARAMETER") overline: String = "",
    title: String,
    modifier: Modifier = Modifier,
    statusTone: StatusTone = StatusTone.ROSE,
    statusPulsing: Boolean = false,
    palcoActive: Boolean = false,
    showPalco: Boolean = true,
    compact: Boolean = false,
    onStatusClick: (() -> Unit)? = null,
    onPalcoClick: (() -> Unit)? = null,
) {
    val buttonSize = if (compact) 42.dp else 46.dp
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = if (compact) 27.sp else 32.sp,
                    lineHeight = if (compact) 32.sp else 38.sp,
                    letterSpacing = (-0.6).sp,
                ),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (showPalco && onPalcoClick != null) {
                AccelaHeaderIconButton(
                    icon = Icons.Outlined.RemoveRedEye,
                    contentDescription = if (palcoActive) {
                        tr("ACCELA Companion active", "Companion ACCELA ativo")
                    } else {
                        tr("Open ACCELA Companion", "Abrir Companion ACCELA")
                    },
                    onClick = onPalcoClick,
                    tint = if (palcoActive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                    highlighted = palcoActive,
                    size = buttonSize,
                )
            }
        }
    }
}

/**
 * M3E top bar for secondary screens (Status, Credits, Depots, Cloudflare): tonal back button with
 * the expressive shape morph + haptic, an emphasized headline and an optional supporting line
 * (real context, e.g. version/device) — no overline.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AccelaBackHeader(
    @Suppress("UNUSED_PARAMETER") overline: String = "",
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    val haptics = com.tachibanalabs.accela.ui.theme.LocalAccelaHaptics.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        androidx.compose.material3.FilledTonalIconButton(
            onClick = {
                haptics.perform(com.tachibanalabs.accela.ui.theme.AccelaHaptic.Tap)
                onBack()
            },
            modifier = Modifier.size(48.dp),
            shapes = androidx.compose.material3.IconButtonDefaults.shapes(),
        ) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = tr("Back", "Voltar"))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.4).sp,
                ),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (actions != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                content = actions,
            )
        }
    }
}

/** Small caption used under headers (`Filtro ACCELA ativo · sem OST/DLC/demos`). */
@Composable
fun HeaderCaption(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, letterSpacing = 0.2.sp),
        color = LocalAccelaColors.current.dimText,
        modifier = modifier,
    )
}
