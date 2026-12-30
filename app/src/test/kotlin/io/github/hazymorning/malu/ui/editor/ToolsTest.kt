package io.github.hazymorning.malu.ui.editor

import androidx.compose.ui.text.TextRange
import io.github.hazymorning.malu.data.BlockKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ToolsTest {
    /** Runs [tool] on code whose selection lies between two `|`, or whose caret stands at the only one, and marks the result the same way. */
    private fun run(marked: String, tool: (String, TextRange) -> Rewrite?): String? {
        val from = marked.indexOf('|')
        val to = marked.lastIndexOf('|')
        val code = marked.replace("|", "")
        val rewrite = tool(code, TextRange(from, if (to > from) to - 1 else from)) ?: return null
        val now = code.replaceRange(rewrite.from, rewrite.to, rewrite.with)
        val selected = rewrite.selected
        val head = now.substring(0, selected.min) + "|"
        return if (selected.collapsed) head + now.substring(selected.min) else head + now.substring(selected.min, selected.max) + "|" + now.substring(selected.max)
    }

    private fun move(marked: String, up: Boolean, kind: BlockKind = BlockKind.MODULE) = run(marked) { code, selected -> Tools.move(kind, code, selected, up) }

    private fun comment(marked: String, kind: BlockKind) = run(marked) { code, selected -> Tools.comment(kind, code, selected) }

    @Test
    fun aCopyComesBelowItsLinesOrRightBehindAPartOfOne() {
        assertEquals("a\n  b\n|  b|\nc", run("a\n  b|\nc", Tools::duplicate))
        assertEquals("a\n  <b>\n  </b>\n|  <b>\n  </b>|\nc", run("a\n  |<b>\n  </b>|\nc", Tools::duplicate))
        assertEquals("a b|b| c", run("a |b| c", Tools::duplicate))
    }

    @Test
    fun linesGoWithTheirBreakAndAPartGoesAlone() {
        assertEquals("a\n|c", run("a\n  b|\nc", Tools::delete))
        assertEquals("a|", run("a\n|b\nc|", Tools::delete))
        assertEquals("|", run("a|", Tools::delete))
        assertEquals("a | c", run("a |b| c", Tools::delete))
    }

    @Test
    fun whatMovesPassesAllOfItsNeighbor() {
        val before = "<div>\n  <a>\n    1\n  </a>\n  |<b>2</b>|\n</div>"
        val after = "<div>\n  |<b>2</b>|\n  <a>\n    1\n  </a>\n</div>"
        assertEquals(after, move(before, up = true))
        assertEquals(before, move(after, up = false))
        assertEquals("|<b>2</b>|\n<div>\n</div>", move("<div>\n|<b>2</b>|\n</div>", up = true))
        assertEquals("a { b: c; }\n|x { y: z; }|\n", move("|x { y: z; }|\na { b: c; }\n", up = false, BlockKind.STYLE))
        assertNull(move("|a|\nb", up = true))
        assertNull(move("a\nb|", up = false))
    }

    @Test
    fun linesMoveInAndOut() {
        assertEquals("a\n|  b\n\n    c|", run("a\n|b\n\n  c|", Tools::indent))
        assertEquals("|b\nc\nd|", run("|  b\n\tc\n d|", Tools::outdent))
        assertEquals("  b|c", run("b|c", Tools::indent))
    }

    @Test
    fun codeIsTakenOutOfUseAndPutBack() {
        assertEquals("|  // a\n  //   b|", comment("  |a\n    b|", BlockKind.SCRIPT))
        assertEquals("|  a\n    b|", comment("|  // a\n  //   b|", BlockKind.SCRIPT))
        assertEquals("  |/* a: b; */|", comment("  a: b;|", BlockKind.STYLE))
        assertEquals("  |a: b;|", comment("  /* a: b; */|", BlockKind.STYLE))
        assertEquals("|<!-- <p>\n</p> -->|", comment("|<p>\n</p>|", BlockKind.MODULE))
        assertEquals("<style>\n|/* a {} */|\n</style>", comment("<style>\na {}|\n</style>", BlockKind.MODULE))
        assertNull(comment("|<p><!-- x --></p>|", BlockKind.MODULE))
    }

    @Test
    fun allPlacesAreFoundAndReplacedInOneStep() {
        val code = "Tile tile tiletile"
        assertEquals(listOf(0, 5, 10, 14), placesOf("tile", code, exact = false))
        assertEquals(listOf(5, 10, 14), placesOf("tile", code, exact = true))
        assertEquals(emptyList<Int>(), placesOf("", code, exact = false))
        fun replaced(with: String, caret: Int) = replaceAll(code, listOf(5, 10, 14), 4, with, caret).let {
            val now = code.replaceRange(it.from, it.to, it.with)
            now.substring(0, it.selected.start) + "|" + now.substring(it.selected.end)
        }
        assertEquals("Ti|le card- card-card-", replaced("card-", caret = 2))
        assertEquals("Tile card- card-|card-", replaced("card-", caret = 14))
        assertEquals("Tile card- card-card-|", replaced("card-", caret = 18))
        assertEquals("Tile  |", replaced("", caret = 17))
    }
}
