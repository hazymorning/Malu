package io.github.hazymorning.malu.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.io.IOException
import java.util.UUID

class LibraryStore(private val file: File, scope: CoroutineScope) {
    private val json = JsonFile(file, Library.serializer())
    private val saves = Coalesced(scope)
    @Volatile private var written = Library()
    private val early = mutableListOf<(Library) -> Library>()

    val library: StateFlow<Library>
        field = MutableStateFlow(Library())

    /** The saved library could not be read; an empty one shows until something new is saved. */
    val loadFailed: StateFlow<Boolean>
        field = MutableStateFlow(false)

    val loaded: StateFlow<Boolean>
        field = MutableStateFlow(false)

    val saveFailed: StateFlow<Boolean>
        field = MutableStateFlow(false)

    fun load() {
        val read = json.read()
        if (read == null && json.exists()) {
            loadFailed.value = true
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
            library.value = early.fold(stored ?: Library()) { library, transform -> transform(library) }
            loaded.value = true
            if (early.isNotEmpty() || stored != read) scheduleSave()
            early.clear()
        }
    }

    fun dismissLoadFailure() {
        loadFailed.value = false
    }

    fun add(kind: BlockKind, name: String, content: String, after: String? = null): Block {
        val block = Block(kind = kind, name = name, content = content)
        update { it.with(block, after) }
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
        val original = library.value[id] ?: return null
        // A copy is the user's own, also of a part of the Malu style: updates go to the original only.
        val copy = original.copy(id = UUID.randomUUID().toString(), name = name, part = null, base = null)
        update { it.with(copy, after = id) }
        return copy
    }

    fun delete(id: String): Removed? {
        val blocks = library.value.blocks
        val index = blocks.indexOfFirst { it.id == id }
        if (index < 0) return null
        update { it.copy(blocks = it.blocks.filterNot { block -> block.id == id }) }
        return Removed(blocks[index], index)
    }

    fun restore(removed: Removed) = restore(listOf(removed))

    fun restore(removed: List<Removed>) = update {
        removed.asReversed().fold(it) { library, (block, index) -> library.restored(block, index) }
    }

    fun reorder(kind: BlockKind, ids: List<String>) = update { it.ordered(kind, ids) }

    fun move(kind: BlockKind, from: Int, to: Int) = update { library ->
        val ids = library.of(kind).mapTo(mutableListOf()) { it.id }
        if (from !in ids.indices || to !in ids.indices) return@update library
        ids.add(to, ids.removeAt(from))
        library.ordered(kind, ids)
    }

    /** Applies [transform] and returns what takes it back, and only it. */
    fun change(transform: (Library) -> Library): () -> Unit {
        val before = library.value
        update(transform)
        val after = library.value
        return { update { it.undone(before, after) } }
    }

    fun update(transform: (Library) -> Library) {
        synchronized(early) {
            library.update(transform)
            if (!loaded.value) {
                early += transform
                return
            }
        }
        scheduleSave()
    }

    fun flush(): Boolean = loaded.value && write()

    @Synchronized
    private fun write(): Boolean {
        val current = library.value
        val saved = current == written || json.tryWrite(current)
        if (saved) written = current
        saveFailed.value = !saved
        return saved
    }

    private fun scheduleSave() = saves.launch(SAVE_DELAY, ::write)

    data class Removed(val block: Block, val index: Int)

    private companion object {
        const val SAVE_DELAY = 300L
    }
}
