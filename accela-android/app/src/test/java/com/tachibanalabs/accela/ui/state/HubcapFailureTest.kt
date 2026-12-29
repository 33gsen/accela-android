package com.tachibanalabs.accela.ui.state

import com.tachibanalabs.accela.data.HubcapException
import com.tachibanalabs.accela.data.toHubcapFailure
import com.tachibanalabs.accela.ui.i18n.AppLanguage
import com.tachibanalabs.accela.ui.i18n.AppText
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Test

/** An error outlives the language it happened in. */
class HubcapFailureTest {
    @Before
    fun setUp() = AppText.setLanguageForTest(AppLanguage.EN)

    @After
    fun tearDown() = AppText.setLanguageForTest(AppLanguage.EN)

    @Test
    fun `a stored failure follows the language`() {
        val account = HubcapAccount(status = HubcapStatus.OFFLINE, failure = HubcapFailure.offline("timeout"))
        val banner = account.failure!!.sentence
        assertEquals("No connection to Hubcap", account.failure!!.title)
        assertEquals("No connection to Hubcap. Check your internet connection.", banner.text)
        AppText.setLanguageForTest(AppLanguage.PT_BR)
        assertEquals("Sem conexão com o Hubcap", account.failure!!.title)
        assertEquals("Verifique sua internet.", account.failure!!.body)
        assertEquals("Sem conexão com o Hubcap. Verifique sua internet.", banner.text)
        AppText.setLanguageForTest(AppLanguage.EN)
        assertEquals("Check your internet connection.", account.failure!!.body)
    }

    @Test
    fun `every answer of the service follows it too`() {
        for (failure in EVERY_ANSWER.map { it.toHubcapFailure() }) {
            AppText.setLanguageForTest(AppLanguage.EN)
            val en = failure.title to failure.body
            AppText.setLanguageForTest(AppLanguage.PT_BR)
            assertNotEquals(failure.kind.name, en.first, failure.title)
            assertNotEquals(failure.kind.name, en.second, failure.body)
        }
    }

}

private val EVERY_ANSWER: List<HubcapException> = listOf(
    HubcapException.MissingApiKey(),
    HubcapException.Unauthorized(),
    HubcapException.Forbidden(),
    HubcapException.NotFound(),
    HubcapException.RateLimited(),
    HubcapException.ServerError(),
    HubcapException.HttpError(418),
    HubcapException.CloudflareChallenge(),
    HubcapException.InvalidResponse(),
    HubcapException.Network(RuntimeException()),
    HubcapException.Network(RuntimeException(), isTimeout = true),
    HubcapException.Unknown(),
)
