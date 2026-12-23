package io.github.hazymorning.malu.ha

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.math.MathContext

/** The past of entities, in one form and no longer than a chart needs. */
object EntityHistory {
    const val MAX_POINTS = 1500

    /**
     * The mean of each period, or a meter's reading, and among them the lowest and the highest reading of all, which
     * a mean would swallow. An entity without numbers has no statistics and is left out.
     */
    fun fromStatistics(statistics: JsonObject?): Map<String, JsonArray> = statistics.orEmpty().mapNotNull { (id, rows) ->
        val periods = (rows as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
        fun readings(field: String, share: Double) = periods.mapNotNull { period ->
            val (start, end, value) = listOf("start", "end", field).map { period[it].asNumber() }
            if (start == null || end == null || value == null) null else start + (end - start) * share to value
        }
        val means = readings("mean", 0.0).ifEmpty { readings("state", 0.0) }.ifEmpty { return@mapNotNull null }
        val lowest = readings("min", 0.5).minByOrNull { it.second }
        val highest = readings("max", 0.5).maxByOrNull { it.second }
        val states = (means + listOfNotNull(lowest, highest)).sortedBy { it.first }.map { (at, value) ->
            buildJsonObject {
                // The mean of a reading that never changed comes as 15.600000000000001.
                put("s", value.toBigDecimal(MathContext(12)).toDouble())
                put("lu", at / 1000)
            }
        }
        id to JsonArray(states)
    }.toMap()

    fun ofAttribute(attribute: String, past: JsonObject): JsonObject = JsonObject(
        past.mapValues { (_, states) ->
            if (states !is JsonArray) return@mapValues states
            var last: String? = null
            JsonArray(
                states.mapNotNull { item ->
                    val state = item as? JsonObject ?: return@mapNotNull null
                    val value = (state["a"] as? JsonObject)?.get(attribute)?.let(::textOf)
                        ?: if (stateOf(state) == UNAVAILABLE) UNAVAILABLE else UNKNOWN
                    if (value == last) return@mapNotNull null
                    last = value
                    buildJsonObject {
                        put("s", value)
                        state["lu"]?.let { put("lu", it) }
                    }
                },
            )
        },
    )

    fun thin(past: JsonObject): JsonObject =
        JsonObject(past.mapValues { (_, states) -> if (states is JsonArray && states.size > MAX_POINTS) thinned(states) else states })

    /**
     * Every change between two words, or between a number and a word, is kept while that leaves numbers at least half of
     * the room; beyond that, each stretch of the time keeps its first and its last. Of numbers, each stretch also keeps
     * the lowest and the highest.
     */
    private fun thinned(states: JsonArray): JsonArray {
        val last = states.lastIndex
        val texts = states.map(::stateOf)
        val values = texts.map { it?.toDoubleOrNull()?.takeIf(Double::isFinite) }
        val known = texts.count { it != UNAVAILABLE && it != UNKNOWN }
        val isNumeric = values.count { it != null }.let { it > 0 && it * 2 >= known }
        fun isChange(i: Int) = if (isNumeric) (values[i] == null) != (values[i - 1] == null) else texts[i] != texts[i - 1]
        val changes = (1 until last).count(::isChange)

        val room = MAX_POINTS - 2
        val leastStretches = room / 4
        val keepsEveryChange = changes <= if (isNumeric) room - 2 * leastStretches else room
        val stretches = when {
            !isNumeric -> room / 2
            keepsEveryChange -> (room - changes) / 2
            else -> leastStretches
        }
        val times = states.mapNotNull(::timeOf).takeIf { it.size == states.size && it.last() > it.first() } ?: states.indices.map(Int::toDouble)
        fun stretchOf(i: Int) = ((times[i] - times.first()) / (times.last() - times.first()) * stretches).toInt().coerceIn(0, stretches - 1)

        val kept = sortedSetOf(0, last)
        for (stretch in (1 until last).groupBy(::stretchOf).values) {
            val changed = stretch.filter(::isChange)
            kept += if (keepsEveryChange) changed else listOfNotNull(changed.firstOrNull(), changed.lastOrNull())
            val withValue = stretch.filter { isNumeric && values[it] != null }
            kept += listOfNotNull(withValue.minByOrNull { values[it]!! }, withValue.maxByOrNull { values[it]!! })
        }
        return JsonArray(kept.map(states::get))
    }

    private fun stateOf(item: JsonElement): String? = (item as? JsonObject)?.get("s").asText()

    private fun textOf(value: JsonElement): String? = when (value) {
        JsonNull -> null
        is JsonPrimitive -> value.content
        else -> value.toString()
    }

    private fun timeOf(item: JsonElement): Double? = (item as? JsonObject)?.get("lu").asNumber()
}
