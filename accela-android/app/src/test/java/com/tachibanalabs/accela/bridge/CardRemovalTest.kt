package com.tachibanalabs.accela.bridge

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A card pulled out halfway is reported as such, not as a card without permission. */
class CardRemovalTest {
    private val card = "/storage/1A2B-3C4D/Games/G"
    private var pauses = 0

    /** The card's folder disappears after [leavesAfter] pauses; never when null. */
    private fun explains(dest: String, cause: String?, leavesAfter: Int?): Boolean = runBlocking {
        pauses = 0
        CardRemoval.explains(dest, cause, isMissing = { leavesAfter != null && pauses >= leavesAfter }, pause = { pauses++ })
    }

    @Test
    fun `access denied while the card is leaving is the card leaving`() {
        assertTrue(explains(card, "denied", leavesAfter = 5))
        assertTrue("the engine was killed with it", explains(card, null, leavesAfter = 1))
        assertTrue(explains(card, "space", leavesAfter = 0))
        assertEquals("already gone: no wait", 0, pauses)
    }

    @Test
    fun `a card that stays gets its own reason`() {
        assertFalse(explains(card, "denied", leavesAfter = null))
        assertFalse(explains(card, "space", leavesAfter = null))
        assertEquals("a full card is not leaving", 0, pauses)
    }

    @Test
    fun `the internal storage never leaves`() {
        assertFalse(explains("/storage/emulated/0/Games/G", "denied", leavesAfter = 0))
        assertEquals(0, pauses)
    }
}
