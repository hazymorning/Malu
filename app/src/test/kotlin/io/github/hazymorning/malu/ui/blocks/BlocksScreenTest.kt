package io.github.hazymorning.malu.ui.blocks

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.content.MaluStyle
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.Wish
import io.github.hazymorning.malu.signedIn
import io.github.hazymorning.malu.ui.Asking
import io.github.hazymorning.malu.ui.theme.MaluTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h911dp-420dpi", application = Application::class)
class BlocksScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun whatIsFoundStandsRightBelowTheSearchWithTheNamesFirst() {
        val graph = signedIn(rule.activity.application)
        val scripts = List(10) { graph.library.add(BlockKind.SCRIPT, "Script $it", if (it == 3) "show(lamp)" else "") }
        val named = graph.library.add(BlockKind.SCRIPT, "Lamps", "")
        val opened = mutableListOf<Pair<String, String?>>()
        rule.setContent { MaluTheme { BlocksScreen(graph, BlockKind.SCRIPT, {}, { id, find -> opened += id to find }, {}, { _, _ -> }) } }

        val search = rule.onNodeWithTag("find-block")
        val before = search.getUnclippedBoundsInRoot()
        search.performTextInput("lamp")
        rule.waitUntil { rule.onAllNodesWithTag("new-block").fetchSemanticsNodes().isEmpty() }
        assertEquals("the search stays where someone types", before, search.getUnclippedBoundsInRoot())
        val first = rule.onNodeWithText("Lamps").getUnclippedBoundsInRoot().top
        assertTrue("$first", first - before.bottom < 100.dp)
        assertTrue(rule.onNodeWithText("Script 3").getUnclippedBoundsInRoot().top > first)
        rule.onNodeWithText("Script 4").assertDoesNotExist()
        rule.onNodeWithText("Script 3").performClick()
        rule.onNodeWithText("Lamps").performClick()
        assertEquals(listOf(scripts[3].id to "lamp", named.id to null), opened)

        search.performTextClearance()
        rule.waitUntil { rule.onAllNodesWithTag("new-block").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Script 0").assertIsDisplayed()
    }

    @Test
    fun aWishIsForSomethingNewAboveTheListAndForOneBlockInItsMenu() {
        val graph = signedIn(rule.activity.application)
        val card = graph.library.add(BlockKind.MODULE, "Lamp", "")
        val part = graph.library.add(BlockKind.SCRIPT, "Malu", "/* ${MaluStyle.SCRIPT_MARK} basics. */")
        val own = graph.library.add(BlockKind.SCRIPT, "Mine", "")
        val wishes = mutableListOf<Wish.About>()
        var kind by mutableStateOf(BlockKind.MODULE)
        rule.setContent { MaluTheme { key(kind) { BlocksScreen(graph, kind, {}, { _, _ -> }, {}, { about, _ -> wishes += about }) } } }

        fun wish(asking: Asking) {
            rule.onNodeWithText(rule.activity.getString(asking.example)).assertIsDisplayed()
            rule.onNodeWithTag("wish").performTextInput("Make it round")
            rule.onNodeWithTag("wish-send").performClick()
            rule.waitForIdle()
        }

        fun wishFor(name: String, asking: Asking) {
            rule.onNodeWithContentDescription(rule.activity.getString(R.string.block_more, name)).performClick()
            rule.onNodeWithText(rule.activity.getString(R.string.wish_with_ai)).performClick()
            wish(asking)
        }

        rule.onNodeWithTag("new-block").performClick()
        rule.onNodeWithTag("with-ai").performClick()
        wish(Asking.ADD)
        assertEquals(listOf<Wish.About>(Wish.About.NewCard()), wishes)
        wishFor(card.name, Asking.CHANGE)
        assertEquals(Wish.About.Card(card.id), wishes.last())
        kind = BlockKind.SCRIPT
        rule.waitForIdle()
        rule.onNodeWithTag("with-ai").performClick()
        wish(Asking.FUNCTION)
        assertEquals(Wish.About.Dashboard(), wishes.last())
        wishFor(own.name, Asking.CHANGE_FUNCTION)
        assertEquals(Wish.About.Dashboard(own.id), wishes.last())
        wishFor(part.name, Asking.CHANGE_FUNCTION)
        assertEquals("a part of the Malu style stays as it is", Wish.About.Dashboard(), wishes.last())
        assertEquals(5, wishes.size)
    }
}
