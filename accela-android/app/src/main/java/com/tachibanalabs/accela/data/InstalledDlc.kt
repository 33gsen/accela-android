package com.tachibanalabs.accela.data

/** One DLC of an installed game. */
data class InstalledDlc(
    val appId: String,
    val sizeBytes: Long?,
    val installed: Boolean,
    /** Its depots: the ones in the game when it is [installed], the ones it would bring when it isn't. */
    val depotIds: Set<String>,
) {
    companion object {
        /**
         * Every DLC of [game] with files of its own. Empty when there is none, when what is in the folder isn't
         * known, and for the copies an Android version reads: those files were already prepared for it.
         */
        fun of(game: InstalledGame, info: SteamAppInfo?): List<InstalledDlc> {
            if (info == null || game.isForAndroid || game.depots.isEmpty()) return emptyList()
            val have = game.depots.map { it.id }.toSet()
            val all = info.depots.associateBy { it.id }
            // A game made of DLC alone has nothing to keep.
            if (have.all { all[it]?.isDlc == true }) return emptyList()
            // By hand, a depot the app wouldn't pick by itself may be in the game too.
            val offered = SteamDepotSelection.gameDepots(info, game.system).filter { it.isDlc }
            val parts = (offered + have.mapNotNull { all[it] }.filter { it.isDlc }).distinctBy { it.id }
            return parts.groupBy { it.dlcAppId.orEmpty() }.map { (appId, depots) ->
                val here = depots.filter { it.id in have }
                val counted = here.ifEmpty { depots }
                val sizes = counted.map { it.manifest?.sizeBytes }
                InstalledDlc(appId, if (null in sizes) null else sizes.sumOf { it ?: 0L }, here.isNotEmpty(), counted.map { it.id }.toSet())
            }.sortedByDescending { it.sizeBytes ?: 0L }
        }
    }
}

/** What someone asked of the DLC of an installed game, in Steam app IDs. */
data class DlcChange(
    val add: Set<String> = emptySet(),
    val remove: Set<String> = emptySet(),
) {
    val isEmpty: Boolean get() = add.isEmpty() && remove.isEmpty()
}
