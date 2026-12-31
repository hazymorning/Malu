package io.github.hazymorning.malu.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.hintText
import androidx.compose.ui.semantics.semantics
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.theme.MaluTheme
import io.github.hazymorning.malu.ui.theme.Palette

@Composable
fun Field(
    state: TextFieldState,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    error: String? = null,
    hint: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: KeyboardActionHandler? = null,
    enabled: Boolean = true,
) {
    val palette = MaluTheme.palette
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.heading)) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = palette.inkMuted,
            modifier = Modifier.padding(horizontal = Spacing.inset).clearAndSetSemantics {},
        )
        BareField(state, label, modifier, placeholder, error, keyboardOptions, onKeyboardAction, enabled)
        if (error != null) Note(error, color = palette.danger) else if (hint != null) Note(hint)
    }
}

/** The field without its label in sight, for a place where [placeholder] says enough, with controls of its own at its ends. */
@Composable
fun BareField(
    state: TextFieldState,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = label,
    error: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: KeyboardActionHandler? = null,
    enabled: Boolean = true,
    lines: TextFieldLineLimits = TextFieldLineLimits.SingleLine,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val palette = MaluTheme.palette
    TextField(
        state = state,
        modifier = modifier.fillMaxWidth().semantics {
            hintText = label
            if (error != null) error(error)
        },
        enabled = enabled,
        textStyle = MaterialTheme.typography.bodyLarge,
        placeholder = placeholder?.let { { Text(it, style = MaterialTheme.typography.bodyLarge, color = palette.inkFaint) } },
        leadingIcon = leading,
        trailingIcon = trailing,
        isError = error != null,
        keyboardOptions = keyboardOptions,
        onKeyboardAction = onKeyboardAction,
        lineLimits = lines,
        shape = MaterialTheme.shapes.medium,
        colors = fieldColors(palette),
        contentPadding = PaddingValues(
            start = if (leading == null) Spacing.inset else Spacing.glyph,
            end = Spacing.inset,
            top = Spacing.row,
            bottom = Spacing.row,
        ),
    )
}

@Composable
private fun fieldColors(palette: Palette): TextFieldColors = TextFieldDefaults.colors(
    focusedTextColor = palette.ink,
    unfocusedTextColor = palette.ink,
    disabledTextColor = palette.inkMuted,
    errorTextColor = palette.ink,
    focusedContainerColor = palette.sunken,
    unfocusedContainerColor = palette.sunken,
    disabledContainerColor = palette.sunken,
    errorContainerColor = palette.dangerSoft,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
    errorIndicatorColor = Color.Transparent,
    disabledIndicatorColor = Color.Transparent,
    cursorColor = palette.accent,
    errorCursorColor = palette.danger,
)
