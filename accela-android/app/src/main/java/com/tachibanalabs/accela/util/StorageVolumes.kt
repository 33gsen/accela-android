package com.tachibanalabs.accela.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import androidx.annotation.RequiresApi
import com.tachibanalabs.accela.ui.i18n.tr
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.io.File

/** One place games can live in: the internal storage, an SD card, a USB drive. */
data class VolumeInfo(
    /** Real absolute path, without a trailing slash. */
    val root: String,
    val label: String,
    val isPrimary: Boolean,
    val isReadOnly: Boolean = false,
    val freeBytes: Long? = null,
    val totalBytes: Long? = null,
)

/**
 * The volumes Android shows to the user, and which of them a path belongs to.
 *
 * The decisions are pure and tested on the JVM; the rest only asks Android. Everything that takes a
 * [Context] touches the disk or a binder: call it off the main thread.
 */
object StorageVolumes {

    /** Mounted volumes, the internal storage always first. */
    fun list(context: Context): List<VolumeInfo> {
        val manager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
        val removable = when {
            manager == null -> emptyList()
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> manager.storageVolumes.mapNotNull { volume ->
                directoryOf(volume)?.let { describe(context, volume, it) }
            }
            // Before Android 11 a volume doesn't say where it is; the app's own folder on it does.
            else -> context.getExternalFilesDirs(null).filterNotNull().mapNotNull { dir ->
                val root = rootOfAppDir(dir.absolutePath, context.packageName) ?: return@mapNotNull null
                manager.getStorageVolume(dir)?.let { describe(context, it, root) }
            }
        }
        return arrange(primary(), removable)
    }

    /** The volume of [path] with its space, or null when it isn't in the device (or isn't a volume). */
    fun of(context: Context, path: String): VolumeInfo? = volumeOf(path, list(context)) { File(it).isDirectory }

    /**
     * Fires when a card or drive comes or goes. Android 11+ has a callback for it; before that, the
     * media broadcasts say the same.
     */
    fun changes(context: Context): Flow<Unit> = callbackFlow {
        val stop = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            watchVolumes(context) { trySend(Unit) }
        } else {
            watchBroadcasts(context) { trySend(Unit) }
        }
        awaitClose { runCatching(stop) }
    }

    /** The folder in Android's Files app, or null when it isn't in a volume. */
    fun folderUri(path: String): Uri? = StoragePaths.documentId(path)?.let {
        Uri.parse("content://com.android.externalstorage.documents/document/" + Uri.encode(it))
    }

    // ---- Pure ----------------------------------------------------------------------------------

    /** `/storage/1A2B-3C4D/Android/data/<app>/files` → `/storage/1A2B-3C4D`. */
    fun rootOfAppDir(appDir: String, packageName: String): String? {
        val at = appDir.indexOf("/Android/data/$packageName")
        return if (at > 0) appDir.substring(0, at) else null
    }

    /** Internal storage first, then the others by name, each once and never under another name. */
    fun arrange(primary: VolumeInfo, others: List<VolumeInfo>): List<VolumeInfo> =
        listOf(primary) + others
            .map { it.copy(root = it.root.trimEnd('/')) }
            .filter { !it.isPrimary && StoragePaths.removableRoot(it.root) == it.root }
            .distinctBy { it.root }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })

    /**
     * Which of [volumes] holds [path]. A card that is mounted ([isMounted]) but that Android left out
     * of the list still counts: vendors do that, and the write test has the last word anyway.
     */
    fun volumeOf(path: String, volumes: List<VolumeInfo>, isMounted: (String) -> Boolean): VolumeInfo? {
        val real = StoragePaths.resolvePrimaryAlias(path)
        volumes.firstOrNull { StoragePaths.isUnder(real, it.root) }?.let { return it }
        val root = StoragePaths.removableRoot(real) ?: return null
        return if (isMounted(root)) VolumeInfo(root = root, label = cardLabel(), isPrimary = false) else null
    }

    /** [path] itself or the closest folder above it that exists, never above [root]. */
    fun nearestFolder(path: String, root: String, isDirectory: (String) -> Boolean): String {
        var cursor = StoragePaths.resolvePrimaryAlias(path)
        while (StoragePaths.isUnder(cursor, root) && cursor != root) {
            if (isDirectory(cursor)) return cursor
            cursor = cursor.substringBeforeLast('/')
        }
        return root
    }

    fun internalLabel(): String = tr("Internal storage", "Armazenamento interno")

    fun cardLabel(): String = tr("SD card", "Cartão SD")

    // ---- Android -------------------------------------------------------------------------------

    private fun primary(): VolumeInfo {
        val root = StoragePaths.primaryExternal().absolutePath
        val (free, total) = space(root)
        return VolumeInfo(root = root, label = internalLabel(), isPrimary = true, freeBytes = free, totalBytes = total)
    }

    private fun describe(context: Context, volume: StorageVolume, root: String): VolumeInfo? {
        val state = volume.state
        if (state != Environment.MEDIA_MOUNTED && state != Environment.MEDIA_MOUNTED_READ_ONLY) return null
        val (free, total) = space(root)
        return VolumeInfo(
            root = root,
            label = volume.getDescription(context)?.takeIf { it.isNotBlank() } ?: cardLabel(),
            isPrimary = volume.isPrimary,
            isReadOnly = state == Environment.MEDIA_MOUNTED_READ_ONLY,
            freeBytes = free,
            totalBytes = total,
        )
    }

    private fun space(root: String): Pair<Long?, Long?> =
        runCatching { StatFs(root).let { it.availableBytes to it.totalBytes } }.getOrDefault(null to null)

    @RequiresApi(Build.VERSION_CODES.R)
    private fun directoryOf(volume: StorageVolume): String? = volume.directory?.absolutePath

    @RequiresApi(Build.VERSION_CODES.R)
    private fun watchVolumes(context: Context, onChange: () -> Unit): () -> Unit {
        val manager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager ?: return {}
        val callback = object : StorageManager.StorageVolumeCallback() {
            override fun onStateChanged(volume: StorageVolume) = onChange()
        }
        manager.registerStorageVolumeCallback({ it.run() }, callback)
        return { manager.unregisterStorageVolumeCallback(callback) }
    }

    private fun watchBroadcasts(context: Context, onChange: () -> Unit): () -> Unit {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = onChange()
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_MEDIA_MOUNTED)
            addAction(Intent.ACTION_MEDIA_UNMOUNTED)
            addAction(Intent.ACTION_MEDIA_EJECT)
            addAction(Intent.ACTION_MEDIA_REMOVED)
            addAction(Intent.ACTION_MEDIA_BAD_REMOVAL)
            addDataScheme("file")
        }
        context.registerReceiver(receiver, filter)
        return { context.unregisterReceiver(receiver) }
    }
}
