package io.github.hazymorning.malu.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.design.Elevation
import io.github.hazymorning.malu.design.Sizes
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.theme.Icons
import io.github.hazymorning.malu.ui.theme.MaluTheme
import io.github.hazymorning.malu.ui.theme.Motion
import kotlinx.coroutines.launch

val LocalBesideList = staticCompositionLocalOf { false }

@Composable
fun PageHeader(title: String, onBack: (() -> Unit)?, modifier: Modifier = Modifier, hint: String? = null) {
    Column(modifier.fillMaxWidth()) {
        Spacer(Modifier.height(Spacing.aroundBar))
        Row(Modifier.fillMaxWidth().height(Sizes.bar).padding(start = Spacing.controlInset), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null && !LocalBesideList.current) {
                IconButton(onClick = onBack, modifier = Modifier.size(Sizes.touch)) {
                    Icon(Icons.Back, contentDescription = stringResource(R.string.action_back), modifier = Modifier.size(Sizes.glyph))
                }
            }
        }
        Spacer(Modifier.height(Spacing.aroundBar))
        Column(Modifier.padding(horizontal = Spacing.inset), verticalArrangement = Arrangement.spacedBy(Spacing.heading)) {
            Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaluTheme.palette.inkMuted)
        }
    }
}

@Composable
fun GroupedPage(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    hint: String? = null,
    toaster: Toaster? = null,
    bottomBar: (@Composable () -> Unit)? = null,
    foot: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val clear = if (bottomBar == null) Modifier.navigationBarsPadding() else Modifier
    Column(modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .statusBarsPadding()
                    .then(clear)
                    .padding(horizontal = Spacing.edge)
                    .padding(bottom = Spacing.foot),
                verticalArrangement = Arrangement.spacedBy(Spacing.foot),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.section)) {
                    PageHeader(title, onBack, hint = hint)
                    content()
                }
                foot?.invoke()
            }
            if (toaster != null) Toasts(toaster, Modifier.align(Alignment.BottomCenter).then(clear))
        }
        AnimatedContent(bottomBar, contentKey = { it != null }, transitionSpec = { Motion.show() togetherWith Motion.hide() }) { bar ->
            bar?.invoke()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberSheetState(): SheetState =
    rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MaluSheet(
    onDismiss: () -> Unit,
    state: SheetState = rememberSheetState(),
    content: @Composable ColumnScope.() -> Unit,
) {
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
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> ChoiceSheet(title: String, options: List<Pair<T, String>>, selected: T, onChoose: (T) -> Unit, onDismiss: () -> Unit) {
    val state = rememberSheetState()
    val scope = rememberCoroutineScope()
    MaluSheet(onDismiss = onDismiss, state = state) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.heading)) {
            SheetTitle(title)
            Column(Modifier.selectableGroup()) {
                options.forEach { (value, label) ->
                    OptionRow(
                        title = label,
                        selected = value == selected,
                        inBand = false,
                        onSelect = {
                            scope.launch { state.hide() }.invokeOnCompletion {
                                onDismiss()
                                if (value != selected) onChoose(value)
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun NoticeBand(title: String, message: String, actions: List<Pair<String, () -> Unit>>, modifier: Modifier = Modifier) {
    val palette = MaluTheme.palette
    Surface(shape = bandShape(), color = palette.accentSoft, contentColor = palette.onAccentSoft, modifier = modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(start = Spacing.inset, end = Spacing.inset, top = Spacing.inset, bottom = Spacing.row),
            verticalArrangement = Arrangement.spacedBy(Spacing.heading),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.line)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(message, style = MaterialTheme.typography.bodyMedium)
            }
            FlowRow(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(Spacing.buttons, Alignment.End)) {
                actions.forEach { (label, action) -> QuietButton(label, action) }
            }
        }
    }
}
