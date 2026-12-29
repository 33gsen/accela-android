package com.tachibanalabs.accela.ui.settings

import com.tachibanalabs.accela.util.StoragePaths
import com.tachibanalabs.accela.util.StorageVolumes
import com.tachibanalabs.accela.util.VolumeInfo

/** The folder open in the picker and the volume that contains it. */
internal data class FolderPlace(val volume: VolumeInfo, val path: String) {
    val atRoot: Boolean get() = path == volume.root
    val depth: Int get() = StoragePaths.relativeTo(path, volume.root).orEmpty().split('/').count { it.isNotEmpty() }
}

internal data class FolderCrumb(val label: String, val path: String)

/** Where the folder picker can go (JVM-tested). Nothing ever leaves the volume that is open. */
internal object FolderNavigation {

    /** The saved folder or the closest one above it; the internal storage when its card is gone. */
    fun start(initialPath: String?, volumes: List<VolumeInfo>, isDirectory: (String) -> Boolean): FolderPlace {
        val volume = initialPath?.takeIf { it.isNotBlank() }?.let { StorageVolumes.volumeOf(it, volumes, isDirectory) }
            ?: return FolderPlace(volumes.first(), volumes.first().root)
        return FolderPlace(volume, StorageVolumes.nearestFolder(initialPath, volume.root, isDirectory))
    }

    fun up(place: FolderPlace): FolderPlace =
        if (place.atRoot) place else place.copy(path = place.path.substringBeforeLast('/').takeIf { StoragePaths.isUnder(it, place.volume.root) } ?: place.volume.root)

    /** The volume, then each folder down to the open one. */
    fun crumbs(place: FolderPlace): List<FolderCrumb> = buildList {
        add(FolderCrumb(place.volume.label, place.volume.root))
        var path = place.volume.root
        for (name in StoragePaths.relativeTo(place.path, place.volume.root).orEmpty().split('/').filter { it.isNotEmpty() }) {
            path = "$path/$name"
            add(FolderCrumb(name, path))
        }
    }

    /** Another volume opens on its games folder when it already has one. */
    fun open(volume: VolumeInfo, isDirectory: (String) -> Boolean): FolderPlace {
        val games = "${volume.root}/${StoragePaths.GAMES_SUBDIR}"
        return FolderPlace(volume, if (isDirectory(games)) games else volume.root)
    }

    /** The same folder with the volume's new facts, or null when the volume is no longer there. */
    fun follow(place: FolderPlace, volumes: List<VolumeInfo>): FolderPlace? =
        volumes.firstOrNull { it.root == place.volume.root }?.let { place.copy(volume = it) }

    /** Which way the list slides: deeper folders and later volumes come from the end. */
    fun forward(from: FolderPlace, to: FolderPlace, volumes: List<VolumeInfo>): Boolean {
        if (from.volume.root == to.volume.root) return to.depth >= from.depth
        return volumes.indexOfFirst { it.root == to.volume.root } >= volumes.indexOfFirst { it.root == from.volume.root }
    }
}
