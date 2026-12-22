package io.github.hazymorning.malu.ui.blocks

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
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
import io.github.hazymorning.malu.design.Elevation
import io.github.hazymorning.malu.design.Sizes
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.BandRow
import io.github.hazymorning.malu.ui.LazyBand
import io.github.hazymorning.malu.ui.NameQuestion
import io.github.hazymorning.malu.ui.NoticeBand
import io.github.hazymorning.malu.ui.PageHeader
import io.github.hazymorning.malu.ui.RowIconButton
import io.github.hazymorning.malu.ui.SettingsGroup
import io.github.hazymorning.malu.ui.Toasts
import io.github.hazymorning.malu.ui.bandShape
import io.github.hazymorning.malu.ui.dashboard.usesOf
import io.github.hazymorning.malu.ui.groupGap
import io.github.hazymorning.malu.ui.open
import io.github.hazymorning.malu.ui.rememberToaster
import io.github.hazymorning.malu.ui.settings.BackupQuestion
import io.github.hazymorning.malu.ui.settings.rememberTransfer
import io.github.hazymorning.malu.ui.settings.title
import io.github.hazymorning.malu.ui.succeeds
import io.github.hazymorning.malu.ui.theme.Icons
import io.github.hazymorning.malu.ui.theme.MaluTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun BlocksScreen(graph: AppGraph, kind: BlockKind, onBack: () -> Unit, onOpen: (String) -> Unit, onAddCard: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val palette = MaluTheme.palette
    val scope = rememberCoroutineScope()
    val toaster = rememberToaster()
    val ready by graph.ready.collectAsStateWithLifecycle()
    val library by graph.library.library.collectAsStateWithLifecycle()
    val loadFailed by graph.library.loadFailed.collectAsStateWithLifecycle()
    val catalog by graph.catalog.catalog.collectAsStateWithLifecycle()
    val blocks = library.of(kind)
    val listState = rememberLazyListState()
    val reorder = rememberReorderState(listState, blocks.map { it.id }) { from, to -> graph.library.move(kind, from, to) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }
    var exporting by rememberSaveable { mutableStateOf<String?>(null) }

    val transfer = rememberTransfer(graph, toaster)
    val exportFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(kind.mimeType)) { uri ->
        val block = exporting?.let { graph.library.library.value[it] }
        exporting = null
        if (uri != null && block != null) {
            scope.launch {
                val saved = succeeds { Transfer.write(context, uri) { it.write(block.content.encodeToByteArray()) } }
                toaster.say(resources.getString(if (saved) R.string.file_saved else R.string.file_write_failed))
            }
        }
    }

    fun create() {
        if (kind == BlockKind.MODULE) onAddCard() else creating = true
    }

    // What a row says reads its whole block, so it is worked out away from the main thread.
    val lines by produceState(emptyMap<String, Line>(), blocks, catalog) {
        value = withContext(Dispatchers.Default) { blocks.associate { it.id to lineOf(it, catalog) } }
    }
    val offerMaluStyle = ready && kind == BlockKind.STYLE && !MaluStyle.isOn(library)
    val offerMusic = ready && !offerMaluStyle && MaluStyle.missingMusic(library).any { it.kind == kind }

    fun addMusic() {
        val texts = Cards.Texts(context)
        graph.library.update { MaluStyle.added(it, MaluStyle.missingMusic(it), texts) }
        toaster.say(resources.getString(R.string.card_music_added))
    }

    // A part of the Malu style the user changed, of which the app has a newer release: the release replaces the changes,
    // which an undo brings back, or the changes stay and the notice goes until the next release.
    fun takeUpdate(block: Block) {
        val former = library.blocks
        val texts = Cards.Texts(context)
        graph.library.update { MaluStyle.taken(it, block, texts) }
        toaster.say(resources.getString(R.string.block_update_taken, block.name), undo = { graph.library.update { it.copy(blocks = former) } })
    }

    fun keepOwn(block: Block) {
        graph.library.edit(block.id, MaluStyle::kept)
        toaster.say(resources.getString(R.string.block_update_kept, block.name))
    }

    fun delete(block: Block) {
        val removed = graph.library.delete(block.id) ?: return
        toaster.say(resources.getString(R.string.block_deleted, block.name), undo = { graph.library.restore(removed) })
    }

    fun share(block: Block) {
        scope.launch {
            val shared = succeeds {
                context.startActivity(Transfer.shareIntent(context, Transfer.fileName(block), kind.mimeType) { it.write(block.content.encodeToByteArray()) })
            }
            if (!shared) toaster.say(resources.getString(R.string.share_failed))
        }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
            contentPadding = PaddingValues(start = Spacing.edge, end = Spacing.edge, bottom = Spacing.foot),
        ) {
            item(key = "header") {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.section)) {
                    PageHeader(stringResource(kind.title), onBack, hint = stringResource(kind.description))
                    SettingsGroup {
                        if (offerMaluStyle) band { MaluStyleRow(graph, library, toaster) }
                        if (offerMusic) {
                            band {
                                BandRow(
                                    title = stringResource(R.string.card_music_add),
                                    glyph = Icons.Palette,
                                    onClick = ::addMusic,
                                    modifier = Modifier.testTag("music-parts"),
                                )
                            }
                        }
                        band {
                            BandRow(
                                title = stringResource(kind.create),
                                glyph = Icons.Add,
                                onClick = ::create,
                                modifier = Modifier.testTag("new-block"),
                            )
                        }
                        band { BandRow(title = stringResource(R.string.import_file), glyph = Icons.Upload, onClick = transfer::pick) }
                    }
                    if (loadFailed) {
                        NoticeBand(
                            title = stringResource(R.string.library_unreadable),
                            message = stringResource(R.string.library_unreadable_message),
                            actions = listOf(
                                stringResource(R.string.import_backup_title) to transfer::pick,
                                stringResource(R.string.action_dismiss) to graph.library::dismissLoadFailure,
                            ),
                        )
                    }
                }
            }
            when {
                !ready -> item(key = "loading") {
                    val loading = stringResource(R.string.library_loading)
                    Column(Modifier.fillMaxWidth()) {
                        Spacer(Modifier.height(Spacing.section))
                        Box(Modifier.fillMaxWidth().semantics { contentDescription = loading }, contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(
                                color = palette.accent,
                                strokeWidth = Sizes.strokeLarge,
                                modifier = Modifier.size(Sizes.spinnerLarge),
                            )
                        }
                    }
                }
                blocks.isEmpty() -> item(key = "empty") {
                    Column(Modifier.fillMaxWidth()) {
                        Spacer(Modifier.height(Spacing.section))
                        Text(
                            stringResource(kind.emptyTitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.inkMuted,
                            modifier = Modifier.padding(horizontal = Spacing.inset),
                        )
                    }
                }
                else -> {
                    groupGap()
                    itemsIndexed(blocks, key = { _, block -> block.id }) { index, block ->
                        val dragging = reorder.dragging == block.id
                        LazyBand(
                            index = index,
                            count = blocks.size,
                            modifier = Modifier
                                .then(if (dragging) Modifier.zIndex(1f) else Modifier.animateItem())
                                .graphicsLayer { translationY = if (dragging) reorder.offset else 0f },
                        ) {
                            val line = lines[block.id]
                            BlockRow(
                                block = block,
                                line = line?.text?.let { stringResource(it) } ?: line?.uses,
                                lineLines = if (line?.uses != null) 1 else Int.MAX_VALUE,
                                dragging = dragging,
                                onDragStart = { reorder.start(block.id) },
                                onDrag = reorder::drag,
                                onDragEnd = reorder::end,
                                canMoveUp = index > 0,
                                canMoveDown = index < blocks.lastIndex,
                                onMove = { by -> graph.library.move(kind, index, index + by) },
                                onOpen = { onOpen(block.id) },
                                onToggle = { graph.library.setEnabled(block.id, !block.enabled) },
                                onRename = { renaming = block.id },
                                onDuplicate = {
                                    graph.library.duplicate(block.id, resources.getString(R.string.block_copy_name, block.name))
                                },
                                onExport = {
                                    exporting = block.id
                                    exportFile.open(Transfer.fileName(block), toaster, resources)
                                },
                                onShare = { share(block) },
                                onDelete = { delete(block) },
                                onTakeUpdate = if (line?.outdated == true) ({ takeUpdate(block) }) else null,
                                onKeepOwn = if (line?.outdated == true) ({ keepOwn(block) }) else null,
                            )
                        }
                    }
                }
            }
        }
        Toasts(toaster, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }

    if (creating) {
        NameQuestion(
            title = stringResource(kind.create),
            confirm = stringResource(R.string.action_create),
            initial = stringResource(kind.defaultName, blocks.size + 1),
            onConfirm = { name ->
                creating = false
                onOpen(graph.library.add(kind, name, resources.getString(kind.starter)).id)
            },
            onDismiss = { creating = false },
        )
    }
    renaming?.let { library[it] }?.let { block ->
        NameQuestion(
            title = stringResource(R.string.block_rename),
            confirm = stringResource(R.string.action_rename),
            initial = block.name,
            onConfirm = { name ->
                renaming = null
                graph.library.rename(block.id, name)
            },
            onDismiss = { renaming = null },
        )
    }

    BackupQuestion(transfer, graph, toaster)
}

