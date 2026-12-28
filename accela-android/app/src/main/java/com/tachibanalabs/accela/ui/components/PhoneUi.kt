package com.tachibanalabs.accela.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * `true` when ACCELA runs on an ordinary single-display device (phone/tablet without a secondary
 * Presentation display). Provided once by `AccelaApp`.
 *
 * Every phone-only layout/chrome change is gated on this flag so the dual-screen (AYN Thor) path —
 * where it is `false` — keeps rendering exactly as before. Default `false` = legacy/Thor behaviour.
 */
val LocalSingleScreen = staticCompositionLocalOf { false }

/** Convenience accessor: `isSingleScreen()` inside composables. */
@Composable
@ReadOnlyComposable
fun isSingleScreen(): Boolean = LocalSingleScreen.current

/**
 * Top safe area for edge-to-edge, immersive screens.
 *
 * ACCELA hides the system bars, so `statusBars` insets are 0 and content would slide under a
 * phone's punch-hole/notch. On single-screen devices this pads by `statusBars ∪ displayCutout`
 * (top only); on the dual-screen path it is exactly the old `statusBarsPadding()`.
 */
fun Modifier.accelaTopInset(): Modifier = composed {
    if (LocalSingleScreen.current) {
        windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top))
    } else {
        statusBarsPadding()
    }
}

/**
 * Large phone page title (M3E "large title" rhythm): optional eyebrow, a headline and an optional
 * supporting line, with trailing actions aligned to the headline. Sentence case, no pixel chrome.
 */
@Composable
fun PhonePageTitle(
    title: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    val c = MaterialTheme.colorScheme
    Row(
        modifier = modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontSize = 30.sp,
                    lineHeight = 36.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                ),
                color = c.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!supporting.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = supporting,
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (actions != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                content = actions,
            )
        }
    }
}

/**
 * A column that is vertically centred when its content is shorter than the viewport and scrolls
 * when it is taller — so tall phones (≈ 915 dp) don't leave content stranded at the top, and short
 * ones (≈ 640 dp, or landscape) never clip actions.
 */
@Composable
fun ScrollCenteredColumn(
    modifier: Modifier = Modifier,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    androidx.compose.foundation.layout.BoxWithConstraints(modifier = modifier) {
        val minHeight = if (constraints.hasBoundedHeight) maxHeight else 0.dp
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = minHeight),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = horizontalAlignment,
            content = content,
        )
    }
}
