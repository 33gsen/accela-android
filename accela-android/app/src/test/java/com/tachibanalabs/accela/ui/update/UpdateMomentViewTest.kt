package com.tachibanalabs.accela.ui.update

import com.tachibanalabs.accela.data.update.AppUpdateFailure
import com.tachibanalabs.accela.data.update.UpdateInfo
import com.tachibanalabs.accela.ui.i18n.AppLanguage
import com.tachibanalabs.accela.ui.i18n.AppText
import com.tachibanalabs.accela.ui.settings.AppUpdateAction
import com.tachibanalabs.accela.ui.state.AppUpdatePhase
import com.tachibanalabs.accela.ui.state.AppUpdateState
import com.tachibanalabs.accela.ui.state.AppUpdateStep
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class UpdateMomentViewTest {
    private val info = UpdateInfo("1.6.1", "v1.6.1", 17, "https://x", "a".repeat(64), 104_857_600, "2026-12-28T12:00:00Z")
    private val phases = listOf(
        AppUpdatePhase.Available,
        AppUpdatePhase.Downloading(25, 100),
        AppUpdatePhase.Downloaded,
        AppUpdatePhase.Installing,
        AppUpdatePhase.Failed(AppUpdateFailure.PERMISSION, AppUpdateStep.INSTALL),
    )

    private fun view(phase: AppUpdatePhase, latest: UpdateInfo? = info, newer: Boolean = true, game: Boolean = false) =
        updateMomentView(AppUpdateState(phase, latest, newer), installedVersion = "1.6.0", gameJobRunning = game, now = 2_000L)

    @Before
    fun english() = AppText.setLanguageForTest(AppLanguage.EN)

    @After
    fun reset() = AppText.setLanguageForTest(AppLanguage.EN)

    @Test
    fun `only a newer version has a screen`() {
        assertNull(view(AppUpdatePhase.UpToDate, newer = false))
        assertNull(view(AppUpdatePhase.UpToDate, latest = null))
        assertNotNull(view(AppUpdatePhase.Available))
    }

    @Test
    fun `each step changes the headline, the art and what can be done`() {
        val steps = phases.map { view(it)!! }
        assertEquals(phases.size, steps.map { it.hero.headline }.toSet().size)
        assertEquals(phases.size, steps.map { it.hero.art }.toSet().size)
        assertEquals(
            listOf(AppUpdateAction.DOWNLOAD, AppUpdateAction.CANCEL, AppUpdateAction.INSTALL, null, AppUpdateAction.ALLOW),
            steps.map { it.flow.action },
        )
        assertEquals("nothing closes an update that can be done now", listOf(null, null, null, null, null), steps.map { it.closeLabel })
        assertEquals("a game is being downloaded", listOf("Later", "Hide", "Later", "Hide", "Not now"), phases.map { view(it, game = true)!!.closeLabel })
        assertEquals("it can't be done", "Not now", view(AppUpdatePhase.Failed(AppUpdateFailure.INSTALL, AppUpdateStep.INSTALL))!!.closeLabel)
        assertEquals(listOf(false, false, false, false, true), steps.map { it.hero.problem })
        steps.forEach {
            assertEquals("1.6.1", it.hero.version)
            assertTrue(it.hero.facts, "2026" in it.hero.facts && "you have 1.6.0" in it.hero.facts)
        }
    }

    @Test
    fun `the panel only talks when there is more to say`() {
        assertEquals("Update to keep using ACCELA.", view(AppUpdatePhase.Available)!!.status)
        assertNull("date and size are already at the top", view(AppUpdatePhase.Available, game = true)!!.status)
        assertTrue(view(AppUpdatePhase.Downloading(25, 100))!!.status!!.startsWith("25%"))
        val game = view(AppUpdatePhase.Downloaded, game = true)!!
        assertFalse(game.flow.actionEnabled)
        assertTrue(game.status!!.contains("game download"))
    }

    @Test
    fun `a release ACCELA can't verify goes to GitHub`() {
        val view = view(AppUpdatePhase.Available, info.copy(sha256 = null))!!
        assertTrue(view.githubOnly)
        assertEquals("Later", view.closeLabel)
        assertNull(view.flow.action)
        assertTrue(view.status!!.contains("GitHub"))
        assertFalse(view(AppUpdatePhase.Available)!!.githubOnly)
    }

    @Test
    fun `both languages`() {
        val english = phases.map { view(it, game = true)!! }
        val whatsNew = whatsNewHero("1.6.1")
        AppText.setLanguageForTest(AppLanguage.PT_BR)
        english.zip(phases.map { view(it, game = true)!! }).forEach { (en, pt) ->
            assertNotEquals(en.hero.headline, pt.hero.headline)
            assertNotEquals(en.hero.facts, pt.hero.facts)
            assertNotEquals(en.closeLabel, pt.closeLabel)
        }
        assertNotEquals(whatsNew.headline, whatsNewHero("1.6.1").headline)
        assertEquals("1.6.1", whatsNew.version)
    }

    @Test
    fun `a moment grows from the dock and stays inside the screen`() {
        fun origin(x: Float, y: Float, width: Float = 400f) =
            MomentMotion.origin(x, y, width, height = 900f, pillWidth = 520f, pillHeight = 72f, margin = 12f)
        val dock = origin(0.5f, 1f)
        assertEquals(12f, dock.left, 0.01f)
        assertEquals(388f, dock.right, 0.01f)
        assertEquals(888f, dock.bottom, 0.01f)
        assertEquals(72f, dock.height, 0.01f)
        val row = origin(0.3f, 0.5f)
        assertEquals(450f, row.center.y, 0.01f)
        val corner = origin(0f, 0f, width = 1_000f)
        assertEquals(12f, corner.left, 0.01f)
        assertEquals(12f, corner.top, 0.01f)
        assertEquals(520f, corner.width, 0.01f)
        assertTrue("a sliver of a window", origin(0.5f, 0.5f, width = 10f).width > 0f)
    }

    @Test
    fun `longer versions get smaller type`() {
        listOf(true, false).forEach { compact ->
            val sizes = listOf("1.6.1", "1.10.12", "1.10.12-beta").map { MomentMotion.versionSize(it, compact) }
            assertEquals(sizes.sortedDescending(), sizes)
            assertEquals(3, sizes.toSet().size)
        }
    }
}
