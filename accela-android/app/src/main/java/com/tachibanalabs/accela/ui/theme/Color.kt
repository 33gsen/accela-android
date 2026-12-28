package com.tachibanalabs.accela.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * ACCELA palette — tokens from design/DESIGN_SPEC.md §2.
 *
 * Brand: absolute black stage, rose #C06C84 as "phosphor", the logo's teal as tertiary echo,
 * warm wine surfaces (never blue-grey template greys).
 */
val AccelaRose = Color(0xFFC06C84)
val AccelaRoseBright = Color(0xFFE6829E)
val AccelaRoseSoft = Color(0xFFF2B8C6)
val AccelaRoseDim = Color(0xFF9B566B)
val AccelaWine = Color(0xFF4A2532)
val AccelaWineDeep = Color(0xFF2A121B)
val AccelaWiredTeal = Color(0xFF2196A3)
val AccelaWiredTealSoft = Color(0xFF6FD3DD)
val AccelaWiredNavy = Color(0xFF17296C)
val AccelaInk = Color(0xFF1D0A10)
val AccelaPaper = Color(0xFFF5E9ED)

/** Semantic extra colours that live outside the M3 ColorScheme. */
@Immutable
data class AccelaExtraColors(
    val success: Color = Color(0xFF8FD9A8),
    val onSuccess: Color = Color(0xFF0B2A15),
    val successContainer: Color = Color(0xFF123D22),
    val onSuccessContainer: Color = Color(0xFFB8F5C6),
    val warning: Color = Color(0xFFF5BD48),
    val onWarning: Color = Color(0xFF3A2800),
    val warningContainer: Color = Color(0xFF5F4100),
    val onWarningContainer: Color = Color(0xFFFFDEA8),
    val info: Color = Color(0xFF6FD3DD),
    /** Radial glow behind the hero / stage. */
    val glowRose: Color = AccelaRose,
    val glowWine: Color = AccelaWine,
    /** 1 dp window / panel hairline (primary @ 45%). */
    val frameHairline: Color = AccelaRose.copy(alpha = 0.45f),
    /** Focused window hairline / top dock rule (primary @ 85%). */
    val frameHairlineStrong: Color = AccelaRose.copy(alpha = 0.82f),
    val consoleText: Color = Color(0xFFE6A9B8),
    val consoleMeta: Color = Color(0xFF9A8087),
    val consoleInfo: Color = Color(0xFFC9B0B7),
    val consoleOk: Color = Color(0xFF8FD9A8),
    val consoleWarn: Color = Color(0xFFF5BD48),
    val consoleErr: Color = Color(0xFFFFB4AB),
    val dimText: Color = Color(0xFF93848A),
    val scanline: Color = Color(0xFF000000).copy(alpha = 0.14f),
    val ditherInk: Color = Color(0xFFC06C84).copy(alpha = 0.20f),
    val hairline: Color = Color(0xFF3A2C31),
    val hairlineSoft: Color = Color(0xFF2A2024),
    /** Highlight text on black (rose-soft family). */
    val accentText: Color = Color(0xFFE6829E),
)

val AccelaDarkExtra = AccelaExtraColors()

val SonicExtra = AccelaExtraColors(
    success = Color(0xFF9EE6A8),
    onSuccess = Color(0xFF00331A),
    successContainer = Color(0xFF0B4A26),
    onSuccessContainer = Color(0xFFC6F7C9),
    warning = Color(0xFFFFCC00),
    onWarning = Color(0xFF2A1F00),
    warningContainer = Color(0xFF5F4100),
    onWarningContainer = Color(0xFFFFE9A8),
    info = Color(0xFF9FD3E8),
    glowRose = Color(0xFFFFCC00),
    glowWine = Color(0xFF16327A),
    frameHairline = Color(0xFFFFCC00).copy(alpha = 0.50f),
    frameHairlineStrong = Color(0xFFFFCC00).copy(alpha = 0.90f),
    consoleText = Color(0xFFFFF7D6),
    consoleMeta = Color(0xFFA9BCEB),
    consoleInfo = Color(0xFFE8E0B8),
    consoleOk = Color(0xFF9EE6A8),
    consoleWarn = Color(0xFFFFCC00),
    consoleErr = Color(0xFFFFB4AB),
    dimText = Color(0xFFB6C4EE),
    scanline = Color(0xFF001A55).copy(alpha = 0.22f),
    ditherInk = Color(0xFFFFCC00).copy(alpha = 0.18f),
    hairline = Color(0xFF2C4AA0),
    hairlineSoft = Color(0xFF16327A),
    accentText = Color(0xFFFFE066),
)

