package com.tachibanalabs.accela.data.ports

import java.io.File
import java.io.IOException
import java.util.zip.ZipFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PortFilesTest {
    @get:Rule
    val tmp = TemporaryFolder()
    private lateinit var game: File
    private lateinit var storage: File

    private val zip = PortTake(PortHandover.ZIP, what = listOf("**"))

    @Before
    fun setUp() {
        game = tmp.newFolder("Hollow Knight (Linux)")
        storage = tmp.newFolder("sdcard")
        for (path in listOf("game.x86_64", "Data/level0", "Data/Mono/x.dll", ".accela/meta.json", ".DepotDownloader/state", "music.GRO")) {
            File(game, path).apply { parentFile!!.mkdirs() }.writeText("content of $path")
        }
    }

    private fun zipped() = ZipFile(PortFiles.zipOf(game)).use { z -> z.entries().asSequence().map { it.name }.toSet() }

    @Test
    fun `the zip has the game and nothing of ACCELA's`() {
        assertFalse(PortFiles.isInPlace(game, storage, zip))
        PortFiles.prepare(game, storage, zip)
        assertEquals(setOf("game.x86_64", "Data/level0", "Data/Mono/x.dll", "music.GRO"), zipped())
        assertEquals("Hollow Knight (Linux).zip", PortFiles.fileFor(game, zip)!!.name)
        // Again, after an update: the old zip doesn't go into the new one.
        PortFiles.prepare(game, storage, zip)
        assertEquals(4, zipped().size)
        assertTrue(PortFiles.isInPlace(game, storage, zip))
    }

    @Test
    fun `stopping or lacking space leaves no half zip`() {
        assertThrows(IOException::class.java) { PortFiles.prepare(game, storage, zip, active = { false }) }
        val e = assertThrows(PortSpaceException::class.java) { PortFiles.prepare(game, storage, zip, free = { 1000L }) }
        assertTrue(e.missing > 0)
        assertEquals(emptyList<String>(), game.list()!!.filter { it.contains(".zip") })
    }

    @Test
    fun `places only the files the app reads and doesn't copy them twice`() {
        val take = PortTake(PortHandover.PLACE, to = "Serious", what = listOf("*.gro", "Data/**"))
        PortFiles.prepare(game, storage, take)
        val target = File(storage, "Serious")
        assertEquals(setOf("music.GRO", "Data/level0", "Data/Mono/x.dll"), target.walkTopDown().filter { it.isFile }.map { it.relativeTo(target).invariantSeparatorsPath }.toSet())
        assertTrue(PortFiles.isInPlace(game, storage, take))
        // Nothing left to copy: it needs no room either.
        val progress = mutableListOf<Float>()
        PortFiles.prepare(game, storage, take, onProgress = { progress += it })
        assertEquals(emptyList<Float>(), progress)
    }

    @Test
    fun `another game's files are not taken for the right ones`() {
        assertThrows(PortFilesMissingException::class.java) {
            PortFiles.prepare(game, storage, PortTake(PortHandover.PLACE, to = "X", what = listOf("missing/*.pak")))
        }
        assertFalse(File(storage, "X").exists())
        assertNull(PortFiles.fileFor(game, PortTake(PortHandover.FILE, what = listOf("ftl.dat"))))
        assertEquals("level0", PortFiles.fileFor(game, PortTake(PortHandover.FILE, what = listOf("ftl.dat", "LEVEL0")))!!.name)
    }

    @Test
    fun `patterns stay in their folder unless they say otherwise`() {
        assertTrue(PortFiles.glob("*.gro").matches("A.GRO"))
        assertFalse(PortFiles.glob("*.gro").matches("sub/a.gro"))
        assertTrue(PortFiles.glob("art/**").matches("art/x/y.dds"))
        assertFalse(PortFiles.glob("a.b").matches("axb"))
        assertTrue(PortFiles.glob("**").matches("any/thing"))
    }

    @Test
    fun `remembers what it installed and offers only files that exist`() {
        val store = PortStore.of(tmp.root)
        store.installed("com.b", 5L, "https://x/b.apk")
        assertTrue(store.offer(listOf(File(game, "game.x86_64").path, File(game, "gone").path)))
        assertFalse(store.offer(listOf(File(game, "game.x86_64").path, File(game, "gone").path)))
        val again = PortStore.of(tmp.root)
        assertEquals(mapOf("com.b" to 5L), again.installedSizes())
        assertEquals(listOf("game.x86_64"), again.files().map { it.name })
    }
}
