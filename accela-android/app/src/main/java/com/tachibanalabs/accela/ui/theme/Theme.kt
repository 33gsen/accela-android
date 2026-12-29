package com.tachibanalabs.accela.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.tachibanalabs.accela.ui.components.KeepAppAboveKeyboard
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/** Appearance modes (Ajustes → Aparência). */
enum class ThemeMode(val label: String, val storageValue: String) {
    /** ACCELA palette with the chosen accent preset. Default. */
    ACCELA("ACCELA", "accela"),

    /** Material You dynamic colours (Android 12+), keeping the #000 stage. */
    DYNAMIC("Material You", "dynamic"),

    /** Sonic Mode easter egg: Sega blue + amber HUD + Sonic HUD font. */
    SONIC("Sonic", "sonic"),
    ;

    companion object {
        fun fromStorage(value: String?): ThemeMode =
            entries.firstOrNull { it.storageValue == value || it.name.equals(value, ignoreCase = true) } ?: ACCELA
    }
}

/** Stock Material 3 Expressive type scale (Roboto) used by the Companion and other stock-M3E surfaces. */
private val Material3Typography: Typography = Typography()

/** Palette actually applied this frame; exposed for surfaces that need raw tones (glow, scanlines). */
data class AccelaThemeState(
    val mode: ThemeMode,
    val accent: AccentPreset,
    val pureBlack: Boolean,
    val scheme: ColorScheme,
    val extra: AccelaExtraColors,
)

/**
 * ACCELA theme: Material 3 Expressive with the ACCELA palette.
 *
 * `MaterialExpressiveTheme(motionScheme = MotionScheme.expressive())` gives every M3 component the
 * expressive springs/shape-morph; the app's custom choreography uses `AccelaMotion`.
 * Material You keeps the signature black stage when [pureBlack] is true.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AccelaTheme(
    mode: ThemeMode = ThemeMode.ACCELA,
    accent: AccentPreset = AccentPreset.ROSE_LAIN,
    pureBlack: Boolean = true,
    /** Companion/new M3E surfaces use the stock Material 3 Expressive type scale (Roboto); the
     *  legacy ACCELA screens keep the brand display face. */
    brandTypography: Boolean = true,
    /** Settings → Haptics (default on). Presentation windows pass the mirrored app setting. */
    hapticsEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val dynamicAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    // Lain (ACCELA rose) is the default palette; Material You (wallpaper) is an opt-in choice.
    // Sonic is retired (kept in the enum only for stored-data compatibility).
    val useDynamic = mode == ThemeMode.DYNAMIC && dynamicAvailable
    val sonic = false

    val scheme: ColorScheme = remember(mode, accent, pureBlack, dynamicAvailable) {
        when {
            useDynamic -> dynamicDarkColorScheme(context).withPureBlack(pureBlack)
            else -> AccelaDarkColors.withAccent(accent).withPureBlack(pureBlack)
        }
    }
    val extra = remember(scheme, sonic, useDynamic) { extraColorsFor(scheme, sonic, useDynamic) }
    val typography = if (brandTypography) AccelaTypography else Material3Typography
    val motionScheme = remember { MotionScheme.expressive() }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = false
                    isAppearanceLightNavigationBars = false
                }
                @Suppress("DEPRECATION")
                window.statusBarColor = android.graphics.Color.TRANSPARENT
                @Suppress("DEPRECATION")
                window.navigationBarColor = android.graphics.Color.TRANSPARENT
            }
        }
    }

    MaterialExpressiveTheme(
        colorScheme = scheme,
        motionScheme = motionScheme,
        typography = typography,
        shapes = AccelaShapes,
    ) {
        val reduced = remember(context) { isReducedMotion(context) }
        CompositionLocalProvider(LocalAccelaColors provides extra, LocalReducedMotion provides reduced) {
            ProvideAccelaHaptics(enabled = hapticsEnabled) {
                KeepAppAboveKeyboard(content)
            }
        }
    }
}

/** Convenience accessor inside composables. */
object Accela {
    val extra: AccelaExtraColors
        @Composable get() = LocalAccelaColors.current
}
