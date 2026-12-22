package io.github.hazymorning.malu.data

import io.github.hazymorning.malu.ha.EntityState
import io.github.hazymorning.malu.ha.EntityStore
import kotlinx.serialization.Serializable
import java.io.File

/**
 * The last known states, so the dashboard can show them at once on the next start, and the IDs the server did not
 * know, so that they stay marked as unknown without a connection.
 */
class StateCache(file: File, private val entities: EntityStore) {
    private val json = JsonFile(file, Cached.serializer())
    @Volatile private var loaded = false

    fun load() {
        json.read()?.let { entities.seed(it.states, it.missing) }
        loaded = true
    }

    fun flush() {
        if (!loaded) return
        json.writeLatest {
            val known = entities.snapshot.value
            if (known.entities.isEmpty()) null else Cached(known.entities.mapValues { it.value.forStorage() }, known.missing)
        }
    }

    @Serializable
    private data class Cached(val states: Map<String, EntityState>, val missing: Set<String> = emptySet())

    fun clear() = json.delete()
}
