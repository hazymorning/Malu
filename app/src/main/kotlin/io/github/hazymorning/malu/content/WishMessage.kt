package io.github.hazymorning.malu.content

import android.content.Context
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.content.Cards.isOpening
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.Catalog
import io.github.hazymorning.malu.data.FontFile
import io.github.hazymorning.malu.data.Library
import io.github.hazymorning.malu.data.Wish
import io.github.hazymorning.malu.ha.EntityState
import io.github.hazymorning.malu.ha.Rooms
import io.github.hazymorning.malu.ha.texts
import io.github.hazymorning.malu.util.onOneLine
import io.github.hazymorning.malu.util.shortened
import kotlin.math.abs

/**
 * What an AI gets to read for a wish, all in one message, as Malu itself has none: the wish, how things for Malu are written,
 * the home's devices and what the dashboard holds so far.
 */
class WishMessage(private val frame: String, private val texts: Cards.Texts) {
    constructor(context: Context) :
        this(context.resources.openRawResource(R.raw.wish).use { it.readBytes().decodeToString() }, Cards.Texts(context))

    fun text(wish: Wish, library: Library, catalog: Catalog?, rooms: Rooms, fonts: List<FontFile>): String {
        val now = now(wish, library)
        val room = MOST - frame.length - now.length - 2 * wish.text.length
        val devices = listOfNotNull(devices(catalog?.entities.orEmpty(), rooms, wish.text, now, room.coerceAtLeast(LEAST_DEVICES)), fonts(fonts))
        // All at once, so that what a device or a card is called never counts as a slot.
        return SLOT.replace(frame) { slot ->
            when (slot.groupValues[1]) {
                "wish" -> wish.text
                "symbols" -> symbols(library)
                "devices" -> devices.joinToString("\n\n")
                else -> now
            }
        }
    }

    /** Whether [text] is such a message itself, copied back from the chat, and no answer to it. */
    fun isOne(text: String): Boolean = text.trimStart().startsWith(frame.substringBefore('\n'))

    private fun symbols(library: Library): String {
        val sprites = library.blocks.filter { it.kind == BlockKind.MODULE && it.enabled && MaluStyle.isSprite(it.content) }.map { it.content }
        return sprites.ifEmpty { listOf(MaluStyle.Part.ICONS.content) }.flatMap { sprite -> SYMBOL.findAll(sprite).map { it.groupValues[1] } }.joinToString(" ")
    }

    private fun fonts(fonts: List<FontFile>): String? = fonts.groupBy { it.family }.map { (family, faces) ->
        plain(family, MOST_NAME) + faces.joinToString(", ", " (", ")") { (if (it.variable) "1-1000" else "${it.weight}") + if (it.italic) " italic" else "" }
    }.ifEmpty { null }?.joinToString("\n", "## ${texts(R.string.wish_fonts)}\n")

    /**
     * The card that is to change; else the dashboard around the new one, or all of it by its pages, with the cards in sight and
     * first of all the style or the function that is to change.
     */
    private fun now(wish: Wish, library: Library): String {
        val about = wish.about
        val card = (about as? Wish.About.Card)?.let { library[it.id] }
        val aim = (about as? Wish.About.Dashboard)?.own?.let { library[it] }
        val cards = library.cards()
        val whole = about is Wish.About.Dashboard
        val own = library.handedOver(BlockKind.STYLE) + (if (whole) library.handedOver(BlockKind.SCRIPT) else emptyList()) - setOfNotNull(aim)
        val shown = card?.let(::listOf) ?: near(cards, wish)
        val parts = buildList {
            if (aim != null) {
                val title = if (aim.kind == BlockKind.STYLE) R.string.wish_now_style else R.string.wish_now_function
                add(texts(title).format(plain(aim.name, MOST_NAME)) + "\n\n" + fenced(Pieces.written(aim)))
            }
            if (cards.isEmpty()) add(texts(R.string.wish_now_empty))
            if (whole) pages(cards)?.let { add(texts(R.string.wish_now_pages) + "\n\n" + it) }
            if (shown.isNotEmpty()) {
                val title = card?.let { texts(R.string.wish_now_card).format(plain(it.name, MOST_NAME)) } ?: texts(R.string.wish_now_cards)
                add(title + "\n\n" + fenced(shown.joinToString("\n\n") { it.content.trim() }))
                if (shown.any { Markup.isLong(it.content) }) add(texts(R.string.wish_now_long))
            }
            if (own.isNotEmpty()) add(texts(R.string.wish_now_own) + "\n\n" + fenced(own.joinToString("\n\n", transform = Pieces::written)))
        }
        return parts.joinToString("\n\n")
    }

