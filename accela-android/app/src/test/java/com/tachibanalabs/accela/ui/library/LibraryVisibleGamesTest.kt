package com.tachibanalabs.accela.ui.library

import com.tachibanalabs.accela.ui.ports.AndroidCopy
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
    fun `PC and Android are told apart only when there are both`() {
        assertFalse(state.mixed)
        assertEquals("nothing to tell apart: nothing is hidden", 3, state.copy(platform = LibraryPlatform.ANDROID).visibleGames.size)
        val both = state.withAndroid(mapOf("/10" to AndroidCopy.READY))
        assertTrue(both.mixed)
        assertEquals(listOf("10"), both.copy(platform = LibraryPlatform.ANDROID).ids())
        assertEquals(listOf("20", "30"), both.copy(platform = LibraryPlatform.PC).ids())
        assertEquals(3, both.visibleGames.size)
    }

    @Test
    fun `an Android version that isn't all there isn't called ready`() {
        fun status(copy: AndroidCopy) = LibraryStatus.of(state.withAndroid(mapOf("/10" to copy)).games.first { it.id == "10" }, null)
        assertEquals(LibraryStatus.READY, status(AndroidCopy.READY))
        assertEquals("the old one still opens", LibraryStatus.READY, status(AndroidCopy.OUTDATED))
        assertEquals(LibraryStatus.APP_MISSING, status(AndroidCopy.UNFINISHED))
        assertTrue(status(AndroidCopy.WORKING).working)
    }

    @Test
    fun `only filters that would change something are offered`() {
        assertEquals(LibraryFilter.entries.toList(), state.filters)
        val fine = state.copy(games = state.games.take(1))
        assertEquals(listOf(LibraryFilter.ALL), fine.filters)
        assertEquals("the one that is on can be turned off", listOf(LibraryFilter.ALL, LibraryFilter.READY), fine.copy(filter = LibraryFilter.READY).filters)
    }

    @Test
    fun `the list is derived once per state and again after a change`() {
        assertSame(state.visibleGames, state.visibleGames)
        val renamed = state.copy(games = state.games.map { if (it.id == "20") it.copy(name = "Zelda") else it }, sort = LibrarySort.NAME)
        assertEquals(listOf("30", "10", "20"), renamed.ids())
    }
}
