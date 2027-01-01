package io.github.hazymorning.malu.ha

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant

private val NoAttributes = JsonObject(emptyMap())

@Serializable
data class EntityState(
    @SerialName("entity_id") val entityId: String,
    val state: String,
    val attributes: JsonObject = NoAttributes,
    @SerialName("last_changed") val lastChanged: String? = null,
    @SerialName("last_updated") val lastUpdated: String? = null,
) {
    val domain: String get() = entityId.substringBefore('.')
    val friendlyName: String get() = attribute("friendly_name") ?: entityId

    fun attribute(name: String): String? = attributes[name].asText()

    /** What the phone may keep for the next start: no whereabouts and no tokens; the addresses of covers stay without theirs. */
    fun forStorage(): EntityState {
        if (attributes.none { (name, value) -> hidden(name, value) }) return this
        // Beside an address, the attributes may name the place in other ways, so only describing ones stay.
        val address = givesAddress()
        fun kept(name: String, value: JsonElement): JsonElement = when {
            address && name !in DESCRIBING -> JsonNull
            name in PICTURES && isCover(value.asText()) -> JsonPrimitive(withoutToken(value.asText()!!))
            hidden(name, value) -> JsonNull
            else -> value
        }
        return copy(
            state = if (address) "" else state,
            attributes = JsonObject(attributes.mapValues { (name, value) -> kept(name, value) }),
        )
    }

    /** What the stored catalog keeps: what the entity is and can do, never a value or a time. */
    fun forCatalog(): EntityState = copy(
        state = when {
            state == UNAVAILABLE || state == UNKNOWN -> state
            domain in PLACES || givesAddress() -> ""
            // A sensor's text may name the Wi-Fi a phone is on.
            domain == "sensor" && state.toDoubleOrNull() == null -> ""
            else -> state
        },
        attributes = JsonObject(attributes.mapValues { (name, value) -> if (name in DESCRIBING) value else JsonNull }),
        lastChanged = null,
        lastUpdated = null,
    )

    private fun hidden(name: String, value: JsonElement): Boolean =
        spelled(name) in WHEREABOUTS || name == TOKEN ||
            name in PICTURES && value.asText()?.contains("token=") == true

    /** A sensor with parts of an address, such as a phone's geocoded location, gives the whole address as its state. */
    private fun givesAddress(): Boolean = attributes.keys.any { spelled(it) in ADDRESS }
}

private val WHEREABOUTS = setOf(
    "latitude", "longitude", "gps_accuracy", "altitude", "vertical_accuracy", "course", "speed", "location", "name",
    "address", "street", "city", "country", "locality", "sub_locality", "thoroughfare", "sub_thoroughfare", "premises",
    "postal_code", "administrative_area", "sub_administrative_area", "iso_country_code", "areas_of_interest",
    "inland_water", "ocean",
)

private val ADDRESS = setOf(
    "thoroughfare", "sub_thoroughfare", "premises", "postal_code", "sub_locality", "administrative_area",
    "sub_administrative_area", "iso_country_code", "areas_of_interest", "inland_water", "ocean",
)

private val PLACES = setOf("person", "device_tracker", "zone")

internal const val UNAVAILABLE = "unavailable"
internal const val UNKNOWN = "unknown"

/** What completion, the examples and the message for an AI read. */
private val DESCRIBING = setOf(
    "entity_id", "friendly_name", "device_class", "unit_of_measurement", "supported_features", "supported_color_modes",
    "options", "source_list", "hvac_modes", "operation_list",
)

private const val TOKEN = "access_token"

/** Pictures served through Home Assistant carry a token in their address. */
internal val PICTURES = setOf("entity_picture_local", "entity_picture")
private val TOKEN_IN_ADDRESS = Regex("([?&])token=[^&#]*(&?)")

/** What a player shows, in an address that names it by what it is. */
internal fun isCover(address: String?): Boolean = address != null && address.startsWith(COVERS) && "cache=" in address

/** What names a cover, but does not open it. */
internal fun withoutToken(address: String): String =
    address.replace(TOKEN_IN_ADDRESS) { if (it.groupValues[2].isEmpty()) "" else it.groupValues[1] }

internal const val COVERS = "/api/media_player_proxy/"

/** An attribute's name as the Android app writes it; the iOS app writes some with capitals and spaces. */
private fun spelled(name: String) = name.lowercase().replace(' ', '_')

/** Home Assistant's own rule for entity IDs; it refuses a whole subscription for one ID that breaks it. */
val EntityIdPattern = Regex("^(?!.+__)(?!_)[0-9a-z_]+(?<!_)\\.(?!_)[0-9a-z_]+(?<!_)$")

/**
 * Applies the compact messages of Home Assistant's `subscribe_entities`: `a` adds whole entities, `c` changes
 * parts of them (`+` sets, `-` removes attributes) and `r` removes them.
 */
internal object CompactStates {
    fun added(id: String, compact: JsonObject): EntityState {
        val changed = timestamp(compact["lc"])
        return EntityState(
            entityId = id,
            state = compact["s"].asText() ?: UNKNOWN,
            attributes = compact["a"] as? JsonObject ?: NoAttributes,
            lastChanged = changed,
            lastUpdated = timestamp(compact["lu"]) ?: changed,
        )
    }

    fun changed(old: EntityState, diff: JsonObject): EntityState {
        var next = old
        val plus = diff["+"] as? JsonObject
        val minus = diff["-"] as? JsonObject
        if (plus != null) {
            plus["s"].asText()?.let { next = next.copy(state = it) }
            val changedAt = timestamp(plus["lc"])
            if (changedAt != null) next = next.copy(lastChanged = changedAt, lastUpdated = changedAt)
            else timestamp(plus["lu"])?.let { next = next.copy(lastUpdated = it) }
            (plus["a"] as? JsonObject)?.let { next = next.copy(attributes = JsonObject(next.attributes + it)) }
        }
        val removed = minus?.texts("a").orEmpty()
        return if (removed.isEmpty()) next else next.copy(attributes = JsonObject(next.attributes - removed.toSet()))
    }

    private fun timestamp(value: JsonElement?): String? =
        value.asNumber()?.let { seconds -> Instant.ofEpochMilli((seconds * 1000).toLong()).toString() }
}
