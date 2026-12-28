package com.tachibanalabs.accela.data.community

import com.tachibanalabs.accela.data.runner.FakeApp
import com.tachibanalabs.accela.data.runner.FakeApps
import com.tachibanalabs.accela.data.runner.bannerApp
import com.tachibanalabs.accela.data.runner.droidDeckApp
import com.tachibanalabs.accela.data.runner.liteApp
import com.tachibanalabs.accela.data.runner.stockGameHub
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which device this is, which runner to show, and in which order. */
class CommunityPolicyTest {
    private val gen2 = "Snapdragon 8 Gen 2"
    private val thors = EmuReadyCodec.devices(EmuReadyCodec.unwrap(fixture("device-thor")))
    private val lite = DeviceCandidate("lite", "Thor Lite", "AYN", "Snapdragon 865")
    private fun thor(ramGib: Double?, soc: String? = "SM8550") =
        DeviceIdentity("AYN", "AYN Thor", soc, ramGib?.let { (it * (1L shl 30)).toLong() })

    // ---- device ---------------------------------------------------------------------------------

    @Test
    fun `a certain match is this device`() {
        val device = DevicePolicy.resolve(listOf(S25_DEVICE), certain = true, S25)
        assertEquals(S25_DEVICE, device.exact)
        assertFalse(device.byMemory)
        assertEquals("device:$S25_ID", device.verdictKey)
    }

    @Test
    fun `Thors with the same chip are told apart by memory`() {
        val names = listOf(7.4 to "Thor Base", 11.2 to "Thor Pro", 15.1 to "Thor Max")
        for ((ram, name) in names) {
            val device = DevicePolicy.resolve(thors, certain = false, thor(ram))
            assertEquals(name, device.exact?.model)
            assertTrue("and it says how it knows", device.byMemory)
        }
    }

    @Test
    fun `a Thor that cannot be told apart stays a family with a known chip`() {
        for (ram in listOf(null, 9.3, 13.0, 23.0)) {
            val device = DevicePolicy.resolve(thors, certain = false, thor(ram))
            assertNull(device.exact)
            assertEquals(3, device.candidates.size)
            assertEquals(gen2, device.soc)
            assertEquals("soc:$gen2", device.verdictKey)
        }
    }

    @Test
    fun `the chip separates the Thor Lite from the others`() {
        val family = thors + lite
        assertEquals("Thor Lite", DevicePolicy.resolve(family, false, thor(7.4, "SM8250")).exact?.model)
        assertEquals("Thor Pro", DevicePolicy.resolve(family, false, thor(11.2, "QCS8550")).exact?.model)
        // 8 GB exists with both chips: without knowing the chip there is nothing honest to pick.
        val unknown = DevicePolicy.resolve(family, false, thor(7.4, soc = null))
        assertNull(unknown.exact)
        assertNull(unknown.soc)
        assertEquals("all", unknown.verdictKey)
    }

    @Test
    fun `a single uncertain guess is not this device`() {
        val device = DevicePolicy.resolve(listOf(S25_DEVICE), certain = false, DeviceIdentity("samsung", "SM-X"))
        assertTrue(device.candidates.isEmpty())
        assertEquals("all", device.verdictKey)
        assertEquals(CommunityDevice(), DevicePolicy.resolve(emptyList(), false, DeviceIdentity("Acme", "One")))
    }

    // ---- runners --------------------------------------------------------------------------------

    @Test
    fun `installed runners are optional and use EmuReady's names`() {
        assertEquals(emptySet<String>(), RunnerCatalog.installed(FakeApps()))
        val apps = FakeApps(
            "app.gamenative" to FakeApp("GameNative"),
            "com.winlator.cmod" to FakeApp("Winlator (Cmod)"),
            "com.winlator" to FakeApp("Winlator"),
            "com.droiddeck.launcher" to droidDeckApp(),
        )
        assertEquals(setOf("GameNative", "DroidDeck", "Winlator"), RunnerCatalog.installed(apps))
    }

    @Test
    fun `every GameHub build counts as GameHub`() {
        val apps = FakeApps("com.xiaoji.egggame" to stockGameHub(), "gamehub.lite" to liteApp(), "com.tencent.ig" to bannerApp("com.tencent.ig", "PUBG"))
        assertEquals(setOf("GameHub"), RunnerCatalog.installed(apps))
    }

