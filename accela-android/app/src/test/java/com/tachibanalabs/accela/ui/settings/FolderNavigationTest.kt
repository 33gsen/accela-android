package com.tachibanalabs.accela.ui.settings

import com.tachibanalabs.accela.util.VolumeInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderNavigationTest {
    private val internal = VolumeInfo("/storage/emulated/0", "Internal storage", isPrimary = true)
    private val card = VolumeInfo("/storage/1A2B-3C4D", "SanDisk", isPrimary = false)
    private val volumes = listOf(internal, card)
    private val folders = setOf(internal.root, "${internal.root}/Games", card.root, "${card.root}/Games", "${card.root}/Games/ACCELA")
    private val exists: (String) -> Boolean = { it in folders }

    @Test
    fun `opens on the saved folder or as close as it can`() {
        fun start(path: String?) = FolderNavigation.start(path, volumes, exists)
        assertEquals(FolderPlace(card, "${card.root}/Games/ACCELA"), start("${card.root}/Games/ACCELA"))
        assertEquals(FolderPlace(card, "${card.root}/Games"), start("${card.root}/Games/New/Deep"))
        assertEquals(FolderPlace(internal, "${internal.root}/Games"), start("/sdcard/Games/ACCELA"))
        assertEquals(FolderPlace(internal, internal.root), start(null))
        assertEquals("its card is gone", FolderPlace(internal, internal.root), start("/storage/DEAD-BEEF/Games"))
    }

    @Test
    fun `up stops at the volume`() {
        var place = FolderPlace(card, "${card.root}/Games/ACCELA")
        val seen = buildList {
            while (!place.atRoot) {
                place = FolderNavigation.up(place)
                add(place.path)
            }
        }
        assertEquals(listOf("${card.root}/Games", card.root), seen)
        assertEquals(place, FolderNavigation.up(place))
    }

    @Test
    fun `the breadcrumb starts at the volume's name`() {
        val crumbs = FolderNavigation.crumbs(FolderPlace(card, "${card.root}/Games/ACCELA"))
        assertEquals(listOf("SanDisk", "Games", "ACCELA"), crumbs.map { it.label })
        assertEquals(listOf(card.root, "${card.root}/Games", "${card.root}/Games/ACCELA"), crumbs.map { it.path })
        assertEquals(1, FolderNavigation.crumbs(FolderPlace(internal, internal.root)).size)
    }

    @Test
    fun `changing volumes goes to its games when there are any`() {
        assertEquals("${card.root}/Games/ACCELA", FolderNavigation.open(card, exists).path)
        assertEquals(internal.root, FolderNavigation.open(internal, exists).path)
    }

    @Test
    fun `a card that leaves takes its folder with it`() {
        val place = FolderPlace(card, "${card.root}/Games")
        assertNull(FolderNavigation.follow(place, listOf(internal)))
        val fuller = card.copy(freeBytes = 5L)
        assertEquals(place.copy(volume = fuller), FolderNavigation.follow(place, listOf(internal, fuller)))
    }

    @Test
    fun `the list slides the way the user went`() {
        val root = FolderPlace(card, card.root)
        val deep = FolderPlace(card, "${card.root}/Games")
        val home = FolderPlace(internal, "${internal.root}/Games")
        assertTrue(FolderNavigation.forward(root, deep, volumes))
        assertFalse(FolderNavigation.forward(deep, root, volumes))
        assertTrue(FolderNavigation.forward(home, root, volumes))
        assertFalse(FolderNavigation.forward(deep, home, volumes))
    }
}
