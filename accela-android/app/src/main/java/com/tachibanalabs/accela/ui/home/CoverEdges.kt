package com.tachibanalabs.accela.ui.home

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Color as AndroidColor
import android.graphics.ComposeShader
import android.graphics.LinearGradient as AndroidLinearGradient
import android.graphics.Matrix
import android.graphics.PorterDuff
import android.graphics.Shader as AndroidShader
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Precision
import coil3.size.Scale
import coil3.toBitmap
import com.tachibanalabs.accela.ui.theme.rememberReducedMotion
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * What goes on above and below an art that doesn't fill its place: the art's own edges, spread out of focus.
 * There is nothing darker or greyer in them than the art has, so it all reads as one picture.
 */
internal class CoverEdges(val above: ImageBitmap, val below: ImageBitmap, val left: ImageBitmap, val right: ImageBitmap, val ink: MarkInk)

/** The wordmark over a cover: its own rose, or one tone when the rose would get lost. */
internal enum class MarkInk(val color: Color) {
    ROSE(Color(0xFFE07C94)),
    WINE(Color(0xFF4A1524)),
    PALE(Color(0xFFFFE6EC)),
}

/** The sums behind it (JVM-tested). */
internal object CoverEdgeMath {
    /** The small copy of the art that is read, standing or lying, and how many of its rows count as its edge. */
    const val COVER_W = 48
    const val TALL_H = 72
    const val WIDE_H = 32
    const val EDGE = 3
    const val W = 96
    const val H = 48

    /**
     * The first [EDGE] rows of [cover] ([width] wide, ARGB), upside down and blurred, as [W] x [H] pixels: the
     * last row is the cover's first one, where the two meet. The further from it, the more its colours run into each
     * other sideways: whatever touches the edge in one place must not go on as a column.
     */
    fun spread(cover: IntArray, width: Int = COVER_W): IntArray {
        val out = IntArray(W * H)
        val row = Array(3) { FloatArray(width) }
        for (y in 0 until H) {
            val down = weights(EDGE, (1f - y / (H - 1f)) * (EDGE - 1), 0.9f)
            for (x in 0 until width) for (c in 0..2) {
                var sum = 0f
                for (i in 0 until EDGE) sum += down[i] * (cover[i * width + x] shr (16 - 8 * c) and 0xFF)
                row[c][x] = sum
            }
            val run = 3f + 19f * (1f - y / (H - 1f))
            for (x in 0 until W) out[y * W + x] = weights(width, x * (width - 1f) / (W - 1f), run).let { w ->
                var argb = 0xFF
                for (c in 0..2) {
                    var sum = 0f
                    for (i in 0 until width) sum += w[i] * row[c][i]
                    argb = argb shl 8 or sum.roundToInt().coerceIn(0, 255)
                }
                argb
            }
        }
        return out
    }

    /** The same below: the first row is the cover's last one. */
    fun spreadBelow(cover: IntArray): IntArray = upsideDown(spread(upsideDown(cover, COVER_W)), W)

    /** The same beside the cover, as [H] x [W] pixels: the last column on its left, and the first on its right, is the cover's own. */
    fun spreadLeft(cover: IntArray): IntArray = turned(spread(turned(cover, COVER_W), cover.size / COVER_W), W)

    fun spreadRight(cover: IntArray): IntArray = mirrored(spreadLeft(mirrored(cover, COVER_W)), H)

    /** Rows become columns. */
    private fun turned(pixels: IntArray, width: Int): IntArray {
        val height = pixels.size / width
        return IntArray(pixels.size) { pixels[it % height * width + it / height] }
    }

    private fun mirrored(pixels: IntArray, width: Int): IntArray = IntArray(pixels.size) { pixels[it / width * width + width - 1 - it % width] }

    private fun upsideDown(pixels: IntArray, width: Int): IntArray {
        val last = pixels.size / width - 1
        return IntArray(pixels.size) { pixels[(last - it / width) * width + it % width] }
    }

    private fun weights(count: Int, at: Float, spread: Float): FloatArray {
        val raw = FloatArray(count) { val d = (it - at) / spread; exp(-0.5f * d * d) }
        val sum = raw.sum()
        return FloatArray(count) { raw[it] / sum }
    }

    /** The rose on anything dark enough for it; else whichever of the other two stands out more. */
    fun ink(luminance: Float): MarkInk {
        fun contrast(ink: MarkInk): Float {
            val a = ink.color.luminance() + 0.05f
            val b = luminance + 0.05f
            return maxOf(a, b) / minOf(a, b)
        }
        val dark = luminance < MarkInk.ROSE.color.luminance()
        return if (dark && contrast(MarkInk.ROSE) >= 3f) MarkInk.ROSE else listOf(MarkInk.WINE, MarkInk.PALE).maxBy(::contrast)
    }
}

internal object CoverEdgesRepository {
    private val known = ConcurrentHashMap<String, CoverEdges>()

