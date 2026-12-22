package io.github.hazymorning.malu.ui.editor

import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.text.TextPaint
import android.text.style.CharacterStyle
import android.view.View.MeasureSpec.EXACTLY
import android.view.View.MeasureSpec.makeMeasureSpec
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextRange
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.ui.theme.settingsPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The code field in a window as wide as a phone, laid out and drawn by Android itself. */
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

    private fun CodeField.draw() = apply {
        val window = rootView
        window.measure(makeMeasureSpec(WIDTH, EXACTLY), makeMeasureSpec(HEIGHT, EXACTLY))
        window.layout(0, 0, WIDTH, HEIGHT)
        window.draw(canvas)
    }

    private fun CodeField.color(problems: List<Diagnostic> = emptyList()) = apply {
        show(Highlighted(code, Highlighter.spans(BlockKind.SCRIPT, code)), Checked(code, problems), palette)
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

    private companion object {
        const val WIDTH = 995
        const val HEIGHT = 1400
    }
}
