package io.github.hazymorning.malu.ui.editor

import android.content.res.Resources
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.design.Sizes
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.DiscardQuestion
import io.github.hazymorning.malu.ui.NameQuestion
import io.github.hazymorning.malu.ui.PageFrame
import io.github.hazymorning.malu.ui.PageTrouble
import io.github.hazymorning.malu.ui.Pill
import io.github.hazymorning.malu.ui.SaveBar
import io.github.hazymorning.malu.ui.StateMessage
import io.github.hazymorning.malu.ui.Toasts
import io.github.hazymorning.malu.ui.dashboard.fromPage
import io.github.hazymorning.malu.ui.dashboard.rememberProblemText
import io.github.hazymorning.malu.ui.rememberPageHost
import io.github.hazymorning.malu.ui.rememberToaster
import io.github.hazymorning.malu.ui.settings.copyToClipboard
import io.github.hazymorning.malu.ui.settings.singular
import io.github.hazymorning.malu.ui.theme.CodeStyle
import io.github.hazymorning.malu.ui.theme.Icons
import io.github.hazymorning.malu.ui.theme.MaluTheme
import io.github.hazymorning.malu.ui.theme.Motion
import io.github.hazymorning.malu.web.PageBuilder
import io.github.hazymorning.malu.web.PageFonts
import io.github.hazymorning.malu.web.PageHost
import io.github.hazymorning.malu.web.PageProblem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.minutes

