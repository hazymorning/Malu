package io.github.hazymorning.malu.web

import io.github.hazymorning.malu.content.MaluStyle
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.Library
import io.github.hazymorning.malu.ha.EntitySnapshot
import io.github.hazymorning.malu.ha.EntityState
import io.github.hazymorning.malu.ha.HaJson
import io.github.hazymorning.malu.util.sha256
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageIdsTest {
    private val lights = Block(id = "lights", kind = BlockKind.MODULE, name = "Lights", content = "<p>Lights</p>")
    private val heating = Block(id = "heating", kind = BlockKind.MODULE, name = "Heating", content = "<p>Heating</p>")

    private fun page(vararg blocks: Block, snapshot: EntitySnapshot = EntitySnapshot(), insets: Insets = Insets(), language: String = "en") =
        PageBuilder.dashboard(Library(blocks.toList()), snapshot, insets, language)

    @Test
    fun anIdStaysInItsAttribute() {
        val hostile = "x\"><script>alert(1)</script>&"
        val html = page(
            Block(id = hostile, kind = BlockKind.MODULE, name = "Card", content = "<p>Hello</p>"),
            Block(id = hostile, kind = BlockKind.SCRIPT, name = "Clock", content = "tick()"),
        ).text()
        assertFalse("<script>alert(1)" in html)
        assertTrue("id=\"module-x&quot;>&lt;script>alert(1)&lt;/script>&amp;\"" in html)
    }

    @Test
    fun aScriptIsServedUnderTheAddressOfItsContent() {
        val clock = Block(id = "clock", kind = BlockKind.SCRIPT, name = "Clock", content = "tick()")
        val shown = page(clock)
        val (path, file) = shown.scripts.entries.single()
        assertEquals("${PageBuilder.SCRIPT_PATH}${address(file.content)}.js", path)
        assertTrue("<script defer blocking=\"render\" src=\"$path\" data-script=\"Clock\"></script>" in shown.text())
        assertEquals("${COMPILE_WHOLE}tick()", file.content)
        assertEquals(16, address("tick()").length)
        assertFalse(path in page(clock.copy(content = "tock()")).scripts)
        assertFalse("?v=" in shown.text())
    }

    @Test
    fun malusScriptsThatFollowEachOtherAsTheAppGaveThemShareAFile() {
        fun script(name: String, content: String, given: Boolean = true) =
            Block(id = name, kind = BlockKind.SCRIPT, name = name, content = content, part = name.takeIf { given }, base = content.sha256().takeIf { given })
        val core = script("core", "one()\ntwo()\n")
        val touch = script("touch", "three()")
        val own = script("own", "mine()\nours()", given = false)
        val music = script("music", "four()")
        val changed = script("views", "five()").copy(content = "six()")
        val files = page(core, touch, own, music, changed).scripts.values.toList()
        assertEquals(listOf("core, touch", "own", "music", "views"), files.map { it.name })
        assertEquals("${COMPILE_WHOLE}one()\ntwo()\n\nthree()", files.first().content)
        val lines = files.first().content.lines()
        assertEquals(core to 2, files.first().locate(lines.indexOf("two()") + 1))
        assertEquals(touch to 1, files.first().locate(lines.indexOf("three()") + 1))
        assertEquals(own to 2, files[1].locate(3))
        assertEquals("a line that the page does not know stays unknown", own to 0, files[1].locate(0))
    }

    @Test
    fun aFunctionFromAnAnswerFindsWhatLiesOnAnyPage() {
        fun served(content: String) = page(Block(id = "own", kind = BlockKind.SCRIPT, name = "Own", content = content)).scripts.values.single().content
        assertEquals(
            "${COMPILE_WHOLE}ha.script((draw, ha) => {\nha.page().querySelector(\"#a\").append(document.createElement(\"p\"))\n});",
            served("ha.script((draw, ha) => {\ndocument.querySelector(\"#a\").append(document.createElement(\"p\"))\n});"),
        )
        assertEquals("one written by hand stays as it is", "${COMPILE_WHOLE}document.querySelector(\"#a\")", served("document.querySelector(\"#a\")"))
    }

    @Test
    fun aModulesNameIsWrittenAsItIs() {
        val name = "{{ input_text.door_code }} · Header"
        val html = page(lights.copy(name = name)).text()
        assertEquals(name, Regex("""data-module="([^"]*)"""").find(html)!!.groupValues[1])
    }

    @Test
    fun eachLoadCarriesItsNumberAndTheAppsFiles() {
        val style = Block(id = "style", kind = BlockKind.STYLE, name = "Own", content = "p {}")
        val script = Block(id = "script", kind = BlockKind.SCRIPT, name = "Own", content = "tick()")
        val html = page(lights, style, script).html(load = 7, opening = true, runtime = "/_malu/runtime.ab.js", base = "/_malu/base.cd.css")
        assertTrue("<meta name=\"malu-load\" content=\"7\" data-opening>" in html)
        // What the page fetches comes before the styles and the states, so that it loads while the page reads those.
        val order = listOf(
            "<script defer ", "<link rel=\"preload\" href=\"/_malu/runtime.ab.js\" as=\"script\">",
            "<link rel=\"stylesheet\" href=\"/_malu/base.cd.css\">", "<style id=\"malu-insets\">", "<style data-stylesheet=\"Own\">", "id=\"malu-boot\"",
            "<script src=\"/_malu/runtime.ab.js\"></script>",
        ).map(html::indexOf)
        assertFalse(-1 in order)
        assertEquals(order.sorted(), order)
        assertTrue("<meta name=\"malu-load\" content=\"8\">" in page(lights).html(load = 8, opening = false, runtime = "r", base = "b"))
        assertTrue("<meta name=\"malu-load\" content=\"1\" data-preview>" in PageBuilder.preview(Library(listOf(lights)), lights, EntitySnapshot(), "en").text())
    }

    @Test
    fun aStyleWrittenByHandSharesTheLayerOfMalusOwnAndOneFromAnAnswerLiesAbove() {
        fun style(name: String, content: String) = Block(id = name, kind = BlockKind.STYLE, name = name, content = content)
        val html = page(
            style("Basics", "/* ${MaluStyle.MARK} */ p {}</style>"),
            style("Own", "@import url(\"a;b.css\");\nb {}</style>"),
            style("Answer", "@layer own {\ni {}\n}"),
        ).text()
        assertTrue(html, "<style data-stylesheet=\"Basics\" data-malu>\n/* ${MaluStyle.MARK} */ @layer malu {\np {}<\\/style>\n}\n</style>" in html)
        assertTrue(html, "<style data-stylesheet=\"Own\">\n@import url(\"a;b.css\");\n@layer malu {\nb {}<\\/style>\n}\n</style>" in html)
        assertTrue(html, "<style data-stylesheet=\"Answer\">\n@layer own {\ni {}\n}\n</style>" in html)
    }

    @Test
    fun aPageBuiltWhileTheKeyboardIsUpKnowsIt() {
        assertTrue("<html lang=\"en\" class=\"keyboard\">" in page(lights, insets = Insets(keyboard = true)).text())
        assertTrue("<html lang=\"en\">" in page(lights).text())
    }

    @Test
    fun aPageKeepsItsKeyWhileWhatItShowsStays() {
        val shown = page(lights, heating)
        val live = EntitySnapshot(entities = mapOf("light.hall" to EntityState("light.hall", "on")))
        assertEquals(shown.key, page(lights, heating, snapshot = live, insets = Insets(top = 24)).key)
        assertNotEquals(shown.key, page(lights, heating, language = "de").key)
        assertNotEquals(shown.key, page(heating, lights).key)
    }

    private fun boot(page: Page): JsonObject =
        HaJson.parseToJsonElement(Regex("""id="malu-boot" type="application/json">(.*?)</script>""").find(page.text())!!.groupValues[1])
            .jsonObject

    @Test
    fun aCardsPreviewIsTheDashboardWithTheDraftInItsPlaceAndInFocus() {
        val icons = Block(id = "icons", kind = BlockKind.MODULE, name = "Icons", content = "<svg class=\"sprite\"></svg>")
        val hidden = heating.copy(enabled = false)
        val library = Library(listOf(icons, hidden, lights))
        val preview = boot(PageBuilder.preview(library, hidden.copy(content = "<p>Warm</p>"), EntitySnapshot(), "en"))
        assertEquals(
            listOf("<svg class=\"sprite\"></svg>", "<p>Warm</p>", "<p>Lights</p>"),
            preview["modules"]!!.jsonArray.map { it.jsonPrimitive.content },
        )
        assertEquals(1, preview["focus"]!!.jsonPrimitive.int)
        val style = Block(id = "style", kind = BlockKind.STYLE, name = "Own", content = "p {}")
        val styled = boot(PageBuilder.preview(Library(listOf(style, lights)), style.copy(content = "p { color: red }"), EntitySnapshot(), "en"))
        assertEquals(listOf("<p>Lights</p>"), styled["modules"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertFalse("focus" in styled)
        assertFalse("focus" in boot(page(lights, heating)))
    }

    @Test
    fun theDashboardWithAnAnswerIsAPreviewThatOpensWhereTheAnswerIs() {
        val hidden = heating.copy(id = "hidden", enabled = false)
        fun answered(shows: String?) =
            PageBuilder.dashboard(Library(listOf(hidden, lights, heating)), EntitySnapshot(), Insets(), "en", preview = true, shows = shows)
        assertTrue(answered(null).preview)
        assertTrue("<meta name=\"malu-load\" content=\"1\" data-preview>" in answered(null).text())
        assertEquals("counted without the hidden ones", 1, boot(answered("heating"))["shows"]!!.jsonPrimitive.int)
        assertFalse("shows" in boot(answered("hidden")))
        assertFalse("shows" in boot(answered(null)))
        assertFalse(page(lights, heating).preview)
    }
}
