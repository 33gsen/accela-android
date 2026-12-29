package com.tachibanalabs.accela.data

import com.tachibanalabs.accela.util.StoragePaths
import java.io.File

/**
 * Which folders of the destination are games.
 *
 * In a folder made for games, all of them. At the root of a card or of the internal storage, Android and
 * the user keep photos, music and documents too, and a game in the Library can be deleted: there, a folder
 * has to prove that it is one.
 */
object GameFolders {

    fun isGame(dir: File, root: File, volumeRoot: Boolean = StoragePaths.isVolumeRoot(root.path)): Boolean {
        if (!dir.isDirectory || dir.name.startsWith(".")) return false
        if (!volumeRoot) return true
        return File(dir, GameLibraryScanner.ACCELA_DIR).isDirectory ||
            UnfinishedDownload.isUnfinished(dir) ||
            (dir.name.lowercase() !in PERSONAL && hasExecutable(dir))
    }

    /** Only beside the folder's own files: deeper, a "Games" folder would pass for a game. */
    private fun hasExecutable(dir: File): Boolean =
        runCatching { dir.listFiles() }.getOrNull().orEmpty().any { it.name.endsWith(".exe", ignoreCase = true) && it.isFile }

    /** The user's folders, which may well hold an installer. */
    private val PERSONAL = setOf(
        "alarms", "android", "audiobooks", "dcim", "documents", "download", "downloads", "movies", "music",
        "notifications", "pictures", "podcasts", "recordings", "ringtones", "lost.dir", "system volume information",
    )
}
