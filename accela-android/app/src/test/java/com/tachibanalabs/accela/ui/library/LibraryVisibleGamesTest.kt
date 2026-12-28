package com.tachibanalabs.accela.ui.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryVisibleGamesTest {
    private fun game(name: String, appId: String, size: Long, at: Long, goldberg: Boolean = true, ready: Boolean = true) =
        LibraryGameUi(id = appId, name = name, appId = appId, path = "/$appId", sizeBytes = size, installedAtMillis = at, goldberg = goldberg, ready = ready)

    private val state = LibraryUiState(
        loading = false,
        games = listOf(
            game("Pokémon", "10", size = 5L, at = 1L),
            game("celeste", "20", size = 9L, at = 3L, goldberg = false),
            game("Ábzu", "30", size = 1L, at = 2L, ready = false),
        ),
    )

    private fun LibraryUiState.ids() = visibleGames.map { it.id }

    @Test
    fun `sorts and filters as before`() {
        assertEquals(listOf("20", "30", "10"), state.ids())
        assertEquals(listOf("30", "20", "10"), state.copy(sort = LibrarySort.NAME).ids())
        assertEquals(listOf("20", "10", "30"), state.copy(sort = LibrarySort.SIZE).ids())
        assertEquals(listOf("20", "10"), state.copy(filter = LibraryFilter.READY).ids())
        assertEquals(listOf("20"), state.copy(filter = LibraryFilter.NO_GOLDBERG).ids())
    }

    @Test
    fun `search ignores accents and case and also reads the AppID`() {
        assertEquals(listOf("10"), state.copy(query = " POKEMON ").ids())
        assertEquals(listOf("30"), state.copy(query = "abz").ids())
        assertEquals(listOf("20"), state.copy(query = "20").ids())
        assertTrue(state.copy(query = "zelda").hasNoMatches)
        assertFalse(state.hasNoMatches)
    }

    @Test
    fun `the list is derived once per state and again after a change`() {
        assertSame(state.visibleGames, state.visibleGames)
        val renamed = state.copy(games = state.games.map { if (it.id == "20") it.copy(name = "Zelda") else it }, sort = LibrarySort.NAME)
        assertEquals(listOf("30", "10", "20"), renamed.ids())
    }
}
