package com.tachibanalabs.accela.ui.community

import com.tachibanalabs.accela.data.community.CommunityDevice
import com.tachibanalabs.accela.data.community.CommunityFailure
import com.tachibanalabs.accela.data.community.CommunityGame
import com.tachibanalabs.accela.data.community.CommunityVerdict
import com.tachibanalabs.accela.data.community.DeviceCandidate
import com.tachibanalabs.accela.data.community.EmuReadyCodec
import com.tachibanalabs.accela.data.community.S25_DEVICE
import com.tachibanalabs.accela.data.community.RunnerChoice
import com.tachibanalabs.accela.data.community.VerdictScope
import com.tachibanalabs.accela.data.community.fixture
import com.tachibanalabs.accela.data.community.report
import com.tachibanalabs.accela.ui.i18n.AppLanguage
import com.tachibanalabs.accela.ui.i18n.AppText
import com.tachibanalabs.accela.ui.state.AppUiState
import com.tachibanalabs.accela.ui.state.CommunityFocus
import com.tachibanalabs.accela.ui.state.CommunityGameState
import com.tachibanalabs.accela.ui.state.CommunityUiState
import com.tachibanalabs.accela.ui.state.communityOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The words on screen: whose experience it is, and nothing nobody reported. */
class CommunityViewTest {
    private val s25 = CommunityDevice(listOf(S25_DEVICE))
    private val thorMax = DeviceCandidate("m", "Thor Max", "AYN", "Snapdragon 8 Gen 2")
    private val thors = CommunityDevice(listOf(thorMax, thorMax.copy(id = "p", model = "Thor Pro")))
    private val reports = EmuReadyCodec.lookup(EmuReadyCodec.unwrap(fixture("lookup")), "367520").game.reports

    @Before
    fun setUp() = AppText.setLanguageForTest(AppLanguage.EN)

    @After
    fun tearDown() = AppText.setLanguageForTest(AppLanguage.EN)

    private fun verdict(scope: VerdictScope, rank: Int = 2, n: Int = 1) = CommunityVerdict(scope, rank, n, bestRunner = "GameNative")
    private fun focus(state: CommunityGameState) = CommunityFocus("367520", state)

    @Test
    fun `the verdict names whose experience it is`() {
        assertEquals("Runs great on your Galaxy S25+", verdictTitle(verdict(VerdictScope.DEVICE), s25))
        assertEquals("Runs great on Snapdragon 8 Gen 2", verdictTitle(verdict(VerdictScope.SOC), thors))
        assertEquals("Runs perfectly on other devices", verdictTitle(verdict(VerdictScope.ALL, rank = 1), s25))
        assertEquals("Playable for the community", verdictTitle(verdict(VerdictScope.ALL, rank = 3), CommunityDevice()))
        AppText.setLanguageForTest(AppLanguage.PT_BR)
        assertEquals("Roda muito bem no seu Galaxy S25+", verdictTitle(verdict(VerdictScope.DEVICE), s25))
        assertEquals("Roda muito bem com Snapdragon 8 Gen 2", verdictTitle(verdict(VerdictScope.SOC), thors))
    }

    @Test
    fun `a wider scope says why, only when the device is known`() {
        assertNull(scopeNote(verdict(VerdictScope.DEVICE), s25))
        assertEquals("Nobody reported it on Galaxy S25+ yet.", scopeNote(verdict(VerdictScope.SOC), s25))
        assertNull("one of several Thors: we cannot claim that", scopeNote(verdict(VerdictScope.SOC), thors))
        assertNull(scopeNote(verdict(VerdictScope.ALL), null))
    }

    @Test
    fun `the sample size comes first`() {
        assertEquals("1 report · with GameNative", verdictDetail(verdict(VerdictScope.DEVICE)))
        assertEquals("56 reports · best with GameNative", verdictDetail(verdict(VerdictScope.ALL, n = 56)))
    }

