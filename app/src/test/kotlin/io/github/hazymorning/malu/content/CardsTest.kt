package io.github.hazymorning.malu.content

import io.github.hazymorning.malu.content.Cards.bluetooth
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
        assertTrue(Cards.card(scene, texts).startsWith("""<div class="scenes" data-scenes>"""))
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
        val row = Cards.scenes(listOf(evening to "Evening"))
        val tone = Cards.tone("scene.evening")
        assertTrue(tone in 1..6)
        assertEquals(
            "<div class=\"scenes\" data-scenes>\n  <button class=\"scene\" data-entity=\"scene.evening\" data-action=\"scene.turn_on\">" +
                "<span class=\"dot\" data-tone=\"$tone\"></span><span class=\"label\">Evening</span></button>\n</div>",
            row,
        )
    }
}
