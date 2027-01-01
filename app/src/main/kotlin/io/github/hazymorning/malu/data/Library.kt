package io.github.hazymorning.malu.data

import io.github.hazymorning.malu.util.sha256
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class BlockKind(val extension: String, val mimeType: String) {
    @SerialName("style")
    STYLE("css", "text/css"),

    @SerialName("module")
    MODULE("html", "text/html"),

    @SerialName("script")
    SCRIPT("js", "text/javascript"),
}

@Serializable
data class Block(
    val id: String = UUID.randomUUID().toString(),
    val kind: BlockKind,
    val name: String,
    val content: String,
    val enabled: Boolean = true,
    /** The part of the Malu style the app made this block as; null for one of the user's own. */
    val part: String? = null,
    /** The SHA-256 of the text the app last gave the part, to tell whether the user changed it. */
    val base: String? = null,
) {
    /** Whether this is a part of the Malu style with the text the app gave it. */
    val unchanged: Boolean get() = base != null && base == content.sha256()
}

/** The order within each kind is the order on the dashboard. */
@Serializable
data class Library(
    val blocks: List<Block> = emptyList(),
    /** Null until the user has chosen. */
    val favorites: List<String>? = null,
) {
    fun of(kind: BlockKind): List<Block> = blocks.filter { it.kind == kind }
    fun enabled(kind: BlockKind): List<Block> = blocks.filter { it.kind == kind && it.enabled }
    operator fun get(id: String): Block? = blocks.firstOrNull { it.id == id }

    fun with(block: Block, after: String?): Library {
        val at = blocks.indexOfFirst { it.id == after }
        return copy(blocks = if (at < 0) blocks + block else blocks.take(at + 1) + block + blocks.drop(at + 1))
    }

    fun ordered(kind: BlockKind, ids: List<String>): Library {
        val named = ids.distinct().mapNotNull { id -> this[id]?.takeIf { it.kind == kind } }
        val places = named.mapTo(HashSet()) { it.id }
        val next = named.iterator()
        return copy(blocks = blocks.map { if (it.id in places) next.next() else it })
    }

    /** With [block] back at its former place, unless it is there already. */
    fun restored(block: Block, index: Int): Library =
        if (this[block.id] != null) this else copy(blocks = blocks.toMutableList().apply { add(index.coerceAtMost(size), block) })

    /**
     * Without what a change from [before] to [after] did: a block that still reads as the change left it reads as before,
     * one that came with the change goes, one that it switched off is on again, and one that went with it comes back.
     * Whatever changed since stays.
     */
    fun undone(before: Library, after: Library): Library {
        val left = blocks.mapNotNull { block ->
            val former = before[block.id]
            val given = after[block.id]
            if (given == null || given == former || given.content != block.content) block
            else former?.let {
                block.copy(
                    name = if (block.name == given.name) it.name else block.name,
                    content = it.content,
                    enabled = if (block.enabled == given.enabled) it.enabled else block.enabled,
                    part = it.part,
                    base = it.base,
                )
            }
        }
        return before.blocks.withIndex().filter { after[it.value.id] == null }
            .fold(copy(blocks = left)) { library, (index, block) -> library.restored(block, index) }
    }
}

private val SAFE_ID = Regex("[A-Za-z0-9_-]{1,64}")

fun List<Block>.withSafeIds(): List<Block> {
    val seen = HashSet<String>()
    return map { block ->
        val kept = SAFE_ID.matches(block.id) && seen.add(block.id)
        if (kept) block else block.copy(id = UUID.randomUUID().toString()).also { seen += it.id }
    }
}