    private fun pages(cards: List<Block>): String? {
        val byView = LinkedHashMap<String, MutableList<String>>()
        // The details belong to no page, whatever view they show in.
        for (card in cards) for (view in Cards.viewsOf(card.content) - Examples.INFO) byView.getOrPut(view, ::mutableListOf) += plain(card.name, MOST_NAME)
        return byView.entries.joinToString("\n") { (view, names) -> "- `#$view`: ${names.joinToString(", ")}" }.ifEmpty { null }
    }

    /** The cards of the view in sight as far as they fit, those next to the place of the new one before the others. */
    private fun near(cards: List<Block>, wish: Wish): List<Block> {
        val seen = cards.filter { wish.view == null || wish.view in Cards.viewsOf(it.content) }
        val after = (wish.about as? Wish.About.NewCard)?.after
        val place = seen.indexOfFirst { it.id == after }
        var room = MOST_NEAR
        val kept = seen.sortedBy { if (place < 0) 0 else abs(seen.indexOf(it) - place) }.takeWhile { room -= it.content.length; room >= 0 }
        return seen.filter { it in kept }
    }

    private fun fenced(code: String): String {
        val fence = if ("```" in code) "````" else "```"
        return "${fence}html\n${code.trim()}\n$fence"
    }

    /**
     * The home's devices room by room. Of those that Home Assistant hides, or keeps for its own setup, only what the wish or the
     * card names is told. Where the list gets too long, attributes go first and then the devices that matter least.
     */
    private fun devices(all: List<EntityState>, rooms: Rooms, wish: String, now: String, most: Int): String {
        if (all.isEmpty()) return texts(R.string.wish_no_devices)
        val words = wordsOf(wish)
        val areas = rooms.areas.associateBy { it.id }
        fun areaOf(entity: EntityState) = rooms.areaOf[entity.entityId]?.let(areas::get)
        val meant = all.filterTo(HashSet()) { entity ->
            entity.entityId in now || names(words, "${entity.friendlyName} ${entity.attribute("device_class").orEmpty()}")
        }
        val known = all.filter { it in meant || it.entityId !in rooms.leftOut }
        val near = rooms.areas.filterTo(HashSet()) { names(words, it.name) }
        fun rank(entity: EntityState) = when {
            entity in meant -> -2
            areaOf(entity) in near -> -1
            else -> USEFUL.indexOf(entity.domain).let { if (it < 0) USEFUL.size else it }
        }
        val full = known.associateWith { line(it, attributes = true) }
        val lines = if (full.values.sumOf { it.length + 1 } <= most) full else known.associateWith { line(it, attributes = it in meant) }
        var room = most
        val kept = known.sortedBy(::rank).takeWhile { room -= lines.getValue(it).length + 1; room >= 0 }.toSet()
        val byArea = known.filter { it in kept }.groupBy(::areaOf)
        val groups = (rooms.areas.filter { it in byArea } + null).mapNotNull { area ->
            val here = byArea[area]?.map(lines::getValue) ?: return@mapNotNull null
            val title = area?.let { "## ${plain(it.name, MOST_NAME)}, of=\"${it.id}\"" } ?: "## ${texts(R.string.wish_no_room)}".takeIf { byArea.size > 1 }
            (listOfNotNull(title) + here).joinToString("\n")
        }
        val left = known.size - kept.size
        return (groups + listOfNotNull(texts(R.string.wish_more_devices).format(left).takeIf { left > 0 })).joinToString("\n\n")
    }

    private fun wordsOf(text: String): Set<String> = WORD.findAll(text.lowercase()).map { it.value }.toSet()

    /** Whether one of the [words] of a wish speaks of what is called [name], also in the plural or as the end of a longer word. */
    private fun names(words: Set<String>, name: String): Boolean = wordsOf(name).any { part ->
        words.any { it.startsWith(part) || part.startsWith(it) || it.length >= WHOLE_WORD && part.endsWith(it) }
    }

