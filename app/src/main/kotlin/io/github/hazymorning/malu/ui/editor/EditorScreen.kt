package io.github.hazymorning.malu.ui.editor

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.DraftStore
import io.github.hazymorning.malu.data.Wish
import io.github.hazymorning.malu.design.Sizes
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.BlockAction
import io.github.hazymorning.malu.ui.DiscardQuestion
import io.github.hazymorning.malu.ui.GlyphButton
import io.github.hazymorning.malu.ui.MainGlyphButton
import io.github.hazymorning.malu.ui.MoreMenu
import io.github.hazymorning.malu.ui.RenameQuestion
import io.github.hazymorning.malu.ui.StateMessage
import io.github.hazymorning.malu.ui.Toaster
import io.github.hazymorning.malu.ui.Toasts
import io.github.hazymorning.malu.ui.WishSheet
import io.github.hazymorning.malu.ui.copyToClipboard
import io.github.hazymorning.malu.ui.rememberToaster
import io.github.hazymorning.malu.ui.texts
import io.github.hazymorning.malu.ui.theme.Icons
import io.github.hazymorning.malu.ui.theme.MaluTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.minutes

/** [find] is what the user looked for in the list this comes from, and is looked for here too. */
@Composable
fun EditorScreen(graph: AppGraph, id: String, find: String? = null, onBack: () -> Unit, onWish: (Wish.About, String) -> Unit) {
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
        else -> key(id) { Editor(graph, block, find, onBack, onWish) }
    }
}

private enum class Asked { DISCARD, WISH, RENAME, LINE, PROBLEMS }

/**
 * Nothing here follows each key but what has to: the code keeps its place and its height while someone types, and on a phone
 * the preview takes its place instead of its room.
 */
