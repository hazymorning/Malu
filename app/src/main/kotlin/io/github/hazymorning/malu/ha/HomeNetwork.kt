package io.github.hazymorning.malu.ha

import android.net.LinkProperties
import android.net.NetworkCapabilities
import android.net.RouteInfo
import android.os.Build
import okhttp3.HttpUrl
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.security.MessageDigest

/**
 * Plain http carries the login in the clear, and elsewhere the same private address or local name may belong to
 * someone else's device. So http is used only on the server's home networks, and only the user names those.
 */
object AddressPolicy {
    fun candidates(all: List<HttpUrl>, home: Boolean, last: HttpUrl?): List<HttpUrl> {
        val secure = all.filter { it.isHttps }
        val plain = all.filter { !it.isHttps }
        fun lastFirst(group: List<HttpUrl>) = if (last != null && last in group) listOf(last) + (group - last) else group
        return if (home) lastFirst(plain) + lastFirst(secure) else lastFirst(secure)
    }

    /** Where the refresh token may go: https first, then at home the connection's own http address. */
    fun refreshBases(connected: HttpUrl, all: List<HttpUrl>, home: Boolean): List<HttpUrl> {
        val secure = listOf(connected).filter { it.isHttps } + all.filter { it.isHttps && it != connected }
        val plain = !connected.isHttps && home && connected in all
        return if (plain) secure + connected else secure
    }

    fun isUpgrade(from: HttpUrl, to: HttpUrl): Boolean = !from.isHttps && to.isHttps && from.host == to.host &&
        (to.port == from.port || from.port == HTTP_PORT && to.port == HTTPS_PORT)

    private const val HTTP_PORT = 80
    private const val HTTPS_PORT = 443

    fun sameServer(addresses: List<HttpUrl>, base: HttpUrl): Boolean =
        addresses.any { it == base || isUpgrade(it, base) }

    /** The address to go by while there is no connection: the [last] one, but an http one only at [home]. */
    fun fallback(last: HttpUrl?, all: List<HttpUrl>, home: Boolean): HttpUrl? =
        if (last != null && (last.isHttps || home)) last else all.firstOrNull { it.isHttps }

    /** The [network] the phone is on, where it is one of the server's [homes]; one over the mobile network never is. */
    fun home(network: NetworkFingerprint.Network?, homes: List<String>): NetworkFingerprint.Network? =
        network?.takeIf { it.canBeHome && it.id in homes }

    /** Whether a connection made to [base] may go on over the [network] the phone is on now. */
    fun stillUsable(base: HttpUrl, network: NetworkFingerprint.Network?, homes: List<String>): Boolean =
        base.isHttps || home(network, homes)?.carries(base) == true

    /**
     * Whether the phone counts as away from home: an http address of the server is barred here, and either nothing is
     * left to try or the user could confirm this network as home.
     */
    fun away(
        addresses: List<HttpUrl>,
        candidates: List<HttpUrl>,
        network: NetworkFingerprint.Network?,
        homes: List<String>,
    ): Boolean {
        val home = home(network, homes)
        val barred = addresses.any { !it.isHttps && home?.carries(it) != true }
        return barred && (candidates.isEmpty() || network?.canBeHome == true)
    }

    fun carried(url: HttpUrl, routes: List<NetworkFingerprint.Route>): Boolean {
        val address = LocalAddress.literal(url.host) ?: return false
        val matching = routes.filter { it.matches(address) }
        val closest = matching.maxOfOrNull { it.length } ?: return false
        return matching.filter { it.length == closest }.all { it.unicast }
    }
}

/**
 * Tells networks apart without access to the location, by what the network hands out: its IPv4 setup, search domains
 * and the device part of its router's link-local or unique local IPv6 addresses. It tells networks apart; it does not
 * prove which one the phone is on.
 */
object NetworkFingerprint {
    /** The tags are part of every stored network ID. */
    enum class Kind(val tag: String) { WIFI("wifi"), ETHERNET("ethernet"), VPN("vpn"), CELLULAR("cellular"), OTHER("other") }

    /**
     * [router]: the ID holds the router's own IPv6 identity; without it, the ID is only the IPv4 setup that every
     * router of the same model hands out. [formerId] is the ID by the rules of version 0.2.0, under which homes were
     * confirmed.
     */
    data class Network(
        val id: String,
        val kind: Kind,
        val routes: List<Route> = emptyList(),
        val router: Boolean = false,
        val formerId: String? = null,
    ) {
        /** A private address over the mobile network leads into the provider's network, never home. */
        val canBeHome: Boolean get() = kind != Kind.CELLULAR

        /**
         * Signing in over http says this is home only on Wi-Fi or Ethernet with a router of its own; any other
         * network needs the user's word.
         */
        val homeBySignIn: Boolean get() = (kind == Kind.WIFI || kind == Kind.ETHERNET) && router

        fun carries(url: HttpUrl): Boolean = kind != Kind.VPN || AddressPolicy.carried(url, routes)
    }

