package io.github.hazymorning.malu.ui.editor

import android.app.Application
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.view.children
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.ui.signedIn
import io.github.hazymorning.malu.ui.theme.MaluTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.system.measureNanoTime

/** The whole screen of the editor: its field, checks, suggestions, draft and preview. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h911dp-420dpi", application = Application::class)
class EditorScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun aKeyIsTakenAsFastInALongBlockAsInAShortOne() {
        val graph = signedIn(rule.activity.application)
        rule.waitUntil(WAIT) { graph.ready.value }
        val line = "const lamp = ha.state('light.desk'); // here\n"
        val short = graph.library.add(BlockKind.SCRIPT, "Short", line.repeat(20)).id
        val long = graph.library.add(BlockKind.SCRIPT, "Long", line.repeat(4_000)).id
        var open by mutableStateOf("")
        rule.setContent { MaluTheme { if (open.isNotEmpty()) EditorScreen(graph, open) {} } }

        fun key() {
            rule.runOnUiThread {
                val field = checkNotNull(rule.activity.window.decorView.field())
                field.text.insert(field.selectionEnd, "x")
            }
            rule.waitForIdle()
        }

        fun usual(id: String): Long {
            rule.runOnUiThread { open = id }
            rule.waitForIdle()
            repeat(10) { key() }
            return List(15) { measureNanoTime { key() } }.sorted()[7]
        }

        usual(short)
        val inShort = usual(short)
        val inLong = usual(long)
        assertTrue("${inLong / 1_000_000} ms in the long one, ${inShort / 1_000_000} ms in the short one", inLong < 4 * inShort)
    }

    private fun View.field(): CodeField? =
        this as? CodeField ?: (this as? ViewGroup)?.children?.firstNotNullOfOrNull { it.field() }

    private companion object {
        const val WAIT = 20_000L
    }
}