    fun peek(url: String): CoverEdges? = known[url]

    suspend fun load(context: Context, url: String, tall: Boolean): CoverEdges? {
        known[url]?.let { return it }
        val height = if (tall) CoverEdgeMath.TALL_H else CoverEdgeMath.WIDE_H
        val request = ImageRequest.Builder(context)
            .data(url)
            .size(CoverEdgeMath.COVER_W, height)
            .scale(Scale.FILL)
            .precision(Precision.EXACT)
            .allowHardware(false)
            .build()
        val image = (context.imageLoader.execute(request) as? SuccessResult)?.image ?: return null
        return withContext(Dispatchers.Default) {
            val cover = IntArray(CoverEdgeMath.COVER_W * height)
            image.toBitmap(CoverEdgeMath.COVER_W, height, Bitmap.Config.ARGB_8888)
                .getPixels(cover, 0, CoverEdgeMath.COVER_W, 0, 0, CoverEdgeMath.COVER_W, height)
            val above = CoverEdgeMath.spread(cover)
            // Where the wordmark is: the left half.
            var light = 0f
            for (y in 0 until CoverEdgeMath.H) for (x in 0 until CoverEdgeMath.W / 2) light += Color(above[y * CoverEdgeMath.W + x]).luminance()
            CoverEdges(
                above = picture(above),
                below = picture(CoverEdgeMath.spreadBelow(cover)),
                left = picture(CoverEdgeMath.spreadLeft(cover), CoverEdgeMath.H, CoverEdgeMath.W),
                right = picture(CoverEdgeMath.spreadRight(cover), CoverEdgeMath.H, CoverEdgeMath.W),
                ink = CoverEdgeMath.ink(light / (CoverEdgeMath.H * CoverEdgeMath.W / 2)),
            ).also { known[url] = it }
        }
    }

    private fun picture(pixels: IntArray, width: Int = CoverEdgeMath.W, height: Int = CoverEdgeMath.H): ImageBitmap =
        Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888).asImageBitmap()
}

@Composable
internal fun rememberCoverEdges(url: String?, tall: Boolean): CoverEdges? {
    val context = LocalContext.current
    var edges by remember(url) { mutableStateOf(url?.let(CoverEdgesRepository::peek)) }
    LaunchedEffect(url) { if (edges == null && url != null) edges = CoverEdgesRepository.load(context, url, tall) }
    return edges
}

/** The side of a [SpreadEdge] that lies over its cover. */
internal enum class SeamSide { TOP, BOTTOM, LEFT, RIGHT }

/**
 * One of the [CoverEdges], drawn over the end of its cover: it comes in along the first [seam] of its [side].
 * One pass with one shader. Fading the cover itself into it takes a buffer as large as the cover, on every
 * frame it moves.
 */
@Composable
internal fun SpreadEdge(image: ImageBitmap?, side: SeamSide, seam: Dp, modifier: Modifier, colorFilter: ColorFilter? = null, slow: Boolean = false) {
    val shown by animateFloatAsState(if (image == null) 0f else 1f, if (rememberReducedMotion()) snap() else tween(320), label = "cover-edge")
    val seamPx = with(LocalDensity.current) { seam.toPx() }
    val brush = remember(image, side, seamPx, slow) { image?.let { EdgeBrush(it, side, seamPx, slow) } }
    Canvas(modifier) { if (brush != null) drawRect(brush, alpha = shown, colorFilter = colorFilter) }
}

private class EdgeBrush(private val image: ImageBitmap, private val side: SeamSide, private val seam: Float, private val slow: Boolean) : ShaderBrush() {
    override fun createShader(size: Size): Shader {
        val picture = BitmapShader(image.asAndroidBitmap(), AndroidShader.TileMode.CLAMP, AndroidShader.TileMode.CLAMP)
        picture.setLocalMatrix(Matrix().apply { setScale(size.width / image.width, size.height / image.height) })
        val (x0, y0, x1, y1) = when (side) {
            SeamSide.TOP -> floatArrayOf(0f, 0f, 0f, seam)
            SeamSide.BOTTOM -> floatArrayOf(0f, size.height, 0f, size.height - seam)
            SeamSide.LEFT -> floatArrayOf(0f, 0f, seam, 0f)
            SeamSide.RIGHT -> floatArrayOf(size.width, 0f, size.width - seam, 0f)
        }
        val solid = AndroidColor.BLACK
        val coming = AndroidLinearGradient(
            x0, y0, x1, y1,
            // Slow: whoever is on a wide art is often cut by its lower edge.
            if (slow) intArrayOf(0, AndroidColor.argb(97, 0, 0, 0), solid) else intArrayOf(0, solid),
            if (slow) floatArrayOf(0f, 0.55f, 1f) else null,
            AndroidShader.TileMode.CLAMP,
        )
        return ComposeShader(picture, coming, PorterDuff.Mode.DST_IN)
    }
}