@Composable
private fun Editor(graph: AppGraph, block: Block, find: String?, onBack: () -> Unit, onWish: (Wish.About, String) -> Unit) {
    val palette = MaluTheme.palette
    val toaster = rememberToaster()
    val resources = LocalResources.current
    val keyboard = LocalSoftwareKeyboardController.current
    val catalog by graph.catalog.catalog.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { graph.catalog.refreshIfOlderThan(1.minutes) }
    val field = rememberDraft(graph.drafts, block)
    val saved by rememberUpdatedState(block.content)
    val dirty by remember(field) { derivedStateOf { field.code != saved } }
    val search = rememberSearch(field, find)
    var asked by rememberSaveable { mutableStateOf<Asked?>(null) }

    val beside = LocalWindowInfo.current.containerDpSize.width > Sizes.sideBySide
    var preview by rememberSaveable { mutableStateOf(beside) }
    var picking by rememberSaveable { mutableStateOf(!beside && block.kind == BlockKind.MODULE) }
    // The page of the preview takes a while to build, so it stays once it is there.
    var previewed by remember { mutableStateOf(preview) }
    val leave = { if (dirty) asked = Asked.DISCARD else onBack() }
    val save = { graph.library.setContent(block.id, field.code) }
    BackHandler(enabled = dirty) { asked = Asked.DISCARD }
    BackHandler(enabled = preview && !beside) { preview = false }
    BackHandler(enabled = search.open, onBack = search::close)

    val checked by produceState(Checked("", emptyList()), field, catalog) {
        snapshotFlow { field.code }.collectLatest { code ->
            delay(LINT_DELAY)
            value = Checked(code, withContext(Dispatchers.Default) { Lint.check(block.kind, code, catalog) })
        }
    }
    val reported = remember { mutableStateListOf<Diagnostic>() }
    LaunchedEffect(field) { snapshotFlow { field.code }.collect { reported.clear() } }
    val problems = checked.problems + reported

    Column(Modifier.fillMaxSize().imePadding()) {
        if (search.open) {
            SearchHeader(
                search,
                onClose = {
                    search.close()
                    field.requestFocus()
                },
            )
        } else {
            EditorHeader(
                block = block,
                problems = problems,
                dirty = dirty,
                preview = preview,
                onProblems = { asked = Asked.PROBLEMS },
                onSearch = {
                    if (!beside) preview = false
                    search.open()
                },
                onPreview = {
                    keyboard?.hide()
                    preview = !preview
                    previewed = true
                },
                more = rememberMoreActions(block, field, toaster, onAsk = { asked = it }),
                onSave = save,
                onBack = leave,
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Row(Modifier.fillMaxSize().padding(horizontal = Spacing.edge), horizontalArrangement = Arrangement.spacedBy(Spacing.sibling)) {
                if (beside || !preview) {
                    Surface(
                        Modifier.weight(1f).fillMaxHeight(),
                        shape = MaterialTheme.shapes.large,
                        color = palette.surface,
                        shadowElevation = palette.cardElevation,
                    ) {
                        CodeEditor(field, block.kind, checked, search.found, placeholder = stringResource(block.kind.texts.placeholder), Modifier.fillMaxSize())
                    }
                }
                if (previewed) {
                    val host = rememberPreviewHost(
                        graph,
                        block.id,
                        onProblem = { problem -> if (reported.size < MAX_REPORTED && reported.none { it.argument == problem.argument }) reported += problem },
                        onPick = { place ->
                            if (!beside) preview = false
                            Structure(field.code, block.kind).startingAt(place)?.let(field::select)
                        },
                    )
                    if (preview) Preview(graph, host, block, field, picking, Modifier.weight(1f).fillMaxHeight())
                }
            }
            Toasts(toaster, Modifier.align(Alignment.BottomCenter))
        }
        Box(Modifier.navigationBarsPadding()) {
            when {
                search.open -> SearchBar(
                    search,
                    onReplacedAll = { count -> toaster.say(resources.getQuantityString(R.plurals.editor_replaced, count, count), undo = field::undo) },
                )
                !preview || beside -> KeyBar(field, block.kind, catalog)
                block.kind == BlockKind.MODULE -> PickBar(picking, onPicking = { picking = it })
            }
        }
    }

    val dismiss = { asked = null }
    when (asked) {
        Asked.DISCARD -> DiscardQuestion(
            onDiscard = {
                dismiss()
                field.replace(0, field.code.length, block.content)
                graph.drafts.remove(block.id)
                onBack()
            },
            onKeep = dismiss,
        )
        Asked.WISH -> WishSheet(
            graph.ai,
            block,
            onWish = { about, text ->
                // The AI gets the code as it is here, and its answer takes the place of just that.
                if (dirty) save()
                graph.drafts.remove(block.id)
                onWish(about, text)
            },
            onDismiss = dismiss,
        )
        Asked.RENAME -> RenameQuestion(graph.library, block, onDone = dismiss)
        Asked.LINE -> LineQuestion(
            last = field.lines,
            onLine = { line ->
                dismiss()
                if (!beside) preview = false
                field.select(TextRange(Lines.at(field.code, line).min))
            },
            onDismiss = dismiss,
        )
        Asked.PROBLEMS -> ProblemSheet(
            title = pluralStringResource(R.plurals.editor_problems, problems.size, problems.size),
            problems = problems,
            text = field.code,
            onPick = { problem ->
                dismiss()
                if (!beside) preview = false
                problem.rangeIn(field.code)?.let(field::select)
            },
            onDismiss = dismiss,
        )
        null -> Unit
    }
}

/**
 * The code of [block] as the user left it. The drafts hold every change, and when the app stops also the code as typed,
 * which may not be composed yet: a recreated activity or a new process takes the code from there.
 */
@Composable
private fun rememberDraft(drafts: DraftStore, block: Block): CodeField {
    val context = LocalContext.current
    fun field(selection: TextRange) = CodeField(context, drafts.get(block.id) ?: block.content, selection)
    // The state of a screen has no room for long code, so that it keeps only the selection.
    val saver = Saver<CodeField, IntArray>(
        save = { intArrayOf(it.selected.start, it.selected.end) },
        restore = { (start, end) -> field(TextRange(start, end)) },
    )
    val field = rememberSaveable(saver = saver) { field(TextRange.Zero) }
    fun keep(code: String) = if (code != block.content) drafts.put(block.id, code) else drafts.remove(block.id)
    LaunchedEffect(field, block.content) { snapshotFlow { field.code }.collect(::keep) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { keep(field.code) }
    return field
}

@Composable
private fun rememberMoreActions(block: Block, field: CodeField, toaster: Toaster, onAsk: (Asked) -> Unit): List<BlockAction> {
    val context = LocalContext.current
    return listOf(
        BlockAction(R.string.wish_with_ai, Icons.Chat) { onAsk(Asked.WISH) },
        BlockAction(R.string.editor_go_to_line, Icons.Code) { onAsk(Asked.LINE) },
        BlockAction(R.string.editor_copy, Icons.Copy) {
            val copied = copyToClipboard(context, block.name, field.code)
            // From Android 13 on, the system shows what was copied.
            when {
                !copied -> toaster.say(R.string.copy_failed)
                Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU -> toaster.say(R.string.editor_copied)
            }
        },
        BlockAction(R.string.action_rename, Icons.Title) { onAsk(Asked.RENAME) },
    )
}

@Composable
private fun EditorHeader(
    block: Block,
    problems: List<Diagnostic>,
    dirty: Boolean,
    preview: Boolean,
    onProblems: () -> Unit,
    onSearch: () -> Unit,
    onPreview: () -> Unit,
    more: List<BlockAction>,
    onSave: () -> Unit,
    onBack: () -> Unit,
) {
    val palette = MaluTheme.palette
    Row(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = Spacing.edge, vertical = Spacing.aroundBar)
            .heightIn(min = Sizes.bar),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlyphButton(Icons.Back, stringResource(R.string.action_back), onBack, color = palette.ink)
        Column(
            Modifier
                .weight(1f)
                .then(if (problems.isEmpty()) Modifier else Modifier.clickable(onClick = onProblems))
                .padding(horizontal = Spacing.afterControl, vertical = Spacing.reach),
        ) {
            Text(block.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // Problems come and go while someone types, so they show where the code does not move for them.
            Text(
                if (problems.isEmpty()) stringResource(block.kind.texts.singular) else pluralStringResource(R.plurals.editor_problems, problems.size, problems.size),
                style = MaterialTheme.typography.bodyMedium,
                color = when {
                    problems.isEmpty() -> palette.inkMuted
                    problems.any { it.severity == Severity.ERROR } -> palette.danger
                    else -> palette.warning
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        GlyphButton(Icons.Search, stringResource(R.string.editor_search), onSearch, Modifier.testTag("open-search"), color = palette.ink)
        GlyphButton(
            if (preview) Icons.Code else Icons.Show,
            stringResource(if (preview) R.string.editor_show_code else R.string.editor_preview),
            onPreview,
            Modifier.testTag("preview"),
            color = palette.ink,
        )
        MoreMenu(stringResource(R.string.block_more, block.name), more, color = palette.ink)
        MainGlyphButton(Icons.Check, stringResource(if (dirty) R.string.action_save else R.string.action_saved), onSave, Modifier.testTag("save"), enabled = dirty)
    }
}

private const val LINT_DELAY = 500L
private const val MAX_REPORTED = 20
