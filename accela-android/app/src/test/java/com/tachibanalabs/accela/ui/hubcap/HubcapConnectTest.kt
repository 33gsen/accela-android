package com.tachibanalabs.accela.ui.hubcap

import com.tachibanalabs.accela.data.HUBCAP_BASE_URL
import com.tachibanalabs.accela.data.HUBCAP_SITE_HOST
import com.tachibanalabs.accela.data.HUBCAP_SITE_URL
import com.tachibanalabs.accela.data.HubcapException
import com.tachibanalabs.accela.data.toHubcapFailure
import com.tachibanalabs.accela.ui.components.LinkCopy
import com.tachibanalabs.accela.ui.i18n.AppLanguage
import com.tachibanalabs.accela.ui.i18n.AppText
import com.tachibanalabs.accela.ui.state.HubcapErrorKind
import com.tachibanalabs.accela.ui.state.TestState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class HubcapConnectTest {
    @Before
    fun english() = AppText.setLanguageForTest(AppLanguage.EN)

    @After
    fun reset() = AppText.setLanguageForTest(AppLanguage.EN)

    private fun visible(hasKey: Boolean, connecting: Boolean = false, test: TestState = TestState.IDLE, error: HubcapErrorKind = HubcapErrorKind.NONE) =
        HubcapConnectPolicy.visible(hasKey, connecting, test, error)

    @Test
    fun `no key shows the introduction and a saved key goes to the search`() {
        assertTrue(visible(hasKey = false))
        assertFalse(visible(hasKey = true))
        assertFalse(visible(hasKey = true, test = TestState.OK))
    }

    @Test
    fun `the surface stays while its own test runs but a test from Settings does not bring it up`() {
        assertTrue(visible(hasKey = true, connecting = true, test = TestState.TESTING))
        assertFalse(visible(hasKey = true, connecting = false, test = TestState.TESTING))
    }

    @Test
    fun `only a refused key comes back to the key field`() {
        assertTrue(visible(hasKey = true, test = TestState.ERROR, error = HubcapErrorKind.UNAUTHORIZED))
        listOf(HubcapErrorKind.NETWORK, HubcapErrorKind.CLOUDFLARE, HubcapErrorKind.SERVER, HubcapErrorKind.RATE_LIMITED, HubcapErrorKind.FORBIDDEN).forEach {
            assertFalse(it.name, visible(hasKey = true, test = TestState.ERROR, error = it))
        }
        // An old error without a failed test is not a refusal either.
        assertFalse(visible(hasKey = true, test = TestState.OK, error = HubcapErrorKind.UNAUTHORIZED))
    }

    @Test
    fun `the main button opens the site, then pastes, then tests`() {
        assertEquals(ConnectAction.OPEN_SITE, HubcapConnectPolicy.action(ConnectStep.INTRO, ""))
        assertEquals(ConnectAction.OPEN_SITE, HubcapConnectPolicy.action(ConnectStep.INTRO, "abc"))
        assertEquals(ConnectAction.PASTE, HubcapConnectPolicy.action(ConnectStep.KEY, "  "))
        assertEquals(ConnectAction.TEST, HubcapConnectPolicy.action(ConnectStep.KEY, "abc"))
    }

    @Test
    fun `a test ends connected, refused or saved without an answer`() {
        assertEquals(ConnectOutcome.CONNECTED, HubcapConnectPolicy.outcome(TestState.OK, HubcapErrorKind.NONE))
        assertEquals(ConnectOutcome.REJECTED, HubcapConnectPolicy.outcome(TestState.ERROR, HubcapErrorKind.UNAUTHORIZED))
        assertEquals(ConnectOutcome.SAVED_UNTESTED, HubcapConnectPolicy.outcome(TestState.ERROR, HubcapErrorKind.NETWORK))
        assertEquals(ConnectOutcome.NONE, HubcapConnectPolicy.outcome(TestState.IDLE, HubcapErrorKind.NONE))
    }

    @Test
    fun `paste takes a key and ignores everything that plainly is not one`() {
        assertEquals("hc_123-abc", HubcapConnectPolicy.pastedKey("  hc_123-abc\n"))
        assertEquals("hc_123", HubcapConnectPolicy.pastedKey("Bearer hc_123"))
        listOf(null, "", "  \n", HUBCAP_SITE_URL, "see you at eight").forEach { assertNull(HubcapConnectPolicy.pastedKey(it)) }
    }

    @Test
    fun `the site is the plain Hubcap address, not the API or a deep link`() {
        assertEquals("https://hubcapmanifest.com", HUBCAP_SITE_URL)
        assertEquals("hubcapmanifest.com", HUBCAP_SITE_HOST)
        assertNotEquals(HUBCAP_BASE_URL, HUBCAP_SITE_URL)
    }

    @Test
    fun `a saved but untested key says why`() {
        assertEquals("Key saved, not tested yet. No connection to Hubcap.", HubcapCopy.savedUntested("No connection to Hubcap"))
        assertEquals("Key saved, not tested yet.", HubcapCopy.savedUntested(null))
        assertEquals("Connected as lain", HubcapCopy.connected("lain"))
        assertEquals("Hubcap connected", HubcapCopy.connected(null))
    }

    private fun copy(): List<String> = listOf(
        HubcapCopy.introTitle(), HubcapCopy.introBody(), HubcapCopy.openSite(), HubcapCopy.openHubcap(), HubcapCopy.haveKey(),
        HubcapCopy.chooseZip(), HubcapCopy.zipNote(), HubcapCopy.keyTitle(), HubcapCopy.keyBody(), HubcapCopy.keyPlaceholder(),
        HubcapCopy.pasteKey(), HubcapCopy.paste(), HubcapCopy.saveAndTest(), HubcapCopy.testing(), HubcapCopy.rejected(),
        HubcapCopy.nothingToPaste(), HubcapCopy.connected(null), HubcapCopy.savedUntested(null), LinkCopy.noBrowser(HUBCAP_SITE_URL),
        LinkCopy.copy(), LinkCopy.copied(), HubcapCopy.accountIntro(), HubcapCopy.accountHowTo(),
        HubcapCopy.accountSiteNote(), HubcapCopy.firstRunNote(),
        HubcapException.MissingApiKey().toHubcapFailure().let { "${it.title} ${it.body}" },
        HubcapException.Unauthorized().toHubcapFailure().let { "${it.title} ${it.body}" },
    ) + HubcapCopy.steps().flatMap { listOf(it.first, it.second) }

    @Test
    fun `both languages are complete, speak of a Hubcap key and promise nothing`() {
        val english = copy()
        AppText.setLanguageForTest(AppLanguage.PT_BR)
        val portuguese = copy()
        assertEquals(english.size, portuguese.size)
        english.zip(portuguese).forEach { (en, pt) -> assertNotEquals(en, pt) }
        val banned = listOf("morrenus", "api key", "free", "grátis", "gratuit", "unlimited", "ilimitad", "manifest zip", "steam")
        (english + portuguese).forEach { text ->
            assertTrue(text.isNotBlank())
            banned.forEach { assertFalse("$it in: $text", text.lowercase().contains(it)) }
        }
    }

    @Test
    fun `the way to a key names the site and Discord in both languages`() {
        AppLanguage.entries.forEach { language ->
            AppText.setLanguageForTest(language)
            val steps = HubcapCopy.steps()
            assertEquals(3, steps.size)
            assertTrue(steps.first().first.contains(HUBCAP_SITE_HOST))
            assertTrue(steps.first().second.contains("Discord"))
            assertTrue(HubcapCopy.openSite().contains(HUBCAP_SITE_HOST))
            assertTrue(HubcapCopy.accountHowTo().contains(HUBCAP_SITE_HOST) && HubcapCopy.accountHowTo().contains("Discord"))
        }
    }
}
