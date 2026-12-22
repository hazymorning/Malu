package io.github.hazymorning.malu

import io.github.hazymorning.malu.data.Server
import io.github.hazymorning.malu.data.ServerStore
import io.github.hazymorning.malu.ha.AddressPolicy
import io.github.hazymorning.malu.ha.NetworkFingerprint
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Which of the server's addresses lead home over the network the phone is on. */
class ServerAddresses(private val servers: ServerStore) {
    val network: StateFlow<NetworkFingerprint.Network?>
        field = MutableStateFlow<NetworkFingerprint.Network?>(null)

    /**
     * The http addresses that refused the login on this network, skipped until the next login: on a network that only
     * looks like home, such an address may be another server.
     */
    val skipped: StateFlow<Set<HttpUrl>>
        field = MutableStateFlow<Set<HttpUrl>>(emptySet())

    val away: Flow<Boolean> = combine(servers.server, network) { server, network ->
        if (server == null) return@combine false
        val usable = usable(server, AddressPolicy.home(network, server.homeNetworks))
        AddressPolicy.away(server.addresses, usable, network, server.homeNetworks)
    }

    /** [includeSkipped] is for a login the user asked for: the address that refused the last one may show its login page then. */
    fun candidates(includeSkipped: Boolean = false): List<HttpUrl> {
        val server = servers.server.value ?: return emptyList()
        val home = home(server)
        val all = usable(server, home)
        val tried = if (includeSkipped || all.none { it.isHttps }) all else all - skipped.value
        return AddressPolicy.candidates(tried, home = home != null, last = server.lastUrl?.toHttpUrlOrNull())
    }

    fun fallback(): HttpUrl? {
        val server = servers.server.value ?: return null
        val last = (server.lastUrl ?: server.url).toHttpUrlOrNull()?.takeIf { it !in skipped.value }
        return AddressPolicy.fallback(last, server.addresses, home = last != null && home(server)?.carries(last) == true)
    }

    fun refreshBases(base: HttpUrl, server: Server): List<HttpUrl> {
        val home = home(server)
        return AddressPolicy.refreshBases(base, usable(server, home) - skipped.value, home != null)
    }

    /** Whether what [base] says about the server can be taken: only over https, or over http on a home network. */
    fun trusts(base: HttpUrl): Boolean = AddressPolicy.stillUsable(base, network.value, servers.server.value?.homeNetworks.orEmpty())

    fun skip(base: HttpUrl) = skipped.update { it + base }

    fun reset() {
        skipped.value = emptySet()
    }

    internal fun networkChanged(next: NetworkFingerprint.Network?) {
        val former = next?.formerId?.takeIf { it != next.id }
        if (former != null) servers.update { it?.withHomeRenamed(former, next.id) }
        val left = network.value?.id
        network.value = next
        if (next?.id != left) reset()
    }

    /** Away from home only https is used, so that no local name of the home goes to the DNS of another network. */
    private fun usable(server: Server, home: NetworkFingerprint.Network?): List<HttpUrl> =
        server.addresses.filter { it.isHttps || home?.carries(it) == true }

    private fun home(server: Server): NetworkFingerprint.Network? = AddressPolicy.home(network.value, server.homeNetworks)
}
