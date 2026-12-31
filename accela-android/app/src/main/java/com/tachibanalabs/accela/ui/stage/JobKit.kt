@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package com.tachibanalabs.accela.ui.stage

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Context
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.tachibanalabs.accela.ui.components.ScrollCenteredColumn
import com.tachibanalabs.accela.ui.components.pressScale
import com.tachibanalabs.accela.ui.components.surfaceVisible
import com.tachibanalabs.accela.ui.theme.AccelaHaptic
import com.tachibanalabs.accela.ui.theme.AccelaMotion
import com.tachibanalabs.accela.ui.theme.LocalAccelaHaptics
import com.tachibanalabs.accela.ui.theme.PillShape
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion
import kotlinx.coroutines.delay

/* Pieces shared by the job scenes (depots, processing, success, error), wherever they are shown. */

/** Steam header for a job's game (cover continuity from the detail into the job workspace). */
internal fun steamHeaderOf(appId: String?): String? =
    appId?.trim()?.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
        ?.let { "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/$it/header.jpg" }

internal data class JobAction(
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
    val haptic: AccelaHaptic = AccelaHaptic.Tap,
    val enabled: Boolean = true,
)

// ---------------------------------------------------------------------------------------------
// Frames
// ---------------------------------------------------------------------------------------------

/**
 * A second-screen scene fills the display exactly: [content] gets the full height to distribute
 * with weights. [textHeight] is what the text and controls take at normal size: larger text takes
 * its room from the art first (down to [artMin]), and only then does the scene scroll.
 */
@Composable
internal fun StageFill(textHeight: Dp, artMin: Dp = 110.dp, content: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val needed = artMin + textHeight * LocalDensity.current.fontScale.coerceAtLeast(1f)
        val height = maxOf(maxHeight, needed)
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Column(modifier = Modifier.fillMaxWidth().height(height), content = content)
        }
    }
}

/** Shape of the art beside a job's info. The cover has the game's name drawn on it, so its frame is never another shape. */
internal enum class JobArt(val ratio: Float) {
    /** Steam's lying cover. */
    HEADER(460f / 215f),

    /** No cover at all: Lain. */
    LAIN(1.47f),
}

internal fun posterRequest(context: Context, url: String): ImageRequest =
    ImageRequest.Builder(context).data(url).memoryCacheKey(url).size(600, 900).crossfade(false).build()

