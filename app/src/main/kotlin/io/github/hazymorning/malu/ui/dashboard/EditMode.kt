package io.github.hazymorning.malu.ui.dashboard

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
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
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.design.Elevation
import io.github.hazymorning.malu.design.Sizes
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.ActionRow
import io.github.hazymorning.malu.ui.AiApps
import io.github.hazymorning.malu.ui.BlockAction
import io.github.hazymorning.malu.ui.GlyphText
import io.github.hazymorning.malu.ui.MaluSheet
import io.github.hazymorning.malu.ui.Note
import io.github.hazymorning.malu.ui.Pill
import io.github.hazymorning.malu.ui.PrimaryButton
import io.github.hazymorning.malu.ui.SheetTitle
import io.github.hazymorning.malu.ui.WishField
import io.github.hazymorning.malu.ui.theme.Icons
import io.github.hazymorning.malu.ui.theme.MaluTheme
import io.github.hazymorning.malu.ui.theme.Motion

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
internal fun AddBar(ai: AiApps, onHeight: (Dp) -> Unit, onWish: (String) -> Unit, onAdd: () -> Unit) = BottomBar(onHeight) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.action)) {
        WishField(ai, R.string.wish_change, onWish)
        PrimaryButton(stringResource(R.string.card_add), onAdd, Modifier.fillMaxWidth(), icon = Icons.Add)
    }
}

@Composable
internal fun BinBar(onHeight: (Dp) -> Unit, over: Boolean) = BottomBar(onHeight) {
    val palette = MaluTheme.palette
    val tone by animateColorAsState(if (over) palette.ink else palette.surface, Motion.enter())
    Surface(
        shape = CircleShape,
        color = tone,
        contentColor = if (over) palette.canvas else palette.inkMuted,
        modifier = Modifier.fillMaxWidth().heightIn(min = Sizes.button),
    ) {
        GlyphText(
            Icons.Delete,
            stringResource(if (over) R.string.edit_bin_release else R.string.edit_bin),
            Modifier.padding(horizontal = Spacing.inset, vertical = Spacing.row),
        )
    }
}

/** A bar at the bottom of the dashboard, above the keyboard. The page keeps clear of its height. */
@Composable
internal fun BottomBar(
    onHeight: (Dp) -> Unit,
    padding: PaddingValues = PaddingValues(horizontal = Spacing.edge, vertical = Spacing.row),
    content: @Composable () -> Unit,
) {
    val palette = MaluTheme.palette
    val density = LocalDensity.current
    Surface(color = palette.canvas, shadowElevation = palette.lifted(Elevation.bar)) {
        Box(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .onSizeChanged { onHeight(with(density) { it.height.toDp() }) }
                .padding(padding),
        ) { content() }
    }
}

@Composable
internal fun ModuleSheet(
    ai: AiApps,
    block: Block,
    uses: String?,
    leads: List<String>,
    onLead: (index: Int) -> Unit,
    onWish: (String) -> Unit,
    actions: List<BlockAction>,
    onDismiss: () -> Unit,
) {
    MaluSheet(onDismiss = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.section)) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.heading)) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.line)) {
                    SheetTitle(block.name, maxLines = 2)
                    if (uses != null) Note(uses, maxLines = 2)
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
            WishField(ai, R.string.wish_change, onWish, Modifier.padding(horizontal = Spacing.inset))
            Column { actions.forEach { ActionRow(stringResource(it.label), it.glyph, it.run, enabled = it.enabled) } }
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
