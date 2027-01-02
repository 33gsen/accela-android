package com.tachibanalabs.accela.data

import com.tachibanalabs.accela.bridge.PartialGameCleanup
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Packages as Hubcap sends them, small enough to read. */
internal object TestManifests {
    fun sha(text: String): ByteArray = MessageDigest.getInstance("SHA-1").digest(text.toByteArray())

    private fun ByteArrayOutputStream.varint(value: Long) {
        var v = value
        while (v >= 0x80) { write((v and 0x7F or 0x80).toInt()); v = v ushr 7 }
        write(v.toInt())
    }

    private fun ByteArrayOutputStream.bytes(field: Int, value: ByteArray) { varint(field * 8L + 2); varint(value.size.toLong()); write(value) }
    private fun ByteArrayOutputStream.number(field: Int, value: Long) { varint(field * 8L); varint(value) }
    private fun section(magic: Int, body: ByteArray) =
        ByteBuffer.allocate(8 + body.size).order(ByteOrder.LITTLE_ENDIAN).putInt(magic).putInt(body.size).put(body).array()

    /** Windows paths to contents; a path ending in `\` is a folder. */
    fun manifest(files: Map<String, String>, encrypted: Boolean = false, createdAt: Long = 1_700_000_000): ByteArray {
        val payload = ByteArrayOutputStream()
        for ((name, text) in files) {
            val file = ByteArrayOutputStream()
            file.bytes(1, name.trimEnd('\\').toByteArray())
            file.number(2, text.length.toLong())
            file.number(3, if (name.endsWith("\\")) 0x40L else 0L)
            file.bytes(4, ByteArray(20))
            file.bytes(5, sha(text))
            payload.bytes(1, file.toByteArray())
        }
        val meta = ByteArrayOutputStream().apply { number(1, 300); number(3, createdAt); number(4, if (encrypted) 1 else 0) }
        return section(0x71F617D0, payload.toByteArray()) + section(0x1F4812BE, meta.toByteArray())
    }

    fun zip(file: File, vararg depots: Pair<String, Map<String, String>>): File = file.also {
        ZipOutputStream(it.outputStream()).use { out ->
            for ((name, files) in depots) {
                out.putNextEntry(ZipEntry("$name.manifest"))
                out.write(manifest(files))
                out.closeEntry()
            }
        }
    }
}

/** Taking DLC out of a game: only what is its own, and the game as it was when something goes wrong. */
class DepotFilesTest {
    @get:Rule val tmp = TemporaryFolder()

    private val game get() = File(tmp.root, "Game")
    private val base = mapOf("Game.exe" to "game exe", "data\\" to "", "data\\common.pak" to "same", "data\\music\\one.ogg" to "1")
    private val dlc = mapOf("data\\common.pak" to "same", "Data\\Music\\two.ogg" to "2", "dlc\\deep\\map.bin" to "map")
    private val patch = mapOf("Game.exe" to "dlc exe", "patch\\a.bin" to "a")
    private val all = listOf(InstalledDepot("11", "100"), InstalledDepot("12", "200"), InstalledDepot("13", "300"))

    private fun write(files: Map<String, String>) = files.filterKeys { !it.endsWith("\\") }.forEach { (path, text) ->
        // On the phone "Data" and "data" are the same folder.
        File(game, path.replace('\\', '/').replace("Data/Music", "data/music")).apply { parentFile!!.mkdirs(); writeText(text) }
    }

    private fun package_() = TestManifests.zip(File(tmp.root, "p.zip"), "11_100" to base, "12_200" to dlc, "13_300" to patch)
    private fun left() = game.walkTopDown().onEnter { it.name != ".accela" }.filter { it.isFile }.map { it.relativeTo(game).path }.toSet()
    private fun text(path: String) = File(game, path).readText()

