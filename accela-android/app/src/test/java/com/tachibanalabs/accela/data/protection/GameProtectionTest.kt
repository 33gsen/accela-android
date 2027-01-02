package com.tachibanalabs.accela.data.protection

import com.tachibanalabs.accela.data.PublishedFile
import com.tachibanalabs.accela.data.ZipAppId
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GameProtectionTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun page(vararg notices: String, deck: String = "") =
        """<div id="appHubAppName" class="apphub_AppName" role="heading">Game</div> $deck ${notices.joinToString("\n")}"""

    private fun drm(text: String) = """<div class="DRM_notice">
        $text </div>"""

    private fun antiCheat(name: String, kernel: Boolean) =
        """<div class="anticheat_section ${if (kernel) "DRM_notice" else "anticheat_nonkernel_notice"}" > <div>Uses ${if (kernel) "Kernel Level Anti-Cheat" else "Anti-Cheat Software"}</div>
            <div class="anticheat_name">$name<span class="anticheat_uninstalls"> - Requires manual removal</span></div> </div>"""

    private val licence = """<div class="DRM_notice"data-panel="{}" role="button" > <div>Requires agreement to a 3rd-party EULA</div> <div><a>Denuvo EULA</a></div> </div>"""

    @Test
    fun `the store page tells Denuvo and the anti-cheat apart`() {
        val shadows = SteamNotices.page(page(drm("Incorporates 3rd-party DRM: Denuvo Anti-tamper<br>5 a day machine activation limit"), drm("Requires 3rd-Party Account: Ubisoft")))!!
        assertEquals(GameProtection(denuvo = true), shadows)
        val battlefield = SteamNotices.page(page(drm("Incorporates 3rd-party DRM: EA app required. Denuvo Anti-tamper"), antiCheat("EA Javelin Anticheat", kernel = true)))!!
        assertEquals(GameProtection(denuvo = true, antiCheat = true, names = listOf("EA Javelin")), battlefield)
        val finals = SteamNotices.page(page(antiCheat("Denuvo", kernel = true)))!!
        assertEquals("Denuvo's anti-cheat isn't its lock", GameProtection(antiCheat = true, names = listOf("Denuvo Anti-Cheat")), finals)
    }

    @Test
    fun `a game with nothing doesn't warn, and other notices aren't taken for one`() {
        assertFalse(SteamNotices.page(page(licence, drm("Requires 3rd-Party Account: EA Account")))!!.warns)
        assertFalse(SteamNotices.page(page())!!.warns)
        assertNull("the store's front page, where a game that isn't sold here leads", SteamNotices.page("<html>Denuvo</html>"))
    }

    @Test
    fun `an anti-cheat that only watches matches is a milder warning`() {
        assertTrue(SteamNotices.page(page(antiCheat("VAC (Valve Anti-Cheat)", kernel = false)))!!.let { it.onlineOnly && it.names == listOf("VAC") })
        assertFalse("it stops the game, whatever the page calls it", SteamNotices.page(page(antiCheat("Easy Anti-Cheat", kernel = false)))!!.onlineOnly)
        val own = SteamNotices.page(page(antiCheat("Server-side: the game uploads your run and our server drives it again", kernel = false)))!!
        assertEquals("an explanation is no name", GameProtection(antiCheat = true, onlineOnly = true), own)
        assertEquals(listOf("RedKard"), SteamNotices.page(page(antiCheat("RedKard (1047 Games)", kernel = true)))!!.names)
    }

    @Test
    fun `Steam's own test counts when the publisher says nothing`() {
        val siege = SteamNotices.page(page(deck = """<div data-props="#SteamFrame_TestResult_UnsupportedAntiCheatConfiguration">"""))!!
        assertTrue(siege.antiCheat && !siege.onlineOnly)
    }

    @Test
    fun `the short answer only knows Denuvo`() {
        fun details(notice: String) = SteamNotices.details("""{"10":{"success":true,"data":{"name":"G"$notice}}}""", "10")
        assertTrue(details(""","drm_notice":"Denuvo"""")!!.denuvo)
        assertFalse(details(""","drm_notice":"Denuvo Anti-Cheat"""")!!.denuvo)
        assertFalse(details("")!!.warns)
        assertNull(SteamNotices.details("""{"10":{"success":false}}""", "10"))
        assertNull(SteamNotices.details("null", "10"))
    }

    @Test
    fun `of two answers the worse one counts`() {
        val mild = GameProtection(antiCheat = true, names = listOf("VAC"), onlineOnly = true)
        val lock = GameProtection(denuvo = true)
        assertEquals(GameProtection(denuvo = true, antiCheat = true, names = listOf("VAC"), onlineOnly = true), lock + mild)
        assertFalse((mild + GameProtection(antiCheat = true, names = listOf("BattlEye"))).onlineOnly)
        assertEquals(mild, mild + GameProtection())
        assertEquals(mild, mild + null)
    }

    @Test
    fun `the list that ships is whole`() {
        val folder = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "protection") }.first { File(it, "games.json").isFile }
        val text = File(folder, "games.json").readText()
        val games = ProtectionListCodec.decode(text)!!.games
        assertEquals("every game can be read", Regex("(?m)^\"\\d+\":").findAll(text).count(), games.size)
        assertTrue(File(folder, "games.json").length() < ProtectionRepository.MAX_BYTES)
        for (id in listOf("2358720", "3159330", "2246340")) assertTrue("Denuvo in $id", games.getValue(id).denuvo)
        for (id in listOf("1938090", "1172470", "359550", "578080", "1085660", "271590", "3240220", "252490", "1245620"))
            assertTrue("anti-cheat in $id", games.getValue(id).let { it.antiCheat && !it.onlineOnly })
        assertTrue("VAC is the mild kind", games.getValue("730").onlineOnly)
        for (id in listOf("413150", "1086940", "1091500")) assertNull("$id has neither", games[id])
    }

    @Test
    fun `a list this ACCELA can't read is not used`() {
        fun list(version: Int, games: String) = """{"version":$version,"updated":"1","games":{$games}}"""
        assertNull(ProtectionListCodec.decode(list(2, """"10":{"denuvo":true}""")))
        assertNull(ProtectionListCodec.decode(list(1, "")))
        assertNull(ProtectionListCodec.decode("nonsense"))
        val games = ProtectionListCodec.decode(list(1, """"10":{"name":"A","denuvo":true},"20":{"antiCheat":["VAC"],"onlineOnly":true},"30":{"antiCheat":[]},"40":{"name":"B"}"""))!!.games
        assertEquals(setOf("10", "20", "30"), games.keys)
        assertEquals(GameProtection(antiCheat = true), games["30"])
    }

    private fun repository(steam: suspend (String) -> String?) =
        ProtectionRepository(PublishedFile(File(tmp.root, "saved.json"), { null }, { null }), steam, io = Dispatchers.Unconfined)

    @Test
    fun `without the page the short answer is asked, and no answer isn't remembered`() = runBlocking {
        val asked = mutableListOf<String>()
        var online = false
        val repository = repository { url ->
            asked += url
            if (!online) throw IOException("offline")
            if ("appdetails" in url) """{"10":{"success":true,"data":{"drm_notice":"Denuvo"}}}""" else "<html>front page</html>"
        }
        assertNull(repository.ask("10"))
        assertEquals(2, asked.size)
        online = true
        assertEquals(GameProtection(denuvo = true), repository.ask("10"))
        repository.ask("10")
        assertEquals("an answer is kept", 4, asked.size)
    }

    @Test
    fun `a zip says which game it is for`() {
        fun zip(vararg files: Pair<String, String>) = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { z -> files.forEach { (name, text) -> z.putNextEntry(ZipEntry(name)); z.write(text.toByteArray()); z.closeEntry() } }
        }.toByteArray().let(::ByteArrayInputStream)
        assertEquals("730", ZipAppId.read(zip("731_99.manifest" to "x", "anything.lua" to "-- made for 99999\naddappid(730) -- Game\naddappid(731, 1, \"key\")")))
        assertNull(ZipAppId.read(zip("readme.txt" to "addappid(10)")))
        assertNull(ZipAppId.read(ByteArrayInputStream("not a zip".toByteArray())))
    }
}
