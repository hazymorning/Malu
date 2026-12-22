package io.github.hazymorning.malu.ui.editor

internal data class Edit(val at: Int, val removed: String, val added: String) {
    val reversed get() = Edit(at, added, removed)

    /** A keyboard sends a whole word again for one letter, so what both have in common at their ends goes. */
    fun trimmed(): Edit {
        val head = removed.commonPrefixWith(added)
        val tail = removed.substring(head.length).commonSuffixWith(added.substring(head.length))
        return Edit(at + head.length, removed.substring(head.length).removeSuffix(tail), added.substring(head.length).removeSuffix(tail))
    }

    /** This edit and [next] as one, where both type on or both delete on; a new line starts a step of its own. */
    fun with(next: Edit): Edit? = when {
        '\n' in added || '\n' in next.added -> null
        removed.isEmpty() && next.removed.isEmpty() && next.at == at + added.length -> Edit(at, "", added + next.added)
        added.isEmpty() && next.added.isEmpty() && next.at + next.removed.length == at -> Edit(next.at, next.removed + removed, "")
        else -> null
    }
}

internal class History {
    private val done = ArrayDeque<Edit>()
    private val undone = ArrayDeque<Edit>()

    val canUndo get() = done.isNotEmpty()
    val canRedo get() = undone.isNotEmpty()

    fun record(edit: Edit) {
        val new = edit.trimmed()
        if (new.removed == new.added) return
        undone.clear()
        val joined = done.lastOrNull()?.with(new)
        if (joined != null) done[done.lastIndex] = joined else done += new
        if (done.size > MAX_STEPS) done.removeFirst()
    }

    fun undo(): Edit? = done.removeLastOrNull()?.also { undone += it }?.reversed

    fun redo(): Edit? = undone.removeLastOrNull()?.also { done += it }

    private companion object {
        const val MAX_STEPS = 200
    }
}
