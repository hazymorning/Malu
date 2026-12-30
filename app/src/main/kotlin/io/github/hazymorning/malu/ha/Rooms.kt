package io.github.hazymorning.malu.ha

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject

/** [temperature] and [humidity] are the sensors Home Assistant names for the area. */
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
    /** The integration of each entity, such as `roku`. */
    val platformOf: Map<String, String> = emptyMap(),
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
            val platformOf = HashMap<String, String>()
            for (element in ((entities as? JsonObject)?.get("entities") as? JsonArray).orEmpty()) {
                val entry = element as? JsonObject ?: continue
                val id = entry.text("ei") ?: continue
                val device = entry.text("di")
                if (device != null) deviceOf[id] = device
                entry.text("pl")?.let { platformOf[id] = it }
                val category = entry["ec"].let { it != null && it !is JsonNull }
                if (entry.flag("hb") || category) leftOut += id
                areaOf[id] = entry.text("ai")?.takeIf { it in ids } ?: device?.let(deviceArea::get) ?: continue
            }
            val players = deviceOf.keys.filter { it.startsWith("media_player.") }.groupBy(deviceOf::getValue).values
            val twins = players.mapNotNull { onDevice ->
                val (theirs, own) = onDevice.partition { platformOf[it] == MUSIC_ASSISTANT }
                if (theirs.size == 1 && own.size == 1) own.single() to theirs.single() else null
            }.toMap()
            return Rooms(known, areaOf, leftOut, deviceOf, platformOf, twins)
        }

        private const val MUSIC_ASSISTANT = "music_assistant"
    }
}
