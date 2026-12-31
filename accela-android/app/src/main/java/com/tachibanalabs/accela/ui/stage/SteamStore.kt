package com.tachibanalabs.accela.ui.stage

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.tachibanalabs.accela.data.SteamStoreRepository
import com.tachibanalabs.accela.data.StoreItem
import com.tachibanalabs.accela.ui.components.CardArt
import com.tachibanalabs.accela.ui.i18n.AppText

/** The game's tags and standing cover; a game seen before has them from the first frame. */
@Composable
internal fun rememberStoreItem(appId: String?): StoreItem? {
    var item by remember(appId, AppText.language) { mutableStateOf(SteamStoreRepository.peek(appId)) }
    LaunchedEffect(appId, AppText.language) { if (item == null) item = SteamStoreRepository.load(appId) }
    return item
}

/**
 * The picture of a lying cover on a list: [url] at once, and the same cover at full size when
 * [SteamStoreRepository.prepare] knows it. One request for the whole list, none here.
 */
@Composable
internal fun rememberCoverRequest(appId: String?, url: String?): ImageRequest {
    val context = LocalContext.current
    val batch by SteamStoreRepository.batches.collectAsState()
    return remember(appId, url, batch, context) {
        val large = SteamStoreRepository.peek(appId)?.headerUrl ?: url
        ImageRequest.Builder(context).data(large).placeholderMemoryCacheKey(url).crossfade(240).build()
    }
}

/** The large art of a game whose card is a small cover. Null while Steam hasn't said ([SteamStoreRepository.prepare]). */
internal fun cardArtOf(appId: String?): CardArt? = SteamStoreRepository.peek(appId)?.let { CardArt(tall = it.posterUrl, wide = it.heroUrl) }
