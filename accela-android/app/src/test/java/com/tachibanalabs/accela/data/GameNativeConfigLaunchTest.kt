package com.tachibanalabs.accela.data

import com.tachibanalabs.accela.data.community.report
import com.tachibanalabs.accela.ui.community.blockReason
import com.tachibanalabs.accela.ui.community.ignoredKeysNote
import com.tachibanalabs.accela.ui.community.launchError
import com.tachibanalabs.accela.ui.community.launchExplanation
import com.tachibanalabs.accela.ui.community.reportIdentity
import com.tachibanalabs.accela.ui.i18n.AppLanguage
import com.tachibanalabs.accela.ui.i18n.AppText
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class GameNativeConfigLaunchTest {
    // Odd spacing and order on purpose: GameNative must get EmuReady's own text.
    private val config = """{ "wineVersion":"proton-10",  "dxwrapper": "dxvk","dxwrapperConfig":"2.4.1,async=1", "fexcoreVersion":"2508" }"""

    @Before
    fun english() = AppText.setLanguageForTest(AppLanguage.EN)

    @After
    fun reset() = AppText.setLanguageForTest(AppLanguage.EN)

    @Test
    fun `gamenative takes configurations since 1_3_0`() {
        listOf("1.3.0", "1.4.2", "v1.4.2", "1.4.3-prerelease", "2.0").forEach { assertTrue(it, GameNativeConfigLaunch.supportsConfig(it)) }
        listOf("1.2.9", "1.3.0-prerelease", "0.9", "", "dev", null).forEach { assertFalse("$it", GameNativeConfigLaunch.supportsConfig(it)) }
    }

    @Test
    fun `the first thing missing is the one reported`() {
        fun block(library: Boolean = true, installed: Boolean = true, version: String? = "1.4.2", registered: Boolean = true) =
            GameNativeConfigLaunch.block(library, installed, version, registered)
        assertNull(block())
        assertEquals(ConfigLaunchBlock.NOT_IN_LIBRARY, block(library = false, installed = false))
        assertEquals(ConfigLaunchBlock.NOT_INSTALLED, block(installed = false, version = null))
        assertEquals(ConfigLaunchBlock.UNSUPPORTED_VERSION, block(version = "1.2.0", registered = false))
        assertEquals(ConfigLaunchBlock.NOT_REGISTERED, block(registered = false))
    }

    @Test
    fun `keys are split by what the launch accepts`() {
        val keys = GameNativeConfigLaunch.keys(config)!!
        assertEquals(setOf("dxwrapper", "dxwrapperConfig"), keys.applied)
        assertEquals(setOf("wineVersion", "fexcoreVersion"), keys.ignored)
        listOf("containerVariant", "steamType", "emulator", "useSteamInput", "graphicsDriverConfig", "renderer", "useDRI3", "hdrEnabled")
            .forEach { assertFalse(it, it in GameNativeConfigLaunch.LAUNCH_KEYS) }
    }

    @Test
    fun `a configuration gamenative would drop is not launched`() {
        listOf("", "{}", "[]", "not json", """{"wineVersion":"x"}""", """{"envVars":"${"a".repeat(GameNativeConfigLaunch.MAX_BYTES)}"}""")
            .forEach { assertNull(it.take(30), GameNativeConfigLaunch.keys(it)) }
    }

    @Test
    fun `the configuration is sent exactly as received`() {
        val extras = GameNativeConfigLaunch.extras(GameNativeRegistration(1234, "steam", "export"), config)
        assertEquals(mapOf("game_source" to "STEAM", "app_id" to 1234, "container_config" to config), extras)
        assertEquals("CUSTOM_GAME", GameNativeConfigLaunch.extras(GameNativeRegistration(1, "??", "x"), config)["game_source"])
    }

    @Test
    fun `texts exist in both languages`() {
        fun texts() = ConfigLaunchBlock.entries.mapNotNull(::blockReason) +
            listOf(launchError(ConfigLaunchResult.Failed)!!, launchExplanation(), ignoredKeysNote(config)!!)
        val english = texts()
        AppText.setLanguageForTest(AppLanguage.PT_BR)
        english.zip(texts()).forEach { (en, pt) -> assertNotEquals(en, pt) }
        assertEquals("O jogo precisa estar registrado no GameNative", blockReason(ConfigLaunchBlock.NOT_REGISTERED))
        assertNull("hidden, not explained", blockReason(ConfigLaunchBlock.NOT_IN_LIBRARY))
        assertNull(launchError(ConfigLaunchResult.Opened))
        assertNull(ignoredKeysNote("""{"dxwrapper":"dxvk"}"""))
        assertNotNull(launchError(ConfigLaunchResult.UnsupportedVersion))
    }

    @Test
    fun `the report is named before launching`() {
        AppText.setLanguageForTest(AppLanguage.EN)
        val text = reportIdentity(report("a", rank = 1, soc = "Snapdragon 8 Elite", fields = mapOf("emulator_version" to "v1.4.2"), device = "Galaxy S25+"))
        assertEquals("Galaxy S25+ · Snapdragon 8 Elite · GameNative 1.4.2 · Perfect", text)
    }
}
