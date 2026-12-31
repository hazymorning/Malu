package io.github.hazymorning.malu.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PersistableBundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.content.Transfer
import io.github.hazymorning.malu.util.attempt
import kotlinx.coroutines.launch
import java.io.OutputStream

@Composable
fun rememberFilePicker(toaster: Toaster, types: Array<String> = arrayOf("*/*"), take: suspend (Uri) -> Unit): () -> Unit {
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { take(uri) }
    }
    return { launcher.open(types, toaster) }
}

@Composable
fun rememberFileSaver(
    toaster: Toaster,
    mime: String,
    @StringRes saved: Int,
    content: () -> ((OutputStream) -> Unit)?,
): (name: String) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(mime)) { uri ->
        val write = content()
        if (uri != null && write != null) {
            scope.launch {
                val written = attempt { Transfer.write(context, uri, write) }
                toaster.say(if (written.isSuccess) saved else R.string.file_write_failed)
            }
        }
    }
    return { name -> launcher.open(name, toaster) }
}

suspend fun shareFile(context: Context, toaster: Toaster, name: String, mime: String, content: (OutputStream) -> Unit) {
    val shared = attempt { context.startActivity(Transfer.shareIntent(context, name, mime, content)) }
    if (shared.isFailure) toaster.say(R.string.share_failed)
}

private fun <T> ActivityResultLauncher<T>.open(input: T, toaster: Toaster) = try {
    launch(input)
} catch (e: ActivityNotFoundException) {
    toaster.say(R.string.no_file_picker)
}

/** Offers [text] to the apps that take any; where none does, the clipboard has to do. */
fun shareText(context: Context, title: String, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TITLE, title).putExtra(Intent.EXTRA_TEXT, text)
    attempt { context.startActivity(Intent.createChooser(send, title)) }
}

/** False when the text is too large to hand to the system, which refuses it with a RuntimeException. */
fun copyToClipboard(context: Context, label: String, text: String, sensitive: Boolean = false): Boolean = try {
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    val clip = ClipData.newPlainText(label, text)
    if (sensitive) clip.description.extras = PersistableBundle().apply { putBoolean(EXTRA_IS_SENSITIVE, true) }
    clipboard?.setPrimaryClip(clip)
    clipboard != null
} catch (e: RuntimeException) {
    false
}

private const val EXTRA_IS_SENSITIVE = "android.content.extra.IS_SENSITIVE"
