package io.github.hazymorning.malu.web

import android.content.Context
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.ha.EntityIdPattern
import io.github.hazymorning.malu.ha.HaError
import io.github.hazymorning.malu.ha.HomeReads
import io.github.hazymorning.malu.ha.NotConnectedException
import io.github.hazymorning.malu.ha.asInt
import io.github.hazymorning.malu.ha.asNumber
import io.github.hazymorning.malu.ha.asText
import io.github.hazymorning.malu.ha.text
import io.github.hazymorning.malu.ha.texts
import io.github.hazymorning.malu.util.attempt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.put
import kotlin.math.roundToInt

internal class PageRequests(
    private val context: Context,
    private val graph: AppGraph,
    private val name: String,
    private val input: InputGate,
) {
    suspend fun answer(request: JsonObject, preview: Boolean): String? {
        val id = request["id"].asInt() ?: return null
        val done = attempt { if (request.text("t") == "call") call(request, preview) else read(request) }
        return withContext(Dispatchers.Default) {
            message("result") {
                put("id", id)
                put("ok", done.isSuccess)
                done.onSuccess { put("response", it ?: JsonNull) }.onFailure { e ->
                    val (code, error) = when (e) {
                        is HaError -> e.code to (e.message ?: e.code)
                        is NotConnectedException -> "not_connected" to context.getString(R.string.problem_not_connected)
                        else -> "no_answer" to context.getString(R.string.problem_no_answer)
                    }
                    put("code", code)
                    put("error", error)
                }
            }
        }
    }

    private suspend fun call(request: JsonObject, preview: Boolean): JsonElement? {
        val action = request.text("action").orEmpty()
        if (!mayRun(action, preview, input.recent())) {
            throw if (preview) HaError("preview", context.getString(R.string.problem_preview, action))
            else HaError("touch", context.getString(R.string.problem_touch))
        }
        val parts = action.split('.')
        if (parts.size != 2) throw HaError("invalid_format", action)
        val data = request["data"] as? JsonObject ?: JsonObject(emptyMap())
        val responds = graph.catalog.catalog.value?.action(action)?.responds == true
        val result = graph.connection.callService(parts[0], parts[1], data, request["target"] as? JsonObject, responds)
        return (result as? JsonObject)?.get("response")
    }

    private suspend fun read(request: JsonObject): JsonElement? = when (val what = request.text("what")) {
        "areas" -> HomeReads.areas(graph.connection)
        "history" -> {
            val ids = request.texts("ids").filter(EntityIdPattern::matches)
            val hours = request["hours"].asNumber()?.roundToInt() ?: DEFAULT_HOURS
            val attribute = request["attribute"].asText()
            if (attribute != null && !ATTRIBUTE_NAME.matches(attribute)) throw HaError("invalid_format", attribute)
            if (ids.isEmpty()) JsonObject(emptyMap()) else HomeReads.history(graph.connection, ids, hours, attribute)
        }
        "scene" -> request.text("scene")?.takeIf { it.startsWith("scene.") && EntityIdPattern.matches(it) }
            ?.let { sceneConfigId(it) }
            ?.let { graph.sceneSettings(it) }
        else -> throw HaError("invalid_format", what.orEmpty())
    }

    private suspend fun sceneConfigId(scene: String): String? {
        graph.entities.snapshot.value.entities[scene]?.let { return it.attribute("id") }
        graph.following.pageUses(name, setOf(scene), replace = false)
        val snapshot = withTimeoutOrNull(SCENE_WAIT) {
            graph.entities.snapshot.first { scene in it.entities || scene in it.missing }
        } ?: throw NotConnectedException()
        return snapshot.entities[scene]?.attribute("id")
    }

    private companion object {
        const val DEFAULT_HOURS = 24
        val ATTRIBUTE_NAME = Regex("^[\\w -]{1,64}$")
        const val SCENE_WAIT = 10_000L
    }
}