    @Test
    fun `device lines never claim more than is known`() {
        assertNull(deviceLine(null))
        assertEquals("Your device: Galaxy S25+", deviceLine(s25))
        assertEquals("Your device: Thor Max, recognized by its memory", deviceLine(CommunityDevice(listOf(thorMax), byMemory = true)))
        assertEquals("Your device: one of Thor Max / Thor Pro", deviceLine(thors))
        assertEquals("EmuReady doesn't list your device yet", deviceLine(CommunityDevice()))
    }

    @Test
    fun `every rating has words, tone and both languages`() {
        val seen = AppLanguage.entries.flatMap { lang ->
            AppText.setLanguageForTest(lang)
            (1..8).map { rankLabel(it, "") to rankSentence(it) }
        }
        assertTrue(seen.none { it.first.isBlank() || it.second.isBlank() })
        AppText.setLanguageForTest(AppLanguage.EN)
        assertEquals("A rating added later keeps EmuReady's word", "Superb", rankLabel(9, "Superb"))
        assertEquals("Not rated", rankLabel(null, ""))
        assertEquals(RankTone.GOOD, rankTone(1))
        assertEquals(RankTone.BAD, rankTone(8))
        assertEquals(RankTone.UNKNOWN, rankTone(null))
    }

    @Test
    fun `FPS is shown as reported or not at all`() {
        fun fps(text: String) = reportedFps(report("r", fields = mapOf("average_fps" to text)))
        assertEquals("50 FPS", fps("50"))
        assertEquals("200+ FPS", fps("200+ "))
        assertEquals("50–60 FPS", fps("50-60"))
        assertEquals("120 FPS", fps("120fps"))
        for (text in listOf("", "0", "good", "30 in towns, 60 outside", "The device I am using is a moto g34 5g")) assertNull(text, fps(text))
        assertNull(reportedFps(report("none")))
    }

    @Test
    fun `highlights come from real settings`() {
        assertEquals(listOf("60–120 FPS", "1280×720"), highlights(reports.first { it.id.startsWith("169b3646") }))
        assertEquals(listOf("1280×720", "turnip_v26.0.0_R8"), highlights(reports.first { it.id.startsWith("030b953d") }))
    }

    @Test
    fun `settings skip links and blanks and read as words`() {
        val rows = settingRows(reports.first { it.id.startsWith("169b3646") }).toMap()
        assertEquals("[Mr. Purple Turnip] turnip_mrpurple_T26-toasted.adpkg", rows.values.first { it.startsWith("[Mr") })
        assertTrue("On" in rows.values && "Off" in rows.values)
        assertTrue(rows.values.none { it.isBlank() || it == "true" || it == "false" || "|||" in it })
        val links = report("r", fields = mapOf("youtube" to "https://youtu.be/x", "media_url" to "https://x", "dxvk_version" to "2.4.1", "vram" to "N/A"))
        assertEquals(listOf("dxvk_version" to "2.4.1"), settingRows(links))
    }

    @Test
    fun `runner versions only when they are versions`() {
        fun line(version: String) = runnerLine(report("r", fields = mapOf("emulator_version" to version)))
        assertEquals("GameNative 0.8.0", line("v0.8.0."))
        assertEquals("GameNative", line("Latest"))
        assertEquals("GameNative", line("111"))
    }

    @Test
    fun `device names are readable`() {
        assertEquals("Galaxy S25+", deviceName("Galaxy S25+ (SD)", "Samsung"))
        assertEquals("Pocket Flip 2", deviceName("Pocket Flip 2 - SD", "Retroid"))
        assertEquals("OnePlus 13R", deviceName("13R", "OnePlus"))
        assertEquals("14", deviceName("14", null))
    }

    @Test
    fun `closeness is a badge only for this device and its chip`() {
        assertEquals("Your device", closenessLabel(report("r", deviceId = S25_DEVICE.id), s25))
        assertEquals("Same family", closenessLabel(report("r", deviceId = "p"), thors))
        assertEquals("Same chip", closenessLabel(report("r", soc = "Snapdragon 8 Elite"), s25))
        assertNull(closenessLabel(report("r", soc = "Tensor G4"), s25))
        assertNull(closenessLabel(report("r"), null))
    }

