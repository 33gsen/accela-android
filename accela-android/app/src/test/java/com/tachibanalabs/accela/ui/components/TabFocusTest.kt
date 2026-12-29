package com.tachibanalabs.accela.ui.components

import androidx.compose.ui.focus.FocusDirection
import com.tachibanalabs.accela.ui.components.TabFocus.Entry
import org.junit.Assert.assertEquals
import org.junit.Test

class TabFocusTest {
    private val byDirection = listOf(FocusDirection.Up, FocusDirection.Down, FocusDirection.Left, FocusDirection.Right)

    @Test
    fun `a search by direction lands in the tab on screen`() {
        for (d in byDirection) assertEquals("$d", Entry.REDIRECT, TabFocus.entry(d, frontHolds = false))
    }

    @Test
    fun `a search that ran out of elements in front doesn't go on behind it`() {
        for (d in byDirection) assertEquals("$d", Entry.REFUSE, TabFocus.entry(d, frontHolds = true))
    }

    @Test
    fun `a tap, a field and the Tab key go where they asked`() {
        for (d in listOf(FocusDirection.Enter, FocusDirection.Next, FocusDirection.Previous)) {
            for (holds in listOf(true, false)) assertEquals("$d", Entry.ALLOW, TabFocus.entry(d, holds))
        }
    }
}
