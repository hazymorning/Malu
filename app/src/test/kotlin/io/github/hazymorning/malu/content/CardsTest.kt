package io.github.hazymorning.malu.content

import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.content.Cards.bluetooth
import io.github.hazymorning.malu.content.Cards.isPurifier
import io.github.hazymorning.malu.ha.EntityState
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CardsTest {
    private fun entity(id: String, state: String, vararg attributes: Pair<String, Any>) =
        EntityState(id, state, JsonObject(attributes.associate { (key, value) -> key to json(value) }))

    private fun json(value: Any): JsonElement = when (value) {
        is String -> JsonPrimitive(value)
        is Number -> JsonPrimitive(value)
        is List<*> -> JsonArray(value.map { json(it!!) })
        else -> error("no JSON for $value")
    }

    private val texts = Cards.Texts { "Volume" }
    private val words = Cards.Texts { mapOf(R.string.example_show_more to "Mehr", R.string.example_show_less to "Weniger", R.string.example_range_to to "bis")[it] ?: "" }

    @Test
    fun theCardPickerMakesCardsOfTheSameStyle() {
        val lamp = entity("light.floor_lamp", "on", "friendly_name" to "Floor Lamp", "supported_color_modes" to listOf("brightness"))
        assertTrue(Cards.card(lamp, texts).contains("""<button class="tile lamp" data-entity="light.floor_lamp" data-action="light.toggle" data-drag="light">"""))
        val switch = entity("switch.coffee_machine", "off", "friendly_name" to "Coffee Machine")
        assertTrue(Cards.card(switch, texts).contains("""data-action="switch.toggle""""))
        val thermostat = entity("climate.living_room", "heat", "friendly_name" to "Thermostat")
        assertTrue(Cards.card(thermostat, texts).contains("""data-entity="climate.living_room" data-info>"""))
        val speaker = entity("media_player.kitchen", "paused", "friendly_name" to "Kitchen", "supported_features" to 152511)
        assertTrue(Cards.card(speaker, texts).contains("""data-drag="volume" role="slider" aria-label="Volume" data-info>"""))
        val scene = entity("scene.evening", "unknown", "friendly_name" to "Evening")
        assertTrue(Cards.card(scene, texts).startsWith("<div data-scenes>\n  <div class=\"grid three\">"))
        val weather = entity("weather.home", "cloudy", "friendly_name" to "Forecast Home")
        assertTrue(Cards.card(weather, texts).contains("""<button class="tile air" data-entity="weather.home" data-name="Forecast Home" data-info>"""))
        val camera = entity("camera.front_door", "idle", "friendly_name" to "Front Door")
        assertTrue(Cards.card(camera, texts).contains("""<img data-camera="camera.front_door" alt="">"""))
        assertEquals("""<div class="section-head"><h2>A &amp; B</h2></div>""", Cards.sectionTitle("A & B"))
        val inRoom = Cards.inViews(Cards.card(switch, texts), Cards.viewsOf("""<!-- part --><section data-view="kitchen lights" data-where="Kitchen">"""))
        assertEquals(listOf("kitchen", "lights"), Cards.viewsOf(inRoom))
    }

    @Test
    fun aHeadingThePersonTypesKeepsItsPlaceholder() {
        // The heading is the person's own text, as a module of theirs is: a placeholder in it shows the entity.
        assertEquals(
            """<div class="section-head"><h2>Outside {{ sensor.outside_temperature }}</h2></div>""",
            Cards.sectionTitle("Outside {{ sensor.outside_temperature }}"),
        )
        assertEquals("""<div class="section-head"><h2>&lt;b>Outside</h2></div>""", Cards.sectionTitle("<b>Outside"))
    }

    @Test
    fun aValueFromTheServerNeverLeavesItsAttribute() {
        val odd = entity("switch.a\" onclick=\"alert(1)", "off", "friendly_name" to "A' onclick='alert(2)")
        val tile = Cards.tile(odd, odd.friendlyName, where = "<b>\"Hall\" & 'Den'</b>")
        val start = Regex("""^<button((?:\s[\w-]+(?:="[^"]*"|='[^']*')?)*)>""").find(tile)!!.groupValues[1]
        assertEquals(
            listOf("class", "data-fav", "data-where", "data-entity", "data-action"),
            Regex("""\s([\w-]+)(?:="[^"]*"|='[^']*')?""").findAll(start).map { it.groupValues[1] }.toList(),
        )
        assertTrue(start, start.contains("""data-where='&lt;b>"Hall" &amp; &#39;Den&#39;&lt;/b>'"""))
        assertFalse(tile.contains("<b>"))
        assertEquals(" data-mark", Cards.attr("data-mark", null))
        assertEquals(" data-where=\"{\u200B{ lock.door }}\"", Cards.attr("data-where", "{{ lock.door }}"))
    }

    @Test
    fun theSlidersLeaveTheirLevelToThePage() {
        val lamp = entity("light.desk", "on", "supported_color_modes" to listOf("brightness"), "brightness" to 100)
        assertTrue(Cards.tile(lamp, "Desk").contains("""data-drag="light"><span class="fill"></span><svg"""))
        val switching = entity("light.porch", "on", "supported_color_modes" to listOf("onoff"))
        assertFalse(Cards.tile(switching, "Porch").contains("fill"))
        val speaker = entity("media_player.den", "on", "supported_features" to 4)
        assertTrue(Cards.volume(speaker, "Volume").contains("""<span class="fill" style="--max: 1"></span>"""))
        assertFalse(Cards.card(speaker, texts).contains("{{"))
    }

    @Test
    fun aThermostatStandsOutOnlyWhileItWorksIfItTells() {
        val telling = entity("climate.bath", "heat", "friendly_name" to "Bath", "hvac_action" to "idle")
        assertTrue(
            Cards.tile(telling, "Bath"),
            Cards.tile(telling, "Bath").startsWith(
                """<button class="tile heat" data-entity="climate.bath" data-info data-match='{"attribute":"hvac_action","value":["preheating","heating","cooling","drying","fan"]}'>""",
            ),
        )
        val silent = entity("climate.hall", "heat", "friendly_name" to "Hall")
        assertFalse("one that does not tell goes by its mode", Cards.tile(silent, "Hall").contains("data-match"))
    }

    @Test
    fun aToDoListWithOpenItemsIsMarked() {
        val list = entity("todo.shopping", "3", "friendly_name" to "Shopping")
        assertTrue(Cards.tile(list, "Shopping").startsWith("""<button class="tile life" data-entity="todo.shopping" data-info data-count="todo.shopping>0" data-mark>"""))
    }

    @Test
    fun aVacuumListsTheSensorsOfItsDeviceThatItsStatusReads() {
        val vacuum = entity("vacuum.robot", "docked", "friendly_name" to "Robot")
        val battery = entity("sensor.robot_battery", "80", "device_class" to "battery", "unit_of_measurement" to "%")
        val map = entity("image.robot_map", "2026-12-18T15:00:00+00:00")
        val tile = Cards.tile(vacuum, "Robot", info = listOf(battery, map))
        assertTrue(tile, tile.contains("""data-entity="vacuum.robot" data-info="sensor.robot_battery image.robot_map">"""))
        for (shown in listOf(tile, Cards.tile(vacuum, "Robot"))) {
            assertTrue(shown, shown.contains("""<span class="status"><span data-show="vacuum.robot vacuum"></span></span>"""))
        }
    }

    @Test
    fun aBluetoothSourceBecomesATileThatPlaysFromIt() {
        val speaker = entity("media_player.den", "playing", "source_list" to listOf("Wi-Fi", "Kid's Bluetooth"))
        assertEquals("Kid's Bluetooth", speaker.bluetooth())
        assertNull(entity("media_player.tv", "on", "source_list" to listOf("HDMI 1", "BT")).bluetooth())
        assertNull(entity("media_player.radio", "on").bluetooth())
        assertEquals(
            "<button class=\"tile media\" data-entity=\"media_player.den\" data-action=\"media_player.select_source\" " +
                "data-params='{\"source\":\"Kid&#39;s Bluetooth\"}' data-match='{\"attribute\":\"source\",\"value\":\"Kid&#39;s Bluetooth\"}'>" +
                "<svg class=\"icon\"><use href=\"#bluetooth\"/></svg><span class=\"text\"><span class=\"name\">Kid's Bluetooth</span>" +
                "<span class=\"status\">Den &amp; Co</span></span></button>",
            Cards.source(speaker, "Kid's Bluetooth", "Den & Co"),
        )
    }

    @Test
    fun eachSceneHasAToneOfTheStyle() {
        val evening = entity("scene.evening", "unknown")
        val tone = Cards.tone("scene.evening")
        assertTrue(tone in 1..6)
        assertEquals(
            "<div data-scenes>\n  <div class=\"grid three\">\n    <button class=\"scene\" data-entity=\"scene.evening\" data-action=\"scene.turn_on\">" +
                "<span class=\"dot\" data-tone=\"$tone\"></span><span class=\"label\">Evening</span></button>\n  </div>\n</div>",
            Cards.scenes(listOf(evening to "Evening"), texts),
        )
    }

    @Test
    fun whatDoesNotFitAtAGlanceWaitsInAFold() {
        val four = List(4) { "<i>$it</i>" }
        assertEquals("all fit", Cards.grid(four), Cards.folded(four, 4, texts))
        assertEquals(
            """
            <div class="grid">
              <i>0</i>
              <i>1</i>
              <i>2</i>
            </div>
            <details class="more">
              <summary data-press><span>Mehr</span><span>Weniger</span><svg class="icon"><use href="#down"/></svg></summary>
              <div class="grid">
                <i>3</i>
              </div>
            </details>
            """.trimIndent(),
            Cards.folded(four, 3, words),
        )
    }

    @Test
    fun theWeatherGoesByItsTemperatureAndARangeByItsLeastAndMost() {
        val weather = Cards.weather(entity("weather.home", "cloudy", "friendly_name" to "Forecast Home"))
        assertTrue(weather, weather.contains("""data-entity="weather.home" data-name="Forecast Home" data-info>"""))
        assertTrue(weather, weather.contains("""<span class="name"><span data-show="weather.home:temperature temp"></span></span><span class="status"><span data-show="weather.home state"></span>"""))
        val warmth = listOf("den", "hall").map { entity("sensor.$it", "20", "device_class" to "temperature", "unit_of_measurement" to "°C") }
        val range = Cards.range(warmth, words)
        assertTrue(range, range.startsWith("""<button class="tile heat" data-info="sensor.den sensor.hall">"""))
        assertTrue(range, range.contains("""<span data-show="sensor.den,sensor.hall temp low"></span> bis <span data-show="sensor.den,sensor.hall temp high"></span>"""))
    }

    @Test
    fun anAirPurifierIsKnownByItsNameItsIdOrItsIcon() {
        val purifiers = listOf(
            entity("fan.den_air_purifier", "on"), entity("switch.plug_4", "on", "friendly_name" to "Luftreiniger Bad"),
            entity("fan.levoit", "on", "icon" to "mdi:air-filter"),
        )
        assertTrue(purifiers.all { it.isPurifier() })
        assertFalse(entity("fan.den", "on", "friendly_name" to "Ceiling Fan", "icon" to "mdi:fan").isPurifier())
    }
}
