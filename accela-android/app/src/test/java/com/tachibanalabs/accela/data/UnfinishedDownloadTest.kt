package com.tachibanalabs.accela.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class UnfinishedDownloadTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun `the mark is there until the download ends`() {
        val game = File(tmp.root, "Game")
        assertFalse(UnfinishedDownload.isMarked(game))
        assertTrue("creates the folder it marks", UnfinishedDownload.mark(game))
        assertTrue("twice is fine: a resumed download", UnfinishedDownload.mark(game))
        assertTrue(UnfinishedDownload.isMarked(game))
        UnfinishedDownload.clear(game)
        assertFalse(UnfinishedDownload.isMarked(game))
        assertTrue(game.isDirectory)
    }

    @Test
    fun `the downloader still sees an empty folder`() {
        val game = File(tmp.root, "Game")
        UnfinishedDownload.mark(game)
        assertEquals(emptyList<File>(), game.walkTopDown().filter { it.isFile }.toList())
    }

    @Test
    fun `a saved game is finished even if the mark stayed`() {
        val game = File(tmp.root, "Game")
        UnfinishedDownload.mark(game)
        File(game, ".accela/meta.json").writeText("{}")
        assertFalse(UnfinishedDownload.isMarked(game))
    }

    @Test
    fun `an unfinished download is not an installed game`() {
        for (name in listOf("Half", "Copied by hand")) File(tmp.root, name).apply { mkdirs() }.resolve("game.exe").writeText("x")
        UnfinishedDownload.mark(File(tmp.root, "Half"))
        assertEquals(listOf("Copied by hand"), GameLibraryScanner.scan(tmp.root).games.map { it.name })
        UnfinishedDownload.clear(File(tmp.root, "Half"))
        assertEquals(2, GameLibraryScanner.scan(tmp.root).games.size)
    }

    // ---- Left by a version that didn't mark them -----------------------------------------------

    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    /** Real files of the downloader: one killed at 7%, one that finished. */
    private val interrupted = hex("e3e2e378c72ef01f061801")
    private val finished = hex("e3e2e578c72e70f0c993878ffa6e2eb20700")

    private fun left(name: String, state: ByteArray) = File(tmp.root, name).apply {
        File(this, ".DepotDownloader").mkdirs()
        File(this, ".DepotDownloader/depot.config").writeBytes(state)
        File(this, "game.exe").writeText("x")
    }

    @Test
    fun `an old partial folder is recognised, but nobody may remove it`() {
        val half = left("Half", interrupted)
        assertTrue(UnfinishedDownload.isUnfinished(half))
        assertFalse("it may have been there before the download", UnfinishedDownload.isMarked(half))
        left("Whole", finished)
        assertEquals(listOf("Whole"), GameLibraryScanner.scan(tmp.root).games.map { it.name })
        File(half, ".accela").mkdirs()
        File(half, ".accela/meta.json").writeText("{}")
        assertFalse("a saved game", UnfinishedDownload.isUnfinished(half))
    }

    @Test
    fun `a state that can't be read proves nothing`() {
        val broken = listOf(
            ByteArray(0),
            interrupted.copyOf(5),
            "not a state".toByteArray(),
            ByteArray(70_000) { 1 },
            deflated(hex("0a0e08ee0710ffffff")),
            deflated(hex("0affffffffffffffffff01")),
            deflated(hex("12021001")),
        )
        for ((i, state) in broken.withIndex()) assertFalse("$i", UnfinishedDownload.isUnfinished(left("g$i", state)))
        assertFalse(UnfinishedDownload.isUnfinished(tmp.newFolder("Copied by hand")))
    }

    @Test
    fun `one missing part is enough`() {
        // Part 1006 installed, part 1007 not.
        val state = deflated(hex("0a0d08ee0710c1e4e4e1e28ed9a23f" + "0a0e08ef0710ffffffffffffffffff01"))
        assertTrue(UnfinishedDownload.isUnfinished(left("Half", state)))
    }

    private fun deflated(data: ByteArray): ByteArray {
        val deflater = java.util.zip.Deflater(9, true)
        deflater.setInput(data)
        deflater.finish()
        val out = ByteArray(256)
        return out.copyOf(deflater.deflate(out)).also { deflater.end() }
    }
}
