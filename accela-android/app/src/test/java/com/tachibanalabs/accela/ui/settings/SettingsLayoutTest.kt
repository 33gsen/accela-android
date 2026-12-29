package com.tachibanalabs.accela.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsLayoutTest {
    private val pending = listOf(SystemRow.PERMISSIONS, SystemRow.BATTERY, SystemRow.SETUP)

    @Test
    fun `companion section only exists with a second display`() {
        assertFalse(SettingsSectionId.COMPANION in SettingsLayout.sections(stageAvailable = false, pending))
        assertTrue(SettingsSectionId.COMPANION in SettingsLayout.sections(stageAvailable = true, pending))
        val phone = SettingsLayout.sections(false, pending)
        assertEquals(SettingsSectionId.ACCOUNT, phone.first())
        assertEquals(SettingsSectionId.ABOUT, phone.last())
        assertTrue("new Feel section (haptics + blur) is always there", SettingsSectionId.FEEL in phone)
    }

    @Test
    fun `updates come right before about on every device`() {
        for (stage in listOf(true, false)) for (rows in listOf(pending, emptyList())) {
            assertEquals(listOf(SettingsSectionId.UPDATES, SettingsSectionId.ABOUT), SettingsLayout.sections(stage, rows).takeLast(2))
        }
    }

    private fun rows(known: Boolean = true, files: Boolean = true, notifications: Boolean = true, battery: Boolean = true) =
        SettingsLayout.systemRows(known, files, notifications, battery)

    @Test
    fun `each system row leaves when its own item is settled`() {
        assertEquals(pending, rows(files = false, notifications = false, battery = false))
        assertEquals(listOf(SystemRow.PERMISSIONS, SystemRow.SETUP), rows(files = false))
        assertEquals("one of the two is not enough", listOf(SystemRow.PERMISSIONS, SystemRow.SETUP), rows(notifications = false))
        assertEquals(listOf(SystemRow.BATTERY, SystemRow.SETUP), rows(battery = false))
        assertEquals(emptyList<SystemRow>(), rows())
    }

    @Test
    fun `nothing is asked before the device was read`() {
        assertEquals(emptyList<SystemRow>(), rows(known = false, files = false, notifications = false))
        assertEquals("battery is read right away", listOf(SystemRow.BATTERY, SystemRow.SETUP), rows(known = false, files = false, battery = false))
    }

    @Test
    fun `the system section exists only while it has rows`() {
        for (stage in listOf(true, false)) {
            assertTrue(SettingsSectionId.SYSTEM in SettingsLayout.sections(stage, rows(battery = false)))
            assertFalse(SettingsSectionId.SYSTEM in SettingsLayout.sections(stage, rows()))
            assertEquals(1, SettingsLayout.sections(stage, pending).size - SettingsLayout.sections(stage, emptyList()).size)
        }
    }

    @Test
    fun `settling the last item moves the open pane to its neighbour`() {
        val settled = SettingsLayout.sections(stageAvailable = false, systemRows = emptyList())
        assertEquals(SettingsSectionId.LANGUAGE, SettingsLayout.shown(SettingsSectionId.SYSTEM, settled))
        assertEquals(SettingsSectionId.COMPANION, SettingsLayout.shown(SettingsSectionId.SYSTEM, SettingsLayout.sections(true, emptyList())))
        assertEquals(SettingsSectionId.ABOUT, SettingsLayout.shown(SettingsSectionId.ABOUT, settled))
    }

    @Test
    fun `navigator follows the scroll and the last section wins at the end`() {
        val s = SettingsLayout.sections(false, pending)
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
