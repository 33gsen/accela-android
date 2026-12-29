package com.tachibanalabs.accela.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DestinationAccessTest {
    @get:Rule val tmp = TemporaryFolder()

    private val internal = VolumeInfo("/storage/emulated/0", "Internal storage", isPrimary = true, freeBytes = 1000L)
    private val card = VolumeInfo("/storage/1A2B-3C4D", "SD card", isPrimary = false, freeBytes = 1000L)

    private fun issue(volume: VolumeInfo?, sdk: Int = 33, permission: Boolean = true, allFiles: Boolean = false, writes: Boolean = true, path: String = "${volume?.root ?: "/storage/DEAD-BEEF"}/Games") =
        DestinationAccess.issue(path, volume, permission, allFiles, sdk) { _, _ -> writes }

    @Test
    fun `a write that works settles it, whatever the version or the permissions say`() {
        for (sdk in 26..36) {
            assertNull(issue(internal, sdk))
            assertNull(issue(card, sdk))
        }
    }

    @Test
    fun `a refused write offers what can still solve it`() {
        assertEquals(DestinationIssue.NEEDS_ALL_FILES, issue(card, sdk = 30, writes = false))
        assertEquals(DestinationIssue.NEEDS_ALL_FILES, issue(card, sdk = 36, writes = false))
        assertEquals("already given", DestinationIssue.BLOCKED, issue(card, sdk = 33, allFiles = true, writes = false))
        // There is no such access before Android 11: nothing to offer but another folder.
        assertEquals(DestinationIssue.CARD_NEEDS_ANDROID_11, issue(card, sdk = 29, allFiles = true, writes = false))
        assertEquals(DestinationIssue.BLOCKED, issue(internal, sdk = 29, allFiles = true, writes = false))
    }

    @Test
    fun `what can be told without writing is never tried`() {
        fun untried(volume: VolumeInfo?, path: String, permission: Boolean = true) =
            DestinationAccess.issue(path, volume, permission, true, 33) { _, _ -> error("tried to write") }
        assertEquals(DestinationIssue.VOLUME_MISSING, untried(null, "/storage/DEAD-BEEF/Games"))
        assertEquals(DestinationIssue.OUTSIDE, untried(null, "/data/local/tmp"))
        assertEquals(DestinationIssue.OUTSIDE, untried(card, "/storage/1A2B-3C4D/../../data"))
        assertEquals(DestinationIssue.READ_ONLY, untried(card.copy(isReadOnly = true), "/storage/1A2B-3C4D/G"))
        assertEquals(DestinationIssue.NO_PERMISSION, untried(internal, "/sdcard/G", permission = false))
        assertEquals(DestinationIssue.FULL, untried(card.copy(freeBytes = 0L), "/storage/1A2B-3C4D/G"))
    }

    @Test
    fun `the write test leaves the folder as it was`() {
        val root = tmp.root
        File(root, "Games").mkdirs()
        File(root, "Games/save.dat").writeText("mine")
        assertTrue(DestinationAccess.canWrite("${root.path}/Games/ACCELA/New Game", root.path))
        assertEquals("no folder and no leftover", listOf("save.dat"), File(root, "Games").list()!!.toList())
        assertEquals("mine", File(root, "Games/save.dat").readText())
    }

    @Test
    fun `a folder that refuses is refused`() {
        val locked = tmp.newFolder("locked").apply { setWritable(false) }
        assumeFalse("running as root", locked.canWrite())
        assertFalse(DestinationAccess.canWrite(locked.path, locked.path))
        assertFalse(DestinationAccess.canWrite("/does/not/exist", "/does/not/exist"))
    }

    @Test
    fun `a file is not a folder, wherever it is on the way`() {
        val file = "/storage/emulated/0/Games/notes.txt"
        fun at(path: String, volume: VolumeInfo = internal) =
            DestinationAccess.issue(path, volume, true, true, 33, isFile = { it == file }) { _, _ -> true }
        assertEquals(DestinationIssue.NOT_A_FOLDER, at(file))
        assertEquals(DestinationIssue.NOT_A_FOLDER, at("$file/ACCELA/Game"))
        assertEquals("by its other name", DestinationIssue.NOT_A_FOLDER, at("/sdcard/Games/notes.txt"))
        assertNull(at("/storage/emulated/0/Games"))
        assertNull(at("/storage/emulated/0/Games/notes.txt.d"))
        assertNull(at("/storage/1A2B-3C4D/Games/notes.txt", card))
        // Without the permission nothing can be read: that comes first.
        assertEquals(
            DestinationIssue.NO_PERMISSION,
            DestinationAccess.issue(file, internal, false, true, 33, isFile = { true }) { _, _ -> true },
        )
    }

    @Test
    fun `the write test alone would accept a file, so it is asked first`() {
        val file = tmp.newFile("notes.txt").apply { writeText("mine") }
        val volume = VolumeInfo(tmp.root.path, "Internal storage", isPrimary = true, freeBytes = 1000L)
        assertTrue(DestinationAccess.canWrite(file.path, tmp.root.path))
        assertEquals(
            DestinationIssue.NOT_A_FOLDER,
            DestinationAccess.issue(file.path, volume, true, true, 33, isFile = { File(it).isFile }, canWrite = DestinationAccess::canWrite),
        )
        assertEquals("mine", file.readText())
    }
}
