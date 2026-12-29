package com.tachibanalabs.accela.data

import com.tachibanalabs.accela.ui.i18n.AppLanguage
import com.tachibanalabs.accela.ui.i18n.AppText
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import com.tachibanalabs.accela.ui.stage.formatBytes as stageBytes
import com.tachibanalabs.accela.ui.stage.formatSpeed as stageSpeed
import com.tachibanalabs.accela.ui.state.formatBytes as stateBytes
import com.tachibanalabs.accela.ui.state.formatSpeed as stateSpeed

/** One game, one size, whatever the screen. */
class SizeTextTest {
    private val before = AppText.language
    private val mb = 1024L * 1024L

    @After
    fun restore() { AppText.setLanguageForTest(before) }

    @Test
    fun `every screen writes a size the same way, in the language of the app`() {
        for ((language, expected) in listOf(AppLanguage.EN to listOf("978 MB", "0.98 GB", "10.57 GB"), AppLanguage.PT_BR to listOf("978 MB", "0,98 GB", "10,57 GB"))) {
            AppText.setLanguageForTest(language)
            val sizes = listOf(978 * mb, 1004 * mb, (10.57 * 1024 * mb).toLong())
            assertEquals(expected, sizes.map(::formatBytes))
            assertEquals(expected, sizes.map { stageBytes(it) })
            assertEquals(expected, sizes.map { stateBytes(it) })
        }
    }

    @Test
    fun `a speed has one decimal at most`() {
        AppText.setLanguageForTest(AppLanguage.EN)
        val speeds = listOf((9.46 * mb).toLong(), 150 * mb, 300 * 1024L, 0L)
        val expected = listOf("9.5 MB/s", "150 MB/s", "300 KB/s", "— MB/s")
        assertEquals(expected, speeds.map(::formatSpeed))
        assertEquals(expected, speeds.map { stageSpeed(it) })
        assertEquals(expected, speeds.map { stateSpeed(it) })
        AppText.setLanguageForTest(AppLanguage.PT_BR)
        assertEquals("9,5 MB/s", formatSpeed(speeds[0]))
    }
}
