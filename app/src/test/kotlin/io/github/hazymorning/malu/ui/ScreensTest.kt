package io.github.hazymorning.malu.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.Setup
import io.github.hazymorning.malu.content.Cards
import io.github.hazymorning.malu.content.MaluStyle
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.signedIn
import io.github.hazymorning.malu.ui.blocks.BlocksScreen
import io.github.hazymorning.malu.ui.cards.AddCard
import io.github.hazymorning.malu.ui.cards.AddCardScreen
import io.github.hazymorning.malu.ui.cards.CardKind
import io.github.hazymorning.malu.ui.dashboard.CardSheet
import io.github.hazymorning.malu.ui.dashboard.DashboardEmpty
import io.github.hazymorning.malu.ui.dashboard.EditBar
import io.github.hazymorning.malu.ui.dashboard.PreviewBar
import io.github.hazymorning.malu.ui.dashboard.WaitingBar
import io.github.hazymorning.malu.ui.dashboard.rememberCardEditState
import io.github.hazymorning.malu.ui.editor.EditorScreen
import io.github.hazymorning.malu.ui.onboarding.SetupScreen
import io.github.hazymorning.malu.ui.onboarding.WelcomeScreen
import io.github.hazymorning.malu.ui.settings.BackupScreen
import io.github.hazymorning.malu.ui.settings.ConnectionScreen
import io.github.hazymorning.malu.ui.settings.FontsScreen
import io.github.hazymorning.malu.ui.settings.LicencesScreen
import io.github.hazymorning.malu.ui.settings.SettingsScreen
import io.github.hazymorning.malu.ui.settings.UpdatesSheet
import io.github.hazymorning.malu.ui.theme.MaluTheme
import io.github.hazymorning.malu.web.PageHost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import kotlin.math.abs