    @Test
    fun `phases, with old data winning over errors`() {
        val game = CommunityGame("367520", "g", total = 1, reports = listOf(report("a")))
        assertEquals(CommunityPhase.LOADING, phaseOf(focus(CommunityGameState())))
        assertEquals(CommunityPhase.EMPTY, phaseOf(focus(CommunityGameState(CommunityGame("367520"), 1L))))
        assertEquals(CommunityPhase.UNAVAILABLE, phaseOf(focus(CommunityGameState(failure = CommunityFailure.OFFLINE))))
        assertEquals(CommunityPhase.LOADING, phaseOf(focus(CommunityGameState(loading = true, failure = CommunityFailure.OFFLINE))))
        val stale = focus(CommunityGameState(game, 1L, failure = CommunityFailure.OFFLINE))
        assertEquals(CommunityPhase.DATA, phaseOf(stale))
        assertNotNull(staleNote(stale))
        assertNull(staleNote(focus(CommunityGameState(game, 1L))))
    }

    /** What the screens get for a raw EmuReady answer. */
    private fun shown(game: CommunityGame) =
        AppUiState(community = CommunityUiState(games = mapOf("1" to CommunityGameState(game, 1L)))).communityOf("1")!!

    @Test
    fun `list caption tells a partial list from a whole one`() {
        val game = CommunityGame("1", "g", total = 1, reports = listOf(report("a")))
        assertEquals("1 report", listCaption(shown(game)))
        assertEquals("See the report", openListLabel(shown(game)))
        // The other 311 may be about a console: they are not promised.
        assertEquals("1 report loaded", listCaption(shown(game.copy(total = 312))))
        assertEquals("See the reports", openListLabel(shown(game.copy(total = 312))))
    }

    @Test
    fun `console reports are left out of everything a screen reads, cached ones too`() {
        val mixed = CommunityGame(
            "1", "g", total = 3,
            reports = listOf(report("a", "Yuzu"), report("b", "Winlator"), report("c", "Ryujinx")),
            verdict = CommunityVerdict(VerdictScope.ALL, 1, 3, bestRunner = "Yuzu"),
        )
        val focus = shown(mixed)
        assertEquals(CommunityPhase.DATA, phaseOf(focus))
        assertEquals(listOf("Winlator"), listingOf(focus).options.map { it.runner })
        assertEquals(listOf("b"), listingOf(focus).reports.map { it.id })
        assertEquals("Winlator", focus.state.game?.verdict?.bestRunner)
        assertEquals("1 report", listCaption(focus))
        val chosen = focus.copy(runner = RunnerChoice.Only("Yuzu"))
        assertNull("a runner that isn't there filters nothing", listingOf(chosen).runner)
    }

    @Test
    fun `a game only reported on consoles says so`() {
        val game = CommunityGame("1", "g", total = 1, reports = listOf(report("a", "Eden")))
        assertEquals(CommunityPhase.EMPTY, phaseOf(shown(game)))
        assertEquals("Nobody has reported the PC version yet.", emptyText(shown(game)))
        assertEquals("No PC reports among the ones loaded so far.", emptyText(shown(game.copy(total = 90, nextCursor = "n"))))
        assertEquals("No community reports yet.", emptyText(shown(CommunityGame("1"))))
    }

    @Test
    fun `configuration is indented, and shown as is when it is not JSON`() {
        val config = prettyConfig("""{"dxwrapper":"dxvk","box64Version":"0.3.6"}""")
        assertEquals(4, config.lines().size)
        assertTrue(config.lines()[1].trim() == "\"dxwrapper\": \"dxvk\",")
        assertEquals("not json", prettyConfig("not json"))
    }

    @Test
    fun `the clipboard says where the settings came from`() {
        val r = reports.first { it.id.startsWith("844496d6") }
        val text = settingsForClipboard("Hollow Knight", r, settingRows(r))
        assertTrue(text.startsWith("Hollow Knight · GameNative 0.3.3 · Galaxy S25+ · Snapdragon 8 Elite\n"))
        assertTrue(text.endsWith("https://www.emuready.com/listings/${r.id}"))
        assertFalse(text.contains("average_fps"))
    }
}
