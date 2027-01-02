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
    fun `the DLC comes along unless it was left out, and never decides for the game`() {
        val dlc = SteamAppInfo("1", depots = listOf(depot("11", "windows", language = "japanese"), depot("14").copy(dlcAppId = "70"), depot("12", "macos")))
        val list = DepotListParser.parse(Json.parseToJsonElement("""{"appid":"1","depots":[{"id":"11"},{"id":"12"},{"id":"14"},{"id":"99","desc":"Some DLC"}]}""")).chosenFor(GameSystem.WINDOWS, dlc)
        assertEquals(setOf("11", "14", "99"), list.defaultSelection)
        assertEquals("99 isn't on Steam's list: its name says what it is", setOf("11"), list.selectionWithout(setOf("70")))
        assertEquals("nothing left out", list.defaultSelection, list.selectionWithout(emptySet()))
        val only = DepotListParser.parse(Json.parseToJsonElement("""{"appid":"1","depots":[{"id":"14"}]}""")).chosenFor(GameSystem.WINDOWS, dlc)
        assertEquals("nothing but DLC: all of it", setOf("14"), only.selectionWithout(setOf("70")))
    }

    @Test
    fun `DLC the package has no key for doesn't keep the game from coming`() {
        val text = """{"appid":"1","depots":[{"id":"11","available":true},{"id":"14","available":true,"dlcappid":"70"},{"id":"16","available":false,"dlcappid":"70"}]}"""
        val steam = SteamAppInfo("1", depots = listOf(depot("11"), depot("14").copy(dlcAppId = "70"), depot("16").copy(dlcAppId = "70")))
        listOf(null, steam).forEach { info ->
            val list = DepotListParser.parse(Json.parseToJsonElement(text)).chosenFor(GameSystem.WINDOWS, info)
            assertEquals(setOf("11", "14"), list.defaultSelection)
            assertEquals("the package says whose it is", setOf("11"), list.selectionWithout(setOf("70")))
        }
        val broken = DepotListParser.parse(Json.parseToJsonElement("""{"appid":"1","depots":[{"id":"11","available":false},{"id":"12","available":true}]}"""))
        assertEquals("a part of the game itself is asked for, and refused, never skipped", setOf("11", "12"), broken.defaultSelection)
    }

    @Test
    fun `Steam decides whose a part is, and DLC it doesn't list follows the others`() {
        val steam = SteamAppInfo("1", depots = listOf(depot("11"), depot("14").copy(dlcAppId = "70")))
        val list = DepotListParser.parse(Json.parseToJsonElement("""{"appid":"1","depots":[{"id":"11","dlcappid":"70"},{"id":"14"},{"id":"15","dlcappid":"70"},{"id":"16","dlcappid":"90"}]}""")).chosenFor(GameSystem.WINDOWS, steam)
        assertEquals(setOf("11", "14", "15", "16"), list.defaultSelection)
        assertEquals(setOf("11"), list.selectionWithout(setOf("70")))
    }

    @Test
    fun `only the DLC that was left out stays out`() {
        val two = SteamAppInfo("1", depots = listOf(depot("11"), depot("14").copy(dlcAppId = "70"), depot("15").copy(dlcAppId = "70"), depot("16").copy(dlcAppId = "71")))
        val list = DepotListParser.parse(Json.parseToJsonElement("""{"appid":"1","depots":[{"id":"11"},{"id":"14"},{"id":"15"},{"id":"16"},{"id":"99","desc":"Some DLC"}]}""")).chosenFor(GameSystem.WINDOWS, two)
        assertEquals("both parts of it", setOf("11", "16", "99"), list.selectionWithout(setOf("70")))
        assertEquals(setOf("11"), list.selectionWithout(setOf("70", "71")))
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
