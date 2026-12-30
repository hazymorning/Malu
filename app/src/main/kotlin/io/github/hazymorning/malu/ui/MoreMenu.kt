package io.github.hazymorning.malu.ui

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import io.github.hazymorning.malu.design.Sizes
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.theme.Icons
import io.github.hazymorning.malu.ui.theme.MaluTheme

@Composable
fun MoreMenu(label: String, actions: List<BlockAction>, color: Color = MaluTheme.palette.inkMuted) {
    var open by remember { mutableStateOf(false) }
    Box {
        GlyphButton(Icons.More, label, onClick = { open = true }, modifier = Modifier.size(Sizes.touch), color = color)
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
