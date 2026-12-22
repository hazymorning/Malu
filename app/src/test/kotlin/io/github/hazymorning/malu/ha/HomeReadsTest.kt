package io.github.hazymorning.malu.ha

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.sin

class HomeReadsTest {
    private fun state(word: String, at: Double) = buildJsonObject {
        put("s", word)
        put("lu", at)
    }

    private fun past(id: String, states: List<JsonElement>) = buildJsonObject { put(id, JsonArray(states)) }

    private fun thinned(id: String, states: List<JsonElement>) = HomeReads.thin(past(id, states))[id] as JsonArray

    @Test
    fun aShortPastStaysAsItIs() {
        val states = List(HomeReads.MOST_POINTS) { state("${20 + it % 7}", 1_700_000_000.0 + it * 60) }
        assertEquals(past("sensor.temperature", states), HomeReads.thin(past("sensor.temperature", states)))
    }

    @Test
    fun aLongPastOfNumbersKeepsItsHighsLowsAndGaps() {
        val states = List(43_200) { i ->
            val word = when (i) {
                20_000 -> "990.5"
                25_000 -> "-40"
                in 30_000..30_010 -> "unavailable"
                else -> (100 + 50 * sin(i / 2000.0)).toString()
            }
            state(word, 1_700_000_000.0 + i * 2)
        }
        val kept = thinned("sensor.power", states)
        assertTrue(kept.size <= HomeReads.MOST_POINTS)
        assertEquals(states.first(), kept.first())
        assertEquals(states.last(), kept.last())
        assertTrue(states[20_000] in kept)
        assertTrue(states[25_000] in kept)
        assertTrue(states[30_000] in kept)
        assertTrue(states[30_011] in kept)
        val times = kept.map { it.jsonObject.getValue("lu").jsonPrimitive.double }
        assertEquals(times.sorted(), times)
        val gaps = times.zipWithNext { a, b -> b - a }
        assertTrue(gaps.max() < 86_400.0 / 100)
    }

    @Test
    fun aLongPastOfNumbersThatOftenDropOutStaysWithinTheMost() {
        val states = List(60_480) { i ->
            val word = when {
                i == 20_000 -> "990.5"
                i == 30_000 -> "-40"
                i in 40_000 until 42_160 || i % 2 == 1 -> "unavailable"
                else -> (100 + 50 * sin(i / 3000.0)).toString()
            }
            state(word, 1_700_000_000.0 + i * 10)
        }
        val kept = thinned("sensor.flaky", states)
        assertTrue(kept.size <= HomeReads.MOST_POINTS)
        assertEquals(states.first(), kept.first())
        assertEquals(states.last(), kept.last())
        assertTrue(states[20_000] in kept)
        assertTrue(states[30_000] in kept)
        val end = kept.indexOf(states[42_160])
        assertTrue(end > 0)
        assertEquals(states[39_999], kept[end - 1])
        val times = kept.map { it.jsonObject.getValue("lu").jsonPrimitive.double }
        assertEquals(times.sorted(), times)
    }

    @Test
    fun aLongPastOfNumbersKeepsEveryGapEdgeThatFits() {
        val dropOuts = (0 until 375).map { 3_001 + it * 2 }.toSet()
        val states = List(6_048) { i ->
            state(if (i in dropOuts) "unavailable" else (20 + 5 * sin(i / 300.0)).toString(), 1_700_000_000.0 + i * 100)
        }
        val kept = thinned("sensor.flaky", states)
        assertTrue(kept.size <= HomeReads.MOST_POINTS)
        for (i in dropOuts) {
            assertTrue(states[i] in kept)
            assertTrue(states[i + 1] in kept)
        }
    }

    @Test
    fun aLongPastOfWordsKeepsEveryChangeThatFits() {
        val states = List(6_000) { i -> state(if (i / 5 % 2 == 0) "on" else "off", 1_700_000_000.0 + i * 10) }
        val changes = states.filterIndexed { i, item ->
            i == 0 || i == states.lastIndex || item.jsonObject["s"] != states[i - 1].jsonObject["s"]
        }
        assertEquals(changes, thinned("binary_sensor.motion", states).toList())
    }

    @Test
    fun aPastOfWordsThatChangedTooOftenKeepsEachBurstAndTheCalmBetween() {
        val start = 1_700_000_000.0
        val states = List(168 * 30) { i -> state(if (i % 2 == 0) "on" else "off", start + i / 30 * 3600 + i % 30 * 2) }
        val kept = thinned("binary_sensor.motion", states)
        assertTrue(kept.size <= HomeReads.MOST_POINTS)
        assertEquals(states.first(), kept.first())
        assertEquals(states.last(), kept.last())
        val past = kept.map { it.jsonObject.getValue("lu").jsonPrimitive.double to it.jsonObject.getValue("s").jsonPrimitive.content }
        assertEquals(past.sortedBy { it.first }, past)
        for (hour in 0 until 168) {
            val from = start + hour * 3600
            assertTrue(past.any { (at, word) -> word == "on" && at >= from && at < from + 60 })
            assertEquals("off", past.last { it.first <= from + 1800 }.second)
        }
    }

