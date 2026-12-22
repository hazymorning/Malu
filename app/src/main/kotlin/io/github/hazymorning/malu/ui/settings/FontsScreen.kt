package io.github.hazymorning.malu.ui.settings

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Typeface
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.content.displayName
import io.github.hazymorning.malu.data.CappedStream
import io.github.hazymorning.malu.data.FontAdded
import io.github.hazymorning.malu.data.FontFile
import io.github.hazymorning.malu.data.FontStore
import io.github.hazymorning.malu.design.Sizes
import io.github.hazymorning.malu.ui.BandRow
import io.github.hazymorning.malu.ui.GlyphButton
import io.github.hazymorning.malu.ui.GroupedPage
import io.github.hazymorning.malu.ui.OptionRow
import io.github.hazymorning.malu.ui.SettingsGroup
import io.github.hazymorning.malu.ui.Toaster
import io.github.hazymorning.malu.ui.rememberFilePicker
import io.github.hazymorning.malu.ui.rememberToaster
import io.github.hazymorning.malu.ui.theme.Cabin
import io.github.hazymorning.malu.ui.theme.Icons
import io.github.hazymorning.malu.web.PageBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

@Composable
fun FontsScreen(graph: AppGraph, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val toaster = rememberToaster()
    val fonts by graph.fonts.fonts.collectAsStateWithLifecycle()
    val families = fonts.groupBy { it.family }
    GroupedPage(stringResource(R.string.fonts_title), onBack, toaster) {
        FamilyGroup(graph, families)
        SettingsGroup(
            label = stringResource(R.string.fonts_yours),
            note = stringResource(R.string.fonts_use, families.keys.firstOrNull() ?: PageBuilder.CABIN),
        ) {
            band { AddFontRow(graph.fonts, toaster) }
            for (font in fonts) {
                band(font.id) { FontRow(graph.fonts, font, onDelete = { scope.launch { delete(graph, font, toaster) } }) }
            }
        }
    }
}

/** The font the dashboard uses where its style names none. */
@Composable
private fun FamilyGroup(graph: AppGraph, families: Map<String, List<FontFile>>) {
    val chosen = graph.settings.settings.collectAsStateWithLifecycle().value.dashboardFont
    val choose = { family: String? -> graph.settings.update { it.copy(dashboardFont = family) } }
    SettingsGroup(Modifier.selectableGroup()) {
        band {
            OptionRow(
                title = stringResource(R.string.fonts_default),
                state = stringResource(R.string.fonts_default_detail),
                selected = chosen == null,
                onSelect = { choose(null) },
            )
        }
        if (PageBuilder.CABIN !in families) {
            band {
                OptionRow(
                    title = stringResource(R.string.fonts_cabin),
                    titleFont = Cabin,
                    state = stringResource(R.string.fonts_built_in),
                    selected = chosen == PageBuilder.CABIN,
                    onSelect = { choose(PageBuilder.CABIN) },
                )
            }
        }
        for ((family, faces) in families) {
            band(family) {
                OptionRow(
                    title = family,
                    titleFont = rememberFamily(graph.fonts, faces.firstOrNull { it.weight == 400 && !it.italic } ?: faces.first()),
                    selected = chosen == family,
                    onSelect = { choose(family) },
                )
            }
        }
    }
}

@Composable
private fun AddFontRow(fonts: FontStore, toaster: Toaster) {
    val context = LocalContext.current
    val pick = rememberFilePicker(toaster, FONT_TYPES) { uri ->
        when (val added = addFont(context, fonts, uri)) {
            is FontAdded.New -> toaster.say(R.string.fonts_added, added.font.family)
            is FontAdded.Known -> toaster.say(R.string.fonts_known, added.font.family)
            FontAdded.TooLarge -> toaster.say(R.string.import_too_large)
            FontAdded.Unreadable -> toaster.say(R.string.fonts_unreadable)
        }
    }
    BandRow(title = stringResource(R.string.fonts_add), state = stringResource(R.string.fonts_formats), glyph = Icons.Add, onClick = pick)
}

private suspend fun addFont(context: Context, fonts: FontStore, uri: Uri): FontAdded = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    try {
        resolver.openInputStream(uri)?.use { stream ->
            fonts.add(CappedStream(stream, FontStore.MAX_SIZE.toLong()).readBytes(), resolver.displayName(uri))
        } ?: FontAdded.Unreadable
    } catch (e: CappedStream.TooLong) {
        FontAdded.TooLarge
    } catch (e: IOException) {
        FontAdded.Unreadable
    }
}

@Composable
private fun FontRow(fonts: FontStore, font: FontFile, onDelete: () -> Unit) {
    val weight = stringResource(if (font.variable) R.string.fonts_weight_any else WEIGHTS[((font.weight + 50) / 100 - 1).coerceIn(WEIGHTS.indices)])
    val italic = stringResource(R.string.fonts_italic)
    BandRow(
        title = font.family,
        titleLines = 2,
        titleFont = rememberFamily(fonts, font),
        state = listOfNotNull(weight, italic.takeIf { font.italic }, font.format.uppercase()).joinToString("\u00A0· "),
        trailingControl = { GlyphButton(Icons.Delete, stringResource(R.string.fonts_delete, font.family), onDelete, Modifier.size(Sizes.touch)) },
    )
}

/** Deletes [font]; the dashboard goes back to its own once the family it used is gone. An undo brings back both. */
private suspend fun delete(graph: AppGraph, font: FontFile, toaster: Toaster) {
    val removed = withContext(Dispatchers.IO) { graph.fonts.delete(font.id) } ?: return
    val used = graph.settings.settings.value.dashboardFont == font.family
    if (used && graph.fonts.fonts.value.none { it.family == font.family }) graph.settings.update { it.copy(dashboardFont = null) }
    toaster.say(
        R.string.block_deleted,
        font.family,
        undo = {
            graph.scope.launch(Dispatchers.IO) {
                graph.fonts.restore(removed)
                if (used) graph.settings.update { it.copy(dashboardFont = font.family) }
            }
        },
    )
}

@Composable
private fun rememberFamily(fonts: FontStore, font: FontFile): FontFamily? = produceState<FontFamily?>(null, font.id) {
    value = if (font.format != "ttf" && font.format != "otf") null else withContext(Dispatchers.IO) {
        try {
            FontFamily(Typeface(android.graphics.Typeface.createFromFile(fonts.file(font))))
        } catch (e: RuntimeException) {
            // A file the system cannot make a typeface of shows its name in the app's font.
            null
        }
    }
}.value

private val WEIGHTS = listOf(
    R.string.fonts_weight_100, R.string.fonts_weight_200, R.string.fonts_weight_300, R.string.fonts_weight_400, R.string.fonts_weight_500,
    R.string.fonts_weight_600, R.string.fonts_weight_700, R.string.fonts_weight_800, R.string.fonts_weight_900,
)

private val FONT_TYPES = arrayOf(
    "font/*", "application/x-font-ttf", "application/x-font-otf", "application/font-sfnt", "application/vnd.ms-opentype",
    "application/font-woff", "application/octet-stream",
)
