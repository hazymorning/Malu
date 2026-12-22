package io.github.hazymorning.malu.web

import android.app.Activity
import android.app.Application
import android.widget.FrameLayout
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.data.Server
import io.github.hazymorning.malu.end
import io.github.hazymorning.malu.ha.ServerTrust
import io.github.hazymorning.malu.ha.TrustedCertificate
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

/** What a page gets at its own address, with a home that answers behind it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PageServerTest {
    private val home = MockWebServer()
    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val graph = AppGraph(activity.application)
    private val host = PageHost(activity, graph, object : PageHost.Listener {})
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
