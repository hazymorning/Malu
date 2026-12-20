package io.github.hazymorning.malu.web

import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.Library
import io.github.hazymorning.malu.ha.EntitySnapshot
import io.github.hazymorning.malu.ha.EntityState
import io.github.hazymorning.malu.ha.HaJson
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
        val path = "${PageBuilder.SCRIPT_PATH}${address("tick()")}.js"
        assertTrue("<script defer src=\"$path\" data-script=\"Clock\"></script>" in shown.text())
        assertEquals(clock, shown.scripts[path])
        assertEquals(16, address("tick()").length)
        assertFalse(path in page(clock.copy(content = "tock()")).scripts)
        assertFalse("?v=" in shown.text())
    }

    @Test
    fun aModulesNameIsWrittenAsItIs() {
        val name = "{{ input_text.door_code }} · Header"
        val html = page(lights.copy(name = name)).text()
        assertEquals(name, Regex("""data-module="([^"]*)"""").find(html)!!.groupValues[1])
    }

    @Test
    fun eachLoadCarriesItsNumberAndTheAppsFiles() {
        val html = page(lights).html(load = 7, opening = true, runtime = "/_malu/runtime.ab.js", base = "/_malu/base.cd.css")
        assertTrue("<meta name=\"malu-load\" content=\"7\" data-opening>" in html)
        assertTrue("<link rel=\"stylesheet\" href=\"/_malu/base.cd.css\">" in html)
        assertTrue("<script src=\"/_malu/runtime.ab.js\"></script>" in html)
        assertTrue(html.indexOf("id=\"malu-boot\"") < html.indexOf("/_malu/runtime.ab.js"))
        assertTrue("<meta name=\"malu-load\" content=\"8\">" in page(lights).html(load = 8, opening = false, runtime = "r", base = "b"))
    }

    @Test
    fun aPageBuiltWhileTheKeyboardIsUpKnowsIt() {
        assertTrue("<html lang=\"en\" class=\"keyboard\">" in page(lights, insets = Insets(keyboard = true)).text())
        assertTrue("<html lang=\"en\">" in page(lights).text())
    }

    @Test
    fun aPageIsTheSameWhileWhatItShowsIs() {
        val shown = page(lights, heating)
        val live = EntitySnapshot(entities = mapOf("light.hall" to EntityState("light.hall", "on")))
        assertTrue(page(lights, heating, snapshot = live, insets = Insets(top = 24)).sameAs(shown, arranged = null))
        assertEquals(shown.key, page(lights, heating, snapshot = live).key)
        assertFalse(page(lights, heating.copy(content = "<p>Warm</p>")).sameAs(shown, arranged = null))
        assertFalse(page(lights, heating, language = "de").sameAs(shown, arranged = null))
        assertNotEquals(shown.key, page(lights, heating, language = "de").key)
    }

    @Test
    fun aPageRearrangedByTheUserIsTheSameOnlyInTheOrderItWasMovedTo() {
        val shown = page(lights, heating)
        val moved = page(heating, lights)
        assertFalse(moved.sameAs(shown, arranged = null))
        assertTrue(moved.sameAs(shown, arranged = listOf("heating", "lights")))
        assertFalse(page(heating, lights.copy(name = "Lamps")).sameAs(shown, arranged = listOf("heating", "lights")))
        assertNotEquals(shown.key, moved.key)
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
}