@Composable
fun EditorScreen(graph: AppGraph, id: String, onBack: () -> Unit) {
    val ready by graph.ready.collectAsStateWithLifecycle()
    val library by graph.library.library.collectAsStateWithLifecycle()
    val block = library[id]
    when {
        !ready -> StateMessage(
            title = stringResource(R.string.library_loading),
            loading = true,
        )
        block == null -> StateMessage(
            title = stringResource(R.string.editor_missing),
            message = stringResource(R.string.editor_missing_message),
            icon = Icons.Warning,
            action = stringResource(R.string.action_back) to onBack,
        )
        else -> key(id) { Editor(graph, block, onBack) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Editor(graph: AppGraph, initial: Block, onBack: () -> Unit) {
    val id = initial.id
    val kind = initial.kind
    val palette = MaluTheme.palette
    val resources = LocalResources.current
    val context = LocalContext.current
    val toaster = rememberToaster()
    fun draft() = graph.drafts.get(id) ?: initial.content
    val field = rememberSaveable(saver = keepingSelection { CodeField(context, draft(), it) }) { CodeField(context, draft(), TextRange.Zero) }
    val text = field.code
    val catalog by graph.catalog.catalog.collectAsStateWithLifecycle()
    val library by graph.library.library.collectAsStateWithLifecycle()
    val name = library[id]?.name ?: initial.name
    val saved = library[id]?.content ?: initial.content
    val dirty = text != saved
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val leave = { if (dirty) confirmDiscard = true else onBack() }
    BackHandler(enabled = dirty) { confirmDiscard = true }
    var showPreview by rememberSaveable { mutableStateOf(true) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var problemsOpen by rememberSaveable { mutableStateOf(false) }
    var checked by remember { mutableStateOf(Checked("", emptyList())) }
    val runtime = remember { mutableStateListOf<Diagnostic>() }

    // The drafts hold every change, and when the app stops also the code as typed, which may not be composed yet: a
    // recreated activity or a new process takes the code from there.
    fun keepDraft() {
        val now = field.code
        if (now != saved) graph.drafts.put(id, now) else graph.drafts.remove(id)
    }
    LaunchedEffect(text, saved) { keepDraft() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { keepDraft() }
    LaunchedEffect(text, catalog) {
        delay(LINT_DELAY)
        checked = Checked(text, withContext(Dispatchers.Default) { Lint.check(kind, text, catalog) })
    }
    LaunchedEffect(Unit) { graph.catalog.refreshIfOlderThan(CATALOG_AGE) }

    val problems = checked.problems + runtime
    val selection = field.selected
    val offered = produceState(Offered("", emptyList()), text, selection, catalog) {
        val suggestions = if (selection.collapsed) {
            withContext(Dispatchers.Default) { Completion.suggest(kind, text, selection.start, catalog) }
        } else {
            emptyList()
        }
        value = Offered(text, suggestions)
    }.value
    val host = rememberPreviewHost(graph, id) { problem ->
        if (runtime.size < MAX_RUNTIME_PROBLEMS && runtime.none { it.argument == problem.argument }) runtime += problem
    }
    LaunchedEffect(text) { runtime.clear() }

    Column(Modifier.fillMaxSize().imePadding()) {
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = Spacing.edge, vertical = Spacing.aroundBar)
                .heightIn(min = Sizes.bar),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = leave) { Icon(Icons.Back, contentDescription = stringResource(R.string.action_back)) }
            Column(
                Modifier
                    .weight(1f)
                    .clickable(onClickLabel = stringResource(R.string.block_rename)) { renaming = true }
                    .padding(horizontal = Spacing.afterControl, vertical = Spacing.reach),
            ) {
                Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(stringResource(kind.singular), style = MaterialTheme.typography.bodyMedium, color = palette.inkMuted)
            }
            IconButton(
                onClick = {
                    val copied = copyToClipboard(context, name, text)
                    // From Android 13 on, the system shows what was copied.
                    if (!copied || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                        toaster.say(resources.getString(if (copied) R.string.editor_copied else R.string.copy_failed))
                    }
                },
            ) {
                Icon(Icons.Copy, contentDescription = stringResource(R.string.editor_copy))
            }
            IconButton(onClick = field::undo, enabled = field.canUndo) {
                Icon(Icons.Undo, contentDescription = stringResource(R.string.editor_undo))
            }
            IconButton(onClick = field::redo, enabled = field.canRedo) {
                Icon(Icons.Redo, contentDescription = stringResource(R.string.editor_redo))
            }
            IconToggleButton(checked = showPreview, onCheckedChange = { showPreview = it }) {
                Icon(
                    Icons.Show,
                    contentDescription = stringResource(R.string.editor_preview),
                    tint = if (showPreview) palette.accent else palette.inkFaint,
                )
            }
        }

        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val wide = maxWidth > Sizes.sideBySide
            val previewHeight = maxHeight * PREVIEW_SHARE
            val code: @Composable (Modifier) -> Unit = { modifier ->
                Surface(modifier, shape = MaterialTheme.shapes.large, color = palette.surface, shadowElevation = palette.cardElevation) {
                    CodeEditor(field, kind, checked, placeholder = stringResource(kind.placeholder), Modifier.fillMaxSize())
                }
            }
            val preview: @Composable (Modifier) -> Unit = { modifier ->
                Preview(graph, host, initial.copy(content = text, name = name), modifier)
            }
            if (wide) {
                Row(
                    Modifier.fillMaxSize().padding(horizontal = Spacing.edge),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sibling),
                ) {
                    code(Modifier.weight(1f).fillMaxHeight())
                    if (showPreview) preview(Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                val typing = WindowInsets.isImeVisible
                Column(Modifier.fillMaxSize().padding(horizontal = Spacing.edge)) {
                    AnimatedVisibility(
                        visible = showPreview && !typing,
                        enter = fadeIn(Motion.enter()) + expandVertically(Motion.enter()),
                        exit = fadeOut(Motion.exit()) + shrinkVertically(Motion.exit()),
                    ) {
                        Column {
                            preview(Modifier.fillMaxWidth().height(previewHeight))
                            Spacer(Modifier.height(Spacing.sibling))
                        }
                    }
                    code(Modifier.fillMaxWidth().weight(1f))
                }
            }
            Toasts(toaster, Modifier.align(Alignment.BottomCenter))
        }

        ProblemBar(
            problems = problems,
            text = text,
            open = problemsOpen,
            onToggle = { problemsOpen = !problemsOpen },
            onPick = { problem -> problem.rangeIn(field.code)?.let(field::select) },
            describe = { describe(resources, it) },
        )
        SuggestionBar(
            suggestions = offered.suggestions,
            symbols = Completion.symbols(kind),
            onSuggestion = { if (field.code == offered.text) field.replace(it.start, it.end, it.insert) },
            onSymbol = field::type,
        )
        SaveBar(dirty, { graph.library.setContent(id, field.code) }, Modifier.navigationBarsPadding())
    }

    if (confirmDiscard) {
        DiscardQuestion(
            onDiscard = {
                confirmDiscard = false
                field.replace(0, field.code.length, saved)
                graph.drafts.remove(id)
                onBack()
            },
            onKeep = { confirmDiscard = false },
        )
    }

    if (renaming) {
        NameQuestion(
            title = stringResource(R.string.block_rename),
            confirm = stringResource(R.string.action_rename),
            initial = name,
            onConfirm = { text ->
                renaming = false
                graph.library.rename(id, text)
            },
            onDismiss = { renaming = false },
        )
    }
}

@Composable
private fun rememberPreviewHost(graph: AppGraph, id: String, onProblem: (Diagnostic) -> Unit): PageHost {
    val report by rememberUpdatedState(onProblem)
    val describe = rememberProblemText()
    val listener = remember {
        object : PageHost.Listener {
            override fun onProblem(problem: PageProblem) {
                report(previewDiagnostic(problem, id, describe))
            }
        }
    }
    return rememberPageHost(graph, listener)
}

/**
 * What the editor shows of a [problem] the preview of block [id] reported: a script error in the draft at its line,
 * anything else as [describe] words it.
 */
internal fun previewDiagnostic(problem: PageProblem, id: String, describe: (PageProblem) -> String): Diagnostic {
    val line = problem.line
    val inDraft = problem.script == id
    return if (problem.code == "script" && inDraft && line > 0) {
        Diagnostic(Severity.ERROR, Issue.SCRIPT_ERROR, fromPage(problem.detail), line = line)
    } else {
        Diagnostic(Severity.ERROR, Issue.PAGE_PROBLEM, describe(problem))
    }
}

@Composable
private fun Preview(graph: AppGraph, host: PageHost, draft: Block, modifier: Modifier) {
    val palette = MaluTheme.palette
    val language = LocalConfiguration.current.locales[0].toLanguageTag()
    val fonts by graph.fonts.fonts.collectAsStateWithLifecycle()
    val font = graph.settings.settings.collectAsStateWithLifecycle().value.dashboardFont
    LaunchedEffect(draft, language, fonts, font) {
        delay(PREVIEW_DELAY)
        val library = graph.library.library.value
        val snapshot = graph.entities.snapshot.value
        val page = withContext(Dispatchers.Default) {
            PageBuilder.preview(library, draft, snapshot, language, PageFonts(fonts, font))
        }
        host.show(page)
    }
    val description = stringResource(R.string.editor_preview)
    val trouble = host.trouble.collectAsStateWithLifecycle().value
    Surface(modifier, shape = MaterialTheme.shapes.large, color = palette.canvas, shadowElevation = palette.cardElevation) {
        if (trouble != null) PageTrouble(host, trouble) else PageFrame(host, Modifier.fillMaxSize().semantics { contentDescription = description })
    }
}

@Composable
private fun ProblemBar(
    problems: List<Diagnostic>,
    text: String,
    open: Boolean,
    onToggle: () -> Unit,
    onPick: (Diagnostic) -> Unit,
    describe: (Diagnostic) -> String,
) {
    if (problems.isEmpty()) return
    val palette = MaluTheme.palette
    val errors = problems.count { it.severity == Severity.ERROR }
    Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.edge).padding(top = Spacing.sibling)) {
        Surface(
            onClick = onToggle,
            shape = MaterialTheme.shapes.medium,
            color = if (errors > 0) palette.dangerSoft else palette.sunken,
            contentColor = if (errors > 0) palette.onDangerSoft else palette.ink,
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
                items(problems) { problem ->
                    val line = problem.lineIn(text)
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onPick(problem) }
                            .padding(horizontal = Spacing.inset, vertical = Spacing.row),
                        verticalArrangement = Arrangement.spacedBy(Spacing.line),
                    ) {
                        Text(
                            describe(problem),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (problem.severity == Severity.ERROR) palette.danger else palette.warning,
                        )
                        if (line != null) {
                            Text(
                                stringResource(R.string.editor_line, line),
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.inkFaint,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SuggestionBar(
    suggestions: List<Suggestion>,
    symbols: List<Symbol>,
    onSuggestion: (Suggestion) -> Unit,
    onSymbol: (Symbol) -> Unit,
) {
    val palette = MaluTheme.palette
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = Spacing.edge, vertical = Spacing.aroundBar),
        horizontalArrangement = Arrangement.spacedBy(Spacing.buttons),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (suggestions.isNotEmpty()) {
            suggestions.forEach { suggestion ->
                Pill({ onSuggestion(suggestion) }, color = palette.accentSoft, contentColor = palette.onAccentSoft) {
                    Column(
                        Modifier.padding(horizontal = Spacing.textButton, vertical = Spacing.line),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(suggestion.label, style = CodeStyle, maxLines = 1)
                        suggestion.detail?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = palette.inkMuted, maxLines = 1)
                        }
                    }
                }
            }
        } else {
            symbols.forEach { symbol ->
                Pill({ onSymbol(symbol) }, color = palette.sunken, contentColor = palette.ink) {
                    Box(Modifier.padding(horizontal = Spacing.textButton, vertical = Spacing.line), contentAlignment = Alignment.Center) {
                        Text(symbol.text, style = CodeStyle)
                    }
                }
            }
        }
    }
}

internal fun Diagnostic.lineIn(text: String): Int? =
    line ?: range?.let { range -> (0 until range.start.coerceAtMost(text.length)).count { text[it] == '\n' } + 1 }

/** Where the problem lies in [text]: at its range, across its line, or nowhere. */
internal fun Diagnostic.rangeIn(text: CharSequence): TextRange? {
    range?.let { return TextRange(it.start.coerceAtMost(text.length), it.end.coerceAtMost(text.length)) }
    val line = line ?: return null
    var start = 0
    repeat(line - 1) { start = text.indexOf('\n', start).let { if (it < 0) text.length else it + 1 } }
    return TextRange(start, text.indexOf('\n', start).let { if (it < 0) text.length else it })
}

internal fun CodeField.type(symbol: Symbol) = replace(selected.min, selected.max, symbol.text, caret = selected.min + symbol.before.length)

/** The suggestions for [text] as it was when they were made. */
private class Offered(val text: String, val suggestions: List<Suggestion>)

/** Keeps only the selection across a recreation: the code comes back from the drafts, which hold any size. */
private fun keepingSelection(field: (TextRange) -> CodeField) = Saver<CodeField, IntArray>(
    save = { intArrayOf(it.selected.start, it.selected.end) },
    restore = { (start, end) -> field(TextRange(start, end)) },
)

private fun describe(resources: Resources, problem: Diagnostic): String {
    val argument = problem.argument
    return when (problem.issue) {
        Issue.PLACEHOLDER_OPEN -> resources.getString(R.string.lint_placeholder_open)
        Issue.PLACEHOLDER_SHAPE -> resources.getString(R.string.lint_placeholder_shape, argument)
        Issue.UNKNOWN_ENTITY -> resources.getString(R.string.lint_unknown_entity, argument)
        Issue.UNKNOWN_ATTRIBUTE -> resources.getString(
            R.string.lint_unknown_attribute, argument.substringBefore('|'), argument.substringAfter('|'),
        )
        Issue.ENTITY_SHAPE -> resources.getString(R.string.lint_entity_shape, argument)
        Issue.ACTION_SHAPE -> if (argument.isBlank()) {
            resources.getString(R.string.problem_action_empty)
        } else {
            resources.getString(R.string.lint_action_shape, argument)
        }
        Issue.UNKNOWN_ACTION -> resources.getString(R.string.lint_unknown_action, argument)
        Issue.PARAMS_JSON -> resources.getString(R.string.lint_params_json, argument)
        Issue.PARAMS_OBJECT -> resources.getString(R.string.lint_params_object)
        Issue.TAG_UNCLOSED -> resources.getString(R.string.lint_tag_unclosed, argument)
        Issue.TAG_UNEXPECTED -> resources.getString(R.string.lint_tag_unexpected, argument)
        Issue.BRACE_UNCLOSED -> resources.getString(R.string.lint_brace_unclosed, argument)
        Issue.BRACE_UNEXPECTED -> resources.getString(R.string.lint_brace_unexpected, argument)
        Issue.COMMENT_OPEN -> resources.getString(R.string.lint_comment_open)
        Issue.PLACEHOLDER_IN_STYLE -> resources.getString(R.string.lint_placeholder_in_style)
        Issue.SCRIPT_ERROR -> resources.getString(R.string.lint_script_error, argument)
        Issue.PAGE_PROBLEM -> argument
    }
}

private val BlockKind.placeholder: Int
    get() = when (this) {
        BlockKind.STYLE -> R.string.editor_placeholder_style
        BlockKind.MODULE -> R.string.editor_placeholder_module
        BlockKind.SCRIPT -> R.string.editor_placeholder_script
    }

private const val LINT_DELAY = 250L
private const val PREVIEW_DELAY = 450L
private val CATALOG_AGE = 1.minutes
private const val MAX_RUNTIME_PROBLEMS = 20
private const val PREVIEW_SHARE = 0.42f
