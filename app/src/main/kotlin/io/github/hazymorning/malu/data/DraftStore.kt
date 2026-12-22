package io.github.hazymorning.malu.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File

/** What the editor holds that is not saved yet, by block, so that the end of the process does not lose it. */
class DraftStore(file: File, scope: CoroutineScope) :
    Stored<Map<String, String>>(file, MapSerializer(String.serializer(), String.serializer()), emptyMap(), scope, SAVE_DELAY) {
    fun get(id: String): String? = value.value[id]

    fun put(id: String, text: String) = update { it + (id to text) }

    fun remove(id: String) = update { it - id }

    private companion object {
        /** Each save writes all of a long script; leaving the app saves at once. */
        const val SAVE_DELAY = 2_000L
    }
}