/** The canonical ACCELA dark scheme (rose #C06C84). */
val AccelaDarkColors = darkColorScheme(
    primary = AccelaRose,
    onPrimary = AccelaInk,
    primaryContainer = AccelaWine,
    onPrimaryContainer = Color(0xFFFFD9E2),
    primaryFixed = Color(0xFFFFD9E2),
    primaryFixedDim = Color(0xFFE9A2B4),
    onPrimaryFixed = Color(0xFF2E0F19),
    onPrimaryFixedVariant = Color(0xFF6B3446),
    secondary = Color(0xFFD8B4BF),
    onSecondary = Color(0xFF3B2430),
    secondaryContainer = Color(0xFF3A2530),
    onSecondaryContainer = Color(0xFFF2D7DF),
    secondaryFixed = Color(0xFFF2D7DF),
    secondaryFixedDim = Color(0xFFD8B4BF),
    onSecondaryFixed = Color(0xFF2A1720),
    onSecondaryFixedVariant = Color(0xFF533843),
    tertiary = Color(0xFF6FD3DD),
    onTertiary = Color(0xFF00363C),
    tertiaryContainer = Color(0xFF0E3B42),
    onTertiaryContainer = Color(0xFFB8F1F7),
    tertiaryFixed = Color(0xFFB8F1F7),
    tertiaryFixedDim = Color(0xFF6FD3DD),
    onTertiaryFixed = Color(0xFF00363C),
    onTertiaryFixedVariant = Color(0xFF0A4F58),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF000000),
    onBackground = AccelaPaper,
    surface = Color(0xFF000000),
    onSurface = AccelaPaper,
    surfaceVariant = Color(0xFF2A2024),
    onSurfaceVariant = Color(0xFFCBB3BA),
    outline = Color(0xFF8C7279),
    outlineVariant = Color(0xFF3A2C31),
    scrim = Color(0xFF000000),
    inverseSurface = Color(0xFFF5E9ED),
    inverseOnSurface = Color(0xFF231A1D),
    inversePrimary = Color(0xFF8F4058),
    surfaceTint = AccelaRose,
    surfaceBright = Color(0xFF33272C),
    surfaceDim = Color(0xFF0A0709),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF0E0A0C),
    surfaceContainer = Color(0xFF141013),
    surfaceContainerHigh = Color(0xFF1D171A),
    surfaceContainerHighest = Color(0xFF282024),
)

/** Sonic Mode palette (easter egg): Sega blue + amber HUD. */
val SonicDarkColors = darkColorScheme(
    primary = Color(0xFFFFCC00),
    onPrimary = Color(0xFF2A1F00),
    primaryContainer = Color(0xFF5F4100),
    onPrimaryContainer = Color(0xFFFFE9A8),
    primaryFixed = Color(0xFFFFE9A8),
    primaryFixedDim = Color(0xFFFFCC00),
    onPrimaryFixed = Color(0xFF2A1F00),
    onPrimaryFixedVariant = Color(0xFF6B5000),
    secondary = Color(0xFF9FD3E8),
    onSecondary = Color(0xFF0A3446),
    secondaryContainer = Color(0xFF16327A),
    onSecondaryContainer = Color(0xFFD6E9FF),
    tertiary = Color(0xFFFFE066),
    onTertiary = Color(0xFF3A2A00),
    tertiaryContainer = Color(0xFF5A4300),
    onTertiaryContainer = Color(0xFFFFF0B8),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF002C83),
    onBackground = Color(0xFFFFF7D6),
    surface = Color(0xFF002C83),
    onSurface = Color(0xFFFFF7D6),
    surfaceVariant = Color(0xFF16327A),
    onSurfaceVariant = Color(0xFFC9D8FF),
    outline = Color(0xFF8FA8E8),
    outlineVariant = Color(0xFF2C4AA0),
    scrim = Color(0xFF000000),
    inverseSurface = Color(0xFFFFF7D6),
    inverseOnSurface = Color(0xFF1A2A55),
    inversePrimary = Color(0xFF7A5A00),
    surfaceTint = Color(0xFFFFCC00),
    surfaceBright = Color(0xFF24449A),
    surfaceDim = Color(0xFF001B52),
    surfaceContainerLowest = Color(0xFF001B52),
    surfaceContainerLow = Color(0xFF0B1F56),
    surfaceContainer = Color(0xFF10265F),
    surfaceContainerHigh = Color(0xFF16327A),
    surfaceContainerHighest = Color(0xFF1D3C8C),
)

/** Accent presets available in ACCELA mode (spec §2.3). */
enum class AccentPreset(
    val label: String,
    val hex: String,
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val bright: Color,
) {
    ROSE_LAIN(
        label = "Rosa Lain",
        hex = "#C06C84",
        primary = Color(0xFFC06C84),
        onPrimary = Color(0xFF1D0A10),
        primaryContainer = Color(0xFF4A2532),
        onPrimaryContainer = Color(0xFFFFD9E2),
        bright = Color(0xFFE6829E),
    ),
    CIANO_WIRED(
        label = "Ciano Wired",
        hex = "#2AA7B5",
        primary = Color(0xFF2AA7B5),
        onPrimary = Color(0xFF00252A),
        primaryContainer = Color(0xFF0E3B42),
        onPrimaryContainer = Color(0xFFB8F1F7),
        bright = Color(0xFF6FD3DD),
    ),
    AMBER_SONIC(
        label = "Âmbar Sonic",
        hex = "#FFCC00",
        primary = Color(0xFFFFCC00),
        onPrimary = Color(0xFF2A1F00),
        primaryContainer = Color(0xFF5F4100),
        onPrimaryContainer = Color(0xFFFFE9A8),
        bright = Color(0xFFFFE066),
    ),
}

