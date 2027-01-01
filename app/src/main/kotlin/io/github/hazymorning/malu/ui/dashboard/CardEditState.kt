package io.github.hazymorning.malu.ui.dashboard

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalResources
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.Library
import io.github.hazymorning.malu.data.LibraryStore
import io.github.hazymorning.malu.ui.Toaster
import kotlinx.coroutines.flow.first

@Stable
internal class CardEditState(
    private val library: LibraryStore,
    private val toaster: Toaster,
    private val resources: Resources,
    chosen: MutableState<String?>,
    marked: MutableState<String?>,
) {
    var chosen by chosen
        private set

    /** A card just added or changed: outlined on the page, its sheet closed, so that the person sees what they made. */
    var marked by marked
        private set

    var renaming by mutableStateOf<String?>(null)

    private var leads by mutableStateOf<Pair<String, List<String>>?>(null)
    private val removals = RecentRemovals()

    fun choose(id: String, leads: List<String>) {
        this.leads = id to leads
        chosen = id
        mark(null)
    }

    fun leadsOf(card: Block): List<String> = leads?.takeIf { it.first == card.id }?.second.orEmpty()

    fun close() {
        chosen = null
    }

    fun mark(id: String?) {
        marked = id
    }

    fun added(id: String) {
        mark(id)
        library.library.value[id]?.let { card -> toaster.say(R.string.card_added, card.name, undo = { library.delete(id) }) }
    }

    fun remove(id: String) {
        val removed = library.delete(id) ?: return
        if (chosen == id) close()
        val together = removals.add(removed)
        val text = if (together.size == 1) {
            resources.getString(R.string.block_deleted, removed.block.name)
        } else {
            resources.getQuantityString(R.plurals.cards_deleted, together.size, together.size)
        }
        toaster.say(text, undo = {
            library.restore(together)
            removals.restored(together)
        })
    }

    fun end() {
        close()
        mark(null)
        removals.clear()
    }

    fun duplicate(card: Block) {
        chosen = library.duplicate(card.id, resources.getString(R.string.block_copy_name, card.name))?.id
    }

    fun hide(card: Block) {
        close()
        library.setEnabled(card.id, false)
        toaster.say(R.string.module_hidden, card.name, undo = { library.setEnabled(card.id, true) })
    }

    fun move(card: Block, up: Boolean) {
        val (from, to) = library.library.value.step(card, up) ?: return
        library.move(BlockKind.MODULE, from, to)
    }
}

/** One place [up] or down for [card], past hidden ones, so that every move changes what the dashboard shows; null at either end. */
internal fun Library.step(card: Block, up: Boolean): Pair<Int, Int>? {
    val cards = of(BlockKind.MODULE)
    val from = cards.indexOfFirst { it.id == card.id }.takeIf { it >= 0 } ?: return null
    val candidates = if (up) from - 1 downTo 0 else from + 1..cards.lastIndex
    return candidates.firstOrNull { cards[it].enabled }?.let { from to it }
}

@Composable
internal fun rememberCardEditState(library: LibraryStore, toaster: Toaster): CardEditState {
    val resources = LocalResources.current
    val chosen = rememberSaveable { mutableStateOf<String?>(null) }
    val marked = rememberSaveable { mutableStateOf<String?>(null) }
    return remember { CardEditState(library, toaster, resources, chosen, marked) }
}

/**
 * The cards removed in one session of editing the dashboard. The Undo for the last one brings them all back, so that a
 * page that removes one card after another, one for each touch, cannot leave all but the last beyond undoing.
 */
internal class RecentRemovals {
    private var removed: List<LibraryStore.Removed> = emptyList()

    fun add(one: LibraryStore.Removed): List<LibraryStore.Removed> = (removed + one).also { removed = it }

    fun restored(these: List<LibraryStore.Removed>) {
        removed = removed - these.toSet()
    }

    fun clear() {
        removed = emptyList()
    }
}
