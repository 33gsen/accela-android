package com.tachibanalabs.accela.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * ACCELA shape tokens (DESIGN_SPEC §4.1): generous M3E radii, but with contrast —
 * window frames 28–36 dp, inner items 16–20 dp, state/pills 50%.
 */
val AccelaShapes: Shapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(24.dp),
    large = RoundedCornerShape(32.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

/** Window / panel frame (hero, console, stage, cards de jogo). */
val WindowShape: RoundedCornerShape = RoundedCornerShape(28.dp)

/** Bottom sheets: 32 dp on top, square at the bottom edge. */
val SheetShape: RoundedCornerShape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)

/** Buttons, chips, progress pills, badges. */
val PillShape: RoundedCornerShape = RoundedCornerShape(50)

/** Game / result / settings cards. */
val GameCardShape: RoundedCornerShape = RoundedCornerShape(24.dp)

/** Depot / rail / compact cards. */
val DepotItemShape: RoundedCornerShape = RoundedCornerShape(20.dp)

/** Text fields, console, list items. */
val FieldShape: RoundedCornerShape = RoundedCornerShape(24.dp)

/** Small inner tiles (cover, header thumbnails, icon wells). */
val ThumbShape: RoundedCornerShape = RoundedCornerShape(16.dp)

/** Dock top corners ("a janela sobe do rodapé"). */
val DockShape: RoundedCornerShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

/** Dialog container. */
val DialogShape: RoundedCornerShape = RoundedCornerShape(28.dp)
