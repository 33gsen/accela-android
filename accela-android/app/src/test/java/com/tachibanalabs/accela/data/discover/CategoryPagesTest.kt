package com.tachibanalabs.accela.data.discover

import com.tachibanalabs.accela.data.community.GameRating
import com.tachibanalabs.accela.data.community.VerdictScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryPagesTest {
    private val rpg = DiscoverTag(122, "RPG", "RPG")
    private val asked = mutableListOf<Int>()
    private var offline = false
    private var silent = false

    private fun game(id: Int, tags: List<DiscoverTag> = listOf(rpg)) = DiscoverGame("$id", "Game $id", tags, headerUrl = "h")

    /** Steam with [total] games, of which every tenth runs great. */
    private fun pages(category: DiscoverCategory, total: Int, start: List<DiscoverPick> = emptyList(), installed: String = "") = CategoryPages(
        category = category,
        start = start,
        page = { tag, at, count ->
            assertEquals((category as? DiscoverCategory.Genre)?.tag?.id, tag)
            asked += at
            if (offline) null else (at until minOf(at + count, total)).map(::game).let { StorePage(it, it.size, total) }
        },
        rate = { ids -> if (silent) null else ids.associateWith { GameRating(if (it.toInt() % 10 == 0) 2 else null, VerdictScope.DEVICE) } },
        mark = { DiscoverPolicy.mark(it, aboutThisDevice = true) },
        isInstalled = { it.appId == installed },
    )

    @Test
    fun `a genre goes on to its last game, each one once`() = runTest {
        val open = pages(DiscoverCategory.Genre(rpg), total = 250, start = listOf(DiscoverPick(game(7), 1)), installed = "9")
        assertTrue(open.next())
        assertEquals(99, open.picks.size)
        assertEquals("7", open.picks.first().game.appId)
        assertFalse(open.ended)
        while (!open.ended) assertTrue(open.next())
        assertEquals(249, open.picks.size)
        assertEquals(249, open.picks.distinctBy { it.game.appId }.size)
        assertEquals(listOf(0, 100, 200), asked)
        // Only the ones somebody rated carry a mark.
        assertEquals(2, open.picks.first { it.game.appId == "20" }.rank)
        assertEquals(null, open.picks.first { it.game.appId == "21" }.rank)
    }

    @Test
    fun `what runs great is looked for until there is a screenful`() = runTest {
        val open = pages(DiscoverCategory.RunsWell, total = 1_000)
        assertTrue(open.next())
        assertEquals(30, open.picks.size)
        assertEquals(3, asked.size)
        assertTrue(open.picks.all { it.rank == 2 })
    }

    @Test
    fun `without an answer it stops where it was and goes on from there`() = runTest {
        val open = pages(DiscoverCategory.All, total = 300)
        open.next()
        offline = true
        assertFalse(open.next())
        assertEquals(100, open.picks.size)
        offline = false
        assertTrue(open.next())
        assertEquals(listOf(0, 100, 100), asked)
    }

    @Test
    fun `nobody to say how games run`() = runTest {
        silent = true
        // A genre is still a genre; "runs great" would be a promise.
        assertTrue(pages(DiscoverCategory.Genre(rpg), total = 100).let { it.next() && it.picks.size == 100 })
        assertFalse(pages(DiscoverCategory.RunsWell, total = 100).next())
    }

    @Test
    fun `it opens with the shelf, then what else is known of it`() {
        val action = DiscoverTag(19, "Action", "Ação")
        val games = listOf(game(1), game(2, listOf(action)), game(3), game(4))
        val feed = DiscoverFeed(genres = listOf(DiscoverShelf(rpg, listOf(DiscoverPick(game(3), 1)))), aboutThisDevice = true)
        val ratings = mapOf("4" to GameRating(2, VerdictScope.DEVICE), "1" to GameRating(1, VerdictScope.ALL))
        val known = DiscoverPolicy.known(DiscoverCategory.Genre(rpg), feed, games, ratings) { false }
        assertEquals(listOf("3", "4", "1"), known.map { it.game.appId })
        assertEquals(listOf(1, 2, null), known.map { it.rank })
        assertEquals(listOf("4"), DiscoverPolicy.known(DiscoverCategory.RunsWell, feed, games, ratings) { false }.map { it.game.appId })
    }
}
