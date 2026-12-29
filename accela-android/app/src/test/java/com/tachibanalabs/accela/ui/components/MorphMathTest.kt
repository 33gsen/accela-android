package com.tachibanalabs.accela.ui.components

import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.VectorConverter
import androidx.compose.ui.geometry.Rect
import com.tachibanalabs.accela.ui.theme.AccelaMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MorphMathTest {
    private val eps = 1e-3f

    @Test
    fun `container transform starts at the card and ends full`() {
        val origin = Rect(40f, 600f, 340f, 770f)
        val full = Rect(0f, 0f, 1080f, 2400f)
        assertEquals(origin, ContainerTransformMath.rectAt(origin, full, 0f))
        assertEquals(full, ContainerTransformMath.rectAt(origin, full, 1f))
        val mid = ContainerTransformMath.rectAt(origin, full, 0.5f)
        assertEquals(20f, mid.left, eps)
        assertEquals(300f, mid.top, eps)
    }

    @Test
    fun `content fades in only after the container has grown`() {
        assertEquals(0f, ContainerTransformMath.contentAlpha(0f), eps)
        assertEquals(0f, ContainerTransformMath.contentAlpha(0.25f), eps)
        assertEquals(1f, ContainerTransformMath.contentAlpha(0.8f), eps)
        assertEquals(1f, ContainerTransformMath.contentAlpha(1.2f), eps)
    }

    @Test
    fun `the container is gone where the card is and solid before its content shows`() {
        assertEquals(0f, ContainerTransformMath.containerAlpha(0f), eps)
        assertEquals(1f, ContainerTransformMath.containerAlpha(0.2f), eps)
        assertEquals(0f, ContainerTransformMath.contentAlpha(0.2f), eps)
        assertEquals(1f, ContainerTransformMath.containerAlpha(1f), eps)
    }

    @Test
    fun `out of a card the page covers its window all the way and lands exactly`() {
        val hosts = listOf(
            // Phone portrait, wide card.
            Rect(53f, 595f, 520f, 915f) to Rect(0f, 0f, 1080f, 2340f),
            // Phone portrait, Library spotlight: nearly as wide as the screen and very short.
            Rect(48f, 420f, 1032f, 880f) to Rect(0f, 0f, 1080f, 2340f),
            // Thor landscape, card a little taller than the screen's shape.
            Rect(56f, 324f, 640f, 684f) to Rect(0f, 0f, 1920f, 1080f),
        )
        for ((origin, full) in hosts) {
            for (i in 0..100) {
                val p = i / 100f
                val window = ContainerTransformMath.rectAt(origin, full, p)
                val at = ContainerTransformMath.pageAt(window, full, p, fromCard = true)
                assertTrue("left at $p", at.left <= window.left + 0.01f)
                assertTrue("right at $p", at.left + full.width * at.scale >= window.right - 0.01f)
                assertEquals(window.top, at.top, eps)
                assertTrue("bottom at $p", at.top + full.height * at.scale >= window.bottom - 0.01f)
            }
            assertEquals(PagePlacement(1f, 0f, 0f), ContainerTransformMath.pageAt(full, full, 1f, fromCard = true))
            assertEquals(PagePlacement(1f, 0f, 0f), ContainerTransformMath.pageAt(full, full, 1f, fromCard = false))
        }
    }

    @Test
    fun `on the way back the card is alone before the spring slows down`() {
        val motion = AccelaMotion.settleBack.vectorize(Float.VectorConverter)
        val from = AnimationVector1D(1f)
        val to = AnimationVector1D(0f)
        val still = AnimationVector1D(0f)
        val end = motion.getDurationNanos(from, to, still)
        assertEquals(0f, ContainerTransformMath.pageAlpha(motion.getValueFromNanos(end / 2, from, to, still).value), eps)
        assertEquals(1f, ContainerTransformMath.pageAlpha(1f), eps)
        assertEquals(0f, ContainerTransformMath.pageAlpha(0f), eps)
    }

    @Test
    fun `morph springs end on the target without passing it`() {
        for (spec in listOf(AccelaMotion.settle, AccelaMotion.settleBack)) {
            val motion = spec.vectorize(Float.VectorConverter)
            val end = motion.getDurationNanos(AnimationVector1D(0f), AnimationVector1D(1f), AnimationVector1D(0f))
            val values = (0..60).map { motion.getValueFromNanos(end * it / 60, AnimationVector1D(0f), AnimationVector1D(1f), AnimationVector1D(0f)).value }
            assertTrue(values.zipWithNext().all { (a, b) -> b >= a - 1e-4f })
            assertTrue("max ${values.max()}", values.max() <= 1f + 1e-4f)
            assertTrue("last frame jumps by ${1f - values.last()}", 1f - values.last() < 0.002f)
            assertTrue("${end / 1_000_000} ms", end < 700_000_000L)
        }
    }

    @Test
    fun `fallback origin is centred inside the host`() {
        val full = Rect(0f, 0f, 1000f, 2000f)
        val o = ContainerTransformMath.fallbackOrigin(full)
        assertEquals(full.center, o.center)
        assertTrue(o.width < full.width && o.height < full.height)
    }

    @Test
    fun `collapse shrinks, fades and scales monotonically`() {
        assertEquals(300, CollapseMath.height(300, 0f))
        assertEquals(150, CollapseMath.height(300, 0.5f))
        assertEquals(0, CollapseMath.height(300, 1f))
        assertEquals(0, CollapseMath.height(300, 3f))
        assertEquals(1f, CollapseMath.alpha(0f), eps)
        assertEquals(0f, CollapseMath.alpha(0.7f), eps)
        assertEquals(0.86f, CollapseMath.scale(1f), eps)
    }

    @Test
    fun `labels become sentence case but keep acronyms and brands`() {
        assertEquals("Destination", LabelCase.sentence("DESTINATION"))
        assertEquals("Mixed Case stays", LabelCase.sentence("Mixed Case stays"))
        val api = LabelCase.sentence("API KEY")
        assertTrue(api, api.startsWith("API"))
        val hub = LabelCase.sentence("HUBCAP ACCOUNT")
        assertTrue(hub, hub.startsWith("Hubcap"))
    }
}
