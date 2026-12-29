package com.tachibanalabs.accela.data

import com.tachibanalabs.accela.util.StoragePaths
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** A folder in the Library can be deleted from there, so a photo album must never look like a game. */
class GameFoldersTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun file(path: String) = File(tmp.root, path).apply { parentFile!!.mkdirs(); writeText("x") }
    private fun games(volumeRoot: Boolean) =
        tmp.root.listFiles()!!.filter { GameFolders.isGame(it, tmp.root, volumeRoot) }.map { it.name }.sorted()

    @Test
    fun `at the root of a card only what proves to be a game is one`() {
        file("DCIM/Camera/me.jpg")
        file("Trip 2026/beach.jpg")
        file("Download/setup.exe")
        file("Android/data/x")
        file("Games/Balatro/Balatro.exe")
        file(".hidden/a.exe")
        file("Balatro/Balatro.exe")
        file("From ACCELA/.accela/meta.json")
        UnfinishedDownload.mark(File(tmp.root, "Halfway").apply { mkdirs() })
        assertEquals(listOf("Balatro", "From ACCELA", "Halfway"), games(volumeRoot = true))
    }

    @Test
    fun `in a folder made for games every folder still counts`() {
        file("No executable/data.pak")
        file("Music/track.ogg")
        file(".hidden/a.exe")
        assertEquals(listOf("Music", "No executable"), games(volumeRoot = false))
    }

    @Test
    fun `the root of a volume is told from a folder in it`() {
        for (root in listOf("/storage/1A2B-3C4D", "/storage/1A2B-3C4D/", "/sdcard", StoragePaths.primaryExternal().path)) assertTrue(root, StoragePaths.isVolumeRoot(root))
        for (inside in listOf("/storage/1A2B-3C4D/Games", "/sdcard/Games/Pc", "/storage")) assertFalse(inside, StoragePaths.isVolumeRoot(inside))
    }
}
