package io.github.hazymorning.malu.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.design.Sizes
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.theme.Icons

/**
 * Where the user writes in their own words what they would like to have. Where it goes is said as soon as they are in it. An
 * answer that they paste here is taken as one.
 */
@Composable
fun WishField(label: String, onSend: (String) -> Unit, modifier: Modifier = Modifier) {
    val state = rememberTextFieldState()
    var focused by remember { mutableStateOf(false) }
    val send = {
        val text = state.text.toString().trim()
        if (text.isNotEmpty()) {
            state.clearText()
            onSend(text)
        }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Spacing.heading)) {
        BareField(
            state = state,
            label = label,
            modifier = Modifier.onFocusChanged { focused = it.hasFocus }.testTag("wish"),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
            onKeyboardAction = { send() },
            lines = TextFieldLineLimits.MultiLine(maxHeightInLines = MOST_LINES),
            trailing = {
                Box(Modifier.padding(end = Spacing.line)) {
                    MainGlyphButton(
                        Icons.Send,
                        stringResource(R.string.wish_send),
                        send,
                        Modifier.testTag("wish-send"),
                        enabled = state.text.isNotBlank(),
                        size = Sizes.fieldButton,
                    )
                }
            },
        )
        if (focused || state.text.isNotEmpty()) Note(stringResource(R.string.wish_hint))
    }
}

private const val MOST_LINES = 5