    @Test
    fun aLongPastOfNumbersComesFromTheStatisticsAsMeansWithTheLowestAndTheHighestReading() {
        val statistics = HaJson.parseToJsonElement(
            """
            {"sensor.kettle":[{"start":1700000000000,"end":1700000300000,"mean":4.000000000000001,"min":1.5,"max":9},
                              {"start":1700000300000,"end":1700000600000,"mean":1200.5,"min":3,"max":2100},
                              {"start":1700000600000,"end":1700000900000,"mean":null},
                              {"start":1700000900000,"end":1700001200000,"mean":5,"min":2,"max":2000}],
             "sensor.energy":[{"start":1700000000000,"end":1700003600000,"state":1520.5}],
             "sensor.words":[]}
            """,
        ).jsonObject
        fun reading(value: Double, after: Int) = buildJsonObject {
            put("s", value)
            put("lu", 1_700_000_000.0 + after)
        }
        val kettle = listOf(reading(4.0, 0), reading(1.5, 150), reading(1200.5, 300), reading(2100.0, 450), reading(5.0, 900))
        assertEquals(
            mapOf("sensor.kettle" to JsonArray(kettle), "sensor.energy" to JsonArray(listOf(reading(1520.5, 0)))),
            HomeReads.statesOf(statistics),
        )
        assertEquals(emptyMap<String, JsonArray>(), HomeReads.statesOf(null))
    }

    /** What [ask] gets from a home that keeps statistics of two sensors, and the lists of IDs whose states it was asked for. */
    private fun <T> asked(ask: suspend (HaConnection) -> T): Pair<T, List<List<String>>> = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        FakeHomeAssistant().use { home ->
            home.on["recorder/statistics_during_period"] = { socket, message ->
                val row = """[{"start":1700000000000,"end":1700000300000,"mean":21,"min":20,"max":22}]"""
                socket.answer(message, """{"sensor.0":$row,"sensor.1":$row}""")
            }
            val states = CopyOnWriteArrayList<List<String>>()
            home.on["history/history_during_period"] = { socket, message ->
                val ids = message.getValue("entity_ids").jsonArray.map { it.jsonPrimitive.content }
                states += ids
                socket.answer(message, ids.joinToString(",", "{", "}") { """"$it":[{"s":"on","a":{"mode":"eco"},"lu":1700000000}]""" })
            }
            try {
                val connection = HaConnection(lazyOf(OkHttpClient()), scope, { listOf(home.base) }, { _, _ -> "valid" }, EntityStore())
                connection.start()
                withTimeout(20_000) { ask(connection) } to states
            } finally {
                scope.cancel()
            }
        }
    }

    @Test
    fun theDayOfManyEntitiesLeavesNoneOutAndUnpacksOnlyAFewAtATime() {
        val ids = List(30) { "sensor.$it" }
        val (past, asked) = asked { HomeReads.history(it, ids, hours = 24) }
        assertEquals(ids.toSet(), past.keys)
        assertEquals("numbers come from the statistics", ids.drop(2), asked.flatten())
        assertTrue("$asked", asked.all { it.size <= 4 })
        assertEquals("a few hours come as they were", ids, asked { HomeReads.history(it, ids, hours = 6) }.second.flatten())
    }

    @Test
    fun anAttributesPastLeavesNoneOutEither() {
        val ids = List(5) { "climate.$it" }
        val (past, asked) = asked { HomeReads.history(it, ids, hours = 24, attribute = "mode") }
        assertEquals(ids.toSet(), past.keys)
        assertEquals(List(5) { "eco" }, past.values.map { it.jsonArray.single().jsonObject.getValue("s").jsonPrimitive.content })
        assertTrue("$asked", asked.all { it.size <= 4 })
    }

    @Test
    fun aPastOfFarTooManyEntitiesIsRefused() {
        val (failure, asked) = asked { runCatching { HomeReads.history(it, List(1_000) { n -> "sensor.$n" }, hours = 24) }.exceptionOrNull() }
        assertEquals("invalid_format", (failure as? HaError)?.code)
        assertEquals(emptyList<List<String>>(), asked)
    }

    @Test
    fun anAttributesPastHoldsEachOfItsChangesInPlaceOfTheState() {
        fun heater(mode: String, action: String?, temperature: Double, at: Double, changed: Double? = null) = buildJsonObject {
            put("s", mode)
            put("a", buildJsonObject {
                if (action != null) put("hvac_action", action)
                put("current_temperature", temperature)
            })
            put("lu", at)
            if (changed != null) put("lc", changed)
        }
        val answer = past(
            "climate.bath",
            listOf(
                heater("heat", "idle", 19.5, 1.0),
                heater("heat", "idle", 19.7, 2.0),
                heater("heat", "heating", 19.7, 3.0),
                buildJsonObject {
                    put("s", "unavailable")
                    put("a", buildJsonObject {})
                    put("lu", 4.0)
                },
                heater("heat", "heating", 19.6, 5.0, changed = 4.5),
                heater("off", null, 19.6, 6.0),
            ),
        )
        val actions = HomeReads.pastOf("hvac_action", answer)
        assertEquals(
            past("climate.bath", listOf(state("idle", 1.0), state("heating", 3.0), state("unavailable", 4.0), state("heating", 5.0), state("unknown", 6.0))),
            actions,
        )
        val temperatures = HomeReads.pastOf("current_temperature", answer)["climate.bath"] as JsonArray
        assertEquals(listOf("19.5", "19.7", "unavailable", "19.6"), temperatures.map { it.jsonObject.getValue("s").jsonPrimitive.content })
    }
}
