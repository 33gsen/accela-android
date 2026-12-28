package com.tachibanalabs.accela.ui.hubcap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchModePolicyTest {
    @Test
    fun `search surface morphs landing to active to results`() {
        assertEquals(SearchMode.LANDING, SearchModePolicy.resolve(searchIdle = true, fieldFocused = false))
        assertEquals(SearchMode.ACTIVE, SearchModePolicy.resolve(searchIdle = true, fieldFocused = true))
        assertEquals(SearchMode.RESULTS, SearchModePolicy.resolve(searchIdle = false, fieldFocused = false))
        assertEquals("results win even while typing a new query", SearchMode.RESULTS, SearchModePolicy.resolve(searchIdle = false, fieldFocused = true))
    }

    @Test
    fun `back leaves keyboard first, then results, then lets the shell leave the tab`() {
        assertTrue(SearchModePolicy.backConsumes(SearchMode.ACTIVE, fieldFocused = true))
        assertTrue(SearchModePolicy.backConsumes(SearchMode.RESULTS, fieldFocused = false))
        assertFalse(SearchModePolicy.backConsumes(SearchMode.LANDING, fieldFocused = false))
    }
}
