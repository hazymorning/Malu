package io.github.hazymorning.malu.data

import io.github.hazymorning.malu.ha.EntityIdPattern
import io.github.hazymorning.malu.ha.EntityState
import io.github.hazymorning.malu.ha.HaConnection
import io.github.hazymorning.malu.ha.HaJson
import io.github.hazymorning.malu.ha.NotConnectedException
import io.github.hazymorning.malu.ha.text
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import kotlin.time.Duration

@Serializable
data class CatalogAction(
    val id: String,
    val name: String? = null,
    val fields: List<String> = emptyList(),
    /** Whether the action can return data; some must be asked for it. */
    val responds: Boolean = false,
)

/** Every entity and action of the server, for completion, examples and the AI template. */
@Serializable
data class Catalog(
    val entities: List<EntityState> = emptyList(),
    val actions: List<CatalogAction> = emptyList(),
    /** When the home sent it, by the phone's clock. */
    val fetched: Long = 0,
) {
    val domains: Set<String> by lazy { entities.mapTo(HashSet()) { it.domain } }
    private val byId: Map<String, EntityState> by lazy { entities.associateBy { it.entityId } }
    private val actionsById: Map<String, CatalogAction> by lazy { actions.associateBy { it.id } }

    fun entity(id: String): EntityState? = byId[id]
    fun action(id: String): CatalogAction? = actionsById[id]

    fun forStorage(): Catalog = copy(entities = entities.map(EntityState::forCatalog))

    /** Without entities whose ID breaks Home Assistant's rule, as the examples write IDs into markup. */
    fun wellFormed(): Catalog = copy(entities = entities.filter { EntityIdPattern.matches(it.entityId) })
}

class CatalogStore(file: File, private val connection: HaConnection, private val scope: CoroutineScope) {
    private val json = JsonFile(file, Catalog.serializer())
    private val saves = Coalesced(scope)
    private val state = MutableStateFlow<Catalog?>(null)
    private val loaded = Job()
    private var refreshing: Job? = null

    /** Counts the clears, so that a refresh knows whether the login it fetched for is still there. */
    private var clears = 0

    val catalog: StateFlow<Catalog?> = state.asStateFlow()

    fun load() {
        state.compareAndSet(null, json.read()?.wellFormed())
        loaded.complete()
    }

    suspend fun refresh(): Catalog {
        val login = synchronized(this) { clears }
        val states = connection.request(buildJsonObject { put("type", "get_states") }) as? JsonArray ?: JsonArray(emptyList())
        val services = connection.request(buildJsonObject { put("type", "get_services") }) as? JsonObject ?: JsonObject(emptyMap())
        val catalog = Catalog(
            entities = HaJson.decodeFromJsonElement(ListSerializer(EntityState.serializer()), states).sortedBy { it.entityId },
            actions = services.flatMap { (domain, list) ->
                (list as? JsonObject).orEmpty().map { (service, description) ->
                    val details = description as? JsonObject
                    CatalogAction(
                        id = "$domain.$service",
                        name = details?.text("name"),
                        fields = (details?.get("fields") as? JsonObject)?.keys?.sorted().orEmpty(),
                        responds = details?.get("response") is JsonObject,
                    )
                }
            }.sortedBy { it.id },
            fetched = System.currentTimeMillis(),
        ).wellFormed().forStorage()
        synchronized(this) {
            // A catalog that arrives after the store was cleared belongs to a login that is gone.
            if (clears != login) throw NotConnectedException()
            state.value = catalog
        }
        saves.launch { json.writeLatest { state.value } }
        return catalog
    }

    /** Refreshes in the background unless the home sent the catalog less than [age] ago. */
    @Synchronized
    fun refreshIfOlderThan(age: Duration) {
        if (refreshing?.isActive == true) return
        refreshing = scope.launch {
            loaded.join()
            // After the clock was set back, the catalog seems to come from the future.
            if (System.currentTimeMillis() - (state.value?.fetched ?: 0) in 0..age.inWholeMilliseconds) return@launch
            try {
                refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The catalog stays as it was until the next connection.
            }
        }
    }

    @Synchronized
    fun clear() {
        clears++
        refreshing?.cancel()
        state.value = null
        json.delete()
    }
}
