package io.github.hazymorning.malu.ui.onboarding

import android.annotation.SuppressLint
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.net.http.SslError
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ha.AuthRejectedException
import io.github.hazymorning.malu.ha.ServerCheck
import io.github.hazymorning.malu.ui.PageHeader
import io.github.hazymorning.malu.ui.StateMessage
import io.github.hazymorning.malu.ui.Toasts
import io.github.hazymorning.malu.ui.openLink
import io.github.hazymorning.malu.ui.rememberToaster
import io.github.hazymorning.malu.ui.theme.Icons
import io.github.hazymorning.malu.ui.theme.MaluTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.ByteArrayInputStream
import java.security.cert.X509Certificate
import java.util.UUID
import kotlin.math.roundToInt

private enum class LoginPhase { LOADING, SHOWN, SIGNING_IN, PAGE_FAILED, REJECTED, FAILED }

/** Home Assistant's own login page; the app only catches the redirect at its end. */
@Composable
fun LoginScreen(graph: AppGraph, url: String?, onBack: () -> Unit, onSignedIn: () -> Unit) {
    var base by remember(url) { mutableStateOf(url?.toHttpUrlOrNull()) }
    val state = rememberSaveable { UUID.randomUUID().toString() }
    var phase by remember { mutableStateOf(LoginPhase.LOADING) }
    var attempt by remember { mutableIntStateOf(0) }
    var untrusted by remember { mutableStateOf<ServerCheck.Result.Untrusted?>(null) }
    if (url == null) {
        LaunchedEffect(attempt) {
            base = null
            var refused: ServerCheck.Result.Untrusted? = null
            base = graph.routing.candidates(again = true).firstNotNullOfOrNull { address ->
                when (val result = ServerCheck.check(graph.http, graph.trust, address.toString())) {
                    is ServerCheck.Result.Ok -> result.url
                    is ServerCheck.Result.Untrusted -> {
                        if (refused == null) refused = result
                        null
                    }
                    is ServerCheck.Result.Failed -> null
                }
            }
            // A certificate is asked about only when no address leads to the login without it.
            if (base == null) {
                untrusted = refused
                if (refused == null) phase = LoginPhase.PAGE_FAILED
            }
        }
    }
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val toaster = rememberToaster()
    val signedIn by rememberUpdatedState(onSignedIn)
    val palette = MaluTheme.palette

    fun finish(result: Result<String>) {
        val address = base ?: return
        if (phase == LoginPhase.SIGNING_IN) return
        val code = result.getOrElse {
            phase = LoginPhase.REJECTED
            return
        }
        phase = LoginPhase.SIGNING_IN
        scope.launch {
            phase = try {
                graph.signIn(address, code)
                WebStorage.getInstance().deleteOrigin(address.newBuilder().encodedPath("/").build().toString().removeSuffix("/"))
                signedIn()
                LoginPhase.SIGNING_IN
            } catch (e: CancellationException) {
                throw e
            } catch (e: AuthRejectedException) {
                LoginPhase.REJECTED
            } catch (e: Exception) {
                LoginPhase.FAILED
            }
        }
    }

    val address = base
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Spacing.section)) {
        PageHeader(
            title = stringResource(R.string.login_title),
            hint = address?.host?.let { stringResource(R.string.login_subtitle, it) },
            onBack = onBack,
            modifier = Modifier.statusBarsPadding().padding(horizontal = Spacing.edge),
        )
        Box(Modifier.fillMaxWidth().weight(1f).imePadding().navigationBarsPadding()) {
            if (address != null && phase != LoginPhase.PAGE_FAILED) {
                LoginPage(
                    attempt = attempt,
                    start = graph.auth.authorizeUrl(address, state).toString(),
                    host = address.host,
                    trusts = graph.trust::trusts,
                    onRedirect = { redirect -> graph.auth.codeFromRedirect(redirect, state) },
                    onResult = ::finish,
                    onShown = { if (phase == LoginPhase.LOADING) phase = LoginPhase.SHOWN },
                    onFailed = { if (phase == LoginPhase.LOADING || phase == LoginPhase.SHOWN) phase = LoginPhase.PAGE_FAILED },
                    onLink = { link ->
                        if (!context.openLink(link)) toaster.say(resources.getString(R.string.problem_link, link.toString()))
                    },
                )
            }
            when (phase) {
                LoginPhase.LOADING -> LinearProgressIndicator(
                    color = palette.accent,
                    trackColor = palette.sunken,
                    modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
                )
                LoginPhase.SHOWN -> Unit
                LoginPhase.SIGNING_IN -> Surface(Modifier.fillMaxSize(), color = palette.canvas) {
                    StateMessage(
                        title = stringResource(R.string.login_signing_in),
                        loading = true,
                    )
                }
                else -> Surface(Modifier.fillMaxSize(), color = palette.canvas) {
                    val (title, message) = when (phase) {
                        LoginPhase.PAGE_FAILED if WebView.getCurrentWebViewPackage() == null ->
                            R.string.webview_missing_title to R.string.webview_missing_message
                        LoginPhase.PAGE_FAILED -> R.string.login_page_failed to R.string.login_page_failed_message
                        LoginPhase.REJECTED -> R.string.login_rejected to R.string.login_rejected_message
                        else -> R.string.login_failed to R.string.login_failed_message
                    }
                    StateMessage(
                        title = stringResource(title),
                        message = stringResource(message),
                        icon = Icons.Warning,
                        action = stringResource(R.string.action_try_again) to {
                            phase = LoginPhase.LOADING
                            attempt += 1
                        },
                        secondary = stringResource(R.string.action_back) to onBack,
                    )
                }
            }
            Toasts(toaster, Modifier.align(Alignment.BottomCenter))
        }
    }

    untrusted?.let { asked ->
        CertificateQuestion(
            host = asked.url.host,
            certificate = asked.certificate,
            onTrust = {
                untrusted = null
                graph.trust.accept(asked.url, asked.certificate)
                attempt += 1
            },
            onDismiss = {
                untrusted = null
                phase = LoginPhase.PAGE_FAILED
            },
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun LoginPage(
    attempt: Int,
    start: String,
    host: String,
    trusts: (String, Int, X509Certificate) -> Boolean,
    onRedirect: (String) -> Result<String>?,
    onResult: (Result<String>) -> Unit,
    onShown: () -> Unit,
    onFailed: () -> Unit,
    onLink: (Uri) -> Unit,
) {
    val redirect by rememberUpdatedState(onRedirect)
    val trusted by rememberUpdatedState(trusts)
    val result by rememberUpdatedState(onResult)
    val shown by rememberUpdatedState(onShown)
    val failed by rememberUpdatedState(onFailed)
    val link by rememberUpdatedState(onLink)
    key(attempt) {
        AndroidView(
            factory = { context ->
                // Without a WebView, or while it updates, there is no page to show.
                val page = try {
                    WebView(context)
                } catch (e: RuntimeException) {
                    failed()
                    return@AndroidView View(context)
                }
                page.apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.textZoom = (context.resources.configuration.fontScale * 100).roundToInt()
                    // What the login page writes to its console may name the user or the server: outside a debug build
                    // it stays out of the log.
                    val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
                    webChromeClient = object : WebChromeClient() {
                        override fun onConsoleMessage(message: ConsoleMessage): Boolean = !debuggable

                        // The login page's dialogs never show, so none can pose as the app's.
                        override fun onJsAlert(view: WebView, url: String?, message: String?, result: JsResult): Boolean {
                            result.cancel()
                            return true
                        }

                        override fun onJsConfirm(view: WebView, url: String?, message: String?, result: JsResult): Boolean {
                            result.cancel()
                            return true
                        }

                        override fun onJsPrompt(
                            view: WebView,
                            url: String?,
                            message: String?,
                            defaultValue: String?,
                            result: JsPromptResult,
                        ): Boolean {
                            result.cancel()
                            return true
                        }

                        override fun onJsBeforeUnload(view: WebView, url: String?, message: String?, result: JsResult): Boolean {
                            result.confirm()
                            return true
                        }
                    }
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                            val target = request.url.toString()
                            redirect(target)?.let {
                                result(it)
                                return true
                            }
                            if (request.isForMainFrame && request.url.host != host) {
                                // A link off the server opens in the browser, and only on a tap: the login page cannot
                                // start other apps by itself.
                                if (request.hasGesture() && request.url.scheme in setOf("http", "https", "mailto")) link(request.url)
                                return true
                            }
                            return false
                        }

                        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                            val caught = redirect(request.url.toString()) ?: return null
                            view.post { result(caught) }
                            return WebResourceResponse("text/plain", "utf-8", 204, "No Content", emptyMap(), ByteArrayInputStream(ByteArray(0)))
                        }

                        override fun onPageFinished(view: WebView, url: String?) {
                            shown()
                        }

                        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                            if (request.isForMainFrame) failed()
                        }

                        // It goes on only with the exact certificate the user trusted at this host and port.
                        @SuppressLint("WebViewClientOnReceivedSslError")
                        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                            val at = error.url.toHttpUrlOrNull()
                            val certificate = error.certificate.x509Certificate
                            if (at != null && certificate != null && trusted(at.host, at.port, certificate)) {
                                handler.proceed()
                            } else {
                                handler.cancel()
                                if (at?.host == host) failed()
                            }
                        }

                        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                            failed()
                            return true
                        }
                    }
                    loadUrl(start)
                }
            },
            onRelease = { (it as? WebView)?.destroy() },
            modifier = Modifier.fillMaxSize(),
        )
    }
}
