package io.github.hazymorning.malu.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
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
import io.github.hazymorning.malu.ui.BandRow
import io.github.hazymorning.malu.ui.GroupedPage
import io.github.hazymorning.malu.ui.OptionRow
import io.github.hazymorning.malu.ui.RowIconButton
import io.github.hazymorning.malu.ui.SettingsGroup
import io.github.hazymorning.malu.ui.open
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
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val toaster = rememberToaster()
    val fonts by graph.fonts.fonts.collectAsStateWithLifecycle()
    val chosen = graph.settings.settings.collectAsStateWithLifecycle().value.dashboardFont
    val families = fonts.groupBy { it.family }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val added = withContext(Dispatchers.IO) {
                val resolver = context.contentResolver
                try {
                    resolver.openInputStream(uri)?.use { stream ->
                        graph.fonts.add(CappedStream(stream, FontStore.MAX_SIZE.toLong()).readBytes(), resolver.displayName(uri))
                    }
                } catch (e: CappedStream.TooLong) {
                    FontAdded.TooLarge
                } catch (e: IOException) {
                    null
                }
            }
            toaster.say(
                when (added) {
                    is FontAdded.New -> resources.getString(R.string.fonts_added, added.font.family)
                    is FontAdded.Known -> resources.getString(R.string.fonts_known, added.font.family)
                    FontAdded.TooLarge -> resources.getString(R.string.import_too_large)
                    FontAdded.Unreadable, null -> resources.getString(R.string.fonts_unreadable)
                },
            )
        }
    }

    fun delete(font: FontFile) {
        scope.launch {
            val removed = withContext(Dispatchers.IO) { graph.fonts.delete(font.id) } ?: return@launch
            if (chosen == font.family && graph.fonts.fonts.value.none { it.family == font.family }) {
                graph.settings.update { it.copy(dashboardFont = null) }
            }
            toaster.say(
                resources.getString(R.string.fonts_deleted, font.family),
                undo = {
                    scope.launch {
                        withContext(Dispatchers.IO) { graph.fonts.restore(removed) }
                        if (chosen == font.family) graph.settings.update { it.copy(dashboardFont = font.family) }
                    }
                },
            )
        }
    }

    GroupedPage(stringResource(R.string.fonts_title), onBack, toaster = toaster) {
        SettingsGroup(Modifier.selectableGroup()) {
            band {
                OptionRow(
                    title = stringResource(R.string.fonts_default),
                    state = stringResource(R.string.fonts_default_detail),
                    selected = chosen == null,
                    onSelect = { graph.settings.update { it.copy(dashboardFont = null) } },
                )
            }
            if (PageBuilder.CABIN !in families) {
                band {
                    OptionRow(
                        title = stringResource(R.string.fonts_cabin),
                        titleFont = Cabin,
                        state = stringResource(R.string.fonts_built_in),
                        selected = chosen == PageBuilder.CABIN,
                        onSelect = { graph.settings.update { it.copy(dashboardFont = PageBuilder.CABIN) } },
                    )
                }
            }
            for ((family, faces) in families) {
                band(family) {
                    OptionRow(
                        title = family,
                        titleFont = rememberFamily(graph, faces.firstOrNull { it.weight == 400 && !it.italic } ?: faces.first()),
                        selected = chosen == family,
                        onSelect = { graph.settings.update { it.copy(dashboardFont = family) } },
                    )
                }
            }
        }
        SettingsGroup(
            label = stringResource(R.string.fonts_yours),
            note = stringResource(R.string.fonts_use, families.keys.firstOrNull() ?: PageBuilder.CABIN),
        ) {
            band {
                BandRow(
                    title = stringResource(R.string.fonts_add),
                    state = stringResource(R.string.fonts_formats),
                    glyph = Icons.Add,
                    onClick = { pick.open(FONT_TYPES, toaster, resources) },
                )
            }
            for (font in fonts) {
                band(font.id) { FontRow(graph, font) { delete(font) } }
            }
        }
    }
}

@Composable
private fun FontRow(graph: AppGraph, font: FontFile, onDelete: () -> Unit) {
    val weights = listOf(
        R.string.fonts_weight_100, R.string.fonts_weight_200, R.string.fonts_weight_300, R.string.fonts_weight_400, R.string.fonts_weight_500,
        R.string.fonts_weight_600, R.string.fonts_weight_700, R.string.fonts_weight_800, R.string.fonts_weight_900,
    )
    val weight = stringResource(if (font.variable) R.string.fonts_weight_any else weights[((font.weight + 50) / 100 - 1).coerceIn(0, weights.lastIndex)])
    val italic = stringResource(R.string.fonts_italic)
    val style = listOfNotNull(weight, italic.takeIf { font.italic }, font.format.uppercase()).joinToString("\u00A0· ")
    BandRow(
        title = font.family,
        titleLines = 2,
        titleFont = rememberFamily(graph, font),
        state = style,
        trailingControl = { RowIconButton(Icons.Delete, stringResource(R.string.fonts_delete, font.family), onDelete) },
    )
}

@Composable
private fun rememberFamily(graph: AppGraph, font: FontFile): FontFamily? = produceState<FontFamily?>(null, font.id) {
    value = if (font.format != "ttf" && font.format != "otf") null else withContext(Dispatchers.IO) {
        try {
            FontFamily(Typeface(android.graphics.Typeface.createFromFile(graph.fonts.file(font))))
        } catch (e: RuntimeException) {
            // A file the system cannot make a typeface of shows its name in the app's font.
            null
        }
    }
}.value

private val FONT_TYPES = arrayOf(
    "font/*", "application/x-font-ttf", "application/x-font-otf", "application/font-sfnt", "application/vnd.ms-opentype",
    "application/font-woff", "application/octet-stream",
)
