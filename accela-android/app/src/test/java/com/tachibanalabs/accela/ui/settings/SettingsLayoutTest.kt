package com.tachibanalabs.accela.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsLayoutTest {
    @Test
    fun `companion section only exists with a second display`() {
        assertFalse(SettingsSectionId.COMPANION in SettingsLayout.sections(stageAvailable = false))
        assertTrue(SettingsSectionId.COMPANION in SettingsLayout.sections(stageAvailable = true))
        val phone = SettingsLayout.sections(false)
        assertEquals(SettingsSectionId.ACCOUNT, phone.first())
        assertEquals(SettingsSectionId.ABOUT, phone.last())
        assertTrue("new Feel section (haptics + blur) is always there", SettingsSectionId.FEEL in phone)
    }

    @Test
    fun `updates come right before about on every device`() {
        listOf(true, false).forEach { stage ->
            assertEquals(listOf(SettingsSectionId.UPDATES, SettingsSectionId.ABOUT), SettingsLayout.sections(stage).takeLast(2))
        }
    }

    @Test
    fun `navigator follows the scroll and the last section wins at the end`() {
        val s = SettingsLayout.sections(false)
        assertEquals(SettingsSectionId.ACCOUNT, SettingsLayout.activeFor(0, s, firstSectionIndex = 2, atEnd = false))
        assertEquals(SettingsSectionId.ACCOUNT, SettingsLayout.activeFor(2, s, 2, false))
        assertEquals(s[3], SettingsLayout.activeFor(5, s, 2, false))
        assertEquals(SettingsSectionId.ABOUT, SettingsLayout.activeFor(4, s, 2, atEnd = true))
        assertEquals(2 + s.indexOf(SettingsSectionId.FEEL), SettingsLayout.indexOf(SettingsSectionId.FEEL, s, 2))
    }

    @Test
    fun `list-detail only on wide layouts`() {
        assertFalse(SettingsLayout.twoPane(412f, 915f))
        assertTrue(SettingsLayout.twoPane(915f, 412f))
        assertFalse("tiny landscape keeps one column", SettingsLayout.twoPane(560f, 320f))
    }
}
