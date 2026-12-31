package com.tachibanalabs.accela.ui.stage

import org.junit.Assert.assertEquals
import org.junit.Test

class TheaterTrailerTest {
    @Test
    fun `a trailer skips its opening, never by much`() {
        assertEquals(10_000L, trailerStart(60_000L))
        assertEquals(15_000L, trailerStart(180_000L))
    }

    @Test
    fun `short and unknown lengths play whole`() {
        assertEquals(0L, trailerStart(20_000L))
        assertEquals(0L, trailerStart(Long.MIN_VALUE + 1)) // C.TIME_UNSET
    }
}
