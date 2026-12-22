package io.github.hazymorning.malu.ui

import android.view.View
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.ui.theme.Icons
import io.github.hazymorning.malu.web.PageHost

/** The host of a screen's page, for as long as the caller stays. */
@Composable
fun rememberPageHost(graph: AppGraph, listener: PageHost.Listener): PageHost {
    val context = LocalContext.current
    val host = remember { PageHost(context, graph, listener) }
    DisposableEffect(host) { onDispose(host::destroy) }
    return host
}

/**
 * Shows the page of [host]; [update] reaches the frame around it. The first WebView of a process takes a while to build, so
 * the window draws once before it does.
 */
@Composable
fun PageFrame(host: PageHost, modifier: Modifier = Modifier, update: (View) -> Unit = {}) {
    var drawn by remember { mutableStateOf(host.webView != null) }
    if (!drawn) return Spacer(modifier.drawBehind { drawn = true })
    val losses by host.losses.collectAsStateWithLifecycle()
    key(losses) { AndroidView(factory = { FrameLayout(it).also(host::fill) }, modifier = modifier, update = update) }
}

/** Says why the page of [host] does not show, and what helps; [onUpdate] leads to a newer WebView. */
@Composable
fun PageTrouble(
    host: PageHost,
    trouble: PageHost.Trouble,
    onUpdate: (() -> Unit)? = null,
    secondary: Pair<String, () -> Unit>? = null,
) {
    val (title, message) = when (trouble) {
        PageHost.Trouble.MISSING -> R.string.webview_missing_title to R.string.webview_missing_message
        PageHost.Trouble.OUTDATED -> R.string.webview_old_title to R.string.webview_old_message
        PageHost.Trouble.STOPPING -> R.string.page_stopping_title to R.string.page_stopping_message
    }
    StateMessage(
        title = stringResource(title),
        message = stringResource(message),
        icon = Icons.Warning,
        action = when {
            trouble == PageHost.Trouble.STOPPING -> stringResource(R.string.action_try_again) to host::retry
            onUpdate != null -> stringResource(R.string.webview_missing_action) to onUpdate
            else -> null
        },
        secondary = secondary,
    )
}
