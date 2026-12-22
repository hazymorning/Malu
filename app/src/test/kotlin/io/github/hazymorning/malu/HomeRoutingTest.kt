package io.github.hazymorning.malu

import io.github.hazymorning.malu.data.Server
import io.github.hazymorning.malu.data.ServerStore
import io.github.hazymorning.malu.ha.EntityStore
import io.github.hazymorning.malu.ha.HaConnection
import io.github.hazymorning.malu.ha.NetworkFingerprint
import kotlinx.coroutines.test.TestScope
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class HomeRoutingTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val name = "http://homeassistant.local:8123/".toHttpUrl()
    private val address = "http://192.168.1.20:8123/".toHttpUrl()
    private val secure = "https://ha.example.org/".toHttpUrl()
    private val home = NetworkFingerprint.Network("home", NetworkFingerprint.Kind.WIFI)

    private val servers by lazy { ServerStore(File(folder.root, ServerStore.FILE), TestScope()) }
    private val addresses by lazy { ServerAddresses(servers) }
    private val routing by lazy {
        val connection = HaConnection(lazyOf(OkHttpClient()), TestScope(), { emptyList() }, { _, _ -> "token" }, EntityStore())
        HomeRouting(servers, addresses, connection)
    }

    @Test
    fun everyHttpAddressThatRefusedTheLoginIsSkippedForTheHttpsOneUntilTheNextLogin() {
        val server = Server(address.toString(), name.toString(), secure.toString(), homeNetworks = listOf(home.id))
        servers.update { server }
        routing.onNetwork(home)
        assertEquals(listOf(name, address, secure), addresses.candidates())
        assertEquals(listOf(secure, name), addresses.refreshBases(name, server))
        addresses.skip(name)
        assertEquals(listOf(address, secure), addresses.candidates())
        assertEquals(listOf(secure), addresses.refreshBases(name, server))
        addresses.skip(address)
        assertEquals(listOf(secure), addresses.candidates())
        assertEquals(secure, routing.baseUrl())
        addresses.reset()
        assertEquals(listOf(name, address, secure), addresses.candidates())
    }

    @Test
    fun anHttpAddressThatRefusedTheLoginStaysWhereNoHttpsOneIsLeft() {
        val server = Server(address.toString(), homeNetworks = listOf(home.id))
        servers.update { server }
        routing.onNetwork(home)
        addresses.skip(address)
        assertEquals(listOf(address), addresses.candidates())
        assertEquals("the refresh token no longer goes there", emptyList<HttpUrl>(), addresses.refreshBases(address, server))
    }
}
