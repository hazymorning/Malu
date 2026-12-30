package io.github.hazymorning.malu.ui.dashboard

import android.app.Application
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.core.view.descendants
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.end
import io.github.hazymorning.malu.signedIn
import io.github.hazymorning.malu.ui.theme.MaluTheme
import io.github.hazymorning.malu.web.WebViewStandIn
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DashboardScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var graph: AppGraph
    private lateinit var dashboard: DashboardPage
    private var shown = 0

    private val page get() = Shadow.extract<WebViewStandIn>(dashboard.host.webView)

    @Before
    fun open() {
        graph = signedIn(rule.activity.application)
        graph.library.add(BlockKind.MODULE, "Lights", "<p>Lights</p>")
        dashboard = DashboardPage(rule.activity, graph, opening = true).also { it.open() }
    }

    @After
    fun end() = graph.end()

    private fun showScreen() = rule.setContent {
        MaluTheme {
            DashboardScreen(
                graph, { dashboard }, covered = false, hidden = false, editing = false, onEditingChange = {}, focus = null, onFocused = {},
                onNavigate = {}, onShown = { shown++ }, onBackground = {},
            )
        }
    }

    private fun say(t: String, more: String = "") {
        page.say(t, more)
        rule.waitForIdle()
    }

    @Test
    fun thePageThatLoadsAheadOfTheScreenShowsInIt() {
        val opened = dashboard.host.webView
        assertTrue("Lights" in page.load())
        showScreen()
        rule.waitForIdle()
        assertSame(opened, (rule.activity.window.decorView as ViewGroup).descendants.filterIsInstance<WebView>().single())
        assertEquals("the page is not loaded twice", 0, page.reloadInvocations)
        say("hello")
        say("ready", """"away":false,"settings":true""")
        assertEquals("a page that is ready has yet to be drawn", 0, shown)
        page.drawn!!()
        assertEquals(1, shown)
    }

    @Test
    fun theAppsButtonForTheSettingsComesWithAPageThatHasNone() {
        page.load()
        showScreen()
        rule.onNodeWithTag("open-settings").assertDoesNotExist()
        say("hello")
        say("ready", """"away":false,"settings":false""")
        rule.onNodeWithTag("open-settings").assertExists()
    }
}
