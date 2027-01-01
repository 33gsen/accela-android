package com.tachibanalabs.accela.ui.runner

import com.tachibanalabs.accela.data.runner.InstalledRunner
import com.tachibanalabs.accela.data.runner.RunnerBuild
import com.tachibanalabs.accela.data.runner.RunnerEntry
import com.tachibanalabs.accela.data.runner.RunnerReadiness
import com.tachibanalabs.accela.ui.i18n.AppLanguage
import com.tachibanalabs.accela.ui.i18n.AppText
import com.tachibanalabs.accela.ui.state.RunnerGuide
import com.tachibanalabs.accela.ui.state.RunnerRow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class RunnerCopyTest {
    @Before
    fun english() = AppText.setLanguageForTest(AppLanguage.EN)

    @After
    fun reset() = AppText.setLanguageForTest(AppLanguage.EN)

    private fun runner(build: RunnerBuild, vararg entries: RunnerEntry) = InstalledRunner(build, "com.tencent.ig", "PUBG", entries.toList())
    private val native = runner(RunnerBuild.GAMENATIVE)
    private val stock = runner(RunnerBuild.GAMEHUB)
    private val lite = runner(RunnerBuild.GAMEHUB_LITE, RunnerEntry.GAMEHUB_LITE_DETAIL)
    private val banner = runner(RunnerBuild.BANNERHUB, RunnerEntry.BANNERHUB_DEEP_LINK)
    private val deck = runner(RunnerBuild.DROIDDECK, RunnerEntry.DROIDDECK_PROGRAM)

    private fun text(runner: InstalledRunner, readiness: RunnerReadiness, failed: Boolean = false) =
        guideText(RunnerGuide(RunnerRow(runner, readiness), failed))

    private fun all() = listOf(
        text(native, RunnerReadiness.READY),
        text(native, RunnerReadiness.NEEDS_ADDING),
        text(stock, RunnerReadiness.APP_ONLY),
        text(lite, RunnerReadiness.NEEDS_ADDING),
        text(lite, RunnerReadiness.READY),
        text(banner, RunnerReadiness.NEEDS_ADDING),
        text(deck, RunnerReadiness.IF_IN_LIBRARY),
        text(deck, RunnerReadiness.APP_ONLY),
        text(deck, RunnerReadiness.IF_IN_LIBRARY, failed = true),
    ).flatMap { listOfNotNull(it.title, it.intro, it.stepsTitle) + it.steps } + RunnerReadiness.entries.map(::readinessLine) +
        listOf(noRunnerTitle(), noRunnerText(), askedNote("Hollow Knight", "DroidDeck"), copyByHandNote("GameHub"), handsOffNote("GameHub"), openAnyway(), pasteId(), badIdNote("GameHub Lite"), useRecommended("GameNative"), getGameNative()) +
        listOf(native, deck).map { runnerLine(RunnerRow(it, RunnerReadiness.IF_IN_LIBRARY)) }

    @Test
    fun `the button names the runner only when there is one`() {
        assertEquals("Open in DroidDeck", openLabel(listOf("DroidDeck")))
        listOf(null, emptyList(), listOf("GameNative", "GameHub")).forEach { assertEquals("Open in…", openLabel(it)) }
        AppText.setLanguageForTest(AppLanguage.PT_BR)
        assertEquals("Abrir no GameHub Lite", openLabel(listOf("GameHub Lite")))
        assertEquals("Abrir em…", openLabel(null))
    }

    @Test
    fun `the second screen points at the main one while it asks`() {
        val two = listOf("GameNative", "DroidDeck")
        assertEquals("Choose on the main screen", stageOpenLabel(two, choosing = true, embedded = false))
        assertEquals("Open in…", stageOpenLabel(two, choosing = true, embedded = true))
        assertEquals("Open in…", stageOpenLabel(two, choosing = false, embedded = false))
    }

    @Test
    fun `a finished download says what comes next for this device`() {
        assertEquals("Installed.", nextStep(null, updated = false))
        assertEquals("Installed. Open it in DroidDeck to play.", nextStep(listOf("DroidDeck"), updated = false))
        assertEquals("Same folder, new files. Choose which app to open it in.", nextStep(listOf("GameNative", "DroidDeck"), updated = true))
        assertTrue(nextStep(emptyList(), updated = false).endsWith("install GameNative."))
    }

    @Test
    fun `the store GameHub promises nothing`() {
        val shown = text(stock, RunnerReadiness.APP_ONLY)
        assertEquals("ACCELA can open GameHub, but can't start a game in it.", shown.intro)
        assertEquals("Start the game from GameHub.", shown.steps.last())
    }

    @Test
    fun `GameHub Lite and BannerHub say where their ID is`() {
        val first = text(lite, RunnerReadiness.NEEDS_ADDING)
        assertEquals(3, first.steps.size)
        assertTrue("View Details" in first.steps[1])
        assertTrue("Show Game ID" in text(banner, RunnerReadiness.NEEDS_ADDING).steps[1])
        assertTrue(pasteId() in first.steps.last())
        assertEquals("the same way again once it is known", first.steps.drop(1), text(lite, RunnerReadiness.READY).steps)
    }

    @Test
    fun `DroidDeck is experimental and GameNative recommended`() {
        val shown = text(deck, RunnerReadiness.IF_IN_LIBRARY)
        assertEquals("DroidDeck is experimental", shown.title)
        listOf("custom game", "doesn't always", "strongly recommend GameNative").forEach { assertTrue(it, it in shown.intro) }
        assertEquals("the same warning whatever is known", shown, text(deck, RunnerReadiness.APP_ONLY))
        assertEquals("Recommended. Opens the game", runnerLine(RunnerRow(native, RunnerReadiness.READY)))
        assertTrue(runnerLine(RunnerRow(deck, RunnerReadiness.IF_IN_LIBRARY)).startsWith("Experimental."))
        assertEquals(readinessLine(RunnerReadiness.APP_ONLY), runnerLine(RunnerRow(stock, RunnerReadiness.APP_ONLY)))
    }

    @Test
    fun `texts exist in both languages and name no internals`() {
        val english = all()
        AppText.setLanguageForTest(AppLanguage.PT_BR)
        val portuguese = all()
        english.zip(portuguese).forEach { (en, pt) -> assertNotEquals(en, pt) }
        (english + portuguese).forEach { text ->
            listOf("app.gamenative", "com.tencent", "LAUNCH_GAME", "intent", "Goldberg", "Steamless", "PUBG").forEach { assertFalse(text, it in text) }
        }
    }
}
