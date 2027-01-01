package com.tachibanalabs.accela.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BannerMathTest {
    @Test
    fun `without games there is only Lain`() = assertEquals(1, BannerMath.pages(0))

    @Test
    fun `the first game comes right after Lain and the round starts again after the last`() {
        assertEquals(listOf(0, 1, 2, 0), (1..4).map { BannerMath.gameAt(it, 3) })
        assertEquals(2, BannerMath.gameAt(BannerMath.pages(3) - 1, 3))
    }

    @Test
    fun `the banner leaves every page by itself, except when there is nowhere to go`() {
        assertEquals(3_000L, BannerMath.stays(0, 3))
        assertEquals("one game: it still leaves Lain", 3_000L, BannerMath.stays(0, 1))
        assertTrue(BannerMath.stays(4, 3) < 60_000L)
        assertEquals(Long.MAX_VALUE, BannerMath.stays(1, 1))
    }

    @Test
    fun `the wordmark is in its corner from the first game on`() {
        assertEquals(0f, BannerMath.travel(-0.2f), 0f)
        assertEquals(0.4f, BannerMath.travel(0.4f), 0f)
        assertEquals(1f, BannerMath.travel(7.5f), 0f)
    }

    @Test
    fun `the art goes down as far as the first shelf's title lets it`() {
        fun end(lain: Float, wanted: Float) = BannerMath.gamesEnd(lain, wanted, least = 28f, above = 20f, line = 28f, dockTop = 800f, corner = 20f)
        // Room for all of it.
        assertEquals(700f, end(lain = 600f, wanted = 700f), 0f)
        // The title stays whole, right over the dock.
        assertEquals(752f, end(lain = 700f, wanted = 790f), 0f)
        // No room for the title: whole behind the dock.
        assertEquals(800f, end(lain = 740f, wanted = 804f), 0f)
    }
}
