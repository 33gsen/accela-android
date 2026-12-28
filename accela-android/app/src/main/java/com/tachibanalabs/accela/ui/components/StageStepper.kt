package com.tachibanalabs.accela.ui.components

import androidx.compose.animation.core.animateFloat
import androidx.compose.material3.toShape
import androidx.compose.runtime.State
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.spring
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tachibanalabs.accela.ui.state.JobPhase
import com.tachibanalabs.accela.ui.state.JobStatus
import com.tachibanalabs.accela.ui.state.QueueJob
import com.tachibanalabs.accela.ui.theme.LocalAccelaColors
import com.tachibanalabs.accela.ui.theme.PillShape

/**
 * The 4-step pipeline stepper from the processing mockup:
 * `✓ Lendo zip · ● Baixando · Preparação · Compatibilidade` with done/active/pending/failed pill states.
 */
@Composable
fun StageStepper(
    job: QueueJob?,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    if (job == null) return
    val palette = MaterialTheme.colorScheme
    val extra = LocalAccelaColors.current
    val current = when {
        job.status == JobStatus.DONE -> JobPhase.stepper.size
        job.status == JobStatus.FAILED -> -1
        else -> job.phase.stepIndex.coerceAtLeast(0)
    }
    val failIndex = when {
        job.status != JobStatus.FAILED -> -1
        (job.progress ?: 0f) > 0.01f -> 1
        else -> 0
    }
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        JobPhase.stepper.forEachIndexed { index, phase ->
            val done = job.status == JobStatus.DONE || (current >= 0 && index < current)
            val active = job.status != JobStatus.FAILED && current == index
            val failed = job.status == JobStatus.FAILED && failIndex == index
            StepPill(
                label = phase.short,
                done = done,
                active = active,
                failed = failed,
                compact = compact,
                successColor = extra.success,
                successContainer = extra.successContainer,
                onSuccessContainer = extra.onSuccessContainer,
                primary = palette.primary,
                primaryContainer = palette.primaryContainer,
                onPrimaryContainer = palette.onPrimaryContainer,
                error = palette.error,
                errorContainer = palette.errorContainer,
                onErrorContainer = palette.onErrorContainer,
                neutralContainer = palette.surfaceContainerLow,
                neutralBorder = palette.outlineVariant,
                neutralText = palette.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StepPill(
    label: String,
    done: Boolean,
    active: Boolean,
    failed: Boolean,
    compact: Boolean,
    successColor: Color,
    successContainer: Color,
    onSuccessContainer: Color,
    primary: Color,
    primaryContainer: Color,
    onPrimaryContainer: Color,
    error: Color,
    errorContainer: Color,
    onErrorContainer: Color,
    neutralContainer: Color,
    neutralBorder: Color,
    neutralText: Color,
) {
    val container by animateColorAsState(
        targetValue = when {
            done -> successContainer
            active -> primaryContainer
            failed -> errorContainer
            else -> neutralContainer
        },
        animationSpec = tween(220),
        label = "step-container",
    )
    val content by animateColorAsState(
        targetValue = when {
            done -> onSuccessContainer
            active -> onPrimaryContainer
            failed -> onErrorContainer
            else -> neutralText
        },
        animationSpec = tween(220),
        label = "step-content",
    )
    Row(
        modifier = Modifier
            .height(if (compact) 32.dp else 36.dp)
            .clip(PillShape)
            .background(container)
            .animateContentSize(spring(dampingRatio = 0.8f, stiffness = 500f))
            .padding(horizontal = if (compact) 10.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        when {
            done -> Icon(Icons.Rounded.Check, contentDescription = null, tint = successColor, modifier = Modifier.size(15.dp))
            active -> ActiveStepMark(primary)
            failed -> Icon(Icons.Rounded.Close, contentDescription = null, tint = error, modifier = Modifier.size(14.dp))
            else -> Unit
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = if (compact) 12.sp else 13.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.1.sp,
            ),
            color = content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** M3E active-step mark: a small cookie that slowly turns (still under reduced motion). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ActiveStepMark(color: Color) {
    val reduced = com.tachibanalabs.accela.ui.theme.rememberReducedMotion()
    val rotation: State<Float>? = if (reduced || !surfaceVisible()) {
        null
    } else {
        val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "step-mark")
        t.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                androidx.compose.animation.core.tween(2400, easing = androidx.compose.animation.core.LinearEasing),
            ),
            label = "step-mark-rotation",
        )
    }
    Box(
        Modifier
            .size(12.dp)
            .graphicsLayer { rotationZ = rotation?.value ?: 0f }
            .clip(androidx.compose.material3.MaterialShapes.Cookie4Sided.toShape())
            .background(color),
    )
}
