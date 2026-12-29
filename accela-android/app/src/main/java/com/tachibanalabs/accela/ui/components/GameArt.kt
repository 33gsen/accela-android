package com.tachibanalabs.accela.ui.components

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.Modifier

/**
 * Proportions of the game art. Covers in cards and pages are Steam's header (460 × 215), which has the
 * game's title drawn into it: any other box crops letters off. Screenshots and the hero gallery are 16:9.
 */
object GameArt {
    const val HEADER_RATIO = 460f / 215f
}

/** A cover as wide as it is given and exactly as tall as Steam's header needs. */
fun Modifier.coverRatio(): Modifier = aspectRatio(GameArt.HEADER_RATIO)
