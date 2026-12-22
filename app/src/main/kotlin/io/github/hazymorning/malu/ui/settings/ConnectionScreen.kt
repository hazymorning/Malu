package io.github.hazymorning.malu.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.data.Server
import io.github.hazymorning.malu.ha.ConnectionStatus
import io.github.hazymorning.malu.ha.NetworkFingerprint
import io.github.hazymorning.malu.ui.BandRow
import io.github.hazymorning.malu.ui.CertificateQuestion
import io.github.hazymorning.malu.ui.CurrentNetwork
import io.github.hazymorning.malu.ui.GroupedPage
import io.github.hazymorning.malu.ui.HomeQuestion
import io.github.hazymorning.malu.ui.Question
import io.github.hazymorning.malu.ui.QuietButton
import io.github.hazymorning.malu.ui.Route
import io.github.hazymorning.malu.ui.SaveBar
import io.github.hazymorning.malu.ui.SettingsGroup
import io.github.hazymorning.malu.ui.rememberToaster
import io.github.hazymorning.malu.ui.theme.Icons
import kotlinx.coroutines.launch

@Composable
fun ConnectionScreen(graph: AppGraph, onBack: () -> Unit, onNavigate: (Route) -> Unit) {
    val scope = rememberCoroutineScope()
    val toaster = rememberToaster()
    val server by graph.servers.server.collectAsStateWithLifecycle()
    val addresses = rememberAddressInputs(server)
    val leave = rememberLeaveConfirmation(unsaved = addresses.changed)
    val signIn = { onNavigate(Route.Login()) }
    BackHandler(enabled = addresses.changed) { leave(onBack) }

    fun save() {
        scope.launch {
            if (!addresses.save(graph.servers)) return@launch
            graph.connection.retry(closeSession = true)
            toaster.say(R.string.addresses_saved)
        }
    }

    GroupedPage(
        title = server?.name ?: stringResource(R.string.home_assistant),
        onBack = { leave(onBack) },
        toaster = toaster,
        hint = server?.url?.let(::breakable),
        bottomBar = if (addresses.changed) {
            { SaveBar(dirty = true, onSave = ::save, modifier = Modifier.navigationBarsPadding(), label = stringResource(R.string.connection_save)) }
        } else {
            null
        },
        modifier = Modifier.imePadding(),
    ) {
        StatusGroup(graph, signIn)
        AddressField(addresses.internal, R.string.connection_internal, R.string.connection_internal_placeholder)
        AddressField(
            addresses.external,
            R.string.connection_external,
            R.string.connection_external_placeholder,
            hint = stringResource(R.string.connection_external_hint),
        )
        // Home networks matter only to a server with an http address.
        server?.takeIf { it.addresses.any { address -> !address.isHttps } }?.let { HomeNetworkGroup(graph, it) }
        AccountGroup(graph, signIn)
    }
}

@Composable
private fun StatusGroup(graph: AppGraph, onSignIn: () -> Unit) {
    val status by graph.connection.status.collectAsStateWithLifecycle()
    val refused by graph.routing.localRefused.collectAsStateWithLifecycle(false)
    var checking by remember { mutableStateOf<ConnectionStatus.CertificateChanged?>(null) }
    val current = status
    val action: Pair<Int, () -> Unit>? = when {
        current == ConnectionStatus.LoginRequired || refused -> R.string.connection_sign_in_again to onSignIn
        current is ConnectionStatus.CertificateChanged -> R.string.connection_certificate_check to { checking = current }
        current is ConnectionStatus.Connected || current == ConnectionStatus.Connecting -> null
        else -> R.string.action_connect to { graph.connection.retry(closeSession = true) }
    }
    SettingsGroup {
        band {
            BandRow(
                title = statusText(current, refused),
                glyph = Icons.Home,
                busy = current == ConnectionStatus.Connecting,
                trailingControl = action?.let { (label, onClick) -> { QuietButton(stringResource(label), onClick) } },
            )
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
}

@Composable
private fun HomeNetworkGroup(graph: AppGraph, server: Server) {
    val network by graph.addresses.network.collectAsStateWithLifecycle()
    val current = CurrentNetwork.of(network, server)
    var asked by rememberSaveable { mutableStateOf<String?>(null) }
    // A question about one network is dropped once the phone is on another.
    LaunchedEffect(current?.id) { if (current?.id != asked) asked = null }
    SettingsGroup(label = stringResource(R.string.home_network_title)) {
        band {
            BandRow(
                title = stringResource(
                    when (current?.kind) {
                        null -> R.string.home_network_none
                        NetworkFingerprint.Kind.WIFI -> R.string.home_network_wifi
                        NetworkFingerprint.Kind.VPN -> R.string.home_network_vpn
                        NetworkFingerprint.Kind.CELLULAR -> R.string.home_network_cellular
                        else -> R.string.home_network_this
                    },
                ),
                state = when {
                    current == null -> null
                    !current.canBeHome -> stringResource(R.string.home_network_never)
                    current.isHome && !current.carriesServer -> stringResource(R.string.home_network_not_carried)
                    current.isHome -> stringResource(R.string.home_network_yes)
                    else -> stringResource(R.string.home_network_no)
                },
                glyph = if (current == null) Icons.Offline else Icons.Home,
                trailingControl = when {
                    current == null || !current.canBeHome -> null
                    current.isHome -> {
                        { QuietButton(stringResource(R.string.home_network_forget), { graph.routing.forgetHome(current.id) }) }
                    }
                    else -> {
                        { QuietButton(stringResource(R.string.home_network_confirm), { asked = current.id }) }
                    }
                },
            )
        }
        val others = if (current == null) 0 else server.homeNetworks.size - if (current.isHome) 1 else 0
        if (others > 0) {
            band {
                BandRow(
                    title = stringResource(R.string.home_network_others),
                    state = pluralStringResource(R.plurals.home_network_others_count, others, others),
                    glyph = Icons.Home,
                    trailingControl = {
                        QuietButton(
                            stringResource(R.string.home_network_forget),
                            { graph.routing.forgetOtherHomes(keep = current?.takeIf { it.isHome }?.id) },
                        )
                    },
                )
            }
        }
    }
    current?.takeIf { it.id == asked }?.let {
        HomeQuestion(
            current = it,
            onHome = {
                asked = null
                graph.routing.makeHome(it.id)
            },
            onDismiss = { asked = null },
        )
    }
}

@Composable
private fun AccountGroup(graph: AppGraph, onSignIn: () -> Unit) {
    val scope = rememberCoroutineScope()
    var asking by rememberSaveable { mutableStateOf(false) }
    var signingOut by remember { mutableStateOf(false) }
    SettingsGroup(label = stringResource(R.string.connection_account)) {
        band { BandRow(title = stringResource(R.string.connection_sign_in_again), glyph = Icons.Refresh, onClick = onSignIn) }
        band { BandRow(title = stringResource(R.string.connection_logout), glyph = Icons.Logout, onClick = { asking = true }) }
    }
    if (asking) {
        Question(
            title = stringResource(R.string.logout_title),
            yes = stringResource(R.string.connection_logout),
            onYes = {
                signingOut = true
                scope.launch { graph.signOut() }
            },
            onNo = { asking = false },
            busy = signingOut,
        ) {
            Text(stringResource(R.string.logout_message))
        }
    }
}
