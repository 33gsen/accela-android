package com.tachibanalabs.accela.ui.components

import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.Key
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TypingFieldTest {
    @Test
    fun `passing by with a controller stops before the text, asking for it doesn't`() {
        for (d in listOf(FocusDirection.Up, FocusDirection.Down, FocusDirection.Left, FocusDirection.Right)) assertTrue("$d", FieldEntry.stops(d))
        for (d in listOf(FocusDirection.Enter, FocusDirection.Next, FocusDirection.Previous)) assertFalse("$d", FieldEntry.stops(d))
    }

    @Test
    fun `only a confirmation starts the typing`() {
        for (k in listOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.ButtonA)) assertTrue("$k", FieldEntry.confirms(k))
        for (k in listOf(Key.DirectionDown, Key.Back, Key.Tab, Key.ButtonB)) assertFalse("$k", FieldEntry.confirms(k))
    }
}
