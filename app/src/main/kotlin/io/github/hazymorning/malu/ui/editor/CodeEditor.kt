package io.github.hazymorning.malu.ui.editor

import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import io.github.hazymorning.malu.content.Markup
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.ui.theme.MaluTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext

@Composable
internal fun CodeEditor(field: CodeField, kind: BlockKind, checked: Checked, found: Found?, placeholder: String, modifier: Modifier = Modifier) {
    val palette = MaluTheme.palette
    val highlighted by produceState<Highlighted?>(null, field, kind) {
        snapshotFlow { field.code }.collectLatest { code ->
            if (value != null) delay(HIGHLIGHT_DELAY)
            value = withContext(Dispatchers.Default) { Highlighted(code, Highlighter.spans(kind, code)) }
        }
    }
    AndroidView(
        // The field outlives its place, which the preview takes and gives back.
        factory = {
            field.apply {
                (parent as? ViewGroup)?.removeView(this)
                // A field lays out all of its text again whenever its hint is set.
                if (hint != placeholder) hint = placeholder
            }
        },
        modifier = modifier.testTag("code"),
        update = { it.show(highlighted, checked, found, palette) },
    )
}

/** Tab types two spaces, and a new line starts at the indent of the last one, a step deeper after an opening bracket or tag. */
internal object CodeInput {
    /** Pasted text stays as it came. */
    fun typed(typed: CharSequence, text: CharSequence, at: Int): String? = when {
        typed.contentEquals("\t") -> INDENT
        typed.contentEquals("\n") -> "\n" + indentAfter(text, at)
        else -> null
    }

    private fun indentAfter(text: CharSequence, at: Int): String {
        val line = text.subSequence(text.lastIndexOf('\n', at - 1) + 1, at)
        val indent = line.takeWhile { it == ' ' || it == '\t' }.toString()
        val last = line.trimEnd().lastOrNull()
        return if (last == '{' || last == '(' || last == '[' || (last == '>' && opensTag(line))) indent + INDENT else indent
    }

    private fun opensTag(line: CharSequence): Boolean {
        val open = line.lastIndexOf('<')
        if (open < 0 || line.trimEnd().endsWith("/>")) return false
        val name = line.substring(open + 1).takeWhile { it.isLetterOrDigit() || it == '-' }.lowercase()
        return name.firstOrNull()?.isLetter() == true && name !in Markup.VOID
    }

    const val INDENT = "  "
}

private const val HIGHLIGHT_DELAY = 100L
