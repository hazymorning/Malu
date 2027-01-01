package io.github.hazymorning.malu.ui.dashboard

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.os.SystemClock
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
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
import io.github.hazymorning.malu.ui.installAi
import io.github.hazymorning.malu.ui.theme.MaluTheme
import io.github.hazymorning.malu.web.WebViewStandIn
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
@Config(sdk = [35], qualifiers = "w411dp-h911dp-420dpi", application = Application::class)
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
    private fun text(id: Int, vararg values: Any) = rule.activity.getString(id, *values)

    /** The page that the app now shows comes into sight. */
    private fun draw() {
        say("hello")
        say("ready", """"away":false,"settings":true""")
        page.drawn!!()
        rule.waitForIdle()
    }

    private fun wishFor(text: String) {
        tap("edit-look")
        rule.onNodeWithTag("wish").performTextInput(text)
        tap("wish-send")
    }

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
        wishFor("Show the tea")
        waitFor { graph.wishes.wish.value != null }
        assertFalse("edit mode makes room for the preview", editing)
        assertTrue("the wish, the card in sight and how to write one", listOf("Show the tea", "<p>Lights</p>", "<tile entity").all { it in copied })
        val sent = shadowOf(rule.activity).nextStartedActivity
        assertEquals(copied, sent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)?.getStringExtra(Intent.EXTRA_TEXT))
        rule.onNodeWithTag("wish-chat").assertDoesNotExist()
        copyElsewhere(copied)
        assertEquals("the wish itself is no answer to it", null, graph.wishes.wish.value?.answer)

        copyElsewhere("Sure, one moment.")
        waitFor { rule.onAllNodesWithText(text(R.string.wish_no_answer)).fetchSemanticsNodes().isNotEmpty() }
        assertEquals("a copy without code is no answer", null, graph.wishes.wish.value?.answer)
        copyElsewhere(answer)
        waitFor { "Tea" in page.load() }
        rule.onNodeWithTag("wish-keep").assertDoesNotExist()
        rule.onNodeWithText(text(R.string.wish_waiting_copied)).assertExists("the question comes with the answer in sight")
        draw()
        assertEquals("the library waits for the user", listOf("Lights"), cards())
        // The bar can still be tapped while it leaves.
        rule.mainClock.autoAdvance = false
        repeat(2) { tap("wish-keep") }
        rule.mainClock.autoAdvance = true
        waitFor { graph.wishes.wish.value == null }
        assertEquals(listOf("Lights", "Tea"), cards())
        rule.onNodeWithTag("wish-keep").assertDoesNotExist()
        assertTrue("the user goes on where they were", editing)
        rule.onNodeWithText(rule.activity.getString(R.string.action_undo)).performClick()
        waitFor { cards() == listOf("Lights") }
    }

    private fun started(): Intent? = shadowOf(rule.activity.application).nextStartedActivity

    @Test
    fun aWishGoesRightIntoThePickedAppAndTheWayBackToItsChatStaysOpen() {
        val chat = installAi(rule.activity)
        graph.ai.picked(chat)
        page.load()
        showScreen()
        editing = true
        wishFor("Show the tea")
        waitFor { graph.wishes.wish.value != null }
        val sent = checkNotNull(started())
        assertEquals("no detour by the share sheet", chat, sent.component)
        assertEquals(copied, sent.getStringExtra(Intent.EXTRA_TEXT))
        assertEquals("with a word on what to do there", text(R.string.wish_sent), ShadowToast.getTextOfLatestToast())
        tap("wish-chat")
        assertEquals(Intent.ACTION_MAIN, started()?.action)

        copyElsewhere(answer)
        waitFor { "Tea" in page.load() }
        draw()
        tap("wish-chat")
        assertEquals("the chat goes on from the preview", Intent.ACTION_MAIN, started()?.action)
        assertEquals(text(R.string.wish_go_on_there), ShadowToast.getTextOfLatestToast())
        say("problem", """"code":"script","detail":"x is not defined"""")
        tap("wish-chat")
        assertTrue(copied, "x is not defined" in copied)
        assertEquals("and gets what does not work", Intent.ACTION_MAIN, started()?.action)
        assertEquals(text(R.string.wish_trouble_copied), ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun whoPickedTheWrongAppSendsTheSameWishToAnotherOne() {
        graph.ai.picked(installAi(rule.activity))
        page.load()
        showScreen()
        editing = true
        wishFor("Show the tea")
        waitFor { graph.wishes.wish.value != null }
        checkNotNull(started())
        tap("wish-other")
        val sheet = checkNotNull(run { waitFor { shadowOf(rule.activity).peekNextStartedActivity() != null }; started() })
        assertEquals(Intent.ACTION_CHOOSER, sheet.action)
        assertEquals("Show the tea", graph.wishes.wish.value?.text)

        // Whoever leaves the share sheet without a pick keeps the chat they had.
        tap("wish-chat")
        assertEquals("some.ai", checkNotNull(started()).component?.packageName)
        tap("wish-cancel")
        assertTrue("editing goes on", editing)
    }

    @Test
    fun aPreviewDoesNotCountBeforeItsPageLoads() {
        page.load()
        showScreen()
        rule.waitForIdle()
        graph.wishes.make(Wish("Tea", Wish.About.NewCard(), answer = answer))
        // The WebView can get the page at once, but the main thread, which this test holds, has yet to load it.
        repeat(1_000) { if ("Tea" !in page.load()) Thread.sleep(5) }
        Thread.sleep(50)
        assertNull("the page that is still in sight would pass for it", dashboard.preview.value)
        rule.waitForIdle()
        waitFor { dashboard.preview.value != null }
    }

    @Test
    fun eachNewCopyTakesThePlaceOfThePreviewAndADroppedOneLeavesNothing() {
        page.load()
        showScreen()
        wished = Wish("Tea", Wish.About.NewCard())
        waitFor { graph.wishes.wish.value != null }
        copyElsewhere(answer)
        waitFor { "Tea" in page.load() }
        draw()
        copyElsewhere(answer.replace("Tea", "Coffee"))
        waitFor { page.load().let { "Coffee" in it && "Tea" !in it } }
        tap("wish-keep")
        assertEquals("nobody keeps what is not in sight yet", listOf("Lights"), cards())
        draw()
        tap("wish-drop")
        waitFor { "Coffee" !in page.load() }
        assertEquals(listOf("Lights"), cards())
        assertFalse("a wish from elsewhere leads to no editing", editing)
    }

    @Test
    fun aDroppedPreviewCanComeBackInPlaceOfTheEditModeThatItCameFrom() {
        page.load()
        showScreen()
        editing = true
        wishFor("Show the tea")
        waitFor { graph.wishes.wish.value != null }
        copyElsewhere(answer)
        waitFor { "Tea" in page.load() }
        draw()
        tap("wish-drop")
        waitFor { editing && "Tea" !in page.load() }
        rule.onNodeWithText(text(R.string.action_undo)).performClick()
        waitFor { !editing && "Tea" in page.load() }
        draw()
        rule.onNodeWithTag("wish-keep").assertExists()
    }

    @Test
    fun thePreviewTellsWhenItTakesThePlaceOfTheWholeDashboard() {
        fun shows(text: Int) = rule.onNodeWithText(text(text)).assertExists()
        page.load()
        showScreen()
        wished = Wish("Tea", Wish.About.Dashboard())
        waitFor { graph.wishes.wish.value != null }
        copyElsewhere(answer)
        waitFor { "Tea" in page.load() }
        draw()
        shows(R.string.wish_preview)
        copyElsewhere("<dashboard><page title=\"Tea\"><card>all</card></page></dashboard>")
        waitFor { "Lights" !in page.load() }
        draw()
        shows(R.string.wish_replaces)
    }

    @Test
    fun codeInTheFieldShowsAtOnceAndWhatFailsInItIsReadyForTheChat() {
        page.load()
        showScreen()
        wished = Wish(answer, Wish.About.NewCard())
        waitFor { "Tea" in page.load() }
        draw()
        rule.onNodeWithTag("wish-chat").assertDoesNotExist()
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
        waitFor { behind == Color.BLACK to Color.WHITE && "Tea" in page.load() }
        draw()
        tap("wish-drop")
        waitFor { behind == Color.BLACK to Color.BLACK }
        editing = true
        waitFor { behind == Color.BLACK to Color.WHITE }
    }

    /** As a tap on the card in the page does. */
    private fun choose(name: String) {
        val now = SystemClock.uptimeMillis()
        dashboard.host.webView!!.dispatchTouchEvent(MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 0f, 0f, 0))
        say("module", """"id":"${graph.library.library.value.cards().first { it.name == name }.id}","leads":["Bath"]""")
    }

    private fun addHeading(name: String) {
        tap("card-heading")
        rule.onNodeWithTag("block-name").performTextInput(name)
        tap("yes")
    }

    @Test
    fun aNewCardGoesToTheEndOrBelowTheCardThatItIsAddedFrom() {
        page.load()
        showScreen()
        editing = true
        tap("edit-add")
        addHeading("Upstairs")
        waitFor { cards() == listOf("Lights", "Upstairs") }
        say("hello")
        choose("Lights")
        tap("module-add")
        addHeading("Downstairs")
        waitFor { cards() == listOf("Lights", "Downstairs", "Upstairs") }
    }

    @Test
    fun aCardMovesPlaceByPlaceWhileItsSheetStaysOpen() {
        listOf("Tea", "Heating").forEach { graph.library.add(BlockKind.MODULE, it, "<p>$it</p>") }
        page.load()
        showScreen()
        editing = true
        say("hello")
        choose("Lights")
        val up = rule.onNodeWithContentDescription(text(R.string.block_move_up))
        val down = rule.onNodeWithContentDescription(text(R.string.block_move_down))
        up.assertIsNotEnabled()
        repeat(2) { down.performClick() }
        waitFor { cards() == listOf("Tea", "Heating", "Lights") }
        down.assertIsNotEnabled()
        up.assertIsEnabled()
        tap("module-hide")
        waitFor { cards() == listOf("Tea", "Heating") }
        rule.onNodeWithTag("module-hide").assertDoesNotExist()
    }

    @Test
    fun aWishFromACardIsForThatCardAlone() {
        page.load()
        showScreen()
        editing = true
        say("hello")
        choose("Lights")
        tap("with-ai")
        rule.onNodeWithTag("wish").performTextInput("Make it blue")
        tap("wish-send")
        waitFor { graph.wishes.wish.value != null }
        assertEquals(Wish.About.Card(graph.library.library.value.cards().single().id), graph.wishes.wish.value?.about)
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
