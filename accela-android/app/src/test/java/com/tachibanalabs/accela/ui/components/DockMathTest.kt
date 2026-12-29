package com.tachibanalabs.accela.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DockMathTest {
    private val eps = 1e-4f

    @Test
    fun `pager position is clamped to the tab range`() {
        assertEquals(1.25f, DockMath.position(1, 0.25f, 4), eps)
        assertEquals(0f, DockMath.position(0, -0.4f, 4), eps)
        assertEquals(3f, DockMath.position(3, 0.4f, 4), eps)
    }

    @Test
    fun `finger offsets map to slots and continuous positions`() {
        assertEquals(0, DockMath.indexAt(10f, 400f, 4))
        assertEquals(2, DockMath.indexAt(250f, 400f, 4))
        assertEquals(3, DockMath.indexAt(999f, 400f, 4))
        assertEquals(0, DockMath.indexAt(-5f, 400f, 4))
        // Slot centres map to whole numbers.
        assertEquals(1f, DockMath.positionAt(150f, 400f, 4), eps)
        assertEquals(1.5f, DockMath.positionAt(200f, 400f, 4), eps)
        assertEquals(0, DockMath.indexAt(10f, 0f, 4))
    }

    @Test
    fun `crossing a midpoint is one tick`() {
        assertFalse(DockMath.crossedTab(1.1f, 1.4f, 4))
        assertTrue(DockMath.crossedTab(1.4f, 1.6f, 4))
        assertEquals(2, DockMath.nearest(1.6f, 4))
    }

    @Test
    fun `pager target splits into page and a fraction within half a page`() {
        assertEquals(2 to -0.4f, DockMath.pagerTarget(1.6f, 4).let { it.first to (Math.round(it.second * 10) / 10f) })
        val (page, fraction) = DockMath.pagerTarget(0.2f, 4)
        assertEquals(0, page)
        assertEquals(0.2f, fraction, eps)
    }

    @Test
    fun `pill stretches mid travel and rests at tabs`() {
        assertEquals(1f, DockMath.stretch(2f), eps)
        assertEquals(1.22f, DockMath.stretch(1.5f), eps)
        assertEquals(0.9f, DockMath.squash(1.5f), eps)
        assertEquals(1f, DockMath.emphasis(2, 2f), eps)
        assertEquals(0.5f, DockMath.emphasis(2, 1.5f), eps)
        assertEquals(0f, DockMath.emphasis(0, 3f), eps)
        assertEquals(1f, DockMath.pageDistance(0, 2, 0f), eps)
        assertEquals(0.3f, DockMath.pageDistance(1, 1, 0.3f), eps)
    }

    @Test
    fun `frosted blur only where supported and not reduced`() {
        assertEquals(DockSurfaceMode.FrostedBlur, DockSurfaceMode.resolve(36, reduceDynamicBlur = false))
        assertEquals(DockSurfaceMode.FrostedBlur, DockSurfaceMode.resolve(31, reduceDynamicBlur = false))
        assertEquals(DockSurfaceMode.TonalScrim, DockSurfaceMode.resolve(30, reduceDynamicBlur = false))
        assertEquals(DockSurfaceMode.TonalScrim, DockSurfaceMode.resolve(28, reduceDynamicBlur = false))
        assertEquals(DockSurfaceMode.TonalScrim, DockSurfaceMode.resolve(36, reduceDynamicBlur = true))
    }

    @Test
    fun `tab swipe locks for routes, page locks, keyboard and dock scrubbing`() {
        assertTrue(TabSwipePolicy.enabled(secondaryRouteOpen = false, pageLocks = 0, imeVisible = false, dockScrubbing = false))
        assertFalse(TabSwipePolicy.enabled(secondaryRouteOpen = true, pageLocks = 0, imeVisible = false, dockScrubbing = false))
        assertFalse(TabSwipePolicy.enabled(secondaryRouteOpen = false, pageLocks = 1, imeVisible = false, dockScrubbing = false))
        assertFalse(TabSwipePolicy.enabled(secondaryRouteOpen = false, pageLocks = 0, imeVisible = true, dockScrubbing = false))
        assertFalse(TabSwipePolicy.enabled(secondaryRouteOpen = false, pageLocks = 0, imeVisible = false, dockScrubbing = true))
    }

    @Test
    fun `a dock item is lit under the pill and off one tab away`() {
        assertEquals(1f, DockMath.lit(2, 2f), 1e-3f)
        assertEquals(0f, DockMath.lit(1, 2f), 1e-3f)
        assertEquals(0.5f, DockMath.lit(1, 1.5f), 1e-3f)
        assertEquals("two neighbours always add up to one", 1f, DockMath.lit(1, 1.3f) + DockMath.lit(2, 1.3f), 1e-3f)
    }
}
