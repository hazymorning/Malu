package io.github.hazymorning.malu.ui.editor

import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.DashboardLook
import io.github.hazymorning.malu.ui.theme.Dark
import io.github.hazymorning.malu.ui.theme.Light
import io.github.hazymorning.malu.ui.theme.Palette
import io.github.hazymorning.malu.ui.theme.settingsPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HighlighterTest {
    private val module = """<p class="temp">Living room {{ sensor.living_room_temperature }} °C</p><img src="{{ camera.door.entity_picture }}"><!-- door -->"""
    private val script = "const lamp = ha.state('light.desk'); if (lamp) ha.call('light.toggle', { brightness: 80 });"

    private val palettes = listOf(
        settingsPalette(null, dark = false) to Light,
        settingsPalette(null, dark = true) to Dark,
        settingsPalette(
            DashboardLook(page = 0xFFFFFBF2.toInt(), surface = 0xFFF1E9DA.toInt(), raised = 0xFFFFFFFF.toInt(), ink = 0xFF2A2520.toInt(), inkMuted = 0xFF6B6259.toInt(), radius = 16f, dark = false),
            dark = false,
        ) to Light,
        settingsPalette(
            DashboardLook(page = 0xFF101418.toInt(), surface = 0xFF1B2128.toInt(), raised = 0xFF242B33.toInt(), ink = 0xFFE8EDF2.toInt(), inkMuted = 0xFFA0A8B0.toInt(), radius = 16f, dark = true),
            dark = true,
        ) to Dark,
    )
    private val palette = palettes.first().first

    private fun annotate(
        kind: BlockKind,
        code: String,
        palette: Palette = this.palette,
        problems: List<Diagnostic> = emptyList(),
        sight: IntRange = code.indices,
    ): AnnotatedString = buildAnnotatedString {
        append(code)
        addStyle(SpanStyle(color = palette.ink), 0, code.length)
        Highlighter.tokens(code, Highlighter.spans(kind, code), palette, sight) { style, start, end -> addStyle(style, start, end) }
        Highlighter.problems(code, problems, palette, sight) { style, start, end -> addStyle(style, start, end) }
    }

    private fun AnnotatedString.styleAt(index: Int): SpanStyle =
        spanStyles.filter { index >= it.start && index < it.end }.fold(SpanStyle()) { style, range -> style.merge(range.item) }

    private fun AnnotatedString.underline() = spanStyles.single { it.item.textDecoration == TextDecoration.Underline }

    private fun String.at(part: String, from: Int = 0): Int = indexOf(part, from).also { assertTrue("$part is missing", it >= 0) }

    @Test
    fun tagsAndKeywordsAreHeavierThanTheText() {
        for ((palette, _) in palettes) {
            val html = annotate(BlockKind.MODULE, module, palette)
            val js = annotate(BlockKind.SCRIPT, script, palette)
            val tags = listOf(html.styleAt(module.at("<p")), html.styleAt(module.at("</p") + 2), js.styleAt(script.at("const")), js.styleAt(script.at("if")))
            for (tag in tags) {
                assertEquals(palette.ink, tag.color)
                assertEquals(FontWeight.SemiBold, tag.fontWeight)
            }
            val plain = listOf(html.styleAt(module.at("Living")), html.styleAt(module.at("=")), js.styleAt(script.at("lamp")), js.styleAt(script.at("(")), js.styleAt(script.at(".")))
            for (mark in plain) {
                assertEquals(palette.ink, mark.color)
                assertNull(mark.fontWeight)
                for (tag in tags) assertNotEquals(tag, mark)
            }
        }
    }

    @Test
    fun punctuationStaysPlainAndOnlyTagsAndKeywordsAreHeavier() {
        val style = ".module { color: #333; margin: 0 auto; } /* note */"
        for ((kind, code) in listOf(BlockKind.SCRIPT to script, BlockKind.STYLE to style)) {
            for (span in Highlighter.spans(kind, code)) {
                val part = code.substring(span.start, span.end)
                assertTrue("$part has a span of its own", part.any { it.isLetterOrDigit() })
            }
        }
        for ((kind, code) in listOf(BlockKind.MODULE to module, BlockKind.SCRIPT to script, BlockKind.STYLE to style)) {
            for (range in annotate(kind, code).spanStyles) {
                assertNull(range.item.fontStyle)
                assertTrue(range.item.fontWeight == null || range.item.fontWeight == FontWeight.SemiBold)
            }
        }
    }

    @Test
    fun aLongDraftIsColoredToItsEndAndKeepsItsProblems() {
        val line = "const lamp = ha.state('light.desk'); // {{ sensor.temp }}\n"
        val long = line.repeat(2_000)
        val at = long.lastIndexOf("light.desk")
        val problem = Diagnostic(Severity.ERROR, Issue.UNKNOWN_ENTITY, "light.desk", range = TextRange(at, at + "light.desk".length))
        val styled = annotate(BlockKind.SCRIPT, long, problems = listOf(problem))
        assertEquals(palette.codeString, styled.styleAt(at - 1).color)
        assertEquals(palette.codeComment, styled.styleAt(long.lastIndexOf("{{")).color)
        val underline = styled.underline()
        assertEquals(at, underline.start)
        assertEquals(at + "light.desk".length, underline.end)
        assertEquals(palette.danger, underline.item.color)
    }

    @Test
    fun onlyWhatReachesIntoSightIsColored() {
        val long = script.repeat(1_000)
        val sight = 500 * script.length..501 * script.length
        val styles = annotate(BlockKind.SCRIPT, long, sight = sight).spanStyles.drop(1)
        assertTrue(styles.isNotEmpty())
        assertTrue(styles.all { it.end > sight.first && it.start <= sight.last })
        assertTrue(styles.size <= 2 * Highlighter.spans(BlockKind.SCRIPT, script).size)
    }

    private fun placeholderBackgrounds(kind: BlockKind, code: String, palette: Palette = this.palette): List<IntRange> =
        annotate(kind, code, palette).spanStyles.filter { it.item.background.isSpecified }.map { it.start until it.end }

    @Test
    fun placeholdersLieOnASoftToneInTheColorOfTheText() {
        val inModule = listOf("{{ sensor.living_room_temperature }}", "{{ camera.door.entity_picture }}").map { module.at(it) until module.at(it) + it.length }
        val inScript = listOf(script.at("ha."), script.at("ha.", script.at("if"))).map { it until it + 2 }
        for ((palette, _) in palettes) {
            for ((kind, code, placeholders) in listOf(Triple(BlockKind.MODULE, module, inModule), Triple(BlockKind.SCRIPT, script, inScript))) {
                assertEquals(placeholders, placeholderBackgrounds(kind, code, palette))
                val styled = annotate(kind, code, palette)
                for (index in placeholders.flatten()) assertEquals(palette.ink, styled.styleAt(index).color)
            }
            assertEquals(palette.codeString, annotate(BlockKind.MODULE, module, palette).styleAt(module.at("\"{{ camera")).color)
        }
        assertEquals(emptyList<IntRange>(), placeholderBackgrounds(BlockKind.STYLE, ".module { color: #333; }"))
    }

    @Test
    fun aPlaceholderStillBeingTypedLiesOnNoTone() {
        for (code in listOf("<p>{{ light.desk</p>\n<p>Rest</p>", "<p>{{ light.desk</p>\n<p>{{ sensor.temp }}</p>", "<p title=\"{{ light.desk\">Desk</p>")) {
            assertTrue(Highlighter.spans(BlockKind.MODULE, code).any { it.token == Token.PLACEHOLDER })
            assertEquals(emptyList<IntRange>(), placeholderBackgrounds(BlockKind.MODULE, code))
        }
        val whole = "<p>{{ light.desk }}</p>\n<p>{{\n  sensor.temp\n}}</p>"
        assertEquals(2, placeholderBackgrounds(BlockKind.MODULE, whole).size)
    }

    @Test
    fun stringsNumbersAttributesAndCommentsKeepTheirColors() {
        for ((palette, own) in palettes) {
            val html = annotate(BlockKind.MODULE, module, palette)
            val js = annotate(BlockKind.SCRIPT, script, palette)
            assertEquals(own.codeString, html.styleAt(module.at("\"temp\"")).color)
            assertEquals(own.codeAttribute, html.styleAt(module.at("class")).color)
            val comment = html.styleAt(module.at("door -->"))
            assertEquals(own.codeComment, comment.color)
            assertNull(comment.fontStyle)
            assertEquals(own.codeNumber, js.styleAt(script.at("80")).color)
            assertEquals(own.codeString, js.styleAt(script.at("'light.desk'")).color)
        }
    }

    @Test
    fun theTextOfAStyleOrScriptIsCodeUpToItsEndTag() {
        val after = "\n<p class=\"a\">x</p>"
        val markup = Highlighter.spans(BlockKind.MODULE, after)
        val elements = listOf(
            "<script>\nif (i<rows.length) rows[i].title = rows[i].title.replace(/'/g, '');\n</script>",
            "<style>\na::after { content: \"<b\"; }\n</style>",
        )
        for (element in elements) {
            val spans = Highlighter.spans(BlockKind.MODULE, element + after)
            val endTag = element.lastIndexOf("</")
            assertTrue(spans.none { it.start < endTag && it.end > endTag })
            assertTrue(spans.any { it.start == endTag && it.token == Token.TAG })
            assertEquals(markup.map { it.copy(start = it.start + element.length, end = it.end + element.length) }, spans.filter { it.start >= element.length })
        }
    }

    @Test
    fun atRulesHoldRulesOnlyWhereTheyStandAmongRules() {
        val style = """
            a:hover { color: red; }
            @media (min-width: 600px) { .card:hover { margin: 0; } }
            @font-face { font-family: Cabin; }
            @property --tone { syntax: '<color>'; inherits: false; }
            @keyframes spin { from { rotate: 0turn; } }
            .card { @media (width > 600px) { margin: 0; } }
        """.trimIndent()
        val tokens = Highlighter.spans(BlockKind.STYLE, style).map { style.substring(it.start, it.end) to it.token }
        assertEquals(
            listOf(
                "a" to Token.TAG, "hover" to Token.TAG, "color" to Token.ATTRIBUTE,
                "@media" to Token.KEYWORD, "600px" to Token.NUMBER, "card" to Token.TAG, "hover" to Token.TAG, "margin" to Token.ATTRIBUTE, "0" to Token.NUMBER,
                "@font-face" to Token.KEYWORD, "font-family" to Token.ATTRIBUTE,
                "@property" to Token.KEYWORD, "syntax" to Token.ATTRIBUTE, "'<color>'" to Token.STRING, "inherits" to Token.ATTRIBUTE,
                "@keyframes" to Token.KEYWORD, "from" to Token.TAG, "rotate" to Token.ATTRIBUTE, "0turn" to Token.NUMBER,
                "card" to Token.TAG, "@media" to Token.KEYWORD, "600px" to Token.NUMBER, "margin" to Token.ATTRIBUTE, "0" to Token.NUMBER,
            ),
            tokens,
        )
    }

    @Test
    fun aProblemWithoutLengthUnderlinesTheCharacterAfterIt() {
        val code = "<button data-action=\"\">Go</button>"
        val problem = Lint.check(BlockKind.MODULE, code, null).single { it.issue == Issue.ACTION_SHAPE }
        val at = code.at("\"\"") + 1
        assertEquals(TextRange(at), problem.range)
        val underline = annotate(BlockKind.MODULE, code, problems = listOf(problem)).underline()
        assertEquals(at, underline.start)
        assertEquals(at + 1, underline.end)
    }
}
