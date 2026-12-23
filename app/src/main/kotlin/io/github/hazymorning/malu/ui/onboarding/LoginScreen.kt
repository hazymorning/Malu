package io.github.hazymorning.malu.ui.onboarding

import android.webkit.WebStorage
import android.webkit.WebView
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
import androidx.compose.runtime.Stable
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
import androidx.compose.ui.res.stringResource
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ha.AuthRejectedException
import io.github.hazymorning.malu.ha.ServerCheck
import io.github.hazymorning.malu.ui.CertificateQuestion
import io.github.hazymorning.malu.ui.PageHeader
import io.github.hazymorning.malu.ui.StateMessage
import io.github.hazymorning.malu.ui.Toasts
import io.github.hazymorning.malu.ui.rememberToaster
import io.github.hazymorning.malu.ui.theme.Icons
import io.github.hazymorning.malu.ui.theme.MaluTheme
import io.github.hazymorning.malu.util.attempt
import io.github.hazymorning.malu.web.openLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.UUID

private enum class LoginPhase { LOADING, SHOWN, SIGNING_IN, PAGE_FAILED, REJECTED, FAILED }

/** A login at the address given, or else at whichever of the server's own answers first. */
@Stable
private class LoginState(private val graph: AppGraph, private val scope: CoroutineScope, given: HttpUrl?) {
    var address by mutableStateOf(given)
        private set
    var phase by mutableStateOf(LoginPhase.LOADING)
        private set

    var untrusted by mutableStateOf<ServerCheck.Result.Untrusted?>(null)
        private set

    var attempts by mutableIntStateOf(0)
        private set

    suspend fun findAddress() {
        address = null
        var refused: ServerCheck.Result.Untrusted? = null
        address = graph.addresses.candidates(includeSkipped = true).firstNotNullOfOrNull { candidate ->
            when (val result = ServerCheck.check(graph.http, graph.trust, candidate.toString())) {
                is ServerCheck.Result.Ok -> result.url
                is ServerCheck.Result.Untrusted -> {
                    if (refused == null) refused = result
                    null
                }
                is ServerCheck.Result.Failed -> null
            }
        }
        // A certificate is asked about only when no address leads to the login without it.
        if (address == null) {
            untrusted = refused
            if (refused == null) phase = LoginPhase.PAGE_FAILED
        }
    }

    fun signIn(result: Result<String>, onSignedIn: () -> Unit) {
        val address = address
        if (address == null || phase == LoginPhase.SIGNING_IN) return
        val code = result.getOrElse {
            phase = LoginPhase.REJECTED
            return
        }
        phase = LoginPhase.SIGNING_IN
        scope.launch {
            attempt {
                graph.signIn(address, code)
                WebStorage.getInstance().deleteOrigin(address.newBuilder().encodedPath("/").build().toString().removeSuffix("/"))
                onSignedIn()
            }.onFailure { phase = if (it is AuthRejectedException) LoginPhase.REJECTED else LoginPhase.FAILED }
        }
    }

    fun pageShown() {
        if (phase == LoginPhase.LOADING) phase = LoginPhase.SHOWN
    }

    fun pageFailed() {
        if (phase == LoginPhase.LOADING || phase == LoginPhase.SHOWN) phase = LoginPhase.PAGE_FAILED
    }

    fun retry() {
        phase = LoginPhase.LOADING
        attempts++
    }

    fun trust(server: ServerCheck.Result.Untrusted) {
        untrusted = null
        graph.trust.accept(server.url, server.certificate)
        attempts++
    }

    fun declineCertificate() {
        untrusted = null
        phase = LoginPhase.PAGE_FAILED
    }
}

@Composable
fun LoginScreen(graph: AppGraph, url: String?, onBack: () -> Unit, onSignedIn: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val toaster = rememberToaster()
    val login = remember(url) { LoginState(graph, scope, url?.toHttpUrlOrNull()) }
    val key = rememberSaveable { UUID.randomUUID().toString() }
    val signedIn by rememberUpdatedState(onSignedIn)
    if (url == null) LaunchedEffect(login.attempts) { login.findAddress() }

    val address = login.address
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Spacing.section)) {
        PageHeader(
            title = stringResource(R.string.login_title),
            hint = address?.host?.let { stringResource(R.string.login_subtitle, it) },
            onBack = onBack,
            modifier = Modifier.statusBarsPadding().padding(horizontal = Spacing.edge),
        )
        Box(Modifier.fillMaxWidth().weight(1f).imePadding().navigationBarsPadding()) {
            if (address != null && login.phase != LoginPhase.PAGE_FAILED) {
                key(login.attempts) {
                    LoginPage(
                        graph,
                        address,
                        key,
                        onResult = { result -> login.signIn(result) { signedIn() } },
                        onShown = login::pageShown,
                        onFailed = login::pageFailed,
                        onLink = { link -> if (!context.openLink(link)) toaster.say(R.string.problem_link, link) },
                    )
                }
            }
            LoginProgress(login.phase, onRetry = login::retry, onBack)
            Toasts(toaster, Modifier.align(Alignment.BottomCenter))
        }
    }

    login.untrusted?.let { server ->
        CertificateQuestion(server.url.host, server.certificate, onTrust = { login.trust(server) }, onDismiss = login::declineCertificate)
    }
}

@Composable
private fun LoginProgress(phase: LoginPhase, onRetry: () -> Unit, onBack: () -> Unit) {
    val palette = MaluTheme.palette
    when (phase) {
        LoginPhase.LOADING -> LinearProgressIndicator(color = palette.accent, trackColor = palette.sunken, modifier = Modifier.fillMaxWidth())
        LoginPhase.SHOWN -> Unit
        LoginPhase.SIGNING_IN -> Surface(Modifier.fillMaxSize(), color = palette.canvas) {
            StateMessage(title = stringResource(R.string.login_signing_in), loading = true)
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
                action = stringResource(R.string.action_try_again) to onRetry,
                secondary = stringResource(R.string.action_back) to onBack,
            )
        }
    }
}
