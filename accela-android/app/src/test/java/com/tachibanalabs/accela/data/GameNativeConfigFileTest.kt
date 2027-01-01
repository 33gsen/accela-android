package com.tachibanalabs.accela.data

import com.tachibanalabs.accela.data.community.report
import com.tachibanalabs.accela.ui.community.blockReason
import com.tachibanalabs.accela.ui.community.configExplanation
import com.tachibanalabs.accela.ui.community.configMissingPartsNote
import com.tachibanalabs.accela.ui.community.configSteps
import com.tachibanalabs.accela.ui.community.incompleteConfigNote
import com.tachibanalabs.accela.ui.community.launchError
import com.tachibanalabs.accela.ui.community.reportIdentity
import com.tachibanalabs.accela.ui.i18n.AppLanguage
import com.tachibanalabs.accela.ui.i18n.AppText
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GameNativeConfigFileTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val config = """{"containerVariant":"bionic","wineVersion":"proton-9.0-arm64ec","dxwrapper":"dxvk",
        "dxwrapperConfig":"2.6.2-1-gplasync-0,framerate=0,async=1","startupSelection":1,"useSteamInput":false,
        "graphicsDriverConfig":"vulkanVersion=1.3,version=turnip","executablePath":"C:\\other\\game.exe","drives":"D:/x"}"""

    private fun built(program: String? = null, from: String = config) =
        Json.parseToJsonElement(GameNativeConfigFile.build(from, program)!!).jsonObject

    @Before
    fun english() = AppText.setLanguageForTest(AppLanguage.EN)

    @After
    fun reset() = AppText.setLanguageForTest(AppLanguage.EN)

    @Test
    fun `gamenative takes configurations since 1_3_0`() {
        listOf("1.3.0", "1.4.2", "v1.4.2", "1.4.3-prerelease", "2.0").forEach { assertTrue(it, GameNativeConfigFile.supportsConfig(it)) }
        listOf("1.2.9", "1.3.0-prerelease", "0.9", "", "dev", null).forEach { assertFalse("$it", GameNativeConfigFile.supportsConfig(it)) }
    }

    @Test
    fun `the first thing missing is the one reported`() {
        fun block(library: Boolean = true, installed: Boolean = true, version: String? = "1.4.2", registered: Boolean = true) =
            GameNativeConfigFile.block(library, installed, version, registered)
        assertNull(block())
        assertEquals(ConfigLaunchBlock.NOT_IN_LIBRARY, block(library = false, installed = false))
        assertEquals(ConfigLaunchBlock.NOT_INSTALLED, block(installed = false, version = null))
        assertEquals(ConfigLaunchBlock.UNSUPPORTED_VERSION, block(version = "1.2.0", registered = false))
        assertEquals(ConfigLaunchBlock.NOT_REGISTERED, block(registered = false))
    }

    @Test
    fun `the file says which setting the first value is`() {
        assertEquals("version=2.6.2-1-gplasync-0,framerate=0,async=1", built()["dxwrapperConfig"]!!.jsonPrimitive.content)
        val named = config.replace("\"2.6.2-1", "\"version=2.6.2-1")
        assertEquals("version=2.6.2-1-gplasync-0,framerate=0,async=1", built(from = named)["dxwrapperConfig"]!!.jsonPrimitive.content)
    }

    @Test
    fun `everything else goes as it came, except the other device's folders`() {
        val file = built()
        val original = Json.parseToJsonElement(config).jsonObject
        listOf("containerVariant", "wineVersion", "startupSelection", "useSteamInput", "graphicsDriverConfig").forEach { assertEquals(original[it], file[it]) }
        assertNull(file["executablePath"])
        assertNull(file["drives"])
        assertEquals("Bin/Game.exe", built("Bin/Game.exe")["executablePath"]!!.jsonPrimitive.content)
    }

    @Test
    fun `a configuration gamenative would refuse makes no file`() {
        assertTrue(GameNativeConfigFile.complete(config))
        listOf("", "{}", "[]", "not json", """{"dxwrapper":"dxvk","dxwrapperConfig":"2.4.1"}""", config.replace("proton-9.0-arm64ec", ""), config.replace("\"bionic\"", "null"))
            .forEach {
                assertNull(it.take(30), GameNativeConfigFile.build(it))
                assertFalse(GameNativeConfigFile.complete(it))
            }
    }

    @Test
    fun `the file has the game's name and leaves the picker after a day`() {
        assertEquals("Half-Life 2 Episode One.json", GameNativeConfigFile.fileName("Half-Life 2: Episode One"))
        assertEquals("GameNative.json", GameNativeConfigFile.fileName("???"))
        assertTrue(GameNativeConfigFile.offered(tmp.root).isEmpty())
        val file = File(GameNativeConfigFile.folder(tmp.root).apply { mkdirs() }, "a.json").apply { writeText("{}") }
        assertEquals(listOf(file), GameNativeConfigFile.offered(tmp.root))
        assertTrue(GameNativeConfigFile.offered(tmp.root, System.currentTimeMillis() + GameNativeConfigFile.SHOWN_MS + 1_000).isEmpty())
    }

    @Test
    fun `texts exist in both languages`() {
        fun texts() = ConfigLaunchBlock.entries.mapNotNull(::blockReason) + configSteps("Hades", added = true) + configSteps("Hades", added = false) +
            listOf(launchError(ConfigLaunchResult.Failed)!!, configExplanation(), configMissingPartsNote(), incompleteConfigNote())
        val english = texts()
        AppText.setLanguageForTest(AppLanguage.PT_BR)
        english.zip(texts()).forEach { (en, pt) -> assertNotEquals(en, pt) }
        assertTrue(configSteps("Hades", added = true).last().contains("Hades.json"))
        assertNull("adding it is the first step instead", blockReason(ConfigLaunchBlock.NOT_REGISTERED))
        assertEquals(configSteps("Hades", added = true).size + 1, configSteps("Hades", added = false).size)
        assertNull("hidden, not explained", blockReason(ConfigLaunchBlock.NOT_IN_LIBRARY))
        assertNull(launchError(ConfigLaunchResult.Opened))
        assertNotNull(launchError(ConfigLaunchResult.UnsupportedVersion))
    }

    @Test
    fun `the report is named before going there`() {
        val text = reportIdentity(report("a", rank = 1, soc = "Snapdragon 8 Elite", fields = mapOf("emulator_version" to "v1.4.2"), device = "Galaxy S25+"))
        assertEquals("Galaxy S25+ · Snapdragon 8 Elite · GameNative 1.4.2 · Perfect", text)
    }
}
