package io.github.hazymorning.malu.content

import android.content.Context
import androidx.annotation.StringRes
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.data.Library
import io.github.hazymorning.malu.ha.EntityState
import io.github.hazymorning.malu.ha.asInt
import io.github.hazymorning.malu.ha.texts
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Names are written into the markup, so that a module reads as it shows. */
object Cards {
    class Texts(val string: (Int) -> String) {
        constructor(context: Context) : this(context::getString)

        operator fun invoke(@StringRes text: Int): String = string(text)
    }

    /**
     * With [where] the tile is a favorite that names the place it comes from; its status and its more-info view also tell of
     * [info]. The more-info view of a TV has the keys of its [remote], which names an entity and its commands.
     */
    fun tile(entity: EntityState, name: String, where: String? = null, info: List<EntityState> = emptyList(), remote: String? = null): String {
        val id = entity.entityId
        val action = actionOf(entity)
        val dims = entity.domain == "light" && entity.dims()
        val attributes = buildList {
            if (where != null) {
                add("data-fav" to id)
                add("data-where" to where)
            }
            add("data-entity" to id)
            if (action != null) add("data-action" to action)
            if (action == null || info.isNotEmpty()) add("data-info" to ids(info).ifEmpty { null })
            if (remote != null) add("data-remote" to remote)
            if (dims) add("data-drag" to "light")
            // A thermostat is in its mode all season; its tile stands out while it does something about it.
            if ("hvac_action" in entity.attributes) add("data-match" to AT_WORK)
            // A list with open items stands out.
            if (entity.domain == "todo") {
                add("data-count" to "$id>0")
                add("data-mark" to null)
            }
        }
        return built(
            tag = "button",
            classes = listOfNotNull("tile", "wide".takeIf { entity.domain in WORDY }, tintOf(entity)).joinToString(" "),
            attributes = attributes,
            icon = (if (dims) FILL else "") + icon(iconOf(entity), attributes = if (entity.domain == "weather") attr("data-weather", id) else ""),
            face = escape(name),
            status = when {
                entity.domain == "switch" && info.any { it.isPower() } -> show(id, "power")
                entity.domain == "sensor" -> (listOf(entity) + info).joinToString(" · ", transform = ::statusOf)
                else -> statusOf(entity)
            },
        )
    }

    fun volume(entity: EntityState, label: String): String = built(
        tag = "div",
        classes = "tile meter media",
        attributes = listOf(
            "data-entity" to entity.entityId, "data-drag" to "volume", "role" to "slider", "aria-label" to label, "data-info" to null,
        ),
        icon = VOLUME_FILL + icon("volume"),
        face = escape(label),
        status = show(entity.entityId, "volume"),
    )

    /** A tile that has [player] play from its Bluetooth [source], marked while it does. */
    fun source(player: EntityState, source: String, status: String): String = built(
        tag = "button",
        classes = "tile media",
        attributes = listOf(
            "data-entity" to player.entityId,
            "data-action" to "media_player.select_source",
            "data-params" to json("source" to source),
            "data-match" to json("attribute" to "source", "value" to source),
        ),
        icon = icon("bluetooth"),
        face = escape(source),
        status = escape(status),
    )

    fun weather(entity: EntityState): String = built(
        tag = "button",
        classes = "tile air",
        attributes = listOf("data-entity" to entity.entityId, "data-name" to entity.friendlyName, "data-info" to null),
        icon = icon("cloud", attributes = attr("data-weather", entity.entityId)),
        face = show("${entity.entityId}:temperature", "temp"),
        status = show(entity.entityId, "state"),
    )

    /** The days to come in one card, which opens the more-info view of the weather. */
    fun forecast(entity: EntityState): String =
        """<div class="days"${attr("data-forecast", entity.entityId)}${attr("data-info", entity.entityId)}></div>"""

