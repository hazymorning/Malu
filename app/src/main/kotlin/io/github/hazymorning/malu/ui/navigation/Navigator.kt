package io.github.hazymorning.malu.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.Wish
import io.github.hazymorning.malu.ui.Route
import io.github.hazymorning.malu.util.attempt
import kotlinx.serialization.json.Json

/** The screens open over the dashboard, the last on top. */
@Stable
internal class Navigator(
    val stack: SnapshotStateList<Route>,
    val stateHolder: SaveableStateHolder,
    editing: MutableState<Boolean>,
    added: MutableState<String?>,
) {
    var editing by editing

    /** The card just added, until the dashboard has shown it. */
    var added by added

    /** What the user has just wished for on another screen, until the dashboard has taken it. */
    var wish by mutableStateOf<Wish?>(null)

    val top: Route? get() = stack.lastOrNull()

    fun open(route: Route) {
        stack.add(route)
    }

    fun back() {
        val closed = stack.removeLastOrNull() ?: return
        if (closed !in stack) stateHolder.removeState(closed.key)
        // Beside the settings, the connection shows without having been opened.
        if (closed == Route.Settings && Route.Connection !in stack) stateHolder.removeState(Route.Connection.key)
    }

    private fun backTo(size: Int) {
        while (stack.size > size) back()
    }

    fun closeSettings() {
        val settings = stack.lastIndexOf(Route.Settings)
        if (settings < 0) back() else backTo(settings)
    }

    fun openBeside(route: Route) {
        if (route == top) return
        backTo(stack.lastIndexOf(Route.Settings) + 1)
        open(route)
    }

    fun editDashboard() {
        backTo(0)
        editing = true
    }

    /** The answer shows on the dashboard, at the place that it is for. */
    fun wishFor(wish: Wish) {
        backTo(0)
        editing = false
        this.wish = wish
    }

    /** Added from the list of cards, that shows [card]; otherwise the dashboard does, in its edit mode. */
    fun cardAdded(card: Block) {
        if (stack.getOrNull(stack.lastIndex - 1) is Route.Blocks) return back()
        editDashboard()
        added = card.id
    }

    /** A card the user writes opens in the editor, in place of the screen it was added on. */
    fun ownCard(card: Block) {
        back()
        open(Route.Editor(card.id))
    }
}

@Composable
internal fun rememberNavigator(start: () -> Route?): Navigator {
    val stack = rememberSaveable(saver = StackSaver) { listOfNotNull(start()).toMutableStateList() }
    val stateHolder = rememberSaveableStateHolder()
    val editing = rememberSaveable { mutableStateOf(false) }
    val added = rememberSaveable { mutableStateOf<String?>(null) }
    return remember { Navigator(stack, stateHolder, editing, added) }
}

private val StackSaver = Saver<SnapshotStateList<Route>, List<String>>(
    save = { stack -> stack.map { it.key } },
    // A screen that only another release of the app knows is left out.
    restore = { keys -> keys.mapNotNull { attempt { Json.decodeFromString<Route>(it) }.getOrNull() }.toMutableStateList() },
)
