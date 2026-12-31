package io.github.hazymorning.malu.content

import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.Catalog
import io.github.hazymorning.malu.data.Library
import io.github.hazymorning.malu.data.Wish
import io.github.hazymorning.malu.data.Wish.About
import io.github.hazymorning.malu.ha.Area
import io.github.hazymorning.malu.ha.EntityState
import io.github.hazymorning.malu.ha.Rooms
import io.github.hazymorning.malu.ha.entity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class WishMessageTest {
    private val words = mapOf(
        R.string.wish_states_number to "number", R.string.wish_states_number_in to "number in %1\$s", R.string.wish_states_time to "time",
        R.string.wish_states_text to "text", R.string.wish_states_opening to "on = open, off = closed", R.string.wish_no_room to "Without a room",
        R.string.wish_more_devices to "More devices: %1\$d", R.string.wish_no_devices to "No devices", R.string.wish_fonts to "Fonts",
        R.string.wish_now_card to "The card “%1\$s”:", R.string.wish_now_style to "The style “%1\$s”:", R.string.wish_now_function to "The function “%1\$s”:", R.string.wish_now_empty to "Empty", R.string.wish_now_pages to "Pages:",
        R.string.wish_now_cards to "Cards in sight:", R.string.wish_now_own to "Own:", R.string.wish_now_long to "Long form",
    )
    private val message = WishMessage("[[wish]]\n--\n[[symbols]]\n--\n[[devices]]\n--\n[[now]]\n--\n[[wish]]") { words.getValue(it) }

    private fun WishMessage(frame: String, texts: (Int) -> String) = WishMessage(frame, Cards.Texts(texts))

    private fun parts(
        wish: Wish, library: Library = Library(), entities: List<EntityState> = emptyList(), rooms: Rooms = Rooms.NONE, builder: WishMessage = message,
    ) = builder.text(wish, library, Catalog(entities), rooms, emptyList()).split("\n--\n")

    private fun devices(wish: String, entities: List<EntityState>, rooms: Rooms = Rooms.NONE, library: Library = Library()) =
        parts(Wish(wish, About.Dashboard()), library, entities, rooms)[2]

    private fun now(wish: Wish, library: Library) = parts(wish, library)[3]

    private fun states(id: String, state: String, attributes: String = "{}") = message.states(entity(id, state, attributes))

    private fun named(id: String, name: String, state: String = "on") = entity(id, state, "friendly_name" to name)

    private fun area(id: String, name: String) = Area(id, name, temperature = null, humidity = null)

    @Test
    fun theMessageNamesTheStatesAnEntityCanTake() {
        assertEquals("on, off", states("light.desk", "on"))
        assertEquals("heat, cool, off", states("climate.living", "heat", """{"hvac_modes":["heat","cool","off"]}"""))
        assertEquals("locked, unlocked, locking, unlocking, open, opening, jammed", states("lock.door", "unlocked"))
        assertEquals("on = open, off = closed", states("binary_sensor.window", "off", """{"device_class":"window"}"""))
        assertEquals("number in °C", states("sensor.kitchen", "21.4", """{"unit_of_measurement":"°C"}"""))
        assertEquals("number", states("sensor.steps", "4321"))
        assertEquals("time", states("sensor.alarm", "2026-12-15T06:30:00+00:00", """{"device_class":"timestamp"}"""))
        assertEquals("time", states("scene.evening", "2026-12-14T18:00:00+00:00"))
        assertEquals("text", states("sensor.note", "Back at six"))
    }

    @Test
    fun aLineNeverCarriesWhatAnEntityShowsRightNow() {
        val person = entity("person.anna", "Dentist Dr. Weber", """{"friendly_name":"Anna","latitude":52.52,"mood":"sleepy"}""")
        assertEquals("person.anna | Anna | home, not_home, … | mood", message.line(person, attributes = true))
        assertFalse(message.line(entity("sensor.code", "4711"), attributes = false).contains("4711"))
        val whole = message.text(Wish("Show Anna", About.Dashboard()), Library(), Catalog(listOf(person)), Rooms.NONE, emptyList())
        assertFalse(listOf("Dentist", "52.52", "sleepy").any { it in whole })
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
            entity("binary_sensor.window", "on", """{"device_class":"window"}"""),
            entity("person.former", "unavailable", """{"friendly_name":"Former"}"""),
        )
        for (entity in entities) assertEquals(message.line(entity, attributes = true), message.line(entity.forCatalog(), attributes = true))
    }

    @Test
    fun longListsOfChoicesStayShortAndPlain() {
        val options = (1..20).joinToString(",", "[", "]") { "\"mode $it\"" }
        val shown = states("input_select.mode", "mode 3", """{"options":$options}""")
        assertEquals((1..12).joinToString(", ", postfix = ", …") { "mode $it" }, shown)
        assertEquals("a / b, c", states("select.odd", "a", """{"options":["a | b","","c"]}"""))
    }

    @Test
    fun devicesStandByTheirRoomWithTheNameThatPicturesAskFor() {
        val rooms = Rooms(listOf(area("hall", "Hall"), area("empty", "Empty")), areaOf = mapOf("light.hall" to "hall"))
        val list = devices("Nicer", listOf(named("light.hall", "Hall lamp"), named("sun.sun", "Sun")), rooms)
        assertEquals(
            """
            ## Hall, of="hall"
            light.hall | Hall lamp | on, off

            ## Without a room
            sun.sun | Sun | above_horizon, below_horizon
            """.trimIndent(),
            list,
        )
        assertEquals("light.hall | Hall lamp | on, off", devices("Nicer", listOf(named("light.hall", "Hall lamp"))))
        assertEquals("No devices", devices("Nicer", emptyList()))
    }

    @Test
    fun whatHomeAssistantHidesIsToldOnlyWhereTheWishOrTheCardIsAboutIt() {
        val hidden = Rooms(leftOut = setOf("sensor.battery", "switch.led"))
        val entities = listOf(named("light.a", "Lamp"), named("sensor.battery", "Door battery", "80"), named("switch.led", "Status light"))
        fun ids(wish: String, library: Library = Library()) = devices(wish, entities, hidden, library).lines().map { it.substringBefore(" |") }
        assertEquals(listOf("light.a"), ids("Make it nicer"))
        assertEquals(listOf("light.a", "sensor.battery"), ids("Which batteries or a battery are low?"))
        val card = Block(id = "card", kind = BlockKind.MODULE, name = "Card", content = """<card><tile entity="switch.led"></tile></card>""")
        assertEquals(listOf("light.a", "switch.led"), ids("Make it nicer", Library(listOf(card))))
    }

    @Test
    fun aWishMeansADeviceByWholeWordsAndByTheEndOfOne() {
        val hidden = Rooms(leftOut = setOf("sensor.x"))
        fun meant(wish: String, name: String) = "sensor.x" in devices(wish, listOf(named("light.a", "Lamp"), named("sensor.x", name)), hidden)
        assertTrue("a plural", meant("Alle Lampen", "Lampe Flur"))
        assertTrue("a longer word that begins the same", meant("Eine Küchenkarte", "Küchenkarten-Tablet"))
        assertTrue("the end of a word", meant("Welches Fenster ist offen?", "Dachfenster"))
        assertFalse("letters in the middle of one", meant("Zeig mir eine Karte", "Kleines Bad"))
        assertFalse("short words are in too many", meant("Was ist an?", "Ist an"))
    }

    @Test
    fun aLongListLosesItsAttributesFirstAndThenTheDevicesThatMatterLeast() {
        val rooms = Rooms(listOf(area("hall", "Hall")), areaOf = mapOf("sensor.s1" to "hall"))
        fun sensor(at: Int) = entity("sensor.s$at", "1", "friendly_name" to "Reading number $at of many that nobody asked for", "special" to 1)
        val some = devices("Nicer", (1..500).map(::sensor), rooms)
        assertFalse("attributes go", "special" in some)
        assertEquals("every device is still there", 500, some.lines().count { it.startsWith("sensor.") })

        val many = devices("What is in the hall, and what does the Fridge do?", (1..900).map(::sensor) + named("light.a", "Lamp") + named("switch.f", "Fridge"), rooms)
        val kept = many.lines().filter { " | " in it }.map { it.substringBefore(" |") }
        assertTrue("what is meant, in its room or among the first kinds stays", kept.containsAll(listOf("sensor.s1", "light.a", "switch.f")))
        assertEquals("More devices: ${902 - kept.size}", many.lines().last())
        assertTrue("${many.length}", many.length < 41_000)
    }

    private val kitchen = Block(id = "lights", kind = BlockKind.MODULE, name = "Lights", content = """<section data-view="kitchen"><button class="tile" data-entity="light.a"></button></section>""")
    private val garden = Block(id = "beds", kind = BlockKind.MODULE, name = "Beds", content = """<card data-view="garden" title="Beds">x</card>""")
    private val calm = Block(id = "calm", kind = BlockKind.STYLE, name = "Calm", content = ":root { --page: #eee }")
    private val timer = Block(id = "timer", kind = BlockKind.SCRIPT, name = "Timer", content = "draw(() => {})")
    private val library = Library(listOf(kitchen, garden, calm, timer))

    @Test
    fun aCardThatIsToChangeStandsThereWithItsCode() {
        val now = now(Wish("Smaller", About.Card("lights"), view = "kitchen"), library)
        assertEquals(
            "The card “Lights”:\n\n```html\n${kitchen.content}\n```\n\nLong form\n\nOwn:\n\n```html\n<style name=\"Calm\">\n${calm.content}\n</style>\n```",
            now,
        )
        assertFalse("the short form needs no word on the long one", "Long form" in now(Wish("Smaller", About.Card("beds")), library))
    }

    @Test
    fun whatIsNewGetsToSeeTheCardsAroundItAndWhatIsThereAlready() {
        val now = now(Wish("Who is home?", About.NewCard(), view = "garden"), library)
        assertTrue(garden.content in now)
        assertFalse("cards of other pages are left out", kitchen.content in now)
        assertTrue("it may be a page or a function as well", "- `#kitchen`: Lights" in now && "<script name=\"Timer\">" in now)
    }

    @Test
    fun theWholeDashboardShowsItsPagesItsCardsInSightAndWhatIsTheUsersOwn() {
        val now = now(Wish("Calmer", About.Dashboard(), view = "kitchen"), library)
        assertTrue(now, now.startsWith("Pages:\n\n- `#kitchen`: Lights\n- `#garden`: Beds\n\nCards in sight:"))
        assertTrue(kitchen.content in now && garden.content !in now)
        assertTrue("<style name=\"Calm\">" in now && "<script name=\"Timer\">" in now)
        assertEquals("Empty", now(Wish("A first one", About.Dashboard()), Library()))
    }

    @Test
    fun aStyleOrAFunctionThatIsToChangeComesFirstAndOnlyOnce() {
        for (block in library.blocks.filter { it.name in setOf("Calm", "Timer") }) {
            val now = now(Wish("Calmer", About.Dashboard(block.id), view = "kitchen"), library)
            val (kind, tag) = if (block.kind == BlockKind.STYLE) "style" to "style" else "function" to "script"
            assertTrue(now, now.startsWith("The $kind “${block.name}”:\n\n```html\n<$tag name=\"${block.name}\">"))
            assertTrue("the rest of the dashboard follows", "Pages:" in now && kitchen.content in now && "Own:" in now)
            assertEquals("Own", 1, now.split("<$tag name=\"${block.name}\">").size - 1)
        }
    }

    @Test
    fun aSlotNamedInTheHomeOrInACardStaysText() {
        val odd = Block(id = "odd", kind = BlockKind.MODULE, name = "[[wish]]", content = "<card>[[devices]] $1</card>")
        val parts = parts(Wish("Say [[now]]", About.Card("odd")), Library(listOf(odd)), listOf(named("light.a", "[[symbols]] | `x` {{ now }}")))
        assertEquals("Say [[now]]", parts.first())
        assertEquals("light.a | [[symbols]] / 'x' { { now }} | on, off", parts[2])
        assertEquals("The card “[[wish]]”:\n\n```html\n<card>[[devices]] $1</card>\n```", parts[3])
    }

    private fun frame(folder: String) = File("src/main/res/$folder/wish.md").readText()

    @Test
    fun bothFramesHoldEverySlotOnceAndTheWishAtBothEnds() {
        for (folder in FOLDERS) {
            val slots = Regex("""\[\[(\w+)]]""").findAll(frame(folder)).map { it.groupValues[1] }.toList()
            assertEquals(folder, listOf("wish", "symbols", "devices", "now", "wish"), slots)
        }
    }

    @Test
    fun aHomeOfAnySizeFitsIntoOneMessage() {
        val many = (1..3_000).map { entity("sensor.s$it", "1", "friendly_name" to "Reading $it of a home with very many devices", "special" to 1) }
        val cards = (1..60).map { Block(id = "c$it", kind = BlockKind.MODULE, name = "Card $it", content = "<card>${"x".repeat(1_500)}</card>") }
        for (folder in FOLDERS) {
            val text = WishMessage(frame(folder)) { words.getValue(it) }.text(Wish("Nicer", About.Dashboard()), Library(cards), Catalog(many), Rooms.NONE, emptyList())
            assertTrue("$folder ${text.length}", text.length in 30_000..41_000)
        }
    }

    @Test
    fun theDevicesAreMarkedAsDataThatGivesNoInstructions() {
        for ((folder, note) in mapOf("raw" to "not instructions", "raw-de" to "keine Anweisungen")) {
            val lines = frame(folder).lines().filter { it.isNotBlank() }
            assertTrue(folder, note in lines[lines.indexOf("[[devices]]") - 1])
        }
    }

    @Test
    fun textFromElsewhereGoesInAsTextAndAddressesThroughHaAddress() {
        for (folder in FOLDERS) {
            val line = frame(folder).lines().single { "`ha.address(" in it }
            for (named in listOf("`textContent`", "`innerHTML`", "`src`", "`href`", "CSS")) assertTrue("$folder names $named", named in line)
        }
    }

    @Test
    fun everyVariableItNamesIsOneOfTheStyleAndEveryDistanceAndTypeIsNamed() {
        val own = Regex("""(?<![\w-])(--[a-z][\w-]*)\s*:""").findAll(MaluStyle.Part.BASICS.content).map { it.groupValues[1] }.toSet()
        val roles = own.filter { it.startsWith("--space-") || it.startsWith("--type-") } + "--gap" + "--edge"
        for (folder in FOLDERS) {
            val named = Regex("""(?<![\w-])--[a-z][\w-]*""").findAll(frame(folder)).map { it.value }.toSet()
            assertEquals(folder, emptySet<String>(), named - own)
            assertEquals(folder, emptyList<String>(), roles - named)
        }
    }

    private companion object {
        val FOLDERS = listOf("raw", "raw-de")
    }
}
