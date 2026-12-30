package io.github.hazymorning.malu.ui.editor

import androidx.compose.ui.text.TextRange
import io.github.hazymorning.malu.data.BlockKind
import org.junit.Assert.assertEquals
import org.junit.Test

class StructureTest {
    /** What is selected step by step from the caret, which stands at the `|`. */
    private fun steps(kind: BlockKind, marked: String): List<String> {
        val code = marked.replace("|", "")
        val structure = Structure(code, kind)
        return generateSequence(TextRange(marked.indexOf('|'))) { before -> structure.around(before).takeIf { it != before } }
            .drop(1).map { code.substring(it.min, it.max) }.toList()
    }

    @Test
    fun aCardIsSelectedFromTheWordToTheElementAroundIt() {
        val card = """
            <section>
              <button class="tile" data-entity="light.de|sk">
                <b>Desk</b>
              </button>
              <p>On</p>
            </section>
        """.trimIndent()
        val button = card.substring(card.indexOf("<button"), card.indexOf("</button>") + 9)
        assertEquals(
            listOf(
                "desk",
                "light.desk",
                "data-entity=\"light.desk\"",
                "<button class=\"tile\" data-entity=\"light.desk\">",
                button,
                card.lines().drop(1).dropLast(1).joinToString("\n").trim(),
                card,
            ).map { it.replace("|", "") },
            steps(BlockKind.MODULE, card),
        )
    }

    @Test
    fun tagsWithoutAnEndAndStrayOnesHoldNothingUp() {
        assertEquals(
            listOf("b", "a <br> b", "<p>a <br> b</p>", "<div><img src=x><p>a <br> b</p></i></div>"),
            steps(BlockKind.MODULE, "<div><img src=x><p>a <br> b|</p></i></div>").filter { it != "<img src=x><p>a <br> b</p></i>" },
        )
    }

    @Test
    fun aStyleIsSelectedFromTheValueToTheRuleWithItsSelector() {
        val style = "/* one */\na,\nb {\n  color: r|ed;\n  top: 0;\n}\n\nc { left: 1px; }"
        assertEquals(
            listOf("red", "color: red;", "color: red;\n  top: 0;", "{\n  color: red;\n  top: 0;\n}", "a,\nb {\n  color: red;\n  top: 0;\n}", style.replace("|", "")),
            steps(BlockKind.STYLE, style),
        )
    }

    @Test
    fun aScriptIsSelectedFromTheWordToTheFunctionAroundIt() {
        val script = "const a = 1;\nfunction go() {\n  if (a) {\n    call(\"o|n\");\n  } else {\n    stop();\n  }\n}\ngo();"
        val steps = steps(BlockKind.SCRIPT, script)
        assertEquals(listOf("on", "\"on\"", "(\"on\")", "call(\"on\");"), steps.take(4))
        assertEquals(true, "function go() {\n  if (a) {\n    call(\"on\");\n  } else {\n    stop();\n  }\n}" in steps)
        assertEquals(script.replace("|", ""), steps.last())
    }

    @Test
    fun aModuleKnowsTheLanguageOfWhatItHolds() {
        val code = "<style>a { b: c; }</style><script>go();</script><p>x</p>"
        val structure = Structure(code, BlockKind.MODULE)
        assertEquals(BlockKind.STYLE, structure.kindAt(code.indexOf("b:")))
        assertEquals(BlockKind.SCRIPT, structure.kindAt(code.indexOf("go")))
        assertEquals(BlockKind.MODULE, structure.kindAt(code.indexOf("x<")))
    }

    @Test
    fun everyElementOfACardNamesItsPlace() {
        assertEquals(
            "<p data-at=\"0\" class=\"a > b\">{{ light.desk }}</p><!-- <i> --><br data-at=\"49\"><style data-at=\"53\">a<b{}</style>",
            Structure.placed("<p class=\"a > b\">{{ light.desk }}</p><!-- <i> --><br><style>a<b{}</style>"),
        )
    }
}
