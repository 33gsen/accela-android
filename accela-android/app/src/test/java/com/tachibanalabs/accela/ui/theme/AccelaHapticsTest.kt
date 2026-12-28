package com.tachibanalabs.accela.ui.theme

import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.core.view.HapticFeedbackConstantsCompat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccelaHapticsTest {

    @Test
    fun `every event maps to a semantic AndroidX constant`() {
        assertEquals(HapticFeedbackConstantsCompat.VIRTUAL_KEY, AccelaHapticMapping.constantFor(AccelaHaptic.Tap))
        assertEquals(HapticFeedbackConstantsCompat.SEGMENT_TICK, AccelaHapticMapping.constantFor(AccelaHaptic.Select))
        assertEquals(HapticFeedbackConstantsCompat.TOGGLE_ON, AccelaHapticMapping.constantFor(AccelaHaptic.ToggleOn))
        assertEquals(HapticFeedbackConstantsCompat.TOGGLE_OFF, AccelaHapticMapping.constantFor(AccelaHaptic.ToggleOff))
        assertEquals(HapticFeedbackConstantsCompat.CONFIRM, AccelaHapticMapping.constantFor(AccelaHaptic.Confirm))
        assertEquals(HapticFeedbackConstantsCompat.REJECT, AccelaHapticMapping.constantFor(AccelaHaptic.Reject))
        assertEquals(HapticFeedbackConstantsCompat.DRAG_START, AccelaHapticMapping.constantFor(AccelaHaptic.DragStart))
        assertEquals(HapticFeedbackConstantsCompat.SEGMENT_FREQUENT_TICK, AccelaHapticMapping.constantFor(AccelaHaptic.DragTick))
        assertEquals(HapticFeedbackConstantsCompat.GESTURE_THRESHOLD_ACTIVATE, AccelaHapticMapping.constantFor(AccelaHaptic.DragSnap))
        // Every enum value is covered (no crash / no fallthrough).
        AccelaHaptic.entries.forEach { AccelaHapticMapping.constantFor(it) }
    }

    @Test
    fun `toggle picks on or off`() {
        assertEquals(AccelaHaptic.ToggleOn, AccelaHapticMapping.toggle(true))
        assertEquals(AccelaHaptic.ToggleOff, AccelaHapticMapping.toggle(false))
    }

    @Test
    fun `stock compose feedback is routed through ACCELA events`() {
        assertEquals(AccelaHaptic.LongPress, AccelaHapticMapping.fromCompose(HapticFeedbackType.LongPress))
        assertEquals(AccelaHaptic.ToggleOn, AccelaHapticMapping.fromCompose(HapticFeedbackType.ToggleOn))
        assertEquals(AccelaHaptic.Select, AccelaHapticMapping.fromCompose(HapticFeedbackType.SegmentTick))
        assertEquals(AccelaHaptic.Tap, AccelaHapticMapping.fromCompose(HapticFeedbackType.VirtualKey))
    }

    @Test
    fun `gate swallows the double buzz of one press`() {
        val gate = HapticGate(windowMs = 45, tickWindowMs = 28)
        assertTrue(gate.allow(AccelaHaptic.Tap, 1_000))
        assertFalse("same event inside the window is a duplicate", gate.allow(AccelaHaptic.Tap, 1_020))
        assertTrue("after the window it buzzes again", gate.allow(AccelaHaptic.Tap, 1_100))
    }

    @Test
    fun `gate lets different events through and rate-limits drag ticks`() {
        val gate = HapticGate(windowMs = 45, tickWindowMs = 28)
        assertTrue(gate.allow(AccelaHaptic.Tap, 0))
        assertTrue("a different event is never swallowed", gate.allow(AccelaHaptic.Confirm, 5))
        assertTrue(gate.allow(AccelaHaptic.DragTick, 100))
        assertFalse("fast fling ticks are rate-limited", gate.allow(AccelaHaptic.DragTick, 110))
        assertTrue(gate.allow(AccelaHaptic.DragTick, 130))
    }
}
