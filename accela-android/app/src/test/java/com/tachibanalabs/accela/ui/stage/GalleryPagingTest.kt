package com.tachibanalabs.accela.ui.stage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GalleryPagingTest {

    @Test
    fun `wrap normalises negative and overflowing indices`() {
        assertEquals(0, GalleryPaging.wrap(0, 9))
        assertEquals(8, GalleryPaging.wrap(-1, 9))
        assertEquals(0, GalleryPaging.wrap(9, 9))
        assertEquals(3, GalleryPaging.wrap(-15, 9))
        assertEquals(0, GalleryPaging.wrap(5, 0))
    }

    @Test
    fun `virtual page count loops only with more than one photo`() {
        assertEquals(0, GalleryPaging.virtualPageCount(0))
        assertEquals(1, GalleryPaging.virtualPageCount(1))
        assertEquals(9 * GalleryPaging.LOOP_CYCLES, GalleryPaging.virtualPageCount(9))
    }

    @Test
    fun `start page sits mid range and maps back to the initial photo`() {
        val count = 9
        for (initial in 0 until count) {
            val start = GalleryPaging.startPage(initial, count)
            assertEquals(initial, GalleryPaging.wrap(start, count))
            assertTrue(start > count * 100)
            assertTrue(start < GalleryPaging.virtualPageCount(count) - count * 100)
        }
        assertEquals(0, GalleryPaging.startPage(3, 1))
    }

    @Test
    fun `swiping past the last photo wraps to the first like the arrows`() {
        val count = 4
        val last = GalleryPaging.startPage(3, count)
        assertEquals(0, GalleryPaging.wrap(last + 1, count))
        val first = GalleryPaging.startPage(0, count)
        assertEquals(3, GalleryPaging.wrap(first - 1, count))
    }

    @Test
    fun `dot taps take the shortest way round`() {
        val count = 9
        val current = GalleryPaging.startPage(8, count)
        // 8 -> 0 is one step forward, not eight steps back.
        assertEquals(current + 1, GalleryPaging.pageForIndex(current, 0, count))
        assertEquals(current - 2, GalleryPaging.pageForIndex(current, 6, count))
        assertEquals(current, GalleryPaging.pageForIndex(current, 8, count))
        val target = GalleryPaging.pageForIndex(current, 4, count)
        assertEquals(4, GalleryPaging.wrap(target, count))
    }

    @Test
    fun `swipe pages only when not zoomed`() {
        assertTrue(GalleryPaging.swipePages(1f))
        assertTrue(GalleryPaging.swipePages(1.005f))
        assertFalse(GalleryPaging.swipePages(1.4f))
    }

    @Test
    fun `held palette survives a pending or failed load for the same game`() {
        // Next photo still loading / failed: keep the previous accent (no flash to theme colour).
        assertEquals("rose" to "app1", holdLastValue("rose", "app1", null, "app1"))
        // Loaded: take the new value.
        assertEquals("teal" to "app1", holdLastValue("rose", "app1", "teal", "app1"))
        // Different game and its art failed: drop back to the theme colour.
        val (value, owner) = holdLastValue("rose", "app1", null, "app2")
        assertNull(value)
        assertEquals("app2", owner)
    }
}
