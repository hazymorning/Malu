package io.github.hazymorning.malu.ui.dashboard

import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.Library
import io.github.hazymorning.malu.design.Sizes
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.AiButton
import io.github.hazymorning.malu.ui.GlyphButton
import io.github.hazymorning.malu.ui.GlyphText
import io.github.hazymorning.malu.ui.GroupTitle
import io.github.hazymorning.malu.ui.MaluSheet
import io.github.hazymorning.malu.ui.Note
import io.github.hazymorning.malu.ui.Pill
import io.github.hazymorning.malu.ui.SheetTitle
import io.github.hazymorning.malu.ui.Tile
import io.github.hazymorning.malu.ui.TileGrid
import io.github.hazymorning.malu.ui.theme.Appearing
import io.github.hazymorning.malu.ui.theme.Icons
import io.github.hazymorning.malu.ui.theme.MaluTheme
import io.github.hazymorning.malu.ui.theme.Motion

/** While a card is [held], the bar is where to drop it to delete it. */
@Composable
internal fun EditBar(held: Boolean, overBin: Boolean, onHeight: (Dp) -> Unit, onAdd: () -> Unit, onLook: () -> Unit, onDone: () -> Unit) = ToolBar(
    listOf(
        Tool(stringResource(R.string.edit_add), "edit-add", Icons.Add, onClick = onAdd),
        Tool(stringResource(R.string.edit_look), "edit-look", Icons.Palette, onClick = onLook),
        Tool(stringResource(R.string.edit_done), "edit-done", Icons.Check, main = true, onClick = onDone),
    ),
    onHeight,
    ground = MaluTheme.palette.canvas,
) {
    Appearing(held, Modifier.matchParentSize()) { Bin(overBin) }
}

@Composable
private fun Bin(over: Boolean) {
    val palette = MaluTheme.palette
    val tone by animateColorAsState(if (over) palette.accent else palette.raised, Motion.enter())
    Surface(color = tone, contentColor = if (over) palette.onAccent else palette.ink, modifier = Modifier.fillMaxSize()) {
        Box(contentAlignment = Alignment.Center) {
            GlyphText(Icons.Delete, stringResource(if (over) R.string.edit_bin_release else R.string.edit_bin), Modifier.padding(horizontal = Spacing.inset))
        }
    }
}

/** What can be done with [card] of the [library], which lies in sight above. */
@Composable
internal fun CardSheet(
    card: Block,
    library: Library,
    uses: String?,
    leads: List<String>,
    onLead: (index: Int) -> Unit,
    onWish: () -> Unit,
    cards: CardEditState,
    onCode: () -> Unit,
    onAdd: () -> Unit,
    onDismiss: () -> Unit,
) {
    MaluSheet(onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.section)) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.action)) {
                Row(Modifier.padding(end = Spacing.controlInset)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.line)) {
                        SheetTitle(card.name, maxLines = 2)
                        if (uses != null) Note(uses, maxLines = 2)
                    }
                    // Their glyphs stand on the line of the title, and only the room for a finger reaches beyond it.
                    val line = with(LocalDensity.current) { MaterialTheme.typography.titleLarge.lineHeight.toDp() }
                    Row(Modifier.height(line).wrapContentHeight(unbounded = true)) {
                        MoveButton(cards, card, library, up = true)
                        MoveButton(cards, card, library, up = false)
                    }
                }
                AiButton(R.string.wish_with_ai, onWish, Modifier.fillMaxWidth().padding(horizontal = Spacing.inset))
                TileGrid(
                    listOf(
                        tile("code", R.string.module_code, Icons.Code, onCode),
                        tile("rename", R.string.action_rename, Icons.Title) { cards.renaming = card.id },
                        tile("duplicate", R.string.block_duplicate, Icons.Copy) { cards.duplicate(card) },
                        tile("add", R.string.module_add_below, Icons.Add, onAdd),
                        tile("hide", R.string.module_hide, Icons.Hide) { cards.hide(card) },
                        tile("delete", R.string.action_delete, Icons.Delete) { cards.remove(card.id) },
                    ),
                    Modifier.padding(horizontal = Spacing.inset),
                )
            }
            if (leads.isNotEmpty()) Leads(leads, onLead)
        }
    }
}

@Composable
private fun tile(tag: String, @StringRes name: Int, glyph: ImageVector, onClick: () -> Unit) =
    Tile(stringResource(name), "module-$tag", { Icon(glyph, contentDescription = null) }, onClick)

@Composable
private fun MoveButton(cards: CardEditState, card: Block, library: Library, up: Boolean) = GlyphButton(
    if (up) Icons.MoveUp else Icons.MoveDown,
    stringResource(if (up) R.string.block_move_up else R.string.block_move_down),
    { cards.move(card, up) },
    color = MaluTheme.palette.ink,
    enabled = library.step(card, up) != null,
)

/** Where the card's links lead, as these rest while the dashboard is edited. */
@Composable
private fun Leads(names: List<String>, onLead: (index: Int) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(Spacing.heading)) {
    val palette = MaluTheme.palette
    GroupTitle(stringResource(R.string.module_leads))
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Spacing.inset),
        horizontalArrangement = Arrangement.spacedBy(Spacing.buttons),
    ) {
        names.forEachIndexed { index, name ->
            Pill({ onLead(index) }, color = palette.surface, contentColor = palette.ink) {
                Row(Modifier.padding(horizontal = Spacing.textButton, vertical = Spacing.reach), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.size(Spacing.inline))
                    Icon(Icons.ChevronRight, contentDescription = null, tint = palette.inkMuted, modifier = Modifier.size(Sizes.glyphSmall))
                }
            }
        }
    }
}
