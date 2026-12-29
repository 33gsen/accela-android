package com.tachibanalabs.accela.ui.settings

import com.tachibanalabs.accela.ui.state.HubcapAccount
import com.tachibanalabs.accela.ui.state.HubcapStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class AccountCopyTest {
    private fun summary(status: HubcapStatus, name: String? = null, key: Boolean = true) =
        AccountCopy.summary(key, HubcapAccount(status = status, username = name))

    @Test
    fun `a refused key is never called saved`() {
        assertEquals("Key refused", summary(HubcapStatus.KEY_REFUSED))
        assertEquals("an old name doesn't hide it", "Key refused", summary(HubcapStatus.KEY_REFUSED, "lain"))
    }

    @Test
    fun `the summary agrees with the card`() {
        assertEquals("Signed in as lain", summary(HubcapStatus.ONLINE, "lain"))
        assertEquals("Hubcap key saved", summary(HubcapStatus.ONLINE))
        assertEquals("Hubcap key saved · Offline", summary(HubcapStatus.OFFLINE, "lain"))
        assertEquals("Hubcap key saved · Cloudflare check", summary(HubcapStatus.CLOUDFLARE))
        assertEquals("Hubcap key saved", summary(HubcapStatus.UNKNOWN))
        assertEquals("Checking…", summary(HubcapStatus.CHECKING))
        assertEquals("a silent refresh doesn't blink", "Signed in as lain", summary(HubcapStatus.CHECKING, "lain"))
    }

    @Test
    fun `without a key nothing else matters`() {
        for (status in HubcapStatus.entries) assertEquals("No Hubcap key yet", summary(status, "lain", key = false))
    }
}
