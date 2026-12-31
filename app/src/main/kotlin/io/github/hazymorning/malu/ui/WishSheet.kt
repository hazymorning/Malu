package io.github.hazymorning.malu.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.content.MaluStyle
import io.github.hazymorning.malu.content.holdsCode
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.Wish
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.theme.Icons

/** What the user is asked, with an example of what they might say. */
enum class Asking(@StringRes val question: Int, @StringRes val example: Int) {
    CHANGE(R.string.ask_change, R.string.ask_change_example),
    CHANGE_STYLE(R.string.ask_change, R.string.ask_look_example),
    CHANGE_FUNCTION(R.string.ask_change, R.string.ask_function_example),
    ADD(R.string.ask_add, R.string.ask_add_example),
    LOOK(R.string.ask_look, R.string.ask_look_example),
    FUNCTION(R.string.ask_function, R.string.ask_function_example),
    START(R.string.ask_look, R.string.ask_start_example),
}

/** Where the user says in their own words what they would like to have, for what is [called] so. */
@Composable
fun WishSheet(
    ai: AiApp,
    asking: Asking,
    onWish: (String) -> Unit,
    onDismiss: () -> Unit,
    called: String? = null,
    state: TextFieldState = rememberTextFieldState(),
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    // An answer that the user got elsewhere and pastes here is taken as one.
    val isAnswer by remember(state) { derivedStateOf { holdsCode(state.text.toString()) } }
    val send = {
        val text = state.text.toString().trim()
        if (text.isNotEmpty()) {
            onDismiss()
            onWish(text)
        }
    }
    MaluSheet(onDismiss, foot = { SendButton(ai.isPicked(), isAnswer, enabled = state.text.isNotBlank(), send) }) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.heading)) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.line)) {
                SheetTitle(stringResource(asking.question))
                if (called != null) Note(called, maxLines = 1)
            }
            BareField(
                state = state,
                label = stringResource(asking.question),
                placeholder = stringResource(asking.example),
                modifier = Modifier.padding(horizontal = Spacing.inset).focusRequester(focus).testTag("wish"),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Default),
                lines = TextFieldLineLimits.MultiLine(LEAST_LINES, MOST_LINES),
            )
            Note(stringResource(R.string.wish_hint))
        }
    }
}

/** The wish for [block] alone, from where its code is. */
@Composable
fun WishSheet(ai: AiApp, block: Block, onWish: (Wish.About, String) -> Unit, onDismiss: () -> Unit) {
    // The parts of the Malu style stay as they are, as rules and functions of the user's own win over them.
    val about = if (block.kind == BlockKind.MODULE) Wish.About.Card(block.id) else Wish.About.Dashboard(block.id.takeUnless { MaluStyle.isMalu(block) })
    val asking = when (block.kind) {
        BlockKind.MODULE -> Asking.CHANGE
        BlockKind.STYLE -> Asking.CHANGE_STYLE
        BlockKind.SCRIPT -> Asking.CHANGE_FUNCTION
    }
    WishSheet(ai, asking, { onWish(about, it) }, onDismiss, called = block.name)
}

/** The way on to the user's AI app, which they have [picked] or get to pick now. */
@Composable
private fun SendButton(picked: Boolean, isAnswer: Boolean, enabled: Boolean, onSend: () -> Unit) = PrimaryButton(
    stringResource(
        when {
            isAnswer -> R.string.wish_show
            picked -> R.string.wish_open
            else -> R.string.wish_pick
        },
    ),
    onSend,
    Modifier.fillMaxWidth().padding(start = Spacing.inset, end = Spacing.inset, top = Spacing.action).testTag("wish-send"),
    enabled = enabled,
    leading = { RowGlyph(if (isAnswer) Icons.Show else Icons.Chat, tint = LocalContentColor.current) },
)

private const val LEAST_LINES = 3
private const val MOST_LINES = 6
