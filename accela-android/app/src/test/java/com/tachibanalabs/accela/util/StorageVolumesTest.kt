package com.tachibanalabs.accela.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StorageVolumesTest {
    private val internal = VolumeInfo("/storage/emulated/0", "Internal storage", isPrimary = true)
    private val card = VolumeInfo("/storage/1A2B-3C4D", "SanDisk SD card", isPrimary = false)
    private val usb = VolumeInfo("/storage/usb0", "Kingston USB", isPrimary = false)

    @Test
    fun `before Android 11 the root comes from the app's own folder`() {
        assertEquals("/storage/1A2B-3C4D", StorageVolumes.rootOfAppDir("/storage/1A2B-3C4D/Android/data/com.app/files", "com.app"))
        assertNull(StorageVolumes.rootOfAppDir("/data/user/0/com.app/files", "com.app"))
    }

    @Test
    fun `the internal storage comes first and nothing is listed twice`() {
        val found = listOf(
            card.copy(root = "/storage/1A2B-3C4D/"), usb, card,
            internal, // Android lists it too
            VolumeInfo("/storage/self", "x", isPrimary = false),
            VolumeInfo("/storage/emulated/0", "x", isPrimary = false),
            VolumeInfo("/mnt/media_rw/1A2B-3C4D", "x", isPrimary = false),
        )
        assertEquals(listOf(internal, usb, card), StorageVolumes.arrange(internal, found))
        assertEquals(listOf(internal), StorageVolumes.arrange(internal, emptyList()))
    }

    @Test
    fun `a path belongs to the volume that contains it`() {
        val all = listOf(internal, card)
        fun of(path: String, mounted: Boolean = false) = StorageVolumes.volumeOf(path, all) { mounted }
        assertEquals(internal, of("/sdcard/Games"))
        assertEquals(internal, of("/storage/self/primary"))
        assertEquals(card, of("/storage/1A2B-3C4D/Games/X"))
        assertNull("similar name", of("/storage/1A2B-3C4D5/Games"))
        assertNull("not in the device", of("/storage/DEAD-BEEF/Games"))
        assertNull("not a volume", of("/data/x", mounted = true))
        // Mounted but left out of Android's list: still usable.
        assertEquals("/storage/DEAD-BEEF", of("/storage/DEAD-BEEF/Games", mounted = true)?.root)
    }

    @Test
    fun `the closest folder never leaves the volume`() {
        val root = card.root
        val there = setOf("/", "/storage", root, "$root/Games")
        fun near(path: String) = StorageVolumes.nearestFolder(path, root) { it in there }
        assertEquals("$root/Games", near("$root/Games/ACCELA/New"))
        assertEquals("$root/Games", near("$root/Games"))
        assertEquals(root, near("$root/Other/New"))
        assertEquals(root, near("/storage/emulated/0/Games"))
    }
}
