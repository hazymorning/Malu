package io.github.hazymorning.malu.ui.settings

import android.content.res.Resources
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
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
import io.github.hazymorning.malu.content.FontInfo
import io.github.hazymorning.malu.content.Imported
import io.github.hazymorning.malu.content.Transfer
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.FontAdded
import io.github.hazymorning.malu.data.FontStore
import io.github.hazymorning.malu.ui.Question
import io.github.hazymorning.malu.ui.Toaster
import io.github.hazymorning.malu.ui.open
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/** Takes in a file the user picks: a single block goes straight into the library, a [backup] waits for an answer. */
@Stable
class TransferPicker(backup: MutableState<Imported.Everything?>, private val open: () -> Unit) {
    var backup by backup

    fun pick() = open()
}

@Composable
fun rememberTransfer(graph: AppGraph, toaster: Toaster): TransferPicker {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val backup = remember { mutableStateOf<Imported.Everything?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            when (val imported = Transfer.read(context, uri)) {
                is Imported.Everything -> backup.value = imported
                is Imported.Single -> {
                    val block = imported.block
                    graph.library.addAll(listOf(block))
                    val kind = resources.getString(block.kind.singular)
                    toaster.say(resources.getString(R.string.import_single, block.name, kind), undo = { graph.library.delete(block.id) })
                }
                else -> toaster.say(resources.getString(imported.failure()))
            }
        }
    }
    return remember(launcher) { TransferPicker(backup) { launcher.open(arrayOf("*/*"), toaster, resources) } }
}

@Composable
fun BackupQuestion(transfer: TransferPicker, graph: AppGraph, toaster: Toaster) {
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val backup = transfer.backup ?: return
    val count = backup.blocks.size

    // The toast waits for the fonts, so that it can say how many did not come in.
    fun take(done: String, undo: (() -> Unit)?) {
        transfer.backup = null
        scope.launch { toaster.say(resources.withLostFonts(done, installFonts(graph.fonts, backup)), undo) }
    }

    Question(
        title = stringResource(R.string.import_backup_title),
        yes = stringResource(R.string.import_add),
        onYes = {
            graph.library.addAll(Transfer.fresh(backup.blocks))
            take(resources.getQuantityString(R.plurals.import_added, count, count), undo = null)
        },
        onNo = { transfer.backup = null },
        or = stringResource(R.string.import_replace) to {
            val library = graph.library.library.value
            val font = graph.settings.settings.value.dashboardFont
            backup.replace(graph.library, graph.settings)
            take(resources.getString(R.string.import_replaced), undo = {
                graph.library.update { library }
                graph.settings.update { it.copy(dashboardFont = font) }
            })
        },
    ) {
        Text(pluralStringResource(R.plurals.import_backup_message, count, count))
    }
}

/** The message for a file that [Transfer.read] could not take in. */
@StringRes
internal fun Imported?.failure(): Int = if (this == Imported.TooLarge) R.string.import_too_large else R.string.import_unknown

/** [done], and that [lost] fonts could not be added, if any. */
internal fun Resources.withLostFonts(done: String, lost: Int): String =
    if (lost == 0) done else getQuantityString(R.plurals.import_fonts_lost, lost, done, lost)

/** Puts the fonts of [backup] in place; returns how many of them could not be. */
internal suspend fun installFonts(fonts: FontStore, backup: Imported.Everything): Int = withContext(Dispatchers.IO) {
    var taken = 0
    for ((font, bytes) in Transfer.unpack(backup.fonts)) {
        val face = FontInfo.Face(font.family, font.weight, font.italic, font.format)
        val added = try {
            fonts.add(bytes, "${font.family}.${font.format}", face)
        } catch (e: IOException) {
            null
        }
        if (added is FontAdded.New || added is FontAdded.Known) taken++
    }
    backup.fonts.size - taken
}

val BlockKind.singular: Int
    get() = when (this) {
        BlockKind.STYLE -> R.string.kind_style
        BlockKind.MODULE -> R.string.kind_module
        BlockKind.SCRIPT -> R.string.kind_script
    }
