package io.github.hazymorning.malu.ha

import io.github.hazymorning.malu.data.Catalog
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class StoredStateTest {
    private val anna = entity("person.anna", "home", "friendly_name" to "Anna", "latitude" to 52.52, "longitude" to 13.4, "gps_accuracy" to 12)
    private val android = entity(
        "sensor.pixel_geocoded_location", "Musterstraße 12, 10115 Berlin, Germany",
        """{"friendly_name":"Pixel Geocoded Location","administrative_area":"Berlin","country":"Germany","iso_country_code":"DE",
        "locality":"Berlin","location":[52.52,13.4],"name":"Praxis Dr. Muster","phone":"+49 30 1234567","premises":null,
        "postal_code":"10115","sub_administrative_area":null,"sub_locality":"Mitte","sub_thoroughfare":"12",
        "thoroughfare":"Musterstraße","url":"https://praxis-muster.example"}""",
    )
    private val iphone = entity(
        "sensor.iphone_geocoded_location", "Musterstraße 12\n10115 Berlin\nGermany",
        """{"friendly_name":"iPhone Geocoded Location","Location":[52.52,13.4],"Name":"Café Kranz","Thoroughfare":"Musterstraße",
        "Postal Code":"10115","Locality":"Berlin","ISO Country Code":"DE","Time Zone":"Europe/Berlin","Zones":["Praxis"],
        "Areas Of Interest":["Tiergarten"]}""",
    )
    private val camera = entity(
        "camera.front_door", "idle", "friendly_name" to "Front Door", "access_token" to "secret",
        "entity_picture" to "/api/camera_proxy/camera.front_door?token=secret", "brand" to "Acme",
    )
    private val thermometer = entity(
        "sensor.kitchen_temperature", "21.4",
        "friendly_name" to "Kitchen", "device_class" to "temperature", "unit_of_measurement" to "°C", "state_class" to "measurement",
    )

    private fun text(entity: EntityState, name: String) = (entity.attributes[name] as? JsonPrimitive)?.takeIf { it.isString }?.content

    @Test
    fun wherePeopleAreIsNeverStored() {
        val stored = anna.forStorage()
        assertEquals(listOf("friendly_name", "latitude", "longitude", "gps_accuracy"), stored.attributes.keys.toList())
        assertEquals(JsonNull, stored.attributes["latitude"])
        assertEquals(JsonNull, stored.attributes["gps_accuracy"])
        assertEquals("Anna", stored.friendlyName)
        assertEquals("home", stored.state)
    }

    @Test
    fun anEntityWithoutAPlaceStaysAsItIs() {
        val lamp = entity("light.desk", "on", "friendly_name" to "Desk", "brightness" to 120)
        assertSame(lamp, lamp.forStorage())
    }

    @Test
    fun anAddressAndWhatAPhoneTellsAlongWithItIsNeverStored() {
        for (phone in listOf(android, iphone)) {
            val stored = phone.forStorage()
            assertEquals(phone.attributes.keys, stored.attributes.keys)
            assertEquals(phone.entityId, setOf("friendly_name"), stored.attributes.filterValues { it != JsonNull }.keys)
            assertEquals(phone.friendlyName, stored.friendlyName)
            assertEquals("", stored.state)
        }
    }

    @Test
    fun aCamerasTokenIsNeverStored() {
        val stored = camera.forStorage()
        assertEquals(JsonNull, stored.attributes["access_token"])
        assertEquals(JsonNull, stored.attributes["entity_picture"])
        assertEquals("Acme", text(stored, "brand"))
        assertEquals("idle", stored.state)
        val face = entity("person.sam", "home", "friendly_name" to "Sam", "entity_picture" to "/api/image/serve/sam/512x512")
        assertSame(face, face.forStorage())
    }

    @Test
    fun aCoversAddressIsStoredWithoutItsTokenAndNotAtAllIfItSaysNotWhatItShows() {
        val player = entity(
            "media_player.living_room", "playing", "friendly_name" to "Living Room", "media_title" to "Song",
            "entity_picture" to "/api/media_player_proxy/media_player.living_room?token=secret&cache=1",
            "entity_picture_local" to "/api/media_player_proxy/media_player.living_room?token=secret",
        )
        val stored = player.forStorage()
        assertEquals("/api/media_player_proxy/media_player.living_room?cache=1", text(stored, "entity_picture"))
        assertEquals(JsonNull, stored.attributes["entity_picture_local"])
        assertEquals("Song", text(stored, "media_title"))
        assertEquals("playing", stored.state)
    }

    @Test
    fun theCatalogKeepsWhatAnEntityIsButNotWhereAnyoneIsOrWhen() {
        val phone = entity("device_tracker.phone", "home", "source_type" to "gps", "latitude" to 52.52)
        val zone = entity("zone.home", "1", "persons" to listOf("person.anna"))
        for (place in listOf(anna, phone, zone)) {
            val stored = place.copy(lastChanged = "2026-12-14T07:58:00+00:00", lastUpdated = "2026-12-14T08:00:00+00:00").forCatalog()
            assertEquals(place.entityId, "", stored.state)
            assertEquals(place.attributes.keys, stored.attributes.keys)
            assertNull(stored.lastChanged)
            assertNull(stored.lastUpdated)
        }
        assertEquals(JsonNull, anna.forCatalog().attributes["latitude"])
        assertEquals("Anna", anna.forCatalog().friendlyName)
        assertEquals("", android.forCatalog().state)
        assertFalse(android.forCatalog().attributes.values.any { it is JsonPrimitive && it.isString && "Muster" in it.content })
        assertEquals(JsonNull, camera.forCatalog().attributes["access_token"])
        assertEquals(JsonNull, camera.forCatalog().attributes["brand"])
        assertEquals("idle", camera.forCatalog().state)
        val reading = thermometer.forCatalog()
        assertEquals("21.4", reading.state)
        assertEquals("°C", text(reading, "unit_of_measurement"))
        assertEquals("temperature", text(reading, "device_class"))
        assertEquals("Kitchen", reading.friendlyName)
        assertEquals(JsonNull, reading.attributes["state_class"])
    }

    @Test
    fun theCatalogKeepsWhatAnEntityCanDoAndBeSetTo() {
        val tv = entity(
            "media_player.tv", "playing", "friendly_name" to "TV", "supported_features" to 21437,
            "source_list" to listOf("HDMI 1", "Netflix"), "source" to "Netflix", "media_title" to "Dark",
        ).forCatalog()
        assertEquals(json(21437), tv.attributes["supported_features"])
        assertEquals(json(listOf("HDMI 1", "Netflix")), tv.attributes["source_list"])
        assertEquals(JsonNull, tv.attributes["media_title"])
        assertEquals("playing", tv.state)
        val lights = entity(
            "light.living_room", "on", "friendly_name" to "Living Room", "entity_id" to listOf("light.a", "light.b"),
            "supported_color_modes" to listOf("color_temp"), "brightness" to 160,
        ).forCatalog()
        assertEquals(json(listOf("light.a", "light.b")), lights.attributes["entity_id"])
        assertEquals(json(listOf("color_temp")), lights.attributes["supported_color_modes"])
        assertEquals(JsonNull, lights.attributes["brightness"])
        val choices = entity("input_select.mode", "Home", "friendly_name" to "Mode", "options" to listOf("Home", "Away")).forCatalog()
        assertEquals(json(listOf("Home", "Away")), choices.attributes["options"])
    }

    @Test
    fun theCatalogKeepsOfWhatASensorSaysOnlyANumber() {
        val words = listOf(
            entity("sensor.pixel_wifi_connection", "PraxisMuster-Gast", "friendly_name" to "Pixel Wi-Fi Connection", "icon" to "mdi:wifi"),
            entity("sensor.pixel_wifi_bssid", "aa:bb:cc:dd:ee:ff", "friendly_name" to "Pixel Wi-Fi BSSID"),
            entity("sensor.pixel_next_alarm", "2026-12-15T05:30:00+00:00", "device_class" to "timestamp"),
        )
        for (sensor in words) assertEquals(sensor.entityId, "", sensor.forCatalog().state)
        assertEquals("21.4", thermometer.forCatalog().state)
        assertEquals("-60", entity("sensor.living_room_signal", "-60", "unit_of_measurement" to "dBm").forCatalog().state)
        assertEquals("on", entity("binary_sensor.window", "on", "device_class" to "window").forCatalog().state)
    }

    @Test
    fun theCatalogKeepsThatHomeAssistantHasNoStateForAnEntity() {
        for (state in listOf("unavailable", "unknown")) {
            for (id in listOf("person.former_housemate", "device_tracker.old_phone", "sensor.pixel_wifi_connection")) {
                assertEquals(id, state, entity(id, state, "friendly_name" to "Gone").forCatalog().state)
            }
        }
    }

    @Test
    fun aStoredCatalogKeepsNothingOfWhereAnyoneIsAndStaysAsItIsWhenStoredAgain() {
        val old = """
            {"entities":[
            {"entity_id":"device_tracker.pixel","state":"Praxis","attributes":{"source_type":"gps","latitude":52.52,"longitude":13.4,"gps_accuracy":12}},
            {"entity_id":"person.anna","state":"Praxis","attributes":{"friendly_name":"Anna","latitude":52.52,"longitude":13.4}},
            {"entity_id":"sensor.kitchen_temperature","state":"21.4","attributes":{"unit_of_measurement":"°C","device_class":"temperature"}}
            ],"actions":[{"id":"light.turn_on","fields":["brightness"]}]}
        """.trimIndent()
        val read = HaJson.decodeFromString(Catalog.serializer(), old)
        val stored = read.forStorage()
        val text = HaJson.encodeToString(Catalog.serializer(), stored)
        assertFalse(text, "Praxis" in text)
        assertFalse(text, "52.52" in text)
        assertEquals("21.4", stored.entity("sensor.kitchen_temperature")?.state)
        assertEquals("Anna", stored.entity("person.anna")?.friendlyName)
        assertEquals(read.actions, stored.actions)
        assertEquals(stored, stored.forStorage())
    }
}
