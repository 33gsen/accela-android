package com.tachibanalabs.accela.data.discover

import com.tachibanalabs.accela.data.community.GameRating

/** What a shelf's "See more" opens: everything there is of it. */
sealed interface DiscoverCategory {
    data object RunsWell : DiscoverCategory
    data class Genre(val tag: DiscoverTag) : DiscoverCategory
    data object All : DiscoverCategory
}

/** A stretch of Steam's list. [read] counts every game Steam sent, also the ones that are not shown. */
class StorePage(val games: List<DiscoverGame>, val read: Int, val total: Int)

/**
 * Reads one category to its end, a stretch at a time: first what Home already has, then Steam's own list
 * from the hottest game down. Nothing comes twice. Not safe to call from two places at once.
 */
class CategoryPages(
    private val category: DiscoverCategory,
    /** What is on the shelf, and everything else known that belongs to it. */
    start: List<DiscoverPick>,
    /** Null when Steam can't be reached. */
    private val page: suspend (tag: Int?, start: Int, count: Int) -> StorePage?,
    /** How these games run. Null when nobody can say right now, or when it is switched off. */
    private val rate: suspend (List<String>) -> Map<String, GameRating>?,
    /** The mark of a game, by the same rule as on Home. */
    private val mark: (GameRating?) -> Int?,
    private val isInstalled: (DiscoverGame) -> Boolean,
) {
    val picks = ArrayList<DiscoverPick>()
    private val seen = HashSet<String>()
    private var at = 0

    /** Everything was read. */
    var ended = false
        private set

    init {
        start.forEach { if (seen.add(it.game.appId)) picks += it }
    }

    /**
     * Goes on until there are [ENOUGH] more games, or none left. False when something didn't answer: what came
     * until then is in [picks], and the next call goes on from there.
     */
    suspend fun next(): Boolean {
        val before = picks.size
        while (!ended && picks.size - before < ENOUGH) {
            val answer = page((category as? DiscoverCategory.Genre)?.tag?.id, at, PAGE) ?: return false
            val new = answer.games.filter { it.appId !in seen && !isInstalled(it) }
            val ratings = if (new.isEmpty()) emptyMap() else rate(new.map { it.appId })
            // On this shelf a game without a rating would be a promise nobody made.
            if (ratings == null && category == DiscoverCategory.RunsWell) return false
            new.forEach { game ->
                val pick = DiscoverPick(game, mark(ratings?.get(game.appId)))
                if (category == DiscoverCategory.RunsWell && (pick.rank ?: Int.MAX_VALUE) > DiscoverPolicy.WELL) return@forEach
                if (seen.add(game.appId)) picks += pick
            }
            at += PAGE
            ended = answer.read == 0 || at >= answer.total
        }
        return true
    }

    companion object {
        /** As many as one question to EmuReady takes. */
        const val PAGE = 100
        const val ENOUGH = 30
    }
}
