package com.tachibanalabs.accela.ui.ports

import com.tachibanalabs.accela.data.SteamStoreRepository
import com.tachibanalabs.accela.data.StoreItem
import com.tachibanalabs.accela.data.ports.PortGame
import com.tachibanalabs.accela.ui.stage.GameMedia
import com.tachibanalabs.accela.ui.stage.GameMediaRepository

/** Tells the screens the art of the games Steam doesn't have, where they look for everybody's. */
internal object PortArtwork {
    fun know(games: Collection<PortGame>) = games.filter { it.onlyAndroid }.forEach { game ->
        val art = game.art
        val wide = art?.wide ?: art?.photos?.firstOrNull()
        fun item(tags: List<String>) = StoreItem(tags, posterUrl = art?.cover, headerUrl = wide ?: art?.cover, heroUrl = wide, sceneUrl = wide)
        SteamStoreRepository.know(game.appId, english = item(game.tags.map { it.en }), portuguese = item(game.tags.map { it.pt }))
        GameMediaRepository.know(game.appId, GameMedia(screenshots = art?.photos.orEmpty(), backdropUrl = wide))
    }
}
