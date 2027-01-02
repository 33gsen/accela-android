package com.tachibanalabs.accela.data.discover

import com.tachibanalabs.accela.data.community.GameRating
import com.tachibanalabs.accela.data.community.VerdictScope
import com.tachibanalabs.accela.ui.i18n.tr
import kotlin.random.Random
import kotlinx.serialization.Serializable

/*
 * Home's shelves. Nothing in them is written in the app: the games come from Steam's lists of the
 * moment, how they run comes from EmuReady, and a different pick of both is shown every day.
 */

@Serializable
data class DiscoverTag(val id: Int, val en: String, val pt: String) {
    val label: String get() = tr(en, pt)
}

/** One game of Steam's lists. Also the disk-cache format, so a new field needs a default value. */
@Serializable
data class DiscoverGame(
    val appId: String,
    val name: String,
    val tags: List<DiscoverTag> = emptyList(),
    /** Lying cover (920×430), which every game has. */
    val headerUrl: String,
    /** Standing cover (600×900). */
    val posterUrl: String? = null,
    /** Wide art without the title (3840×1240, or half of that). */
    val heroUrl: String? = null,
    /** 16:9 art composed whole, title included (1232×706, or half of that). */
    val sceneUrl: String? = null,
)

/** A game on a shelf. [rank]: 1 = perfect, 2 = great, 3 = playable; null when nobody said, or only about other devices. */
data class DiscoverPick(val game: DiscoverGame, val rank: Int? = null)

data class DiscoverFeed(
    val trending: List<DiscoverPick> = emptyList(),
    val runsWell: List<DiscoverPick> = emptyList(),
    /** The reports behind [runsWell] are about this device (or its chip), not Android in general. */
    val aboutThisDevice: Boolean = false,
    /** The kinds of game of the day, the first one being today's. */
    val genres: List<DiscoverShelf> = emptyList(),
    /** Every other game, from the hottest: Home goes on for as long as there are games. */
    val more: List<DiscoverPick> = emptyList(),
) {
    val all: List<DiscoverPick> get() = trending + runsWell + genres.flatMap { it.picks } + more
    val isEmpty: Boolean get() = trending.isEmpty() && runsWell.isEmpty() && genres.isEmpty() && more.isEmpty()

    fun find(appId: String): DiscoverGame? = all.firstOrNull { it.game.appId == appId }?.game
}

data class DiscoverShelf(val genre: DiscoverTag, val picks: List<DiscoverPick>)

/** What goes on each shelf (pure, JVM-tested). */
object DiscoverPolicy {
    const val TRENDING = 8
    const val SHELF = 18
    const val GENRES = 6

    /** The day's trending games are picked among this many of the hottest ones. */
    private const val HOT = 24
    private const val SHELF_MIN = 4

    /** Games that run well here for Home to speak of this device: some of them go to the top of the page. */
    private const val ENOUGH = TRENDING + SHELF_MIN
    internal const val WELL = 2
    private const val PLAYABLE = 3

