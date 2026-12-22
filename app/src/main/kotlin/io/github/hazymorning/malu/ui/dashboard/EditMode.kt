package io.github.hazymorning.malu.ui.dashboard

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.Catalog
import io.github.hazymorning.malu.design.Elevation
import io.github.hazymorning.malu.design.Sizes
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.ActionRow
import io.github.hazymorning.malu.ui.MaluSheet
import io.github.hazymorning.malu.ui.Pill
import io.github.hazymorning.malu.ui.PrimaryButton
import io.github.hazymorning.malu.ui.SheetTitle
import io.github.hazymorning.malu.ui.theme.Icons
import io.github.hazymorning.malu.ui.theme.MaluTheme
import io.github.hazymorning.malu.ui.theme.Motion
import io.github.hazymorning.malu.web.EntityRefs

@Composable
internal fun EditBar(onHeight: (Dp) -> Unit, onDone: () -> Unit) {
    val palette = MaluTheme.palette
    val density = LocalDensity.current
    Surface(color = palette.canvas, shadowElevation = palette.lifted(Elevation.bar)) {
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .onSizeChanged { onHeight(with(density) { it.height.toDp() }) }
                .padding(horizontal = Spacing.inset, vertical = Spacing.row),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.line)) {
                Text(stringResource(R.string.edit_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.edit_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.inkMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.size(Spacing.trail))
            PrimaryButton(stringResource(R.string.edit_done), onDone)
        }
    }
}

@Composable
internal fun AddBar(onAdd: () -> Unit) {
    val palette = MaluTheme.palette
    Surface(color = palette.canvas, shadowElevation = palette.lifted(Elevation.bar)) {
        PrimaryButton(
            text = stringResource(R.string.card_add),
            onClick = onAdd,
            icon = Icons.Add,
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = Spacing.edge, vertical = Spacing.row),
        )
    }
}

@Composable
internal fun BinBar(over: Boolean) {
    val palette = MaluTheme.palette
    val tone by animateColorAsState(if (over) palette.ink else palette.surface, Motion.enter())
    Surface(color = palette.canvas, shadowElevation = palette.lifted(Elevation.bar)) {
        Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Spacing.edge, vertical = Spacing.row)) {
            Surface(
                shape = CircleShape,
                color = tone,
                contentColor = if (over) palette.canvas else palette.inkMuted,
                modifier = Modifier.fillMaxWidth().heightIn(min = Sizes.button),
            ) {
                Row(
                    Modifier.padding(horizontal = Spacing.inset, vertical = Spacing.row),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(Icons.Delete, contentDescription = null, modifier = Modifier.size(Sizes.glyphSmall))
                    Spacer(Modifier.size(Spacing.inline))
                    Text(
                        stringResource(if (over) R.string.edit_bin_release else R.string.edit_bin),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ModuleSheet(
    block: Block,
    uses: String?,
    leads: List<String>,
    onLead: (index: Int) -> Unit,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onEdit: () -> Unit,
    onAddBelow: () -> Unit,
    onRename: () -> Unit,
    onMove: (up: Boolean) -> Unit,
    onDuplicate: () -> Unit,
    onHide: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    MaluSheet(onDismiss = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.section)) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.heading)) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.line)) {
                    SheetTitle(block.name, maxLines = 2)
                    if (uses != null) {
                        Text(
                            uses,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaluTheme.palette.inkMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = Spacing.inset),
                        )
                    }
                }
                if (leads.isNotEmpty()) {
                    FlowRow(
                        Modifier.padding(horizontal = Spacing.inset),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.buttons),
                        verticalArrangement = Arrangement.spacedBy(Spacing.buttons),
                    ) {
                        leads.forEachIndexed { index, name -> LeadButton(name) { onLead(index) } }
                    }
                }
            }
            Column {
                ActionRow(stringResource(R.string.module_edit), Icons.Edit, onEdit)
                ActionRow(stringResource(R.string.module_add_below), Icons.Add, onAddBelow)
                ActionRow(stringResource(R.string.block_move_up), Icons.MoveUp, { onMove(true) }, enabled = canMoveUp)
                ActionRow(stringResource(R.string.block_move_down), Icons.MoveDown, { onMove(false) }, enabled = canMoveDown)
                ActionRow(stringResource(R.string.block_rename), Icons.Title, onRename)
                ActionRow(stringResource(R.string.block_duplicate), Icons.Copy, onDuplicate)
                ActionRow(stringResource(R.string.module_hide), Icons.Hide, onHide)
                ActionRow(stringResource(R.string.action_delete), Icons.Delete, onDelete)
            }
        }
    }
}

@Composable
private fun LeadButton(name: String, onClick: () -> Unit) {
    val palette = MaluTheme.palette
    Pill(onClick, color = palette.surface, contentColor = palette.ink) {
        Row(
            Modifier.padding(horizontal = Spacing.textButton, vertical = Spacing.reach),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.size(Spacing.inline))
            Icon(Icons.ChevronRight, contentDescription = null, tint = palette.inkMuted, modifier = Modifier.size(Sizes.glyphSmall))
        }
    }
}

internal fun usesOf(block: Block, catalog: Catalog?): String? {
    val names = EntityRefs.inModule(block.content, catalog).map { catalog?.entity(it)?.friendlyName ?: it }.sorted()
    return names.takeIf { it.isNotEmpty() }?.joinToString(", ")
}

// Hidden modules are skipped, so that every move changes what the dashboard shows.
internal fun moveTarget(graph: AppGraph, id: String, up: Boolean): Pair<Int, Int>? {
    val modules = graph.library.library.value.of(BlockKind.MODULE)
    val from = modules.indexOfFirst { it.id == id }
    if (from < 0) return null
    val range = if (up) (from - 1 downTo 0) else (from + 1 until modules.size)
    val to = range.firstOrNull { modules[it].enabled } ?: return null
    return from to to
}