/** What a row says under its block's name: a [text] of the app or the devices the block [uses]. */
private class Line(@StringRes val text: Int? = null, val uses: String? = null, val outdated: Boolean = false)

private fun lineOf(block: Block, catalog: Catalog?): Line {
    val state = MaluStyle.stateOf(block)
    val outdated = state == MaluStyle.State.OUTDATED
    val module = block.kind == BlockKind.MODULE
    return when {
        !block.enabled -> Line(if (module) R.string.block_hidden else R.string.block_off, outdated = outdated)
        outdated -> Line(R.string.block_update_available, outdated = true)
        module && MaluStyle.isSprite(block.content) -> Line(R.string.cards_sprite_line)
        module -> Line(uses = usesOf(block, catalog))
        state == MaluStyle.State.CHANGED -> Line(R.string.block_part_changed)
        state == MaluStyle.State.CURRENT -> Line(R.string.block_part_current)
        else -> Line()
    }
}

/** Something to do with a block, offered both in its menu and to accessibility services. */
private class RowAction(val label: String, val icon: ImageVector, val run: () -> Unit)

@Composable
private fun BlockRow(
    block: Block,
    line: String?,
    lineLines: Int,
    dragging: Boolean,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMove: (Int) -> Unit,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onExport: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onTakeUpdate: (() -> Unit)?,
    onKeepOwn: (() -> Unit)?,
) {
    val palette = MaluTheme.palette
    var menu by remember { mutableStateOf(false) }
    val moveUp = stringResource(R.string.block_move_up)
    val moveDown = stringResource(R.string.block_move_down)
    val actions = listOfNotNull(
        onTakeUpdate?.let { RowAction(stringResource(R.string.block_update_take), Icons.Refresh, it) },
        onKeepOwn?.let { RowAction(stringResource(R.string.block_update_keep), Icons.Check, it) },
        RowAction(stringResource(block.toggleLabel), block.toggleIcon, onToggle),
        RowAction(stringResource(R.string.block_rename), Icons.Title, onRename),
        RowAction(stringResource(R.string.block_duplicate), Icons.Copy, onDuplicate),
        RowAction(stringResource(R.string.block_export), Icons.Download, onExport),
        RowAction(stringResource(R.string.block_share), Icons.Share, onShare),
        RowAction(stringResource(R.string.action_delete), Icons.Delete, onDelete),
    )
    val shape = bandShape()
    BandRow(
        title = block.name,
        titleLines = 2,
        state = line,
        stateLines = lineLines,
        onClick = onOpen,
        actions = buildList {
            if (canMoveUp) add(CustomAccessibilityAction(moveUp) { onMove(-1); true })
            if (canMoveDown) add(CustomAccessibilityAction(moveDown) { onMove(1); true })
            actions.forEach { action -> add(CustomAccessibilityAction(action.label) { action.run(); true }) }
        },
        leadingControl = {
            val handle = Modifier.pointerInput(block.id) {
                detectVerticalDragGestures(
                    onDragStart = { onDragStart() },
                    onDragEnd = onDragEnd,
                    onDragCancel = onDragEnd,
                    onVerticalDrag = { change, amount ->
                        change.consume()
                        onDrag(amount)
                    },
                )
            }
            Box(handle.size(Sizes.touch), contentAlignment = Alignment.Center) {
                Icon(Icons.DragHandle, contentDescription = null, tint = palette.inkFaint, modifier = Modifier.size(Sizes.glyph))
            }
        },
        trailingControl = {
            Box {
                RowIconButton(Icons.More, stringResource(R.string.block_more, block.name)) { menu = true }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, shape = MaterialTheme.shapes.medium) {
                    actions.forEach { action ->
                        MenuItem(action.label, action.icon) {
                            menu = false
                            action.run()
                        }
                    }
                }
            }
        },
        modifier = Modifier.graphicsLayer {
            if (dragging) {
                shadowElevation = Elevation.lift.toPx()
                this.shape = shape
            }
        },
    )
}

