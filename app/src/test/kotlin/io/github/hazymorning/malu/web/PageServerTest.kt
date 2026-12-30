package io.github.hazymorning.malu.web

import android.app.Activity
import android.app.Application
import android.widget.FrameLayout
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.data.Server
import io.github.hazymorning.malu.end
import io.github.hazymorning.malu.ha.HaJson
import io.github.hazymorning.malu.ha.ServerTrust
import io.github.hazymorning.malu.ha.TrustedCertificate
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PageServerTest {
    private val home = MockWebServer()
    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val graph = AppGraph(activity.application)
    private val host = PageHost(activity, graph)
    private val view get() = Shadow.extract<WebViewStandIn>(host.webView)

    @Before
    fun start() {
        val own = HeldCertificate.Builder().commonName("homeassistant").build()
        home.useHttps(HandshakeCertificates.Builder().heldCertificate(own).build().sslSocketFactory())
        // Home Assistant speaks HTTP/1.1, where a status comes with words.
        home.protocolNegotiationEnabled = false
        home.start()
        val trusted = TrustedCertificate(home.hostName, home.port, ServerTrust.sha256(own.certificate))
        graph.servers.update { Server(url = home.url("/").toString(), certificates = listOf(trusted)) }
        host.fill(FrameLayout(activity))
    }

    @After
    fun stop() {
        host.destroy()
        graph.end()
        home.close()
    }

    private fun answers(body: String) =
        home.enqueue(MockResponse.Builder().addHeader("Content-Type", "image/jpeg").addHeader("Cache-Control", "max-age=2678400").body(body).build())

    private fun fetch(path: String): String = view.request(PageBuilder.ORIGIN + path)!!.data.use { it.readBytes().decodeToString() }

    @Test
    fun aRoomsPhotoIsKeptForTheNextStartAndWhatACameraSeesIsNot() {
        answers("photo")
        answers("now")
        answers("later")
        assertEquals("photo", fetch("/api/image/serve/bath/512x512"))
        assertEquals("photo", fetch("/api/image/serve/bath/512x512"))
        assertEquals("now", fetch("/api/camera_proxy/camera.door?token=a"))
        assertEquals("later", fetch("/api/camera_proxy/camera.door?token=a"))
    }

    @Test
    fun aCoverIsKeptWhileAPlayerShowsItAndThenServedWithoutItsToken() {
        val cover = "/api/media_player_proxy/media_player.hall"
        fun plays(cache: String) = graph.entities.announce(
            setOf("media_player.hall"),
            HaJson.parseToJsonElement("""{"a":{"media_player.hall":{"s":"playing","a":{"entity_picture":"$cover?token=a&cache=$cache"}}}}""").jsonObject,
        )
        plays("1")
        answers("first")
        assertEquals("first", fetch("$cover?token=a&cache=1"))
        assertEquals("as the states of the last run name it", "first", fetch("$cover?cache=1"))
        assertEquals("after a restart of Home Assistant", "first", fetch("$cover?token=b&cache=1"))
        assertEquals("one that the phone lacks is not asked for without its token", 504, view.request("${PageBuilder.ORIGIN}$cover?cache=2")!!.statusCode)
        // Home Assistant answers with what plays now, whatever the address names.
        answers("late")
        answers("second")
        assertEquals("late", fetch("$cover?token=a&cache=2"))
        plays("2")
        assertEquals("second", fetch("$cover?token=a&cache=2"))
        assertEquals("second", fetch("$cover?cache=2"))
        assertEquals(3, home.requestCount)
    }

    @Test
    fun whatPlaysIsThereBeforeThePageAsksForItsCover() {
        val ahead = PageServer(activity, graph, opening = true)
        val cover = "/api/media_player_proxy/media_player.hall?token=a&cache=1"
        answers("song")
        val state = """{"a":{"media_player.hall":{"s":"playing","a":{"entity_picture":"$cover"}},"light.desk":{"s":"on"}}}"""
        graph.entities.announce(setOf("media_player.hall", "light.desk"), HaJson.parseToJsonElement(state).jsonObject)
        runBlocking { ahead.fetchCovers() }
        assertEquals("song", fetch(cover))
        assertEquals(1, home.requestCount)
    }

    @Test
    fun aFormAScriptSendsLeavesThePageWhereItIs() {
        for (address in listOf("https://pay.example/", "${PageBuilder.ORIGIN}/", "${PageBuilder.ORIGIN}/local/a")) {
            assertEquals(address, 204, view.request(address, mainFrame = true, method = "POST")?.statusCode)
        }
        assertEquals("a request of the page's own", 405, view.request("${PageBuilder.ORIGIN}/local/a", method = "POST")?.statusCode)
        assertEquals("what leaves for the web is none of the app's", null, view.request("https://pay.example/", method = "POST"))
    }

    @Test
    fun aHeaderNoServerTakesIsLeftOut() {
        answers("photo")
        val answer = view.request("${PageBuilder.ORIGIN}/local/a.jpg", headers = mapOf("Accept" to "ü", "Range" to "bytes=0-1"))
        assertEquals(200, answer!!.statusCode)
        val asked = home.takeRequest().headers
        assertEquals(null, asked["Accept"])
        assertEquals("bytes=0-1", asked["Range"])
    }

    @Test
    fun anAnswerInAServersOwnWordsReachesThePage() {
        fun status(line: String): String {
            home.enqueue(MockResponse.Builder().status("HTTP/1.1 $line").build())
            return view.request("${PageBuilder.ORIGIN}/local/a.jpg")!!.let { "${it.statusCode} ${it.reasonPhrase}" }
        }
        assertEquals("503 Error", status("503 Wartung läuft"))
        assertEquals("a status the WebView does not know", "502 Error", status("999 Request denied"))
    }
}
