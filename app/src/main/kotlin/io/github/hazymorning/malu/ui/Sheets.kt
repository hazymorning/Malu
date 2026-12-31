@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.hazymorning.malu.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import io.github.hazymorning.malu.design.Elevation
import io.github.hazymorning.malu.design.Sizes
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.theme.MaluTheme
import kotlinx.coroutines.launch

/** [foot] stays in sight below what scrolls, and all of it above the keyboard. */
@Composable
fun MaluSheet(onDismiss: () -> Unit, foot: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) =
    MaluSheet(rememberSheetState(), onDismiss, foot, content)

@Composable
private fun rememberSheetState(): SheetState =
    rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))

@Composable
private fun MaluSheet(state: SheetState, onDismiss: () -> Unit, foot: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val palette = MaluTheme.palette
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        sheetMaxWidth = Sizes.reading,
        shape = MaterialTheme.shapes.extraLarge.copy(bottomStart = ZeroCornerSize, bottomEnd = ZeroCornerSize),
        containerColor = palette.raised,
        contentColor = palette.ink,
        tonalElevation = Elevation.none,
        dragHandle = null,
        contentWindowInsets = { WindowInsets(0) },
    ) {
        val density = LocalDensity.current
        val window = LocalWindowInfo.current.containerSize.height
        val room = if (window > 0) with(density) { (window - WindowInsets.statusBars.getTop(density)).toDp() } else Dp.Unspecified
        Column(Modifier.fillMaxWidth().heightIn(max = room).padding(vertical = Spacing.inset)) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), content = content)
            foot?.invoke()
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars.union(WindowInsets.ime)))
        }
    }
}

@Composable
fun SheetTitle(text: String, maxLines: Int = Int.MAX_VALUE) {
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(horizontal = Spacing.inset).semantics { heading() },
    )
}

@Composable
fun <T> ChoiceSheet(title: String, options: List<Pair<T, String>>, selected: T, onChoose: (T) -> Unit, onDismiss: () -> Unit) {
    val state = rememberSheetState()
    val scope = rememberCoroutineScope()
    MaluSheet(state, onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.heading)) {
            SheetTitle(title)
            Column(Modifier.selectableGroup()) {
                options.forEach { (value, label) ->
                    ChoiceRow(label, value == selected) {
                        scope.launch { state.hide() }.invokeOnCompletion {
                            onDismiss()
                            if (value != selected) onChoose(value)
                        }
                    }
                }
            }
        }
    }
}
