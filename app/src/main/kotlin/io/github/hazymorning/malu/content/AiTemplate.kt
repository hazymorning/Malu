package io.github.hazymorning.malu.content

import android.content.Context
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.data.Catalog
import io.github.hazymorning.malu.data.FontFile
import io.github.hazymorning.malu.ha.EntityState
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** The format rules and the user's entities, as a prompt for an AI assistant that writes modules. */
object AiTemplate {
    private const val MAX_ATTRIBUTES = 12
    private const val MAX_NAME = 80
    private const val MAX_CHOICES = 12
    private const val MAX_CHOICE = 40
    private const val MAX_UNIT = 16

    private const val MAX_LENGTH = 200_000
    private const val NOTE_ROOM = 200

    fun build(context: Context, catalog: Catalog?, fonts: List<FontFile>): String {
        val rules = context.resources.openRawResource(R.raw.ai_template).use { it.readBytes().decodeToString() }
        val none = context.getString(R.string.template_unknown)
        val domains = catalog?.domains.orEmpty() + setOf("homeassistant", "notify", "scene", "script")
        val actions = catalog?.actions?.filter { it.id.substringBefore('.') in domains }?.takeIf { it.isNotEmpty() }
            ?.joinToString("\n") { action ->
                val fields = action.fields.filter { IDENTIFIER.matches(it) }
                if (fields.isEmpty()) "- ${action.id}" else "- ${action.id} (${fields.joinToString(", ")})"
            } ?: none
        val all = catalog?.entities.orEmpty()
        val words = Words(
            number = context.getString(R.string.template_states_number),
            numberIn = { unit -> context.getString(R.string.template_states_number_in, unit) },
            time = context.getString(R.string.template_states_time),
            text = context.getString(R.string.template_states_text),
        )
        val entities = if (all.isEmpty()) {
            none
        } else {
            // When the list is too long, attribute names are dropped first, then the entities that do not fit.
            val room = MAX_LENGTH - rules.length - actions.length - NOTE_ROOM
            val detailed = all.map { line(it, words, attributes = true) }
            val lines = if (detailed.sumOf { it.length + 1 } <= room) {
                detailed
            } else {
                all.map { line(it, words, attributes = false) }
            }
            val kept = mutableListOf<String>()
            var used = 0
            for (line in lines) {
                if (used + line.length + 1 > room) break
                kept += line
                used += line.length + 1
            }
            val left = lines.size - kept.size
            if (left > 0) kept += context.resources.getQuantityString(R.plurals.template_more_entities, left, left)
            kept.joinToString("\n")
        }
        val families = fonts.groupBy { it.family }.entries.joinToString(", ") { (family, faces) ->
            plain(family, MAX_NAME) + faces.joinToString(", ", " (", ")") { (if (it.variable) "1-1000" else "${it.weight}") + if (it.italic) " italic" else "" }
        }.ifEmpty { context.getString(R.string.template_no_fonts) }
        return fill(rules, entities, actions, families)
    }

    internal fun fill(rules: String, entities: String, actions: String, fonts: String): String =
        SLOT.replace(rules) { slot ->
            when (slot.groupValues[1]) {
                "entities" -> entities
                "actions" -> actions
                else -> fonts
            }
        }

    internal fun line(entity: EntityState, words: Words, attributes: Boolean): String = buildString {
        append("- ").append(entity.entityId).append(" | ").append(plain(entity.friendlyName, MAX_NAME))
        append(" | ").append(states(entity, words))
        val names = if (attributes) {
            entity.attributes.keys.filter { it != "friendly_name" && IDENTIFIER.matches(it) }.take(MAX_ATTRIBUTES)
        } else {
            emptyList()
        }
        if (names.isNotEmpty()) append(" | ").append(names.joinToString(", "))
    }

    internal class Words(val number: String, val numberIn: (String) -> String, val time: String, val text: String)

    /**
     * The states an entity can take, never the one it is in: who is home, which door is unlocked or what a sensor reads
     * right now is none of the assistant's business.
     */
    internal fun states(entity: EntityState, words: Words): String {
        val choices = CHOICES[entity.domain]?.let { entity.attributes[it] as? JsonArray }.orEmpty()
            .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.let { choice -> plain(choice, MAX_CHOICE) } }
            .filter { it.isNotEmpty() }
        val unit = entity.attribute("unit_of_measurement")?.let { plain(it, MAX_UNIT) }?.takeIf { it.isNotEmpty() }
        val type = entity.attribute("device_class")
        return when {
            entity.domain in SWITCHES -> "on, off"
            choices.isNotEmpty() -> {
                val shown = choices.take(MAX_CHOICES).joinToString(", ")
                if (choices.size > MAX_CHOICES) "$shown, …" else shown
            }
            entity.domain in FIXED -> FIXED.getValue(entity.domain)
            entity.domain in MOMENTS || type == "timestamp" || type == "date" -> words.time
            unit != null -> words.numberIn(unit)
            entity.domain in NUMBERS || entity.state.toDoubleOrNull() != null -> words.number
            else -> words.text
        }
    }

    internal fun plain(text: String, most: Int): String {
        val line = text.replace(INVISIBLE, "").replace(BREAKS, " ").replace('|', '/').replace('`', '\'')
            .replace(BRACES, "{ ").replace(SPACES, " ").trim()
        return if (line.length <= most) line else line.take(most - 1).trimEnd() + "…"
    }

    private val SWITCHES = setOf(
        "automation", "binary_sensor", "calendar", "fan", "humidifier", "input_boolean", "light", "remote", "schedule",
        "script", "siren", "switch", "update",
    )
    private val CHOICES = mapOf(
        "climate" to "hvac_modes",
        "input_select" to "options",
        "select" to "options",
        "sensor" to "options",
        "water_heater" to "operation_list",
    )

    // The states Home Assistant defines for these domains; a person or tracker may also be in a zone of its own name.
    private val FIXED = mapOf(
        "alarm_control_panel" to "disarmed, armed_home, armed_away, armed_night, armed_vacation, " +
            "armed_custom_bypass, arming, disarming, pending, triggered",
        "camera" to "idle, recording, streaming",
        "cover" to "open, closed, opening, closing",
        "device_tracker" to "home, not_home, …",
        "lawn_mower" to "mowing, docked, paused, returning, error",
        "lock" to "locked, unlocked, locking, unlocking, open, opening, jammed",
        "media_player" to "off, on, idle, playing, paused, standby, buffering",
        "person" to "home, not_home, …",
        "sun" to "above_horizon, below_horizon",
        "timer" to "idle, active, paused",
        "vacuum" to "cleaning, docked, returning, idle, paused, error",
        "valve" to "open, closed, opening, closing",
        "weather" to "sunny, clear-night, partlycloudy, cloudy, fog, rainy, pouring, snowy, snowy-rainy, hail, " +
            "lightning, lightning-rainy, windy, windy-variant, exceptional",
    )
    private val MOMENTS = setOf(
        "button", "date", "datetime", "event", "image", "input_button", "input_datetime", "notify", "scene", "time",
    )
    private val NUMBERS = setOf("counter", "input_number", "number", "todo", "zone")

    private val IDENTIFIER = Regex("[a-z0-9_]+")
    private val INVISIBLE = Regex("\\p{Cf}")
    private val BREAKS = Regex("[\\p{Cc}\\p{Zl}\\p{Zp}]")
    private val BRACES = Regex("\\{(?=\\{)")
    private val SPACES = Regex("\\s+")
    private val SLOT = Regex("\\[\\[(entities|actions|fonts)]]")
}
