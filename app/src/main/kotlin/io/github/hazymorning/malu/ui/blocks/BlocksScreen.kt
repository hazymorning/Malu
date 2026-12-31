package io.github.hazymorning.malu.ui.blocks

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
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
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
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
import io.github.hazymorning.malu.data.Wish
import io.github.hazymorning.malu.ui.BandRow
import io.github.hazymorning.malu.ui.BlockAction
import io.github.hazymorning.malu.ui.Field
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
import io.github.hazymorning.malu.ui.WishSheet
import io.github.hazymorning.malu.ui.cards.AddCard
import io.github.hazymorning.malu.ui.cards.CardKind
import io.github.hazymorning.malu.ui.editor.placesOf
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
fun BlocksScreen(
    graph: AppGraph,
    kind: BlockKind,
    onBack: () -> Unit,
    onOpen: (id: String, find: String?) -> Unit,
    onDevice: (CardKind) -> Unit,
    onWish: (Wish.About, String) -> Unit,
) {
    val toaster = rememberToaster()
    val keyboard = LocalSoftwareKeyboardController.current
    val ready by graph.ready.collectAsStateWithLifecycle()
    val library by graph.library.library.collectAsStateWithLifecycle()
    val loadFailed by graph.library.loadFailed.collectAsStateWithLifecycle()
    val catalog by graph.catalog.catalog.collectAsStateWithLifecycle()
    val texts = kind.texts
    val blocks = library.of(kind)
    val query = rememberTextFieldState()
    val typed = query.text.toString().trim()
    val hits by produceState<Map<String, Int>?>(null, blocks, typed) {
        value = if (typed.isEmpty()) null else withContext(Dispatchers.Default) { hitsOf(typed, blocks) }
    }
    val shown = hits?.keys?.mapNotNull { library[it] } ?: blocks
    val listState = rememberLazyListState()
    val reorder = rememberReorderState(listState, blocks.map { it.id }) { from, to -> graph.library.move(kind, from, to) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var asking by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }
    var wishing by rememberSaveable { mutableStateOf<String?>(null) }
    val import = rememberImport(graph, toaster)
    val actionsFor = rememberBlockActions(graph, kind, toaster, onWish = { wishing = it }, onRename = { renaming = it })

    val statuses by produceState(emptyMap<String, BlockStatus>(), blocks, catalog) {
        value = withContext(Dispatchers.Default) { blocks.associate { it.id to statusOf(it, catalog) } }
    }

    ListPage(
        toaster = toaster,
        modifier = Modifier.imePadding(),
        state = listState,
        head = {
            PageHeader(stringResource(texts.plural), onBack, hint = stringResource(texts.description))
            if (blocks.size > AT_A_GLANCE) {
                Field(
                    state = query,
                    label = stringResource(R.string.card_search),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Search),
                    onKeyboardAction = { keyboard?.hide() },
                    modifier = Modifier.testTag("find-block"),
                )
            }
            // What is found takes the place of these, right below the search and above the keyboard.
            if (hits == null) {
                SettingsGroup {
                    if (ready && kind == BlockKind.STYLE && !MaluStyle.isOn(library)) {
                        band { MaluStyleRow(graph, library, toaster) }
                    } else if (ready && MaluStyle.missingMusic(library).any { it.kind == kind }) {
                        band { MusicPartsRow(graph, toaster) }
                    }
                    if (texts.asking != null) {
                        band {
                            BandRow(title = stringResource(R.string.wish_create), glyph = Icons.Chat, onClick = { asking = true }, modifier = Modifier.testTag("with-ai"))
                        }
                    }
                    band {
                        BandRow(title = stringResource(texts.create), glyph = Icons.Add, onClick = { creating = true }, modifier = Modifier.testTag("new-block"))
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
            }
        },
    ) {
        when {
            !ready -> section("loading") {
                val loading = stringResource(R.string.library_loading)
                Box(Modifier.fillMaxWidth().semantics { contentDescription = loading }, contentAlignment = Alignment.Center) { LargeSpinner() }
            }
            blocks.isEmpty() -> section("empty") { Note(stringResource(texts.empty)) }
            shown.isEmpty() -> section("none") { Note(stringResource(R.string.editor_found_none)) }
            else -> {
                groupGap()
                itemsIndexed(shown, key = { _, block -> block.id }) { index, block ->
                    val inCode = hits?.get(block.id) ?: 0
                    val dragging = reorder.dragging == block.id
                    val status = statuses[block.id]
                    LazyBand(
                        index = index,
                        count = shown.size,
                        modifier = Modifier
                            .then(if (dragging) Modifier.zIndex(1f) else Modifier.animateItem())
                            .graphicsLayer { translationY = if (dragging) reorder.offset else 0f },
                    ) {
                        BlockRow(
                            block = block,
                            status = if (inCode > 0) BlockStatus(uses = pluralStringResource(R.plurals.block_hits, inCode, inCode)) else status,
                            reorder = reorder.takeIf { hits == null },
                            moveActions = if (hits != null) {
                                emptyList()
                            } else {
                                listOf(
                                    BlockAction(R.string.block_move_up, Icons.MoveUp, enabled = index > 0) { graph.library.move(kind, index, index - 1) },
                                    BlockAction(R.string.block_move_down, Icons.MoveDown, enabled = index < blocks.lastIndex) {
                                        graph.library.move(kind, index, index + 1)
                                    },
                                )
                            },
                            actions = actionsFor(block, status?.outdated == true),
                            onOpen = { onOpen(block.id, typed.takeIf { inCode > 0 }) },
                        )
                    }
                }
            }
        }
    }

    if (creating && kind == BlockKind.MODULE) {
        val done = { creating = false }
        AddCard(
            graph,
            toaster,
            after = null,
            view = null,
            onWish = {
                done()
                onWish(Wish.About.NewCard(), it)
            },
            onDevice = { chosen ->
                done()
                onDevice(chosen)
            },
            onAdded = { done() },
            onOwn = { card ->
                done()
                onOpen(card.id, null)
            },
            onDismiss = done,
        )
    } else if (creating) {
        val starter = stringResource(texts.starter)
        NameQuestion(
            title = stringResource(texts.create),
            confirm = stringResource(R.string.action_create),
            initial = stringResource(texts.defaultName, blocks.size + 1),
            onConfirm = { name ->
                creating = false
                onOpen(graph.library.add(kind, name, starter).id, null)
            },
            onDismiss = { creating = false },
        )
    }
    if (asking && texts.asking != null) {
        WishSheet(graph.ai, texts.asking, { onWish(Wish.About.Dashboard(), it) }, onDismiss = { asking = false })
    }
    renaming?.let { library[it] }?.let { block -> RenameQuestion(graph.library, block, onDone = { renaming = null }) }
    wishing?.let { library[it] }?.let { block -> WishSheet(graph.ai, block, onWish, onDismiss = { wishing = null }) }
}

/** The blocks whose name holds [typed], then those where only the code does, each with how often the code does. */
private fun hitsOf(typed: String, blocks: List<Block>): Map<String, Int> {
    val (named, others) = blocks.partition { it.name.contains(typed, ignoreCase = true) }
    fun inCode(among: List<Block>) = among.associate { it.id to placesOf(typed, it.content, exact = false).size }
    return inCode(named) + inCode(others).filterValues { it > 0 }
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
    onWish: (id: String) -> Unit,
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
            BlockAction(R.string.wish_with_ai, Icons.Chat) { onWish(block.id) },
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

/** The most blocks someone finds without looking for them. */
private const val AT_A_GLANCE = 8
