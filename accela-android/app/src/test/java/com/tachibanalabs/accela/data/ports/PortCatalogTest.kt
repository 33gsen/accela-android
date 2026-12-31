package com.tachibanalabs.accela.data.ports

import com.tachibanalabs.accela.data.GameSystem
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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
    fun `the list that ships is whole`() {
        val file = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "recomps/recomps.json") }.first { it.isFile }
        val games = PortCatalogCodec.decode(file.readText())!!.games
        val raw = Regex("\"repo\":").findAll(file.readText()).count()
        val all = games.values.flatMap { it.versions }
        assertTrue(games.size > 100)
        assertEquals("every version can be read", raw, all.size)
        games.values.filter { it.versions.size > 1 }.forEach { g -> g.versions.forEach { assertNotNull("${g.name}: ${it.repo}", it.line) } }
        // Whatever needs a copy ACCELA downloads also says how the app takes it.
        all.filter { it.need == PortNeed.GAME }.forEach { assertNotNull(it.repo, it.take) }
        games.values.forEach { g -> assertEquals(g.name, g.versions.size, g.versions.map { it.repo }.distinct().size) }
    }

    @Test
    fun `the newest known list wins and the published one is asked for once a day`() = runBlocking {
        val cache = File(tmp.root, "list.json")
        var now = 1_900_000_000_000L
        var asked = 0
        var published: String? = list(version(), updated = "2027-01-02")
        val repo = PortCatalogRepository(cache, { list(version(), updated = "2026-12-31") }, { asked++; published }, { now }, Dispatchers.Unconfined)
        assertEquals("2026-12-31", repo.known().updated)
        assertEquals("2027-01-02", repo.newer(repo.known())!!.updated)
        cache.setLastModified(now)
        assertEquals("2027-01-02", repo.known().updated)
        assertNull(repo.newer(repo.known()))
        assertEquals(1, asked)
        now += 25L * 3600 * 1000
        published = "<html>404</html>"
        assertNull(repo.newer(repo.known()))
        assertEquals("a bad answer keeps the good list", "2027-01-02", repo.known().updated)
        assertEquals(2, asked)
    }
}
