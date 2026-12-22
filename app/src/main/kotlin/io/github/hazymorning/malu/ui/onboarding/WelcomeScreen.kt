package io.github.hazymorning.malu.ui.onboarding

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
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
import io.github.hazymorning.malu.ui.Field
import io.github.hazymorning.malu.ui.PrimaryButton
import io.github.hazymorning.malu.ui.SettingsGroup
import io.github.hazymorning.malu.ui.theme.Icons
import io.github.hazymorning.malu.ui.theme.MaluTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

/** The first screen: what Malu is, the Home Assistant found at home, and the address for any other. */
@Composable
fun WelcomeScreen(graph: AppGraph, onServer: (String) -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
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
    val address = rememberTextFieldState()
    var checking by remember { mutableStateOf<Checking?>(null) }
    var rowError by remember { mutableStateOf<Pair<String, String>?>(null) }
    var fieldError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(address) { snapshotFlow { address.text.toString() }.collect { fieldError = null } }
    var untrusted by remember { mutableStateOf<Pair<ServerCheck.Result.Untrusted, () -> Unit>?>(null) }

    fun connect(input: String, fromRow: Boolean) {
        if (checking != null || input.isBlank()) return
        checking = if (fromRow) Checking.Found(input) else Checking.Typed
        rowError = null
        fieldError = null
        scope.launch {
            try {
                when (val result = ServerCheck.check(graph.http, graph.trust, input)) {
                    is ServerCheck.Result.Ok -> onServer(result.url.toString())
                    is ServerCheck.Result.Untrusted -> untrusted = result to { connect(input, fromRow) }
                    is ServerCheck.Result.Failed -> {
                        val message = when (result.problem) {
                            ServerCheck.Problem.INVALID -> resources.getString(R.string.address_invalid)
                            ServerCheck.Problem.INSECURE -> resources.getString(R.string.address_insecure)
                            ServerCheck.Problem.UNREACHABLE -> resources.getString(R.string.address_unreachable, result.host)
                            ServerCheck.Problem.NOT_HOME_ASSISTANT -> resources.getString(R.string.address_not_home_assistant, result.host)
                        }
                        if (fromRow) rowError = input to message else fieldError = message
                    }
                }
            } finally {
                checking = null
            }
        }
    }

    WelcomeContent(
        found = found,
        searching = found.isEmpty() && !failed && !searchedLong,
        address = address,
        checking = checking,
        rowError = rowError,
        fieldError = fieldError,
        onPick = { connect(it, fromRow = true) },
        onConnect = { connect(address.text.toString(), fromRow = false) },
    )

    untrusted?.let { (result, again) ->
        CertificateQuestion(
            host = result.url.host,
            certificate = result.certificate,
            onTrust = {
                untrusted = null
                graph.trust.accept(result.url, result.certificate)
                again()
            },
            onDismiss = { untrusted = null },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WelcomeContent(
    found: List<Discovery.Found>,
    searching: Boolean,
    address: TextFieldState,
    checking: Checking?,
    rowError: Pair<String, String>?,
    fieldError: String?,
    onPick: (String) -> Unit,
    onConnect: () -> Unit,
) {
    val palette = MaluTheme.palette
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
            Text(stringResource(R.string.welcome_message), style = MaterialTheme.typography.bodyLarge, color = palette.inkMuted)
        }
        Box(Modifier.animateContentSize().semantics { liveRegion = LiveRegionMode.Polite }) {
            if (found.isEmpty()) {
                SearchLine(searching)
            } else {
                SettingsGroup(label = stringResource(R.string.welcome_found)) {
                    found.forEach { server ->
                        band {
                            val error = rowError?.takeIf { it.first == server.url }?.second
                            val mine = checking == Checking.Found(server.url)
                            BandRow(
                                title = server.name,
                                state = error ?: server.url.removeSuffix("/"),
                                stateColor = if (error != null) palette.danger else palette.inkMuted,
                                stateLines = if (error != null) ERROR_LINES else 1,
                                glyph = Icons.Home,
                                busy = mine,
                                enabled = checking == null || mine,
                                onClick = { onPick(server.url) },
                                onClickLabel = if (error != null) stringResource(R.string.action_try_again) else null,
                            )
                        }
                    }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.action)) {
            Field(
                state = address,
                label = stringResource(if (found.isEmpty()) R.string.address_label else R.string.address_label_other),
                placeholder = stringResource(R.string.address_placeholder),
                error = fieldError,
                hint = stringResource(R.string.address_hint),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Go,
                    autoCorrectEnabled = false,
                ),
                onKeyboardAction = { onConnect() },
                enabled = checking == null,
                fieldModifier = Modifier
                    .testTag("server-address")
                    .onFocusChanged { typing = it.isFocused },
            )
            PrimaryButton(
                text = stringResource(if (checking == Checking.Typed) R.string.address_checking else R.string.address_continue),
                onClick = {
                    scope.launch { button.bringIntoView() }
                    onConnect()
                },
                enabled = address.text.isNotBlank() && (checking == null || checking == Checking.Typed),
                busy = checking == Checking.Typed,
                modifier = Modifier.fillMaxWidth().bringIntoViewRequester(button).testTag("connect"),
            )
        }
    }
}

@Composable
private fun SearchLine(searching: Boolean) {
    val palette = MaluTheme.palette
    Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.inset), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(Sizes.glyph), contentAlignment = Alignment.Center) {
            if (searching) {
                CircularProgressIndicator(color = palette.ink, strokeWidth = Sizes.stroke, modifier = Modifier.size(Sizes.spinner))
            } else {
                Icon(Icons.Search, contentDescription = null, tint = palette.inkFaint, modifier = Modifier.size(Sizes.glyph))
            }
        }
        Spacer(Modifier.width(Spacing.glyph))
        Text(
            stringResource(if (searching) R.string.welcome_searching else R.string.welcome_nothing_found),
            style = MaterialTheme.typography.bodyLarge,
            color = palette.inkMuted,
        )
    }
}

/** The address being checked: that of a server found at home, or the one typed. */
private sealed interface Checking {
    data class Found(val url: String) : Checking
    data object Typed : Checking
}

private const val SEARCH_TIME = 8_000L
private const val ERROR_LINES = 3
