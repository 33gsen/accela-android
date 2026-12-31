package com.tachibanalabs.accela.ui.stage

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BlurMathTest {
    @Test
    fun `the cut has the window's shape and sits in the middle`() {
        val tall = BlurMath.cover(1920, 1080, 180, 390)
        assertEquals(1080, tall.bottom - tall.top)
        assertTrue(abs((tall.right - tall.left) - 1080 * 180 / 390) <= 1)
        assertTrue(abs(tall.left - (1920 - tall.right)) <= 1)
        val wide = BlurMath.cover(600, 900, 240, 135)
        assertEquals(600, wide.right - wide.left)
    }

    @Test
    fun `a plain colour stays as it is`() {
        val pixels = IntArray(40 * 30) { 0xFF336699.toInt() }
        BlurMath.blur(pixels, 40, 30, 5f)
        assertTrue(pixels.all { it == 0xFF336699.toInt() })
    }

    @Test
    fun `a point spreads evenly to every side and no light is lost`() {
        val size = 61
        val pixels = IntArray(size * size) { 0xFF000000.toInt() }
        for (y in 26..34) for (x in 26..34) pixels[y * size + x] = 0xFFFFFFFF.toInt()
        BlurMath.blur(pixels, size, size, 4f)
        fun at(x: Int, y: Int) = pixels[y * size + x] and 0xFF
        assertTrue(at(30, 30) in 1..254)
        for (d in 1..20) {
            // Whole numbers round a step apart.
            assertTrue(abs(at(30 - d, 30) - at(30 + d, 30)) <= 2)
            assertTrue(abs(at(30, 30 - d) - at(30 + d, 30)) <= 2)
            assertTrue(at(30 + d, 30) <= at(30 + d - 1, 30))
        }
        val light = pixels.sumOf { it and 0xFF }
        assertTrue("$light", abs(light - 81 * 255) < 81 * 255 * 0.08)
    }
}
