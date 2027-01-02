package com.tachibanalabs.accela.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

// =============================================================================================
// Shell ↔ page contract for the swipeable top-level tabs.
//
// All four tab pages stay composed inside the pager (state preserved across swipes), so each page
// needs to know whether it is the *active* one (back handlers, Companion focus, swipe locks) and
// how much room the floating dock takes at the bottom (content scrolls *behind* the frosted dock).
// =============================================================================================

/** `true` for the tab page currently shown (settled) with no secondary route on top. */
val LocalTabActive = compositionLocalOf { true }

/**
 * True while any part of this page can be seen: the tab on screen, the ones sliding through a
 * swipe, a page showing behind a back gesture. The neighbour tab stays composed but out of sight;
 * GIFs, waves and slideshows stop there, because each of their frames would redraw the whole window.
 *
 * A [State], so that the first frame of a swipe only wakes whoever asks through [surfaceVisible] and
 * not the page that is about to slide in.
 */
val LocalSurfaceVisible = staticCompositionLocalOf<State<Boolean>> { mutableStateOf(true) }

@Composable
fun surfaceVisible(): Boolean = LocalSurfaceVisible.current.value

/** Padding that keeps the last item of a scroll container clear of the floating dock / rail. */
val LocalDockInsets = compositionLocalOf { PaddingValues(0.dp) }

/**
 * What the sides of the window take from a tab page. The shell doesn't pad the page itself, so a page's
 * backdrop reaches both edges: only the content steps aside.
 */
data class SideInsets(
    /** Rail (phone landscape) and punch-hole: for whatever is on screen together with the rail. */
    val rail: PaddingValues = PaddingValues(0.dp),
    /** Punch-hole alone: for a game page, which sends the rail away. */
    val cutout: PaddingValues = PaddingValues(0.dp),
)

val LocalSideInsets = compositionLocalOf { SideInsets() }

/** Keeps a tab's content clear of the rail. */
fun Modifier.besideRail(): Modifier = composed { padding(LocalSideInsets.current.rail) }

/**
 * Room under a page that moves with the dock. [bottom] is only read where the padding is measured, so
 * while the dock slides away (keyboard, detail) the pages are laid out again but not recomposed.
 */
@Stable
class LivePadding(private val base: PaddingValues? = null, private val extra: PaddingValues = PaddingValues(0.dp), private val bottom: () -> Dp = { 0.dp }) : PaddingValues {
    override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp =
        (base?.calculateLeftPadding(layoutDirection) ?: 0.dp) + extra.calculateLeftPadding(layoutDirection)
    override fun calculateTopPadding(): Dp = (base?.calculateTopPadding() ?: 0.dp) + extra.calculateTopPadding()
    override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp =
        (base?.calculateRightPadding(layoutDirection) ?: 0.dp) + extra.calculateRightPadding(layoutDirection)
    // A settling spring passes below zero for a frame, and negative padding throws.
    override fun calculateBottomPadding(): Dp =
        (base?.calculateBottomPadding() ?: 0.dp) + extra.calculateBottomPadding() + bottom().coerceAtLeast(0.dp)
}

/** Content padding of a scrolling page: [extra] plus whatever room the dock takes right now. */
@Composable
fun dockContentPadding(extra: PaddingValues): PaddingValues {
    val dock = LocalDockInsets.current
    return remember(dock, extra) { LivePadding(base = dock, extra = extra) }
}

/** Pads a non-scrolling page root so nothing important sits under the dock. */
fun Modifier.dockPadding(): Modifier = composed { padding(LocalDockInsets.current) }

/** Registry of reasons the top-level swipe must be locked (focus/detail open, gestures, etc.). */
@Stable
class TabSwipeLocks {
    /** What hid the dock takes a moment to leave: the dock waits for it. */
    var late by mutableStateOf(false)

    private val locks = mutableStateMapOf<Any, Boolean>()
    val count: Int get() = locks.size
    fun set(key: Any, locked: Boolean) {
        if (locked) locks[key] = true else locks.remove(key)
    }
}

val LocalTabSwipeLocks = staticCompositionLocalOf<TabSwipeLocks?> { null }

/**
 * Locks horizontal tab swiping while [locked] **and** this page is active — e.g. Search with a
 * game focus open, or Library with a detail sheet. Inactive pages never hold the lock.
 */
@Composable
fun LockTabSwipe(locked: Boolean) {
    val registry = LocalTabSwipeLocks.current ?: return
    val active = LocalTabActive.current
    val key = remember { Any() }
    DisposableEffect(registry, locked && active) {
        registry.set(key, locked && active)
        onDispose { registry.set(key, false) }
    }
}

/** "Tapped the already-selected tab" signal (scroll to top / reset), per route. */
@Stable
class TabReselectSignal {
    private val nonces = mutableStateMapOf<String, Int>()
    fun fire(route: String) {
        nonces[route] = (nonces[route] ?: 0) + 1
    }
    fun nonce(route: String): Int = nonces[route] ?: 0
}

val LocalTabReselect = staticCompositionLocalOf<TabReselectSignal?> { null }

/** Runs [onReselect] every time the dock's active tab [route] is tapped again. */
@Composable
fun OnTabReselect(route: String, onReselect: suspend () -> Unit) {
    val signal = LocalTabReselect.current ?: return
    val nonce = signal.nonce(route)
    val callback by rememberUpdatedState(onReselect)
    var seen by remember { mutableIntStateOf(nonce) }
    LaunchedEffect(nonce) {
        if (nonce != seen) {
            seen = nonce
            callback()
        }
    }
}

/** Reasons a page wants the floating dock out of the way (full-screen in-tab detail, etc.). */
val LocalDockHideRequests = staticCompositionLocalOf<TabSwipeLocks?> { null }

/**
 * Hides the dock while [hidden] **and** this page is active — e.g. a game detail grown out of a
 * card fills the tab, so the dock slides away and comes back when the detail shrinks home.
 */
@Composable
fun HideDock(hidden: Boolean) {
    val registry = LocalDockHideRequests.current ?: return
    val active = LocalTabActive.current
    val key = remember { Any() }
    DisposableEffect(registry, hidden && active) {
        registry.set(key, hidden && active)
        onDispose { registry.set(key, false) }
    }
}
