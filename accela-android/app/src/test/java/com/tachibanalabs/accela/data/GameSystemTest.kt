package com.tachibanalabs.accela.data

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** One AppID, one copy per system: which contents each of them takes. */
class GameSystemTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun depot(id: String, vararg os: String, language: String? = null) = SteamDepot(id, os = os.toList(), language = language, manifest = SteamManifest("m$id", sizeBytes = 10))

    // As Steam publishes Hollow Knight and Balatro; the package gives no system for any of them.
    private val steam = SteamAppInfo("1", depots = listOf(depot("11", "windows"), depot("12", "macos"), depot("13", "linux"), depot("14"), depot("15", language = "german")))
    private val zip = Json.parseToJsonElement("""{"appid":"1","depots":[{"id":"11"},{"id":"12"},{"id":"13"},{"id":"14"},{"id":"15"}]}""")

    private fun chosen(system: GameSystem) = DepotListParser.parse(zip).chosenFor(system, steam).depots.filter { it.selectedByDefault }.map { it.id }

    @Test
    fun `each copy takes its own contents and the shared ones`() {
        assertEquals("a PC game no longer brings the Mac files along", listOf("11", "14"), chosen(GameSystem.WINDOWS))
        assertEquals(listOf("13", "14"), chosen(GameSystem.LINUX))
        assertEquals(listOf("12", "14"), chosen(GameSystem.MAC))
    }

    @Test
    fun `a package without that copy says so`() {
        val windowsOnly = DepotListParser.parse(Json.parseToJsonElement("""{"appid":"1","depots":[{"id":"11"},{"id":"14"}]}""")).chosenFor(GameSystem.LINUX, steam)
        assertFalse(windowsOnly.has(GameSystem.LINUX))
        assertTrue(DepotListParser.parse(zip).chosenFor(GameSystem.LINUX, steam).has(GameSystem.LINUX))
    }

    @Test
    fun `names and folders`() {
        assertEquals(GameSystem.MAC, GameSystem.of("macOS"))
        assertEquals(null, GameSystem.of("none"))
        assertEquals(listOf("", " (Linux)", " (macOS)"), GameSystem.entries.map { it.folderSuffix })
    }

    @Test
    fun `the folder remembers its system, its version and what was made from it`() {
        val dir = tmp.newFolder("Game (Linux)")
        val done = Json.parseToJsonElement("""{"appid":"1","buildid":"7","final_bytes":10,"depots":[{"id":"13","size":10,"manifest":"m13"}]}""").jsonObject
        InstallMetaWriter.write(dir, done, InstallRecord("1", "Game", "HUBCAP", "g.zip", listOf("13"), isUpdate = false, toBuild = null, system = GameSystem.LINUX, port = "a/b"), "now")
        InstallMetaWriter.markPrepared(dir, "a/b")
        val meta = GameLibraryScanner.readMeta(dir)!!
        assertEquals(Triple(GameSystem.LINUX, "a/b", mapOf("a/b" to "7")), Triple(meta.system, meta.port, meta.prepared))
        val installed = InstalledGame(dir.path, "Game", "1").withMeta(meta)
        assertTrue(installed.isForAndroid)
        assertEquals(mapOf("a/b" to "7"), installed.prepared)
        assertFalse(File(dir, ".accela/meta.json.tmp").exists())
        assertFalse(InstalledGame("/x", "PC game", "1").isForAndroid)
    }
}
