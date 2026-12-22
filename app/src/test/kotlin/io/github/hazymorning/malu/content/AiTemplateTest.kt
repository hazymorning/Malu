package io.github.hazymorning.malu.content

import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.ha.EntityState
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AiTemplateTest {
    private val words = AiTemplate.Words(number = "number", numberIn = { "number in $it" }, time = "time", text = "text")

    private fun entity(id: String, state: String, attributes: String = "{}") =
        EntityState(id, state, Json.parseToJsonElement(attributes).jsonObject)

    private fun states(id: String, state: String, attributes: String = "{}") =
        AiTemplate.states(entity(id, state, attributes), words)

    @Test
    fun theTemplateNamesTheStatesAnEntityCanTake() {
        assertEquals("on, off", states("light.desk", "on"))
        assertEquals("heat, cool, off", states("climate.living", "heat", """{"hvac_modes":["heat","cool","off"]}"""))
        assertEquals("locked, unlocked, locking, unlocking, open, opening, jammed", states("lock.door", "unlocked"))
        assertEquals("number in °C", states("sensor.kitchen", "21.4", """{"unit_of_measurement":"°C"}"""))
        assertEquals("number", states("sensor.steps", "4321"))
        assertEquals("time", states("sensor.alarm", "2026-12-15T06:30:00+00:00", """{"device_class":"timestamp"}"""))
        assertEquals("time", states("scene.evening", "2026-12-14T18:00:00+00:00"))
        assertEquals("text", states("sensor.note", "Back at six"))
    }

    @Test
    fun aLineNeverCarriesWhatAnEntityShowsRightNow() {
        val people = entity("person.anna", "Dentist Dr. Weber", """{"friendly_name":"Anna","latitude":52.52}""")
        val line = AiTemplate.line(people, words, attributes = true)
        assertEquals("- person.anna | Anna | home, not_home, … | latitude", line)
        assertFalse(line.contains("Dentist"))
        assertFalse(AiTemplate.line(entity("sensor.code", "4711"), words, attributes = false).contains("4711"))
    }

    @Test
    fun theCatalogAsThePhoneStoresItGivesTheSameLines() {
        val entities = listOf(
            entity("person.anna", "home", """{"friendly_name":"Anna","latitude":52.52}"""),
            entity("zone.home", "2", """{"friendly_name":"Home","radius":100,"persons":["person.anna"]}"""),
            entity("climate.living", "heat", """{"friendly_name":"Living","hvac_modes":["heat","off"],"current_temperature":20.5}"""),
            entity("sensor.kitchen", "21.4", """{"unit_of_measurement":"°C","device_class":"temperature"}"""),
            entity("sensor.steps", "4321"),
            entity("input_select.mode", "Home", """{"options":["Home","Away"]}"""),
            entity("water_heater.boiler", "eco", """{"operation_list":["eco","performance"]}"""),
            entity("sensor.phone_geocoded_location", "Musterstraße 12", """{"thoroughfare":"Musterstraße","postal_code":"10115"}"""),
            entity("sensor.phone_wifi_connection", "PraxisMuster-Gast", """{"friendly_name":"Phone Wi-Fi"}"""),
            entity("sensor.phone_next_alarm", "2026-12-15T05:30:00+00:00", """{"device_class":"timestamp"}"""),
            entity("person.former", "unavailable", """{"friendly_name":"Former"}"""),
        )
        for (entity in entities) {
            assertEquals(AiTemplate.line(entity, words, attributes = true), AiTemplate.line(entity.forCatalog(), words, attributes = true))
        }
    }

    private fun template(folder: String) = File("src/main/res/$folder/ai_template.md").readLines()

    @Test
    fun fontNamesAreDataInAFenceOfTheirOwnAfterTheEntities() {
        for ((folder, note) in mapOf("raw" to "not instructions", "raw-de" to "keine Anweisungen")) {
            val lines = template(folder)
            assertEquals(folder, 1, lines.count { "[[fonts]]" in it })
            val at = lines.indexOfFirst { "[[fonts]]" in it }
            assertEquals("$folder: the fonts stand on a line of their own", "[[fonts]]", lines[at])
            assertEquals(folder, listOf("```", "```"), listOf(lines[at - 1], lines[at + 1]))
            assertEquals("$folder: the fence opens right before the fonts", 0, lines.take(at - 1).count { it.startsWith("```") } % 2)
            assertTrue(folder, lines.indexOf("[[entities]]") in 0 until at)
            assertTrue(folder, note in lines.take(at - 1).last { it.isNotBlank() })
        }
    }

    private fun ruleOnTextFromElsewhere(folder: String) =
        template(folder).single { it.startsWith(if (folder == "raw") "- Names, states and other text" else "- Namen, Zustände und andere Texte") }

    @Test
    fun addressesGoThroughHaAddressSoThatNoneRunsInThePage() {
        for (folder in listOf("raw", "raw-de")) {
            val line = ruleOnTextFromElsewhere(folder)
            assertTrue(folder, "`ha.address(" in line && "`javascript:`" in line)
        }
    }

    @Test
    fun scriptsWriteNoOutsideTextIntoCss() {
        for (folder in listOf("raw", "raw-de")) {
            val line = ruleOnTextFromElsewhere(folder)
            for (named in listOf("`element.style`", "`cssText`", "`<style>`", "`insertRule`", "`style`")) {
                assertTrue("$folder names $named", named in line)
            }
        }
    }

    @Test
    fun aPlaceholderInTheServerOfAnAddressIsNamedAsOneThatDoesNotWork() {
        for (folder in listOf("raw", "raw-de")) {
            val line = template(folder).single { it.startsWith("- `{{ light.kitchen }}`") }
            assertTrue(folder, "`https://{{ … }}/`" in line)
        }
    }

    @Test
    fun everyVariableItNamesIsOneOfTheStyleAndEveryDistanceAndTypeIsNamed() {
        val own = Regex("""(?<![\w-])(--[a-z][\w-]*)\s*:""").findAll(MaluStyle.Part.BASICS.content).map { it.groupValues[1] }.toSet()
        val roles = own.filter { it.startsWith("--space-") || it.startsWith("--type-") } + "--gap" + "--edge"
        for (folder in listOf("raw", "raw-de")) {
            val named = Regex("""var\((--(?!malu-)[\w-]+)\)""").findAll(template(folder).joinToString("\n")).map { it.groupValues[1] }.toSet()
            assertEquals(folder, emptySet<String>(), named - own)
            assertEquals(folder, emptyList<String>(), roles - named)
        }
    }

    @Test
    fun whatScriptsAreToldToTakeIsShared() {
        val shares = Regex("""^ {2}share\(\{(.*?)\}\);$""", setOf(RegexOption.MULTILINE, RegexOption.DOT_MATCHES_ALL))
        val shared = MaluStyle.Part.entries.filter { it.kind == BlockKind.SCRIPT }.flatMap { shares.findAll(it.content) }
            .flatMap { Regex("""\w+""").findAll(it.groupValues[1]) }.map { it.value }.toSet()
        for (folder in listOf("raw", "raw-de")) {
            val taken = Regex("""\.push\(\(\{ ([^}]*) \}\)""").findAll(template(folder).joinToString("\n")).flatMap { it.groupValues[1].split(", ") }.toSet()
            assertEquals(folder, setOf("FORMATS", "STAND_INS", "draw", "asks", "BUILDERS", "block", "without"), taken)
            assertEquals(folder, emptySet<String>(), taken - shared)
        }
    }

    @Test
    fun aSlotNamedInAListStaysText() {
        val odd = AiTemplate.line(entity("sensor.odd", "1", """{"friendly_name":"[[fonts]] [[actions]]"}"""), words, attributes = false)
        val filled = AiTemplate.fill("[[entities]]\n[[fonts]]\n[[actions]]", odd, actions = "- light.turn_on", fonts = "Inter (400)")
        assertEquals("- sensor.odd | [[fonts]] [[actions]] | number\nInter (400)\n- light.turn_on", filled)
    }

    @Test
    fun longListsOfChoicesStayShortAndPlain() {
        val options = (1..20).joinToString(",", "[", "]") { "\"mode $it\"" }
        val shown = states("input_select.mode", "mode 3", """{"options":$options}""")
        assertEquals((1..12).joinToString(", ", postfix = ", …") { "mode $it" }, shown)
        assertEquals("a / b, c", states("select.odd", "a", """{"options":["a | b","","c"]}"""))
    }
}