    /**
     * [games] is ordered from the hottest. Without any [ratings] (switched off, or EmuReady out of
     * reach) Steam's order is all there is: no shelf promises that a game runs.
     *
     * [shown] is what is on the screen while the rest of the games arrives: it stays, and Home grows under it.
     */
    fun feed(games: List<DiscoverGame>, ratings: Map<String, GameRating>, isInstalled: (DiscoverGame) -> Boolean, day: Long, shown: DiscoverFeed? = null): DiscoverFeed {
        val rated = ratings.values.any { it.rank != null }
        // Half of Steam's top is online games that don't open here: only what someone got to play.
        val open = games.filter { (!rated || (ratings[it.appId]?.rank ?: Int.MAX_VALUE) <= PLAYABLE) && !isInstalled(it) }
        fun here(game: DiscoverGame) = isHere(ratings[game.appId])
        val aboutThisDevice = open.count { here(it) && it.posterUrl != null && (ratings.getValue(it.appId).rank ?: Int.MAX_VALUE) <= WELL } >= ENOUGH
        // Once there are reports of this device, the ones of others are no promise: those games carry no mark.
        val pool = open.map { DiscoverPick(it, mark(ratings[it.appId], aboutThisDevice)) }
        val order = pool.withIndex().associate { (i, pick) -> pick.game.appId to i }

        val trending = shown?.trending ?: pool.filter { it.game.heroUrl != null && it.game.posterUrl != null && (!aboutThisDevice || it.rank != null) }
            .take(HOT).ofDay(day, TRENDING).sortedBy { order[it.game.appId] }
        val used = trending.mapTo(HashSet()) { it.game.appId }

        val shelf = pool.filter { it.game.posterUrl != null }
        val well = shelf.filter { it.game.appId !in used && (it.rank ?: Int.MAX_VALUE) <= WELL }
        val runsWell = shown?.runsWell ?: well.takeIf { it.size >= SHELF_MIN }.orEmpty().ofDay(day + 1, SHELF).sortedBy { it.rank }
        used += runsWell.map { it.game.appId }

        val tags = shelf.flatMap { it.game.tags }.distinctBy { it.id }.sortedBy { it.id }
        val start = if (tags.isEmpty()) 0 else Math.floorMod(day, tags.size.toLong()).toInt()
        val genres = shown?.genres.orEmpty().toMutableList()
        used += genres.flatMap { it.picks }.map { it.game.appId }
        // Around the genres from the day's one on: each day begins at another, and a game is on one shelf only.
        for (tag in tags.drop(start) + tags.take(start)) {
            if (genres.size == GENRES) break
            if (genres.any { it.genre.id == tag.id }) continue
            val picks = shelf.filter { pick -> pick.game.appId !in used && pick.game.tags.any { it.id == tag.id } }
            if (picks.size < SHELF_MIN) continue
            genres += DiscoverShelf(tag, picks.ofDay(day + 2, SHELF))
            used += genres.last().picks.map { it.game.appId }
        }
        return DiscoverFeed(
            trending = trending,
            runsWell = runsWell,
            aboutThisDevice = shown?.aboutThisDevice ?: aboutThisDevice,
            genres = genres,
            more = shelf.filter { it.game.appId !in used }.sortedBy { aboutThisDevice && it.rank == null },
        )
    }

    private fun isHere(rating: GameRating?): Boolean = rating?.scope.let { it == VerdictScope.DEVICE || it == VerdictScope.SOC }

    /** What a cover says about how its game runs. */
    fun mark(rating: GameRating?, aboutThisDevice: Boolean): Int? = if (aboutThisDevice && !isHere(rating)) null else rating?.rank

    /** What is already known of a [category]: its shelf as it is on Home, then the rest of the [games] that belong to it. */
    fun known(category: DiscoverCategory, feed: DiscoverFeed, games: List<DiscoverGame>, ratings: Map<String, GameRating>, isInstalled: (DiscoverGame) -> Boolean): List<DiscoverPick> {
        val rest = games.filterNot(isInstalled).map { DiscoverPick(it, mark(ratings[it.appId], feed.aboutThisDevice)) }
        return when (category) {
            DiscoverCategory.RunsWell -> feed.runsWell + rest.filter { (it.rank ?: Int.MAX_VALUE) <= WELL }
            is DiscoverCategory.Genre -> feed.genres.firstOrNull { it.genre.id == category.tag.id }?.picks.orEmpty() +
                // What nobody has played here comes after what runs.
                rest.filter { pick -> pick.game.tags.any { it.id == category.tag.id } }.sortedBy { it.rank == null }
            DiscoverCategory.All -> feed.more
        }.distinctBy { it.game.appId }
    }

    /**
     * [count] of these, the same ones all day long. The first ones are likelier: they are hotter. Each game
     * has its own dice, so one that gets installed leaves without changing the others.
     */
    private fun List<DiscoverPick>.ofDay(day: Long, count: Int): List<DiscoverPick> {
        if (size <= count) return this
        val last = size.toDouble()
        return withIndex().map { (i, pick) -> pick to Random(day * 1_000_003 + pick.game.appId.hashCode()).nextDouble() * (1.0 + (last - i) / last) }
            .sortedByDescending { it.second }.take(count).map { it.first }
    }

    /** "Galaxy S25+ (SD)" → "S25+", "Thor Max" → "Thor": as people call it. */
    fun deviceName(model: String?): String? = model
        ?.replace(Regex("\\(.*?\\)"), " ")
        ?.replace(Regex("(?i)^\\s*(samsung|ayn|galaxy|xiaomi|google)\\s+"), " ")
        ?.replace(Regex("(?i)^\\s*galaxy\\s+"), " ")
        ?.trim()
        ?.let { if (it.startsWith("Thor", ignoreCase = true)) "Thor" else it }
        ?.takeIf { it.isNotEmpty() && it.length <= 18 }
}
