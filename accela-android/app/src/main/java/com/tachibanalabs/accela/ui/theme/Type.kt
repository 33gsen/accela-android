package com.tachibanalabs.accela.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.tachibanalabs.accela.R

/**
 * ACCELA typography — Material 3 Expressive type scale on the system sans (Roboto Flex on modern
 * Android), with emphasized weights and tight display tracking for the editorial ACCELA voice.
 *
 * The pixel display face (Trixie) is retired from all UI chrome. JetBrains Mono ([AccelaMono]) is
 * kept **only** for authentic technical data (console log lines, paths, sizes, AppIDs) inside
 * M3E containers.
 */
val AccelaMono: FontFamily = FontFamily(
    Font(R.font.jetbrainsmono_regular, FontWeight.Normal),
    Font(R.font.jetbrainsmono_medium, FontWeight.Medium),
    Font(R.font.jetbrainsmono_bold, FontWeight.Bold),
)
val AccelaBody: FontFamily = FontFamily.SansSerif

private val displayStyle = TextStyle(
    fontFamily = AccelaBody,
    fontWeight = FontWeight.Bold,
    letterSpacing = (-0.8).sp,
)
/** M3E type scale tuned for the Thor (468 dp wide) and phones. */
val AccelaTypography: Typography = Typography(
    displayLarge = displayStyle.copy(fontSize = 57.sp, lineHeight = 62.sp, letterSpacing = (-1.2).sp),
    displayMedium = displayStyle.copy(fontSize = 45.sp, lineHeight = 50.sp, letterSpacing = (-1.0).sp),
    displaySmall = displayStyle.copy(fontSize = 36.sp, lineHeight = 42.sp, letterSpacing = (-0.6).sp),
    headlineLarge = TextStyle(
        fontFamily = AccelaBody,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.4).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = AccelaBody,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.2).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = AccelaBody,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.1).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = AccelaBody,
        fontWeight = FontWeight.SemiBold,
        fontSize = 21.sp,
        lineHeight = 27.sp,
        letterSpacing = 0.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = AccelaBody,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 23.sp,
        letterSpacing = 0.1.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = AccelaBody,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = AccelaBody,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.15.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = AccelaBody,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.2.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = AccelaBody,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.3.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = AccelaBody,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = AccelaBody,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = AccelaBody,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp,
    ),
)

// ---------------------------------------------------------------------------------------------
// ACCELA custom text styles (extensions on Typography so callers write
// `MaterialTheme.typography.pixelOverline`). Import the property if needed.
// ---------------------------------------------------------------------------------------------

/** Small accent label inside cards/sheets (sans, label role). */
val Typography.eyebrow: TextStyle
    get() = TextStyle(
        fontFamily = AccelaBody,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.2.sp,
    )

/** Compact caption label (cards, tiles). */
val Typography.eyebrowSmall: TextStyle
    get() = TextStyle(
        fontFamily = AccelaBody,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.3.sp,
    )

/** State headline (`Processing`, `Ready`) — M3E emphasized headline. */
val Typography.stateTitle: TextStyle
    get() = TextStyle(
        fontFamily = AccelaBody,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.4).sp,
    )

/** Big editorial title. */
val Typography.heroTitle: TextStyle
    get() = TextStyle(
        fontFamily = AccelaBody,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 44.sp,
        lineHeight = 50.sp,
        letterSpacing = (-1.0).sp,
    )

/** `42%` on Home — M3E display numerals (tabular). */
val Typography.numericDisplay: TextStyle
    get() = TextStyle(
        fontFamily = AccelaBody,
        fontWeight = FontWeight.Black,
        fontSize = 48.sp,
        lineHeight = 52.sp,
        letterSpacing = (-1.5).sp,
        fontFeatureSettings = "tnum",
    )

/** Log console body — JetBrains Mono 12 sp / 18 sp, tabular numbers. */
val Typography.console: TextStyle
    get() = TextStyle(
        fontFamily = AccelaMono,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = "tnum",
    )

/** Metadata (`AppID 1002300 · 1,4 MB`, paths, versions) — JetBrains Mono 12 sp. */
val Typography.monoMeta: TextStyle
    get() = TextStyle(
        fontFamily = AccelaMono,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        letterSpacing = 0.1.sp,
        fontFeatureSettings = "tnum",
    )

/** Small mono captions, timestamps, footer — JetBrains Mono 11 sp. */
val Typography.monoSmall: TextStyle
    get() = TextStyle(
        fontFamily = AccelaMono,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp,
        fontFeatureSettings = "tnum",
    )

/** Emphasis variant for values like speed or counters — JetBrains Mono 14 sp medium. */
val Typography.monoValue: TextStyle
    get() = TextStyle(
        fontFamily = AccelaMono,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = "tnum",
    )
