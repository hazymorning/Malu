package io.github.hazymorning.malu.ui.onboarding

import androidx.annotation.StringRes
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.design.Sizes
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ha.Discovery
import io.github.hazymorning.malu.ha.ServerCheck
import io.github.hazymorning.malu.ui.BandRow
import io.github.hazymorning.malu.ui.BrandMark
import io.github.hazymorning.malu.ui.CertificateQuestion
import io.github.hazymorning.malu.ui.Field
import io.github.hazymorning.malu.ui.PrimaryButton
import io.github.hazymorning.malu.ui.RowGlyph
import io.github.hazymorning.malu.ui.SettingsGroup
import io.github.hazymorning.malu.ui.theme.Icons
import io.github.hazymorning.malu.ui.theme.MaluTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
fun WelcomeScreen(graph: AppGraph, onServer: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val open by rememberUpdatedState(onServer)
    val check = remember(scope) { AddressCheck(graph, scope, onServer = { open(it) }) }
    val address = rememberTextFieldState()
    LaunchedEffect(address) { snapshotFlow { address.text.toString() }.collect { check.addressEdited() } }
    val search = rememberServerSearch()
    Column(
        Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .systemBarsPadding()
            .padding(horizontal = Spacing.edge)
            .padding(top = Spacing.top, bottom = Spacing.section),
        verticalArrangement = Arrangement.spacedBy(Spacing.section),
    ) {
        Box(Modifier.padding(horizontal = Spacing.inset)) { BrandMark(Sizes.mark) }
        Column(Modifier.padding(horizontal = Spacing.inset), verticalArrangement = Arrangement.spacedBy(Spacing.heading)) {
            Text(
                stringResource(R.string.welcome_title),
                style = MaterialTheme.typography.displaySmall,
                modifier = Modifier.semantics { heading() },
            )
            Text(stringResource(R.string.welcome_message), style = MaterialTheme.typography.bodyLarge, color = MaluTheme.palette.inkMuted)
        }
        Box(Modifier.animateContentSize().semantics { liveRegion = LiveRegionMode.Polite }) {
            if (search.found.isEmpty()) SearchLine(search.running) else FoundServers(search.found, check)
        }
        AddressForm(address, check, label = if (search.found.isEmpty()) R.string.address_label else R.string.address_label_other)
    }
    check.untrusted?.let { (from, server) ->
        CertificateQuestion(server.url.host, server.certificate, onTrust = { check.trust(from, server) }, onDismiss = check::declineCertificate)
    }
}

private sealed interface AddressSource {
    data class Found(val url: String) : AddressSource
    data object Typed : AddressSource
}

@Stable
private class AddressCheck(private val graph: AppGraph, private val scope: CoroutineScope, private val onServer: (String) -> Unit) {
    var running by mutableStateOf<AddressSource?>(null)
        private set
    var failure by mutableStateOf<Pair<AddressSource, ServerCheck.Result.Failed>?>(null)
        private set

    var untrusted by mutableStateOf<Pair<AddressSource, ServerCheck.Result.Untrusted>?>(null)
        private set

    fun failureOf(source: AddressSource) = failure?.takeIf { it.first == source }?.second

    fun start(source: AddressSource, address: String) {
        if (running != null || address.isBlank()) return
        running = source
        failure = null
        scope.launch {
            try {
                when (val result = ServerCheck.check(graph.http, graph.trust, address)) {
                    is ServerCheck.Result.Ok -> onServer(result.url.toString())
                    is ServerCheck.Result.Untrusted -> untrusted = source to result
                    is ServerCheck.Result.Failed -> failure = source to result
                }
            } finally {
                running = null
            }
        }
    }

    fun addressEdited() {
        if (failure?.first == AddressSource.Typed) failure = null
    }

    fun trust(source: AddressSource, server: ServerCheck.Result.Untrusted) {
        untrusted = null
        graph.trust.accept(server.url, server.certificate)
        start(source, server.url.toString())
    }

    fun declineCertificate() {
        untrusted = null
    }
}

private class ServerSearch(val found: List<Discovery.Found>, val running: Boolean)

