package com.tachibanalabs.accela.data.ports

import com.tachibanalabs.accela.data.PublishedFile
import com.tachibanalabs.accela.data.PublishedList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The games with an Android version. Every time the app is opened it looks at how long ago it asked for
 * the lists; past [ASK_EVERY_MS] it asks again and keeps whatever is newer. Offline, the last known ones stay.
 */
class PortCatalogRepository(
    lists: List<PublishedFile>,
    private val clock: () -> Long = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val turn = Mutex()
    private val lists = lists.map { PublishedList(it, { text -> PortCatalogCodec.decode(text)?.takeIf { c -> c.games.isNotEmpty() } }, PortCatalog::updated, ASK_EVERY_MS, clock) }

    /** What is known without asking anyone. */
    suspend fun known(): PortCatalog = turn.withLock { withContext(io) { lists.mapNotNull { it.known() } }.merged() }

    /** Everything known after asking, when it was time to ask and something newer came; null otherwise. */
    suspend fun newer(): PortCatalog? = turn.withLock {
        withContext(io) {
            val came = coroutineScope { lists.map { async { it.newer() } }.awaitAll() }
            if (came.all { it == null }) null else lists.mapNotNull { it.known() }.merged()
        }
    }

    private fun List<PortCatalog>.merged() = PortCatalog(maxOfOrNull { it.updated }.orEmpty(), flatMap { it.games.entries }.associate { it.key to it.value })

    companion object {
        private const val PUBLISHED = "https://raw.githubusercontent.com/33gsen/accela-android/main/recomps/"

        /** Games that are on Steam. ACCELA 1.8.0 reads this one too, and refuses it over 512 KB. */
        const val STEAM_URL = PUBLISHED + "recomps.json"
        const val STEAM_ASSET = "android-versions.json"

        /** Every other game. */
        const val OTHERS_URL = PUBLISHED + "others.json"
        const val OTHERS_ASSET = "android-versions-others.json"

        /** Room for the lists to grow. */
        const val MAX_BYTES = 4L * 1024 * 1024
        const val ASK_EVERY_MS = 4L * 60 * 60 * 1000
    }
}
