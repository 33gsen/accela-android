package com.tachibanalabs.accela.ui.theme

/**
 * Semantic tone used by dots, badges and status rails (DESIGN_SPEC §2.4).
 * Kept in `ui.theme` so both the shared components and `ui.state` can reference it.
 */
enum class StatusTone {
    NEUTRAL,
    ROSE,
    SUCCESS,
    WARNING,
    ERROR,
    TEAL,
    ;

    fun color(scheme: androidx.compose.material3.ColorScheme, extra: AccelaExtraColors): androidx.compose.ui.graphics.Color =
        when (this) {
            NEUTRAL -> scheme.onSurfaceVariant
            ROSE -> scheme.primary
            SUCCESS -> extra.success
            WARNING -> extra.warning
            ERROR -> scheme.error
            TEAL -> scheme.tertiary
        }

    fun container(scheme: androidx.compose.material3.ColorScheme, extra: AccelaExtraColors): androidx.compose.ui.graphics.Color =
        when (this) {
            NEUTRAL -> scheme.surfaceContainerHigh
            ROSE -> scheme.primaryContainer
            SUCCESS -> extra.successContainer
            WARNING -> extra.warningContainer
            ERROR -> scheme.errorContainer
            TEAL -> scheme.tertiaryContainer
        }

    fun onContainer(scheme: androidx.compose.material3.ColorScheme, extra: AccelaExtraColors): androidx.compose.ui.graphics.Color =
        when (this) {
            NEUTRAL -> scheme.onSurfaceVariant
            ROSE -> scheme.onPrimaryContainer
            SUCCESS -> extra.onSuccessContainer
            WARNING -> extra.onWarningContainer
            ERROR -> scheme.onErrorContainer
            TEAL -> scheme.onTertiaryContainer
        }
}
