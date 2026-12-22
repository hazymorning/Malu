package io.github.hazymorning.malu.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.KSerializer
import java.io.File

/** A value kept in a file, [none] without one. Every reader sees a change at once, the disk follows after [delay]. */
abstract class Stored<T>(
    file: File,
    serializer: KSerializer<T & Any>,
    private val none: T,
    scope: CoroutineScope,
    private val delay: Long = 0,
) {
    private val json = JsonFile(file, serializer)
    private val saves = Coalesced(scope)
    private val state = MutableStateFlow(none)

    protected val value: StateFlow<T> = state.asStateFlow()

    fun load() {
        state.value = json.read() ?: none
    }

    @Synchronized
    fun update(transform: (T) -> T) {
        val next = transform(state.value)
        if (next == state.value) return
        state.value = next
        saves.launch(delay, ::flush)
    }

    fun flush() = json.writeLatest { state.value.takeIf { it != none } }
}
