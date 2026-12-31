package com.tachibanalabs.accela.data.discover

import com.tachibanalabs.accela.data.community.GameRating
import com.tachibanalabs.accela.data.community.VerdictScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoverPolicyTest {
    private val horror = DiscoverTag(1667, "Horror", "Terror")
    private val rpg = DiscoverTag(122, "RPG", "RPG")
    private val games = (1..80).map { i ->
        DiscoverGame("$i", "Game $i", tags = listOf(if (i % 2 == 0) horror else rpg), headerUrl = "h$i", posterUrl = "p$i", heroUrl = "w$i")
    }

    private fun rated(rank: (Int) -> Int?, scope: VerdictScope = VerdictScope.DEVICE) =
        games.associate { it.appId to GameRating(rank(it.appId.toInt()), scope, 1L) }

    private fun feed(ratings: Map<String, GameRating>, day: Long = 20_000, installed: Set<String> = emptySet()) =
        DiscoverPolicy.feed(games, ratings, { it.appId in installed }, day)

    @Test
    fun `only games people got to play are shown, each on one shelf`() {
        val feed = feed(rated({ if (it % 4 == 0) 8 else if (it % 5 == 0) null else 1 + it % 3 }))
        val all = feed.all
        assertEquals(DiscoverPolicy.TRENDING, feed.trending.size)
        assertTrue(all.all { it.rank in 1..3 })
        assertTrue(feed.runsWell.all { it.rank in 1..2 })
        assertEquals(all.size, all.map { it.game.appId }.distinct().size)
        assertEquals("hottest first", feed.trending.map { it.game.appId.toInt() }.sorted(), feed.trending.map { it.game.appId.toInt() })
        assertTrue(feed.genres.isNotEmpty() || feed.more.isNotEmpty())
        assertTrue(feed.genres.all { shelf -> shelf.picks.all { shelf.genre in it.game.tags } })
    }

    @Test
    fun `the pick lasts a day and changes with it`() {
        val ratings = rated({ 1 })
        assertEquals(feed(ratings, day = 1), feed(ratings, day = 1))
        val week = (1L..7L).map { feed(ratings, day = it) }
        assertTrue(week.map { it.trending }.distinct().size >= 6)
        assertTrue(week.map { it.runsWell }.distinct().size >= 6)
        assertNotEquals(feed(ratings, day = 1).genres.first().genre, feed(ratings, day = 2).genres.first().genre)
    }

    @Test
    fun `no game that runs is left out`() {
        assertEquals(games.size, feed(rated({ 1 })).all.size)
        assertEquals(games.size, feed(emptyMap()).all.size)
    }

    @Test
    fun `installed games are not recommended`() {
        val installed = (1..30).map(Int::toString).toSet()
        val feed = feed(rated({ 1 }), installed = installed)
        assertTrue(feed.all.none { it.game.appId in installed })
    }

    @Test
    fun `reports of other devices never become a promise about this one`() {
        assertTrue(feed(rated({ 1 })).aboutThisDevice)
        assertTrue(feed(rated({ 1 }, VerdictScope.SOC)).aboutThisDevice)
        val general = feed(rated({ 1 }, VerdictScope.ALL))
        assertFalse(general.aboutThisDevice)
        assertEquals(DiscoverPolicy.SHELF, general.runsWell.size)
    }

    @Test
    fun `games tried only on other devices come without a mark, and never first`() {
        val ratings = games.associate { it.appId to GameRating(1, if (it.appId.toInt() <= 40) VerdictScope.SOC else VerdictScope.ALL, 1L) }
        val feed = feed(ratings)
        assertEquals(games.size, feed.all.size)
        assertTrue((feed.trending + feed.runsWell).all { it.rank == 1 && it.game.appId.toInt() <= 40 })
        assertTrue(feed.all.all { (it.rank == null) == (it.game.appId.toInt() > 40) })
    }

    @Test
    fun `what is on the screen stays while the rest arrives under it`() {
        val ratings = rated({ 1 })
        val first = DiscoverPolicy.feed(games.take(40), ratings, { false }, 3)
        val whole = DiscoverPolicy.feed(games, ratings, { false }, 3, first)
        assertEquals(first.trending, whole.trending)
        assertEquals(first.runsWell, whole.runsWell)
        assertEquals(first.genres, whole.genres.take(first.genres.size))
        assertEquals(games.size, whole.all.map { it.game.appId }.distinct().size)
    }

    @Test
    fun `without reports there is what is hot and no promise`() {
        val feed = feed(emptyMap())
        assertEquals(DiscoverPolicy.TRENDING, feed.trending.size)
        assertTrue(feed.runsWell.isEmpty())
        assertTrue(feed.trending.all { it.rank == null })
        assertTrue(DiscoverPolicy.feed(emptyList(), emptyMap(), { false }, 1).isEmpty)
    }

    @Test
    fun `devices go by the name people use`() {
        assertEquals("S25+", DiscoverPolicy.deviceName("Galaxy S25+ (SD)"))
        assertEquals("Thor", DiscoverPolicy.deviceName("Thor Max"))
        assertEquals("Thor", DiscoverPolicy.deviceName("AYN Thor"))
        assertEquals("Odin 2", DiscoverPolicy.deviceName("Odin 2"))
        assertNull(DiscoverPolicy.deviceName("  "))
    }
}
