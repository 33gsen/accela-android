package com.tachibanalabs.accela.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** On the JVM the primary storage is the usual `/storage/emulated/0`. */
class StoragePathsTest {
    private val card = "/storage/1A2B-3C4D"

    @Test
    fun `every name of the primary storage is the primary storage`() {
        for (alias in listOf("/sdcard", "/storage/self/primary", "/storage/emulated/0")) {
            assertEquals("/storage/emulated/0", StoragePaths.resolvePrimaryAlias(alias))
            assertEquals("/storage/emulated/0/Games/Pc", StoragePaths.resolvePrimaryAlias("$alias/Games/Pc/"))
            assertTrue(StoragePaths.isUnderPrimary("$alias/Games"))
            assertNull(StoragePaths.removableRoot("$alias/Games"))
        }
        assertEquals("/sdcard/Games", StoragePaths.displayPath("/storage/emulated/0/Games"))
    }

    @Test
    fun `a card keeps its real path`() {
        val games = "$card/Games/Fear & Hunger ação"
        assertEquals(games, StoragePaths.resolvePrimaryAlias("$games/"))
        assertEquals(games, StoragePaths.displayPath(games))
        assertFalse(StoragePaths.isUnderPrimary(games))
        assertEquals(card, StoragePaths.removableRoot(games))
        assertEquals(card, StoragePaths.removableRoot(card))
    }

    @Test
    fun `only real volume names are volumes`() {
        for (path in listOf("/storage", "/storage/", "/storage/emulated/10/G", "/storage/self/x", "/storage/../data", "/storage/./x", "/storage/a b/x", "/data/x", "/sdcard2/x", "")) {
            assertNull(path, StoragePaths.removableRoot(path))
        }
    }

    @Test
    fun `a similar name is another folder`() {
        assertTrue(StoragePaths.isUnder("$card/G", card))
        assertTrue(StoragePaths.isUnder("$card/", card))
        assertFalse(StoragePaths.isUnder("${card}5/G", card))
        assertFalse(StoragePaths.isUnderPrimary("/sdcardx/G"))
        assertFalse(StoragePaths.isUnderPrimary("/storage/emulated/01"))
        assertEquals("Games/X", StoragePaths.relativeTo("$card/Games/X/", card))
        assertEquals("", StoragePaths.relativeTo(card, card))
        assertNull(StoragePaths.relativeTo("${card}5", card))
    }

    @Test
    fun `a card is missing only when its root is gone`() {
        val mounted = { root: String -> root == card }
        assertFalse(StoragePaths.isVolumeMissing("$card/Games/New", mounted))
        assertTrue(StoragePaths.isVolumeMissing("/storage/DEAD-BEEF/Games", mounted))
        assertFalse("the internal storage never is", StoragePaths.isVolumeMissing("/sdcard/Games") { false })
    }

    @Test
    fun `folders open in the Files app on their own volume`() {
        assertEquals("primary:Games/Pc/G", StoragePaths.documentId("/sdcard/Games/Pc/G"))
        assertEquals("primary:Games", StoragePaths.documentId("/storage/emulated/0/Games/"))
        assertEquals("primary:", StoragePaths.documentId("/storage/self/primary"))
        assertEquals("1A2B-3C4D:Games/Fear & Hunger", StoragePaths.documentId("$card/Games/Fear & Hunger"))
        assertEquals("1A2B-3C4D:", StoragePaths.documentId(card))
        assertNull(StoragePaths.documentId("/data/local/tmp"))
    }

    @Test
    fun `a summary names the card, never its code`() {
        assertEquals("SanDisk", StoragePaths.shortName(card, "SanDisk"))
        assertEquals("SD card", StoragePaths.shortName("$card/", null))
        assertEquals("Games", StoragePaths.shortName("$card/Games", "SanDisk"))
        assertEquals("ACCELA", StoragePaths.shortName("/storage/emulated/0/Games/ACCELA", "Internal storage"))
        assertEquals("sdcard", StoragePaths.shortName("/storage/emulated/0", "Internal storage"))
    }
}
