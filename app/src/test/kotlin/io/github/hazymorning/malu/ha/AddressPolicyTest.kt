package io.github.hazymorning.malu.ha

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class AddressPolicyTest {
    private val plain = "http://192.168.1.20:8123/".toHttpUrl()
    private val secure = "https://ha.example.org/".toHttpUrl()

    @Test
    fun httpIsTriedOnlyOnAHomeNetworkAndThereFirst() {
        assertEquals(listOf(plain, secure), AddressPolicy.candidates(listOf(secure, plain), home = true, last = null))
        assertEquals(listOf(secure), AddressPolicy.candidates(listOf(secure, plain), home = false, last = plain))
        assertEquals(listOf(plain), AddressPolicy.candidates(listOf(plain), home = true, last = null))
        assertEquals(emptyList<HttpUrl>(), AddressPolicy.candidates(listOf(plain), home = false, last = plain))
        val other = "http://homeassistant.local:8123/".toHttpUrl()
        assertEquals(listOf(other, plain, secure), AddressPolicy.candidates(listOf(plain, other, secure), home = true, last = other))
    }

    @Test
    fun aLoginFollowsOnlyFromHttpToHttpsUnderTheSameName() {
        fun upgrade(from: String, to: String) = AddressPolicy.isUpgrade(from.toHttpUrl(), to.toHttpUrl())
        assertTrue(upgrade("http://ha.lan/auth/token", "https://ha.lan/auth/token"))
        assertTrue(upgrade("http://192.168.1.20:8123/api/websocket", "https://192.168.1.20:8123/api/websocket"))
        assertFalse(upgrade("http://ha.lan/", "https://login.example.org/"))
        assertFalse(upgrade("http://192.168.1.20:8123/", "https://192.168.1.20/"))
        assertFalse(upgrade("https://ha.lan/", "http://ha.lan/"))
        assertFalse(upgrade("http://ha.lan/", "http://ha.lan:8080/"))
    }

    @Test
    fun withoutAConnectionTheLastHttpAddressServesOnlyAtHome() {
        assertEquals(secure, AddressPolicy.fallback(plain, listOf(plain, secure), home = false))
        assertEquals(plain, AddressPolicy.fallback(plain, listOf(plain, secure), home = true))
        assertNull(AddressPolicy.fallback(plain, listOf(plain), home = false))
        assertEquals(secure, AddressPolicy.fallback(secure, listOf(plain, secure), home = true))
        assertEquals(secure, AddressPolicy.fallback(null, listOf(plain, secure), home = true))
    }

    @Test
    fun theRefreshTokenGoesOverHttpOnlyAtHomeAndToAnHttpsAddressFirst() {
        assertEquals(listOf(plain), AddressPolicy.refreshBases(plain, listOf(plain), home = true))
        assertEquals(emptyList<HttpUrl>(), AddressPolicy.refreshBases(plain, listOf(plain), home = false))
        assertEquals(listOf(secure, plain), AddressPolicy.refreshBases(plain, listOf(plain, secure), home = true))
        assertEquals(listOf(secure), AddressPolicy.refreshBases(plain, listOf(plain, secure), home = false))
        assertEquals(listOf(secure), AddressPolicy.refreshBases(secure, listOf(plain, secure), home = true))
    }

    @Test
    fun theRefreshTokenGoesOverHttpOnlyToAnAddressThisNetworkMayUse() {
        assertEquals(listOf(secure), AddressPolicy.refreshBases(plain, listOf(secure), home = true))
        assertEquals(emptyList<HttpUrl>(), AddressPolicy.refreshBases(plain, emptyList(), home = true))
    }

    private fun route(prefix: String, length: Int, unicast: Boolean = true) =
        NetworkFingerprint.Route(InetAddress.getByName(prefix), length, unicast)

    private fun carried(url: String, vararg routes: NetworkFingerprint.Route) = AddressPolicy.carried(url.toHttpUrl(), routes.toList())

    @Test
    fun aVpnCarriesOnlyTheAddressesItRoutes() {
        val tailscale = route("100.64.0.0", 10)
        assertFalse(carried("http://192.168.1.10:8123/", tailscale))
        assertTrue(carried("http://100.101.102.103:8123/", tailscale))
        assertTrue(carried("http://192.168.1.10:8123/", tailscale, route("192.168.1.0", 24)))
        assertFalse(carried("http://192.168.1.10:8123/"))
    }

    @Test
    fun aNameNeverCountsAsCarriedThroughAVpn() {
        val everything = route("0.0.0.0", 0)
        for (url in listOf("http://homeassistant.local:8123/", "http://ha.lan:8123/", "http://homeassistant:8123/")) {
            assertFalse(url, carried(url, everything))
        }
    }

    @Test
    fun anAddressTheVpnExcludesLeavesPastIt() {
        val routes = arrayOf(route("0.0.0.0", 0), route("192.168.0.0", 16, unicast = false))
        assertFalse(carried("http://192.168.1.10:8123/", *routes))
        assertTrue(carried("http://10.0.0.5:8123/", *routes))
    }

    @Test
    fun aVpnRoutesEachKindOfAddressOnItsOwn() {
        val ipv6 = route("fd7a:115c:a1e0::", 48)
        assertTrue(carried("http://[fd7a:115c:a1e0::1]:8123/", ipv6))
        assertFalse(carried("http://[fd00::1]:8123/", ipv6))
        assertFalse(carried("http://10.0.0.5:8123/", route("::", 0)))
    }

    @Test
    fun onlyAnAddressWrittenTheUsualWayCountsAsCarried() {
        val home = route("192.168.1.0", 24)
        assertFalse(carried("http://192.168.1.10.:8123/", home))
        assertFalse(carried("http://192.168.001.010:8123/", home))
        assertFalse(carried("http://192.168.1.010:8123/", home))
        assertTrue(carried("http://192.168.1.10:8123/", home))
        assertTrue(carried("http://10.0.0.5:8123/", route("10.0.0.0", 8)))
        assertTrue(LocalAddress.isLocalName("192.168.1.10."))
    }

    private fun network(id: String, kind: NetworkFingerprint.Kind, vararg routes: NetworkFingerprint.Route) =
        NetworkFingerprint.Network(id, kind, routes.toList())

    @Test
    fun aConnectionOverHttpEndsWhereAVpnHomeStopsCarryingItsAddress() {
        val base = "http://192.168.1.10:8123/".toHttpUrl()
        val homes = listOf("tunnel")
        assertTrue(AddressPolicy.stillUsable(base, network("tunnel", NetworkFingerprint.Kind.VPN, route("192.168.1.0", 24)), homes))
        val withdrawn = network("tunnel", NetworkFingerprint.Kind.VPN, route("0.0.0.0", 0), route("192.168.1.0", 24, unicast = false))
        assertFalse(AddressPolicy.stillUsable(base, withdrawn, homes))
        assertTrue(AddressPolicy.stillUsable(secure, withdrawn, homes))
        assertTrue(AddressPolicy.stillUsable(secure, null, emptyList()))
        assertTrue(AddressPolicy.stillUsable(base, network("tunnel", NetworkFingerprint.Kind.WIFI), homes))
        assertFalse(AddressPolicy.stillUsable(base, network("cafe", NetworkFingerprint.Kind.WIFI), homes))
        assertFalse(AddressPolicy.stillUsable(base, network("tunnel", NetworkFingerprint.Kind.CELLULAR), homes))
        assertFalse(AddressPolicy.stillUsable(base, null, homes))
    }

    @Test
    fun theHintLeadsToTheHomeSettingsWhereTheNetworkCouldBeConfirmed() {
        val wifi = network("wifi", NetworkFingerprint.Kind.WIFI)
        val cellular = network("cellular", NetworkFingerprint.Kind.CELLULAR)
        val both = listOf(plain, secure)
        assertTrue(AddressPolicy.away(both, listOf(secure), wifi, emptyList()))
        assertFalse(AddressPolicy.away(both, listOf(secure), cellular, emptyList()))
        assertTrue(AddressPolicy.away(listOf(plain), emptyList(), cellular, emptyList()))
        val tunnel = network("tunnel", NetworkFingerprint.Kind.VPN, route("100.64.0.0", 10))
        assertTrue(AddressPolicy.away(both, listOf(secure), tunnel, listOf("tunnel")))
        assertFalse(AddressPolicy.away(both, both, wifi, listOf("wifi")))
        assertFalse(AddressPolicy.away(listOf(secure), listOf(secure), wifi, emptyList()))
        assertFalse(AddressPolicy.away(listOf(secure), emptyList(), wifi, emptyList()))
    }

    @Test
    fun signingInAgainWhereAProxyMovedTheAddressToHttpsIsTheSameServer() {
        val stored = listOf("http://ha.example.de:8123/".toHttpUrl(), secure)
        assertTrue(AddressPolicy.sameServer(stored, "https://ha.example.de:8123/".toHttpUrl()))
        assertTrue(AddressPolicy.sameServer(stored, secure))
        assertFalse(AddressPolicy.sameServer(stored, "https://other.example.de:8123/".toHttpUrl()))
        assertFalse(AddressPolicy.sameServer(stored, "https://ha.example.de:8124/".toHttpUrl()))
        assertFalse(AddressPolicy.sameServer(listOf("https://ha.example.de:8123/".toHttpUrl()), "http://ha.example.de:8123/".toHttpUrl()))
    }

    @Test
    fun aHomeNetworkCarriesEveryAddressAndAVpnWhatItRoutes() {
        val tailscale = listOf(route("100.64.0.0", 10))
        val local = "http://192.168.1.10:8123/".toHttpUrl()
        assertTrue(NetworkFingerprint.Network("wifi", NetworkFingerprint.Kind.WIFI).carries(local))
        assertFalse(NetworkFingerprint.Network("vpn", NetworkFingerprint.Kind.VPN, tailscale).carries(local))
        assertTrue(NetworkFingerprint.Network("vpn", NetworkFingerprint.Kind.VPN, tailscale).carries("http://100.101.102.103:8123/".toHttpUrl()))
    }

    @Test
    fun aSignInMakesHomeOnlyAWifiOrWiredNetworkWithARouterOfItsOwn() {
        fun network(kind: NetworkFingerprint.Kind, router: Boolean) = NetworkFingerprint.Network("n", kind, router = router)
        assertTrue(network(NetworkFingerprint.Kind.WIFI, router = true).homeBySignIn)
        assertTrue(network(NetworkFingerprint.Kind.ETHERNET, router = true).homeBySignIn)
        assertFalse(network(NetworkFingerprint.Kind.WIFI, router = false).homeBySignIn)
        assertFalse(network(NetworkFingerprint.Kind.VPN, router = true).homeBySignIn)
        assertFalse(network(NetworkFingerprint.Kind.CELLULAR, router = true).homeBySignIn)
    }

    @Test
    fun plainHttpIsAllowedOnlyToAnAddressInsideTheHome() {
        for (url in listOf("https://8.8.8.8/", "http://192.168.1.10:8123/", "http://homeassistant.local:8123/", "http://[fd00::1]:8123/")) {
            assertTrue(url, LocalAddress.allowed(url.toHttpUrl()))
        }
        for (url in listOf("http://8.8.8.8:8123/", "http://[2001:db8::1]:8123/")) {
            assertFalse(url, LocalAddress.allowed(url.toHttpUrl()))
        }
    }

    @Test
    fun anAddressIsWrittenOneWayWhateverTheUserTyped() {
        assertEquals("http://192.168.1.10:8123/", normalizeServerUrl(" 192.168.1.10:8123 ")?.toString())
        assertEquals("http://homeassistant.local:8123/", normalizeServerUrl("homeassistant.local")?.toString())
        assertEquals("https://ha.example.org/", normalizeServerUrl("https://ha.example.org/lovelace/0?edit=1#top")?.toString())
        assertNull(normalizeServerUrl("ftp://ha.example.org/"))
        assertNull(normalizeServerUrl(""))
    }

    @Test
    fun aNameIsLocalByItselfNeverByWhatDnsSays() {
        for (host in listOf("homeassistant.local", "homeassistant", "ha.home.arpa", "localhost", "192.168.1.10", "10.0.0.5.", "100.64.1.2", "fd00::1", "fe80::1")) {
            assertTrue(host, LocalAddress.isLocalName(host))
        }
        for (host in listOf("myhome.duckdns.org", "ha.example.org", "8.8.8.8", "999.1.1.1", "2001:db8::1")) {
            assertFalse(host, LocalAddress.isLocalName(host))
        }
    }
}
