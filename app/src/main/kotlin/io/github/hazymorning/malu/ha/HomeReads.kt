package io.github.hazymorning.malu.ha

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.math.MathContext
import java.time.Instant
import java.time.temporal.ChronoUnit

/** What the app and its pages read from Home Assistant beyond the states they follow; none of it changes the home. */
object HomeReads {
    private const val MOST_ENTITIES = 100
    private const val MOST_HOURS = 168
    private const val MOST_ATTRIBUTE_HOURS = 48

    /** Up to this span a page gets every state; beyond it, numbers come from the statistics that Home Assistant keeps. */
    private const val RAW_HOURS = 6
    private const val FIVE_MINUTE_HOURS = 72

    /** How many entities' states are unpacked at a time: the day of one that reports every second takes 40 MB. */
    private const val AT_ONCE = 4
    private const val HISTORY_TIMEOUT = 60_000L

    /** The most states a page receives for one entity; a longer past comes thinned, so that a chart keeps its shape. */
    const val MOST_POINTS = 1500

    /** The home's name and the addresses Home Assistant gives for itself. */
    data class Config(val name: String?, val internalUrl: String?, val externalUrl: String?)

    /** Home Assistant's configuration; null without a connection. */
    suspend fun config(connection: HaConnection): Config? {
        val config = try {
            connection.request(buildJsonObject { put("type", "get_config") }) as? JsonObject
        } catch (e: IOException) {
            null
        } catch (e: HaError) {
            null
        } ?: return null
        return Config(config.text("location_name"), config.text("internal_url"), config.text("external_url"))
    }

    suspend fun areas(connection: HaConnection): JsonElement? =
        connection.request(buildJsonObject { put("type", "config/area_registry/list") })