@Composable
private fun MenuItem(text: String, icon: ImageVector, onClick: () -> Unit) {
    DropdownMenuItem(
        text = {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.glyph), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = MaluTheme.palette.inkMuted, modifier = Modifier.size(Sizes.glyph))
                Text(text, style = MaterialTheme.typography.bodyLarge)
            }
        },
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = Spacing.textButton),
        modifier = Modifier.heightIn(min = Sizes.menuItem),
    )
}

private val Block.toggleLabel: Int
    get() = when {
        kind == BlockKind.MODULE -> if (enabled) R.string.module_hide else R.string.module_show
        else -> if (enabled) R.string.block_turn_off else R.string.block_turn_on
    }

private val Block.toggleIcon: ImageVector
    get() = when {
        kind == BlockKind.MODULE -> if (enabled) Icons.Hide else Icons.Show
        else -> if (enabled) Icons.TurnOff else Icons.TurnOn
    }

private val BlockKind.description: Int
    get() = when (this) {
        BlockKind.STYLE -> R.string.styles_description
        BlockKind.MODULE -> R.string.modules_description
        BlockKind.SCRIPT -> R.string.scripts_description
    }

private val BlockKind.emptyTitle: Int
    get() = when (this) {
        BlockKind.STYLE -> R.string.styles_empty
        BlockKind.MODULE -> R.string.modules_empty
        BlockKind.SCRIPT -> R.string.scripts_empty
    }

private val BlockKind.create: Int
    get() = when (this) {
        BlockKind.STYLE -> R.string.styles_new
        BlockKind.MODULE -> R.string.card_add
        BlockKind.SCRIPT -> R.string.scripts_new
    }

private val BlockKind.defaultName: Int
    get() = when (this) {
        BlockKind.STYLE -> R.string.styles_default_name
        BlockKind.MODULE -> R.string.modules_default_name
        BlockKind.SCRIPT -> R.string.scripts_default_name
    }

private val BlockKind.starter: Int
    get() = when (this) {
        BlockKind.STYLE -> R.string.styles_starter
        BlockKind.MODULE -> R.string.modules_starter
        BlockKind.SCRIPT -> R.string.scripts_starter
    }
