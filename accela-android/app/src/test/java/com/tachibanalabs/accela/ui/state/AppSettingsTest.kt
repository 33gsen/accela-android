package com.tachibanalabs.accela.ui.state

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class AppSettingsTest {
    @Test
    fun `restoring defaults keeps what belongs to the user`() {
        val mine = AppSettings(
            hubcapApiKey = "test-key",
            recentSearches = listOf("fear", "hollow"),
            sonicUnlocked = true,
            destination = "/storage/emulated/0/Elsewhere",
            maxDownloads = 3,
            soundEnabled = false,
            hapticsEnabled = false,
            communityEnabled = false,
            secondScreenEnabled = true,
        )
        assertEquals(
            AppSettings(hubcapApiKey = "test-key", recentSearches = listOf("fear", "hollow"), sonicUnlocked = true),
            mine.restoredDefaults(),
        )
        assertFalse("the key never shows up in text", "test-key" in mine.toString())
    }
}
