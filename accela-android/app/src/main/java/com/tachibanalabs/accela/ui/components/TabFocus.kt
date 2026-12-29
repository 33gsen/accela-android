package com.tachibanalabs.accela.ui.components

import androidx.compose.foundation.focusGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager

/**
 * Keeps the focus of a keyboard or a controller in what is on screen.
 *
 * The tabs out of sight stay composed, and to a focus search they are as good as the visible one. The
 * first key after a touch (Enter, Home, End) makes Android hand the focus to the closest element it
 * finds; when that was in the next tab, the pager scrolled there to show it.
 *
 * Refusing isn't enough: a search by direction stops at its best candidate, so the focus would go
 * nowhere. [tabs] sends it to the front instead, and [page] refuses what still gets through (Tab,
 * which then simply tries the next element).
 */
class TabFocus(count: Int) {
    /** One of the places the focus can live in. Only one of them is in front at a time. */
    class Place internal constructor() {
        internal val door = FocusRequester()
        internal var holds = false
    }

    val pages = List(count) { Place() }

    /** The screen pushed over the tabs. */
    val pushed = Place()

    /** ACCELA's own full-screen moment, over everything else. */
    val moment = Place()

    /** On the pager. [front] is the place on screen: a tab, or what covers the tabs. */
    fun tabs(front: () -> Place): Modifier = Modifier
        .focusProperties {
            onEnter = {
                val place = front()
                when (entry(requestedFocusDirection, place.holds)) {
                    Entry.ALLOW -> Unit
                    Entry.REFUSE -> cancelFocusChange()
                    // Nothing there can take it (a page of plain text): the focus stays where it is.
                    Entry.REDIRECT -> if (!place.door.requestFocus(requestedFocusDirection)) cancelFocusChange()
                }
            }
        }
        .focusGroup()

    /** On each tab. */
    fun page(place: Place, onScreen: () -> Boolean): Modifier = Modifier
        .focusProperties { onEnter = { if (!onScreen()) cancelFocusChange() } }
        .then(front(place))

    /** On whatever covers the tabs. */
    fun front(place: Place): Modifier = Modifier
        .onFocusChanged { place.holds = it.hasFocus }
        .focusRequester(place.door)
        .focusGroup()

    /**
     * On each button of the dock. It floats over the page, so to a search by direction nothing in the page
     * is "above" it and the focus would never get out: it is told where to go. [rail] is the dock at the side.
     */
    fun dock(rail: Boolean, front: () -> Place): Modifier = Modifier.focusProperties {
        if (rail) right = front().door else up = front().door
    }

    enum class Entry { ALLOW, REDIRECT, REFUSE }

    companion object {
        /**
         * What to do with a focus coming into the tabs. Only a search by direction is steered: a tap, or
         * a field asking for the focus, knows where it goes. When the front already [frontHolds] it, the
         * search ran out of elements there and was about to continue behind it.
         */
        fun entry(direction: FocusDirection, frontHolds: Boolean): Entry = when (direction) {
            FocusDirection.Up, FocusDirection.Down, FocusDirection.Left, FocusDirection.Right -> if (frontHolds) Entry.REFUSE else Entry.REDIRECT
            else -> Entry.ALLOW
        }
    }
}

/** Lets go of the focus when this page stops being the [active] one: Enter must not press what is gone. */
@Composable
fun releaseFocusWhenLeft(active: Boolean): Modifier {
    val manager = LocalFocusManager.current
    var held by remember { mutableStateOf(false) }
    LaunchedEffect(active) { if (!active && held) manager.clearFocus() }
    return Modifier.onFocusChanged { held = it.hasFocus }
}
