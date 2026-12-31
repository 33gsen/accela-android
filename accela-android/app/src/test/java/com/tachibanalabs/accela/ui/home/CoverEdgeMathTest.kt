package com.tachibanalabs.accela.ui.home

import com.tachibanalabs.accela.ui.home.CoverEdgeMath.COVER_W
import com.tachibanalabs.accela.ui.home.CoverEdgeMath.EDGE
import com.tachibanalabs.accela.ui.home.CoverEdgeMath.TALL_H
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverEdgeMathTest {
    private val red = 0xFFAA0000.toInt()
    private val blue = 0xFF0000AA.toInt()

    private fun cover(color: (x: Int, y: Int) -> Int) = IntArray(COVER_W * TALL_H) { color(it % COVER_W, it / COVER_W) }

    @Test
    fun `a plain cover goes on in exactly its colour`() {
        assertTrue(CoverEdgeMath.spread(cover { _, _ -> red }).all { it == red })
    }

    @Test
    fun `only the upper edge of the cover counts`() {
        assertTrue(CoverEdgeMath.spread(cover { _, y -> if (y < EDGE) red else blue }).all { it == red })
    }

    @Test
    fun `the row that meets the cover is the closest to its first row`() {
        val out = CoverEdgeMath.spread(cover { _, y -> if (y == 0) red else blue })
        fun redOf(row: Int) = out[row * CoverEdgeMath.W] shr 16 and 0xFF
        assertTrue(redOf(CoverEdgeMath.H - 1) > redOf(CoverEdgeMath.H / 2))
        assertTrue(redOf(CoverEdgeMath.H / 2) >= redOf(0))
    }

    @Test
    fun `below it starts from the cover's last row`() {
        val out = CoverEdgeMath.spreadBelow(cover { _, y -> if (y == TALL_H - 1) red else blue })
        fun redOf(row: Int) = out[row * CoverEdgeMath.W] shr 16 and 0xFF
        assertTrue(redOf(0) > redOf(CoverEdgeMath.H / 2))
        assertTrue(CoverEdgeMath.spreadBelow(cover { _, y -> if (y >= TALL_H - EDGE) red else blue }).all { it == red })
    }

    @Test
    fun `beside the cover only that side counts, and it meets the cover's own colour`() {
        val leftRed = cover { x, _ -> if (x < EDGE) red else blue }
        assertTrue(CoverEdgeMath.spreadLeft(leftRed).all { it == red })
        assertTrue(CoverEdgeMath.spreadRight(leftRed).all { it == blue })
        val out = CoverEdgeMath.spreadLeft(cover { x, _ -> if (x == 0) red else blue })
        fun redOf(column: Int) = out[column] shr 16 and 0xFF
        assertTrue(redOf(CoverEdgeMath.H - 1) > redOf(CoverEdgeMath.H / 2))
        val top = CoverEdgeMath.spreadLeft(cover { _, y -> if (y < TALL_H / 2) red else blue })
        assertEquals("up stays up", red, top[CoverEdgeMath.H - 1])
        assertEquals(blue, top.last())
    }

    @Test
    fun `the wordmark stays rose on the dark and changes where it would get lost`() {
        assertEquals(MarkInk.ROSE, CoverEdgeMath.ink(0.02f))
        assertEquals(MarkInk.WINE, CoverEdgeMath.ink(0.95f))
        assertEquals(MarkInk.WINE, CoverEdgeMath.ink(0.4f))
        assertEquals(MarkInk.PALE, CoverEdgeMath.ink(0.12f))
    }
}
