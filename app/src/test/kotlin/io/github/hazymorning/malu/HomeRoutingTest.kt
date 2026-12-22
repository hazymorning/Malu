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

    private fun routing(server: Server): HomeRouting {
        val scope = TestScope()
        val servers = ServerStore(File(folder.root, ServerStore.FILE), scope).apply { update { server } }
        val connection = HaConnection(lazyOf(OkHttpClient()), scope, { emptyList() }, { _, _ -> "token" }, EntityStore())
        return HomeRouting(servers, connection).apply { onNetwork(home) }
    }

    @Test
    fun everyHttpAddressThatRefusedTheLoginIsSkippedForTheHttpsOneUntilTheNextLogin() {
        val server = Server(address.toString(), name.toString(), secure.toString(), homeNetworks = listOf(home.id))
        val routing = routing(server)
        assertEquals(listOf(name, address, secure), routing.candidates())
        assertEquals(listOf(secure, name), routing.refreshBases(name, server))
        routing.refusedOverHttp(name)
        assertEquals(listOf(address, secure), routing.candidates())
        assertEquals(listOf(secure), routing.refreshBases(name, server))
        routing.refusedOverHttp(address)
        assertEquals(listOf(secure), routing.candidates())
        assertEquals(secure, routing.baseUrl())
        routing.reset()
        assertEquals(listOf(name, address, secure), routing.candidates())
    }

    @Test
    fun anHttpAddressThatRefusedTheLoginStaysWhereNoHttpsOneIsLeft() {
        val server = Server(address.toString(), homeNetworks = listOf(home.id))
        val routing = routing(server)
        routing.refusedOverHttp(address)
        assertEquals(listOf(address), routing.candidates())
        assertEquals("the refresh token no longer goes there", emptyList<HttpUrl>(), routing.refreshBases(address, server))
    }
}
