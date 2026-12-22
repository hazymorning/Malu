package io.github.hazymorning.malu

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import io.github.hazymorning.malu.data.ServerStore
import io.github.hazymorning.malu.ha.ConnectionStatus
import io.github.hazymorning.malu.ha.HaConnection
import io.github.hazymorning.malu.ha.NetworkFingerprint
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import okhttp3.HttpUrl

class HomeRouting(private val servers: ServerStore, private val addresses: ServerAddresses, private val connection: HaConnection) {
    /** Whether the local address refused the login and no other one answers, which only a new login mends. */
    val localRefused: Flow<Boolean> = combine(addresses.skipped, connection.status) { skipped, status ->
        skipped.isNotEmpty() && status !is ConnectionStatus.Connected
    }

    fun baseUrl(): HttpUrl? = connected()?.takeIf(addresses::trusts) ?: addresses.fallback()

    /** Ends a session over http that no longer leads home over the network the phone is on. */
    fun checkPlain() {
        if (connected()?.let(addresses::trusts) == false) connection.retry(closeSession = true)
    }

    /** Confirms the network [id] as the server's home, only while the phone is still on the network the user was shown. */
    fun makeHome(id: String) {
        val confirmed = addresses.network.value?.takeIf { it.id == id && it.canBeHome } ?: return
        addresses.reset()
        servers.update { it?.withHomeNetwork(confirmed.id) }
        connection.retry(closeSession = true)
    }

    fun forgetHome(id: String) = forgetHomes { it != id }

    fun forgetOtherHomes(keep: String?) = forgetHomes { it == keep }

    private fun forgetHomes(kept: (String) -> Boolean) {
        servers.update { server -> server?.copy(homeNetworks = server.homeNetworks.filter(kept)) }
        checkPlain()
    }

    private fun connected(): HttpUrl? = (connection.status.value as? ConnectionStatus.Connected)?.baseUrl

    @Synchronized
    internal fun onNetwork(network: NetworkFingerprint.Network?) {
        if (network == addresses.network.value) return
        addresses.networkChanged(network)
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
