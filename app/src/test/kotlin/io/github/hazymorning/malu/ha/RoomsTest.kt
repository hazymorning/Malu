package io.github.hazymorning.malu.ha

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomsTest {
    private val areas = buildJsonArray {
        add(buildJsonObject { put("area_id", "kitchen"); put("name", "Kitchen"); put("picture", "/api/image/serve/k/original") })
        add(buildJsonObject { put("area_id", "living_room"); put("name", "Living Room"); put("temperature_entity_id", "sensor.sofa") })
        add(buildJsonObject { put("area_id", "attic"); put("name", "Attic") })
    }
    private val devices = buildJsonArray {
        add(buildJsonObject { put("id", "lamp"); put("area_id", "living_room") })
        add(buildJsonObject { put("id", "hub"); put("area_id", null as String?) })
        add(buildJsonObject { put("id", "gone"); put("area_id", "cellar") })
    }

    private fun entities(vararg entries: JsonObject) = buildJsonObject {
        put("entity_categories", buildJsonObject { put("0", "config"); put("1", "diagnostic") })
        put("entities", buildJsonArray { entries.forEach { add(it) } })
    }

    @Test
    fun anEntityIsInItsOwnAreaElseInItsDevicesArea() {
        val rooms = Rooms.of(
            areas,
            devices,
            entities(
                entry("light.floor", device = "lamp"),
                entry("light.pendant", area = "kitchen", device = "lamp"),
                entry("switch.hub", device = "hub"),
                entry("sensor.loose"),
            ),
        )
        assertEquals("living_room", rooms.areaOf["light.floor"])
        assertEquals("kitchen", rooms.areaOf["light.pendant"])
        assertEquals(null, rooms.areaOf["switch.hub"])
        assertEquals(null, rooms.areaOf["sensor.loose"])
        assertTrue(rooms.leftOut.isEmpty())
    }

    @Test
    fun hiddenEntitiesAndThoseForConfigurationOrDiagnosticsAreLeftOutButKeepTheirArea() {
        val rooms = Rooms.of(
            areas,
            devices,
            entities(
                entry("light.helper", area = "kitchen", hidden = true),
                entry("switch.child_lock", device = "lamp", category = 0),
                entry("sensor.signal", device = "lamp", category = 1),
                entry("light.floor", device = "lamp"),
            ),
        )
        assertEquals(setOf("light.helper", "switch.child_lock", "sensor.signal"), rooms.leftOut)
        assertEquals(
            mapOf("light.helper" to "kitchen", "switch.child_lock" to "living_room", "sensor.signal" to "living_room", "light.floor" to "living_room"),
            rooms.areaOf,
        )
    }

    @Test
    fun theAreasKeepHomeAssistantsOrderAndWhatTheyName() {
        val rooms = Rooms.of(areas, devices, entities())
        assertEquals(listOf("kitchen", "living_room", "attic"), rooms.areas.map { it.id })
        assertEquals(listOf("Kitchen", "Living Room", "Attic"), rooms.areas.map { it.name })
        assertEquals("sensor.sofa", rooms.areas[1].temperature)
    }

    @Test
    fun anAreaTheRegistryDoesNotKnowCountsAsNone() {
        val rooms = Rooms.of(
            areas,
            devices,
            entities(entry("light.cellar", device = "gone"), entry("light.shed", area = "shed"), entry("light.porch", area = "shed", device = "lamp")),
        )
        assertEquals(mapOf("light.porch" to "living_room"), rooms.areaOf)
    }

    @Test
    fun everyEntityKeepsItsDeviceAlsoWhenItIsLeftOut() {
        val rooms = Rooms.of(
            areas,
            devices,
            entities(
                entry("vacuum.robot", device = "hub"),
                entry("sensor.robot_battery", device = "hub", category = 1),
                entry("image.robot_map", device = "hub", hidden = true),
                entry("sensor.loose"),
            ),
        )
        assertEquals(mapOf("vacuum.robot" to "hub", "sensor.robot_battery" to "hub", "image.robot_map" to "hub"), rooms.deviceOf)
    }

    @Test
    fun aSpeakersMusicAssistantPlayerIsItsTwinWhereTheDeviceHasOneOfEach() {
        val rooms = Rooms.of(
            areas,
            devices,
            entities(
                entry("media_player.kitchen", device = "kitchen_speaker", platform = "linkplay"),
                entry("media_player.kitchen_2", device = "kitchen_speaker", platform = "music_assistant"),
                entry("switch.kitchen_speaker_light", device = "kitchen_speaker", platform = "linkplay"),
                entry("media_player.tv", device = "tv", platform = "webostv"),
                entry("media_player.tv_cast", device = "tv", platform = "cast"),
                entry("media_player.tv_2", device = "tv", platform = "music_assistant"),
                entry("media_player.porch_2", platform = "music_assistant"),
                entry("media_player.den", device = "den", platform = "sonos"),
            ),
        )
        assertEquals(mapOf("media_player.kitchen" to "media_player.kitchen_2"), rooms.twins)
    }

    @Test
    fun answersThatAreMissingOrBrokenMakeNoRooms() {
        assertEquals(Rooms.NONE, Rooms.of(null, null, null))
        assertEquals(Rooms.NONE, Rooms.of(JsonPrimitive("no"), buildJsonObject { }, buildJsonArray { }))
    }
}
