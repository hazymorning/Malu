package io.github.hazymorning.malu.ha

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

internal fun entity(id: String, state: String, vararg attributes: Pair<String, Any?>) =
    EntityState(id, state, JsonObject(attributes.associate { (name, value) -> name to json(value) }))

internal fun entity(id: String, state: String, attributes: String) = EntityState(id, state, HaJson.parseToJsonElement(attributes).jsonObject)

internal fun json(value: Any?): JsonElement = when (value) {
    null -> JsonNull
    is String -> JsonPrimitive(value)
    is Number -> JsonPrimitive(value)
    is Boolean -> JsonPrimitive(value)
    is List<*> -> JsonArray(value.map(::json))
    else -> error("no JSON for $value")
}

internal fun entry(
    id: String,
    area: String? = null,
    device: String? = null,
    category: Int? = null,
    hidden: Boolean = false,
    platform: String = "demo",
) = buildJsonObject {
    put("ei", id)
    put("pl", platform)
    if (area != null) put("ai", area)
    if (device != null) put("di", device)
    if (category != null) put("ec", category)
    if (hidden) put("hb", true)
}
