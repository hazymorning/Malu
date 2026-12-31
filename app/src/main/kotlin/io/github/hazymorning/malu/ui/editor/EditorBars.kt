package io.github.hazymorning.malu.ui.editor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.Catalog
import io.github.hazymorning.malu.design.Sizes
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.BareField
import io.github.hazymorning.malu.ui.Field
import io.github.hazymorning.malu.ui.GlyphButton
import io.github.hazymorning.malu.ui.MaluSheet
import io.github.hazymorning.malu.ui.Pill
import io.github.hazymorning.malu.ui.Question
import io.github.hazymorning.malu.ui.SheetTitle
import io.github.hazymorning.malu.ui.theme.CodeStyle
import io.github.hazymorning.malu.ui.theme.Icons
import io.github.hazymorning.malu.ui.theme.MaluTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.withContext

@Composable
internal fun ProblemSheet(title: String, problems: List<Diagnostic>, text: String, onPick: (Diagnostic) -> Unit, onDismiss: () -> Unit) {
    MaluSheet(onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.heading)) {
            SheetTitle(title)
            Column { problems.forEach { problem -> ProblemRow(problem, problem.lineIn(text), onClick = { onPick(problem) }) } }
        }
    }
}

@Composable
private fun ProblemRow(problem: Diagnostic, line: Int?, onClick: () -> Unit) {
    val palette = MaluTheme.palette
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.inset, vertical = Spacing.row),
        verticalArrangement = Arrangement.spacedBy(Spacing.line),
    ) {
        Text(
            textOf(problem),
            style = MaterialTheme.typography.bodyMedium,
            color = if (problem.severity == Severity.ERROR) palette.danger else palette.warning,
        )
        if (line != null) {
            Text(stringResource(R.string.editor_line, line), style = MaterialTheme.typography.bodyMedium, color = palette.inkFaint)
        }
    }
}

@Composable
private fun textOf(problem: Diagnostic): String {
    val text = problem.issue.text ?: return problem.argument
    val empty = problem.issue == Issue.ACTION_SHAPE && problem.argument.isBlank()
    return if (empty) stringResource(R.string.problem_action_empty) else stringResource(text, problem.argument, problem.attribute)
}

