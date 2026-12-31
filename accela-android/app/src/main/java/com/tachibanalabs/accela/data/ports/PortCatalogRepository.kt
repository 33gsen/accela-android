package com.tachibanalabs.accela.data.ports

import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The list of Android versions: the one inside the app until a newer one is published. Asked for once
 * a day; offline, the last known one stays.
 */
class PortCatalogRepository(
    private val cacheFile: File,
    /** The list this ACCELA was built with. */
    private val bundled: () -> String?,
    /** The published one. Null (or a failure) when there is none to be had. */
    private val published: suspend () -> String?,
    private val clock: () -> Long = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    /** What is known without asking anyone. A new ACCELA may bring a newer list than the saved one. */
    suspend fun known(): PortCatalog = withContext(io) {
        val own = runCatching { bundled() }.getOrNull()?.let(PortCatalogCodec::decode)
        val saved = runCatching { cacheFile.readText() }.getOrNull()?.let(PortCatalogCodec::decode)
        listOfNotNull(own, saved).maxByOrNull { it.updated } ?: PortCatalog()
    }

    /** A newer list than [current], if there is one and it is time to ask. */
    suspend fun newer(current: PortCatalog): PortCatalog? = withContext(io) {
        val age = clock() - cacheFile.lastModified()
        if (cacheFile.isFile && age in 0 until TTL_MS) return@withContext null
        val text = published() ?: return@withContext null
        val fresh = PortCatalogCodec.decode(text)?.takeIf { it.games.isNotEmpty() } ?: return@withContext null
        runCatching {
            cacheFile.parentFile?.mkdirs()
            val tmp = File(cacheFile.path + ".tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(cacheFile)) {
                tmp.copyTo(cacheFile, overwrite = true)
                tmp.delete()
            }
        }
        fresh.takeIf { it.updated > current.updated }
    }

    companion object {
        const val URL = "https://raw.githubusercontent.com/33gsen/accela-android/main/recomps/recomps.json"
        private const val TTL_MS = 24L * 60 * 60 * 1000
    }
}
