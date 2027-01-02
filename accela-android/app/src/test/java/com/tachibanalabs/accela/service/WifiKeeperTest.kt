package com.tachibanalabs.accela.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiKeeperTest {
    private val keeper = WifiKeeper()

    private fun off(screenOn: Boolean = false, airplane: Boolean = false) = keeper.onWifi(on = false, screenOn = screenOn, airplane = airplane)
    private fun on(screenOn: Boolean = false) = keeper.onWifi(on = true, screenOn = screenOn, airplane = false)

    @Test
    fun `switched off with the screen it comes back and is given back at the end`() {
        keeper.begin(wifiOn = true)
        assertTrue(off())
        on()
        assertTrue(keeper.end(screenOn = false))
        // Nothing is left for the next time.
        assertFalse(off())
        assertFalse(keeper.end(screenOn = false))
    }

    @Test
    fun `what the person does is left alone`() {
        keeper.begin(wifiOn = true)
        assertFalse(off(screenOn = true))
        // Still off when the screen goes off.
        assertFalse(off())
        keeper.begin(wifiOn = true)
        assertFalse(off(airplane = true))
        keeper.end(screenOn = true)
        // A download over mobile data doesn't ask for Wi-Fi.
        keeper.begin(wifiOn = false)
        assertFalse(off())
    }

    @Test
    fun `with the screen on again it is not ours to turn off`() {
        keeper.begin(wifiOn = true)
        assertTrue(off())
        on()
        keeper.onScreenOn()
        assertFalse(keeper.end(screenOn = false))
    }

    @Test
    fun `it doesn't insist for ever`() {
        keeper.begin(wifiOn = true)
        repeat(5) { assertTrue(off()); on() }
        assertFalse(off())
        keeper.onScreenOn()
        on(screenOn = true)
        assertTrue(off())
    }

    @Test
    fun `the next download of the queue goes on with the same Wi-Fi`() {
        keeper.begin(wifiOn = true)
        assertTrue(off())
        on()
        keeper.begin(wifiOn = true)
        assertTrue(off())
        on()
        assertTrue(keeper.end(screenOn = false))
    }
}
