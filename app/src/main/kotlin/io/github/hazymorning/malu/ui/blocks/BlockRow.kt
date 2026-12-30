package io.github.hazymorning.malu.ui.blocks

import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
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
import io.github.hazymorning.malu.ui.BandRow
import io.github.hazymorning.malu.ui.BlockAction
import io.github.hazymorning.malu.ui.MoreMenu
import io.github.hazymorning.malu.ui.RowGlyph
import io.github.hazymorning.malu.ui.bandShape
import io.github.hazymorning.malu.ui.theme.Icons
import io.github.hazymorning.malu.ui.theme.MaluTheme

/** Without [reorder] the row stays where it is. Accessibility services offer [moveActions] in place of the handle. */
@Composable
internal fun BlockRow(
    block: Block,
    status: BlockStatus?,
    reorder: ReorderState?,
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
        leadingControl = reorder?.let { { DragHandle(block.id, it) } },
        trailingControl = { MoreMenu(stringResource(R.string.block_more, block.name), actions) },
        modifier = Modifier.graphicsLayer {
            if (reorder?.dragging == block.id) {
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
