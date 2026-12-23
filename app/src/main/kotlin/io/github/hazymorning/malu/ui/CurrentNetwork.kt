package io.github.hazymorning.malu.ui

import io.github.hazymorning.malu.data.Server
import io.github.hazymorning.malu.ha.AddressPolicy
import io.github.hazymorning.malu.ha.NetworkFingerprint

data class CurrentNetwork(
    val id: String,
    val kind: NetworkFingerprint.Kind,
    val canBeHome: Boolean,
    val isHome: Boolean,
    /** False when only settings that many routers share tell this network apart. */
    val hasRouter: Boolean,
    val carriesServer: Boolean,
) {
    companion object {
        /** No answer from a network can make it home, as any network can answer like the server at home. */
        fun of(network: NetworkFingerprint.Network?, server: Server?): CurrentNetwork? {
            if (network == null) return null
            val isHome = AddressPolicy.home(network, server?.homeNetworks.orEmpty()) != null
            val plain = server?.addresses.orEmpty().filter { !it.isHttps }
            val carriesServer = plain.isEmpty() || plain.any(network::carries)
            return CurrentNetwork(network.id, network.kind, network.canBeHome, isHome, network.router, carriesServer)
        }
    }
}
