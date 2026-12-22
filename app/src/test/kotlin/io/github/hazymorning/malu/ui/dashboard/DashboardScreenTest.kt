package io.github.hazymorning.malu.ui.dashboard

import android.app.Application
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.view.descendants
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.end
import io.github.hazymorning.malu.ui.draw
import io.github.hazymorning.malu.ui.signedIn
import io.github.hazymorning.malu.ui.theme.MaluTheme
import io.github.hazymorning.malu.web.WebViewStandIn
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadow.api.Shadow

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class)
class DashboardScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun webView() = (rule.activity.window.decorView as ViewGroup).descendants.filterIsInstance<WebView>().firstOrNull()

    @Test
    fun theStartStaysCoveredUntilThePageIsDrawn() {
        val graph = signedIn(rule.activity.application)
        rule.waitUntil(WAIT) { graph.ready.value }
        graph.library.add(BlockKind.MODULE, "Lights", "<p>Lights</p>")
        var shown = 0
        rule.setContent {
            MaluTheme {
                DashboardScreen(
                    graph, covered = false, hidden = false, editing = false, onEditingChange = {}, focus = null, onFocused = {},
                    onNavigate = {}, opening = { shown == 0 }, onShown = { shown++ }, onBackground = {},
                )
            }
        }
        rule.draw()
        rule.waitUntil(WAIT) { webView()?.url != null }
        val page = Shadow.extract<WebViewStandIn>(webView())
        rule.runOnUiThread {
            page.load()
            page.say("hello")
            page.say("ready", """"away":false,"settings":true""")
        }
        rule.waitForIdle()
        assertEquals("neither the wait for the WebView nor a page that is only ready uncovers the start", 0, shown)
        rule.runOnUiThread { page.drawn!!() }
        rule.waitForIdle()
        assertEquals(1, shown)
        graph.end()
    }

    private companion object {
        const val WAIT = 20_000L
    }
}