    suspend fun rooms(connection: HaConnection): Rooms = try {
        Rooms.of(
            areas(connection),
            connection.request(buildJsonObject { put("type", "config/device_registry/list") }),
            connection.request(buildJsonObject { put("type", "config/entity_registry/list_for_display") }),
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Rooms.NONE
    }

    /** The past of [ids] over the last [hours]: their states, or one [attribute] such as `hvac_action` in their place. */
    suspend fun history(connection: HaConnection, ids: List<String>, hours: Int, attribute: String? = null): JsonObject {
        if (ids.size > MOST_ENTITIES) throw HaError("invalid_format", "The past of more than $MOST_ENTITIES entities")
        val span = hours.coerceIn(1, if (attribute == null) MOST_HOURS else MOST_ATTRIBUTE_HOURS)
        val end = Instant.now()
        val start = end.minus(span.toLong(), ChronoUnit.HOURS)
        val past = HashMap<String, JsonElement>()
        if (attribute == null && span > RAW_HOURS) past += statesOf(statistics(connection, ids, start, end, span))
        for (some in ids.filter { it !in past }.chunked(AT_ONCE)) {
            val states = states(connection, some, start, end, attributes = attribute != null) as? JsonObject ?: continue
            past += withContext(Dispatchers.Default) { thin(if (attribute == null) states else pastOf(attribute, states)) }
        }
        return JsonObject(past)
    }

    private suspend fun states(connection: HaConnection, ids: List<String>, start: Instant, end: Instant, attributes: Boolean) =
        connection.request(
            buildJsonObject {
                put("type", "history/history_during_period")
                put("start_time", start.toString())
                put("end_time", end.toString())
                putJsonArray("entity_ids") { ids.forEach { add(it) } }
                put("include_start_time_state", true)
                put("significant_changes_only", false)
                put("minimal_response", !attributes)
                put("no_attributes", !attributes)
            },
            HISTORY_TIMEOUT,
        )

    private suspend fun statistics(connection: HaConnection, ids: List<String>, start: Instant, end: Instant, span: Int) =
        connection.request(
            buildJsonObject {
                put("type", "recorder/statistics_during_period")
                put("start_time", start.toString())
                put("end_time", end.toString())
                putJsonArray("statistic_ids") { ids.forEach { add(it) } }
                put("period", if (span <= FIVE_MINUTE_HOURS) "5minute" else "hour")
                putJsonArray("types") { add("mean"); add("min"); add("max"); add("state") }
            },
            HISTORY_TIMEOUT,
        ) as? JsonObject

    /**
     * The statistics of each entity as states: the mean of each period, or a meter's reading, and among them the lowest
     * and the highest reading of all, which a mean would swallow. An entity without numbers has no statistics and is
     * left out.
     */
    fun statesOf(statistics: JsonObject?): Map<String, JsonArray> = statistics.orEmpty().mapNotNull { (id, rows) ->
        val periods = (rows as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
        // What the periods say in a field, each with the time a share of the way through it.
        fun readings(field: String, share: Double) = periods.mapNotNull { period ->
            val (start, end, value) = listOf("start", "end", field).map { (period[it] as? JsonPrimitive)?.doubleOrNull }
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

    /** Each entity's past of [attribute] as if it were the state, one entry for each time it changed. */
    fun pastOf(attribute: String, past: JsonObject): JsonObject = JsonObject(
        past.mapValues { (_, states) ->
            if (states !is JsonArray) return@mapValues states
            var last: String? = null
            JsonArray(
                states.mapNotNull { item ->
                    val state = item as? JsonObject ?: return@mapNotNull null
                    val value = (state["a"] as? JsonObject)?.get(attribute)?.let(::said)
                        ?: if (word(state) == UNAVAILABLE) UNAVAILABLE else UNKNOWN
                    if (value == last) return@mapNotNull null
                    last = value
                    buildJsonObject {
                        put("s", value)
                        (state["lu"] ?: state["lc"])?.let { put("lu", it) }
                    }
                },
            )
        },
    )

    fun thin(past: JsonObject): JsonObject =
        JsonObject(past.mapValues { (_, states) -> if (states is JsonArray && states.size > MOST_POINTS) thinned(states) else states })

    private fun thinned(states: JsonArray): JsonArray {
        val last = states.lastIndex
        val words = states.map(::word)
        val values = words.map { it?.toDoubleOrNull()?.takeIf(Double::isFinite) }
        val said = words.count { it != UNAVAILABLE && it != UNKNOWN }
        val numbers = values.count { it != null }.let { it > 0 && it * 2 >= said }
        val marked = BooleanArray(states.size) { i ->
            i in 1 until last && if (numbers) (values[i] == null) != (values[i - 1] == null) else words[i] != words[i - 1]
        }
        val marks = marked.count { it }
        val room = MOST_POINTS - 2
        // Each stretch keeps its first and last mark, and for numbers its lowest and highest value as well; every
        // mark fits only where it leaves numbers at least a quarter of the room in stretches.
        val leastStretches = room / 4
        val everyMark = marks <= if (numbers) room - 2 * leastStretches else room
        val stretches = when {
            !numbers -> room / 2
            everyMark -> (room - marks) / 2
            else -> leastStretches
        }
        val times = states.map(::time).takeIf { list -> list.all { it != null } }?.map { it!! }
        val start = times?.first() ?: 0.0
        val length = times?.let { it.last() - start }?.takeIf { it > 0 }
        val stretchOf = { i: Int ->
            val share = if (times != null && length != null) (times[i] - start) / length else i.toDouble() / last
            (share * stretches).toInt().coerceIn(0, stretches - 1)
        }
        val keep = BooleanArray(states.size)
        keep[0] = true
        keep[last] = true
        fun keepBest(counts: (Int) -> Boolean, better: (Int, Int) -> Boolean) {
            val best = IntArray(stretches) { -1 }
            for (i in 1 until last) {
                if (!counts(i)) continue
                val stretch = stretchOf(i)
                if (best[stretch] < 0 || better(i, best[stretch])) best[stretch] = i
            }
            best.forEach { if (it >= 0) keep[it] = true }
        }
        fun keepFirst(counts: (Int) -> Boolean) = keepBest(counts) { _, _ -> false }
        fun keepLast(counts: (Int) -> Boolean) = keepBest(counts) { _, _ -> true }
        if (everyMark) {
            for (i in 1 until last) if (marked[i]) keep[i] = true
        } else {
            keepFirst { marked[it] }
            keepLast { marked[it] }
        }
        if (numbers) {
            keepBest({ values[it] != null }) { i, best -> values[i]!! < values[best]!! }
            keepBest({ values[it] != null }) { i, best -> values[i]!! > values[best]!! }
        }
        return JsonArray(states.filterIndexed { i, _ -> keep[i] })
    }

    private fun word(item: JsonElement): String? = ((item as? JsonObject)?.let { it["s"] ?: it["state"] } as? JsonPrimitive)?.contentOrNull

    /** An attribute's value as a page reads it in place of a state; a list or a map comes as its JSON. */
    private fun said(value: JsonElement): String? = when (value) {
        JsonNull -> null
        is JsonPrimitive -> value.content
        else -> value.toString()
    }

    private fun time(item: JsonElement): Double? = ((item as? JsonObject)?.let { it["lu"] ?: it["lc"] } as? JsonPrimitive)?.doubleOrNull

    /**
     * The settings for each entity that a scene made in Home Assistant's editor keeps; null for a scene written in
     * YAML, for which Home Assistant has none to give.
     */
    suspend fun scene(http: OkHttpClient, base: HttpUrl, token: String, configId: String): JsonObject? {
        val url = base.newBuilder().addPathSegments("api/config/scene/config").addPathSegment(configId).build()
        val request = Request.Builder().url(url).header("Authorization", "Bearer $token").build()
        http.newCall(request).await().use { response ->
            // Home Assistant gives scenes only to administrators.
            if (response.code == 401) throw HaError("unauthorized", "Unauthorized")
            if (response.code == 404) return null
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val config = HaJson.parseToJsonElement(response.body.string()) as? JsonObject ?: return null
            return config["entities"] as? JsonObject
        }
    }
}
