package com.tachibanalabs.accela.ui.stage

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import kotlinx.coroutines.launch

/**
 * Full-screen blurred game art behind the focus, **crossfaded** between photos.
 *
 * Flicker fix: the old single `AsyncImage` dropped to an empty painter whenever its URL changed
 * (black frame), and the Ken Burns zoom snapped the *old* image to 1.42× before the new one
 * arrived. Now each photo is its own layer stacked on top: it stays invisible until its bitmap is
 * decoded, then fades in over the previous one with its own Ken Burns ease; only once it is opaque
 * are the layers under it dropped. A failed load simply never shows (the previous art stays).
 *
 * When the game leaves altogether ([url] = null) the art dims away instead of cutting to black.
 * [glow] is read while drawing, so colour changes never recompose the backdrop.
 */
@Composable
internal fun AmbientBackdrop(url: String?, glow: () -> Color, reduced: Boolean, layerAlpha: Float) {
    val layers = remember { mutableStateListOf<BackdropLayer>() }
    // 0 = loading (invisible), 1 = fading in, 2 = opaque.
    val phases = remember { mutableStateMapOf<Long, Int>() }
    var nextId by remember { mutableLongStateOf(0L) }
    val presence = remember { Animatable(if (url != null) 1f else 0f) }
    LaunchedEffect(url == null) {
        if (url == null) {
            presence.animateTo(0f, tween(durationMillis = if (reduced) 90 else 520))
            layers.clear()
            phases.clear()
        } else {
            presence.animateTo(1f, tween(durationMillis = if (reduced) 90 else 320))
        }
    }
    LaunchedEffect(url) {
        if (url != null && layers.lastOrNull()?.url != url) {
            // Drop intermediate photos that never became visible (fast swipes) and everything
            // under the topmost opaque layer; keep whatever is currently on screen.
            val base = layers.indexOfLast { phases[it.id] == 2 }
            val keep = layers.filterIndexed { i, layer -> i >= base && (i == base || (phases[layer.id] ?: 0) > 0) }
            layers.retainAll(keep.toSet())
            phases.keys.retainAll(layers.map { it.id }.toSet())
            layers.add(BackdropLayer(nextId++, url))
        }
    }
    if (layers.isEmpty()) return
    Box(modifier = Modifier.fillMaxSize().graphicsLayer { alpha = presence.value }) {
        layers.forEach { layer ->
            key(layer.id) {
                BackdropImage(
                    url = layer.url,
                    reduced = reduced,
                    layerAlpha = layerAlpha,
                    onPhase = { phase ->
                        phases[layer.id] = phase
                        if (phase == 2) {
                            val idx = layers.indexOfFirst { it.id == layer.id }
                            if (idx > 0) {
                                val below = layers.subList(0, idx).toList()
                                layers.removeAll(below)
                                below.forEach { phases.remove(it.id) }
                            }
                        }
                    },
                )
            }
        }
        // Scrim + ambient accent glow (drawn in the draw phase so the colour animation is cheap).
        Box(
            modifier = Modifier.fillMaxSize().drawBehind {
                val accent = glow()
                drawRect(
                    Brush.verticalGradient(
                        listOf(
                            Color.Black.copy(alpha = 0.55f),
                            accent.copy(alpha = 0.34f),
                            Color.Black.copy(alpha = 0.94f),
                        ),
                    ),
                )
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(accent.copy(alpha = 0.22f), Color.Transparent),
                        center = Offset(size.width * 0.12f, size.height * 0.06f),
                        radius = size.maxDimension * 0.55f,
                    ),
                )
            },
        )
    }
}

/** Behind a 48 dp blur nothing sharper is visible: decode small, blur and blend cheaply. */
private const val BACKDROP_PX = 480

private data class BackdropLayer(val id: Long, val url: String)

@Composable
private fun BackdropImage(url: String, reduced: Boolean, layerAlpha: Float, onPhase: (Int) -> Unit) {
    val context = LocalContext.current
    val fade = remember { Animatable(0f) }
    val zoom = remember { Animatable(if (reduced) 1.26f else 1.40f) }
    var loaded by remember { mutableStateOf(false) }
    val latestOnPhase by rememberUpdatedState(onPhase)
    LaunchedEffect(loaded) {
        if (!loaded) return@LaunchedEffect
        latestOnPhase(1)
        if (!reduced) launch { zoom.animateTo(1.26f, tween(durationMillis = 2600, easing = EmphasizedDecelerate)) }
        fade.animateTo(1f, tween(durationMillis = if (reduced) 160 else 680, easing = LinearOutSlowInEasing))
        latestOnPhase(2)
    }
    AsyncImage(
        model = remember(url, context) { ImageRequest.Builder(context).data(url).size(BACKDROP_PX).build() },
        contentDescription = null,
        contentScale = ContentScale.Crop,
        onSuccess = { loaded = true },
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = fade.value * layerAlpha
                scaleX = zoom.value
                scaleY = zoom.value
            }
            .blur(48.dp, BlurredEdgeTreatment.Unbounded),
    )
}
