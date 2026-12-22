package io.github.hazymorning.malu.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.content.Transfer
import io.github.hazymorning.malu.ui.BandRow
import io.github.hazymorning.malu.ui.GroupedPage
import io.github.hazymorning.malu.ui.SettingsGroup
import io.github.hazymorning.malu.ui.open
import io.github.hazymorning.malu.ui.rememberToaster
import io.github.hazymorning.malu.ui.succeeds
import io.github.hazymorning.malu.ui.theme.Icons
import kotlinx.coroutines.launch
import java.io.OutputStream

@Composable
fun BackupScreen(graph: AppGraph, onBack: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val toaster = rememberToaster()
    val transfer = rememberTransfer(graph, toaster)
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(Transfer.BACKUP_MIME)) { uri ->
        if (uri != null) {
            scope.launch {
                val saved = succeeds { Transfer.write(context, uri, everything(graph)) }
                toaster.say(resources.getString(if (saved) R.string.backup_saved else R.string.file_write_failed))
            }
        }
    }
    GroupedPage(stringResource(R.string.settings_backup), onBack, hint = stringResource(R.string.backup_what), toaster = toaster) {
        SettingsGroup {
            band {
                BandRow(
                    title = stringResource(R.string.backup_export),
                    glyph = Icons.Download,
                    onClick = { export.open(Transfer.backupName(), toaster, resources) },
                )
            }
            band {
                BandRow(
                    title = stringResource(R.string.backup_share),
                    state = stringResource(R.string.backup_share_detail),
                    glyph = Icons.Share,
                    onClick = {
                        scope.launch {
                            val shared = succeeds {
                                context.startActivity(Transfer.shareIntent(context, Transfer.backupName(), Transfer.BACKUP_MIME, everything(graph)))
                            }
                            if (!shared) toaster.say(resources.getString(R.string.share_failed))
                        }
                    },
                )
            }
            band {
                BandRow(
                    title = stringResource(R.string.import_file),
                    state = stringResource(R.string.import_file_detail),
                    glyph = Icons.Upload,
                    onClick = transfer::pick,
                )
            }
        }
    }
    BackupQuestion(transfer, graph, toaster)
}

/** The whole library with its fonts; a font that cannot be read fails the backup rather than going missing from it. */
private fun everything(graph: AppGraph): (OutputStream) -> Unit = { out ->
    val font = graph.settings.settings.value.dashboardFont
    Transfer.backup(out, graph.library.library.value, graph.fonts.fonts.value.associateWith(graph.fonts::file), font)
}
