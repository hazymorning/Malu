package io.github.hazymorning.malu.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.content.Cards
import io.github.hazymorning.malu.content.MaluStyle
import io.github.hazymorning.malu.content.withMaluStyle
import io.github.hazymorning.malu.data.Library
import io.github.hazymorning.malu.ui.theme.Icons

/** Brings the style Malu's cards are made for to [library]: adds it, or switches it on where it is there but off. */
@Composable
fun MaluStyleRow(graph: AppGraph, library: Library, toaster: Toaster, state: String? = null) {
    val context = LocalContext.current
    val there = MaluStyle.isIn(library)
    BandRow(
        title = stringResource(if (there) R.string.card_style_enable else R.string.card_style_add),
        state = state,
        glyph = Icons.Palette,
        onClick = {
            val texts = Cards.Texts(context)
            graph.library.update { it.withMaluStyle(texts) }
            toaster.say(if (there) R.string.card_style_enabled else R.string.card_style_added)
        },
        modifier = Modifier.testTag("card-style"),
    )
}
