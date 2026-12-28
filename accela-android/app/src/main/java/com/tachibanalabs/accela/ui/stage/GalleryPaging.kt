package com.tachibanalabs.accela.ui.stage

/**
 * Pure paging maths for the photo gallery / lightbox (no Compose, unit-tested).
 *
 * The lightbox wraps around like its arrows: it runs a [androidx.compose.foundation.pager.HorizontalPager]
 * over a large *virtual* page range (`count * LOOP_CYCLES`) that starts in the middle, so a finger
 * swipe past the last photo lands on the first one (and vice-versa) with the same smooth motion.
 */
internal object GalleryPaging {
    /** Virtual cycles of the photo list; large enough that nobody swipes to either end. */
    const val LOOP_CYCLES = 2000

    /** Scale above which the image counts as zoomed (drag pans the image instead of paging). */
    const val ZOOM_EPSILON = 1.01f

    /** Normalises any (possibly negative) index into `0 until count`. */
    fun wrap(index: Int, count: Int): Int = if (count <= 0) 0 else ((index % count) + count) % count

    /** Number of pages the pager exposes: a looping range when there is more than one photo. */
    fun virtualPageCount(count: Int): Int = when {
        count <= 0 -> 0
        count == 1 -> 1
        else -> count * LOOP_CYCLES
    }

    /** First virtual page for [initial], in the middle of the range so both directions loop. */
    fun startPage(initial: Int, count: Int): Int =
        if (count <= 1) 0 else (LOOP_CYCLES / 2) * count + wrap(initial, count)

    /** Nearest virtual page to [currentPage] that shows photo [target] (dot taps take the short way). */
    fun pageForIndex(currentPage: Int, target: Int, count: Int): Int {
        if (count <= 1) return 0
        var delta = wrap(target, count) - wrap(currentPage, count)
        if (delta > count / 2) delta -= count
        if (delta < -(count / 2)) delta += count
        return currentPage + delta
    }

    /** True when a one-finger horizontal drag should page (image not zoomed). */
    fun swipePages(scale: Float): Boolean = scale <= ZOOM_EPSILON
}

/**
 * Keeps the last good value of something loaded per photo (the cover-extracted palette) while the
 * next photo's value is still loading or failed — so switching photos never flashes back to the
 * default theme colour. A failed load only drops the held value when the *owner* (game) changed.
 *
 * Returns the value to show and the owner key it belongs to.
 */
internal fun <T : Any> holdLastValue(held: T?, heldOwner: String?, loaded: T?, owner: String?): Pair<T?, String?> = when {
    loaded != null -> loaded to owner
    heldOwner == owner -> held to heldOwner
    else -> null to owner
}
