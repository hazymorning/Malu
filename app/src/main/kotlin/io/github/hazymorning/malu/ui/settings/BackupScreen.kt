package io.github.hazymorning.malu.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.content.Transfer
import io.github.hazymorning.malu.ui.BandRow
import io.github.hazymorning.malu.ui.GroupedPage
import io.github.hazymorning.malu.ui.SettingsGroup
import io.github.hazymorning.malu.ui.rememberFileSaver
import io.github.hazymorning.malu.ui.rememberImport
import io.github.hazymorning.malu.ui.rememberToaster
import io.github.hazymorning.malu.ui.shareFile
import io.github.hazymorning.malu.ui.theme.Icons
import kotlinx.coroutines.launch
import java.io.OutputStream

@Composable
fun BackupScreen(graph: AppGraph, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val toaster = rememberToaster()
    val import = rememberImport(graph, toaster)
    val save = rememberFileSaver(toaster, Transfer.BACKUP_MIME, R.string.backup_saved) { everything(graph) }
    GroupedPage(stringResource(R.string.settings_backup), onBack, toaster, hint = stringResource(R.string.backup_what)) {
        SettingsGroup {
            band { BandRow(stringResource(R.string.backup_export), glyph = Icons.Download, onClick = { save(Transfer.backupName()) }) }
            band {
                BandRow(
                    title = stringResource(R.string.backup_share),
                    state = stringResource(R.string.backup_share_detail),
                    glyph = Icons.Share,
                    onClick = { scope.launch { shareFile(context, toaster, Transfer.backupName(), Transfer.BACKUP_MIME, everything(graph)) } },
                )
            }
            band {
                BandRow(
                    title = stringResource(R.string.import_file),
                    state = stringResource(R.string.import_file_detail),
                    glyph = Icons.Upload,
                    onClick = import,
                )
            }
        }
    }
}

/** A font that cannot be read fails the backup rather than going missing from it. */
private fun everything(graph: AppGraph): (OutputStream) -> Unit = { out ->
    val font = graph.settings.settings.value.dashboardFont
    Transfer.backup(out, graph.library.library.value, graph.fonts.fonts.value.associateWith(graph.fonts::file), font)
}
