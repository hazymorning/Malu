package io.github.hazymorning.malu.ui

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.content.Imported
import io.github.hazymorning.malu.content.Transfer
import io.github.hazymorning.malu.content.installFonts
import kotlinx.coroutines.launch

/** A single block goes straight into the library, a backup waits for an answer. */
@Composable
fun rememberImport(graph: AppGraph, toaster: Toaster): () -> Unit {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var asked by remember { mutableStateOf<Imported.Everything?>(null) }
    val pick = rememberFilePicker(toaster) { uri ->
        when (val imported = Transfer.read(context, uri)) {
            is Imported.Everything -> asked = imported
            is Imported.Single -> {
                val block = imported.block
                graph.library.addAll(listOf(block))
                toaster.say(R.string.import_single, block.name, resources.getString(block.kind.texts.singular), undo = { graph.library.delete(block.id) })
            }
            else -> toaster.say(imported.failure())
        }
    }

    // The toast waits for the fonts, so that it can say how many did not come in.
    fun take(backup: Imported.Everything, done: String, undo: (() -> Unit)? = null) {
        asked = null
        scope.launch { toaster.say(resources.withLostFonts(done, installFonts(graph.fonts, backup)), undo) }
    }

    asked?.let { backup ->
        val count = backup.blocks.size
        Question(
            title = stringResource(R.string.import_backup_title),
            yes = stringResource(R.string.import_add),
            onYes = {
                graph.library.addAll(Transfer.fresh(backup.blocks))
                take(backup, resources.getQuantityString(R.plurals.import_added, count, count))
            },
            onNo = { asked = null },
            or = stringResource(R.string.import_replace) to {
                val library = graph.library.library.value
                val font = graph.settings.settings.value.dashboardFont
                backup.replace(graph.library, graph.settings)
                take(backup, resources.getString(R.string.import_replaced), undo = {
                    graph.library.update { library }
                    graph.settings.update { it.copy(dashboardFont = font) }
                })
            },
        ) {
            Text(pluralStringResource(R.plurals.import_backup_message, count, count))
        }
    }
    return pick
}

@StringRes
fun Imported?.failure(): Int = if (this == Imported.TooLarge) R.string.import_too_large else R.string.import_unknown

fun Resources.withLostFonts(done: String, lost: Int): String =
    if (lost == 0) done else getQuantityString(R.plurals.import_fonts_lost, lost, done, lost)
