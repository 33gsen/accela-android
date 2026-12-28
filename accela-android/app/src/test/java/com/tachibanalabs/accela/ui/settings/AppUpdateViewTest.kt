package com.tachibanalabs.accela.ui.settings

import com.tachibanalabs.accela.data.update.AppUpdateFailure
import com.tachibanalabs.accela.data.update.UpdateInfo
import com.tachibanalabs.accela.ui.i18n.AppLanguage
import com.tachibanalabs.accela.ui.i18n.AppText
import com.tachibanalabs.accela.ui.state.AppUpdatePhase
import com.tachibanalabs.accela.ui.state.AppUpdateState
import com.tachibanalabs.accela.ui.state.AppUpdateStep
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AppUpdateViewTest {
    private val info = UpdateInfo("1.6.1", "v1.6.1", 17, "https://x", "a".repeat(64), 104_857_600, "2026-12-28T12:00:00Z")
    private fun view(phase: AppUpdatePhase, latest: UpdateInfo? = info, newer: Boolean = latest != null, game: Boolean = false) =
        appUpdateView(AppUpdateState(phase, latest, newer, checkedAtMs = 1_000L), game, now = 2_000L)

    @Before
    fun english() = AppText.setLanguageForTest(AppLanguage.EN)

    @After
    fun reset() = AppText.setLanguageForTest(AppLanguage.EN)

    @Test
    fun `available offers the download with real facts`() {
        val view = view(AppUpdatePhase.Available)
        assertEquals("ACCELA 1.6.1 is available", view.title)
        assertEquals(AppUpdateAction.DOWNLOAD, view.action)
        assertTrue(view.body, "2026" in view.body && "100" in view.body)
        val github = view(AppUpdatePhase.Available, info.copy(sha256 = null))
        assertNull("can't be verified: GitHub only", github.action)
        assertEquals("v1.6.1", github.release?.tag)
    }

    @Test
    fun `nothing published is said as it is`() {
        val none = view(AppUpdatePhase.UpToDate, latest = null)
        assertEquals("No version published yet", none.title)
        assertNull(none.release)
        assertEquals("ACCELA is up to date", view(AppUpdatePhase.UpToDate, newer = false).title)
    }

    @Test
    fun `installing waits for a game download`() {
        assertTrue(view(AppUpdatePhase.Downloaded).actionEnabled)
        assertFalse(view(AppUpdatePhase.Downloaded, game = true).actionEnabled)
    }

    @Test
    fun `every failure explains itself in both languages`() {
        val english = AppUpdateFailure.entries.map { failureText(it, info) }
        assertEquals(AppUpdateFailure.entries.size, english.map { it.first }.toSet().size)
        AppText.setLanguageForTest(AppLanguage.PT_BR)
        val portuguese = AppUpdateFailure.entries.map { failureText(it, info) }
        english.zip(portuguese).forEach { (en, pt) ->
            assertNotEquals(en.first, pt.first)
            assertNotEquals(en.second, pt.second)
        }
        assertEquals("Baixar e instalar", AppUpdateAction.DOWNLOAD.label())
    }

    @Test
    fun `each failure offers what can fix it`() {
        fun action(kind: AppUpdateFailure, step: AppUpdateStep) = view(AppUpdatePhase.Failed(kind, step)).action
        assertEquals(AppUpdateAction.RETRY, action(AppUpdateFailure.OFFLINE, AppUpdateStep.CHECK))
        assertEquals(AppUpdateAction.DOWNLOAD_AGAIN, action(AppUpdateFailure.HASH, AppUpdateStep.DOWNLOAD))
        assertEquals(AppUpdateAction.ALLOW, action(AppUpdateFailure.PERMISSION, AppUpdateStep.INSTALL))
    }
}
