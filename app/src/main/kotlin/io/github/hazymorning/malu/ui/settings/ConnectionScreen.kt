package io.github.hazymorning.malu.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.Here
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.ha.ConnectionStatus
import io.github.hazymorning.malu.ha.LocalAddress
import io.github.hazymorning.malu.ha.NetworkFingerprint
import io.github.hazymorning.malu.ha.normalizeServerUrl
import io.github.hazymorning.malu.ui.BandRow
import io.github.hazymorning.malu.ui.DiscardQuestion
import io.github.hazymorning.malu.ui.Field
import io.github.hazymorning.malu.ui.GroupedPage
import io.github.hazymorning.malu.ui.Question
import io.github.hazymorning.malu.ui.QuietButton
import io.github.hazymorning.malu.ui.Route
import io.github.hazymorning.malu.ui.SaveBar
import io.github.hazymorning.malu.ui.SettingsGroup
import io.github.hazymorning.malu.ui.onboarding.CertificateQuestion
import io.github.hazymorning.malu.ui.onboarding.HomeQuestion
import io.github.hazymorning.malu.ui.rememberToaster
import io.github.hazymorning.malu.ui.theme.Icons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ConnectionScreen(graph: AppGraph, onBack: () -> Unit, onNavigate: (Route) -> Unit) {
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val toaster = rememberToaster()
    val server by graph.servers.server.collectAsStateWithLifecycle()
    val status by graph.connection.status.collectAsStateWithLifecycle()
    val given = listOf(server?.internalUrl.orEmpty(), server?.externalUrl.orEmpty())
    // What the fields hold unless the user types: Home Assistant may name other addresses while the page is open.
    var filled by rememberSaveable { mutableStateOf(given) }
    val internalField = rememberTextFieldState(given[0])
    val externalField = rememberTextFieldState(given[1])
    val internal = internalField.text.toString()
    val external = externalField.text.toString()
    var internalError by remember { mutableStateOf<String?>(null) }
    var externalError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(internalField) { snapshotFlow { internalField.text.toString() }.collect { internalError = null } }
    LaunchedEffect(externalField) { snapshotFlow { externalField.text.toString() }.collect { externalError = null } }
    var confirmLogout by rememberSaveable { mutableStateOf(false) }
    var confirmHome by rememberSaveable { mutableStateOf<String?>(null) }
    // Home networks matter only to a server with an http address.
    val plain = remember(server) { server?.addresses?.any { !it.isHttps } == true }
    val refused by graph.routing.localRefused.collectAsStateWithLifecycle(false)
    val network by graph.routing.network.collectAsStateWithLifecycle()
    val here = Here.of(network, server)
    // A question about one network is dropped once the phone is on another.
    LaunchedEffect(here?.id) { if (here?.id != confirmHome) confirmHome = null }
    var signingOut by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf<ConnectionStatus.CertificateChanged?>(null) }
    val changed = listOf(internal.trim(), external.trim()) != filled
    fun fill(internal: String, external: String) {
        internalField.setTextAndPlaceCursorAtEnd(internal)
        externalField.setTextAndPlaceCursorAtEnd(external)
        filled = listOf(internal, external)
    }
    LaunchedEffect(given) { if (!changed && given != filled) fill(given[0], given[1]) }
    // A way off the page that waits for the user to discard the changed addresses.
    var held by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun leave(move: () -> Unit) {
        if (changed) held = move else move()
    }
    BackHandler(enabled = changed) { leave(onBack) }
    val guard = LocalLeaveGuard.current
    DisposableEffect(guard, changed) {
        val ask: (() -> Unit) -> Unit = ::leave
        guard?.ask = ask
        onDispose { if (guard?.ask === ask) guard.ask = null }
    }

    fun save() {
        scope.launch {
            val local = internal.trim().takeIf { it.isNotEmpty() }?.let(::normalizeServerUrl)
            val outside = external.trim().takeIf { it.isNotEmpty() }?.let(::normalizeServerUrl)
            internalError = when {
                internal.isBlank() && external.isBlank() -> resources.getString(R.string.address_required)
                internal.isNotBlank() && local == null -> resources.getString(R.string.address_invalid)
                local != null && !withContext(Dispatchers.IO) { LocalAddress.allowed(local) } ->
                    resources.getString(R.string.address_insecure)
                else -> null
            }
            externalError = when {
                external.isNotBlank() && outside == null -> resources.getString(R.string.address_invalid)
                outside != null && !outside.isHttps -> resources.getString(R.string.address_external_https)
                else -> null
            }
            if (internalError != null || externalError != null) return@launch
            // The address used to sign in becomes one of these two, so that every address is the user's choice.
            val main = (local ?: outside)?.toString() ?: return@launch
            graph.servers.update {
                it?.copy(
                    url = main,
                    internalUrl = local?.toString(),
                    externalUrl = outside?.toString(),
                    lastUrl = null,
                    addressesSet = true,
                )
            }
            fill(local?.toString().orEmpty(), outside?.toString().orEmpty())
            graph.connection.retry(closeSession = true)
            toaster.say(resources.getString(R.string.addresses_saved))
        }
    }

    GroupedPage(
        title = server?.name ?: stringResource(R.string.connection_title),
        onBack = { leave(onBack) },
        hint = server?.url?.let(::breakable),
        toaster = toaster,
        bottomBar = if (changed) {
            { SaveBar(dirty = true, onSave = ::save, modifier = Modifier.navigationBarsPadding(), label = stringResource(R.string.connection_save)) }
        } else {
            null
        },
        modifier = Modifier.imePadding(),
    ) {
        val newCertificate = status as? ConnectionStatus.CertificateChanged
        SettingsGroup {
            band {
                BandRow(
                    title = statusText(status, refused),
                    glyph = Icons.Home,
                    busy = status == ConnectionStatus.Connecting,
                    trailingControl = when {
                        status == ConnectionStatus.LoginRequired || refused -> {
                            { QuietButton(stringResource(R.string.connection_sign_in_again), { onNavigate(Route.Login()) }) }
                        }
                        newCertificate != null -> {
                            { QuietButton(stringResource(R.string.connection_certificate_check), { checking = newCertificate }) }
                        }
                        status is ConnectionStatus.Connected || status == ConnectionStatus.Connecting -> null
                        else -> {
                            { QuietButton(stringResource(R.string.connection_retry), { graph.connection.retry(closeSession = true) }) }
                        }
                    },
                )
            }
        }
        Field(
            state = internalField,
            label = stringResource(R.string.connection_internal),
            placeholder = stringResource(R.string.connection_internal_placeholder),
            error = internalError,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
        )
        Field(
            state = externalField,
            label = stringResource(R.string.connection_external),
            placeholder = stringResource(R.string.connection_external_placeholder),
            error = externalError,
            hint = stringResource(R.string.connection_external_hint),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
        )
        if (plain) {
            val shown = here
            HomeNetworkGroup(
                here = shown,
                others = if (shown == null) 0 else server?.homeNetworks.orEmpty().size - if (shown.home) 1 else 0,
                onConfirm = { confirmHome = shown?.id },
                onForget = { shown?.let { graph.routing.forgetHome(it.id) } },
                onForgetOthers = { graph.routing.forgetOtherHomes(keep = shown?.takeIf { it.home }?.id) },
            )
        }
        SettingsGroup(label = stringResource(R.string.connection_account)) {
            band {
                BandRow(
                    title = stringResource(R.string.connection_sign_in_again),
                    glyph = Icons.Refresh,
                    onClick = { onNavigate(Route.Login()) },
                )
            }
            band {
                BandRow(
                    title = stringResource(R.string.connection_logout),
                    glyph = Icons.Logout,
                    onClick = { confirmLogout = true },
                )
            }
        }
    }

    checking?.let { changed ->
        CertificateQuestion(
            host = changed.host,
            certificate = changed.certificate,
            onTrust = {
                checking = null
                graph.trustNewCertificate(changed)
            },
            onDismiss = { checking = null },
        )
    }

    held?.let { move ->
        DiscardQuestion(
            onDiscard = {
                held = null
                move()
            },
            onKeep = { held = null },
        )
    }

    here?.takeIf { it.id == confirmHome }?.let { asked ->
        HomeQuestion(
            here = asked,
            onHome = {
                confirmHome = null
                graph.routing.makeHome(asked.id)
            },
            onDismiss = { confirmHome = null },
        )
    }

    if (confirmLogout) {
        Question(
            title = stringResource(R.string.logout_title),
            yes = stringResource(R.string.connection_logout),
            onYes = {
                signingOut = true
                scope.launch { graph.signOut() }
            },
            onNo = { confirmLogout = false },
            busy = signingOut,
        ) {
            Text(stringResource(R.string.logout_message))
        }
    }
}