    data class Route(val prefix: InetAddress, val length: Int, val unicast: Boolean = true) {
        fun matches(address: InetAddress): Boolean {
            val own = prefix.address
            val other = address.address
            if (own.size != other.size || length !in 0..own.size * 8) return false
            return (0 until length).all { bit ->
                val mask = 0x80 ushr (bit % 8)
                (own[bit / 8].toInt() and mask) == (other[bit / 8].toInt() and mask)
            }
        }
    }

    fun of(link: LinkProperties, capabilities: NetworkCapabilities?): Network? {
        val kind = when {
            capabilities == null -> Kind.OTHER
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> Kind.VPN
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> Kind.WIFI
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> Kind.ETHERNET
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> Kind.CELLULAR
            else -> Kind.OTHER
        }
        val addresses = link.linkAddresses.map { it.address to it.prefixLength }
        val gateways = link.routes.filter { it.isDefaultRoute }.mapNotNull { it.gateway }
        val parts = parts(addresses, gateways, link.dnsServers, link.domains)
        val id = id(kind.tag, parts) ?: return null
        val routes = if (kind == Kind.VPN) link.routes.map(::route) else emptyList()
        val former = id(kind.tag, formerParts(addresses, gateways, link.dnsServers, link.domains))
        return Network(id, kind, routes, router = parts.any { it.startsWith(ROUTER) }, formerId = former)
    }

    private fun route(info: RouteInfo): Route {
        val unicast = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) info.type == RouteInfo.RTN_UNICAST else true
        return Route(info.destination.address, info.destination.prefixLength, unicast)
    }

    private const val ID_BYTES = 12
    private const val ROUTER = "router "

    internal fun parts(
        addresses: List<Pair<InetAddress, Int>>,
        gateways: List<InetAddress>,
        dns: List<InetAddress>,
        domains: String?,
    ): List<String> = buildList {
        addresses.filter { it.first is Inet4Address }.forEach { (address, length) -> add("net " + subnet(address, length)) }
        gateways.filterIsInstance<Inet4Address>().forEach { add("gateway " + it.hostAddress) }
        dns.filterIsInstance<Inet4Address>().forEach { add("dns " + it.hostAddress) }
        domains.orEmpty().split(' ', ',').map { it.trim().trimEnd('.').lowercase() }.filter { it.isNotEmpty() }
            .forEach { add("domain $it") }
        (gateways + dns).filterIsInstance<Inet6Address>().filter(::local).forEach { add(ROUTER + device(it)) }
    }.distinct().sorted()

    internal fun formerParts(
        addresses: List<Pair<InetAddress, Int>>,
        gateways: List<InetAddress>,
        dns: List<InetAddress>,
        domains: String?,
    ): List<String> = buildList {
        addresses.filter { it.first is Inet4Address }.forEach { (address, length) -> add("net " + subnet(address, length)) }
        gateways.filter { it !is Inet6Address || local(it) }.forEach { add("gateway " + it.hostAddress) }
        dns.filter { it !is Inet6Address || local(it) }.forEach { add("dns " + it.hostAddress) }
        domains?.takeIf { it.isNotBlank() }?.let { add("domains $it") }
    }.sorted()

    internal fun id(transport: String, parts: List<String>): String? {
        if (parts.isEmpty()) return null
        val digest = MessageDigest.getInstance("SHA-256").digest((listOf(transport) + parts).joinToString("\n").toByteArray())
        return digest.copyOf(ID_BYTES).toHexString()
    }

    private fun subnet(address: InetAddress, length: Int): String {
        val bytes = address.address
        for (bit in length until bytes.size * 8) {
            bytes[bit / 8] = (bytes[bit / 8].toInt() and (0x80 ushr (bit % 8)).inv()).toByte()
        }
        return "${InetAddress.getByAddress(bytes).hostAddress}/$length"
    }

    /** Link-local and unique local addresses belong to the network itself; others come from a prefix that rotates. */
    private fun local(address: Inet6Address): Boolean =
        address.isLinkLocalAddress || (address.address[0].toInt() and 0xfe) == 0xfc

    /** The last 64 bits of an address, which name the device whatever the prefix. */
    private fun device(address: Inet6Address): String = address.address.copyOfRange(8, 16).toHexString()
}