    @Test
    fun `a package says what each depot has and when it was made`() {
        val zip = TestManifests.zip(File.createTempFile("accela", ".zip").apply { deleteOnExit() }, "1_10" to mapOf("Data\\A.pak" to "a", "Data\\" to ""), "2_20" to mapOf("b" to "b"))
        assertEquals(mapOf("1" to PackedDepot(setOf("data/a.pak"), 1_700_000_000)), DepotFiles.packed(zip, listOf("1", "3")))
        assertNull(DepotManifest.createdAt(byteArrayOf(1, 2, 3)))
    }

    @Test
    fun `a manifest gives files, not folders`() {
        val files = DepotManifest.files(TestManifests.manifest(base))!!
        assertEquals(listOf("Game.exe", "data/common.pak", "data/music/one.ogg"), files.map { it.path })
        assertEquals(TestManifests.sha("game exe").joinToString("") { "%02x".format(it) }, files.first().sha)
        assertNull("its names can't be trusted", DepotManifest.files(TestManifests.manifest(base, encrypted = true)))
        assertNull(DepotManifest.files("not a manifest".toByteArray()))
        assertNull(DepotManifest.files(TestManifests.manifest(base).copyOf(40)))
    }

    @Test
    fun `only the exact build counts`() {
        val lists = DepotFiles.read(package_(), listOf(InstalledDepot("11", "100"), InstalledDepot("12", "999"), InstalledDepot("13")))
        assertEquals(setOf("11"), lists.keys)
    }

    @Test
    fun `what is only the DLC's goes, with its folders`() {
        write(base + dlc)
        val installed = all.take(2)
        val removal = DepotFiles.removal(game, DepotFiles.read(package_(), installed), listOf("11", "12"), setOf("12"))!!
        assertTrue("the shared file is the same one", removal.restore.isEmpty())
        assertTrue(DepotFiles.delete(game, removal.delete))
        assertEquals(setOf("Game.exe", "data/common.pak", "data/music/one.ogg"), left())
        assertFalse(File(game, "dlc").exists())
    }

    @Test
    fun `a file of the game the DLC replaced has to come back`() {
        write(base + dlc + patch)
        val lists = DepotFiles.read(package_(), all)
        val removal = DepotFiles.removal(game, lists, listOf("11", "12", "13"), setOf("13"))!!
        assertEquals(setOf("11"), removal.restore)
        assertEquals("never deleted", listOf("patch/a.bin"), removal.delete.map { it.path })
        // Already the game's own: nothing to bring back. Also when the compatibility stands in for it.
        write(mapOf("Game.exe" to "game exe"))
        assertTrue(DepotFiles.removal(game, lists, listOf("11", "12", "13"), setOf("13"))!!.restore.isEmpty())
        write(mapOf("Game.exe" to "swapped", "Game.exe.valve" to "game exe"))
        assertTrue(DepotFiles.removal(game, lists, listOf("11", "12", "13"), setOf("13"))!!.restore.isEmpty())
    }

    @Test
    fun `without every list nothing is removed`() {
        val lists = DepotFiles.read(package_(), all)
        assertNull(DepotFiles.removal(game, lists - "11", listOf("11", "12"), setOf("12")))
        assertNull(DepotFiles.removal(game, lists - "12", listOf("11", "12"), setOf("12")))
    }

    @Test
    fun `nothing outside the game is touched`() {
        write(base)
        val outside = File(tmp.root, "mine.txt").apply { writeText("mine") }
        val folder = File(tmp.root, "other").apply { mkdirs(); File(this, "save.dat").writeText("save") }
        java.nio.file.Files.createSymbolicLink(File(game, "link").toPath(), folder.toPath())
        DepotFiles.delete(game, listOf("../mine.txt", "data/../../mine.txt", "link/save.dat", "/etc/hosts", "").map { DepotFile(it) })
        assertEquals("mine", outside.readText())
        assertTrue(File(folder, "save.dat").exists())
    }

