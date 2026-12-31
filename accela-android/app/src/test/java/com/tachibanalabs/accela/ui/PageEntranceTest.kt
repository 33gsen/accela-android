package com.tachibanalabs.accela.ui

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
        assertEquals(1f, EntranceMath.artAlpha(0f), 0f)
        assertEquals(0f, EntranceMath.artAlpha(1f), 0f)
    }

    @Test
    fun `the name never disappears while it flies`() {
        (0..100).map { it / 100f }.forEach { p ->
            val seen = 1f - (1f - EntranceMath.ownAlpha(p)) * (1f - EntranceMath.flownAlpha(p))
            assertTrue("at $p: $seen", seen > 0.9f)
        }
    }
}