    /** What a sensor of Germany's weather service warns of, only while it does. */
    fun warning(entity: EntityState, texts: Texts): String = built(
        tag = "button",
        classes = "tile heat wide when-on",
        attributes = listOf(
            "data-entity" to entity.entityId, "data-name" to texts(R.string.example_weather_warning),
            "data-count" to warns(entity), "data-mark" to null, "data-info" to null,
        ),
        icon = icon("warning"),
        face = show(entity.entityId, "warning"),
        status = show(entity.entityId, "warned"),
    )

    /** Its state is the level it warns of. */
    fun warns(entity: EntityState) = "${entity.entityId}>0"

    /** One reading of many rooms: the least and the most of them; its more-info view shows them all. */
    fun range(sensors: List<EntityState>, texts: Texts): String {
        val warmth = sensors.first().deviceClass() == "temperature"
        val format = if (warmth) "temp" else "pct"
        val all = sensors.joinToString(",") { it.entityId }
        return built(
            tag = "button",
            classes = if (warmth) "tile heat" else "tile air",
            attributes = listOf("data-info" to ids(sensors)),
            icon = icon(if (warmth) "heat" else "drop"),
            face = escape(texts(if (warmth) R.string.example_temperature else R.string.example_humidity)),
            status = "${show(all, "$format low")} ${escape(texts(R.string.example_range_to))} ${show(all, "$format high")}",
        )
    }

    /** Scenes stand three to a row; the one started last today is on, wherever it stands. */
    fun scenes(scenes: List<Pair<EntityState, String>>, texts: Texts): String {
        val cards = scenes.map { (scene, name) ->
            """<button class="scene"${attr("data-entity", scene.entityId)} data-action="scene.turn_on">""" +
                """<span class="dot"${attr("data-tone", tone(scene.entityId).toString())}></span><span class="label">${escape(name)}</span></button>"""
        }
        return "<div data-scenes>\n" + folded(cards, SCENES_AT_A_GLANCE, texts, look = "grid three").prependIndent("  ") + "\n</div>"
    }

    fun camera(entity: EntityState, name: String): String =
        """<figure class="camera"${attr("data-entity", entity.entityId)}><img${attr("data-camera", entity.entityId)} alt="">""" +
            """<figcaption class="name">${escape(name)}</figcaption></figure>"""

    fun grid(tiles: List<String>, look: String = "grid"): String = tiles.joinToString("\n", """<div class="$look">""" + "\n", "\n</div>") { "  $it" }

    fun folded(cards: List<String>, most: Int, texts: Texts, look: String = "grid"): String {
        val first = grid(cards.take(most), look)
        if (cards.size <= most) return first
        val words = listOf(R.string.example_show_more, R.string.example_show_less).joinToString("") { "<span>${escape(texts(it))}</span>" }
        val rest = grid(cards.drop(most), look).prependIndent("  ")
        return "$first\n<details class=\"more\">\n  <summary data-press>$words${icon("down")}</summary>\n$rest\n</details>"
    }

    /** A heading the person types is their own text, as their modules are: a placeholder in it stays live. */
    fun sectionTitle(title: String) = """<div class="section-head"><h2>${markupFree(title)}</h2></div>"""

    fun card(entity: EntityState, texts: Texts): String = when (entity.domain) {
        "scene" -> scenes(listOf(entity to entity.friendlyName), texts)
        "weather" -> grid(listOf(weather(entity)))
        "camera" -> camera(entity, entity.friendlyName)
        else -> grid(listOfNotNull(tile(entity, entity.friendlyName), volume(entity, texts(R.string.example_volume)).takeIf { entity.hasVolume() }))
    }

    fun inViews(html: String, views: List<String>): String {
        val tag = firstTag(html) ?: return html
        val at = tag.range.first + 1 + tag.groupValues[1].length
        val end = tag.range.last
        return html.take(at) + attr("data-view", views.joinToString(" ")) + html.substring(at, end).replace(VIEWS, "") + html.drop(end)
    }

    fun viewsOf(html: String): List<String> {
        val views = firstTag(html)?.let { VIEWS.find(it.groupValues[2]) }?.groupValues?.get(1) ?: return emptyList()
        return views.split(' ').filter { it.isNotEmpty() }
    }

