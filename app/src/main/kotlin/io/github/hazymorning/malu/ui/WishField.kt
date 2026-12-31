package io.github.hazymorning.malu.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.content.MaluStyle
import io.github.hazymorning.malu.content.holdsCode
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.Wish
import io.github.hazymorning.malu.design.Sizes
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.theme.Icons

/**
 * Where the user writes in their own words what they would like to have, with the AI that it goes to: [label] names it, and its
 * icon leads to the others. An answer that they paste here is taken as one.
 */
@Composable
fun WishField(ai: AiApps, @StringRes label: Int, onSend: (String) -> Unit, modifier: Modifier = Modifier, focus: FocusRequester? = null) {
    val choice = rememberAiChoice(ai)
    val state = rememberTextFieldState()
    var focused by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }
    val send = {
        val text = state.text.toString().trim()
        state.clearText()
        onSend(text)
    }
    val ask = {
        val text = state.text
        if (text.isNotBlank()) {
            if (choice.id == null && !holdsCode(text.toString())) choosing = true else send()
        }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Spacing.heading)) {
        BareField(
            state = state,
            label = choice.text(label),
            modifier = Modifier
                .onFocusChanged { focused = it.hasFocus }
                .then(if (focus == null) Modifier else Modifier.focusRequester(focus))
                .testTag("wish"),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
            onKeyboardAction = { ask() },
            lines = TextFieldLineLimits.MultiLine(maxHeightInLines = MOST_LINES),
            leading = if (choice.installed.isEmpty() || choice.id == null) null else ({ AiButton(choice.app, onClick = { choosing = true }) }),
            trailing = {
                Box(Modifier.padding(end = Spacing.line)) {
                    MainGlyphButton(
                        Icons.Send,
                        choice.text(R.string.wish_send),
                        ask,
                        Modifier.testTag("wish-send"),
                        enabled = state.text.isNotBlank(),
                        size = Sizes.fieldButton,
                    )
                }
            },
        )
        if (focused || state.text.isNotEmpty()) Note(choice.text(R.string.wish_hint))
    }
    if (choosing) {
        AiSheet(
            choice,
            onChoose = { id ->
                ai.choose(id)
                // Asked for on the way, it goes on right there.
                if (choice.id == null) send()
            },
            onDismiss = { choosing = false },
        )
    }
}

@Composable
private fun AiButton(app: AiApp?, onClick: () -> Unit) {
    val description = stringResource(R.string.wish_which)
    IconButton(onClick, Modifier.padding(start = Spacing.controlInset).semantics { contentDescription = description }.testTag("wish-ai")) { AiIcon(app) }
}

/** The wish for [block] alone, from where its code is. */
@Composable
fun WishSheet(ai: AiApps, block: Block, onWish: (Wish.About, String) -> Unit, onDismiss: () -> Unit) = MaluSheet(onDismiss) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    // The parts of the Malu style stay as they are, as rules and functions of the user's own win over them.
    val about = if (block.kind == BlockKind.MODULE) Wish.About.Card(block.id) else Wish.About.Dashboard(block.id.takeUnless { MaluStyle.isMalu(block) })
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.heading)) {
        SheetTitle(block.name, maxLines = 2)
        WishField(ai, R.string.wish_change, { onWish(about, it) }, Modifier.padding(horizontal = Spacing.inset), focus)
    }
}

private const val MOST_LINES = 5
