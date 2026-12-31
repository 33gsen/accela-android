package com.tachibanalabs.accela.ui.stage

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import java.util.Collections
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Full-screen blurred game art behind the focus, **crossfaded** between photos.
 *
 * Each photo is its own layer: it stays invisible until its picture is ready, then fades in over the
 * previous one with its own Ken Burns ease; only once it is opaque are the layers under it dropped. A
 * failed load simply never shows (the previous art stays). When the game leaves altogether ([url] = null)
 * the art dims away instead of cutting to black.
 *
 * The photo is blurred **once**, small, off the main thread ([BackdropPictures]). Blurring what is on screen
 * instead would keep the GPU busy with the whole window on every frame of everything that moves over it.
 * [glow] is read while drawing, so colour changes never recompose the backdrop.
 */
@Composable
internal fun AmbientBackdrop(url: String?, glow: () -> Color, reduced: Boolean) {
    val layers = remember { mutableStateListOf<BackdropLayer>() }
    val presence = remember { Animatable(if (url != null) 1f else 0f) }
    var window by remember { mutableStateOf(IntSize.Zero) }
    LaunchedEffect(url == null) {
        if (url == null) {
            presence.animateTo(0f, tween(durationMillis = if (reduced) 90 else 520))
            layers.clear()
        } else {
            presence.animateTo(1f, tween(durationMillis = if (reduced) 90 else 320))
        }
    }
    LaunchedEffect(url) {
        if (url != null && layers.lastOrNull()?.url != url) {
            // Photos that never became visible (fast swipes) go; what is on screen stays.
            layers.retainAll { it.fade.value > 0f }
            layers.add(BackdropLayer(url, reduced))
        }
    }
    layers.forEach { layer ->
        key(layer) {
            BackdropRun(layer, window, reduced) {
                val at = layers.indexOf(layer)
                if (at > 0) layers.removeRange(0, at)
            }
        }
    }
    val background = MaterialTheme.colorScheme.background
    Canvas(
        Modifier
            .fillMaxSize()
            .onSizeChanged { window = it }
            .graphicsLayer { alpha = presence.value },
    ) {
        if (layers.isEmpty()) return@Canvas
        layers.forEach { draw(it) }
        // The photos are dimmed together, not one by one. Dimmed on its own a photo never covers the one
        // under it, and dropping that one at the end of the fade made the colour jump.
        drawRect(background, alpha = DIM)
        val accent = glow()
        drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.55f), accent.copy(alpha = 0.34f), Color.Black.copy(alpha = 0.94f))))
        drawRect(
            Brush.radialGradient(
                colors = listOf(accent.copy(alpha = 0.22f), Color.Transparent),
                center = Offset(size.width * 0.12f, size.height * 0.06f),
                radius = size.maxDimension * 0.55f,
            ),
        )
    }
}

private fun DrawScope.draw(layer: BackdropLayer) {
    val picture = layer.picture ?: return
    val alpha = layer.fade.value
    if (alpha <= 0f) return
    val zoom = layer.zoom.value
    val width = (size.width * zoom).roundToInt()
    val height = (size.height * zoom).roundToInt()
    drawImage(
        picture,
        dstOffset = IntOffset(((size.width - width) / 2f).roundToInt(), ((size.height - height) / 2f).roundToInt()),
        dstSize = IntSize(width, height),
        alpha = alpha,
    )
}

@Stable
private class BackdropLayer(val url: String, reduced: Boolean) {
    var picture by mutableStateOf<ImageBitmap?>(null)
    val fade = Animatable(0f)
    val zoom = Animatable(if (reduced) NEAR else FAR)
}

/** How much of the page's own colour lies over the photos. */
private const val DIM = 0.32f

private const val FAR = 1.40f
private const val NEAR = 1.26f

/** Gets the picture of [layer], then brings it in; [onOpaque] once nothing under it shows. */
@Composable
private fun BackdropRun(layer: BackdropLayer, window: IntSize, reduced: Boolean, onOpaque: () -> Unit) {
    val context = LocalContext.current
    val blur = with(LocalDensity.current) { 48.dp.toPx() }
    val opaque by rememberUpdatedState(onOpaque)
    LaunchedEffect(window) {
        if (window.width > 0 && window.height > 0) BackdropPictures.load(context, layer.url, window, blur)?.let { layer.picture = it }
    }
    val ready = layer.picture != null
    LaunchedEffect(ready) {
        if (!ready) return@LaunchedEffect
        if (!reduced) launch { layer.zoom.animateTo(NEAR, tween(durationMillis = 2600, easing = EmphasizedDecelerate)) }
        layer.fade.animateTo(1f, tween(durationMillis = if (reduced) 160 else 900, easing = FastOutSlowInEasing))
        opaque()
    }
}