    private fun firstTag(html: String): MatchResult? {
        val uncommented = html.replace(Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL)) { " ".repeat(it.value.length) }
        return Regex("""<([a-zA-Z][\w-]*)((?:"[^"]*"|'[^']*'|[^"'<>]+)*+)>""").find(uncommented)
    }

    /** [source] is an entity, or one of its attributes as in `light.desk:brightness`. */
    fun show(source: String, format: String) = "<span${attr("data-show", "$source $format")}></span>"

    /** Text from the home, which never becomes markup or a placeholder. */
    fun escape(text: String) = markupFree(text).replace(BRACES, "{\u200B")

    fun attr(name: String, value: String?): String = when {
        value == null -> " $name"
        '"' in value -> " $name='${escape(value).replace("'", "&#39;")}'"
        else -> " $name=\"${escape(value)}\""
    }

    private fun markupFree(text: String) = text.replace("\u0000", "\uFFFD").replace("&", "&amp;").replace("<", "&lt;")

    fun tone(key: String): Int = Math.floorMod(key.hashCode(), TONES) + 1

    fun EntityState.deviceClass(): String? = attribute("device_class")

    fun EntityState.hasVolume(): Boolean = domain == "media_player" && features() and VOLUME_SET != 0

    fun EntityState.groups(): Boolean = features() and GROUPING != 0

    fun EntityState.foretells(): Boolean = features() and FORECAST_DAILY != 0

    fun EntityState.bluetooth(): String? = attributes.texts("source_list").firstOrNull { it.contains("bluetooth", ignoreCase = true) }

    /** An air purifier runs all day and says nothing about whether a room is in use. */
    fun EntityState.isPurifier(): Boolean = PURIFIER.containsMatchIn("$entityId $friendlyName ${attribute("icon").orEmpty()}")

    fun EntityState.isOpening(): Boolean = domain == "binary_sensor" && deviceClass() in OPENINGS

    /** Many contacts call every window a door, so its name counts too. */
    fun EntityState.isWindow(): Boolean = isOpening() && (deviceClass() == "window" || WINDOW.containsMatchIn("$entityId $friendlyName"))

    fun EntityState.isBattery(): Boolean = domain == "sensor" && deviceClass() == "battery"

    fun EntityState.isPower(): Boolean = domain == "sensor" && deviceClass() == "power"

    fun EntityState.members(): List<String> = attributes.texts("entity_id")

    /** A light whose color modes are not known yet is taken to dim. */
    private fun EntityState.dims(): Boolean = attributes.texts("supported_color_modes").let { modes -> modes.isEmpty() || modes.any { it != "onoff" } }

    private fun EntityState.features(): Int = attributes["supported_features"].asInt() ?: 0

    /** Only what merely switches toggles with a tap; everything else opens its more-info view. */
    private fun actionOf(entity: EntityState): String? =
        if (entity.domain in SWITCHING) "${entity.domain}.toggle" else null

    private fun tintOf(entity: EntityState): String = when (entity.domain) {
        "light" -> "lamp"
        "media_player", "camera", "calendar" -> "media"
        "climate" -> "heat"
        "fan", "humidifier", "weather", "sensor", "binary_sensor" -> "air"
        else -> "life"
    }

    private fun iconOf(entity: EntityState): String = when (entity.domain) {
        "light" -> "bulb"
        "switch" -> "plug"
        "input_boolean" -> "power"
        "automation", "timer" -> "clock"
        "fan" -> "fan"
        "cover" -> "blinds"
        "lock" -> "lock"
        "vacuum" -> "vacuum"
        "humidifier" -> "drop"
        "script" -> "play"
        "climate" -> "heat"
        "media_player" -> if (entity.deviceClass() == "tv") "tv" else "speaker"
        "person" -> "person"
        "weather" -> "cloud"
        "calendar" -> "calendar"
        "camera" -> "camera"
        "todo" -> "list"
        "sensor" -> when (entity.deviceClass()) {
            "temperature" -> "heat"
            "humidity", "moisture" -> "drop"
            "battery" -> "battery"
            else -> "gauge"
        }
        "binary_sensor" -> when (entity.deviceClass()) {
            "window" -> "window"
            "door", "garage_door", "opening" -> "door"
            "motion", "occupancy", "presence" -> "motion"
            else -> "dots"
        }
        else -> "dots"
    }

    private fun statusOf(entity: EntityState): String {
        val id = entity.entityId
        return when (entity.domain) {
            "light", "fan", "cover", "vacuum", "weather", "timer" -> show(id, entity.domain)
            "media_player" -> show(id, "media")
            "climate" -> show(id, "heating")
            "script" -> show("$id:last_triggered", "last")
            "calendar" -> show(id, "event")
            "todo" -> show(id, "todo")
            "sensor", "number", "input_number" -> show(id, formatOf(entity))
            "binary_sensor" -> show(id, if (entity.isOpening()) "opening" else "binary")
            "person" -> show(id, "stays")
            "input_select", "select", "counter" -> show(id, "raw")
            else -> show(id, "state")
        }
    }

    private fun formatOf(entity: EntityState): String {
        val unit = entity.attribute("unit_of_measurement")
        return when {
            unit == "°C" || unit == "°F" -> "temp"
            unit == "%" -> "pct"
            entity.deviceClass() == "timestamp" -> "when"
            entity.isPower() -> "power"
            entity.state.toDoubleOrNull() != null || unit != null -> "unit"
            else -> "state"
        }
    }

    fun ids(entities: List<EntityState>) = entities.joinToString(" ") { it.entityId }

    private fun json(vararg pairs: Pair<String, String>) = JsonObject(pairs.associate { (key, value) -> key to JsonPrimitive(value) }).toString()

    fun icon(name: String, classes: String = "", attributes: String = "") =
        """<svg class="${"icon $classes".trim()}"$attributes><use href="#$name"/></svg>"""

    /** What a tile and all its kin are built of: a glyph, its [face], which is its name, and a line below it, each as markup. */
    fun built(tag: String, classes: String, attributes: List<Pair<String, String?>>, icon: String, face: String, status: String = "", after: String = ""): String =
        "<$tag${attr("class", classes)}${attributes.joinToString("") { (key, value) -> attr(key, value) }}>$icon" +
            """<span class="text"><span class="name">$face</span><span class="status">$status</span></span>$after</$tag>"""

    private val VIEWS = Regex("""\sdata-view="([^"]*)"""")
    private val PURIFIER = Regex("purifier|luftreiniger|air.?filter|luftfilter", RegexOption.IGNORE_CASE)
    private val BRACES = Regex("""\{(?=\{)""")
    private val SWITCHING = setOf("light", "switch", "input_boolean", "automation")

    /** What the second line of these says takes the width of two tiles. */
    private val WORDY = setOf("weather", "calendar", "person")
    private const val AT_WORK = """{"attribute":"hvac_action","value":["preheating","heating","cooling","drying","fan"]}"""
    private val OPENINGS = setOf("door", "window", "opening", "garage_door")
    private val WINDOW = Regex("window|fenster|balcon|balkon|patio|terrass", RegexOption.IGNORE_CASE)
    private const val VOLUME_SET = 4
    private const val GROUPING = 524288
    private const val FORECAST_DAILY = 1
    private const val SCENES_AT_A_GLANCE = 3
    private const val TONES = 6
    private const val FILL = """<span class="fill"></span>"""

    /** The page fills a slider from its entity; a volume runs to 1, where the style takes a brightness's 255. */
    const val VOLUME_FILL = """<span class="fill" style="--max: 1"></span>"""
}

/** Where a new card goes: below the one [after] and into its views. */
class Place(val after: String?, val views: List<String>)

/** The place below the card [after], or else the end of the [view] in sight. */
fun Library.placeOf(after: String?, view: String?): Place {
    after?.let { this[it] }?.let { return Place(it.id, Cards.viewsOf(it.content)) }
    val last = cards().lastOrNull { view in Cards.viewsOf(it.content) } ?: return Place(null, emptyList())
    return Place(last.id, listOfNotNull(view))
}
