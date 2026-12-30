package io.github.hazymorning.malu.content

import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.Catalog
import io.github.hazymorning.malu.ha.Area
import io.github.hazymorning.malu.ha.EntityState
import io.github.hazymorning.malu.ha.Rooms
import io.github.hazymorning.malu.ha.entity
import io.github.hazymorning.malu.ha.entry
import io.github.hazymorning.malu.ha.json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ExamplesTest {
    private fun temperature(id: String, name: String, value: String) =
        entity(id, value, "friendly_name" to name, "device_class" to "temperature", "unit_of_measurement" to "°C", "state_class" to "measurement")

    private fun humidity(id: String, name: String, value: String) =
        entity(id, value, "friendly_name" to name, "device_class" to "humidity", "unit_of_measurement" to "%", "state_class" to "measurement")

    // Three rooms, the bedroom without a picture, and some things in no room.
    private val home = listOf(
        entity(
            "light.living_room", "on", "friendly_name" to "Living Room Lights", "supported_color_modes" to listOf("color_temp"),
            "entity_id" to listOf("light.living_room_ceiling", "light.floor_lamp", "light.reading_lamp"), "brightness" to 160,
        ),
        entity(
            "light.living_room_ceiling", "on", "friendly_name" to "Living Room Ceiling", "supported_color_modes" to listOf("color_temp", "xy"),
            "color_mode" to "color_temp", "brightness" to 180, "color_temp_kelvin" to 2700, "min_color_temp_kelvin" to 2200, "max_color_temp_kelvin" to 6500,
        ),
        entity("light.floor_lamp", "on", "friendly_name" to "Floor Lamp", "supported_color_modes" to listOf("brightness"), "brightness" to 90),
        entity("light.reading_lamp", "off", "friendly_name" to "Reading Lamp", "supported_color_modes" to listOf("brightness")),
        entity(
            "media_player.living_room_tv", "on", "friendly_name" to "Living Room TV", "device_class" to "tv", "app_name" to "Netflix",
            "supported_features" to 21437, "volume_level" to 0.2,
        ),
        entity("remote.living_room_tv", "on", "friendly_name" to "Living Room TV", "supported_features" to 4),
        entity(
            "media_player.living_room_speaker", "playing", "friendly_name" to "Living Room Speaker", "media_title" to "Slow Morning",
            "media_artist" to "The Quiet Rooms", "entity_picture" to "/api/media_player_proxy/media_player.living_room_speaker?token=abc",
            "media_duration" to 480, "media_position" to 120, "supported_features" to 154559, "volume_level" to 0.35,
            "source_list" to listOf("Wi-Fi", "Bluetooth", "Line in"), "source" to "Wi-Fi",
        ),
        entity(
            "climate.living_room", "heat", "friendly_name" to "Living Room Thermostat", "current_temperature" to 20.5, "temperature" to 21.5,
            "hvac_action" to "heating", "hvac_modes" to listOf("heat", "off"), "preset_modes" to listOf("eco", "comfort"), "preset_mode" to "comfort",
            "min_temp" to 7, "max_temp" to 30,
        ),
        temperature("sensor.living_room_temperature", "Living Room Temperature", "21.4"),
        humidity("sensor.living_room_humidity", "Living Room Humidity", "48"),
        entity("binary_sensor.living_room_window", "off", "friendly_name" to "Living Room Window", "device_class" to "window"),
        entity("fan.living_room_fan", "on", "friendly_name" to "Living Room Fan", "percentage" to 33, "percentage_step" to 33.33, "oscillating" to false),
        entity("cover.living_room_curtains", "open", "friendly_name" to "Living Room Curtains", "current_position" to 100, "supported_features" to 15),
        entity("scene.living_room_evening", "2026-12-12T17:00:00+00:00", "friendly_name" to "Living Room Evening", "id" to "1001"),
        entity("scene.living_room_movie", "unknown", "friendly_name" to "Living Room Movie Night", "id" to "1002"),
        entity("light.kitchen_ceiling", "on", "friendly_name" to "Kitchen Ceiling", "supported_color_modes" to listOf("brightness"), "brightness" to 230),
        entity("light.kitchen_counter", "off", "friendly_name" to "Kitchen Counter", "supported_color_modes" to listOf("onoff")),
        entity(
            "media_player.kitchen_speaker", "paused", "friendly_name" to "Kitchen Speaker", "media_title" to "Morning Edition",
            "media_artist" to "The Newsroom", "supported_features" to 152511, "volume_level" to 0.25,
        ),
        entity(
            "media_player.kitchen_speaker_2", "paused", "friendly_name" to "Kitchen Speaker", "media_title" to "Morning Edition",
            "media_artist" to "The Newsroom", "app_id" to "music_assistant", "supported_features" to 3069887, "volume_level" to 0.25,
        ),
        temperature("sensor.kitchen_temperature", "Kitchen Temperature", "22.1"),
        humidity("sensor.kitchen_humidity", "Kitchen Humidity", "55"),
        entity("binary_sensor.kitchen_window", "on", "friendly_name" to "Kitchen Window", "device_class" to "window"),
        entity("switch.coffee_machine", "off", "friendly_name" to "Coffee Machine"),
        entity("sensor.coffee_machine_power", "0", "friendly_name" to "Coffee Machine Power", "device_class" to "power", "unit_of_measurement" to "W"),
        entity("switch.coffee_machine_child_lock", "off", "friendly_name" to "Coffee Machine Child Lock"),
        entity("light.bedroom_ceiling", "off", "friendly_name" to "Bedroom Ceiling", "supported_color_modes" to listOf("color_temp")),
        entity("light.bedside_lamp", "on", "friendly_name" to "Bedside Lamp", "supported_color_modes" to listOf("hs", "color_temp"), "brightness" to 60),
        // Switched off at the wall: unavailable for now, yet still there.
        entity("light.bedroom_desk", "unavailable", "friendly_name" to "Bedroom Desk Lamp", "supported_color_modes" to listOf("brightness")),
        temperature("sensor.bedroom_temperature", "Bedroom Temperature", "19.2"),
        entity("cover.bedroom_blinds", "open", "friendly_name" to "Bedroom Blinds", "current_position" to 60, "supported_features" to 15),
        entity("scene.bedroom_night", "unknown", "friendly_name" to "Bedroom Night"),
        entity(
            "light.all_lamps", "on", "friendly_name" to "All Lamps", "supported_color_modes" to listOf("brightness"), "brightness" to 140,
            "entity_id" to listOf("light.living_room", "light.kitchen_ceiling", "light.bedside_lamp"),
        ),
        entity(
            "weather.home", "cloudy", "friendly_name" to "Forecast Home", "temperature" to 7.5, "temperature_unit" to "°C", "humidity" to 81,
            "wind_speed" to 14.4, "wind_speed_unit" to "km/h", "pressure" to 1016, "pressure_unit" to "hPa", "cloud_coverage" to 75,
            "supported_features" to 3,
        ),
        entity("sensor.weather_warnings", "0", "friendly_name" to "Current warning level", "warning_count" to 0),
        entity("person.alex", "home", "friendly_name" to "Alex"),
        entity("person.sam", "not_home", "friendly_name" to "Sam"),
        entity("calendar.family", "off", "friendly_name" to "Family", "message" to "Dentist", "start_time" to "2026-12-14 10:00:00", "end_time" to "2026-12-14 11:00:00"),
        entity(
            "vacuum.robot", "docked", "friendly_name" to "Robot", "fan_speed" to "balanced", "fan_speed_list" to listOf("quiet", "balanced", "max"),
            "supported_features" to 14204,
        ),
        entity("sensor.robot_battery", "100", "friendly_name" to "Robot Battery", "device_class" to "battery", "unit_of_measurement" to "%"),
        entity("sensor.robot_filter_left", "71", "friendly_name" to "Robot Filter left", "unit_of_measurement" to "%"),
        entity("sensor.robot_cleaning_progress", "100", "friendly_name" to "Robot Cleaning progress", "unit_of_measurement" to "%"),
        entity("sensor.robot_current_room", "unknown", "friendly_name" to "Robot Current room"),
        entity("image.robot_map", "2026-12-18T15:00:00+00:00", "friendly_name" to "Robot Map"),
        entity("lock.front_door", "locked", "friendly_name" to "Front Door", "supported_features" to 0),
        temperature("sensor.outdoor_temperature", "Outdoor Temperature", "7.4"),
        humidity("sensor.outdoor_humidity", "Outdoor Humidity", "81"),
        entity("script.good_night", "off", "friendly_name" to "Good Night", "last_triggered" to null),
        entity("camera.front_door", "idle", "friendly_name" to "Front Door Camera", "entity_picture" to "/api/camera_proxy/camera.front_door?token=abc"),
        entity("automation.morning", "on", "friendly_name" to "Morning"),
        entity("todo.shopping_list", "11", "friendly_name" to "Shopping List", "supported_features" to 15),
        entity("todo.ideas", "2", "friendly_name" to "Ideas", "supported_features" to 15),
        // Hidden by Home Assistant, for diagnostics, provided by no integration any more: none of these shows.
        entity("light.helper", "on", "friendly_name" to "Helper Light", "supported_color_modes" to listOf("brightness")),
        entity("sensor.living_room_signal", "-60", "friendly_name" to "Living Room Signal", "unit_of_measurement" to "dBm"),
        entity("switch.broken", "unavailable", "friendly_name" to "Broken Switch", "restored" to true),
    )

    private val registry = Rooms.of(
        buildJsonArray {
            add(buildJsonObject { put("area_id", "living_room"); put("name", "Living Room"); put("picture", "/api/image/serve/living_room/original") })
            add(buildJsonObject { put("area_id", "kitchen"); put("name", "Kitchen"); put("picture", "/api/image/serve/kitchen/original") })
            add(buildJsonObject { put("area_id", "bedroom"); put("name", "Bedroom"); put("picture", null as String?) })
        },
        buildJsonArray {
            add(buildJsonObject { put("id", "tv"); put("area_id", "living_room") })
            add(buildJsonObject { put("id", "climate_sensor"); put("area_id", "kitchen") })
            add(buildJsonObject { put("id", "kitchen_speaker"); put("area_id", "kitchen") })
            add(buildJsonObject { put("id", "robot"); put("area_id", null as String?) })
            add(buildJsonObject { put("id", "outdoors"); put("area_id", null as String?) })
            add(buildJsonObject { put("id", "plug"); put("area_id", "kitchen") })
        },
        buildJsonObject {
            put("entities", buildJsonArray {
                val own = mapOf(
                    "living_room" to listOf(
                        "light.living_room", "light.living_room_ceiling", "light.floor_lamp", "light.reading_lamp", "media_player.living_room_speaker",
                        "climate.living_room", "sensor.living_room_temperature", "sensor.living_room_humidity", "binary_sensor.living_room_window",
                        "fan.living_room_fan", "cover.living_room_curtains", "scene.living_room_evening", "scene.living_room_movie",
                    ),
                    "kitchen" to listOf("light.kitchen_ceiling", "light.kitchen_counter", "binary_sensor.kitchen_window"),
                    "bedroom" to listOf(
                        "light.bedroom_ceiling", "light.bedside_lamp", "light.bedroom_desk", "sensor.bedroom_temperature", "cover.bedroom_blinds",
                        "scene.bedroom_night",
                    ),
                )
                for ((area, ids) in own) for (id in ids) add(entry(id, area = area))
                add(entry("media_player.living_room_tv", device = "tv", platform = "androidtv_remote"))
                add(entry("remote.living_room_tv", device = "tv", platform = "androidtv_remote"))
                add(entry("sensor.kitchen_temperature", device = "climate_sensor"))
                add(entry("sensor.kitchen_humidity", device = "climate_sensor"))
                add(entry("media_player.kitchen_speaker", device = "kitchen_speaker", platform = "linkplay"))
                add(entry("media_player.kitchen_speaker_2", device = "kitchen_speaker", platform = "music_assistant"))
                add(entry("switch.coffee_machine", device = "plug"))
                add(entry("sensor.coffee_machine_power", device = "plug"))
                add(entry("switch.coffee_machine_child_lock", device = "plug", category = 0))
                add(entry("vacuum.robot", device = "robot"))
                for (id in listOf("sensor.robot_battery", "sensor.robot_filter_left", "sensor.robot_cleaning_progress", "sensor.robot_current_room")) {
                    add(entry(id, device = "robot", category = 1))
                }
                add(entry("image.robot_map", device = "robot"))
                add(entry("sensor.outdoor_temperature", device = "outdoors"))
                add(entry("sensor.outdoor_humidity", device = "outdoors"))
                add(entry("sensor.weather_warnings", platform = "dwd_weather_warnings"))
                add(entry("light.all_lamps", platform = "group"))
                add(entry("light.helper", area = "living_room", hidden = true))
                add(entry("sensor.living_room_signal", area = "living_room", category = 1))
            })
        },
    )

    private fun strings(folder: String) = Regex("""<string name="(\w+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
        .findAll(File("src/main/res/$folder/strings.xml").readText())
        .associate { it.groupValues[1] to it.groupValues[2].replace("\\'", "'").replace("&lt;", "<").replace("&amp;", "&") }

    private fun texts(folder: String): Cards.Texts {
        val words = strings("values") + strings(folder)
        val names = R.string::class.java.fields.associate { it.getInt(null) to it.name }
        return Cards.Texts { id -> words.getValue(names.getValue(id)) }
    }

    private val english = texts("values")

    private fun dashboard(entities: List<EntityState>, rooms: Rooms = registry, name: String? = "Our Home", texts: Cards.Texts = english) =
        Examples.create(texts, Catalog(entities.sortedBy { it.entityId }), rooms, name)

    private val blocks by lazy { dashboard(home) }
    private val html by lazy { page(blocks) }

    private fun modules(blocks: List<Block>) = blocks.filter { it.kind == BlockKind.MODULE }

    private fun module(blocks: List<Block>, name: String) = modules(blocks).single { it.name == name }.content

    private fun page(blocks: List<Block>) = modules(blocks).joinToString("\n") { it.content }

    private fun values(html: String, attribute: String) = Regex("""\s$attribute="([^"]*)"""").findAll(html).map { it.groupValues[1] }.toList()

    private fun tile(html: String, id: String) = Regex("""<(\w+) class="tile[^"]*" data-entity="${Regex.escape(id)}".*?</\1>""").find(html)?.value.orEmpty()

    private fun named(html: String): Set<String> {
        val lists = listOf(
            "data-entity", "data-fav", "data-favorites", "data-count", "data-info", "data-speakers", "data-speaker", "data-twin", "data-person",
            "data-camera", "data-today", "data-forecast", "data-temperature", "data-humidity", "data-windows", "data-vacuums", "data-people",
            "data-outside", "data-weather",
        ).flatMap { values(html, it) }.flatMap { it.split(' ') }.map { it.substringBefore('>') } + values(html, "data-remote").map { it.substringBefore(' ') }
        val shown = values(html, "data-show").flatMap { it.substringBefore(' ').substringBefore(':').split(',') }
        return (lists + shown).filter { it.isNotEmpty() }.toSet()
    }

    // What a vacuum's tile lists of its device is for diagnostics.
    private val listed = setOf("sensor.robot_battery", "sensor.robot_cleaning_progress", "sensor.robot_current_room")

    private fun checkViews(blocks: List<Block>, hidden: Set<String> = registry.leftOut - listed, entities: List<EntityState> = home) {
        val html = page(blocks)
        val links = values(html, "data-view-link")
        assertEquals("the start is the first view", Examples.START, links.first())
        val views = links.toSet() + Examples.INFO
        val shown = modules(blocks).flatMap { Cards.viewsOf(it.content) }.toSet()
        assertEquals("a link leads to every view with cards but the one that a card opens itself, and to no other", views, shown)
        assertTrue(values(html, "data-in").flatMap { it.split(' ') }.all { it in views })
        val popups = values(html, "id").toSet()
        assertTrue(values(html, "popovertarget").all { it in popups })
        val known = entities.filter { "restored" !in it.attributes }.map { it.entityId }.toSet() - hidden
        val unknown = named(html) - known
        assertTrue("entities that the home does not have or hides: $unknown", unknown.isEmpty())
        assertFalse("the page fills in every value itself", html.contains("{{"))
    }

    @Test
    fun aHomeWithRoomsGetsAViewForEachOfThemInItsOrder() {
        val rooms = Regex("""<a class="room" href="#([\w-]+)" data-view-link="\1" data-area="([\w-]+)">""").findAll(html).map { it.groupValues[1] to it.groupValues[2] }.toList()
        assertEquals(listOf("living_room" to "living_room", "kitchen" to "kitchen", "bedroom" to "bedroom"), rooms)
        assertEquals(3, Regex("""<span class="picture" style="--tone: var\(--room-[1-6]\)" aria-hidden="true"><img alt=""></span>""").findAll(html).count())
        val names = modules(blocks).map { it.name }
        assertEquals(
            listOf("Living Room · Header", "Living Room · Media", "Living Room · Lights", "Living Room · Scenes", "Living Room · Devices", "Living Room · Climate"),
            names.filter { it.startsWith("Living Room · ") },
        )
        assertTrue("Kitchen · Header" in names && "Bedroom · Lights" in names)
        assertEquals(listOf("Malu icons", "Back", "Top bar", "Greeting", "Rooms", "Favorites · Header", "Favorites"), names.take(7))
        assertEquals(listOf("More info", "Mini player", "Menu"), names.takeLast(3))
        assertTrue(html.contains("""<span class="name">Ceiling</span>"""))
        checkViews(blocks)
    }

    @Test
    fun theClimatePartHoldsTheAirAndOnlyTheReadingsTheHeadLeavesOut() {
        val head = module(blocks, "Living Room · Header")
        assertTrue(head, head.contains("""<p><span data-show="sensor.living_room_temperature temp"></span> · <span data-show="sensor.living_room_humidity pct"></span> · """))
        val climate = module(blocks, "Living Room · Climate")
        assertEquals(listOf("climate.living_room", "binary_sensor.living_room_window", "fan.living_room_fan"), values(climate, "data-entity"))
        assertTrue(climate, climate.contains("""data-entity="climate.living_room" data-info="sensor.living_room_temperature sensor.living_room_humidity binary_sensor.living_room_window" """))
        assertEquals(listOf("cover.living_room_curtains"), values(module(blocks, "Living Room · Devices"), "data-entity"))
        assertFalse("the bedroom's one reading stands in its head", modules(blocks).any { it.name == "Bedroom · Climate" })

        // The sensor the area names leads; the room's other readings keep their tiles.
        val sofa = temperature("sensor.living_room_sofa", "Living Room Sofa", "20.8")
        val chosen = registry.copy(
            areas = registry.areas.map { if (it.id == "living_room") it.copy(temperature = sofa.entityId) else it },
            areaOf = registry.areaOf + (sofa.entityId to "living_room"),
        )
        val withSofa = dashboard(home + sofa, chosen)
        assertTrue(module(withSofa, "Living Room · Header").contains("""<p><span data-show="sensor.living_room_sofa temp"></span>"""))
        val tiles = module(withSofa, "Living Room · Climate")
        assertTrue(tiles, tiles.contains("""data-entity="climate.living_room" data-info="sensor.living_room_sofa sensor.living_room_humidity binary_sensor.living_room_window" """))
        assertEquals(
            listOf("climate.living_room", "binary_sensor.living_room_window", "fan.living_room_fan", "sensor.living_room_temperature"),
            values(tiles, "data-entity"),
        )

        // A room with nothing but a reading still shows it.
        val cellar = temperature("sensor.cellar_temperature", "Cellar Temperature", "12.5")
        val alone = dashboard(listOf(cellar), Rooms(listOf(Area("cellar", "Cellar", null, null)), mapOf(cellar.entityId to "cellar")), null)
        assertEquals(listOf("sensor.cellar_temperature"), values(module(alone, "Cellar · Climate"), "data-entity"))
    }

    @Test
    fun whatLiesInNoRoomShowsInMoreAndWhatHomeAssistantHidesNowhere() {
        val more = modules(blocks).filter { Examples.MORE in Cards.viewsOf(it.content) }.joinToString("\n") { it.content }
        for (id in listOf("weather.home", "calendar.family", "todo.ideas", "vacuum.robot", "lock.front_door", "sensor.outdoor_temperature", "script.good_night", "camera.front_door")) {
            assertTrue(id, more.contains("\"$id"))
        }
        assertEquals(listOf("More · Climate", "More · Devices", "More · Cameras"), modules(blocks).map { it.name }.filter { it.startsWith("More · ") && it != "More · Header" })
        for (id in listOf("light.helper", "sensor.living_room_signal", "switch.broken", "automation.morning")) assertFalse(id, html.contains(id))
        assertTrue(html.contains("scene.bedroom_night"))
    }

    @Test
    fun moreSaysWhatTheDayBringsThenHowTheHomeIsAndThenTheRest() {
        val names = modules(blocks).map { it.name }
        assertEquals(
            listOf("More · Header", "Weather", "Calendar", "Lists", "More · Climate", "More · Devices", "More · Cameras", "People · Header", "People"),
            names.subList(names.indexOf("More · Header"), names.indexOf("More info")),
        )
        assertFalse("the people have a view of their own", modules(blocks).filter { Examples.MORE in Cards.viewsOf(it.content) }.any { it.content.contains("person.") })
    }

    @Test
    fun theWeatherShowsItsNextDaysWhereItsServiceForetellsThem() {
        val days = """<div class="days" data-forecast="weather.home" data-info="weather.home"></div>"""
        val weather = module(blocks, "Weather")
        assertTrue(weather, weather.endsWith("\n    $days\n  </div>\n</section>"))

        val second = entity("weather.lake", "sunny", "friendly_name" to "Lake", "supported_features" to 1)
        val both = module(dashboard(home + second), "Weather")
        assertTrue(both, both.contains(days) && both.contains("""data-entity="weather.lake""""))

        val now = entity("weather.home", "cloudy", "friendly_name" to "Forecast Home", "temperature" to 7.5)
        val tile = module(dashboard(home.filter { it.entityId != now.entityId } + now), "Weather")
        assertTrue(tile, tile.contains("""data-weather="weather.home"""") && !tile.contains("data-forecast"))
    }

    @Test
    fun aWarningOfTheWeatherShowsOnlyWhileThereIsOneAndTheKeyToMoreCountsIt() {
        val weather = module(blocks, "Weather")
        assertEquals(
            """<button class="tile heat wide when-on" data-entity="sensor.weather_warnings" data-name="Weather warning" data-count="sensor.weather_warnings>0" data-mark data-info>""" +
                """<svg class="icon"><use href="#warning"/></svg><span class="text"><span class="name"><span data-show="sensor.weather_warnings warning"></span></span>""" +
                """<span class="status"><span data-show="sensor.weather_warnings warned"></span></span></span></button>""",
            tile(weather, "sensor.weather_warnings"),
        )
        assertTrue("it stands above the days", weather.indexOf("when-on") < weather.indexOf("data-forecast"))
        assertTrue(module(blocks, "Top bar").contains("""<svg class="icon"><use href="#menu"/></svg><span class="badge" data-count="sensor.weather_warnings>0"></span></a>"""))
        assertFalse("it has no tile elsewhere", modules(blocks).any { it.name != "Weather" && it.content.contains("data-entity=\"sensor.weather_warnings\"") })

        val calm = home.filter { it.entityId != "sensor.weather_warnings" }
        assertFalse(page(dashboard(calm)).contains("when-on"))
        assertTrue(module(dashboard(calm), "Top bar").contains("""<use href="#menu"/></svg></a>"""))
    }

    @Test
    fun aTvWithARemoteGetsItsKeys() {
        val keys = """ data-info data-remote="remote.living_room_tv DPAD_UP DPAD_LEFT DPAD_CENTER DPAD_RIGHT DPAD_DOWN BACK HOME" """
        assertTrue(tile(module(blocks, "Living Room · Media"), "media_player.living_room_tv").contains(keys.trimEnd()))
        assertTrue("also as a favorite", module(blocks, "Favorites").contains("""data-entity="media_player.living_room_tv"${keys.trimEnd()}"""))
        assertEquals("no other player has any", 2, values(html, "data-remote").size)

        // The commands go by the integration of the remote; without knowing them there are no keys.
        fun by(platform: String) = page(dashboard(home, registry.copy(platformOf = registry.platformOf + ("remote.living_room_tv" to platform))))
        assertTrue(by("samsungtv").contains("""data-remote="remote.living_room_tv KEY_UP KEY_LEFT KEY_ENTER KEY_RIGHT KEY_DOWN KEY_RETURN KEY_HOME""""))
        assertFalse(by("webostv").contains("data-remote"))
        assertFalse(page(dashboard(home, registry.copy(deviceOf = registry.deviceOf - "remote.living_room_tv"))).contains("data-remote"))
    }

    @Test
    fun howWarmAndHowHumidItIsAtOneSensorStandsOnOneTile() {
        val climate = module(blocks, "More · Climate")
        assertEquals(
            """<button class="tile air" data-entity="sensor.outdoor_temperature" data-info="sensor.outdoor_humidity"><svg class="icon"><use href="#heat"/></svg>""" +
                """<span class="text"><span class="name">Outdoor</span><span class="status"><span data-show="sensor.outdoor_temperature temp"></span> · """ +
                """<span data-show="sensor.outdoor_humidity pct"></span></span></span></button>""",
            tile(climate, "sensor.outdoor_temperature"),
        )
        assertFalse(climate, climate.contains("""data-entity="sensor.outdoor_humidity""""))
        assertEquals("Balcony", Examples.sharedName("Balcony temperature", "Balcony humidity"))
        assertEquals("", Examples.sharedName("Temperature outdoors", "Humidity outdoors"))

        // Two names without a word in common, and two sensors on different devices, keep a tile each.
        val odd = home.map { if (it.entityId == "sensor.outdoor_humidity") humidity(it.entityId, "Rain gauge", "81") else it }
        assertTrue(module(dashboard(odd), "More · Climate").contains("""data-entity="sensor.outdoor_humidity""""))
        val apart = registry.copy(deviceOf = registry.deviceOf + ("sensor.outdoor_humidity" to "another"))
        assertTrue(module(dashboard(home, apart), "More · Climate").contains("""data-entity="sensor.outdoor_humidity""""))
    }

    @Test
    fun aWindowTellsHowWarmItIsInItsRoom() {
        assertTrue(tile(module(blocks, "Living Room · Climate"), "binary_sensor.living_room_window").contains("""data-info="sensor.living_room_temperature""""))
        assertTrue("outside the rooms no sensor stands for it", tile(module(dashboard(home, Rooms.NONE), "Our Home · Climate"), "binary_sensor.living_room_window").contains(" data-info>"))
        // Many contacts call every window a door.
        val door = home.map { if (it.entityId == "binary_sensor.kitchen_window") entity(it.entityId, "on", "friendly_name" to "Kitchen Window", "device_class" to "door") else it }
        assertEquals("binary_sensor.kitchen_window", values(module(dashboard(door), "Kitchen · Header"), "data-count").single().split(' ').last())
        val gate = door.map { if (it.entityId == "binary_sensor.kitchen_window") entity("binary_sensor.kitchen_entrance", "on", "friendly_name" to "Kitchen Entrance", "device_class" to "door") else it }
        val rooms = registry.copy(areaOf = registry.areaOf + ("binary_sensor.kitchen_entrance" to "kitchen"))
        assertFalse(values(module(dashboard(gate, rooms), "Kitchen · Header"), "data-count").single().contains("binary_sensor"))
    }

    @Test
    fun anEntityThatIsOnlyUnavailableNowStillShows() {
        assertTrue(module(blocks, "Bedroom · Lights").contains("""data-entity="light.bedroom_desk""""))
        assertTrue(values(page(blocks), "data-count").any { "light.bedroom_desk" in it.split(' ') })
        checkViews(blocks)
    }

    @Test
    fun outsideTheAreasNoSensorStandsForAThermostatsRoomOrForThePlace() {
        // A sensor in no area may stand anywhere, such as outdoors or in a freezer.
        val none = dashboard(home, Rooms.NONE)
        val climate = module(none, "Our Home · Climate")
        assertTrue(climate, climate.contains("""data-entity="climate.living_room" data-info data-match="""))
        assertTrue(climate, climate.contains("""data-entity="sensor.bedroom_temperature""""))
        val head = module(none, "Our Home · Header")
        assertTrue(head, head.contains("""<p><span data-show="climate.living_room:current_temperature temp"></span> · <span data-count="""))

        val hall = entity("climate.hall", "heat", "friendly_name" to "Hall", "current_temperature" to 19.5, "temperature" to 20)
        val html = page(dashboard(home + hall))
        assertTrue(html.contains("""data-entity="climate.hall" data-info>"""))
        assertFalse(html.contains("""data-entity="climate.hall" data-info=""""))
    }

    @Test
    fun aLightGroupAcrossRoomsLeadsTheViewOfAllLights() {
        val names = modules(blocks).map { it.name }
        assertEquals(names.indexOf("Lights · Header") + 1, names.indexOf("Lights · Our Home"))
        assertEquals(
            "<section data-view=\"lights\" data-where=\"Our Home\">\n  <div class=\"grid\">\n" +
                "    <button class=\"tile lamp\" data-entity=\"light.all_lamps\" data-action=\"light.toggle\" data-drag=\"light\"><span class=\"fill\"></span>" +
                "<svg class=\"icon\"><use href=\"#bulb\"/></svg><span class=\"text\"><span class=\"name\">All Lamps</span>" +
                "<span class=\"status\"><span data-show=\"light.all_lamps light\"></span></span></span></button>\n  </div>\n</section>",
            module(blocks, "Lights · Our Home"),
        )
        val more = modules(blocks).filter { Examples.MORE in Cards.viewsOf(it.content) }.joinToString("\n") { it.content }
        assertFalse(more.contains("light.all_lamps"))
        assertTrue(page(blocks).contains("""data-fav="light.all_lamps" data-where="Our Home" data-entity="light.all_lamps""""))
        // A group within one room stays in it.
        assertTrue(module(blocks, "Living Room · Lights").contains("data-entity=\"light.living_room\""))
        // Without areas nothing tells where the lamps stand.
        assertFalse(modules(dashboard(home, Rooms.NONE)).any { it.name == "Lights · Our Home" })
        checkViews(blocks)
    }

    @Test
    fun theViewOfAllLightsShowsTheLampsWhileTheScenesStayInTheirRooms() {
        val lamps = module(blocks, "Bedroom · Lights")
        assertTrue(lamps, lamps.startsWith("""<section data-view="bedroom lights" data-where="Bedroom">"""))
        assertTrue(lamps, lamps.contains("""<h2><span data-in="lights">Bedroom</span><span data-in="bedroom">Lights</span></h2>"""))
        val scenes = module(blocks, "Bedroom · Scenes")
        assertTrue(scenes, scenes.startsWith("<section data-view=\"bedroom\" data-where=\"Bedroom\">\n  <div class=\"section-head\"><h2>Scenes</h2></div>\n  <div data-scenes>\n    <div class=\"grid three\">"))
        checkViews(blocks)
    }

    @Test
    fun whatARoomHasBeyondAGlanceFoldsAway() {
        val lamps = (1..5).map { entity("light.bedroom_$it", "off", "friendly_name" to "Bedroom Lamp $it", "supported_color_modes" to listOf("brightness")) }
        val scenes = (1..4).map { entity("scene.bedroom_$it", "unknown", "friendly_name" to "Bedroom Scene $it") }
        val full = dashboard(lamps + scenes, Rooms(listOf(Area("bedroom", "Bedroom", null, null)), (lamps + scenes).associate { it.entityId to "bedroom" }))
        val fold = "<details class=\"more\">"
        val (first, rest) = module(full, "Bedroom · Lights").split(fold)
        assertEquals(listOf(4, 1), listOf(first, rest).map { values(it, "data-entity").size })
        val (row, others) = module(full, "Bedroom · Scenes").split(fold)
        assertEquals(listOf(3, 1), listOf(row, others).map { values(it, "data-entity").size })
        assertTrue(rest, rest.contains("""<summary data-press><span>Show more</span><span>Show less</span>"""))
        assertFalse(module(blocks, "Bedroom · Lights").contains(fold))
    }

    @Test
    fun howWarmAndHumidTheRoomsAreStandsInMoreOnceTwoSaySo() {
        val climate = module(blocks, "More · Climate")
        assertEquals("sensor.living_room_temperature sensor.kitchen_temperature sensor.bedroom_temperature", values(climate, "data-info").first())
        assertTrue(climate, climate.contains("""<span class="name">Temperature</span>""") && climate.contains("""<span class="name">Humidity</span>"""))
        val one = Rooms(listOf(Area("den", "Den", null, null), Area("hall", "Hall", null, null)), mapOf("sensor.den" to "den", "light.hall" to "hall"))
        val sensors = listOf(temperature("sensor.den", "Den", "20"), entity("light.hall", "on", "friendly_name" to "Hall"))
        assertFalse(modules(dashboard(sensors, one)).any { it.name.startsWith("More · ") })
        val two = Rooms(one.areas, one.areaOf + ("sensor.hall" to "hall"))
        val both = dashboard(sensors + temperature("sensor.hall", "Hall", "21"), two)
        assertEquals(listOf("sensor.den sensor.hall"), values(module(both, "More · Climate"), "data-info"))
    }

    @Test
    fun anAirPurifierDoesNotMakeARoomBusy() {
        val purifier = entity("fan.bedroom_purifier", "on", "friendly_name" to "Bedroom Air Purifier")
        val fan = entity("fan.bedroom_fan", "on", "friendly_name" to "Bedroom Fan")
        val rooms = Rooms(listOf(Area("bedroom", "Bedroom", null, null)), mapOf(purifier.entityId to "bedroom", fan.entityId to "bedroom"))
        val blocks = dashboard(listOf(purifier, fan), rooms)
        assertEquals(listOf("fan.bedroom_fan"), values(module(blocks, "Rooms"), "data-count"))
        assertEquals("but it has its tile", 2, values(module(blocks, "Bedroom · Climate"), "data-entity").size)
    }

    @Test
    fun aLampInNoAreaShowsAmongAllLightsAndCountsThereAndInTheMenu() {
        val hall = entity("light.hall", "on", "friendly_name" to "Hall Lamp", "supported_color_modes" to listOf("brightness"), "brightness" to 120)
        val blocks = dashboard(home + hall)
        val lamps = module(blocks, "More · Lights")
        assertEquals(listOf("light.hall"), values(lamps, "data-entity"))
        assertTrue(lamps, lamps.contains("""<h2><span data-in="lights">More</span><span data-in="more">Lights</span></h2>"""))
        for (counting in listOf(module(blocks, "Lights · Header"), module(blocks, "Menu"))) {
            assertTrue(counting, values(counting, "data-count").any { "light.hall" in it.split(' ') })
        }
        checkViews(blocks, entities = home + hall)

        // Where no lamp has an area there is a view of all lights as well.
        val kettle = entity("switch.kettle", "off", "friendly_name" to "Kettle")
        val alone = dashboard(listOf(hall, kettle), Rooms(listOf(Area("kitchen", "Kitchen", null, null)), mapOf(kettle.entityId to "kitchen")), null)
        assertTrue(modules(alone).any { it.name == "Lights · Header" })
        checkViews(alone, entities = listOf(hall, kettle))
    }

    @Test
    fun lampsThatTheirGroupsHideStillTellWhereAGroupOfThemStands() {
        // Home Assistant's light groups can hide their members, here the lamps of each room's group.
        fun light(id: String, name: String, vararg members: String) =
            entity(id, "on", "friendly_name" to name, "supported_color_modes" to listOf("brightness"), "entity_id" to members.toList())
        val lights = listOf(
            light("light.sofa", "Sofa"), light("light.shelf", "Shelf"), light("light.pendant", "Pendant"),
            light("light.living_room", "Living Room Lights", "light.sofa", "light.shelf"),
            light("light.kitchen", "Kitchen Lights", "light.pendant"),
            light("light.everywhere", "Everywhere", "light.living_room", "light.kitchen"),
        )
        val rooms = Rooms.of(
            buildJsonArray {
                add(buildJsonObject { put("area_id", "living_room"); put("name", "Living Room") })
                add(buildJsonObject { put("area_id", "kitchen"); put("name", "Kitchen") })
            },
            buildJsonArray { },
            buildJsonObject {
                put("entities", buildJsonArray {
                    add(entry("light.sofa", area = "living_room", hidden = true))
                    add(entry("light.shelf", area = "living_room", hidden = true))
                    add(entry("light.pendant", area = "kitchen", hidden = true))
                    add(entry("light.living_room", area = "living_room", platform = "group"))
                    add(entry("light.kitchen", area = "kitchen", platform = "group"))
                    add(entry("light.everywhere", platform = "group"))
                })
            },
        )
        val blocks = dashboard(lights, rooms)
        assertEquals(listOf("light.everywhere"), values(module(blocks, "Lights · Our Home"), "data-entity"))
        assertEquals(listOf("light.living_room"), values(module(blocks, "Living Room · Lights"), "data-entity"))
        assertFalse(page(blocks).contains("light.sofa"))
    }

    @Test
    fun theGreetingNamesItsEntities() {
        val heading = Regex("""<h1 class="climate"[^>]*>""").find(html)!!.value
        assertEquals(listOf("sensor.bedroom_temperature sensor.kitchen_temperature sensor.living_room_temperature"), values(heading, "data-temperature").map { it.split(' ').sorted().joinToString(" ") })
        assertEquals(listOf("binary_sensor.kitchen_window binary_sensor.living_room_window"), values(heading, "data-windows").map { it.split(' ').sorted().joinToString(" ") })
        assertEquals(listOf("vacuum.robot"), values(heading, "data-vacuums"))
        assertEquals(listOf("person.alex person.sam"), values(heading, "data-people"))
        assertEquals(listOf("weather.home"), values(heading, "data-outside"))
        assertEquals(listOf("Our Home"), values(heading, "data-home"))
        assertTrue(html.contains("""<p data-today="calendar.family"></p>"""))
    }

    @Test
    fun theFirstFavoritesAreAFewOfEachKindAndTheToDoLists() {
        assertEquals(
            listOf("light.living_room climate.living_room media_player.living_room_speaker switch.coffee_machine todo.ideas todo.shopping_list"),
            values(html, "data-favorites"),
        )
        val tile = Regex("""<button class="tile life" data-fav="todo.shopping_list".*?</button>""").find(html)!!.value
        assertTrue(tile, tile.contains("""data-where="To-do list" data-entity="todo.shopping_list" data-info data-count="todo.shopping_list>0" data-mark>"""))
        assertTrue(tile, tile.contains("""<use href="#list"/>""") && tile.contains("""<span data-show="todo.shopping_list todo"></span>"""))
        assertTrue(html.contains("""data-fav="fan.living_room_fan" data-where="Living Room""""))
        val waiting = Regex("""<template>.*?</template>""", RegexOption.DOT_MATCHES_ALL).find(module(blocks, "Favorites"))!!.value
        assertEquals("those that do not show cost the page nothing", values(html, "data-fav"), values(waiting, "data-fav"))

        val plain = page(dashboard(home.filter { it.domain != "todo" }))
        assertEquals(
            listOf("light.living_room light.kitchen_ceiling light.bedside_lamp climate.living_room media_player.living_room_speaker switch.coffee_machine"),
            values(plain, "data-favorites"),
        )
        assertFalse(plain.contains("todo."))
    }

    @Test
    fun theToDoListsStandSideBySideInMore() {
        val lists = module(blocks, "Lists")
        assertTrue(lists, lists.startsWith("<section data-view=\"more\" data-where=\"To-do list\">\n  <div class=\"section-head\"><h2>Lists</h2></div>\n  <div class=\"grid\">\n"))
        assertEquals(listOf("todo.ideas", "todo.shopping_list"), values(lists, "data-entity"))
        assertFalse("each opens its items", lists.contains("wide") || lists.contains("data-action"))
        checkViews(blocks)
    }

    @Test
    fun aPlugSaysWhatItsDeviceDrawsWhereOneSensorIsOfItAlone() {
        val tile = Regex("""<button class="tile life" data-entity="switch.coffee_machine".*?</button>""")
        assertEquals(
            """<button class="tile life" data-entity="switch.coffee_machine" data-action="switch.toggle" data-info="sensor.coffee_machine_power">""" +
                """<svg class="icon"><use href="#plug"/></svg><span class="text"><span class="name">Coffee Machine</span>""" +
                """<span class="status"><span data-show="switch.coffee_machine power"></span></span></span></button>""",
            tile.find(html)?.value,
        )
        // A strip with one sensor for two plugs, and one with a sensor for each, of which nothing tells which it is.
        val second = entity("switch.kettle", "on", "friendly_name" to "Kettle")
        val another = entity("sensor.kettle_power", "2000", "friendly_name" to "Kettle Power", "device_class" to "power", "unit_of_measurement" to "W")
        for (more in listOf(second, another)) {
            val strip = registry.copy(deviceOf = registry.deviceOf + (more.entityId to "plug"), areaOf = registry.areaOf + (more.entityId to "kitchen"))
            assertTrue(tile.find(page(dashboard(home + more, strip)))!!.value.contains("""data-action="switch.toggle"><svg"""))
        }
    }

    @Test
    fun theLineOfARoomSaysThatItIsHeatedOrAWindowOpenTooButTheseAloneMakeNone() {
        assertEquals("binary_sensor.kitchen_window", values(module(blocks, "Kitchen · Header"), "data-count").single().split(' ').last())
        assertEquals(
            listOf("climate.living_room", "binary_sensor.living_room_window"),
            values(module(blocks, "Rooms"), "data-count").first().split(' ').takeLast(2),
        )
        val window = entity("binary_sensor.attic", "on", "friendly_name" to "Attic Window", "device_class" to "window")
        val heater = entity("climate.attic", "heat", "friendly_name" to "Attic", "hvac_action" to "heating")
        val top = Rooms(listOf(Area("attic", "Attic", null, null)), listOf(window, heater).associate { it.entityId to "attic" })
        val attic = dashboard(listOf(window, heater), top, null)
        assertEquals(emptyList<String>(), values(module(attic, "Attic · Header") + module(attic, "Rooms"), "data-count"))
    }

    @Test
    fun aVacuumListsWhatItsDeviceTellsOfItForItsStatusAndItsView() {
        assertTrue(
            html,
            html.contains(
                """<button class="tile life" data-entity="vacuum.robot" data-info="${listed.joinToString(" ")} image.robot_map"><svg class="icon"><use href="#vacuum"/></svg>""" +
                    """<span class="text"><span class="name">Robot</span><span class="status"><span data-show="vacuum.robot vacuum"></span></span></span></button>""",
            ),
        )
        assertFalse(values(html, "data-entity").any { it.startsWith("sensor.robot_") || it.startsWith("image.robot_") })
        // Without the registry nothing tells which entities belong to the vacuum.
        val alone = page(dashboard(home, Rooms.NONE))
        assertTrue(
            alone.contains(
                """<button class="tile life" data-entity="vacuum.robot" data-info><svg class="icon"><use href="#vacuum"/></svg>""" +
                    """<span class="text"><span class="name">Robot</span><span class="status"><span data-show="vacuum.robot vacuum"></span></span></span></button>""",
            ),
        )
    }

    @Test
    fun theFacesOpenAViewOfThePeople() {
        assertTrue(html.contains("""<a class="people" href="#people" data-view-link="people" aria-label="People">"""))
        assertEquals(
            "<header class=\"greeting\" data-view=\"people\">\n  <p><span data-count=\"person.alex person.sam\" data-none=\"Nobody at home\">" +
                "</span></p>\n  <h1>People</h1>\n</header>",
            module(blocks, "People · Header"),
        )
        assertEquals(
            "<section data-view=\"people\">\n  <div class=\"grid\">\n" + listOf("alex" to "Alex", "sam" to "Sam").joinToString("") { (id, name) ->
                """    <button class="tile wide life" data-entity="person.$id" data-info><svg class="icon"><use href="#person"/></svg>""" +
                    """<span class="text"><span class="name">$name</span><span class="status"><span data-show="person.$id stays"></span></span></span></button>""" + "\n"
            } + "  </div>\n</section>",
            module(blocks, "People"),
        )
        assertTrue(Examples.PEOPLE in Cards.viewsOf(module(blocks, "Back")))
        val de = texts("values-de")
        val german = page(dashboard(home, texts = de))
        assertTrue(german.contains("data-none=\"${de.string(R.string.example_nobody_home)}\""))
        checkViews(blocks)

        // Where people are all there is outside the rooms, the faces stand alone and nothing leads to an empty view.
        val few = home.filter { it.entityId in setOf("light.kitchen_ceiling", "person.alex") }
        val quiet = dashboard(few)
        assertEquals(listOf("people"), values(module(quiet, "Top bar"), "data-view-link"))
        checkViews(quiet, entities = few)
    }

    @Test
    fun aFaceShowsTheFirstCharacterOfTheNameWhole() {
        assertTrue(html.contains("<span class=\"face\" data-person=\"person.alex\">A<img alt=\"\"></span>"))
        // An emoji takes two UTF-16 units.
        val ada = entity("person.ada", "home", "friendly_name" to " \uD83D\uDE00 Ada")
        val html = page(dashboard(listOf(ada), Rooms.NONE, null))
        assertTrue(html, html.contains("<span class=\"face\" data-person=\"person.ada\">\uD83D\uDE00<img alt=\"\"></span>"))
    }

    @Test
    fun aHomeWithoutAreasIsOneRoomNamedLikeTheHome() {
        for (rooms in listOf(Rooms.NONE, Rooms(areas = registry.areas))) {
            val blocks = dashboard(home, rooms)
            val html = page(blocks)
            assertEquals(listOf("home"), Regex("""<a class="room" href="#([\w-]+)"""").findAll(html).map { it.groupValues[1] }.toList())
            assertTrue(html.contains("""<span class="name">Our Home</span>"""))
            val names = modules(blocks).map { it.name }
            assertTrue(names.toString(), "Our Home · Lights" in names && "Our Home · Media" in names && "Our Home · Climate" in names)
            assertEquals(listOf("More · Header", "Weather", "Calendar", "Lists", "People"), names.filter { it.startsWith("More · ") || it in listOf("Weather", "People", "Calendar", "Lists") })
            assertTrue(html.contains("light.kitchen_counter") && html.contains("cover.bedroom_blinds"))
            checkViews(blocks, rooms.leftOut)
        }
    }

    @Test
    fun aHomeWithFewEntitiesStillHasAllItNeeds() {
        val lamp = entity("light.lamp", "off", "friendly_name" to "Lamp", "supported_color_modes" to listOf("brightness"))
        val blocks = dashboard(listOf(lamp), Rooms.NONE, null)
        assertEquals(
            listOf("Basics", "Parts", "Views").map { "Malu style · $it" } + "Your style" +
                listOf("Core", "Touch", "More info", "Charts", "Dials", "Lists", "Players", "Views").map { "Malu script · $it" },
            blocks.filter { it.kind != BlockKind.MODULE }.map { it.name },
        )
        assertEquals(
            listOf("Malu icons", "Back", "Greeting", "Rooms", "Favorites · Header", "Favorites", "Lights · Header", "Home · Header", "Home · Lights", "More info", "Menu"),
            modules(blocks).map { it.name },
        )
        val html = page(blocks)
        assertEquals(listOf("light.lamp"), values(html, "data-favorites"))
        assertEquals(listOf("lights", "favorites"), values(html.substringAfter("class=\"menu-bar\""), "data-view-link"))
        assertTrue(html.contains("class=\"malu-settings\""))
        checkViews(blocks, entities = listOf(lamp))

        val empty = dashboard(emptyList(), Rooms.NONE, "Flat")
        assertEquals(listOf("Malu icons", "Back", "Greeting", "Favorites · Header", "Favorites", "More info", "Menu"), modules(empty).map { it.name })
    }

    @Test
    fun theDashboardBringsTheStyleInPartsAndTheUsersOwnStylesheet() {
        assertEquals(MaluStyle.blocks(english, music = true).map { it.part }, blocks.filter { it.part != null }.map { it.part })
        assertEquals("the icons come first among the modules", "icons", blocks.first { it.kind == BlockKind.MODULE }.part)
        assertEquals(
            listOf("Malu style · Basics", "Malu style · Parts", "Malu style · Views", "Malu style · Music", "Your style"),
            blocks.filter { it.kind == BlockKind.STYLE }.map { it.name },
        )
        val quiet = dashboard(home.filter { it.domain != "media_player" })
        assertEquals("a home without players has no music", MaluStyle.blocks(english).map { it.part }, quiet.filter { it.part != null }.map { it.part })
        assertFalse(page(quiet).contains("class=\"player\""))
    }

    @Test
    fun theMediaViewIsAPlayerForOneSpeakerAtATime() {
        // Every speaker in the order of the rooms, named by its room, and by itself where the room has more than one.
        assertEquals(
            listOf("media_player.living_room_speaker media_player.living_room_tv media_player.kitchen_speaker"),
            values(html, "data-speakers"),
        )
        assertEquals(listOf("media_player.living_room_speaker", "media_player.living_room_tv", "media_player.kitchen_speaker"), values(html, "data-speaker"))
        for (name in listOf("Living Room · Speaker", "Living Room · TV", "Kitchen")) assertTrue(name, html.contains("<span class=\"name\">$name</span>"))
        assertTrue(html.contains("<button class=\"pick\" popovertarget=\"speakers\" data-in=\"media\""))
        // The kitchen speaker's Music Assistant player plays through it and has no place of its own.
        assertTrue(html.contains("""<button class="option" data-speaker="media_player.kitchen_speaker" data-twin="media_player.kitchen_speaker_2" data-press><span class="name">Kitchen</span><svg class="icon"><use href="#check"/></svg></button>"""))
        assertEquals(1, Regex("""media_player\.kitchen_speaker_2""").findAll(html).count())
        // The keys, each for what the speaker can do; the script gives them their speaker.
        for (action in listOf("shuffle_set", "media_previous_track", "media_play_pause", "media_next_track", "repeat_set")) {
            assertTrue(action, html.contains("data-do=\"media_player.$action\""))
        }
        val player = module(blocks, "Media · Player")
        assertTrue(player, player.contains("""<h2 class="title"><span class="run"><span class="said">Nothing playing</span><span class="copy" aria-hidden="true"></span></span></h2>"""))
        assertTrue(player, player.contains("""<button class="round main" data-do="media_player.media_play_pause" aria-label="Play"><svg class="icon when-paused">"""))
        assertTrue(player, player.contains("""<button class="step-key" data-step="-1" aria-label="Quieter">""") && player.contains("""<button class="step-key" data-step="1" aria-label="Louder">"""))
        assertTrue("a speaker that plays from Bluetooth gets the key for it", player.contains("""<button class="round key bluetooth" aria-label="Bluetooth" aria-pressed="false" hidden>"""))
        for (gone in listOf("timeline", "class=\"ring\"", "class=\"round key mute\"", "pill source", "id=\"sources\"")) assertFalse(gone, player.contains(gone))
        // The rooms keep their players; the media view has no list of rooms and no heading.
        assertFalse(html.contains("<section data-view=\"living_room media\""))
        assertTrue(html.contains("<section data-view=\"living_room\" data-where=\"Living Room\">\n  <div class=\"section-head\"><h2>Media</h2></div>"))
        assertFalse(html.contains("<header class=\"greeting\" data-view=\"media\">"))
        // Without speakers that can play together, there is nothing to group.
        assertFalse(values(html, "data-view").any { Examples.GROUP in it.split(' ') })
        assertFalse(html.contains("data-party") || player.contains("id=\"volumes\"") || player.contains("spread"))
        assertEquals("<aside class=\"mini\" aria-label=\"Playback\" hidden>\n  <div class=\"mini-track\"></div>\n  <div class=\"mini-dots\" hidden></div>\n</aside>", module(blocks, "Mini player"))
        checkViews(blocks)

        val single = dashboard(home.filter { it.domain != "media_player" || it.entityId.startsWith("media_player.kitchen") })
        assertFalse("one speaker needs no choice", module(single, "Back").contains("class=\"pick\""))
        assertFalse(module(single, "Media · Player").contains("bluetooth"))
        assertTrue("yet the page learns its twin", page(single).contains("data-speaker=\"media_player.kitchen_speaker\" data-twin=\"media_player.kitchen_speaker_2\""))
    }

    @Test
    fun aSpeakerInNoAreaPlaysInTheMediaViewAndCountsInTheMenu() {
        // Such as a Music Assistant or Spotify player that is a device of its own.
        val spotify = entity("media_player.spotify", "playing", "friendly_name" to "Spotify", "supported_features" to 152511, "volume_level" to 0.3)
        val html = page(dashboard(home + spotify))
        val speakers = values(html, "data-speakers")
        assertEquals(listOf("media_player.living_room_speaker media_player.living_room_tv media_player.kitchen_speaker media_player.spotify"), speakers)
        assertEquals(speakers, values(html.substringAfter("class=\"menu-bar\""), "data-count").take(1))

        // A home whose one speaker is in no area has its player all the same.
        val lamp = entity("light.lamp", "off", "friendly_name" to "Lamp", "supported_color_modes" to listOf("brightness"))
        val blocks = dashboard(listOf(lamp, spotify), Rooms(listOf(Area("hall", "Hall", null, null)), mapOf(lamp.entityId to "hall")), null)
        assertEquals(MaluStyle.blocks(english, music = true).map { it.part }, blocks.filter { it.part != null }.map { it.part })
        assertTrue(modules(blocks).any { it.name == "Media · Player" })
        checkViews(blocks, entities = listOf(lamp, spotify))
    }

    @Test
    fun aSpeakerThatPlaysFromBluetoothGetsATileForIt() {
        val living = module(blocks, "Living Room · Media")
        // Each player beside its volume, then the source, which names its player as the room has two.
        assertEquals(
            listOf("speaker", "speaker", "tv", "tv", "speaker").map { "media_player.living_room_$it" },
            values(living, "data-entity"),
        )
        assertEquals(
            "<button class=\"tile media\" data-entity=\"media_player.living_room_speaker\" data-action=\"media_player.select_source\" " +
                "data-params='{\"source\":\"Bluetooth\"}' data-match='{\"attribute\":\"source\",\"value\":\"Bluetooth\"}'>" +
                "<svg class=\"icon\"><use href=\"#bluetooth\"/></svg><span class=\"text\"><span class=\"name\">Bluetooth</span>" +
                "<span class=\"status\">Speaker</span></span></button>",
            living.lines().map { it.trim() }.last { it.startsWith("<button") },
        )
        assertFalse(module(blocks, "Kitchen · Media").contains("select_source"))

        // Alone in its room, a player needs no naming.
        val single = module(dashboard(home.filter { it.entityId != "media_player.living_room_tv" }), "Living Room · Media")
        assertTrue(single, single.contains("""<span class="name">Bluetooth</span><span class="status">Source</span>"""))

        // With two of them in a room, each tile names its player.
        val both = home.map {
            if (it.entityId != "media_player.living_room_tv") return@map it
            it.copy(attributes = JsonObject(it.attributes + ("supported_features" to json(21437 or 2048)) + ("source_list" to json(listOf("HDMI 1", "Bluetooth")))))
        }
        val media = module(dashboard(both), "Living Room · Media")
        assertEquals(
            listOf("Speaker", "TV"),
            Regex("""<span class="name">Bluetooth</span><span class="status">([^<]+)</span>""").findAll(media).map { it.groupValues[1] }.toList(),
        )
    }

    @Test
    fun speakersThatCanPlayTogetherGetTheirGroupView() {
        val grouping = setOf("media_player.living_room_speaker", "media_player.kitchen_speaker")
        val together = home.map {
            if (it.entityId !in grouping) return@map it
            val features = it.attributes.getValue("supported_features").jsonPrimitive.int or 524288
            it.copy(attributes = JsonObject(it.attributes + ("supported_features" to json(features))))
        }
        val blocks = dashboard(together)
        val html = page(blocks)
        val top = values(html, "data-view").first { it.startsWith("favorites") }.split(' ')
        assertEquals("the group view comes right after the media view", top.indexOf(Examples.MEDIA) + 1, top.indexOf(Examples.GROUP))
        assertTrue(html.contains("<a class=\"round key\" href=\"#group\" data-view-link=\"group\" data-in=\"media\""))
        assertEquals(
            listOf("Group speakers · Header", "Group speakers · Party mode", "Group speakers · Together", "Group speakers · Volume"),
            modules(blocks).map { it.name }.filter { it.startsWith("Group speakers") },
        )
        assertEquals(
            "<section data-view=\"group\">\n  <div class=\"grid\">\n    <button class=\"tile media wide\" data-party><svg class=\"icon\"><use href=\"#link\"/></svg>" +
                "<span class=\"text\"><span class=\"name\">Party mode</span><span class=\"status\"></span></span></button>\n  </div>\n</section>",
            module(blocks, "Group speakers · Party mode"),
        )
        assertTrue(html.contains("<div class=\"grid\" data-joins></div>"))
        assertTrue(html.contains("<div class=\"balance\" data-balance>"))
        // The volume of a group opens the volume of each of its speakers.
        val player = module(blocks, "Media · Player")
        assertTrue(player, player.contains("""<div class="tile meter media wide level" data-drag="volume" role="slider" aria-label="Volume" aria-controls="volumes">"""))
        assertTrue(player, player.contains("""<svg class="icon chevron spread" hidden><use href="#down"/></svg></div>"""))
        assertTrue(player, player.contains("""<div class="popup volumes" id="volumes" popover><div class="grid" data-volumes></div></div>"""))
        assertTrue("the choice of speaker opens under its name", player.contains("<div class=\"popup speakers\" id=\"speakers\" popover>"))
        checkViews(blocks)
    }

    @Test
    fun aNameFromTheHomeNeverBecomesAPlaceholder() {
        val placeholder = Regex("""\{\u0000*\{""")
        for (name in listOf("{{ lock.door }}", "{\u0000{ lock.door }}")) {
            val things = listOf(
                entity("switch.kettle", "off", "friendly_name" to name),
                entity("scene.evening", "unknown", "friendly_name" to name),
                entity("camera.porch", "idle", "friendly_name" to name),
                entity("person.ada", "home", "friendly_name" to name),
                entity("calendar.home", "off", "friendly_name" to name),
                entity("todo.list", "1", "friendly_name" to name, "supported_features" to 15),
                entity("media_player.radio", "on", "friendly_name" to name, "supported_features" to 4, "source_list" to listOf("$name Bluetooth")),
                entity("lock.door", "locked", "friendly_name" to "Door"),
            )
            val rooms = Rooms(listOf(Area("porch", name, null, null)), things.take(3).associate { it.entityId to "porch" })
            val html = page(dashboard(things, rooms, name))
            assertFalse(html, placeholder.containsMatchIn(html))
            val shown = name.replace("\u0000", "\uFFFD")
            assertTrue("the name still reads as it is", html.replace("\u200B", "").contains("<span class=\"name\">$shown</span>"))
            for (thing in things) {
                val card = Cards.card(thing, english)
                assertFalse(card, placeholder.containsMatchIn(card))
            }
        }
    }

    @Test
    fun theCatalogAsThePhoneStoresItMakesTheSameDashboard() {
        // Without a connection after a restart, the examples come from the stored catalog.
        fun List<Block>.texts() = map { Triple(it.kind, it.name, it.content) }
        assertEquals(blocks.texts(), dashboard(home.map { it.forCatalog() }).texts())
    }

    @Test
    fun aPersonNoLongerProvidedStaysOutAlsoOfflineFromTheStoredCatalog() {
        // Such as a housemate taken out of the configuration, whom Home Assistant restores as unavailable: the live
        // catalog leaves them out, and so does the one the phone stores.
        val former = entity("person.former", "unavailable", "friendly_name" to "Former", "restored" to true)
        val known = home.filter { it.domain != "person" } + former
        val stored = page(dashboard(Catalog(known).forStorage().entities))
        assertFalse(stored.contains("person.former"))
        assertFalse(values(stored, "data-view").any { Examples.PEOPLE in it.split(' ') })
        assertEquals(page(dashboard(known)), stored)
    }

    @Test
    fun aNameLeavesOutThePlaceItStandsIn() {
        assertEquals("Ceiling", Examples.shortName("Kitchen Ceiling", "Kitchen"))
        assertEquals("Lamp", Examples.shortName("Lamp café", "Café"))
        assertEquals("Kitchenette", Examples.shortName("Kitchenette", "Kitchen"))
        assertEquals("Kitchen", Examples.shortName("Kitchen", "Kitchen"))
        assertEquals("Lights", Examples.shortName("Living room lights", "Living Room"))
    }
}