/** Main-display job scenes: art beside the info (landscape, Thor main) or above it (phone portrait). */
@Composable
internal fun JobFrame(panorama: Boolean, shape: JobArt = JobArt.HEADER, art: @Composable (Modifier) -> Unit, info: @Composable () -> Unit) {
    if (panorama) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val gap = 28.dp
            val width = minOf((maxWidth - gap) * 0.48f, maxHeight * shape.ratio)
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                art(Modifier.size(width, width / shape.ratio))
                ScrollCenteredColumn(modifier = Modifier.weight(1f).fillMaxHeight()) { info() }
            }
        }
    } else {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val width = when (shape) {
                JobArt.HEADER -> maxWidth
                JobArt.LAIN -> minOf(maxWidth, (maxHeight * 0.38f).coerceAtLeast(150.dp) * shape.ratio)
            }
            ScrollCenteredColumn(modifier = Modifier.fillMaxSize()) {
                art(Modifier.align(Alignment.CenterHorizontally).size(width, width / shape.ratio))
                Spacer(Modifier.height(24.dp))
                info()
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Lain: the orb (ring + art) and the badge it folds into on the second screen
// ---------------------------------------------------------------------------------------------

/** What the ring around Lain says. */
internal sealed interface OrbRing {
    /** Moving, amount unknown. */
    data object Busy : OrbRing

    /** [fraction] is read while drawing: a tick redraws the ring, nothing else. */
    class Progress(val still: Boolean = false, val fraction: () -> Float) : OrbRing

    /** Frozen where the job stopped (null: it never got going). */
    data class Stopped(val at: Float?) : OrbRing
}

/** Lain inside an expressive wavy progress ring: the living part of a job on the second screen. */
@Composable
internal fun LainOrb(gifRes: Int, ring: OrbRing, tint: Color, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val reduced = rememberReducedMotion()
    val stroke = remember(density) { with(density) { Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round) } }
    val track = tint.copy(alpha = 0.18f)
    val wavelength = 26.dp
    Box(modifier = modifier.stageShared(ORB_KEY, CircleShape, zIndex = 2f, contentScale = ContentScale.Fit), contentAlignment = Alignment.Center) {
        val fill = Modifier.fillMaxSize()
        when (ring) {
            OrbRing.Busy -> CircularWavyProgressIndicator(
                modifier = fill, color = tint, trackColor = track, stroke = stroke, trackStroke = stroke, wavelength = wavelength,
            )
            is OrbRing.Progress -> CircularWavyProgressIndicator(
                progress = ring.fraction,
                modifier = fill,
                color = tint,
                trackColor = track,
                stroke = stroke,
                trackStroke = stroke,
                amplitude = { if (ring.still || reduced || it >= 0.97f) 0f else 1f },
                wavelength = wavelength,
                waveSpeed = if (reduced || !surfaceVisible()) 0.dp else wavelength / 2,
            )
            is OrbRing.Stopped -> CircularWavyProgressIndicator(
                progress = { ring.at ?: 0f },
                modifier = fill,
                color = tint,
                trackColor = track,
                stroke = stroke,
                trackStroke = stroke,
                amplitude = { 0f },
                wavelength = wavelength,
                waveSpeed = 0.dp,
            )
        }
        LainDisc(gifRes = gifRes, tint = tint, shape = CircleShape, modifier = Modifier.fillMaxSize().padding(18.dp))
    }
}

/** Lain art on a dark disc faintly lit by the game's colour (her black hair reads against it). */
@Composable
private fun LainDisc(gifRes: Int, tint: Color, shape: Shape, modifier: Modifier, light: Float = 0.22f) {
    val reduced = rememberReducedMotion()
    Box(modifier = modifier.clip(shape).background(tint.copy(alpha = light).compositeOver(Color.Black))) {
        Crossfade(targetState = gifRes, animationSpec = if (reduced) snap() else tween(420), label = "orb-art") { res ->
            StageLain(gifRes = res, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

/** Lain seated in an M3E cookie; [done] pops a check out of it. */
@Composable
internal fun LainBadge(gifRes: Int, ctx: StageContext, size: Dp, done: Boolean, modifier: Modifier = Modifier) {
    val reduced = rememberReducedMotion()
    val pop = remember { Animatable(if (reduced || !done) 1f else 0f) }
    LaunchedEffect(done) {
        if (done && !reduced) {
            // Let the ring finish travelling into the badge first.
            delay(280)
            pop.animateTo(1f, AccelaMotion.pop)
        }
    }
    val cookie = MaterialShapes.Cookie9Sided.toShape()
    val sunny = MaterialShapes.Sunny.toShape()
    Box(modifier = modifier.size(size).stageShared(ORB_KEY, shape = null, zIndex = 2f, contentScale = ContentScale.Fit)) {
        // Brighter than the orb: it has to stand out from whatever photo is behind it.
        LainDisc(gifRes = gifRes, tint = ctx.colors.accent, shape = cookie, modifier = Modifier.fillMaxSize(), light = 0.55f)
        if (done) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(size * 0.44f)
                    .graphicsLayer {
                        scaleX = pop.value
                        scaleY = pop.value
                        rotationZ = (1f - pop.value) * -90f
                    }
                    .clip(sunny)
                    .background(ctx.colors.accent),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Check, contentDescription = null, tint = ctx.colors.onAccent, modifier = Modifier.size(size * 0.24f))
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Text + chips
// ---------------------------------------------------------------------------------------------

@Composable
internal fun JobTitle(text: String, gameKey: String?, size: Int = 30, lines: Int = 2, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineLarge.copy(fontSize = size.sp, lineHeight = (size + 4).sp, letterSpacing = (-0.5).sp),
        fontWeight = FontWeight.ExtraBold,
        color = MaterialTheme.colorScheme.onBackground,
        maxLines = lines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.stageShared(titleKey(gameKey), shape = null, zIndex = 1f, contentScale = ContentScale.Fit),
    )
}

@Composable
internal fun ChipRow(status: FocusStatusView?, accent: Color, extra: List<String>, mono: String? = null) {
    if (status == null && extra.isEmpty() && mono == null) return
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        status?.let { StatusChip(it, accent) }
        extra.forEach { QuietChip(it) }
        mono?.let { QuietChip(it, mono = true) }
    }
}

@Composable
internal fun QuietChip(label: String, modifier: Modifier = Modifier, mono: Boolean = false) {
    val c = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = PillShape,
        color = c.surfaceContainerHigh.copy(alpha = 0.42f),
        border = BorderStroke(1.dp, c.outlineVariant.copy(alpha = 0.6f)),
        contentColor = c.onSurfaceVariant,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontFeatureSettings = "tnum",
                fontFamily = if (mono) FontFamily.Monospace else MaterialTheme.typography.labelLarge.fontFamily,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Actions
// ---------------------------------------------------------------------------------------------

/** Outer corners round, inner corners tight: the shape language of every connected group here. */
internal fun connectedShape(index: Int, last: Int, outer: Dp = 26.dp, inner: Dp = 8.dp): Shape =
    RoundedCornerShape(
        topStart = if (index == 0) outer else inner,
        bottomStart = if (index == 0) outer else inner,
        topEnd = if (index == last) outer else inner,
        bottomEnd = if (index == last) outer else inner,
    )

/** Accent primary pill. */
@Composable
private fun JobPrimary(action: JobAction, colors: StageColors, modifier: Modifier) {
    val haptics = LocalAccelaHaptics.current
    val source = remember { MutableInteractionSource() }
    Button(
        onClick = {
            haptics.perform(action.haptic)
            action.onClick()
        },
        enabled = action.enabled,
        modifier = modifier.heightIn(min = 56.dp).pressScale(source),
        interactionSource = source,
        shapes = ButtonDefaults.shapes(),
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.accent,
            contentColor = colors.onAccent,
            disabledContainerColor = colors.accent.copy(alpha = 0.28f),
            disabledContentColor = MaterialTheme.colorScheme.onSurface,
        ),
        contentPadding = PaddingValues(horizontal = 18.dp),
    ) {
        Icon(action.icon, contentDescription = null, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(8.dp))
        Text(action.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** M3E connected button group; each part squeezes on press. */
@Composable
private fun JobActionGroup(actions: List<JobAction>, modifier: Modifier = Modifier, height: Dp = 52.dp) {
    if (actions.isEmpty()) return
    val c = MaterialTheme.colorScheme
    val haptics = LocalAccelaHaptics.current
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        actions.forEachIndexed { i, action ->
            val source = remember { MutableInteractionSource() }
            FilledTonalButton(
                onClick = {
                    haptics.perform(action.haptic)
                    action.onClick()
                },
                modifier = Modifier.weight(1f).heightIn(min = height).pressScale(source),
                interactionSource = source,
                shape = connectedShape(i, actions.lastIndex),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = c.surfaceContainerHighest.copy(alpha = 0.82f),
                    contentColor = c.onSurface,
                ),
                contentPadding = PaddingValues(horizontal = 8.dp),
            ) {
                Icon(action.icon, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(action.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Primary + secondary actions: one row where they fit at a readable size, stacked otherwise. */
@Composable
internal fun JobActions(primary: JobAction?, secondary: List<JobAction>, colors: StageColors, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val roomy = maxWidth >= 460.dp && LocalDensity.current.fontScale <= (if ((primary?.label?.length ?: 0) > 14) 1.15f else 1.3f) && secondary.size <= 2
        if (primary != null && roomy && secondary.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                JobPrimary(primary, colors, Modifier.weight(1f))
                JobActionGroup(secondary, Modifier.weight(if (secondary.size == 1) 0.6f else 1.1f), height = 56.dp)
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                primary?.let { JobPrimary(it, colors, Modifier.fillMaxWidth()) }
                JobActionGroup(secondary, Modifier.fillMaxWidth())
            }
        }
    }
}
