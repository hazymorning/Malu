package io.github.hazymorning.malu.ui.blocks

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.content.Cards
import io.github.hazymorning.malu.content.MaluStyle
import io.github.hazymorning.malu.content.Transfer
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.Catalog
import io.github.hazymorning.malu.ui.BandRow
import io.github.hazymorning.malu.ui.BlockAction
import io.github.hazymorning.malu.ui.LargeSpinner
import io.github.hazymorning.malu.ui.LazyBand
import io.github.hazymorning.malu.ui.ListPage
import io.github.hazymorning.malu.ui.MaluStyleRow
import io.github.hazymorning.malu.ui.NameQuestion
import io.github.hazymorning.malu.ui.Note
import io.github.hazymorning.malu.ui.NoticeBand
import io.github.hazymorning.malu.ui.PageHeader
import io.github.hazymorning.malu.ui.RenameQuestion
import io.github.hazymorning.malu.ui.SettingsGroup
import io.github.hazymorning.malu.ui.Toaster
import io.github.hazymorning.malu.ui.groupGap
import io.github.hazymorning.malu.ui.rememberFileSaver
import io.github.hazymorning.malu.ui.rememberImport
import io.github.hazymorning.malu.ui.rememberToaster
import io.github.hazymorning.malu.ui.section
import io.github.hazymorning.malu.ui.shareFile
import io.github.hazymorning.malu.ui.texts
import io.github.hazymorning.malu.ui.theme.Icons
import io.github.hazymorning.malu.web.EntityRefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.OutputStream

@Composable
fun BlocksScreen(graph: AppGraph, kind: BlockKind, onBack: () -> Unit, onOpen: (String) -> Unit, onAddCard: () -> Unit) {
    val toaster = rememberToaster()
    val ready by graph.ready.collectAsStateWithLifecycle()
    val library by graph.library.library.collectAsStateWithLifecycle()
    val loadFailed by graph.library.loadFailed.collectAsStateWithLifecycle()
    val catalog by graph.catalog.catalog.collectAsStateWithLifecycle()
    val texts = kind.texts
    val blocks = library.of(kind)
    val listState = rememberLazyListState()
    val reorder = rememberReorderState(listState, blocks.map { it.id }) { from, to -> graph.library.move(kind, from, to) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }
    val import = rememberImport(graph, toaster)
    val actionsFor = rememberBlockActions(graph, kind, toaster, onRename = { renaming = it })

    val statuses by produceState(emptyMap<String, BlockStatus>(), blocks, catalog) {
        value = withContext(Dispatchers.Default) { blocks.associate { it.id to statusOf(it, catalog) } }
    }

    ListPage(
        toaster = toaster,
        state = listState,
        head = {
            PageHeader(stringResource(texts.plural), onBack, hint = stringResource(texts.description))
            SettingsGroup {
                if (ready && kind == BlockKind.STYLE && !MaluStyle.isOn(library)) {
                    band { MaluStyleRow(graph, library, toaster) }
                } else if (ready && MaluStyle.missingMusic(library).any { it.kind == kind }) {
                    band { MusicPartsRow(graph, toaster) }
                }
                band {
                    BandRow(
                        title = stringResource(texts.create),
                        glyph = Icons.Add,
                        onClick = { if (kind == BlockKind.MODULE) onAddCard() else creating = true },
                        modifier = Modifier.testTag("new-block"),
                    )
                }
                band { BandRow(title = stringResource(R.string.import_file), glyph = Icons.Upload, onClick = import) }
            }
            if (loadFailed) {
                NoticeBand(
                    title = stringResource(R.string.library_unreadable),
                    message = stringResource(R.string.library_unreadable_message),
                    actions = listOf(
                        stringResource(R.string.import_backup_title) to import,
                        stringResource(R.string.action_dismiss) to graph.library::dismissLoadFailure,
                    ),
                )
            }
        },
    ) {
        when {
            !ready -> section("loading") {
                val loading = stringResource(R.string.library_loading)
                Box(Modifier.fillMaxWidth().semantics { contentDescription = loading }, contentAlignment = Alignment.Center) { LargeSpinner() }
            }
            blocks.isEmpty() -> section("empty") { Note(stringResource(texts.empty)) }
            else -> {
                groupGap()
                itemsIndexed(blocks, key = { _, block -> block.id }) { index, block ->
                    val dragging = reorder.dragging == block.id
                    val status = statuses[block.id]
                    LazyBand(
                        index = index,
                        count = blocks.size,
                        modifier = Modifier
                            .then(if (dragging) Modifier.zIndex(1f) else Modifier.animateItem())
                            .graphicsLayer { translationY = if (dragging) reorder.offset else 0f },
                    ) {
                        BlockRow(
                            block = block,
                            status = status,
                            reorder = reorder,
                            moveActions = listOf(
                                BlockAction(R.string.block_move_up, Icons.MoveUp, enabled = index > 0) { graph.library.move(kind, index, index - 1) },
                                BlockAction(R.string.block_move_down, Icons.MoveDown, enabled = index < blocks.lastIndex) {
                                    graph.library.move(kind, index, index + 1)
                                },
                            ),
                            actions = actionsFor(block, status?.outdated == true),
                            onOpen = { onOpen(block.id) },
                        )
                    }
                }
            }
        }
    }

    if (creating) {
        val starter = stringResource(texts.starter)
        NameQuestion(
            title = stringResource(texts.create),
            confirm = stringResource(R.string.action_create),
            initial = stringResource(texts.defaultName, blocks.size + 1),
            onConfirm = { name ->
                creating = false
                onOpen(graph.library.add(kind, name, starter).id)
            },
            onDismiss = { creating = false },
        )
    }
    renaming?.let { library[it] }?.let { block -> RenameQuestion(graph.library, block, onDone = { renaming = null }) }
}

