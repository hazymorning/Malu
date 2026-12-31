package io.github.hazymorning.malu.ui.editor

import android.app.Application
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextRange
import androidx.core.view.children
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.Wish
import io.github.hazymorning.malu.signedIn
import io.github.hazymorning.malu.ui.theme.MaluTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.system.measureNanoTime

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h911dp-420dpi", application = Application::class)
class EditorScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun aKeyIsTakenAsFastInALongBlockAsInAShortOne() {
        val graph = signedIn(rule.activity.application)
        val line = "const lamp = ha.state('light.desk'); // here\n"
        val short = graph.library.add(BlockKind.SCRIPT, "Short", line.repeat(20)).id
        val long = graph.library.add(BlockKind.SCRIPT, "Long", line.repeat(4_000)).id
        var open by mutableStateOf("")
        rule.setContent { MaluTheme { if (open.isNotEmpty()) EditorScreen(graph, open, onBack = {}, onWish = { _, _ -> }) } }

        fun key() {
            rule.runOnUiThread {
                val field = checkNotNull(rule.activity.window.decorView.field())
                field.text.insert(field.selectionEnd, "x")
            }
            rule.waitForIdle()
        }

        // What else the machine does only ever slows a key down, so the fastest one tells what it takes.
        fun fastest(id: String): Long {
            rule.runOnUiThread { open = id }
            rule.waitForIdle()
            repeat(10) { key() }
            return List(25) { measureNanoTime { key() } }.min()
        }

        fastest(short)
        val inShort = fastest(short)
        val inLong = fastest(long)
        assertTrue("${inLong / 1_000_000} ms in the long one, ${inShort / 1_000_000} ms in the short one", inLong < 4 * inShort)
    }

    @Test
    fun aKeyThatIsHeldGoesOnAndStopsWhereItIsLetGo() {
        val field = CodeField(rule.activity, "x".repeat(100), TextRange(80))
        rule.setContent { MaluTheme { KeyBar(field, BlockKind.SCRIPT, catalog = null) } }
        val left = rule.onNodeWithContentDescription(rule.activity.getString(R.string.editor_left))
        left.performClick()
        rule.waitForIdle()
        assertEquals(TextRange(79), field.selected)
        rule.mainClock.autoAdvance = false
        left.performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(1_000)
        val held = field.selected
        assertTrue("$held", held.start in 60..74)
        left.performTouchInput { up() }
        rule.mainClock.advanceTimeBy(1_000)
        assertEquals(held, field.selected)
        left.performClick()
        rule.mainClock.advanceTimeBy(1_000)
        assertEquals(TextRange(held.start - 1), field.selected)
    }

    @Test
    fun aWishTakesTheCodeAsItIsInTheEditor() {
        val graph = signedIn(rule.activity.application)
        val script = graph.library.add(BlockKind.SCRIPT, "Lamp", "const lamp = 1;")
        val wishes = mutableListOf<Pair<Wish.About, String>>()
        rule.setContent { MaluTheme { EditorScreen(graph, script.id, onBack = {}, onWish = { about, text -> wishes += about to text }) } }
        rule.runOnUiThread { checkNotNull(rule.activity.window.decorView.field()).text.insert(0, "// Mine\n") }
        rule.waitUntil { graph.drafts.get(script.id) != null }

        rule.onNodeWithContentDescription(rule.activity.getString(R.string.block_more, script.name)).performClick()
        rule.onNodeWithText(rule.activity.getString(R.string.wish_with_ai)).performClick()
        rule.onNodeWithTag("wish").performTextInput("Let it blink")
        rule.onNodeWithTag("wish-send").performClick()
        rule.waitForIdle()
        assertEquals(listOf(Wish.About.Dashboard(script.id) to "Let it blink"), wishes)
        assertEquals("// Mine\nconst lamp = 1;", graph.library.library.value[script.id]?.content)
        assertNull("nothing of it waits as a draft over the answer", graph.drafts.get(script.id))
    }

    private fun View.field(): CodeField? =
        this as? CodeField ?: (this as? ViewGroup)?.children?.firstNotNullOfOrNull { it.field() }
}
