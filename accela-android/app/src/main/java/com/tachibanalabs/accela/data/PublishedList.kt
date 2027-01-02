package com.tachibanalabs.accela.data

import java.io.File

/** One file ACCELA publishes: the one inside the app until a newer one is known. */
class PublishedFile(
    /** The last one that came from the network; its date is when it came. */
    val saved: File,
    /** The one this ACCELA was built with. */
    val bundled: () -> String?,
    /** The published one. Null (or a failure) when there is none to be had. */
    val published: suspend () -> String?,
)

/**
 * What a [PublishedFile] says. The app counts the time by itself: nobody is asked again before [everyMs].
 * It reads files and waits for the network: not for the main thread, and one call at a time.
 */
class PublishedList<T : Any>(
    private val file: PublishedFile,
    /** Null for a text that can't be used: what was known stays. */
    private val decode: (String) -> T?,
    private val updated: (T) -> String,
    private val everyMs: Long,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private var have: T? = null

    /** What is known without asking anyone. A new ACCELA may bring a newer one than the saved one. */
    fun known(): T? = have ?: listOfNotNull(
        runCatching { file.bundled() }.getOrNull()?.let(decode),
        runCatching { file.saved.readText() }.getOrNull()?.let(decode),
    ).maxByOrNull(updated).also { have = it }

    /** The published one, when it was time to ask and it is newer; null otherwise. */
    suspend fun newer(): T? {
        val age = clock() - file.saved.lastModified()
        if (file.saved.isFile && age in 0 until everyMs) return null
        val text = file.published() ?: return null
        val came = decode(text) ?: return null
        val before = known()
        keep(text)
        return came.takeIf { before == null || updated(it) > updated(before) }?.also { have = it }
    }

    private fun keep(text: String) {
        runCatching {
            file.saved.parentFile?.mkdirs()
            val tmp = File(file.saved.path + ".tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(file.saved)) {
                tmp.copyTo(file.saved, overwrite = true)
                tmp.delete()
            }
        }
    }
}
