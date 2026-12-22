package io.github.hazymorning.malu.ha

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/** An area of the home; [temperature] and [humidity] are the sensors Home Assistant names for it, if any. */
data class Area(val id: String, val name: String, val temperature: String?, val humidity: String?)

/**
 * The home's areas in Home Assistant's order and the area of each entity: its own, else its device's. Hidden entities
 * and those for configuration or diagnostics are [leftOut] but keep their area, as a group of hidden lamps stands where
 * they do.
 */
data class Rooms(
    val areas: List<Area> = emptyList(),
    val areaOf: Map<String, String> = emptyMap(),
    val leftOut: Set<String> = emptySet(),
    val deviceOf: Map<String, String> = emptyMap(),
    /** A speaker's own player to the Music Assistant player on its device, where the device has one of each. */
    val twins: Map<String, String> = emptyMap(),
) {
    companion object {
        val NONE = Rooms()

        fun of(areas: JsonElement?, devices: JsonElement?, entities: JsonElement?): Rooms {
            val known = (areas as? JsonArray).orEmpty().mapNotNull { element ->
                val area = element as? JsonObject ?: return@mapNotNull null
                val id = area.text("area_id") ?: return@mapNotNull null
                Area(id, area.text("name") ?: id, area.text("temperature_entity_id"), area.text("humidity_entity_id"))
            }
            val ids = known.mapTo(HashSet()) { it.id }
            val deviceArea = HashMap<String, String>()
            for (element in (devices as? JsonArray).orEmpty()) {
                val device = element as? JsonObject ?: continue
                val area = device.text("area_id")?.takeIf { it in ids } ?: continue
                deviceArea[device.text("id") ?: continue] = area
            }
            val areaOf = HashMap<String, String>()
            val leftOut = HashSet<String>()
            val deviceOf = HashMap<String, String>()
            val assistant = HashSet<String>()
            for (element in ((entities as? JsonObject)?.get("entities") as? JsonArray).orEmpty()) {
                val entry = element as? JsonObject ?: continue
                val id = entry.text("ei") ?: continue
                val device = entry.text("di")
                if (device != null) deviceOf[id] = device
                if (entry.text("pl") == MUSIC_ASSISTANT) assistant += id
                val hidden = (entry["hb"] as? JsonPrimitive)?.booleanOrNull == true
                val category = entry["ec"].let { it != null && it !is JsonNull }
                if (hidden || category) leftOut += id
                areaOf[id] = entry.text("ai")?.takeIf { it in ids } ?: device?.let(deviceArea::get) ?: continue
            }
            val players = deviceOf.keys.filter { it.startsWith("media_player.") }.groupBy(deviceOf::getValue).values
            val twins = players.mapNotNull { onDevice ->
                val (theirs, own) = onDevice.partition { it in assistant }
                if (theirs.size == 1 && own.size == 1) own.single() to theirs.single() else null
            }.toMap()
            return Rooms(known, areaOf, leftOut, deviceOf, twins)
        }

        private const val MUSIC_ASSISTANT = "music_assistant"
    }
}

/** The field [key] as text; null where it is missing, empty or not a single value. */
internal fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
