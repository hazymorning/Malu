package io.github.hazymorning.malu.data

import io.github.hazymorning.malu.ha.AddressPolicy
import io.github.hazymorning.malu.ha.TrustedCertificate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File

@Serializable
data class Server(
    /** The address the user entered or picked when logging in. */
    val url: String,
    val internalUrl: String? = null,
    val externalUrl: String? = null,
    val name: String? = null,
    /** The address that answered last time, tried first. */
    val lastUrl: String? = null,
    /** Networks the user named as this server's home, where its http addresses are used. */
    val homeNetworks: List<String> = emptyList(),
    /** The user set the addresses, so those the server names are not taken. */
    val addressesSet: Boolean = false,
    val certificates: List<TrustedCertificate> = emptyList(),
) {
    /** Every address of the server, the local ones first. */
    val addresses: List<HttpUrl> by lazy { listOfNotNull(internalUrl, url, externalUrl).mapNotNull { it.toHttpUrlOrNull() }.distinct() }

    /** This server after a login at [base], which takes the place of the http address it upgrades; null when [base] is another's. */
    fun signedInAt(base: HttpUrl): Server? {
        if (!AddressPolicy.sameServer(addresses, base)) return null
        val upgraded = url.toHttpUrlOrNull()?.let { AddressPolicy.isUpgrade(it, base) } == true
        return copy(url = if (upgraded) base.toString() else url, lastUrl = base.toString())
    }

    fun withHomeNetwork(id: String): Server = copy(homeNetworks = (listOf(id) + (homeNetworks - id)).take(MAX_HOME_NETWORKS))

    /** A home confirmed under a network's [former] ID stays home under the ID it has [today]. */
    fun withHomeRenamed(former: String, today: String): Server =
        if (former !in homeNetworks) this else copy(homeNetworks = homeNetworks.map { if (it == former) today else it }.distinct())

    /** Keeps [trusted] for the addresses of this server, each in place of one trusted before at its host and port. */
    fun trusting(trusted: Collection<TrustedCertificate>): Server {
        val own = trusted.filter { certificate -> addresses.any { it.host == certificate.host && it.port == certificate.port } }
        if (own.isEmpty()) return this
        return copy(certificates = (own + certificates).distinctBy { it.host to it.port })
    }
}

private const val MAX_HOME_NETWORKS = 8

class ServerStore(file: File, scope: CoroutineScope) : Stored<Server?>(file, Server.serializer(), null, scope) {
    val server: StateFlow<Server?> get() = value

    companion object {
        const val FILE = "server.json"
    }
}
