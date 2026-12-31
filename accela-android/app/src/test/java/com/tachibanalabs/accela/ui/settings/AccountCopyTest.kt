package com.tachibanalabs.accela.ui.settings

import com.tachibanalabs.accela.ui.state.HubcapAccount
import com.tachibanalabs.accela.ui.state.HubcapStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class AccountCopyTest {
    private fun row(status: HubcapStatus, name: String? = null, key: Boolean = true, limit: Int = 0) =
        AccountCopy.short(key, HubcapAccount(status = status, username = name, dailyUsage = 2, dailyLimit = limit))

    @Test
    fun `a problem comes before the numbers`() {
        assertEquals("Key refused", row(HubcapStatus.KEY_REFUSED, "lain", limit = 25))
        assertEquals("Offline", row(HubcapStatus.OFFLINE, "lain", limit = 25))
        assertEquals("Cloudflare check", row(HubcapStatus.CLOUDFLARE, limit = 25))
    }

    @Test
    fun `the row shows today's use, then who it is`() {
        assertEquals("2 / 25", row(HubcapStatus.ONLINE, "lain", limit = 25))
        assertEquals("a silent refresh doesn't blink", "2 / 25", row(HubcapStatus.CHECKING, "lain", limit = 25))
        assertEquals("lain", row(HubcapStatus.ONLINE, "lain"))
        assertEquals("Checking…", row(HubcapStatus.CHECKING))
    }

    @Test
    fun `without a key nothing else matters`() {
        for (status in HubcapStatus.entries) assertEquals("No key", row(status, "lain", key = false, limit = 25))
    }
}
