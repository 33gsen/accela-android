package com.tachibanalabs.accela.ui.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryLayoutTest {
    private fun game(id: String, at: Long) = LibraryGameUi(id = id, name = "Game $id", path = "/g/$id", installedAtMillis = at)

    @Test
    fun `spotlight features the most recently installed game`() {
        assertNull(LibraryLayout.spotlight(emptyList()))
        assertEquals("b", LibraryLayout.spotlight(listOf(game("a", 10), game("b", 30), game("c", 20)))?.id)
    }

    @Test
    fun `finding intent collapses the spotlight`() {
        assertFalse(LibraryLayout.finding(false, "", LibraryFilter.ALL))
        assertTrue(LibraryLayout.finding(true, "", LibraryFilter.ALL))
        assertTrue(LibraryLayout.finding(false, "hol", LibraryFilter.ALL))
        assertTrue(LibraryLayout.finding(false, "", LibraryFilter.READY))
        assertTrue("another order: the latest one is not what they want first", LibraryLayout.finding(false, "", LibraryFilter.ALL, LibrarySort.NAME))
        assertFalse("blank query is not a search", LibraryLayout.finding(false, "   ", LibraryFilter.ALL))
    }

    @Test
    fun `the game in the spotlight isn't listed again`() {
        val games = listOf(game("a", 1), game("b", 2))
        assertEquals(listOf("a"), LibraryLayout.grid(games, games[1], finding = false).map { it.id })
        assertEquals("the spotlight stepped aside", games, LibraryLayout.grid(games, games[1], finding = true))
        assertEquals(games, LibraryLayout.grid(games, null, finding = false))
    }

    @Test
    fun `body follows scan state in priority order`() {
        assertEquals(LibraryBody.SCANNING, LibraryLayout.body(LibraryUiState(loading = true)))
        assertEquals(LibraryBody.PERMISSION, LibraryLayout.body(LibraryUiState(loading = false, accessible = false)))
        assertEquals(LibraryBody.ERROR, LibraryLayout.body(LibraryUiState(loading = false, error = "x")))
        assertEquals(LibraryBody.EMPTY, LibraryLayout.body(LibraryUiState(loading = false)))
        assertEquals(LibraryBody.CARD_MISSING, LibraryLayout.body(LibraryUiState(loading = false, cardMissing = true)))
        assertFalse("a missing card isn't an empty library", LibraryUiState(loading = false, cardMissing = true).isEmpty)
        val games = listOf(game("a", 1))
        assertEquals(LibraryBody.GRID, LibraryLayout.body(LibraryUiState(loading = false, games = games)))
        assertEquals(LibraryBody.NO_MATCHES, LibraryLayout.body(LibraryUiState(loading = false, games = games, query = "zzz")))
    }

    @Test
    fun `returning to the tab rescans only when stale`() {
        assertFalse(LibraryLayout.shouldRescanOnReturn(nowMs = 5_000, lastScanAtMs = 3_000, loading = false))
        assertTrue(LibraryLayout.shouldRescanOnReturn(nowMs = 10_000, lastScanAtMs = 3_000, loading = false))
        assertFalse(LibraryLayout.shouldRescanOnReturn(nowMs = 10_000, lastScanAtMs = 3_000, loading = true))
    }
}