@Composable
private fun MusicPartsRow(graph: AppGraph, toaster: Toaster) {
    val context = LocalContext.current
    BandRow(
        title = stringResource(R.string.card_music_add),
        glyph = Icons.Palette,
        onClick = {
            val texts = Cards.Texts(context)
            graph.library.update { MaluStyle.added(it, MaluStyle.missingMusic(it), texts) }
            toaster.say(R.string.card_music_added)
        },
        modifier = Modifier.testTag("music-parts"),
    )
}

@Composable
private fun rememberBlockActions(
    graph: AppGraph,
    kind: BlockKind,
    toaster: Toaster,
    onRename: (id: String) -> Unit,
): (block: Block, outdated: Boolean) -> List<BlockAction> {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val library = graph.library
    // Android may end the app while the user looks for a place to save to.
    var exporting by rememberSaveable { mutableStateOf<String?>(null) }
    val save = rememberFileSaver(toaster, kind.mimeType, R.string.file_saved) {
        exporting?.let { library.library.value[it] }.also { exporting = null }?.let(::contentOf)
    }
    return { block, outdated ->
        val updates = listOf(
            // The release replaces the user's changes, which an undo brings back.
            BlockAction(R.string.block_update_take, Icons.Refresh) {
                val texts = Cards.Texts(context)
                toaster.say(R.string.block_update_taken, block.name, undo = library.change { MaluStyle.taken(it, block, texts) })
            },
            // The changes stay, and the notice goes until the next release.
            BlockAction(R.string.block_update_keep, Icons.Check) {
                library.edit(block.id, MaluStyle::kept)
                toaster.say(R.string.block_update_kept, block.name)
            },
        )
        val commonActions = listOf(
            BlockAction(block.toggleLabel, block.toggleGlyph) { library.setEnabled(block.id, !block.enabled) },
            BlockAction(R.string.action_rename, Icons.Title) { onRename(block.id) },
            BlockAction(R.string.block_duplicate, Icons.Copy) { library.duplicate(block.id, resources.getString(R.string.block_copy_name, block.name)) },
            BlockAction(R.string.block_export, Icons.Download) {
                exporting = block.id
                save(Transfer.fileName(block))
            },
            BlockAction(R.string.block_share, Icons.Share) {
                scope.launch { shareFile(context, toaster, Transfer.fileName(block), kind.mimeType, contentOf(block)) }
            },
            BlockAction(R.string.action_delete, Icons.Delete) {
                library.delete(block.id)?.let { removed -> toaster.say(R.string.block_deleted, block.name, undo = { library.restore(removed) }) }
            },
        )
        if (outdated) updates + commonActions else commonActions
    }
}

private fun contentOf(block: Block): (OutputStream) -> Unit = { it.write(block.content.encodeToByteArray()) }

internal class BlockStatus(@StringRes val text: Int? = null, val uses: String? = null, val outdated: Boolean = false)

private fun statusOf(block: Block, catalog: Catalog?): BlockStatus {
    val state = MaluStyle.stateOf(block)
    val outdated = state == MaluStyle.State.OUTDATED
    val module = block.kind == BlockKind.MODULE
    return when {
        !block.enabled -> BlockStatus(if (module) R.string.block_hidden else R.string.block_off, outdated = outdated)
        outdated -> BlockStatus(R.string.block_update_available, outdated = true)
        module && MaluStyle.isSprite(block.content) -> BlockStatus(R.string.cards_sprite_line)
        module -> BlockStatus(uses = EntityRefs.namesInModule(block.content, catalog))
        state == MaluStyle.State.CHANGED -> BlockStatus(R.string.block_part_changed)
        state == MaluStyle.State.CURRENT -> BlockStatus(R.string.block_part_current)
        else -> BlockStatus()
    }
}

private val Block.toggleLabel: Int
    get() = when {
        kind == BlockKind.MODULE -> if (enabled) R.string.module_hide else R.string.module_show
        else -> if (enabled) R.string.block_turn_off else R.string.block_turn_on
    }

private val Block.toggleGlyph: ImageVector
    get() = when {
        kind == BlockKind.MODULE -> if (enabled) Icons.Hide else Icons.Show
        else -> if (enabled) Icons.TurnOff else Icons.TurnOn
    }