    @Test
    fun `a real benchmark app is not GameHub`() {
        assertEquals(emptySet<String>(), RunnerCatalog.installed(FakeApps("com.antutu.ABenchMark" to FakeApp("AnTuTu Benchmark"))))
        assertEquals(setOf("GameHub"), RunnerCatalog.installed(FakeApps("com.antutu.ABenchMark" to FakeApp("GameHub Lite"))))
    }

    @Test
    fun `only GameNative reports come with a configuration to open`() {
        assertTrue(RunnerCatalog.canApplyConfig("GameNative"))
        listOf("GameHub", "DroidDeck", "Winlator", "").forEach { assertFalse(it, RunnerCatalog.canApplyConfig(it)) }
    }

    private val reports = listOf(report("1", "GameHub"), report("2", "GameHub"), report("3", "GameNative"), report("4", "Winlator"))

    @Test
    fun `the default filter is the one runner installed here, when it has reports`() {
        fun auto(vararg installed: String) = installed.toSet().let { ReportPolicy.selected(RunnerChoice.Auto, ReportPolicy.options(reports, it), it) }
        assertEquals("GameNative", auto("GameNative"))
        assertNull("none installed: everything", auto())
        assertNull("not among the reports: everything", auto("MiceWine"))
        assertNull("several installed: everything", auto("GameNative", "Winlator"))
        val withDeck = reports + report("5", "DroidDeck")
        assertEquals("DroidDeck", ReportPolicy.selected(RunnerChoice.Auto, ReportPolicy.options(withDeck, setOf("DroidDeck")), setOf("DroidDeck")))
    }

    @Test
    fun `a chosen runner carries over only to games that have it`() {
        val options = ReportPolicy.options(reports, emptySet())
        assertEquals("Winlator", ReportPolicy.selected(RunnerChoice.Only("Winlator"), options, emptySet()))
        assertNull(ReportPolicy.selected(RunnerChoice.Only("ExaGear"), options, emptySet()))
        assertNull(ReportPolicy.selected(RunnerChoice.All, options, setOf("GameNative")))
        assertEquals(listOf("GameHub", "GameNative", "Winlator"), options.map { it.runner })
        assertEquals("GameNative", ReportPolicy.options(reports, setOf("GameNative")).first().runner)
    }

    // ---- order ----------------------------------------------------------------------------------

    @Test
    fun `closest reports first, then installed runners, dates and votes`() {
        val device = CommunityDevice(listOf(S25_DEVICE))
        val list = listOf(
            report("other-new", at = 900),
            report("chip", soc = "Snapdragon 8 Elite", at = 100),
            report("mine-old", deviceId = S25_ID, at = 1),
            report("mine-new", deviceId = S25_ID, at = 2),
            report("mine-hub", "GameHub", deviceId = S25_ID, at = 3),
            report("other-undated-liked", votes = 5),
            report("other-undated"),
        )
        assertEquals(
            listOf("mine-new", "mine-old", "mine-hub", "chip", "other-new", "other-undated-liked", "other-undated"),
            ReportPolicy.visible(list, null, device, setOf("GameNative")).map { it.id },
        )
        assertEquals(listOf("mine-hub"), ReportPolicy.visible(list, "GameHub", device, emptySet()).map { it.id })
    }

    @Test
    fun `both lists make one report with chip, settings and date`() {
        val fromLookup = EmuReadyCodec.lookup(EmuReadyCodec.unwrap(fixture("lookup")), "367520").game.reports
        val fromPage = EmuReadyCodec.page(EmuReadyCodec.unwrap(fixture("page"))).reports
        val merged = ReportPolicy.merge(fromLookup, fromPage)
        assertEquals("one of the three is in both", 7, merged.size)
        val thor = merged.single { it.id.startsWith("169b3646") }
        assertEquals(gen2, thor.soc)
        assertEquals("AYN", thor.brand)
        assertTrue(thor.createdAtMs != null && thor.fields.isNotEmpty())
        assertEquals(merged, ReportPolicy.merge(merged, fromPage))
    }
}
