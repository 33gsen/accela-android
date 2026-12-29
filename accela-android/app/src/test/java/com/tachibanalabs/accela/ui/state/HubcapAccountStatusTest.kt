package com.tachibanalabs.accela.ui.state

import org.junit.Assert.assertEquals
import org.junit.Test

/** Settings and the second screen say "Online" for ONLINE, so only a usable account may end there. */
class HubcapAccountStatusTest {
    @Test
    fun `a refused key is never shown as connected`() {
        assertEquals(HubcapStatus.KEY_REFUSED, HubcapErrorKind.UNAUTHORIZED.accountStatus)
        assertEquals(HubcapStatus.KEY_REFUSED, HubcapErrorKind.FORBIDDEN.accountStatus)
        assertEquals(HubcapStatus.NO_KEY, HubcapErrorKind.MISSING_KEY.accountStatus)
    }

    @Test
    fun `only the request limit still means connected`() {
        assertEquals(listOf(HubcapErrorKind.RATE_LIMITED), HubcapErrorKind.entries.filter { it.accountStatus == HubcapStatus.ONLINE })
    }

    @Test
    fun `an unreachable or broken site is offline`() {
        for (kind in listOf(HubcapErrorKind.NETWORK, HubcapErrorKind.SERVER)) assertEquals(HubcapStatus.OFFLINE, kind.accountStatus)
    }
}
