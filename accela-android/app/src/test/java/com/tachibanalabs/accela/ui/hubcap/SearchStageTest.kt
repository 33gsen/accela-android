package com.tachibanalabs.accela.ui.hubcap

import androidx.compose.ui.text.TextRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchStageTest {
    // Thor's main screen in dp: 832 × 468, 24 dp side padding.
    private val width = 784f
    private val height = 468f
    private val gap = 24f
    private val slot = (width - gap) * 0.475f
    private val eps = 1e-3f

    private fun hero(keyboard: Float, open: Float, results: Float = 0f): SearchStageMath.Hero {
        val compact = SearchStageMath.compactHeroHeight(height, keyboard, margin = 12f, max = 190f, min = 72f)
        return SearchStageMath.wideHero(slot, height, 310f, compact * 0.6475f, compact, 12f, open, results)
    }

    @Test
    fun `Lain and the field stay above the keyboard once the search is open`() {
        for (keyboard in listOf(0f, 200f, 250f, 300f)) {
            val h = hero(keyboard, open = 1f)
            val bottom = h.centerY + 310f * h.scale / 2
            assertEquals(1f, h.alpha, eps)
            assertTrue("bottom $bottom with a $keyboard keyboard", bottom <= height - keyboard + eps)
            assertEquals(12f, SearchStageMath.blockY(landingHeight = 364f, blockHeight = 56f, margin = 12f, open = 1f), eps)
        }
    }

    @Test
    fun `the landing doesn't move when only the keyboard's size changes`() {
        assertEquals(hero(keyboard = 0f, open = 0f), hero(keyboard = 250f, open = 0f))
        assertEquals(slot / 2, hero(keyboard = 250f, open = 0f).centerX, eps)
    }

    @Test
    fun `the column travels one way from the landing to the results`() {
        val steps = (0..10).map { SearchStageMath.columnX(slot, 123f, gap, it / 10f, 0f) } +
            (0..10).map { SearchStageMath.columnX(slot, 123f, gap, 1f, it / 10f) }
        assertEquals(slot + gap, steps.first(), eps)
        assertEquals(0f, steps.last(), eps)
        assertTrue(steps.zipWithNext().all { (a, b) -> b <= a + eps })
        assertEquals("Lain is gone by then", 0f, hero(keyboard = 0f, open = 1f, results = 1f).alpha, eps)
    }

    @Test
    fun `tapping the search tab again asks for a new search`() {
        assertEquals(SearchReselect.EDIT, SearchReselect.of(keySetup = false, detailOpen = false, handingOff = false))
        assertEquals(SearchReselect.CLOSE_THEN_EDIT, SearchReselect.of(keySetup = false, detailOpen = true, handingOff = false))
        assertEquals("no field yet", SearchReselect.NONE, SearchReselect.of(keySetup = true, detailOpen = false, handingOff = false))
        assertEquals("already on its way to Home", SearchReselect.NONE, SearchReselect.of(keySetup = false, detailOpen = true, handingOff = true))
    }

    @Test
    fun `the field selects the old search and follows changes made elsewhere`() {
        val field = SearchFieldState("hollow knight")
        field.selectAll()
        assertEquals(TextRange(0, 13), field.value.selection)
        field.follow("hollow knight")
        assertEquals("an echo of the same text leaves the selection alone", TextRange(0, 13), field.value.selection)
        field.follow("fear")
        assertEquals("fear", field.value.text)
        assertEquals(TextRange(4), field.value.selection)
    }
}
