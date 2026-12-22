package io.github.hazymorning.malu.ui.editor

import org.junit.Assert.assertEquals
import org.junit.Test

class CodeInputTest {
    /** Types [typed] at the `|` in [code] and shows the result with `|` at the caret. */
    private fun type(code: String, typed: String): String {
        val at = code.indexOf('|')
        val text = code.removeRange(at, at + 1)
        return text.substring(0, at) + (CodeInput.typed(typed, text, at) ?: typed) + "|" + text.substring(at)
    }

    @Test
    fun aNewLineKeepsTheIndentOfTheLastOne() {
        assertEquals("  const a = 1;\n  |", type("  const a = 1;|", "\n"))
        assertEquals("<p>Hi</p>\n|", type("<p>Hi</p>|", "\n"))
        assertEquals("<br/>\n|", type("<br/>|", "\n"))
        assertEquals("    done\n    |}", type("    done|}", "\n"))
    }

    @Test
    fun aNewLineGoesAStepDeeperAfterAnOpeningBracketOrTag() {
        assertEquals("if (on) {\n  |", type("if (on) {|", "\n"))
        assertEquals("  call(\n    |)", type("  call(|)", "\n"))
        assertEquals("list = [ \n  |", type("list = [ |", "\n"))
        assertEquals("<div class=\"row\">\n  |", type("<div class=\"row\">|", "\n"))
    }

    @Test
    fun aNewLineAfterAVoidElementKeepsItsIndent() {
        assertEquals("  <img src=\"a.png\">\n  |", type("  <img src=\"a.png\">|", "\n"))
        assertEquals("<input type=\"checkbox\">\n|", type("<input type=\"checkbox\">|", "\n"))
        assertEquals("<p>Hi<br>\n|", type("<p>Hi<br>|", "\n"))
    }

    @Test
    fun tabTypesTwoSpaces() {
        assertEquals("  |", type("|", "\t"))
        assertEquals("a  |b", type("a|b", "\t"))
    }

    @Test
    fun pastedTextStaysAsItCame() {
        assertEquals("if (on) {\n}|", type("if (on) {|", "\n}"))
        assertEquals("\tx|", type("|", "\tx"))
    }
}
