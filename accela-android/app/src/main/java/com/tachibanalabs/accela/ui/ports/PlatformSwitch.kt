package com.tachibanalabs.accela.ui.ports

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tachibanalabs.accela.ui.components.AccelaSegmented

/** The robot on the cover of a game that has, or is, an Android version. */
@Composable
internal fun AndroidMark(description: String, modifier: Modifier = Modifier) {
    Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.62f), modifier = modifier) {
        Icon(Icons.Rounded.Android, contentDescription = description, tint = Color.White, modifier = Modifier.padding(5.dp).size(15.dp))
    }
}

/** `PC | Android`: which kind of game Search shows, and which one a game's page downloads. */
@Composable
internal fun PlatformSwitch(
    android: Boolean,
    onChange: (android: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 44.dp,
    accent: Color = MaterialTheme.colorScheme.primary,
    onAccent: Color = MaterialTheme.colorScheme.onPrimary,
    /** Beside other buttons, with no width to spare: the longer name takes more of it. */
    tight: Boolean = false,
) {
    AccelaSegmented(
        options = listOf(false, true),
        selected = android,
        onSelect = onChange,
        label = { if (it) "Android" else "PC" },
        icon = { if (it) Icons.Rounded.Android else Icons.Rounded.Computer },
        modifier = modifier.widthIn(min = 200.dp),
        height = height,
        accent = accent,
        onAccent = onAccent,
        share = { if (tight && it) 1.27f else 1f },
    )
}