/** What holds for every screen of the app, measured on each at the size of a phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "de-w411dp-h911dp-420dpi", application = Application::class)
class ScreensTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val nothing = {}

    private fun screens(graph: AppGraph): Map<String, @Composable () -> Unit> {
        graph.library.addAll(MaluStyle.blocks(Cards.Texts(rule.activity)))
        val style = graph.library.library.value.of(BlockKind.STYLE).first()
        val card = Block(kind = BlockKind.MODULE, name = "Licht", content = "<section></section>")
        return mapOf(
            "settings" to { SettingsScreen(graph, nothing, {}, nothing) },
            "connection" to { ConnectionScreen(graph, nothing, {}) },
            "backup" to { BackupScreen(graph, nothing) },
            "fonts" to { FontsScreen(graph, nothing) },
            "licences" to { LicencesScreen(nothing) },
            "styles" to { BlocksScreen(graph, BlockKind.STYLE, nothing, { _, _ -> }, {}, { _, _ -> }) },
            "the editor" to { EditorScreen(graph, style.id, onBack = nothing, onWish = { _, _ -> }) },
            "a search in the editor" to { EditorScreen(graph, style.id, find = "color", onBack = nothing, onWish = { _, _ -> }) },
            "adding" to { AddCard(graph, rememberToaster(), after = null, view = null, {}, {}, {}, {}, nothing) },
            "a card for a device" to { AddCardScreen(graph, CardKind.LIGHT, after = null, view = null, nothing) {} },
            "start" to { SetupScreen(graph, Setup.Choose) },
            "welcome" to { WelcomeScreen(graph) {} },
            "a card's sheet" to {
                CardSheet(card, graph.library.library.value, "Lampe", listOf("Bad"), {}, nothing, rememberCardEditState(graph.library, rememberToaster()), nothing, nothing, nothing)
            },
            "updates" to { UpdatesSheet(graph, nothing) },
            "a question" to { DiscardQuestion(nothing, nothing) },
            "a page that keeps stopping" to {
                PageTrouble(rememberPageHost(graph, object : PageHost.Listener {}), PageHost.Trouble.STOPPING, nothing, "Einstellungen" to nothing)
            },
            "the bar of edit mode" to { EditBar(held = false, overBin = false, {}, nothing, nothing, nothing) },
            "an empty dashboard" to { DashboardEmpty(building = false, nothing, nothing, nothing) },
            "the wish for one style" to { WishSheet(graph.ai, style, { _, _ -> }, nothing) },
            "a wish on its way" to { WaitingBar(picked = false, {}, nothing, nothing, nothing) },
            "a wish on its way to the app that is picked" to { WaitingBar(picked = true, {}, nothing, nothing, nothing) },
            "a preview" to { PreviewBar(picked = true, {}, replacesAll = false, troubled = false, nothing, nothing, nothing) },
            "a preview of a whole dashboard" to { PreviewBar(picked = false, {}, replacesAll = true, troubled = false, nothing, nothing, nothing) },
            "a preview that does not work yet" to { PreviewBar(picked = true, {}, replacesAll = true, troubled = true, nothing, nothing, nothing) },
        )
    }

    private fun onEach(check: (screen: String, nodes: List<SemanticsNode>) -> Unit) {
        val screens = screens(signedIn(rule.activity.application))
        var shown by mutableStateOf<@Composable () -> Unit>({})
        rule.setContent { MaluTheme { Surface(Modifier.fillMaxSize()) { shown() } } }
        for ((name, screen) in screens) {
            shown = screen
            rule.waitForIdle()
            // A sheet and a question lie in a window of their own, the last one.
            check(name, rule.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().last().below())
        }
    }

    private fun SemanticsNode.below(): List<SemanticsNode> = children.flatMap { listOf(it) + it.below() }

    private val SemanticsNode.top get() = positionInRoot.y
    private val SemanticsNode.bottom get() = positionInRoot.y + size.height

    @Test
    fun everySectionKeepsItsDistance() {
        val wrong = mutableListOf<String>()
        var measured = 0
        onEach { screen, nodes ->
            val density = nodes.first().layoutInfo.density.density
            // A row counts as a whole, not by the words in it.
            val seen = nodes.filter { it.children.isEmpty() || it.config.isMergingSemanticsOfDescendants }
            nodes.filter { SemanticsProperties.Heading in it.config }.drop(1).forEach { title ->
                val above = (title.top - seen.map { it.bottom }.filter { it <= title.top }.max()) / density
                val under = (seen.map { it.top }.filter { it >= title.bottom }.min() - title.bottom) / density
                val words = title.config[SemanticsProperties.Text].joinToString()
                if (abs(above - Spacing.section.value) > ROUNDING) wrong += "$screen: $above dp above „$words“"
                if (abs(under - Spacing.heading.value) > ROUNDING) wrong += "$screen: $under dp under „$words“"
                measured++
            }
        }
        assertEquals(emptyList<String>(), wrong)
        assertEquals("sections measured", true, measured >= 7)
    }

    @Test
    fun whateverIsTappedSaysWhatItIs() {
        val mute = mutableListOf<String>()
        onEach { screen, nodes ->
            nodes.filter { hasClickAction().matches(it) && it.config.getOrNull(SemanticsActions.SetText) == null }
                // Material's own shade beside a sheet fills the window; a tap on it closes the sheet.
                .filter { it.config.getOrNull(SemanticsProperties.Role) == null && it.size != it.root?.semanticsOwner?.rootSemanticsNode?.size }
                .forEach { mute += "$screen: ${it.config}" }
        }
        assertEquals(emptyList<String>(), mute)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "de-w360dp-h740dp-xhdpi", fontScale = 2f)
    fun largeLettersTearNoButtonAndLeaveEverySentenceItsRoom() {
        val torn = mutableListOf<String>()
        onEach { screen, nodes ->
            val buttons = nodes.filter { it.config.getOrNull(SemanticsProperties.Role) == Role.Button }.flatMap { it.below() }.mapNotNull { it.lines() }
            val sentences = nodes.mapNotNull { it.lines() }.filter { it.lineCount > 3 && it.lineCount >= it.words.split(" ").size }
            (buttons.filter { it.tearsAWord } + sentences).forEach { torn += "$screen: ${it.words}" }
        }
        assertEquals(emptyList<String>(), torn)
    }

    private fun SemanticsNode.lines(): TextLayoutResult? {
        val lines = mutableListOf<TextLayoutResult>()
        val known = config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(lines) == true
        return if (known) lines.single() else null
    }

    private val TextLayoutResult.words get() = layoutInput.text.text
    private val TextLayoutResult.tearsAWord get() = (0 until lineCount - 1).any { words[getLineEnd(it) - 1].isLetter() }

    @Test
    fun aQuestionCanBeReadToItsEndInLargeLetters() {
        val end = "Hier endet, was zu lesen war."
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                MaluTheme {
                    Question("Vertrauen?", "Ja", nothing, nothing) {
                        repeat(12) { Text("Ein Absatz, der in großen Buchstaben über mehrere Zeilen läuft.") }
                        Text(end)
                    }
                }
            }
        }
        rule.onNodeWithText(end).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Ja").assertIsDisplayed()
    }

    @Test
    fun aSheetLiesAboveTheKeyboardFromItsTitleToItsButton() {
        val graph = signedIn(rule.activity.application)
        rule.setContent { MaluTheme { WishSheet(graph.ai, Asking.LOOK, {}, nothing) } }
        rule.waitForIdle()
        val window = checkNotNull(ShadowDialog.getLatestDialog().window).decorView
        val keyboard = window.height * 2 / 5
        rule.runOnUiThread {
            val insets = WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, keyboard)).build()
            ViewCompat.dispatchApplyWindowInsets(window, insets)
        }
        rule.onNodeWithTag("wish-send").assertIsDisplayed()
        val sheet = rule.onNodeWithTag("wish-send").fetchSemanticsNode()
        val inset = Spacing.inset.value * sheet.layoutInfo.density.density
        assertEquals("room below the button", inset, window.height - keyboard - sheet.boundsInWindow.bottom, 1f)
        assertTrue(rule.onNodeWithText(rule.activity.getString(Asking.LOOK.question)).fetchSemanticsNode().boundsInWindow.top > 0)
    }

    private companion object {
        /** A distance falls on whole pixels, one of which is less than half a dp here. */
        const val ROUNDING = 0.8f
    }
}
