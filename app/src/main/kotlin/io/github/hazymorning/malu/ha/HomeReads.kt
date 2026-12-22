package io.github.hazymorning.malu.ha

import io.github.hazymorning.malu.util.attempt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.time.Instant
import java.time.temporal.ChronoUnit

object HomeReads {
    private const val MAX_ENTITIES = 100
    private const val MAX_HOURS = 168
    private const val MAX_ATTRIBUTE_HOURS = 48

    /** Up to this span a page gets every state; beyond it, numbers come from the statistics that Home Assistant keeps. */
    private const val RAW_HOURS = 6
    private const val FIVE_MINUTE_HOURS = 72

    /** How many entities' states are unpacked at a time: the day of one that reports every second takes 40 MB. */
    private const val ENTITIES_AT_ONCE = 4
    private const val HISTORY_TIMEOUT = 60_000L
    private const val SCENE_LIMIT = 4L * 1024 * 1024

    data class Config(val name: String?, val internalUrl: String?, val externalUrl: String?)

    suspend fun config(connection: HaConnection): Config? {
        val config = attempt { connection.request(command("get_config")) }.getOrNull() as? JsonObject ?: return null
        return Config(config.text("location_name"), config.text("internal_url"), config.text("external_url"))
    }

    suspend fun areas(connection: HaConnection): JsonElement? = connection.request(command("config/area_registry/list"))

    suspend fun rooms(connection: HaConnection): Rooms = attempt {
        Rooms.of(
            areas(connection),
            connection.request(command("config/device_registry/list")),
            connection.request(command("config/entity_registry/list_for_display")),
        )
    }.getOrDefault(Rooms.NONE)

    suspend fun history(connection: HaConnection, ids: List<String>, hours: Int, attribute: String? = null): JsonObject {
        if (ids.size > MAX_ENTITIES) throw HaError("invalid_format", "The past of more than $MAX_ENTITIES entities")
        val span = hours.coerceIn(1, if (attribute == null) MAX_HOURS else MAX_ATTRIBUTE_HOURS)
        val end = Instant.now()
        val start = end.minus(span.toLong(), ChronoUnit.HOURS)
        val past = HashMap<String, JsonElement>()
        if (attribute == null && span > RAW_HOURS) past += EntityHistory.fromStatistics(statistics(connection, ids, start, end, span))
        for (chunk in ids.filter { it !in past }.chunked(ENTITIES_AT_ONCE)) {
            val states = states(connection, chunk, start, end, attributes = attribute != null) as? JsonObject ?: continue
            past += withContext(Dispatchers.Default) { EntityHistory.thin(if (attribute == null) states else EntityHistory.ofAttribute(attribute, states)) }
        }
        return JsonObject(past)
    }

    private suspend fun states(connection: HaConnection, ids: List<String>, start: Instant, end: Instant, attributes: Boolean) =
        connection.request(
            command("history/history_during_period") {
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
            command("recorder/statistics_during_period") {
                put("start_time", start.toString())
                put("end_time", end.toString())
                putJsonArray("statistic_ids") { ids.forEach { add(it) } }
                put("period", if (span <= FIVE_MINUTE_HOURS) "5minute" else "hour")
                putJsonArray("types") { add("mean"); add("min"); add("max"); add("state") }
            },
            HISTORY_TIMEOUT,
        ) as? JsonObject

    /** Null for a scene written in YAML, of which Home Assistant gives no settings. */
    suspend fun scene(http: OkHttpClient, base: HttpUrl, token: String, configId: String): JsonObject? {
        val url = base.newBuilder().addPathSegments("api/config/scene/config").addPathSegment(configId).build()
        val request = Request.Builder().url(url).header("Authorization", "Bearer $token").build()
        return http.newCall(request).await { response ->
            when {
                // Home Assistant gives scenes only to administrators.
                response.code == 401 -> throw HaError("unauthorized", "Unauthorized")
                response.code == 404 -> null
                !response.isSuccessful -> throw IOException("HTTP ${response.code}")
                else -> (HaJson.parseToJsonElement(response.body.text(SCENE_LIMIT)) as? JsonObject)?.get("entities") as? JsonObject
            }
        }
    }
}
