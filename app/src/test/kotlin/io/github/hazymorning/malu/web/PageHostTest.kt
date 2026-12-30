package io.github.hazymorning.malu.web

import android.app.Activity
import android.app.Application
import android.os.Looper
import android.view.MotionEvent
import android.webkit.WebViewRenderProcess
import android.widget.FrameLayout
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.Library
import io.github.hazymorning.malu.data.Server
import io.github.hazymorning.malu.end
import io.github.hazymorning.malu.ha.ConnectionStatus
import io.github.hazymorning.malu.ha.HaJson
import io.github.hazymorning.malu.waitUntil
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter
import java.net.ServerSocket
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PageHostTest {
    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val graph = AppGraph(activity.application)
    private val home = ServerSocket(0)
    private val orders = mutableListOf<List<String>>()
    private val host = PageHost(activity, graph)
    private val view get() = Shadow.extract<WebViewStandIn>(host.webView)
    private val lights = Block(id = "lights", kind = BlockKind.MODULE, name = "Lights", content = "<p>Lights</p>")
    private val heating = Block(id = "heating", kind = BlockKind.MODULE, name = "Heating", content = "<p>Heating</p>")

    private fun page(vararg cards: Block, favorites: List<String>? = null) =
        PageBuilder.dashboard(Library(cards.toList(), favorites), graph.entities.snapshot.value, Insets(), "en")

    private fun desk(state: String) =
        graph.entities.announce(setOf("light.desk"), HaJson.parseToJsonElement("""{"a":{"light.desk":{"s":"$state"}}}""").jsonObject)

    private fun states(state: String) =
        """{"t":"states","changed":{"light.desk":{"entity_id":"light.desk","state":"$state","attributes":{}}}}"""

    @Before
    fun open() {
        host.listen(object : PageHost.Listener {
            override fun onOrder(ids: List<String>) {
                orders += ids
            }
        })
        showFrame()
        comeToTheFront(true)
    }

    @After
    fun end() {
        host.destroy()
        graph.end()
        home.close()
    }

    /** The app is on its way to its home, which stays silent. */
    private fun callHome() {
        graph.servers.update { Server("https://localhost:${home.localPort}/") }
        graph.connection.start()
    }

    private fun showFrame() = host.fill(FrameLayout(activity).also(activity::setContentView))

    private fun comeToTheFront(on: Boolean) {
        val window = activity.window.decorView.parent
        ReflectionHelpers.callInstanceMethod<Unit>(window, "dispatchAppVisibility", ClassParameter.from(Boolean::class.javaPrimitiveType, on))
        idle()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun heard(count: Int): List<String> {
        waitUntil("$count messages, not ${view.heard}") { view.heard.size >= count }
        return view.heard.map { it.toString() }
    }

    @Test
    fun aPageThatSaysHelloIsToldWhatChangedWhileItLoadedAndThenEachChange() {
        desk("off")
        host.show(page(lights))
        view.load()
        desk("on")
        view.say("hello")
        assertEquals(listOf(states("on")), heard(1))
        desk("off")
        assertEquals(listOf(states("on"), states("off")), heard(2))
    }

    @Test
    fun aPageThatMissedNothingIsAnsweredToo() {
        desk("on")
        host.show(page(lights))
        view.load()
        view.say("hello")
        assertEquals(listOf("""{"t":"states"}"""), heard(1))
    }

    @Test
    fun aPageThatOpensWithTheAppAppearsOnceTheStatesAreThoseOfTheHome() {
        desk("off")
        graph.entities.offline()
        host.show(page(lights))
        view.load()
        callHome()
        view.say("hello")
        idle()
        assertEquals("the app only remembers how the home was", emptyList<Any>(), view.heard)
        desk("on")
        assertEquals(listOf(states("on")), heard(1))
    }

    @Test
    fun aPageOfAHomeThatStaysSilentAppearsWithWhatTheAppRemembers() {
        host.show(page(lights))
        view.load()
        callHome()
        view.say("hello")
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))
        assertEquals(emptyList<Any>(), view.heard)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        assertEquals(listOf("""{"t":"states"}"""), heard(1))
    }

    @Test
    fun aPageThatOpensWithoutAWayToTheHomeAppearsAtOnce() {
        host.show(page(lights))
        view.load()
        assertEquals(ConnectionStatus.Idle, graph.connection.status.value)
        view.say("hello")
        idle()
        assertEquals(listOf("""{"t":"states"}"""), heard(1))
    }

    @Test
    fun aWebViewThatOpensAheadOfItsPageGetsThatAsSoonAsItIsMadeAndTheListenerAllItSaid() {
        val ahead = PageHost(activity, graph, opening = true)
        ahead.open(1080, 2400, Insets(top = 48))
        val page = Shadow.extract<WebViewStandIn>(ahead.webView)
        assertEquals("https://malu.localhost/", page.lastLoadedUrl)
        val html = CompletableFuture.supplyAsync { page.load() }
        assertThrows(TimeoutException::class.java) { html.get(200, TimeUnit.MILLISECONDS) }
        // As the app starts, the main thread is busy with its screens, and the page does not wait for it.
        CompletableFuture.runAsync { ahead.show(page(lights)) }
        assertTrue("data-opening" in html.get(20, TimeUnit.SECONDS))
        idle()
        assertEquals("the page is not loaded twice", 0, page.reloadInvocations)
        page.say("ready", """"away":false,"settings":true""")
        page.drawn!!()
        val told = mutableListOf<String>()
        ahead.listen(object : PageHost.Listener {
            override fun onOwnSettings(own: Boolean) {
                told += "settings $own"
            }

            override fun onDrawn() {
                told += "drawn"
            }
        })
        assertEquals(listOf("settings true", "drawn"), told)
        ahead.show(page(heating))
        assertEquals(1, page.reloadInvocations)
        assertFalse("only the start opens the app", "data-opening" in page.load())
        ahead.destroy()
    }

    @Test
    fun aWebViewThatStillWaitsForItsPageIsLetGoWithTheHost() {
        val ahead = PageHost(activity, graph, opening = true)
        ahead.open(1080, 2400, Insets())
        val page = Shadow.extract<WebViewStandIn>(ahead.webView)
        val answer = CompletableFuture.supplyAsync { page.request("https://malu.localhost/", mainFrame = true)!!.statusCode }
        assertThrows(TimeoutException::class.java) { answer.get(200, TimeUnit.MILLISECONDS) }
        ahead.destroy()
        assertEquals(204, answer.get(20, TimeUnit.SECONDS))
    }

    @Test
    fun aPageHearsOfInsetsThatChangedWhileItLoadedBeforeItAppears() {
        host.show(page(lights))
        view.load()
        host.setInsets(Insets(top = 48, keyboard = true))
        view.say("hello")
        val (insets, states) = heard(2)
        assertTrue(insets, insets.startsWith("""{"t":"insets","css":":root{--malu-inset-top:48px;""") && insets.endsWith(""","keyboard":true}"""))
        assertEquals("""{"t":"states"}""", states)
    }

    @Test
    fun aChangedPageIsReloadedWhichKeepsItsViewAndWhereItIsScrolledTo() {
        host.show(page(lights))
        assertEquals("https://malu.localhost/", view.lastLoadedUrl)
        assertEquals(0, view.reloadInvocations)
        view.load()
        view.say("hello")
        host.show(page(lights.copy(content = "<p>Lamps</p>")))
        assertEquals(1, view.reloadInvocations)
        assertTrue("<p>Lamps" in view.load().replace("\\u003c", "<"))
    }

    @Test
    fun cardsThatMoveOrLeaveOrTakeAnotherNameNeedNoLoad() {
        host.show(page(lights, heating))
        view.load()
        host.show(page(heating, lights))
        view.say("hello")
        assertEquals("""{"t":"cards","cards":[["heating","Heating"],["lights","Lights"]]}""", heard(2).first())
        host.show(page(heating, lights))
        host.show(page(lights.copy(name = "Lamps")))
        assertEquals("""{"t":"cards","cards":[["lights","Lamps"]]}""", heard(3).last())
        assertEquals(0, view.reloadInvocations)
        host.show(page(lights, heating))
        assertEquals("a card that comes back is not in the page any more", 1, view.reloadInvocations)
    }

    @Test
    fun onlyTheUsersHandPutsTheCardsInAnotherOrderOnceForEachTouch() {
        fun touch() = host.webView!!.dispatchTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 0f, 0f, 0))
        fun order(vararg ids: String) = view.say("order", ids.joinToString(",", "\"ids\":[", "]") { "\"$it\"" })
        host.show(page(lights, heating))
        view.load()
        view.say("hello")
        host.setEditing(true, null)
        order("heating", "lights")
        assertEquals("a script on its own changes nothing", emptyList<Any>(), orders)
        touch()
        order("heating", "lights")
        order("lights", "heating")
        assertEquals(listOf(listOf("heating", "lights")), orders)
    }

    @Test
    fun favoritesChosenOnThePageGoIntoTheDashboardWithoutALoadAndThoseOfABackupWithOne() {
        fun choose(id: String) = view.say("favorites", """"ids":["$id"]""")
        host.show(page(lights))
        assertFalse("favorites" in view.load())
        choose("light.desk")
        assertEquals(listOf("light.desk"), graph.library.library.value.favorites)
        host.show(page(lights, favorites = listOf("light.desk")))
        assertEquals(0, view.reloadInvocations)
        host.show(page(lights, favorites = listOf("fan.attic")))
        assertEquals(1, view.reloadInvocations)
        assertTrue(""""favorites":["fan.attic"]""" in view.load())

        host.show(PageBuilder.preview(Library(listOf(lights), listOf("fan.attic")), lights.copy(content = ""), graph.entities.snapshot.value, "en"))
        assertTrue("a preview shows them", """"favorites":["fan.attic"]""" in view.load())
        choose("light.hall")
        assertEquals("and changes nothing", listOf("light.desk"), graph.library.library.value.favorites)
    }

    @Test
    fun aReloadBringsThePageBackWhateverAddressAScriptGaveIt() {
        host.show(page(lights))
        assertTrue("Lights" in view.load("https://malu.localhost/rooms?from=menu"))
        assertEquals("only as the page itself", 403, view.request("https://malu.localhost/")?.statusCode)
    }

    @Test
    fun aPageThatLosesItsRendererComesBackInANewFrameAndOneThatKeepsLosingItWaits() {
        host.show(page(lights))
        val first = host.webView
        view.loseRenderer()
        assertEquals(1, host.losses.value)
        showFrame()
        assertNotSame(first, host.webView)
        assertEquals("the new WebView shows the page", "https://malu.localhost/", view.lastLoadedUrl)
        view.loseRenderer()
        assertEquals(PageHost.Trouble.STOPPING, host.trouble.value)
        assertEquals("nothing asks for a new frame", 1, host.losses.value)
    }

    @Test
    fun aRendererAndroidTakesBackBehindOtherAppsIsNotThePagesDoing() {
        host.show(page(lights))
        repeat(3) {
            comeToTheFront(false)
            view.loseRenderer()
            showFrame()
        }
        assertEquals(null, host.trouble.value)
        assertEquals("https://malu.localhost/", view.lastLoadedUrl)
    }

    @Test
    fun aPageThatKeptStoppingStartsOverOnceItChangesOrTheUserAsks() {
        fun stop() = repeat(2) {
            showFrame()
            comeToTheFront(true)
            view.loseRenderer()
        }
        host.show(page(lights))
        stop()
        assertEquals(PageHost.Trouble.STOPPING, host.trouble.value)
        host.show(page(lights.copy(content = "<p>Lamps</p>")))
        assertEquals("a changed page may do better", null, host.trouble.value)
        stop()
        assertEquals(PageHost.Trouble.STOPPING, host.trouble.value)
        host.retry()
        assertEquals(null, host.trouble.value)
    }

    @Test
    fun aPageThatKeptStoppingStartsOverWithoutTheCardThatDidIt() {
        host.show(page(lights, heating))
        view.loseRenderer()
        showFrame()
        view.loseRenderer()
        assertEquals(PageHost.Trouble.STOPPING, host.trouble.value)
        host.show(page(heating))
        assertEquals(null, host.trouble.value)
    }

    @Test
    fun aPageIsHeardHoweverMuchTheOneBeforeItSaid() {
        host.show(page(lights))
        view.load()
        repeat(300) { view.say("popups", "\"open\":true") }
        view.say("hello")
        host.show(page(lights.copy(content = "<p>Lamps</p>")))
        idle()
        assertEquals("the app reads no more of the first", emptyList<Any>(), view.heard)
        view.load()
        view.say("hello")
        assertEquals(listOf("""{"t":"states"}"""), heard(1))
    }

    @Test
    fun aRendererThatHangsIsEnded() {
        var ended = false
        view.renderer!!.onRenderProcessUnresponsive(host.webView!!, object : WebViewRenderProcess() {
            override fun terminate(): Boolean {
                ended = true
                return true
            }
        })
        assertTrue(ended)
    }
}
