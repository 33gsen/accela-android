package com.tachibanalabs.accela.ui.components

import androidx.compose.ui.geometry.Rect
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
