package com.tachibanalabs.accela.data.ports

import com.tachibanalabs.accela.data.GameSystem
import com.tachibanalabs.accela.data.PublishedFile
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PortCatalogTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun list(vararg versions: String, updated: String = "2026-12-31", schema: Int = 1) =
        """{"schema":$schema,"updated":"$updated","games":{"10":{"name":"Game","versions":[${versions.joinToString()}]}}}"""

    private fun version(extra: String = "", needs: String = "windows", take: String = """"take":{"as":"folder"},""", url: String = "https://x/a.apk") =
        """{"repo":"a/b","name":"B","needs":"$needs",$take$extra"package":"com.b","signer":"AB","stars":3,"downloads":70,"apk":{"url":"$url","size":5}}"""

    private fun only(text: String): PortVersion? = PortCatalogCodec.decode(text)?.games?.get("10")?.versions?.single()

    @Test
    fun `reads what a version needs and how it takes it`() {
        val linux = only(list(version(""""line":{"en":"New","pt":"Nova"},"screens":2,"clean":true,""", "linux", """"take":{"as":"zip","what":["**"]},""")))!!
        assertEquals(PortNeed.GAME to GameSystem.LINUX, linux.need to linux.system)
        assertEquals(PortTake(PortHandover.ZIP, what = listOf("**")), linux.take)
        assertTrue(linux.twoScreens && linux.clean && linux.isComplete)
        assertEquals(PortLine("New", "Nova"), linux.line)
        assertEquals("ab", linux.signer)
        assertEquals("https://github.com/a/b", linux.page)
        assertEquals(PortNeed.NOTHING, only(list(version(needs = "none", take = "")))!!.need)
        assertEquals(PortNeed.ACCOUNT, only(list(version(needs = "account", take = "")))!!.need)
        val console = only(list(version(needs = "console:xbox360", take = "")))!!
        assertEquals(PortNeed.OWN to "xbox360", console.need to console.copy)
    }

    @Test
    fun `what this app does not know sends the person to the page`() {
        assertEquals(PortNeed.PAGE, only(list(version(needs = "toaster", take = "")))!!.need)
        assertEquals(PortNeed.PAGE, only(list(version(take = """"take":{"as":"teleport"},""")))!!.need)
        assertEquals("a file nobody named", PortNeed.PAGE, only(list(version(take = """"take":{"as":"file"},""")))!!.need)
    }

    @Test
    fun `the list can never write outside the folder it names`() {
        for (to in listOf("../secret", "a/../../b", "", "/", "a//b")) {
            assertEquals(to, PortNeed.PAGE, only(list(version(take = """"take":{"as":"place","to":"$to"},""")))!!.need)
        }
        assertEquals("Prototype", only(list(version(take = """"take":{"as":"place","to":"/Prototype/"},""")))!!.take!!.to)
    }

    @Test
    fun `an unsafe address or another schema is not used`() {
        assertNull(PortCatalogCodec.decode(list(version(url = "http://x/a.apk")))!!.games["10"])
        assertNull(PortCatalogCodec.decode(list(version(), schema = 2)))
        assertNull(PortCatalogCodec.decode("not json"))
    }

    @Test
    fun `what is left to the person is read in both languages`() {
        val one = only(list(version(take = """"take":{"as":"folder"},"also":{"en":"Get the mod.","pt":"Pegue o mod."},""")))!!
        assertEquals(PortNeed.GAME to PortLine("Get the mod.", "Pegue o mod."), one.need to one.also)
        assertFalse(one.isComplete)
        assertTrue(only(list(version()))!!.isComplete)
    }

    @Test
    fun `the lists that ship are whole`() {
        val folder = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "recomps") }.first { File(it, "recomps.json").isFile }
        fun read(name: String): Map<String, PortGame> {
            val text = File(folder, name).readText()
            val games = PortCatalogCodec.decode(text)!!.games
            val all = games.values.flatMap { it.versions }
            assertEquals("every version of $name can be read", Regex("\"repo\":").findAll(text).count(), all.size)
            games.values.filter { it.versions.size > 1 }.forEach { g -> g.versions.forEach { assertNotNull("${g.name}: ${it.repo}", it.line) } }
            // Whatever needs a copy ACCELA downloads also says how the app takes it.
            all.filter { it.need == PortNeed.GAME }.forEach { assertNotNull(it.repo, it.take) }
            games.values.forEach { g -> assertEquals(g.name, g.versions.size, g.versions.map { it.repo }.distinct().size) }
            return games
        }
        val steam = read("recomps.json")
        assertTrue(steam.size > 100)
        assertTrue(steam.values.none { it.onlyAndroid })
        assertTrue("ACCELA 1.8.0 refuses more", File(folder, "recomps.json").length() < 512 * 1024)
        val others = read("others.json")
        assertTrue(others.values.all { it.onlyAndroid })
        others.values.forEach { g ->
            assertTrue("${g.name}: ACCELA has no files for it", g.versions.none { it.need == PortNeed.GAME })
            assertFalse("${g.name}: ids with ':' break the pictures", ':' in g.appId)
        }
        assertTrue(File(folder, "others.json").length() < PortCatalogRepository.MAX_BYTES)
    }

    @Test
    fun `a game that is not on Steam brings its pictures and genres along`() {
        val text = """{"schema":1,"updated":"1","games":{"x-game":{"name":"Game","art":{"cover":"https://x/c.png","wide":"http://x/w.png","photos":["https://x/1.jpg","ftp://x"]},
            "tags":[{"en":"Racing","pt":"Corrida"}],"versions":[${version(""""wants":{"en":"The US one","pt":"A americana"},""", "console:n64", "")}]}}}"""
        val game = PortCatalogCodec.decode(text)!!.games.getValue("x-game")
        assertTrue(game.onlyAndroid)
        assertEquals("only safe addresses", PortArt("https://x/c.png", null, listOf("https://x/1.jpg")), game.art)
        assertEquals(listOf(PortLine("Racing", "Corrida")), game.tags)
        assertEquals(PortLine("The US one", "A americana"), game.versions.single().wants)
        assertFalse(PortCatalogCodec.decode(list(version()))!!.games.getValue("10").onlyAndroid)
    }

    @Test
    fun `a game is found the way people type it`() {
        fun rank(name: String, asked: String) = PortSearch.rank(PortSearch.words(name), PortSearch.words(asked))
        assertEquals(0, rank("Pokémon Red", "pokemon red"))
        assertEquals(1, rank("Mega Man X", "megaman"))
        assertEquals(2, rank("The Legend of Zelda", "zelda leg"))
        assertEquals(0, rank("Yoshi's Island", "yoshis island"))
        assertNull(rank("Mega Man X", "sonic"))
        assertNull("nothing typed", rank("Mega Man X", " !"))
    }

    @Test
    fun `the newest known list wins and the published one is asked for every four hours`() = runBlocking {
        val cache = File(tmp.root, "list.json")
        var now = 1_900_000_000_000L
        var asked = 0
        var published: String? = list(version(), updated = "2027-01-02")
        fun open() = PortCatalogRepository(listOf(PublishedFile(cache, { list(version(), updated = "2026-12-31") }, { asked++; published })), { now }, Dispatchers.Unconfined)
        val repo = open()
        assertEquals("2026-12-31", repo.known().updated)
        assertEquals("2027-01-02", repo.newer()!!.updated)
        cache.setLastModified(now)
        assertEquals("2027-01-02", repo.known().updated)
        assertNull(repo.newer())
        now += 4L * 3600 * 1000 - 1
        assertNull("opened again too soon", open().newer())
        assertEquals(1, asked)
        now += 1
        published = list(version(), updated = "2027-01-02T09:30Z")
        assertEquals("twice on the same day", "2027-01-02T09:30Z", open().newer()!!.updated)
        cache.setLastModified(now - 5L * 3600 * 1000)
        published = "<html>404</html>"
        assertNull(open().newer())
        assertEquals("a bad answer keeps the good list", "2027-01-02T09:30Z", open().known().updated)
        assertEquals(3, asked)
    }

    @Test
    fun `two lists are one and each keeps its own age`() = runBlocking {
        fun other(updated: String) = list(version(), updated = updated).replace("\"10\"", "\"x-game\"")
        val asked = mutableListOf<String>()
        val steam = PublishedFile(File(tmp.root, "steam.json"), { list(version()) }, { asked += "steam"; list(version(), updated = "2027-01-02") })
        val others = PublishedFile(File(tmp.root, "others.json"), { other("2026-12-31") }, { asked += "others"; null })
        val repo = PortCatalogRepository(listOf(steam, others), io = Dispatchers.Unconfined)
        assertEquals(setOf("10", "x-game"), repo.known().games.keys)
        assertEquals("one of them didn't answer", setOf("10", "x-game"), repo.newer()!!.games.keys)
        assertNull(repo.newer())
        assertEquals("only the one that didn't come is asked for again", listOf("others", "others", "steam"), asked.sorted())
    }
}