/** After a while without any, the search goes on without saying so. */
@Composable
private fun rememberServerSearch(): ServerSearch {
    val context = LocalContext.current
    val discovery = remember { Discovery(context.applicationContext) }
    DisposableEffect(discovery) {
        discovery.start()
        onDispose { discovery.stop() }
    }
    val found by discovery.found.collectAsStateWithLifecycle()
    val failed by discovery.failed.collectAsStateWithLifecycle()
    var searchedLong by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(SEARCH_TIME)
        searchedLong = true
    }
    return ServerSearch(found, running = found.isEmpty() && !failed && !searchedLong)
}

@Composable
private fun SearchLine(searching: Boolean) {
    val palette = MaluTheme.palette
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Spacing.inset),
        horizontalArrangement = Arrangement.spacedBy(Spacing.glyph),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowGlyph(Icons.Search, busy = searching, tint = palette.inkFaint)
        Text(
            stringResource(if (searching) R.string.welcome_searching else R.string.welcome_nothing_found),
            style = MaterialTheme.typography.bodyLarge,
            color = palette.inkMuted,
        )
    }
}

@Composable
private fun FoundServers(found: List<Discovery.Found>, check: AddressCheck) {
    val palette = MaluTheme.palette
    SettingsGroup(label = stringResource(R.string.welcome_found)) {
        found.forEach { server ->
            band {
                val source = AddressSource.Found(server.url)
                val error = check.failureOf(source)?.text()
                val busy = check.running == source
                BandRow(
                    title = server.name,
                    state = error ?: server.url.removeSuffix("/"),
                    stateColor = if (error != null) palette.danger else palette.inkMuted,
                    stateLines = if (error != null) ERROR_LINES else 1,
                    glyph = Icons.Home,
                    busy = busy,
                    enabled = check.running == null || busy,
                    onClick = { check.start(source, server.url) },
                    onClickLabel = if (error != null) stringResource(R.string.action_try_again) else null,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddressForm(address: TextFieldState, check: AddressCheck, @StringRes label: Int) {
    val scope = rememberCoroutineScope()
    val button = remember { BringIntoViewRequester() }
    var typing by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val keyboard = WindowInsets.ime
    val keyboardTarget = WindowInsets.imeAnimationTarget
    // Each time the keyboard comes to rest over the typed address, the button moves into view above it.
    LaunchedEffect(typing) {
        if (!typing) return@LaunchedEffect
        snapshotFlow { keyboard.getBottom(density) to keyboardTarget.getBottom(density) }
            .filter { (now, target) -> target > 0 && now == target }
            .collect { button.bringIntoView() }
    }
    val busy = check.running == AddressSource.Typed
    val connect = { check.start(AddressSource.Typed, address.text.toString()) }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.action)) {
        Field(
            state = address,
            label = stringResource(label),
            placeholder = stringResource(R.string.address_placeholder),
            error = check.failureOf(AddressSource.Typed)?.text(),
            hint = stringResource(R.string.address_hint),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Go,
                autoCorrectEnabled = false,
            ),
            onKeyboardAction = { connect() },
            enabled = check.running == null,
            modifier = Modifier
                .testTag("server-address")
                .onFocusChanged { typing = it.isFocused },
        )
        PrimaryButton(
            text = stringResource(if (busy) R.string.status_connecting else R.string.action_connect),
            onClick = {
                scope.launch { button.bringIntoView() }
                connect()
            },
            enabled = address.text.isNotBlank() && (check.running == null || busy),
            busy = busy,
            modifier = Modifier.fillMaxWidth().bringIntoViewRequester(button).testTag("connect"),
        )
    }
}

@Composable
private fun ServerCheck.Result.Failed.text(): String = when (problem) {
    ServerCheck.Problem.INVALID -> stringResource(R.string.address_invalid)
    ServerCheck.Problem.INSECURE -> stringResource(R.string.address_insecure)
    ServerCheck.Problem.UNREACHABLE -> stringResource(R.string.address_unreachable, host)
    ServerCheck.Problem.NOT_HOME_ASSISTANT -> stringResource(R.string.address_not_home_assistant, host)
}

private const val SEARCH_TIME = 8_000L
private const val ERROR_LINES = 3
