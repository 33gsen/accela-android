package com.tachibanalabs.accela.ui.components

import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp

/**
 * Around a text field: passing over it with a controller doesn't open the keyboard. The directional pad
 * stops at the field as it stops at a button, and confirming is what starts the typing. A tap, or the app
 * giving the field the focus, goes straight to it.
 *
 * [field] puts the modifier it receives on the text field itself. [modifier] is for the whole thing.
 */
@Composable
fun TypingField(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(18.dp),
    enabled: Boolean = true,
    field: @Composable (Modifier) -> Unit,
) {
    val stop = remember { FocusRequester() }
    val typing = remember { FocusRequester() }
    var stopped by remember { mutableStateOf(false) }
    Box(
        modifier
            .focusProperties { onEnter = { if (enabled && FieldEntry.stops(requestedFocusDirection)) stop.requestFocus() } }
            .focusGroup(),
        propagateMinConstraints = true,
    ) {
        field(Modifier.focusRequester(typing))
        // Only for the keys: it has no pointer input, so a finger goes through to the field, and a screen
        // reader only finds the field.
        Box(
            Modifier
                .matchParentSize()
                .clearAndSetSemantics {}
                .border(2.dp, if (stopped) MaterialTheme.colorScheme.primary else Color.Transparent, shape)
                .focusRequester(stop)
                .onFocusChanged { stopped = it.isFocused }
                .onKeyEvent { event ->
                    if (!FieldEntry.confirms(event.key)) return@onKeyEvent false
                    if (event.type == KeyEventType.KeyUp) typing.requestFocus()
                    true
                }
                .focusable(enabled),
        )
    }
}

/** The rules of [TypingField], without a screen. */
internal object FieldEntry {
    fun stops(direction: FocusDirection): Boolean =
        direction == FocusDirection.Up || direction == FocusDirection.Down ||
            direction == FocusDirection.Left || direction == FocusDirection.Right

    fun confirms(key: Key): Boolean =
        key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter || key == Key.ButtonA
}

/**
 * Asks the keyboard to leave the app in sight. On a short landscape screen (the Thor) it otherwise covers
 * everything with a text box of its own, and the results, the path check and the buttons are gone.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun KeepAppAboveKeyboard(content: @Composable () -> Unit) = InterceptPlatformTextInput(NoFullScreenKeyboard, content)

@OptIn(ExperimentalComposeUiApi::class)
private val NoFullScreenKeyboard = PlatformTextInputInterceptor { request, next ->
    next.startInputMethod(
        PlatformTextInputMethodRequest { info ->
            // Compose already sends NO_FULLSCREEN, which Google's keyboard ignores.
            request.createInputConnection(info).also { info.imeOptions = info.imeOptions or EditorInfo.IME_FLAG_NO_EXTRACT_UI }
        },
    )
}
