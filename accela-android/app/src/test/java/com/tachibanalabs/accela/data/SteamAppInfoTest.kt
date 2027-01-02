package com.tachibanalabs.accela.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SteamAppInfoTest {

    /** Shape and numbers of a real `accela info 1002300 999999999` answer. */
    private val real = """
        {"ok":true,"schema":1,"apps":{"1002300":{"appid":"1002300","name":"Fear & Hunger","buildid":"6749053","branch":"public",
         "time_updated":1621863637,"time_build_updated":1621863637,"depots":[
          {"id":"1002301","name":null,"oslist":["windows"],"language":null,"dlcappid":null,"depotfromapp":null,"manifest":{"gid":"6022209423703190494","size":1025073699,"download":657603360}},
          {"id":"1002302","oslist":["macos"],"manifest":{"gid":"3320765804092166892","size":1526142541,"download":709595296}},
          {"id":"1002307","oslist":["windows"],"language":"russian","manifest":{"gid":"6996762298824140525","size":1055397457,"download":657936592}}]}},
         "errors":{"999999999":{"code":"E_APPINFO","message":"unknown app"}}}
    """.trimIndent()

    private fun depot(
        id: String,
        size: Long? = 1_000L,
        os: List<String> = listOf("windows"),
        language: String? = null,
        dlc: String? = null,
        shared: String? = null,
        name: String? = null,
        download: Long? = size?.div(2),
    ) = SteamDepot(id, name, os, language, dlc, shared, SteamManifest("g$id", size, download))

    private fun app(vararg depots: SteamDepot) = SteamAppInfo("10", depots = depots.toList())

    @Test
    fun parsesARealAnswer() {
        val batch = SteamAppInfoCodec.parseBatch(real)
        val info = batch.apps.getValue("1002300")
        assertEquals("Fear & Hunger", info.name)
        assertEquals("6749053", info.buildId)
        assertEquals(1621863637L, info.buildDateSec)
        assertEquals(3, info.depots.size)
        assertNull(info.depots[0].name)
        assertTrue(batch.errors.getValue("999999999").permanent)
        // Only the Windows/neutral-language depot is the game on Android.
        assertEquals(SteamGameSize(1025073699L, 657603360L), info.size)
    }

    @Test
    fun toleratesMissingAndOddFields() {
        val batch = SteamAppInfoCodec.parseBatch(
            """{"ok":true,"apps":{"7":{"buildid":123,"future":{"x":1},"depots":[{"id":8,"oslist":"windows,macos","manifest":{"gid":99,"size":"500"}},{"noid":1},"junk",{"id":"9","manifest":{}}]},"8":"junk"}}""",
        )
        val info = batch.apps.getValue("7")
        assertEquals("7", info.appId)
        assertEquals("123", info.buildId)
        assertEquals(listOf("8", "9"), info.depots.map { it.id })
        assertEquals(listOf("windows", "macos"), info.depot("8")?.os)
        assertEquals(500L, info.depot("8")?.manifest?.sizeBytes)
        assertNull(info.depot("9")?.manifest)
        assertFalse("8" in batch.apps)
    }

    @Test
    fun errorsBecomeTypedExceptions() {
        fun codeOf(text: String): String = try {
            SteamAppInfoCodec.parseBatch(text)
            fail("must throw")
            ""
        } catch (e: SteamInfoException) {
            e.code
        }
        assertEquals("E_STEAM", codeOf("""{"ok":false,"error":{"code":"E_STEAM","message":"offline"}}"""))
        assertEquals("E_PARSE", codeOf("Segmentation fault"))
        assertEquals("E_PARSE", codeOf(""))
    }

    @Test
    fun encodeDecodeKeepsEverything() {
        val info = SteamAppInfoCodec.parseBatch(real).apps.getValue("1002300")
        assertEquals(info, SteamAppInfoCodec.decode(SteamAppInfoCodec.encode(info)))
    }

    @Test
    fun emptyContentIsNotAnUnknownSize() {
        val text = """{"ok":true,"apps":{"1":{"appid":"1","depots":[{"id":"11","manifest":{"gid":"5","size":100,"download":50}},{"id":"12","dlcappid":"7","manifest":{"gid":"6","size":0,"download":0}}]}}}"""
        val info = SteamAppInfoCodec.parseBatch(text).apps.getValue("1")
        assertEquals(SteamGameSize(100L, 50L), info.size)
        assertEquals(listOf(DlcContent("7", 0L)), info.dlc)
        assertEquals(info, SteamAppInfoCodec.decode(SteamAppInfoCodec.encode(info)))
    }

    @Test
    fun sizeIgnoresOtherSystemsLanguagesAndRedistributables() {
        val info = app(
            depot("11", 100L),
            depot("12", 20L, os = emptyList()),
            depot("13", 400L, os = listOf("macos")),
            depot("14", 400L, os = listOf("linux")),
            depot("15", 400L, language = "russian"),
            depot("16", 400L, dlc = "77"),
            depot("17", 400L, shared = "228980"),
            depot("228990", 400L),
            depot("18", 400L, name = "Game Soundtrack"),
        )
        assertEquals(listOf("11", "12"), SteamDepotSelection.baseDepots(info).map { it.id })
        assertEquals(listOf("11", "12", "16"), SteamDepotSelection.gameDepots(info).map { it.id })
        assertEquals("the DLC comes along, so it counts", 520L, info.size?.diskBytes)
        assertEquals(listOf(DlcContent("77", 400L)), info.dlc)
        assertEquals("without it", 120L, info.sizeWithout(setOf("77"))?.diskBytes)
        assertEquals("another game's DLC changes nothing", 520L, info.sizeWithout(setOf("99"))?.diskBytes)
    }

    @Test
    fun dlcIsListedWhenThereIsAGameWithoutIt() {
        assertEquals(emptyList<DlcContent>(), app(depot("11", 100L)).dlc)
        assertEquals(emptyList<DlcContent>(), app(depot("16", 100L, dlc = "77")).dlc)
        val unknown = app(depot("11", 100L), depot("16", null, dlc = "77"))
        assertEquals(listOf(DlcContent("77", null)), unknown.dlc)
        assertEquals("the game's own size is still true", 100L, unknown.size?.diskBytes)
        assertEquals("one DLC in two parts, and another", listOf(DlcContent("7", 20L), DlcContent("8", 10L)), app(depot("11", 1L), depot("12", 10L, dlc = "7"), depot("13", 10L, dlc = "7"), depot("14", 10L, dlc = "8")).dlc)
        assertEquals("a DLC for the Mac isn't ours", listOf(DlcContent("7", 5L)), app(depot("11", 1L), depot("12", 5L, dlc = "7"), depot("13", 10L, dlc = "8", os = listOf("macos"))).dlc)
    }

    @Test
    fun unknownDepotSizeMeansUnknownGameSize() {
        assertNull(app(depot("11", 100L), depot("12", null)).size)
        assertNull(app().size)
        // Disk size alone is still a real size.
        assertEquals(SteamGameSize(100L, null), app(depot("11", 100L, download = null)).size)
    }
}
