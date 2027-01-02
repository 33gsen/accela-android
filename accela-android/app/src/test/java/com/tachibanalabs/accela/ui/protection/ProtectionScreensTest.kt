package com.tachibanalabs.accela.ui.protection

import com.tachibanalabs.accela.data.ports.PortApk
import com.tachibanalabs.accela.data.ports.PortGame
import com.tachibanalabs.accela.data.ports.PortHandover
import com.tachibanalabs.accela.data.ports.PortNeed
import com.tachibanalabs.accela.data.ports.PortTake
import com.tachibanalabs.accela.data.ports.PortVersion
import com.tachibanalabs.accela.data.GameSystem
import com.tachibanalabs.accela.data.protection.GameProtection
import com.tachibanalabs.accela.ui.i18n.AppLanguage
import com.tachibanalabs.accela.ui.i18n.AppText
import com.tachibanalabs.accela.ui.stage.FocusCta
import com.tachibanalabs.accela.ui.stage.PalcoHubcapFocus
import com.tachibanalabs.accela.ui.stage.hubcapCtaView
import com.tachibanalabs.accela.ui.stage.pcCtaView
import com.tachibanalabs.accela.ui.stage.toPalcoUiState
import com.tachibanalabs.accela.ui.state.AppUiState
import com.tachibanalabs.accela.ui.state.PortsUiState
import com.tachibanalabs.accela.ui.state.ProtectionUiState
import com.tachibanalabs.accela.ui.state.ProtectionWarning
import com.tachibanalabs.accela.ui.state.forShell
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** What the screens say about Denuvo and anti-cheats, and on which side of a page. */
class ProtectionScreensTest {
    private val language = AppText.language

    @Before
    fun english() { AppText.setLanguageForTest(AppLanguage.EN) }

    @After
    fun restore() { AppText.setLanguageForTest(language) }

    private val lock = GameProtection(denuvo = true)
    private val watched = GameProtection(antiCheat = true, names = listOf("BattlEye"))
    private val mild = GameProtection(antiCheat = true, names = listOf("VAC"), onlineOnly = true)

    @Test
    fun `the warning says what the game has and that it will very likely not work`() {
        assertEquals("This game has Denuvo", ProtectionCopy.title(lock))
        assertEquals("This game has an anti-cheat", ProtectionCopy.title(watched))
        assertEquals("This game has Denuvo and an anti-cheat", ProtectionCopy.title(lock + watched))
        listOf(lock, watched, lock + watched, lock + mild).forEach { assertEquals("It will very likely not work on Android.", ProtectionCopy.odds(it)) }
        assertTrue("online matches" in ProtectionCopy.odds(mild))
        assertEquals("Anti-cheat · BattlEye", ProtectionCopy.antiCheatTitle(watched))
        assertEquals("nobody named it", "Anti-cheat", ProtectionCopy.antiCheatTitle(GameProtection(antiCheat = true)))
        AppText.setLanguageForTest(AppLanguage.PT_BR)
        assertEquals("As chances de ele não funcionar no Android são altas.", ProtectionCopy.odds(lock))
    }

    private val focus = PalcoHubcapFocus("10", "Game")
    private fun button(focus: PalcoHubcapFocus, cta: FocusCta = FocusCta.DOWNLOAD, embedded: Boolean = true) =
        pcCtaView(hubcapCtaView(cta, null, ""), cta, focus, embedded)

    @Test
    fun `the page warns under Download, and only there`() {
        assertEquals("Has Denuvo: it will very likely not work.", button(focus.copy(protection = lock)).caption)
        assertTrue(button(focus.copy(protection = lock)).warns)
        assertFalse(button(focus).warns)
        assertFalse("what is going on comes first", button(focus.copy(protection = lock), FocusCta.FETCHING).warns)
    }

    @Test
    fun `the second screen says where the warning is`() {
        val open = focus.copy(protection = lock, asking = true)
        assertEquals("Answer above", button(open, embedded = false).label)
        assertEquals("Download", button(open, embedded = true).label)
    }

    private fun state(android: Boolean): AppUiState {
        val version = PortVersion("a/b", "B", "b", PortNeed.GAME, GameSystem.WINDOWS, null, PortTake(PortHandover.FOLDER), packageName = "com.b", signer = "s", apk = PortApk("https://x/b.apk", 1L))
        return AppUiState(
            ports = PortsUiState(games = mapOf("10" to PortGame("10", "Game", listOf(version))), sides = mapOf("10" to android)),
            protection = ProtectionUiState(listed = mapOf("10" to lock)),
        )
    }

    @Test
    fun `how the PC version runs for others isn't on the Android side`() {
        fun community(android: Boolean) = state(android).toPalcoUiState(libraryFocus = null, depotSelection = null, hubcapFocus = focus).community
        assertNotNull(community(android = false))
        assertNull(community(android = true))
    }

    @Test
    fun `the shell shows the first warning`() {
        val warnings = listOf("10", "20").map { ProtectionWarning(it, "Game", lock) }
        assertEquals("10", AppUiState(protection = ProtectionUiState(warnings = warnings)).forShell().protectionWarning?.appId)
        assertNull(AppUiState().forShell().protectionWarning)
    }
}