/** Photos cut to a window and out of focus, an eighth of its size: enlarged, nobody can tell. */
internal object BackdropPictures {
    private const val SMALLER = 8
    private const val DECODE_PX = 480
    private const val KEPT = 12

    private data class Key(val url: String, val width: Int, val height: Int)

    private val known: MutableMap<Key, ImageBitmap> = Collections.synchronizedMap(
        object : LinkedHashMap<Key, ImageBitmap>(KEPT, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, ImageBitmap>) = size > KEPT
        },
    )

    /** Null when the photo can't be had. */
    suspend fun load(context: Context, url: String, window: IntSize, blurPx: Float): ImageBitmap? {
        val key = Key(url, max(1, window.width / SMALLER), max(1, window.height / SMALLER))
        known[key]?.let { return it }
        val request = ImageRequest.Builder(context).data(url).size(DECODE_PX).allowHardware(false).build()
        val image = (context.imageLoader.execute(request) as? SuccessResult)?.image ?: return null
        return withContext(Dispatchers.Default) {
            val photo = image.toBitmap()
            val cut = BlurMath.cover(photo.width, photo.height, key.width, key.height)
            val small = Bitmap.createBitmap(key.width, key.height, Bitmap.Config.ARGB_8888)
            android.graphics.Canvas(small).drawBitmap(
                photo,
                android.graphics.Rect(cut.left, cut.top, cut.right, cut.bottom),
                android.graphics.Rect(0, 0, key.width, key.height),
                android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG),
            )
            val pixels = IntArray(key.width * key.height)
            small.getPixels(pixels, 0, key.width, 0, 0, key.width, key.height)
            BlurMath.blur(pixels, key.width, key.height, BlurMath.sigma(blurPx) / SMALLER)
            small.setPixels(pixels, 0, key.width, 0, 0, key.width, key.height)
            // Uploaded now, not by the first frame that shows it.
            small.prepareToDraw()
            small.asImageBitmap().also { known[key] = it }
        }
    }
}

/** The sums behind it (JVM-tested). */
internal object BlurMath {
    class Cut(val left: Int, val top: Int, val right: Int, val bottom: Int)

    /** How far a blur radius spreads, as Android's own effect counts it. */
    fun sigma(radius: Float): Float = if (radius > 0f) 0.57735f * radius + 0.5f else 0f

    /** The middle of a [width] x [height] photo with the shape of [toWidth] x [toHeight]. */
    fun cover(width: Int, height: Int, toWidth: Int, toHeight: Int): Cut {
        val scale = max(toWidth / width.toFloat(), toHeight / height.toFloat())
        val w = (toWidth / scale).roundToInt().coerceIn(1, width)
        val h = (toHeight / scale).roundToInt().coerceIn(1, height)
        return Cut((width - w) / 2, (height - h) / 2, (width - w) / 2 + w, (height - h) / 2 + h)
    }

    /** Opaque [pixels] out of focus, in place: three running averages come within 3% of a Gaussian. */
    fun blur(pixels: IntArray, width: Int, height: Int, sigma: Float) {
        val radius = ((sqrt(4f * sigma * sigma + 1f) - 1f) / 2f).roundToInt()
        if (radius < 1) return
        val other = IntArray(pixels.size)
        repeat(3) {
            average(pixels, other, width, height, radius)
            average(other, pixels, height, width, radius)
        }
    }

    /** Averages every row, and writes it down as a column. */
    private fun average(from: IntArray, to: IntArray, width: Int, height: Int, radius: Int) {
        val count = 2 * radius + 1
        for (y in 0 until height) {
            val row = y * width
            fun at(x: Int) = from[row + x.coerceIn(0, width - 1)]
            var r = 0
            var g = 0
            var b = 0
            for (x in -radius..radius) at(x).let { r += it shr 16 and 0xFF; g += it shr 8 and 0xFF; b += it and 0xFF }
            for (x in 0 until width) {
                to[x * height + y] = 0xFF shl 24 or ((r + radius) / count shl 16) or ((g + radius) / count shl 8) or (b + radius) / count
                val gone = at(x - radius)
                val next = at(x + radius + 1)
                r += (next shr 16 and 0xFF) - (gone shr 16 and 0xFF)
                g += (next shr 8 and 0xFF) - (gone shr 8 and 0xFF)
                b += (next and 0xFF) - (gone and 0xFF)
            }
        }
    }
}
