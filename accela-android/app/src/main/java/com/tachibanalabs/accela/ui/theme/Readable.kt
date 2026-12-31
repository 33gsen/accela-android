package com.tachibanalabs.accela.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/** For text and icons in a cover's colour: a dark one is lifted until it can be read, keeping its hue. */
fun Color.readable(): Color {
    var color = this
    repeat(8) { if (color.luminance() < 0.27f) color = lerp(color, Color.White, 0.18f) }
    return color
}
