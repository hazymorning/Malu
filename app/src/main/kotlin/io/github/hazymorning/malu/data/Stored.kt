package io.github.hazymorning.malu.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.KSerializer
import java.io.File

abstract class Stored<T>(
    file: File,
    serializer: KSerializer<T & Any>,
    private val none: T,
    scope: CoroutineScope,
    private val delay: Long = 0,
) {
    private val json = JsonFile(file, serializer)
    private val saves = Coalesced(scope)

    protected val value: StateFlow<T>
        field = MutableStateFlow(none)

    fun load() {
        value.value = json.read() ?: none
    }

    @Synchronized
    fun update(transform: (T) -> T) {
        val next = transform(value.value)
        if (next == value.value) return
        value.value = next
        saves.launch(delay, ::flush)
    }

    fun flush() = json.writeLatest { value.value.takeIf { it != none } }
}
