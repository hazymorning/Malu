package io.github.hazymorning.malu.web

import io.github.hazymorning.malu.data.DashboardLook
import io.github.hazymorning.malu.ha.EntitySnapshot
import io.github.hazymorning.malu.ha.EntityState
import io.github.hazymorning.malu.ha.HaJson
import io.github.hazymorning.malu.ha.asNumber
import io.github.hazymorning.malu.ha.flag
import io.github.hazymorning.malu.ha.text
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal fun message(type: String, build: JsonObjectBuilder.() -> Unit = {}): String = buildJsonObject {
    put("t", type)
    build()
}.toString()

internal fun editingMessage(on: Boolean, selected: String?): String = message("editing") {
    put("on", on)
    selected?.let { put("selected", it) }
}

internal fun cardsMessage(page: Page): String = message("cards") {
    put("cards", JsonArray(page.cards.map { (id, name) -> JsonArray(listOf(JsonPrimitive(id), JsonPrimitive(name))) }))
}

internal fun insetsMessage(insets: Insets): String = message("insets") {
    put("css", PageBuilder.insetsCss(insets))
    put("keyboard", insets.keyboard)
}

/** What a page that knows [sent] has yet to learn, null if nothing. */
internal fun statesMessage(snapshot: EntitySnapshot, sent: EntitySnapshot): String? {
    val changed = snapshot.entities.filter { (id, entity) -> sent.entities[id] != entity }
    val removed = sent.entities.keys - snapshot.entities.keys
    val missingChanged = snapshot.missing != sent.missing
    if (changed.isEmpty() && removed.isEmpty() && !missingChanged) return null
    return message("states") {
        put("changed", JsonObject(changed.mapValues { HaJson.encodeToJsonElement(EntityState.serializer(), it.value) }))
        if (removed.isNotEmpty()) put("removed", JsonArray(removed.map(::JsonPrimitive)))
        if (missingChanged) put("missing", JsonArray(snapshot.missing.map(::JsonPrimitive)))
    }
}

private val OPAQUE = Regex("#([0-9a-fA-F]{6})(?:[fF]{2})?")

/** The color of "#rrggbb" or "#rrggbbff"; a translucent one could leave the app's text unreadable. */
internal fun opaqueColor(hex: String?): Int? =
    OPAQUE.matchEntire(hex ?: return null)?.let { 0xFF000000.toInt() or it.groupValues[1].toInt(16) }

internal fun readLook(message: JsonObject): DashboardLook? {
    val look = message["look"] as? JsonObject ?: return null
    fun color(key: String) = opaqueColor(look.text(key))
    val read = DashboardLook(
        page = color("page"),
        surface = color("surface"),
        raised = color("raised"),
        ink = color("ink"),
        inkMuted = color("inkMuted"),
        radius = look["radius"].asNumber()?.toFloat()?.takeIf { it.isFinite() && it >= 0f },
        dark = message.flag("dark"),
    )
    return read.takeIf { it != DashboardLook(dark = it.dark) }
}
