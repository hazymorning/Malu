package io.github.hazymorning.malu.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.io.IOException
import java.util.UUID

/** The user's stylesheets, modules and scripts. */
class LibraryStore(private val file: File, scope: CoroutineScope) {
    private val json = JsonFile(file, Library.serializer())
    private val saves = Coalesced(scope)
    private val state = MutableStateFlow(Library())
    @Volatile private var written = Library()
    private val early = mutableListOf<(Library) -> Library>()

    val library: StateFlow<Library> = state.asStateFlow()

    private val unreadable = MutableStateFlow(false)
    /** True when the saved library could not be read; the app shows an empty one until something new is saved. */
    val loadFailed: StateFlow<Boolean> = unreadable.asStateFlow()

    private val isLoaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = isLoaded.asStateFlow()

    private val unsaved = MutableStateFlow(false)
    val saveFailed: StateFlow<Boolean> = unsaved.asStateFlow()

    fun load() {
        val read = json.read()
        if (read == null && json.exists()) {
            unreadable.value = true
            try {
                // The next change replaces the file, but an update of the app may still get something out of this copy.
                file.copyTo(file.resolveSibling("library.unreadable.json"), overwrite = true)
            } catch (e: IOException) {
                // Without room for a copy, the app starts all the same.
            }
        }
        written = read ?: Library()
        val stored = read?.let { it.copy(blocks = it.blocks.withSafeIds()) }
        synchronized(early) {
            state.value = early.fold(stored ?: Library()) { library, transform -> transform(library) }
            isLoaded.value = true
            if (early.isNotEmpty() || stored != read) scheduleSave()
            early.clear()
        }
    }

    fun dismissLoadFailure() {
        unreadable.value = false
    }

    fun add(kind: BlockKind, name: String, content: String, after: String? = null): Block {
        val block = Block(kind = kind, name = name, content = content)
        update { library ->
            val at = after?.let { id -> library.blocks.indexOfFirst { it.id == id } } ?: -1
            val blocks = library.blocks.toMutableList()
            if (at < 0) blocks += block else blocks.add(at + 1, block)
            library.copy(blocks = blocks)
        }
        return block
    }

    fun addAll(blocks: List<Block>) = update { it.copy(blocks = it.blocks + blocks) }

    fun setFavorites(ids: List<String>) = update { it.copy(favorites = ids) }

    fun rename(id: String, name: String) = edit(id) { it.copy(name = name) }

    fun setContent(id: String, content: String) = edit(id) { it.copy(content = content) }

    fun setEnabled(id: String, enabled: Boolean) = edit(id) { it.copy(enabled = enabled) }

    fun edit(id: String, transform: (Block) -> Block) = update { library ->
        library.copy(blocks = library.blocks.map { if (it.id == id) transform(it) else it })
    }

    fun duplicate(id: String, name: String): Block? {
        val original = state.value[id] ?: return null
        // A copy is the user's own, also of a part of the Malu style: updates go to the original only.
        val copy = original.copy(id = UUID.randomUUID().toString(), name = name, part = null, base = null)
        update { library ->
            val at = library.blocks.indexOfFirst { it.id == id }
            library.copy(blocks = library.blocks.toMutableList().apply { add(at + 1, copy) })
        }
        return copy
    }

    fun delete(id: String): Removed? {
        val library = state.value
        val index = library.blocks.indexOfFirst { it.id == id }
        if (index < 0) return null
        update { it.copy(blocks = it.blocks.filterNot { block -> block.id == id }) }
        return Removed(library.blocks[index], index)
    }

    fun restore(removed: Removed) = restore(listOf(removed))

    fun restore(removed: List<Removed>) = update { library ->
        val blocks = library.blocks.toMutableList()
        for (each in removed.asReversed()) {
            if (blocks.none { it.id == each.block.id }) blocks.add(each.index.coerceAtMost(blocks.size), each.block)
        }
        library.copy(blocks = blocks)
    }

    fun reorder(kind: BlockKind, ids: List<String>) = update { library ->
        val named = ids.distinct().mapNotNull { id -> library[id]?.takeIf { it.kind == kind } }
        val places = named.mapTo(HashSet()) { it.id }
        val next = named.iterator()
        library.copy(blocks = library.blocks.map { if (it.id in places) next.next() else it })
    }

    fun move(kind: BlockKind, from: Int, to: Int) = update { library ->
        val ofKind = library.of(kind).toMutableList()
        if (from !in ofKind.indices || to !in ofKind.indices || from == to) return@update library
        ofKind.add(to, ofKind.removeAt(from))
        val reordered = ofKind.iterator()
        library.copy(blocks = library.blocks.map { if (it.kind == kind) reordered.next() else it })
    }

    fun update(transform: (Library) -> Library) {
        synchronized(early) {
            state.update(transform)
            if (!isLoaded.value) {
                early += transform
                return
            }
        }
        scheduleSave()
    }

    /** Writes the library now; true when the disk holds it as it is. */
    fun flush(): Boolean = isLoaded.value && write()

    @Synchronized
    private fun write(): Boolean {
        val library = state.value
        val saved = library == written || json.tryWrite(library)
        if (saved) written = library
        unsaved.value = !saved
        return saved
    }

    private fun scheduleSave() = saves.launch(SAVE_DELAY, ::write)

    data class Removed(val block: Block, val index: Int)

    private companion object {
        const val SAVE_DELAY = 300L
    }
}