    @Test
    fun `the manifests stay with the game`() {
        write(base)
        File(game, ".accela").mkdirs()
        DepotFiles.keep(game, package_(), all)
        assertEquals(setOf("11", "12", "13"), DepotFiles.kept(game, all).keys)
        // An update brought another 11; what didn't change is kept from before.
        val now = listOf(InstalledDepot("11", "101"), InstalledDepot("12", "200"))
        DepotFiles.keep(game, TestManifests.zip(File(tmp.root, "new.zip"), "11_101" to base, "12_201" to dlc), now)
        assertEquals(setOf("11", "12"), DepotFiles.kept(game, now).keys)
        assertFalse(File(game, ".accela/manifests.zip.tmp").exists())
        DepotFiles.keep(game, package_(), now.take(1))
        assertFalse("with one part there is nothing to take out", File(game, ".accela/manifests.zip").exists())
    }

    @Test
    fun `a change that didn't finish is undone`() {
        write(base)
        val incoming = DepotFiles.read(package_(), all).filterKeys { it == "13" || it == "12" }.values.flatten()
        DepotFiles.begin(game, incoming)
        assertTrue(DepotFiles.isChanging(game))
        assertEquals("only what would be replaced", listOf("Game.exe"), File(game, ".accela/changing/before").walkTopDown().filter { it.isFile }.map { it.name }.toList())
        write(dlc + patch)
        DepotFiles.undo(game)
        assertEquals(setOf("Game.exe", "data/common.pak", "data/music/one.ogg"), left())
        assertEquals("game exe", text("Game.exe"))
        assertEquals("same", text("data/common.pak"))
        assertFalse(DepotFiles.isChanging(game))
    }

    @Test
    fun `a change that finished stays`() {
        write(base)
        DepotFiles.begin(game, DepotFiles.read(package_(), all).getValue("13"))
        write(patch)
        DepotFiles.settle(game)
        DepotFiles.undo(game)
        assertEquals("dlc exe", text("Game.exe"))
        assertTrue(File(game, "patch/a.bin").exists())
    }

    @Test
    fun `cut short before it began, nothing is undone`() {
        write(base + dlc)
        File(game, ".accela/changing/before").mkdirs()
        DepotFiles.undo(game)
        assertEquals(5, left().size)
        assertFalse(DepotFiles.isChanging(game))
    }

    @Test
    fun `a cancelled download never passes for a game while it is deleted`() {
        write(base)
        UnfinishedDownload.mark(game)
        // What can't be deleted yet stands for the thousands of files still to go.
        val stuck = File(game, "data").apply { setWritable(false) }
        PartialGameCleanup.remove(game)
        assertTrue(UnfinishedDownload.isUnfinished(game) || !game.exists())
        stuck.setWritable(true)
        assertTrue(PartialGameCleanup.remove(game))
        assertFalse(game.exists())
    }

    @Test
    fun `the saved data forgets the DLC, and updates know it was left out`() {
        val meta = File(game, ".accela/meta.json").apply { parentFile!!.mkdirs() }
        meta.writeText("""{"appid":"10","mine":1,"size":30,"depots":[{"id":"11","size":20,"manifestId":"100"},{"id":"12","size":10,"manifestId":"200"}],"available_depots":["11","12"]}""")
        InstallMetaWriter.removeDepots(game, setOf("12"), listOf("11", "12", "14"), "now")
        val saved = Json.parseToJsonElement(meta.readText()).jsonObject
        assertEquals(listOf("11"), saved.getValue("depots").jsonArray.map { it.jsonObject.getValue("id").jsonPrimitive.content })
        assertEquals(listOf("100"), saved.getValue("manifests").jsonArray.map { it.jsonPrimitive.content })
        assertEquals("20", saved.getValue("size").jsonPrimitive.content)
        assertEquals(listOf("11", "12", "14"), saved.getValue("available_depots").jsonArray.map { it.jsonPrimitive.content })
        assertEquals("1", saved.getValue("mine").jsonPrimitive.content)
    }
}
