package com.tachibanalabs.accela.data.community

import com.tachibanalabs.accela.data.runner.RunnerBuild
import com.tachibanalabs.accela.data.runner.RunnerKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** ACCELA is for PC games: reports about console versions never reach the screen. */
class PcReportsTest {
    private val pcNames = listOf("GameNative", "GameHub", "DroidDeck", "Winlator", "Winlator CMod", "MiceWine", "ExaGear", "Pluvia")
    private val consoleNames = listOf(
        "Yuzu", "Ryujinx", "Suyu", "Sudachi", "Eden", "Citron", "Cemu", "RPCS3", "PPSSPP", "Dolphin",
        "AetherSX2", "NetherSX2", "Azahar", "Citra", "melonDS", "Vita3K", "RetroArch", "Xendroid+", "DuckStation", "",
    )
    private val s25 = CommunityDevice(listOf(S25_DEVICE))
    private val elite = "Snapdragon 8 Elite"

    private fun game(reports: List<CommunityReport>, total: Int = reports.size, verdict: CommunityVerdict? = null, cursor: String? = null) =
        CommunityGame("367520", GAME_ID, total, reports, verdict, cursor)

    @Test
    fun `PC runners are known by name, console emulators are not`() {
        pcNames.forEach { assertTrue(it, PcRunners.isPc(it)) }
        consoleNames.forEach { assertFalse(it, PcRunners.isPc(it)) }
        listOf("winlator-cmod", "GAMEHUB LITE", " GameNative ").forEach { assertTrue(it, PcRunners.isPc(it)) }
    }

    @Test
    fun `every runner ACCELA knows is a PC runner`() {
        RunnerKind.entries.forEach { assertTrue(it.community, PcRunners.isPc(it.community)) }
        RunnerBuild.entries.forEach { assertTrue(it.title, PcRunners.isPc(it.title)) }
        RunnerCatalog.others.forEach { assertTrue(it.runner, PcRunners.isPc(it.runner)) }
    }

    @Test
    fun `reports, filter options and counts keep only PC, in the usual order`() {
        val mixed = consoleNames.mapIndexed { i, r -> report("console-$i", r, at = 900L + i) } + pcNames.mapIndexed { i, r -> report("pc-$i", r, at = i.toLong()) }
        val pc = PcReports.of(game(mixed), null)
        assertEquals(pcNames.toSet(), pc.game.reports.map { it.runner }.toSet())
        assertEquals(pcNames.size, pc.game.total)
        assertTrue(pc.otherPlatforms)
        assertFalse(pc.partial)
        val options = ReportPolicy.options(pc.game.reports, setOf("Winlator"))
        assertEquals("Winlator", options.first().runner)
        assertTrue(options.all { PcRunners.isPc(it.runner) })
        assertEquals("pc-7", ReportPolicy.visible(pc.game.reports, null, null, emptySet()).first().id)
    }

    @Test
    fun `EmuReady's verdict stands when everything behind it is here and is PC`() {
        val verdict = CommunityVerdict(VerdictScope.DEVICE, 2, 1, 5L, "GameNative")
        assertEquals(verdict, PcReports.of(game(listOf(report("a"), report("b", "GameHub")), verdict = verdict), s25).game.verdict)
    }

    @Test
    fun `a console emulator never defines the verdict`() {
        val server = CommunityVerdict(VerdictScope.DEVICE, 1, 3, 99L, "Eden")
        val reports = listOf(
            report("switch", "Eden", deviceId = S25_ID, rank = 1, at = 99L),
            report("pc", "Winlator", soc = elite, rank = 5, at = 7L),
        )
        assertEquals(CommunityVerdict(VerdictScope.SOC, 5, 1, 7L, "Winlator"), PcReports.of(game(reports, verdict = server), s25).game.verdict)
        // The name alone gives it away even when no console report was loaded.
        val named = PcReports.of(game(listOf(report("a")), verdict = server), s25).game.verdict
        assertNull(named?.bestRunner)
    }

    @Test
    fun `with reports still to load the verdict only speaks for the PC ones that are here`() {
        val server = CommunityVerdict(VerdictScope.ALL, 1, 312, 99L, "GameNative")
        val pc = PcReports.of(game(listOf(report("a", rank = 3, at = 4L)), total = 312, verdict = server, cursor = "next"), s25)
        assertTrue(pc.partial)
        assertEquals(1, pc.game.total)
        assertEquals("next", pc.game.nextCursor)
        assertEquals(CommunityVerdict(VerdictScope.ALL, 3, 1, 4L, "GameNative"), pc.game.verdict)
    }

    @Test
    fun `a game with only console reports has no PC data and no verdict`() {
        val pc = PcReports.of(game(listOf(report("a", "Yuzu"), report("b", "Ryujinx")), verdict = CommunityVerdict(VerdictScope.ALL, 1, 2, null, "Yuzu")), s25)
        assertEquals(0, pc.game.total)
        assertTrue(pc.game.reports.isEmpty())
        assertNull(pc.game.verdict)
        assertTrue(pc.otherPlatforms)
    }

    @Test
    fun `the verdict goes from this device to its chip to everyone`() {
        val mine = report("mine", deviceId = S25_ID, rank = 4)
        val chip = report("chip", soc = elite, rank = 3)
        val far = report("far", rank = 1)
        assertEquals(VerdictScope.DEVICE to 4, PcReports.verdictOf(listOf(far, chip, mine), s25)?.let { it.scope to it.rank })
        assertEquals(VerdictScope.SOC to 3, PcReports.verdictOf(listOf(far, chip), s25)?.let { it.scope to it.rank })
        assertEquals(VerdictScope.ALL to 1, PcReports.verdictOf(listOf(far), s25)?.let { it.scope to it.rank })
        assertNull("nobody rated it", PcReports.verdictOf(listOf(report("x", rank = null)), s25))
    }

    @Test
    fun `the rating is one somebody gave, never better than the middle`() {
        fun rank(vararg ranks: Int) = PcReports.verdictOf(ranks.mapIndexed { i, r -> report("$i", rank = r) }, null)?.rank
        assertEquals(2, rank(1, 2, 8))
        assertEquals(8, rank(1, 8))
        val best = PcReports.verdictOf(
            listOf(report("1", "GameHub", rank = 2), report("2", "GameHub", rank = 2), report("3", "GameNative", rank = 2), report("4", "Winlator", rank = 6)),
            null,
        )
        assertEquals("GameHub", best?.bestRunner)
    }
}
