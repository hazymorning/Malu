package io.github.hazymorning.malu.ui.dashboard

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.os.SystemClock
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.core.view.descendants
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.content.cards
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.DashboardLook
import io.github.hazymorning.malu.data.Wish
import io.github.hazymorning.malu.end
import io.github.hazymorning.malu.signedIn
import io.github.hazymorning.malu.ui.AiApps
import io.github.hazymorning.malu.ui.installAi
import io.github.hazymorning.malu.ui.theme.MaluTheme
import io.github.hazymorning.malu.web.WebViewStandIn
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowToast
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter.from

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

    private var editing by mutableStateOf(false)
    private var wished by mutableStateOf<Wish?>(null)
    private var behind: Pair<Int?, Int?>? = null

    private fun showScreen() = rule.setContent {
        MaluTheme {
            DashboardScreen(
                graph, { dashboard }, covered = false, hidden = false, editing, onEditingChange = { editing = it }, focus = null, onFocused = {},
                wished, onWished = { wished = null }, onNavigate = {}, onShown = { shown++ },
                onBackground = { top, bottom -> behind = top to bottom },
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

    private val clipboard get() = rule.activity.getSystemService(ClipboardManager::class.java)
    private val copied get() = clipboard.primaryClip?.getItemAt(0)?.text.toString()
    private val answer = "Here it is:\n```html\n<card title=\"Tea\"><tile entity=\"light.a\"></tile></card>\n```"

    private fun waitFor(what: () -> Boolean) = rule.waitUntil(timeoutMillis = 10_000, what)
    private fun tap(tag: String) = rule.onNodeWithTag(tag).performClick()
    private fun cards() = graph.library.library.value.cards().map { it.name }

    private fun focus(on: Boolean) {
        ReflectionHelpers.callInstanceMethod<Unit>(rule.activity.window.decorView.parent, "windowFocusChanged", from(Boolean::class.java, on))
        rule.waitForIdle()
    }

    /** As the user does in another app, during which this one is out of sight of the clipboard. */
    private fun copyElsewhere(text: String) {
        focus(false)
        SystemClock.sleep(5)
        clipboard.setPrimaryClip(ClipData.newPlainText("Chat", text))
        focus(true)
    }

    @Test
    fun aWishGoesToAnotherAppAndItsAnswerShowsInPlaceUntilTheUserKeepsIt() {
        assertFalse("Tea" in page.load())
        showScreen()
        editing = true
        rule.onNodeWithTag("wish").performTextInput("Show the tea")
        tap("wish-send")
        waitFor { graph.wishes.wish.value != null }
        assertFalse("edit mode ends", editing)
        assertTrue("the wish, the card in sight and how to write one", listOf("Show the tea", "<p>Lights</p>", "<tile entity").all { it in copied })
        val sent = shadowOf(rule.activity).nextStartedActivity
        assertEquals(copied, sent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)?.getStringExtra(Intent.EXTRA_TEXT))
        rule.onNodeWithTag("wish-paste").assertExists()

        copyElsewhere("Sure, one moment.")
        rule.onNodeWithText(rule.activity.getString(R.string.wish_no_answer)).assertExists()
        assertEquals("a copy without code is no answer", null, graph.wishes.wish.value?.answer)
        copyElsewhere(answer)
        waitFor { "Tea" in page.load() }
        assertEquals("the library waits for the user", listOf("Lights"), cards())
        // The bar can still be tapped while it leaves.
        rule.mainClock.autoAdvance = false
        repeat(2) { tap("wish-keep") }
        rule.mainClock.autoAdvance = true
        waitFor { graph.wishes.wish.value == null }
        assertEquals(listOf("Lights", "Tea"), cards())
        rule.onNodeWithTag("wish-keep").assertDoesNotExist()
        rule.onNodeWithText(rule.activity.getString(R.string.action_undo)).performClick()
        waitFor { cards() == listOf("Lights") }
    }

    private fun started(): Intent? = shadowOf(rule.activity.application).nextStartedActivity

    @Test
    fun aWishGoesRightIntoTheUsersAiAppAndTheWayBackToItsChatStaysOpen() {
        installAi(rule.activity, AiApps.KNOWN[0], "Talk")
        graph.ai.look()
        waitFor { graph.ai.app != null }
        page.load()
        showScreen()
        editing = true
        rule.onNodeWithTag("wish").performTextInput("Show the tea")
        tap("wish-send")
        waitFor { graph.wishes.wish.value != null }
        val sent = checkNotNull(started())
        assertEquals("no detour by the share sheet", AiApps.KNOWN[0], sent.component?.packageName)
        assertEquals(copied, sent.getStringExtra(Intent.EXTRA_TEXT))
        tap("wish-chat")
        assertEquals(Intent.ACTION_MAIN, started()?.action)

        copyElsewhere(answer)
        waitFor { "Tea" in page.load() }
        tap("wish-chat")
        assertEquals("the chat goes on from the preview", Intent.ACTION_MAIN, started()?.action)
        say("hello")
        say("problem", """"code":"script","detail":"x is not defined"""")
        tap("wish-chat")
        assertTrue(copied, "x is not defined" in copied)
        assertEquals("and gets what does not work", Intent.ACTION_MAIN, started()?.action)
        assertEquals("with a word on what to do there", rule.activity.getString(R.string.wish_trouble_copied), ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun whoHasSeveralAiAppsIsAskedOnceAndCanChooseAnewByTheIcon() {
        installAi(rule.activity, AiApps.KNOWN[0], "Talk", takesText = false)
        installAi(rule.activity, AiApps.KNOWN[1], "Chat")
        graph.ai.look()
        waitFor { graph.ai.installed.value.size == 2 }
        page.load()
        showScreen()
        editing = true
        rule.onNodeWithTag("wish-ai").assertDoesNotExist()
        rule.onNodeWithTag("wish").performTextInput("Show the tea")
        tap("wish-send")
        assertEquals("the wish waits for the choice", null, graph.wishes.wish.value)
        rule.onNodeWithText("Talk").performClick()
        waitFor { graph.wishes.wish.value != null }
        assertEquals("it goes on right there", "Show the tea", graph.wishes.wish.value?.text)
        assertEquals("an app that takes no text just opens", Intent.ACTION_MAIN, started()?.action)
        assertEquals(rule.activity.getString(R.string.wish_copied), ShadowToast.getTextOfLatestToast())

        tap("wish-cancel")
        editing = true
        rule.onNodeWithText(rule.activity.getString(R.string.wish_change, "Talk")).assertExists()
        tap("wish-ai")
        rule.onNodeWithText("Chat").performClick()
        waitFor { graph.ai.app?.name == "Chat" }
        assertEquals("a change of the app sends nothing", null, graph.wishes.wish.value)
    }

    @Test
    fun eachNewCopyTakesThePlaceOfThePreviewAndADroppedOneLeavesNothing() {
        page.load()
        showScreen()
        wished = Wish("Tea", Wish.About.NewCard())
        waitFor { graph.wishes.wish.value != null }
        tap("wish-paste")
        assertEquals("the wish itself is no answer to it", null, graph.wishes.wish.value?.answer)
        copyElsewhere(answer)
        waitFor { "Tea" in page.load() }
        copyElsewhere(answer.replace("Tea", "Coffee"))
        waitFor { page.load().let { "Coffee" in it && "Tea" !in it } }
        tap("wish-drop")
        waitFor { "Coffee" !in page.load() }
        assertEquals(listOf("Lights"), cards())
    }

    @Test
    fun thePreviewTellsWhenItTakesThePlaceOfTheWholeDashboard() {
        fun shows(text: Int) = rule.onAllNodesWithText(rule.activity.getString(text), substring = true).fetchSemanticsNodes().isNotEmpty()
        page.load()
        showScreen()
        wished = Wish("Tea", Wish.About.Dashboard())
        waitFor { graph.wishes.wish.value != null }
        copyElsewhere(answer)
        waitFor { "Tea" in page.load() && shows(R.string.wish_preview) }
        assertFalse("a card joins what is there", shows(R.string.wish_replaces))
        copyElsewhere("<dashboard><page title=\"Tea\"><card>all</card></page></dashboard>")
        waitFor { "Lights" !in page.load() && shows(R.string.wish_replaces) }
        assertTrue("and still tells how to go on", shows(R.string.wish_preview))
    }

    @Test
    fun codeInTheFieldShowsAtOnceAndWhatFailsInItIsReadyForTheChat() {
        page.load()
        showScreen()
        wished = Wish(answer, Wish.About.NewCard())
        waitFor { "Tea" in page.load() }
        rule.onNodeWithTag("wish-chat").assertDoesNotExist()
        say("hello")
        say("problem", """"code":"script","detail":"x is not defined"""")
        tap("wish-chat")
        assertTrue(copied, "x is not defined" in copied)
        assertEquals("a copy for the chat is no answer either", answer, graph.wishes.wish.value?.answer)
    }

    @Test
    fun thePhonesBarsGoWithThePageOrWithWhatTheAppPutsOverIt() {
        graph.settings.update { it.withDashboardLook(DashboardLook(page = Color.WHITE, strip = Color.BLACK), dark = false) }
        page.load()
        showScreen()
        waitFor { behind == Color.BLACK to Color.BLACK }
        wished = Wish(answer, Wish.About.NewCard())
        waitFor { behind == Color.BLACK to Color.WHITE }
        editing = true
        waitFor { behind == Color.WHITE to Color.WHITE }
    }

    @Test
    fun aViewWithALookOfItsOwnHasTheBarsFollowButTheNextStartGoesWithTheFirst() {
        page.load()
        showScreen()
        say("hello")
        say("look", """"dark":false,"look":{"page":"#ffffff"}""")
        waitFor { behind == Color.WHITE to Color.WHITE }
        say("view", """"away":true,"view":"cinema"""")
        say("look", """"dark":false,"look":{"page":"#000000"}""")
        waitFor { behind == Color.BLACK to Color.BLACK }
        assertEquals(Color.WHITE, graph.settings.settings.value.dashboardLook(dark = false)?.page)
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
