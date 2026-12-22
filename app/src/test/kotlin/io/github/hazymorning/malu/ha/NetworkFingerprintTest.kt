package io.github.hazymorning.malu.ha

import io.github.hazymorning.malu.data.Server
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import java.net.Inet6Address
import java.net.InetAddress

class NetworkFingerprintTest {
    private fun ip(text: String): InetAddress = InetAddress.getByName(text)

    private val phone = listOf(ip("192.168.178.23") to 24, ip("2a02:8070:a1b2:c3d4:91f3:2c1d:5e6f:7a8b") to 64)

    private fun id(gateways: List<InetAddress>, dns: List<InetAddress>, domains: String? = "fritz.box") =
        NetworkFingerprint.id("wifi", NetworkFingerprint.parts(phone, gateways, dns, domains))

    private val router = ip("192.168.178.1")

    @Test
    fun aRouterStaysOneRouterWhicheverOfItsAddressesItAnnounces() {
        val online = id(listOf(router, ip("fe80::3681:c4ff:fe12:3456")), listOf(router, ip("2a02:8070:a1b2:c3d4::1")))
        val offline = id(listOf(router), listOf(router, ip("fd00::3681:c4ff:fe12:3456")))
        val both = id(listOf(router, ip("fe80::3681:c4ff:fe12:3456")), listOf(router, ip("fd00::3681:c4ff:fe12:3456")))
        assertEquals(online, offline)
        assertEquals(online, both)
    }

    @Test
    fun anotherRouterBehindTheSameAddressesIsAnotherNetwork() {
        val home = id(listOf(router, ip("fe80::3681:c4ff:fe12:3456")), listOf(router))
        val friends = id(listOf(router, ip("fe80::3681:c4ff:fe65:4321")), listOf(router))
        assertNotEquals(home, friends)
        assertNotEquals(home, id(listOf(router), listOf(router)))
    }

    @Test
    fun theLinkAnAddressIsScopedToAndTheOrderOfDomainsDoNotCount() {
        val plain = ip("fe80::3681:c4ff:fe12:3456")
        val scoped = Inet6Address.getByAddress(null, plain.address, 7)
        assertEquals(id(listOf(router, plain), listOf(router)), id(listOf(router, scoped), listOf(router)))
        assertEquals(id(listOf(router), listOf(router), "fritz.box home.arpa"), id(listOf(router), listOf(router), "home.arpa fritz.box."))
    }

    @Test
    fun aNetworkKeepsTheIdUnderWhichItWasConfirmedAsHome() {
        assertEquals("db61125e90b50b9321671b42", id(listOf(router, ip("fe80::3681:c4ff:fe12:3456")), listOf(router)))
    }

    @Test
    fun aNetworkWithNothingToTellItByHasNoFingerprint() {
        assertNull(NetworkFingerprint.id("wifi", NetworkFingerprint.parts(emptyList(), emptyList(), emptyList(), null)))
    }

    @Test
    fun aHomeConfirmedUnderTheFormerFingerprintStaysHome() {
        val network = NetworkFingerprint.Network("today", NetworkFingerprint.Kind.WIFI, formerId = "before")
        val server = Server(url = "http://192.168.1.20:8123/", homeNetworks = listOf("before", "other", "today"))
        val renamed = server.withHomeRenamed("before", network.id)
        assertEquals(listOf("today", "other"), renamed.homeNetworks)
        assertNotNull(AddressPolicy.home(network, renamed.homeNetworks))
        assertSame(server, server.withHomeRenamed("elsewhere", network.id))
        assertNull(AddressPolicy.home(network.copy(kind = NetworkFingerprint.Kind.CELLULAR), renamed.homeNetworks))
    }
}
