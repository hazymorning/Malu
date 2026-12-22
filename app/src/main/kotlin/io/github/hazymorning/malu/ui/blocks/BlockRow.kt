package io.github.hazymorning.malu.ui.blocks

import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.design.Elevation
import io.github.hazymorning.malu.design.Sizes
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.BandRow
import io.github.hazymorning.malu.ui.BlockAction
import io.github.hazymorning.malu.ui.GlyphButton
import io.github.hazymorning.malu.ui.RowGlyph
import io.github.hazymorning.malu.ui.bandShape
import io.github.hazymorning.malu.ui.theme.Icons
import io.github.hazymorning.malu.ui.theme.MaluTheme

/** Accessibility services offer [moveActions] in place of the handle. */
@Composable
internal fun BlockRow(
    block: Block,
    status: BlockStatus?,
    reorder: ReorderState,
    moveActions: List<BlockAction>,
    actions: List<BlockAction>,
    onOpen: () -> Unit,
) {
    val shape = bandShape()
    BandRow(
        title = block.name,
        titleLines = 2,
        state = status?.text?.let { stringResource(it) } ?: status?.uses,
        stateLines = if (status?.uses != null) 1 else Int.MAX_VALUE,
        onClick = onOpen,
        actions = (moveActions + actions).filter { it.enabled }.map { action ->
            CustomAccessibilityAction(stringResource(action.label)) {
                action.run()
                true
            }
        },
        leadingControl = { DragHandle(block.id, reorder) },
        trailingControl = { MoreMenu(stringResource(R.string.block_more, block.name), actions) },
        modifier = Modifier.graphicsLayer {
            if (reorder.dragging == block.id) {
                shadowElevation = Elevation.lift.toPx()
                this.shape = shape
            }
        },
    )
}

@Composable
private fun DragHandle(id: String, reorder: ReorderState) {
    val dragModifier = Modifier.pointerInput(id, reorder) {
        detectVerticalDragGestures(
            onDragStart = { reorder.start(id) },
            onDragEnd = reorder::end,
            onDragCancel = reorder::end,
            onVerticalDrag = { change, amount ->
                change.consume()
                reorder.drag(amount)
            },
        )
    }
    Box(dragModifier.size(Sizes.touch), contentAlignment = Alignment.Center) { RowGlyph(Icons.DragHandle, tint = MaluTheme.palette.inkFaint) }
}

@Composable
private fun MoreMenu(label: String, actions: List<BlockAction>) {
    var open by remember { mutableStateOf(false) }
    Box {
        GlyphButton(Icons.More, label, onClick = { open = true }, modifier = Modifier.size(Sizes.touch))
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, shape = MaterialTheme.shapes.medium) {
            actions.forEach { action ->
                DropdownMenuItem(
                    text = {
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.glyph), verticalAlignment = Alignment.CenterVertically) {
                            RowGlyph(action.glyph)
                            Text(stringResource(action.label), style = MaterialTheme.typography.bodyLarge)
                        }
                    },
                    onClick = {
                        open = false
                        action.run()
                    },
                    contentPadding = PaddingValues(horizontal = Spacing.textButton),
                    modifier = Modifier.heightIn(min = Sizes.menuItem),
                )
            }
        }
    }
}
