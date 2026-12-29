package com.tachibanalabs.accela.service

import com.tachibanalabs.accela.service.SoundPolicy.Surroundings
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundPolicyTest {
    private val here = Surroundings(onScreen = true, ringing = true, doNotDisturb = false)
    private fun plays(sound: AccelaSound, enabled: Boolean = true, around: Surroundings = here, playingForMs: Long = 0L) =
        SoundPolicy.plays(sound, enabled, around, playingForMs)

    @Test
    fun `nothing plays with the setting off, on silent, on do not disturb or in the background`() {
        for (sound in AccelaSound.entries) {
            assertTrue(plays(sound))
            assertFalse(plays(sound, enabled = false))
            assertFalse(plays(sound, around = here.copy(ringing = false)))
            assertFalse(plays(sound, around = here.copy(doNotDisturb = true)))
            assertFalse(plays(sound, around = here.copy(onScreen = false)))
        }
    }

    @Test
    fun `an ending speaks over a start, never the other way around`() {
        assertTrue(plays(AccelaSound.LEAVE, playingForMs = 900L))
        assertFalse("the next game in the queue starts right after", plays(AccelaSound.ENTER, playingForMs = 900L))
        assertTrue(plays(AccelaSound.ENTER, playingForMs = -10L))
    }

    @Test
    fun `the notification is only heard when ACCELA was not`() {
        assertTrue(SoundPolicy.notificationSound(enabled = true, played = false))
        assertFalse(SoundPolicy.notificationSound(enabled = true, played = true))
        assertFalse(SoundPolicy.notificationSound(enabled = false, played = false))
    }
}
