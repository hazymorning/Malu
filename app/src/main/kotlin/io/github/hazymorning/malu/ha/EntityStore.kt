package io.github.hazymorning.malu.ha

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

data class EntitySnapshot(
    val entities: Map<String, EntityState> = emptyMap(),
    val missing: Set<String> = emptySet(),
    val live: Boolean = false,
) {
    val addresses: Set<HttpUrl> by lazy { buildSet { entities.values.forEach { addAddresses(it.attributes) } } }

    /** The addresses of the covers that players show, each by what stays the same of it. */
    val covers: Map<String, String> by lazy {
        entities.values.flatMap { entity -> PICTURES.mapNotNull(entity::attribute) }.filter(::isCover).associateBy(::withoutToken)
    }
}

private fun MutableSet<HttpUrl>.addAddresses(value: JsonElement) {
    when (value) {
        is JsonObject -> value.values.forEach { addAddresses(it) }
        is JsonArray -> value.forEach { addAddresses(it) }
        is JsonPrimitive -> if (value.isString && value.content.trimStart().startsWith("http", ignoreCase = true)) {
            value.content.toHttpUrlOrNull()?.let(::add)
        }
    }
}

class EntityStore {
    val snapshot: StateFlow<EntitySnapshot>
        field = MutableStateFlow(EntitySnapshot())

    /** Whether Home Assistant said that it runs; while it starts, its integrations may still add entities it lacks. */
    private var settled = false

    /** Followed IDs that Home Assistant did not know yet; they keep their last values until it runs. */
    private var pending: Set<String> = emptySet()

    @Synchronized
    fun seed(entities: Map<String, EntityState>, missing: Set<String>) {
        snapshot.update { if (it.live || it.entities.isNotEmpty()) it else it.copy(entities = entities, missing = missing) }
    }

    /**
     * The first event of a subscription to [ids] holds each of them that Home Assistant knows. The first of a session
     * names all it [subscribed], and what an earlier session left beyond them goes.
     */
    @Synchronized
    fun announce(ids: Set<String>, event: JsonObject, subscribed: Set<String>? = null) {
        val added = HashMap<String, EntityState>()
        (event["a"] as? JsonObject)?.forEach { (id, compact) ->
            if (compact is JsonObject) added[id] = CompactStates.added(id, compact)
        }
        val old = snapshot.value
        val absent = ids - added.keys
        val missing = if (settled) absent else absent.intersect(old.missing)
        val kept = if (subscribed == null) old else EntitySnapshot(
            entities = old.entities.filterKeys { it in subscribed },
            missing = old.missing.intersect(subscribed),
        )
        pending = (if (subscribed == null) pending else pending.intersect(subscribed)) - ids + (absent - missing)
        snapshot.value = EntitySnapshot(
            entities = kept.entities - missing + added,
            missing = kept.missing - ids + missing,
            live = true,
        )
    }

    @Synchronized
    fun settle() {
        settled = true
        if (pending.isEmpty()) return
        val gone = pending
        pending = emptySet()
        snapshot.update { it.copy(entities = it.entities - gone, missing = it.missing + gone) }
    }

    @Synchronized
    fun apply(events: List<JsonObject>) {
        if (events.isEmpty()) return
        val old = snapshot.value
        val entities = old.entities.toMutableMap()
        val missing = old.missing.toMutableSet()
        for (event in events) {
            (event["a"] as? JsonObject)?.forEach { (id, compact) ->
                if (compact !is JsonObject) return@forEach
                entities[id] = CompactStates.added(id, compact)
                missing -= id
                pending -= id
            }
            (event["c"] as? JsonObject)?.forEach { (id, diff) ->
                val entity = entities[id]
                if (entity != null && diff is JsonObject) entities[id] = CompactStates.changed(entity, diff)
            }
            for (id in event.texts("r")) {
                pending -= id
                if (entities.remove(id) != null) missing += id
            }
        }
        snapshot.value = old.copy(entities = entities, missing = missing)
    }

    @Synchronized
    fun offline() {
        settled = false
        snapshot.update { it.copy(live = false) }
    }

    @Synchronized
    fun clear() {
        pending = emptySet()
        snapshot.value = EntitySnapshot()
    }
}
