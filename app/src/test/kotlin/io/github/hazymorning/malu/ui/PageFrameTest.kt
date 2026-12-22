package io.github.hazymorning.malu.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.end
import io.github.hazymorning.malu.web.PageHost
import io.github.hazymorning.malu.web.WebViewStandIn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PageFrameTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun theWindowDrawsBeforeTheWebViewIsBuiltAndALostOneIsReplaced() {
        val graph = AppGraph(rule.activity.application)
        lateinit var host: PageHost
        rule.setContent {
            host = rememberPageHost(graph, object : PageHost.Listener {})
            PageFrame(host, Modifier.fillMaxSize())
        }
        rule.waitForIdle()
        assertEquals(null, host.webView)
        rule.draw()
        val first = host.webView
        assertNotNull(first)
        rule.runOnUiThread { Shadow.extract<WebViewStandIn>(first).loseRenderer() }
        rule.waitForIdle()
        assertNotNull(host.webView)
        assertNotSame(first, host.webView)
        graph.end()
    }
}
