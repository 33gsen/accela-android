@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.tachibanalabs.accela.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tachibanalabs.accela.ui.theme.AccelaMotion
import com.tachibanalabs.accela.ui.theme.motionSpec
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion

/**
 * ACCELA progress = Material 3 Expressive wavy progress. While [active] the determinate wave
 * moves (the job is alive); paused/finished it flattens. When [progress] is null the
 * indeterminate wavy indicator takes over. Reduced motion → flat, no wave.
 *
 * Signature kept from the pre-M3E bar (`fillEnd`, `height` are accepted for call-site
 * compatibility; the M3E indicator owns its stroke).
 */
@Composable
fun AccelaProgressBar(
    progress: Float?,
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") height: Dp = 12.dp,
    trackColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    fillStart: Color = MaterialTheme.colorScheme.primary,
    @Suppress("UNUSED_PARAMETER") fillEnd: Color = MaterialTheme.colorScheme.primary,
    active: Boolean = true,
    indeterminateColor: Color = MaterialTheme.colorScheme.primary,
    indeterminateTrack: Color = MaterialTheme.colorScheme.secondaryContainer,
) {
    val reduced = rememberReducedMotion()
    if (progress == null) {
        if (reduced) {
            LinearProgressIndicator(modifier = modifier.fillMaxWidth(), color = indeterminateColor, trackColor = indeterminateTrack)
        } else {
            LinearWavyProgressIndicator(
                modifier = modifier.fillMaxWidth().heightIn(min = 10.dp),
                color = indeterminateColor,
                trackColor = indeterminateTrack,
            )
        }
        return
    }
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = motionSpec(reduced, AccelaMotion.progress),
        label = "accela-progress",
    )
    if (reduced || !active) {
        LinearProgressIndicator(
            progress = { animated },
            modifier = modifier.fillMaxWidth(),
            color = fillStart,
            trackColor = trackColor,
        )
    } else {
        LinearWavyProgressIndicator(
            progress = { animated },
            modifier = modifier.fillMaxWidth().heightIn(min = 10.dp),
            color = fillStart,
            trackColor = trackColor,
            waveSpeed = if (surfaceVisible()) WavyProgressIndicatorDefaults.LinearDeterminateWavelength else 0.dp,
        )
    }
}

/** Compact flat M3E progress used inside queue rows and result cards. */
@Composable
fun MiniProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = 6.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.secondaryContainer,
) {
    LinearProgressIndicator(
        progress = { progress.coerceIn(0f, 1f) },
        modifier = modifier.fillMaxWidth().height(height),
        color = color,
        trackColor = trackColor,
    )
}