/** The network the phone is on, and whether Malu takes it for the server's home: only the user can say it is. */
@Composable
private fun HomeNetworkGroup(
    here: Here?,
    others: Int,
    onConfirm: () -> Unit,
    onForget: () -> Unit,
    onForgetOthers: () -> Unit,
) {
    SettingsGroup(label = stringResource(R.string.home_network_title)) {
        band {
            BandRow(
                title = stringResource(
                    when (here?.kind) {
                        null -> R.string.home_network_none
                        NetworkFingerprint.Kind.WIFI -> R.string.home_network_wifi
                        NetworkFingerprint.Kind.VPN -> R.string.home_network_vpn
                        NetworkFingerprint.Kind.CELLULAR -> R.string.home_network_cellular
                        else -> R.string.home_network_this
                    },
                ),
                state = when {
                    here == null -> null
                    !here.canBeHome -> stringResource(R.string.home_network_never)
                    here.home && !here.carries -> stringResource(R.string.home_network_not_carried)
                    here.home -> stringResource(R.string.home_network_yes)
                    else -> stringResource(R.string.home_network_no)
                },
                glyph = if (here == null) Icons.Offline else Icons.Home,
                trailingControl = when {
                    here == null || !here.canBeHome -> null
                    here.home -> {
                        { QuietButton(stringResource(R.string.home_network_forget), onForget) }
                    }
                    else -> {
                        { QuietButton(stringResource(R.string.home_network_confirm), onConfirm) }
                    }
                },
            )
        }
        if (others > 0) {
            band {
                BandRow(
                    title = stringResource(R.string.home_network_others),
                    state = pluralStringResource(R.plurals.home_network_others_count, others, others),
                    glyph = Icons.Home,
                    trailingControl = { QuietButton(stringResource(R.string.home_network_forget), onForgetOthers) },
                )
            }
        }
    }
}