    internal fun line(entity: EntityState, attributes: Boolean): String {
        val special = if (attributes) entity.attributes.keys.filter { IDENTIFIER.matches(it) && !COMMON.matches(it) }.take(MOST_ATTRIBUTES) else emptyList()
        return (listOf(entity.entityId, plain(entity.friendlyName, MOST_NAME), states(entity)) + listOfNotNull(special.joinToString(", ").ifEmpty { null }))
            .joinToString(" | ")
    }

    /**
     * The states an entity can take, never the one it is in: who is home, which door is unlocked or what a sensor reads
     * right now is none of the assistant's business.
     */
    internal fun states(entity: EntityState): String {
        val choices = CHOICES[entity.domain]?.let(entity.attributes::texts).orEmpty().map { plain(it, MOST_CHOICE) }.filter { it.isNotEmpty() }
        val unit = entity.attribute("unit_of_measurement")?.let { plain(it, MOST_UNIT) }?.ifEmpty { null }
        val type = entity.attribute("device_class")
        return when {
            entity.isOpening() -> texts(R.string.wish_states_opening)
            entity.domain in SWITCHES -> "on, off"
            choices.isNotEmpty() -> choices.take(MOST_CHOICES).joinToString(", ") + if (choices.size > MOST_CHOICES) ", …" else ""
            entity.domain in FIXED -> FIXED.getValue(entity.domain)
            entity.domain in MOMENTS || type == "timestamp" || type == "date" -> texts(R.string.wish_states_time)
            unit != null -> texts(R.string.wish_states_number_in).format(unit)
            entity.domain in NUMBERS || entity.state.toDoubleOrNull() != null -> texts(R.string.wish_states_number)
            else -> texts(R.string.wish_states_text)
        }
    }

    internal companion object {
        /** What the smallest of the usual AIs still reads in one go. */
        private const val MOST = 40_000
        private const val LEAST_DEVICES = 8_000
        private const val MOST_NEAR = 10_000
        private const val MOST_ATTRIBUTES = 8
        private const val MOST_NAME = 80
        private const val MOST_CHOICES = 12
        private const val MOST_CHOICE = 40
        private const val MOST_UNIT = 16

        internal fun plain(text: String, most: Int): String =
            text.onOneLine().replace('|', '/').replace('`', '\'').replace(BRACES, "{ ").shortened(most)

        private val SLOT = Regex("""\[\[(wish|symbols|devices|now)]]""")
        private val SYMBOL = Regex("""<symbol\b[^>]*\bid="([\w-]+)"""")
        private val IDENTIFIER = Regex("[a-z0-9_]+")
        private val BRACES = Regex("""\{(?=\{)""")

        /** Shorter words are in every other name. */
        private val WORD = Regex("""[\p{L}\d]{4,}""")

        /** From this length on, the end of a word is one of its own, as in "ceiling" and "lamp" written together. */
        private const val WHOLE_WORD = 5

        /** The kinds of devices that cards are most often about, the most frequent first. */
        private val USEFUL = listOf(
            "light", "climate", "cover", "media_player", "person", "weather", "vacuum", "lock", "calendar", "todo", "scene", "script", "switch", "fan",
            "camera", "alarm_control_panel", "timer", "binary_sensor", "sensor", "input_boolean", "input_select", "input_number", "input_datetime",
            "humidifier", "water_heater", "lawn_mower", "valve", "sun", "automation", "select", "number", "button", "remote",
        )

        /** Attributes that every device of a kind has, or that say nothing about what a card could show. */
        private val COMMON = Regex(
            "friendly_name|supported_\\w+|device_class|state_class|unit_of_measurement|color_mode|(?:min|max)(?:_\\w+)?|mode|has_\\w+|\\w+_modes?|\\w+_list|" +
                "\\w+_step|step|\\w+_unit|options|entity_id|attribution|user_id|access_token|editable|id|icon|\\w+_icon|\\w*entity_picture\\w*|group_members|" +
                "\\w+_player_type|active_queue|app_\\w+|current|last_triggered|is_volume_muted|volume_level|media_\\w+|shuffle|repeat|assumed_state|restored|" +
                "brightness|\\w+_color|color_temp\\w*|effect|(?:current_)?temperature|(?:current_)?humidity|hvac_action|current_position|percentage|" +
                "latitude|longitude|gps_accuracy|source|device_trackers|next_\\w+|persons|radius|passive|pattern",
        )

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
    }
}