/** Applies a non-default accent preset on top of an ACCELA-family dark scheme. */
fun androidx.compose.material3.ColorScheme.withAccent(preset: AccentPreset): androidx.compose.material3.ColorScheme {
    if (preset == AccentPreset.ROSE_LAIN) return this
    return when (preset) {
        AccentPreset.ROSE_LAIN -> this
        AccentPreset.CIANO_WIRED -> copy(
            primary = Color(0xFF2AA7B5),
            onPrimary = Color(0xFF00252A),
            primaryContainer = Color(0xFF0E3B42),
            onPrimaryContainer = Color(0xFFB8F1F7),
            primaryFixed = Color(0xFFB8F1F7),
            primaryFixedDim = Color(0xFF6FD3DD),
            onPrimaryFixed = Color(0xFF00252A),
            onPrimaryFixedVariant = Color(0xFF0A4F58),
            secondary = Color(0xFFB6D6DA),
            onSecondary = Color(0xFF12343A),
            secondaryContainer = Color(0xFF1E4349),
            onSecondaryContainer = Color(0xFFD0EEF2),
            tertiary = Color(0xFFEBB6C3),
            onTertiary = Color(0xFF46222D),
            tertiaryContainer = Color(0xFF5B2F3C),
            onTertiaryContainer = Color(0xFFFFD9E2),
            inversePrimary = Color(0xFF6FD3DD),
            surfaceTint = Color(0xFF2AA7B5),
        )
        AccentPreset.AMBER_SONIC -> copy(
            primary = Color(0xFFFFCC00),
            onPrimary = Color(0xFF2A1F00),
            primaryContainer = Color(0xFF5F4100),
            onPrimaryContainer = Color(0xFFFFE9A8),
            primaryFixed = Color(0xFFFFE9A8),
            primaryFixedDim = Color(0xFFFFCC00),
            onPrimaryFixed = Color(0xFF2A1F00),
            onPrimaryFixedVariant = Color(0xFF6B5000),
            secondary = Color(0xFFE3C56B),
            onSecondary = Color(0xFF3A2E00),
            secondaryContainer = Color(0xFF4A3B00),
            onSecondaryContainer = Color(0xFFFFE9A8),
            tertiary = Color(0xFF9FD3E8),
            onTertiary = Color(0xFF0A3446),
            tertiaryContainer = Color(0xFF16327A),
            onTertiaryContainer = Color(0xFFD6E9FF),
            inversePrimary = Color(0xFFFFE066),
            surfaceTint = Color(0xFFFFCC00),
        )
    }
}

/** Forces the signature pure-black stage on any scheme (ACCELA or Material You). */
fun androidx.compose.material3.ColorScheme.withPureBlack(pureBlack: Boolean): androidx.compose.material3.ColorScheme {
    if (!pureBlack) return this
    return copy(
        background = Color(0xFF000000),
        surface = Color(0xFF000000),
        surfaceDim = Color(0xFF0A0709),
        surfaceContainerLowest = Color(0xFF000000),
        onBackground = if (this == SonicDarkColors) Color(0xFFFFF7D6) else AccelaPaper,
        onSurface = if (this == SonicDarkColors) Color(0xFFFFF7D6) else AccelaPaper,
    )
}

/** Extra palette derived from the active colour scheme (so presets/dynamic recolor panels too). */
fun extraColorsFor(
    scheme: androidx.compose.material3.ColorScheme,
    sonic: Boolean,
    dynamic: Boolean,
): AccelaExtraColors {
    if (sonic) return SonicExtra
    val base = AccelaDarkExtra
    if (!dynamic) {
        return base.copy(
            glowRose = scheme.primary,
            frameHairline = scheme.primary.copy(alpha = 0.45f),
            frameHairlineStrong = scheme.primary.copy(alpha = 0.82f),
            ditherInk = scheme.primary.copy(alpha = 0.20f),
            accentText = scheme.primaryFixedDim,
            hairline = scheme.outlineVariant,
            hairlineSoft = scheme.surfaceVariant,
        )
    }
    return base.copy(
        glowRose = scheme.primary,
        frameHairline = scheme.primary.copy(alpha = 0.42f),
        frameHairlineStrong = scheme.primary.copy(alpha = 0.80f),
        ditherInk = scheme.primary.copy(alpha = 0.18f),
        accentText = scheme.primary,
        hairline = scheme.outlineVariant,
        hairlineSoft = scheme.surfaceVariant,
        consoleText = Color(0xFFEBD3DC),
        consoleMeta = Color(0xFF9E8C93),
        consoleInfo = Color(0xFFD2BEC6),
    )
}

val LocalAccelaColors = staticCompositionLocalOf { AccelaDarkExtra }