@Composable
internal fun LineQuestion(last: Int, onLine: (Int) -> Unit, onDismiss: () -> Unit) {
    val number = rememberTextFieldState()
    val line = number.text.toString().toIntOrNull()?.takeIf { it in 1..last }
    val done = { if (line != null) onLine(line) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Question(stringResource(R.string.editor_go_to_line), stringResource(R.string.editor_go), onYes = done, onNo = onDismiss, answered = line != null) {
        Field(
            state = number,
            label = stringResource(R.string.editor_line_number, last),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
            onKeyboardAction = { done() },
            modifier = Modifier.focusRequester(focus),
        )
    }
}

private class SuggestionsForText(val text: String, val suggestions: List<Suggestion>)

@Composable
private fun Bar(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().then(modifier).padding(horizontal = Spacing.edge, vertical = Spacing.sibling),
        horizontalArrangement = Arrangement.spacedBy(Spacing.buttons),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** What fits what is being done: names from the home to complete, tools for what is selected, or keys the keyboard hides. */
@Composable
internal fun KeyBar(field: CodeField, kind: BlockKind, catalog: Catalog?) {
    val palette = MaluTheme.palette
    val offered by produceState(SuggestionsForText("", emptyList()), field, catalog) {
        snapshotFlow { field.code to field.selected }.collect { (text, selection) ->
            val suggestions = if (selection.collapsed) withContext(Dispatchers.Default) { Completion.suggest(kind, text, selection.start, catalog) } else emptyList()
            value = SuggestionsForText(text, suggestions)
        }
    }
    val selecting by remember(field) { derivedStateOf { !field.selected.collapsed } }
    val scroll = rememberScrollState()
    LaunchedEffect(selecting, offered.suggestions) { if (selecting || offered.suggestions.isNotEmpty()) scroll.scrollTo(0) }
    Bar(Modifier.horizontalScroll(scroll)) {
        if (!selecting && offered.suggestions.isNotEmpty()) {
            offered.suggestions.forEach { suggestion ->
                CodeKey(
                    suggestion.label,
                    detail = suggestion.detail,
                    color = palette.accentSoft,
                    contentColor = palette.onAccentSoft,
                    onClick = { if (field.code == offered.text) field.replace(suggestion.start, suggestion.end, suggestion.insert) },
                )
            }
            return@Bar
        }
        fun with(tool: (String, TextRange) -> Rewrite?): () -> Unit = { tool(field.code, field.selected)?.let(field::apply) }
        Key(Icons.Undo, stringResource(R.string.action_undo), field::undo, enabled = field.canUndo)
        Key(Icons.Redo, stringResource(R.string.editor_redo), field::redo, enabled = field.canRedo)
        Key(Icons.SelectMore, stringResource(R.string.editor_select_more), { field.select(Structure(field.code, kind).around(field.selected)) })
        if (selecting) {
            Key(Icons.Copy, stringResource(R.string.block_duplicate), with(Tools::duplicate))
            Key(Icons.Delete, stringResource(R.string.action_delete), with(Tools::delete))
            Key(Icons.MoveUp, stringResource(R.string.block_move_up), with { text, selected -> Tools.move(kind, text, selected, up = true) })
            Key(Icons.MoveDown, stringResource(R.string.block_move_down), with { text, selected -> Tools.move(kind, text, selected, up = false) })
            Key(Icons.Indent, stringResource(R.string.editor_indent), with(Tools::indent))
            Key(Icons.Outdent, stringResource(R.string.editor_outdent), with(Tools::outdent))
            CodeKey(COMMENTS.getValue(kind), onClick = with { text, selected -> Tools.comment(kind, text, selected) }, label = stringResource(R.string.editor_comment))
        } else {
            Key(Icons.Left, stringResource(R.string.editor_left), { field.step(-1) }, repeats = true)
            Key(Icons.ChevronRight, stringResource(R.string.editor_right), { field.step(1) }, repeats = true)
            Completion.symbols(kind).forEach { symbol -> CodeKey(symbol.text, onClick = { field.type(symbol) }) }
        }
    }
}

@Composable
internal fun SearchHeader(search: Search, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(search) {
        if (search.typing) focus.requestFocus()
        snapshotFlow { search.query.text.toString() to search.exact }.collect { search.follow() }
    }
    Column(
        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = Spacing.edge).padding(top = Spacing.aroundBar, bottom = Spacing.sibling),
        verticalArrangement = Arrangement.spacedBy(Spacing.sibling),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.buttons)) {
            GlyphButton(Icons.Back, stringResource(R.string.action_back), onClose, color = MaluTheme.palette.ink)
            BareField(
                state = search.query,
                label = stringResource(R.string.editor_search),
                keyboardOptions = CODE_WORDS.copy(imeAction = ImeAction.Search),
                onKeyboardAction = { search.next() },
                modifier = Modifier.weight(1f).focusRequester(focus).testTag("search"),
                trailing = { Exact(search) },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.buttons)) {
            Spacer(Modifier.width(Sizes.touch))
            BareField(
                state = search.with,
                label = stringResource(R.string.editor_replace_with),
                keyboardOptions = CODE_WORDS.copy(imeAction = ImeAction.Next),
                onKeyboardAction = { search.replace() },
                modifier = Modifier.weight(1f).testTag("replace-with"),
            )
        }
    }
}

/** Whether capitals count. */
@Composable
private fun Exact(search: Search) {
    val palette = MaluTheme.palette
    val label = stringResource(R.string.editor_match_case)
    Pill(
        onClick = { search.exact = !search.exact },
        color = if (search.exact) palette.accent else Color.Transparent,
        contentColor = if (search.exact) palette.onAccent else palette.inkMuted,
        modifier = Modifier.semantics {
            contentDescription = label
            toggleableState = ToggleableState(search.exact)
        },
    ) {
        Box(Modifier.size(Sizes.touch), contentAlignment = Alignment.Center) { Text(stringResource(R.string.editor_match_case_sign), style = MaterialTheme.typography.labelLarge) }
    }
}

