package io.github.hazymorning.malu.ui.editor

import androidx.compose.ui.text.TextRange
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.Catalog
import io.github.hazymorning.malu.data.CatalogAction
import io.github.hazymorning.malu.ha.EntityState
import org.junit.Assert.assertEquals
import org.junit.Test

class LintTest {
    private val catalog = Catalog(entities = listOf(EntityState("light.desk", "on")), actions = listOf(CatalogAction("light.toggle")))

    private fun check(module: String) = Lint.check(BlockKind.MODULE, module, catalog)

    @Test
    fun markupInACommentIsNotChecked() {
        val module = """
            <!-- <button data-action="light.toggle_old" data-entity="light.gone">{{ light.gone }}</button> -->
            <p>{{ light.desk }}</p>
        """.trimIndent()
        assertEquals(emptyList<Diagnostic>(), check(module))
    }

    @Test
    fun anUnclosedCommentTakesTheRestAndIsTheOneProblem() {
        val module = "<p>{{ light.desk }}</p>\n<!-- <button data-action=\"light.gone\">{{ light.gone }}</button>"
        val start = module.indexOf("<!--")
        assertEquals(listOf(Diagnostic(Severity.ERROR, Issue.COMMENT_OPEN, range = TextRange(start, start + 4))), check(module))
    }

    @Test
    fun theShortFormOfACardIsRight() {
        val module = """
            <card title="Desk" when="light.desk">
              <tile entity="light.desk" tap="none" info="light.desk" alert="light.desk!=off">Desk<small>{{ light.desk | since }}</small></tile>
              <button entity="light.desk" tap="light.toggle" data='{"brightness_pct": 40}' when="off">On</button>
              <p>{{ now | time }} {{ states('light.desk') | default('x') | round(1) }} {{ states.light.desk.state }}</p>
            </card>
        """.trimIndent()
        assertEquals(emptyList<Diagnostic>(), check(module))
    }

    @Test
    fun theShortFormIsCheckedLikeTheLongOne() {
        fun problems(module: String) = check(module).map { it.issue to module.substring(it.range!!.start, it.range.end) }
        assertEquals(
            listOf(Issue.UNKNOWN_ENTITY to "light.gone", Issue.UNKNOWN_ACTION to "light.togle"),
            problems("""<tile entity="light.gone" tap="light.togle">Desk</tile>"""),
        )
        assertEquals(listOf(Issue.UNKNOWN_ENTITY to "sensor.power"), problems("""<p when="light.desk=on sensor.power>60">x</p>"""))
        assertEquals(listOf(Issue.UNKNOWN_ENTITY to "{{ light.gone | since }}"), problems("<p>{{ light.gone | since }}</p>"))
        assertEquals(listOf(Issue.PLACEHOLDER_SHAPE to "{{ light | since }}"), problems("<p>{{ light | since }}</p>"))
        assertEquals(listOf(Issue.PARAMS_OBJECT to "[1]"), problems("""<button entity="light.desk" tap="light.toggle" data="[1]">x</button>"""))
    }

    @Test
    fun theTextOfAStyleOrScriptIsNoMarkup() {
        val module = "<style>p::after { content: \"<b>\"; }</style>\n<script>const open = \"<!--\";</script>\n<p data-entity=\"light.gone\"></p>"
        val at = module.indexOf("light.gone")
        assertEquals(listOf(Diagnostic(Severity.ERROR, Issue.UNKNOWN_ENTITY, "light.gone", TextRange(at, at + "light.gone".length))), check(module))
    }
}
