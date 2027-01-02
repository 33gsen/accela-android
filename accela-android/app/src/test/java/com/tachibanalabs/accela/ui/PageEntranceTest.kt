package com.tachibanalabs.accela.ui

import androidx.compose.ui.geometry.Rect
import com.tachibanalabs.accela.ui.components.EntranceMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageEntranceTest {
    @Test
    fun `things arrive one after the other and everything ends in place`() {
        val middle = (0..6).map { EntranceMath.fill(0.4f, it) }
        assertEquals(middle.sortedDescending(), middle)
        assertTrue(middle.first() > middle[2])
        (0..20).forEach { order ->
            assertEquals(0f, EntranceMath.fill(0f, order), 0f)
            assertEquals(1f, EntranceMath.fill(1f, order), 0.001f)
        }
    }

    @Test
    fun `the art is whole on the card and gone on the page`() {
        listOf(true, false).forEach { bleeds ->
            assertEquals(1f, EntranceMath.artAlpha(EntranceMath.settling(0f, bleeds)), 0f)
            assertEquals(0f, EntranceMath.artAlpha(EntranceMath.settling(1f, bleeds)), 0f)
        }
    }

    @Test
    fun `nothing goes out of focus or lets go before the window is full`() {
        (0..100).map { it / 100f }.filter { EntranceMath.window(it) < 1f }.forEach { p ->
            assertEquals("at $p", 0f, EntranceMath.settling(p, bleeds = false), 0f)
        }
        // The softest copy is the one that lets the page through: the sharp art never shows over it.
        (0..100).map { it / 100f }.filter { EntranceMath.artAlpha(it) < 0.9f }.forEach { s ->
            assertTrue("at $s", EntranceMath.softerAlpha(s) > 0.9f)
        }
    }

    @Test
    fun `the screen's own art waits for the page to be there before it grows`() {
        (0..100).map { it / 100f }.filter { EntranceMath.bleedGrowth(it) > 0.01f }.forEach { p ->
            assertTrue("at $p", EntranceMath.bleedAlpha(p) > 0.95f)
        }
        val window = Rect(0f, 0f, 390f, 850f)
        val art = Rect(0f, 0f, 390f, 740f)
        assertEquals(art, EntranceMath.grown(art, window, 0f))
        val end = EntranceMath.grown(art, window, 1f)
        assertTrue(end.left <= 0f && end.top <= 0f && end.right >= 390f && end.bottom >= 850f)
        assertEquals(art.width / art.height, end.width / end.height, 0.001f)
    }

    @Test
    fun `the name never disappears while it flies`() {
        (0..100).map { it / 100f }.forEach { p ->
            val seen = 1f - (1f - EntranceMath.ownAlpha(p)) * (1f - EntranceMath.flownAlpha(p))
            assertTrue("at $p: $seen", seen > 0.9f)
        }
    }
}
