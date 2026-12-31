package com.tachibanalabs.accela.ui.library

/**
 * Pure decisions behind the Library composition (JVM-tested).
 */
object LibraryLayout {
    /** The game the spotlight features: the most recently installed one (ties → name), never half a game. */
    fun spotlight(games: List<LibraryGameUi>): LibraryGameUi? =
        games.filter { it.settled }.maxWithOrNull(compareBy<LibraryGameUi> { it.installedAtMillis }.thenByDescending { it.name.lowercase() })

    /**
     * The user is *finding* something (typing, has a query, narrowed the filter or asked for another order): the
     * spotlight recedes and the grid takes the room — the same intent morph as Search.
     */
    fun finding(fieldFocused: Boolean, query: String, filter: LibraryFilter, sort: LibrarySort = LibrarySort.RECENT): Boolean =
        fieldFocused || query.isNotBlank() || filter != LibraryFilter.ALL || sort != LibrarySort.RECENT

    /** The game in the spotlight is already on screen: the grid has the others. */
    fun grid(games: List<LibraryGameUi>, spotlight: LibraryGameUi?, finding: Boolean): List<LibraryGameUi> =
        if (spotlight == null || finding) games else games.filter { it.id != spotlight.id }

    /** Which body the grid shows (drives the state morph). */
    fun body(state: LibraryUiState): LibraryBody = when {
        state.loading -> LibraryBody.SCANNING
        state.cardMissing -> LibraryBody.CARD_MISSING
        !state.accessible -> LibraryBody.PERMISSION
        state.error != null -> LibraryBody.ERROR
        state.isEmpty -> LibraryBody.EMPTY
        state.hasNoMatches -> LibraryBody.NO_MATCHES
        else -> LibraryBody.GRID
    }

    /** Rescan when the tab comes back into view if the last scan is older than this. */
    const val RESCAN_AFTER_MS = 4_000L

    fun shouldRescanOnReturn(nowMs: Long, lastScanAtMs: Long, loading: Boolean): Boolean =
        !loading && nowMs - lastScanAtMs > RESCAN_AFTER_MS
}

enum class LibraryBody { SCANNING, CARD_MISSING, PERMISSION, ERROR, EMPTY, NO_MATCHES, GRID }
