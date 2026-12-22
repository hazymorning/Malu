package io.github.hazymorning.malu

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import io.github.hazymorning.malu.data.Server
import io.github.hazymorning.malu.data.ServerStore
import io.github.hazymorning.malu.ha.AddressPolicy
import io.github.hazymorning.malu.ha.ConnectionStatus
import io.github.hazymorning.malu.ha.HaConnection
import io.github.hazymorning.malu.ha.NetworkFingerprint
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Which of the server's addresses the app uses on the network the phone is on. */
class HomeRouting(private val servers: ServerStore, private val connection: HaConnection) {
    private val networkState = MutableStateFlow<NetworkFingerprint.Network?>(null)
    val network: StateFlow<NetworkFingerprint.Network?> = networkState.asStateFlow()

    private val awayState = MutableStateFlow(false)
    val away: StateFlow<Boolean> = awayState.asStateFlow()

    /** The http addresses that refused the login on this network, skipped until the next login. */
    private val refused = MutableStateFlow(emptySet<HttpUrl>())

    /** Whether the local address refused the login and no other one answers, which only a new login mends. */
    val localRefused: Flow<Boolean> = combine(refused, connection.status) { refused, status ->
        refused.isNotEmpty() && status !is ConnectionStatus.Connected
    }
    @Volatile private var plainHere: HttpUrl? = null

    /** The address pages and links go to: the connected one, or without a connection the one used last. */
    fun baseUrl(): HttpUrl? {
        val connected = (connection.status.value as? ConnectionStatus.Connected)?.baseUrl
        if (connected != null && (connected.isHttps || connected == plainHere)) return connected
        val server = servers.server.value ?: return null
        val last = (server.lastUrl ?: server.url).toHttpUrlOrNull()?.takeIf { it !in refused.value }
        val home = last != null && homeHere(server)?.carries(last) == true
        return AddressPolicy.fallback(last, server.addresses - refused.value, home)
    }

    /**
     * The server's addresses in the order to try them here. [again] is a login the user asked for: the address that
     * refused the last one may show its login page then.
     */
    fun candidates(again: Boolean = false): List<HttpUrl> {
        val server = servers.server.value
        if (server == null) {
            awayState.value = false
            return emptyList()
        }
        val current = network.value
        val home = AddressPolicy.home(current, server.homeNetworks)
        val all = usable(server, home)
        val tried = if (again || all.none { it.isHttps }) all else all - refused.value
        return AddressPolicy.candidates(tried, home = home != null, last = server.lastUrl?.toHttpUrlOrNull()).also {
            awayState.value = AddressPolicy.away(server.addresses, it, current, server.homeNetworks)
        }
    }

    /** Where the login that [base] gave may be renewed or revoked from here. */
    fun refreshBases(base: HttpUrl, server: Server): List<HttpUrl> {
        val home = homeHere(server)
        return AddressPolicy.refreshBases(base, usable(server, home) - refused.value, home != null)
    }

    /** Whether what [base] says about the server can be taken: only over https, or over http on a home network. */
    fun trusts(base: HttpUrl): Boolean = AddressPolicy.stillUsable(base, network.value, servers.server.value?.homeNetworks.orEmpty())

    /** On a network that only looks like home, an http address that refused the login may be another server. */
    fun refusedOverHttp(base: HttpUrl) {
        refused.update { it + base }
    }

    fun refused(base: HttpUrl): Boolean = base in refused.value

    /** Forgets what the last login met here. */
    fun reset() {
        refused.value = emptySet()
        awayState.value = false
    }

    /** Ends a session over http that no longer leads home over the network the phone is on. */
    fun checkPlain() {
        val base = (connection.status.value as? ConnectionStatus.Connected)?.baseUrl?.takeUnless { it.isHttps }
        val homes = servers.server.value?.homeNetworks.orEmpty()
        val leads = base != null && AddressPolicy.stillUsable(base, network.value, homes)
        plainHere = base?.takeIf { leads }
        if (base != null && !leads) connection.retry(closeSession = true)
    }

    /** Confirms the network [id] as the server's home, only while the phone is still on the network the user was shown. */
    fun makeHome(id: String) {
        val confirmed = network.value?.takeIf { it.id == id && it.canBeHome } ?: return
        refused.value = emptySet()
        servers.update { it?.withHomeNetwork(confirmed.id) }
        connection.retry(closeSession = true)
    }

    fun forgetHome(id: String) = forgetHomes { it != id }

    fun forgetOtherHomes(keep: String?) = forgetHomes { it == keep }

    private fun forgetHomes(kept: (String) -> Boolean) {
        servers.update { server -> server?.copy(homeNetworks = server.homeNetworks.filter(kept)) }
        checkPlain()
    }

    /** Away from home only https is used, so that no local name of the home goes to the DNS of another network. */
    private fun usable(server: Server, home: NetworkFingerprint.Network?): List<HttpUrl> =
        server.addresses.filter { it.isHttps || home?.carries(it) == true }

    private fun homeHere(server: Server): NetworkFingerprint.Network? = AddressPolicy.home(network.value, server.homeNetworks)

    /** A home confirmed under the network's former ID goes on under today's. */
    @Synchronized
    internal fun onNetwork(network: NetworkFingerprint.Network?) {
        val previous = networkState.value
        if (network == previous) return
        val former = network?.formerId?.takeIf { it != network.id }
        if (former != null) servers.update { it?.withHomeRenamed(former, network.id) }
        networkState.value = network
        if (network?.id != previous?.id) refused.value = emptySet()
        checkPlain()
        if (network != null) connection.retry()
    }

    fun watch(context: Context) {
        val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return
        val active = connectivity.activeNetwork
        val activeLink = active?.let(connectivity::getLinkProperties)
        val activeCapabilities = active?.let(connectivity::getNetworkCapabilities)
        onNetwork(activeLink?.let { NetworkFingerprint.of(it, activeCapabilities) })
        connectivity.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            private var current = active
            private var link = activeLink
            private var capabilities = activeCapabilities

            override fun onAvailable(network: Network) {
                if (network == current) return
                current = network
                link = null
                capabilities = null
                // Until Android describes the new network, none counts as home.
                onNetwork(null)
                // A session over the network the phone left would hang until it times out.
                connection.retry(closeSession = true)
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                if (network != current) return
                capabilities = networkCapabilities
                describe()
            }

            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                if (network != current) return
                link = linkProperties
                describe()
            }

            override fun onLost(network: Network) {
                if (network != current) return
                current = null
                onNetwork(null)
            }

            private fun describe() {
                val link = link ?: return
                val capabilities = capabilities ?: return
                onNetwork(NetworkFingerprint.of(link, capabilities))
            }
        })
    }
}

/** The network the phone is on, as the connection settings show it. */
data class Here(
    val id: String,
    val kind: NetworkFingerprint.Kind,
    val canBeHome: Boolean,
    val home: Boolean,
    /** False when only settings that many routers share tell this network apart. */
    val router: Boolean,
    /** Whether the network carries the server's http addresses. */
    val carries: Boolean,
) {
    companion object {
        /** No answer from a network can make it home, as any network can answer like the server at home. */
        fun of(network: NetworkFingerprint.Network?, server: Server?): Here? {
            if (network == null) return null
            val home = AddressPolicy.home(network, server?.homeNetworks.orEmpty()) != null
            val plain = server?.addresses.orEmpty().filter { !it.isHttps }
            val carries = plain.isEmpty() || plain.any(network::carries)
            return Here(network.id, network.kind, network.canBeHome, home, network.router, carries)
        }
    }
}
