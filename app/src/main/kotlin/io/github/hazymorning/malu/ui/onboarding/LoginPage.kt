package io.github.hazymorning.malu.ui.onboarding

import android.annotation.SuppressLint
import android.net.Uri
import android.net.http.SslError
import android.view.View
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.util.attempt
import io.github.hazymorning.malu.web.PageChromeClient
import io.github.hazymorning.malu.web.allowScriptsAndStorage
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.ByteArrayInputStream

/** Home Assistant's own login page; [onResult] takes the code of the redirect it ends with. */
@Composable
internal fun LoginPage(
    graph: AppGraph,
    address: HttpUrl,
    state: String,
    onResult: (Result<String>) -> Unit,
    onShown: () -> Unit,
    onFailed: () -> Unit,
    onLink: (Uri) -> Unit,
) {
    val result by rememberUpdatedState(onResult)
    val shown by rememberUpdatedState(onShown)
    val failed by rememberUpdatedState(onFailed)
    val link by rememberUpdatedState(onLink)
    AndroidView(
        factory = { context ->
            // Without a WebView, or while it updates, there is no page to show.
            val page = attempt { WebView(context) }.getOrElse {
                failed()
                return@AndroidView View(context)
            }
            page.apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                allowScriptsAndStorage()
                webChromeClient = PageChromeClient(context)
                webViewClient = LoginWebViewClient(graph, address.host, state, { result(it) }, { shown() }, { failed() }, { link(it) })
                loadUrl(graph.auth.authorizeUrl(address, state).toString())
            }
        },
        onRelease = { (it as? WebView)?.destroy() },
        modifier = Modifier.fillMaxSize(),
    )
}

private class LoginWebViewClient(
    private val graph: AppGraph,
    private val host: String,
    private val state: String,
    private val onResult: (Result<String>) -> Unit,
    private val onShown: () -> Unit,
    private val onFailed: () -> Unit,
    private val onLink: (Uri) -> Unit,
) : WebViewClient() {
    private fun codeFrom(url: Uri): Result<String>? = graph.auth.codeFromRedirect(url.toString(), state)

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        val result = codeFrom(request.url)
        if (result != null) {
            onResult(result)
            return true
        }
        if (!request.isForMainFrame || request.url.host == host) return false
        // A link off the server opens in the browser, and only on a tap: the login page cannot start other apps by itself.
        if (request.hasGesture() && request.url.scheme in setOf("http", "https", "mailto")) onLink(request.url)
        return true
    }

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
        val result = codeFrom(request.url) ?: return null
        view.post { onResult(result) }
        return WebResourceResponse("text/plain", "utf-8", 204, "No Content", emptyMap(), ByteArrayInputStream(ByteArray(0)))
    }

    override fun onPageFinished(view: WebView, url: String?) = onShown()

    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
        if (request.isForMainFrame) onFailed()
    }

    // It goes on only with the exact certificate the user trusted at this host and port.
    @SuppressLint("WebViewClientOnReceivedSslError")
    override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
        val at = error.url.toHttpUrlOrNull()
        val certificate = error.certificate.x509Certificate
        if (at != null && certificate != null && graph.trust.trusts(at.host, at.port, certificate)) {
            handler.proceed()
        } else {
            handler.cancel()
            if (at?.host == host) onFailed()
        }
    }

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        onFailed()
        return true
    }
}
