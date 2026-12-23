package io.github.hazymorning.malu.ui.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.Catalog
import io.github.hazymorning.malu.design.Sizes
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.Pill
import io.github.hazymorning.malu.ui.theme.CodeStyle
import io.github.hazymorning.malu.ui.theme.Icons
import io.github.hazymorning.malu.ui.theme.MaluTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

@Composable
internal fun ProblemBar(problems: List<Diagnostic>, text: String, onPick: (Diagnostic) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    if (problems.isEmpty()) return
    val palette = MaluTheme.palette
    val errors = problems.any { it.severity == Severity.ERROR }
    Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.edge).padding(top = Spacing.sibling)) {
        Surface(
            onClick = { open = !open },
            shape = MaterialTheme.shapes.medium,
            color = if (errors) palette.dangerSoft else palette.sunken,
            contentColor = if (errors) palette.onDangerSoft else palette.ink,
            modifier = Modifier.fillMaxWidth().semantics { role = Role.Button },
        ) {
            Row(
                Modifier.padding(horizontal = Spacing.inset, vertical = Spacing.row),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.inline),
            ) {
                Icon(Icons.Warning, contentDescription = null, modifier = Modifier.size(Sizes.glyphSmall))
                Text(
                    pluralStringResource(R.plurals.editor_problems, problems.size, problems.size),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.weight(1f),
                )
                Icon(if (open) Icons.MoveDown else Icons.MoveUp, contentDescription = null, modifier = Modifier.size(Sizes.glyphSmall))
            }
        }
        AnimatedVisibility(open) {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = Sizes.problems)) {
                items(problems) { problem -> ProblemRow(problem, problem.lineIn(text), onClick = { onPick(problem) }) }
            }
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

private class SuggestionsForText(val text: String, val suggestions: List<Suggestion>)

@Composable
internal fun SuggestionBar(field: CodeField, kind: BlockKind, catalog: Catalog?) {
    val palette = MaluTheme.palette
    val text = field.code
    val selection = field.selected
    val offered = produceState(SuggestionsForText("", emptyList()), text, selection, catalog) {
        val suggestions = if (selection.collapsed) {
            withContext(Dispatchers.Default) { Completion.suggest(kind, text, selection.start, catalog) }
        } else {
            emptyList()
        }
        value = SuggestionsForText(text, suggestions)
    }.value
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = Spacing.edge, vertical = Spacing.aroundBar),
        horizontalArrangement = Arrangement.spacedBy(Spacing.buttons),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        offered.suggestions.forEach { suggestion ->
            CodePill(
                suggestion.label,
                suggestion.detail,
                color = palette.accentSoft,
                contentColor = palette.onAccentSoft,
                onClick = { if (field.code == offered.text) field.replace(suggestion.start, suggestion.end, suggestion.insert) },
            )
        }
        if (offered.suggestions.isEmpty()) {
            Completion.symbols(kind).forEach { symbol ->
                CodePill(symbol.text, detail = null, color = palette.sunken, contentColor = palette.ink, onClick = { field.type(symbol) })
            }
        }
    }
}

@Composable
private fun CodePill(code: String, detail: String?, color: Color, contentColor: Color, onClick: () -> Unit) {
    Pill(onClick, color = color, contentColor = contentColor) {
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
