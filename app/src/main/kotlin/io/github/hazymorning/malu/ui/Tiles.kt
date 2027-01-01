package io.github.hazymorning.malu.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import io.github.hazymorning.malu.design.Sizes
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.theme.MaluTheme

/** Something to choose: its glyph over its name. */
class Tile(val name: String, val tag: String, val glyph: @Composable () -> Unit, val onClick: () -> Unit)

/** Tiles of one size, as many beside each other as leave every name on one line, or a list where large letters need it. */
@Composable
fun TileGrid(tiles: List<Tile>, modifier: Modifier = Modifier) = BoxWithConstraints(modifier.fillMaxWidth()) {
    val each = widthOf(tiles.map { it.name }, MaterialTheme.typography.labelMedium, Spacing.tileSides)
    val beside = countIn(maxWidth, each, Spacing.sibling).coerceAtMost(MOST_BESIDE)
    if (beside < 2) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.buttons)) { tiles.forEach { WideTile(it) } }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sibling)) {
            tiles.chunked(beside).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sibling)) {
                    row.forEach { TileFace(it, Modifier.weight(1f)) }
                    if (row.size < beside) Spacer(Modifier.weight((beside - row.size).toFloat()))
                }
            }
        }
    }
}

@Composable
private fun TileFace(tile: Tile, modifier: Modifier) = TileSurface(tile, modifier) { press ->
    Column(
        press.padding(horizontal = Spacing.tile, vertical = Spacing.row),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.underGlyph),
    ) {
        tile.glyph()
        Text(tile.name, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 1)
    }
}

@Composable
private fun WideTile(tile: Tile) = TileSurface(tile, Modifier.fillMaxWidth()) { press ->
    Row(
        press.heightIn(min = Sizes.option).padding(horizontal = Spacing.inset, vertical = Spacing.row),
        horizontalArrangement = Arrangement.spacedBy(Spacing.glyph),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tile.glyph()
        Text(tile.name, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun TileSurface(tile: Tile, modifier: Modifier, content: @Composable (press: Modifier) -> Unit) {
    val palette = MaluTheme.palette
    Surface(shape = MaterialTheme.shapes.medium, color = palette.surface, contentColor = palette.ink, modifier = modifier.testTag(tile.tag)) {
        content(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = tile.onClick))
    }
}

/** How wide what holds the widest of [words] on one line is, with [air] beside it. */
@Composable
fun widthOf(words: List<String>, style: TextStyle, air: Dp): Dp {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return air + remember(words, style, density) { with(density) { words.maxOf { measurer.measure(it, style, maxLines = 1).size.width }.toDp() } }
}

/** How many as wide as [each] lie beside each other in [room] with a [gap] between them. */
private fun countIn(room: Dp, each: Dp, gap: Dp): Int = ((room + gap) / (each + gap)).toInt()

private const val MOST_BESIDE = 3
