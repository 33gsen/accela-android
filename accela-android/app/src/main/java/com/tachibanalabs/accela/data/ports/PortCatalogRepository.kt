package com.tachibanalabs.accela.data.ports

import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** One published file with games: the one inside the app until a newer one is known. */
class PortList(
    /** The last one that came from the network; its date is when it came. */
    val saved: File,
    /** The one this ACCELA was built with. */
    val bundled: () -> String?,
    /** The published one. Null (or a failure) when there is none to be had. */
    val published: suspend () -> String?,
)

/**
 * The games with an Android version. Every time the app is opened it looks at how long ago it asked for
 * the lists; past [ASK_EVERY_MS] it asks again and keeps whatever is newer. Offline, the last known ones stay.
 */
class PortCatalogRepository(
    private val lists: List<PortList>,
    private val clock: () -> Long = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val turn = Mutex()
    private var have: List<PortCatalog>? = null

    /** What is known without asking anyone. */
    suspend fun known(): PortCatalog = turn.withLock { withContext(io) { mine() }.merged() }

    /** Everything known after asking, when it was time to ask and something newer came; null otherwise. */
    suspend fun newer(): PortCatalog? = turn.withLock {
        withContext(io) {
            val before = mine()
            val after = coroutineScope { lists.mapIndexed { i, list -> async { fresh(list, before[i]) ?: before[i] } }.awaitAll() }
            have = after
            after.takeIf { it != before }?.merged()
        }
    }

    /** A new ACCELA may bring a newer list than the saved one. */
    private fun mine(): List<PortCatalog> = have ?: lists.map { list ->
        val own = runCatching { list.bundled() }.getOrNull()?.let(PortCatalogCodec::decode)
        val saved = runCatching { list.saved.readText() }.getOrNull()?.let(PortCatalogCodec::decode)
        listOfNotNull(own, saved).maxByOrNull { it.updated } ?: PortCatalog()
    }.also { have = it }

    private suspend fun fresh(list: PortList, current: PortCatalog): PortCatalog? {
        val age = clock() - list.saved.lastModified()
        if (list.saved.isFile && age in 0 until ASK_EVERY_MS) return null
        val text = list.published() ?: return null
        val came = PortCatalogCodec.decode(text)?.takeIf { it.games.isNotEmpty() } ?: return null
        runCatching {
            list.saved.parentFile?.mkdirs()
            val tmp = File(list.saved.path + ".tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(list.saved)) {
                tmp.copyTo(list.saved, overwrite = true)
                tmp.delete()
            }
        }
        return came.takeIf { it.updated > current.updated }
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
