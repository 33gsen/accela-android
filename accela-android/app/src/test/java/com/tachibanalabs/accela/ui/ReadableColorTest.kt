package com.tachibanalabs.accela.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.tachibanalabs.accela.ui.theme.readable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadableColorTest {
    @Test
    fun `a dark cover colour can be read on the dark page`() {
        listOf(Color(0xFF1A4FA0), Color(0xFF3A0A0A), Color.Black).forEach { assertTrue("$it", it.readable().luminance() > 0.26f) }
    }

    @Test
    fun `Lain's rose stays as it is`() {
        val rose = Color(0xFFD2738A)
        assertEquals(rose, rose.readable())
    }
}