@Composable
internal fun SearchBar(search: Search, onReplacedAll: (Int) -> Unit) {
    val found = search.found
    val any = found != null && found.places.isNotEmpty()
    Bar {
        Key(Icons.ChevronUp, stringResource(R.string.editor_previous), search::previous, enabled = any)
        Key(Icons.ChevronDown, stringResource(R.string.editor_next), search::next, enabled = any)
        Text(
            when {
                found == null -> ""
                !any -> stringResource(R.string.editor_found_none)
                else -> stringResource(R.string.editor_found, found.current + 1, found.places.size)
            },
            style = MaterialTheme.typography.labelLarge,
            color = MaluTheme.palette.inkMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = Spacing.buttons),
        )
        WordKey(stringResource(R.string.editor_replace), search::replace, enabled = any)
        WordKey(stringResource(R.string.editor_replace_all), { onReplacedAll(search.replaceAll()) }, enabled = any)
    }
}

/** Says what a tap on the preview does, and lets the card take it instead. */
@Composable
internal fun PickBar(picking: Boolean, onPicking: (Boolean) -> Unit) {
    val palette = MaluTheme.palette
    val label = stringResource(R.string.editor_pick)
    Bar {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = palette.inkMuted, modifier = Modifier.weight(1f).padding(horizontal = Spacing.buttons))
        Pill(
            onClick = { onPicking(!picking) },
            color = if (picking) palette.accent else palette.sunken,
            contentColor = if (picking) palette.onAccent else palette.ink,
            modifier = Modifier.semantics {
                contentDescription = label
                toggleableState = ToggleableState(picking)
            },
        ) { KeyGlyph(Icons.Pick) }
    }
}

/** One that [repeats] goes on for as long as it is held, and no step further as it is let go. */
@Composable
private fun Key(glyph: ImageVector, label: String, onClick: () -> Unit, enabled: Boolean = true, repeats: Boolean = false) {
    val palette = MaluTheme.palette
    val touches = remember { MutableInteractionSource() }
    val act by rememberUpdatedState(onClick)
    var went by remember { mutableStateOf(false) }
    if (repeats) {
        LaunchedEffect(touches) {
            touches.interactions.filterIsInstance<PressInteraction>().collectLatest { touch ->
                if (touch is PressInteraction.Release) return@collectLatest
                went = false
                if (touch is PressInteraction.Cancel) return@collectLatest
                delay(HOLD)
                went = true
                while (true) {
                    act()
                    delay(REPEAT)
                }
            }
        }
    }
    Pill(
        onClick = { if (went) went = false else act() },
        color = palette.sunken,
        contentColor = if (enabled) palette.ink else palette.inkFaint,
        enabled = enabled,
        interactionSource = touches,
        modifier = Modifier.semantics { contentDescription = label },
    ) { KeyGlyph(glyph) }
}

@Composable
private fun KeyGlyph(glyph: ImageVector) {
    Box(Modifier.size(Sizes.touch), contentAlignment = Alignment.Center) { Icon(glyph, contentDescription = null, modifier = Modifier.size(Sizes.glyph)) }
}

@Composable
private fun WordKey(word: String, onClick: () -> Unit, enabled: Boolean) {
    val palette = MaluTheme.palette
    Pill(onClick, color = palette.sunken, contentColor = if (enabled) palette.ink else palette.inkFaint, enabled = enabled) {
        Text(word, style = MaterialTheme.typography.labelLarge, maxLines = 1, modifier = Modifier.padding(horizontal = Spacing.textButton, vertical = Spacing.reach))
    }
}

@Composable
private fun CodeKey(
    code: String,
    onClick: () -> Unit,
    detail: String? = null,
    label: String? = null,
    color: Color = MaluTheme.palette.sunken,
    contentColor: Color = MaluTheme.palette.ink,
) {
    Pill(onClick, color = color, contentColor = contentColor, modifier = if (label != null) Modifier.semantics { contentDescription = label } else Modifier) {
        Column(
            Modifier.padding(horizontal = Spacing.textButton, vertical = Spacing.line),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = if (detail == null) Alignment.CenterHorizontally else Alignment.Start,
        ) {
            Text(code, style = CodeStyle, maxLines = 1)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaluTheme.palette.inkMuted, maxLines = 1)
        }
    }
}

internal fun CodeField.type(symbol: Symbol) = replace(selected.min, selected.max, symbol.text, caret = selected.min + symbol.before.length)

private val COMMENTS = mapOf(BlockKind.MODULE to "<!--", BlockKind.STYLE to "/*", BlockKind.SCRIPT to "//")
private val CODE_WORDS = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Text)
private const val HOLD = 400L
private const val REPEAT = 60L
