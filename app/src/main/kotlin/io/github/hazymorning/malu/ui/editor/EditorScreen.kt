package io.github.hazymorning.malu.ui.editor

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.DraftStore
import io.github.hazymorning.malu.design.Sizes
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.DiscardQuestion
import io.github.hazymorning.malu.ui.GlyphButton
import io.github.hazymorning.malu.ui.RenameQuestion
import io.github.hazymorning.malu.ui.SaveBar
import io.github.hazymorning.malu.ui.StateMessage
import io.github.hazymorning.malu.ui.Toaster
import io.github.hazymorning.malu.ui.Toasts
import io.github.hazymorning.malu.ui.copyToClipboard
import io.github.hazymorning.malu.ui.rememberToaster
import io.github.hazymorning.malu.ui.texts
import io.github.hazymorning.malu.ui.theme.Icons
import io.github.hazymorning.malu.ui.theme.MaluTheme
import io.github.hazymorning.malu.ui.theme.Motion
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

@Composable
private fun Editor(graph: AppGraph, block: Block, onBack: () -> Unit) {
    val palette = MaluTheme.palette
    val toaster = rememberToaster()
    val catalog by graph.catalog.catalog.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { graph.catalog.refreshIfOlderThan(1.minutes) }
    val field = rememberDraft(graph.drafts, block)
    val text = field.code
    val dirty = text != block.content
    var discarding by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var showPreview by rememberSaveable { mutableStateOf(true) }
    BackHandler(enabled = dirty) { discarding = true }

    val checked by produceState(Checked("", emptyList()), text, catalog) {
        delay(LINT_DELAY)
        value = Checked(text, withContext(Dispatchers.Default) { Lint.check(block.kind, text, catalog) })
    }
    val reported = remember { mutableStateListOf<Diagnostic>() }
    val host = rememberPreviewHost(graph, block.id) { problem ->
        if (reported.size < MAX_REPORTED && reported.none { it.argument == problem.argument }) reported += problem
    }
    LaunchedEffect(text) { reported.clear() }

    Column(Modifier.fillMaxSize().imePadding()) {
        EditorHeader(
            block = block,
            field = field,
            toaster = toaster,
            showPreview = showPreview,
            onShowPreview = { showPreview = it },
            onRename = { renaming = true },
            onBack = { if (dirty) discarding = true else onBack() },
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            CodeAndPreview(
                showPreview = showPreview,
                code = { modifier ->
                    Surface(modifier, shape = MaterialTheme.shapes.large, color = palette.surface, shadowElevation = palette.cardElevation) {
                        CodeEditor(field, block.kind, checked, placeholder = stringResource(block.kind.texts.placeholder), Modifier.fillMaxSize())
                    }
                },
                preview = { modifier -> Preview(graph, host, block.copy(content = text), modifier) },
            )
            Toasts(toaster, Modifier.align(Alignment.BottomCenter))
        }
        ProblemBar(checked.problems + reported, text, onPick = { problem -> problem.rangeIn(field.code)?.let(field::select) })
        SuggestionBar(field, block.kind, catalog)
        SaveBar(dirty, onSave = { graph.library.setContent(block.id, field.code) }, Modifier.navigationBarsPadding())
    }

    if (discarding) {
        DiscardQuestion(
            onDiscard = {
                discarding = false
                field.replace(0, field.code.length, block.content)
                graph.drafts.remove(block.id)
                onBack()
            },
            onKeep = { discarding = false },
        )
    }
    if (renaming) RenameQuestion(graph.library, block, onDone = { renaming = false })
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
    fun keep() {
        val code = field.code
        if (code != block.content) drafts.put(block.id, code) else drafts.remove(block.id)
    }
    LaunchedEffect(field.code, block.content) { keep() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { keep() }
    return field
}

@Composable
private fun EditorHeader(
    block: Block,
    field: CodeField,
    toaster: Toaster,
    showPreview: Boolean,
    onShowPreview: (Boolean) -> Unit,
    onRename: () -> Unit,
    onBack: () -> Unit,
) {
    val palette = MaluTheme.palette
    val context = LocalContext.current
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
                .clickable(onClickLabel = stringResource(R.string.action_rename), onClick = onRename)
                .padding(horizontal = Spacing.afterControl, vertical = Spacing.reach),
        ) {
            Text(block.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(stringResource(block.kind.texts.singular), style = MaterialTheme.typography.bodyMedium, color = palette.inkMuted)
        }
        GlyphButton(
            Icons.Copy,
            stringResource(R.string.editor_copy),
            onClick = {
                val copied = copyToClipboard(context, block.name, field.code)
                // From Android 13 on, the system shows what was copied.
                when {
                    !copied -> toaster.say(R.string.copy_failed)
                    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU -> toaster.say(R.string.editor_copied)
                }
            },
            color = palette.ink,
        )
        GlyphButton(Icons.Undo, stringResource(R.string.action_undo), field::undo, color = palette.ink, enabled = field.canUndo)
        GlyphButton(Icons.Redo, stringResource(R.string.editor_redo), field::redo, color = palette.ink, enabled = field.canRedo)
        IconToggleButton(checked = showPreview, onCheckedChange = onShowPreview) {
            Icon(
                Icons.Show,
                contentDescription = stringResource(R.string.editor_preview),
                tint = if (showPreview) palette.accent else palette.inkFaint,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CodeAndPreview(showPreview: Boolean, code: @Composable (Modifier) -> Unit, preview: @Composable (Modifier) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val previewHeight = maxHeight * PREVIEW_SHARE
        if (maxWidth > Sizes.sideBySide) {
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
    }
}

private const val LINT_DELAY = 250L
private const val MAX_REPORTED = 20
private const val PREVIEW_SHARE = 0.42f
