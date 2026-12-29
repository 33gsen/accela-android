package com.tachibanalabs.accela.util

import android.content.Context
import android.os.Build
import java.io.File

/** Why a folder can't receive games right now. */
enum class DestinationIssue {
    /** The card (or drive) of this path isn't in the device. */
    VOLUME_MISSING,

    /** Not in the internal storage nor in a card: the engine can't see it. */
    OUTSIDE,

    /** The path, or something on the way to it, is a file. */
    NOT_A_FOLDER,
    READ_ONLY,
    FULL,

    /** The storage permission was never given or was taken away. */
    NO_PERMISSION,

    /** Android 11+ refused the write, but the "all files" access can still allow it. */
    NEEDS_ALL_FILES,

    /** Before Android 11 an app can't write to a folder of its choice on a card. */
    CARD_NEEDS_ANDROID_11,

    /** Everything is granted and the folder still refuses. */
    BLOCKED,
}

data class DestinationCheck(val volume: VolumeInfo?, val issue: DestinationIssue?) {
    val ok: Boolean get() = issue == null
}

/**
 * Whether ACCELA can really save games in a folder.
 *
 * Android documents one thing about writing to an SD card and vendors ship another, and `canWrite()`
 * repeats whatever the file system claims. So the answer is a small file written, read back and
 * deleted; permissions and versions only explain a failure.
 */
object DestinationAccess {

    /** Touches the disk: call it off the main thread. */
    fun check(context: Context, path: String): DestinationCheck {
        val volume = StorageVolumes.of(context, path)
        val issue = issue(
            path = path,
            volume = volume,
            hasPermission = StorageProbe.hasStorageAccess(context),
            hasAllFiles = StorageProbe.hasAllFilesAccess(context),
            sdk = Build.VERSION.SDK_INT,
            isFile = { File(it).isFile },
            canWrite = ::canWrite,
        )
        return DestinationCheck(volume, issue)
    }

    fun issue(
        path: String,
        volume: VolumeInfo?,
        hasPermission: Boolean,
        hasAllFiles: Boolean,
        sdk: Int,
        isFile: (path: String) -> Boolean = { false },
        canWrite: (path: String, root: String) -> Boolean,
    ): DestinationIssue? = when {
        path.split('/').any { it == ".." } -> DestinationIssue.OUTSIDE
        volume == null -> if (StoragePaths.removableRoot(path) != null) DestinationIssue.VOLUME_MISSING else DestinationIssue.OUTSIDE
        volume.isReadOnly -> DestinationIssue.READ_ONLY
        !hasPermission -> DestinationIssue.NO_PERMISSION
        // The write test below would pass in the folder *around* the file.
        fileOnTheWay(path, volume.root, isFile) -> DestinationIssue.NOT_A_FOLDER
        volume.freeBytes == 0L -> DestinationIssue.FULL
        canWrite(path, volume.root) -> null
        !volume.isPrimary && sdk < Build.VERSION_CODES.R -> DestinationIssue.CARD_NEEDS_ANDROID_11
        sdk >= Build.VERSION_CODES.R && !hasAllFiles -> DestinationIssue.NEEDS_ALL_FILES
        else -> DestinationIssue.BLOCKED
    }

    private fun fileOnTheWay(path: String, root: String, isFile: (String) -> Boolean): Boolean =
        generateSequence(StoragePaths.resolvePrimaryAlias(path)) { it.substringBeforeLast('/') }
            .takeWhile { it != root && StoragePaths.isUnder(it, root) }
            .any(isFile)

    /**
     * Writes, reads and deletes a small file in [path] or, while it doesn't exist, in the closest
     * folder above it. Creates no folder and never touches another file.
     */
    fun canWrite(path: String, root: String): Boolean {
        val dir = File(StorageVolumes.nearestFolder(path, root) { File(it).isDirectory })
        val probe = File(dir, ".accela_probe_${System.nanoTime()}.tmp")
        return try {
            probe.createNewFile() && run {
                probe.writeText(PROBE_TEXT)
                probe.readText() == PROBE_TEXT
            }
        } catch (_: Exception) {
            false
        } finally {
            runCatching { probe.delete() }
        }
    }

    private const val PROBE_TEXT = "accela"
}
