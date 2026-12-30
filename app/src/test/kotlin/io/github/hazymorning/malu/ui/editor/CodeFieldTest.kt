package io.github.hazymorning.malu.ui.editor

import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.text.TextPaint
import android.text.style.CharacterStyle
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View.MeasureSpec.EXACTLY
import android.view.View.MeasureSpec.makeMeasureSpec
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextRange
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.ui.theme.settingsPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h911dp-420dpi", application = Application::class)
class CodeFieldTest {
    private val palette = settingsPalette(null, dark = false)
    private val canvas = Canvas(Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888))

    private fun field(code: String, selection: TextRange = TextRange.Zero): CodeField {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        return CodeField(activity, code, selection).also { activity.setContentView(it) }.draw()
    }

    private fun CodeField.draw(height: Int = HEIGHT) = apply {
        val window = rootView
        window.measure(makeMeasureSpec(WIDTH, EXACTLY), makeMeasureSpec(height, EXACTLY))
        window.layout(0, 0, WIDTH, height)
        window.viewTreeObserver.dispatchOnPreDraw()
        window.draw(canvas)
    }

    private fun CodeField.color(problems: List<Diagnostic> = emptyList()) = apply {
        show(Highlighted(code, Highlighter.spans(BlockKind.SCRIPT, code)), Checked(code, problems), found = null, palette)
    }.draw()

    private fun CodeField.type(keys: String) = keys.forEach { text.insert(selectionEnd, it.toString()) }

    private fun CodeField.colorAt(place: Int): Int {
        val paint = TextPaint().apply { color = palette.ink.toArgb() }
        text.getSpans(place, place + 1, CharacterStyle::class.java).forEach { it.updateDrawState(paint) }
        return paint.color
    }

    private fun CodeField.looks() = text.getSpans(0, text.length, CharacterStyle::class.java).size

    @Test
    fun colorsFollowTheSightAndStayFew() {
        val field = field("const lamp = ha.state('light.desk'); // here\n".repeat(4_000)).color()
        assertEquals(palette.codeString.toArgb(), field.colorAt(field.code.indexOf("'light")))
        assertEquals(palette.ink.toArgb(), field.colorAt(field.code.lastIndexOf("'light")))
        field.scrollTo(0, field.layout.height - HEIGHT)
        field.draw()
        assertEquals(palette.codeString.toArgb(), field.colorAt(field.code.lastIndexOf("'light")))
        assertTrue("${field.looks()} looks", field.looks() < 1_500)
    }

    @Test
    fun colorsAndProblemsStayOnTheirWordsWhileSomeoneTypes() {
        val code = "ha.state('light.desk');"
        val at = code.indexOf("light.desk")
        val field = field(code).color(listOf(Diagnostic(Severity.WARNING, Issue.UNKNOWN_ENTITY, "light.desk", TextRange(at, at + 10))))
        field.type("const x = ")
        field.draw()
        assertEquals(palette.warning.toArgb(), field.colorAt(field.code.indexOf("desk")))
        assertEquals(palette.codeString.toArgb(), field.colorAt(field.code.indexOf("'light")))
        assertEquals(palette.ink.toArgb(), field.colorAt(field.code.indexOf(";")))
    }

    @Test
    fun undoTakesBackANewLineWithItsIndentAndRedoMakesItAgain() {
        val field = field("")
        field.type("if (on) {")
        field.type("\n")
        assertEquals("if (on) {\n  ", field.code)
        assertEquals(TextRange(12), field.selected)
        field.type("go()")
        field.undo()
        assertEquals("if (on) {\n  ", field.code)
        field.undo()
        assertEquals("if (on) {", field.code)
        assertTrue(field.canRedo)
        field.redo()
        field.redo()
        assertEquals("if (on) {\n  go()", field.code)
        assertFalse(field.canRedo)
        repeat(3) { field.undo() }
        assertEquals("", field.code)
        assertFalse(field.canUndo)
    }

    /** Some keyboards commit letter by letter, others send the word at the caret again with each, or rewrite the one they stand in. */
    @Test
    fun theCaretStaysBehindWhatAKeyboardTypes() {
        val field = field("ab cd {\n}", TextRange(7))
        val keyboard = checkNotNull(field.onCreateInputConnection(EditorInfo()))
        fun shows(expected: String) = assertEquals(expected, field.code.substring(0, field.selected.start) + "|" + field.code.substring(field.selected.end))
        keyboard.commitText("\n", 1)
        shows("ab cd {\n  |\n}")
        for (word in listOf("l", "le", "let")) keyboard.setComposingText(word, 1)
        shows("ab cd {\n  let|\n}")
        keyboard.finishComposingText()
        keyboard.commitText(" ", 1)
        keyboard.deleteSurroundingText(1, 0)
        shows("ab cd {\n  let|\n}")
        field.setSelection(1)
        keyboard.setComposingRegion(0, 2)
        keyboard.setComposingText("axb", 1)
        keyboard.finishComposingText()
        shows("axb| cd {\n  let\n}")
        field.undo()
        shows("a|b cd {\n  let\n}")
    }

    @Test
    fun aSymbolTakesThePlaceOfTheSelectionWithTheCaretInsideIt() {
        val field = field("<p x>", TextRange(3, 4))
        field.type(Symbol("data-entity=\"", "\""))
        assertEquals("<p data-entity=\"\">", field.code)
        assertEquals(TextRange(16), field.selected)
        field.type(Symbol(";"))
        assertEquals("<p data-entity=\";\">", field.code)
        assertEquals(TextRange(17), field.selected)
        field.undo()
        field.undo()
        assertEquals("<p x>", field.code)
        assertFalse(field.canUndo)
    }

    @Test
    fun aSelectionFromALongerDraftStaysWithinTheCode() {
        assertEquals(TextRange(2, 3), field("abc", TextRange(2, 90)).let { TextRange(it.selectionStart, it.selectionEnd) })
    }

    @Test
    fun whatIsFoundInTheCodeLaysNoTextOutAgain() {
        val field = field("const lamp = ha.state('light.desk');\n".repeat(400)).color()
        val before = field.layout
        field.type("x")
        field.color(listOf(Diagnostic(Severity.WARNING, Issue.UNKNOWN_ENTITY, "x", TextRange(0, 1))))
        assertSame(before, field.layout)
    }

    @Test
    fun aLineTooLongForTheScreenGoesOnBelowItsWords() {
        val field = field("go();\n    const lamp = 1;\nstop();", TextRange(25))
        fun left(line: Int) = field.layout.getParagraphLeft(line)
        assertEquals(3, field.layout.lineCount)
        field.type(" // a remark that runs on over the end")
        assertEquals(4, field.layout.lineCount)
        val step = field.paint.measureText("0")
        assertEquals(listOf(0, 0, (6 * step).toInt(), 0), List(4, ::left))
        field.undo()
        assertEquals(3, field.layout.lineCount)
        assertEquals(listOf(0, 0, 0), List(3, ::left))
    }

    @Test
    fun aLongSelectionShowsWhereItStarts() {
        val field = field("const lamp = ha.state('light.desk');\n".repeat(400)).color()
        field.select(TextRange(37 * 100, 37 * 300))
        shadowOf(Looper.getMainLooper()).idle()
        field.draw()
        val top = field.layout.getLineTop(100) - field.scrollY
        assertTrue("$top", top in 0..HEIGHT / 2)
    }

    @Test
    fun colorsThatStayAreLeftAsTheyAre() {
        val field = field("const lamp = ha.state('light.desk');\n".repeat(20)).color()
        val before = field.text.getSpans(0, field.length(), CharacterStyle::class.java).toSet()
        assertTrue(before.isNotEmpty())
        field.text.insert(field.length(), "let")
        field.color()
        val now = field.text.getSpans(0, field.length(), CharacterStyle::class.java).toSet()
        assertEquals(before, now.intersect(before))
        assertEquals(before.size + 1, now.size)
    }

    /** A finger that goes from the first place to the last in steps of a frame; returns where the caret and the code are then. */
    private fun CodeField.drag(vararg way: Pair<Float, Float>, lift: Boolean = true): Pair<Int, Int> {
        val down = SystemClock.uptimeMillis()
        way.forEachIndexed { step, (x, y) ->
            val action = if (step == 0) MotionEvent.ACTION_DOWN else if (step == way.lastIndex && lift) MotionEvent.ACTION_UP else MotionEvent.ACTION_MOVE
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
            dispatchTouchEvent(event)
            event.recycle()
            ShadowSystemClock.advanceBy(Duration.ofMillis(FRAME))
        }
        return selectionStart to scrollY
    }

    private fun way(fromX: Float, fromY: Float, toX: Float, toY: Float) =
        Array(STEPS + 1) { step -> fromX + (toX - fromX) * step / STEPS to fromY + (toY - fromY) * step / STEPS }

    @Test
    fun aFingerThatDragsScrollsAndLeavesTheCaret() {
        val field = field("const lamp = ha.state('light.desk');\n".repeat(400), TextRange(40)).color()
        field.requestFocus()
        val (straight, there) = field.drag(*way(500f, 1200f, 500f, 700f))
        assertEquals(40, straight)
        assertTrue("$there", there in 350..500)
        val (askew, further) = field.drag(*way(200f, 1200f, 900f, 700f))
        assertEquals(40, askew)
        assertTrue("$further", further >= there + 350)
        assertEquals(40, field.drag(*way(200f, 600f, 900f, 620f)).first)
    }

    /** The app was busy as the finger came down, and gets all of its way at once. */
    @Test
    fun aFingerTheAppTakesLateScrollsAllTheSame() {
        val field = field("const lamp = ha.state('light.desk');\n".repeat(400), TextRange(40)).color()
        field.requestFocus()
        val down = SystemClock.uptimeMillis() - LONG
        fun send(action: Int, x: Float, y: Float) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
            field.dispatchTouchEvent(event)
            event.recycle()
            shadowOf(Looper.getMainLooper()).idle()
        }
        send(MotionEvent.ACTION_DOWN, 200f, 1200f)
        send(MotionEvent.ACTION_MOVE, 800f, 800f)
        assertEquals(400 - ViewConfiguration.get(field.context).scaledTouchSlop, field.scrollY)
        send(MotionEvent.ACTION_MOVE, 820f, 700f)
        assertEquals(500 - ViewConfiguration.get(field.context).scaledTouchSlop, field.scrollY)
        send(MotionEvent.ACTION_UP, 820f, 700f)
        assertEquals(TextRange(40), field.selected)
    }

    /** A finger that is down goes on over the next lines. */
    private fun CodeField.goOn() {
        val down = SystemClock.uptimeMillis()
        for (y in 310..700 step 30) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE, 300f, y.toFloat(), 0)
            dispatchTouchEvent(event)
            event.recycle()
        }
    }

    @Test
    fun aFingerThatStaysSelectsAndGoesOnSelecting() {
        val field = field("const lamp = ha.state('light.desk');\n".repeat(400)).color()
        field.requestFocus()
        field.drag(300f to 300f, 300f to 300f, lift = false)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(LONG))
        val word = field.selected
        assertFalse("$word", word.collapsed)
        field.goOn()
        assertTrue("${field.selected}", field.selected.max > word.max + 37)
        assertEquals(0, field.scrollY)
    }

    @Test
    fun aSecondTapSelectsAndGoesOnSelecting() {
        val field = field("const lamp = ha.state('light.desk');\n".repeat(400)).color()
        field.requestFocus()
        field.drag(300f to 300f, 300f to 300f)
        assertTrue(field.selected.collapsed)
        ShadowSystemClock.advanceBy(Duration.ofMillis(5 * FRAME))
        field.drag(300f to 300f, lift = false)
        val word = field.selected
        assertFalse("$word", word.collapsed)
        field.goOn()
        val more = field.selected
        assertTrue("$more", more.max > word.max + 37)
        assertEquals(0, field.scrollY)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(1))
        assertTrue(field.drag(*way(500f, 1200f, 500f, 700f)).second > 350)
        assertEquals("the next finger only scrolls", more, field.selected)
    }

    /** How far below the upper edge the line of the caret ends. */
    private fun CodeField.placeOfCaret() = paddingTop + layout.getLineBottom(layout.getLineForOffset(selectionEnd)) - scrollY

    /** The keyboard comes or goes. */
    private fun CodeField.resize(height: Int) {
        draw(height)
        shadowOf(Looper.getMainLooper()).idle()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(1))
        draw(height)
    }

    @Test
    fun theCodeStaysWhereSomeoneReadsAsTheKeyboardComesAndGoes() {
        val field = field("const lamp = ha.state('light.desk');\n".repeat(400), TextRange(40)).color()
        field.requestFocus()
        repeat(3) { field.drag(*way(500f, 1300f, 500f, 100f), lift = false) }
        field.draw()
        val there = field.scrollY
        assertTrue("$there", there > HEIGHT)
        for (height in listOf(HEIGHT / 2, HEIGHT)) {
            field.resize(height)
            assertEquals(there, field.scrollY)
        }
        // The preview takes the place of the code and gives it back.
        val place = field.parent as ViewGroup
        place.removeView(field)
        place.addView(field)
        field.resize(HEIGHT)
        assertEquals(there, field.scrollY)
        field.setSelection(41)
        field.resize(HEIGHT)
        assertTrue("a new caret is followed", field.placeOfCaret() in 0..HEIGHT)
    }

    @Test
    fun aCaretInSightStaysInSightAsTheKeyboardTakesItsRoom() {
        val code = "const lamp = ha.state('light.desk');\n".repeat(400)
        val field = field(code, TextRange(37 * 20)).color()
        field.requestFocus()
        assertTrue(field.placeOfCaret() in HEIGHT / 2..HEIGHT)
        field.resize(HEIGHT / 2)
        assertTrue("${field.placeOfCaret()}", field.placeOfCaret() in 0..HEIGHT / 2)
    }

    @Test
    fun aFingerThatStopsTheCodeDoesNotTapOnIt() {
        val field = field("const lamp = ha.state('light.desk');\n".repeat(4_000), TextRange(40)).color()
        field.requestFocus()
        field.drag(*way(500f, 1300f, 500f, 100f))
        field.draw()
        val (still, there) = field.drag(500f to 700f, 500f to 700f)
        assertEquals(40, still)
        ShadowSystemClock.advanceBy(Duration.ofMillis(5 * FRAME))
        val (after, further) = field.drag(*way(500f, 700f, 520f, 200f))
        assertEquals("one that goes on at once scrolls on", 40, after)
        assertTrue("$further", further > there + 350)
        field.draw()
        field.drag(500f to 700f, 500f to 700f)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(1))
        field.drag(500f to 700f, 500f to 700f)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("${field.selectionStart}", field.selectionStart > 40)
    }

    @Test
    fun aSearchFindsReplacesAndIsTakenBackInOneStep() {
        val field = field("a b a b a", TextRange(3))
        val exact = mutableStateOf(false)
        val search = Search(field, TextFieldState(), TextFieldState("xyz"), exact, mutableStateOf(false))
        search.open()
        assertNull(search.found)
        search.query.edit { append("A") }
        search.follow()
        assertEquals(TextRange(4, 5), field.selected)
        assertEquals(1, search.found?.current)
        search.next()
        assertEquals(2, search.found?.current)
        search.next()
        assertEquals(0, search.found?.current)
        search.previous()
        assertEquals(TextRange(8, 9), field.selected)
        search.replace()
        assertEquals("a b a b xyz", field.code)
        assertEquals(0, search.found?.current)
        assertEquals(2, search.replaceAll())
        assertEquals("xyz b xyz b xyz", field.code)
        assertEquals("the caret stays where it stood", TextRange(3), field.selected)
        field.undo()
        assertEquals("a b a b xyz", field.code)
        exact.value = true
        assertEquals(emptyList<Int>(), search.found?.places)
        assertEquals(0, search.replaceAll())
    }

    private companion object {
        const val FRAME = 16L
        const val LONG = 700L
        const val STEPS = 12
        const val WIDTH = 995
        const val HEIGHT = 1400
    }
}
