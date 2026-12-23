package io.github.hazymorning.malu

import io.github.hazymorning.malu.content.Cards
import io.github.hazymorning.malu.content.Examples
import io.github.hazymorning.malu.content.Imported
import io.github.hazymorning.malu.content.cards
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.CatalogStore
import io.github.hazymorning.malu.data.LibraryStore
import io.github.hazymorning.malu.data.SettingsStore
import io.github.hazymorning.malu.ha.ConnectionStatus
import io.github.hazymorning.malu.ha.HaConnection
import io.github.hazymorning.malu.ha.HomeReads
import io.github.hazymorning.malu.ha.NotConnectedException
import io.github.hazymorning.malu.ha.Rooms
import io.github.hazymorning.malu.util.attempt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

sealed interface Setup {
    data object Done : Setup
    data object Choose : Setup
    data class Building(val connecting: Boolean) : Setup
    data object Failed : Setup
}

sealed interface StartNotice {
    data object Built : StartNotice

    /** The library was there before the first login, as Android restores it on a new phone. */
    data object Restored : StartNotice

    data class Imported(val count: Int, val lostFonts: Int) : StartNotice

    data class Replaced(val former: List<Block>) : StartNotice

    data object NotBuilt : StartNotice
}

class Onboarding(
    private val scope: CoroutineScope,
    private val connection: HaConnection,
    private val catalog: CatalogStore,
    private val library: LibraryStore,
    private val settings: SettingsStore,
    private val homeName: () -> String?,
    private val texts: () -> Cards.Texts,
) {
    val setup: StateFlow<Setup>
        field = MutableStateFlow<Setup>(Setup.Done)

    val startNotice: StateFlow<StartNotice?>
        field = MutableStateFlow<StartNotice?>(null)

    val buildingExamples: StateFlow<Boolean>
        field = MutableStateFlow(false)

    private val asking: Boolean get() = setup.value.let { it == Setup.Choose || it == Setup.Failed }

    /** A library that is there already stays as it is, and so does one that could not be read. */
    @Synchronized
    fun ask() {
        if (!library.loaded.value || settings.settings.value.examplesCreated || setup.value != Setup.Done) return
        val current = library.library.value
        if (current.blocks.isEmpty() && !library.loadFailed.value) {
            setup.value = Setup.Choose
            return
        }
        settings.update { it.copy(examplesCreated = true) }
        if (current.cards().isNotEmpty()) startNotice.value = StartNotice.Restored
    }

    fun buildMaluDashboard() {
        if (!asking) return
        setup.value = Setup.Building(connecting = connection.status.value !is ConnectionStatus.Connected)
        scope.launch {
            setup.value = attempt {
                withTimeoutOrNull(CONNECT_WAIT) { connection.status.first { it is ConnectionStatus.Connected } }
                setup.value = Setup.Building(connecting = false)
                library.addAll(examples())
                library.flush()
                chosen(StartNotice.Built)
            }.getOrDefault(Setup.Failed)
        }
    }

    fun startEmpty() {
        if (asking) setup.value = chosen(null)
    }

    suspend fun startWith(backup: Imported.Everything, lostFonts: Int = 0): Boolean {
        if (!asking) return false
        backup.replace(library, settings)
        withContext(Dispatchers.IO) { library.flush() }
        setup.value = chosen(StartNotice.Imported(backup.blocks.size, lostFonts))
        return true
    }

    fun noticeShown() {
        startNotice.value = null
    }

    /** The former blocks stay, switched off. */
    fun loadExamples() {
        if (!buildingExamples.compareAndSet(expect = false, update = true)) return
        scope.launch {
            try {
                startNotice.value = attempt {
                    val examples = examples()
                    val former = library.library.value.blocks
                    library.update { it.copy(blocks = former.map { block -> block.copy(enabled = false) } + examples) }
                    StartNotice.Replaced(former)
                }.getOrDefault(StartNotice.NotBuilt)
            } finally {
                buildingExamples.value = false
            }
        }
    }

    fun reset() {
        setup.value = Setup.Done
        startNotice.value = null
    }

    /** The dashboard is on the disk by now, or an app that ends here would never ask again and start empty. */
    private fun chosen(notice: StartNotice?): Setup {
        settings.update { it.copy(examplesCreated = true) }
        startNotice.value = notice
        return Setup.Done
    }

    /** Without a connection it comes from the catalog fetched last, with the home as one room. */
    private suspend fun examples(): List<Block> = withContext(Dispatchers.Default) {
        val fresh = attempt { catalog.refresh() }.getOrNull()
        val known = fresh ?: catalog.catalog.value ?: throw NotConnectedException()
        val rooms = if (fresh != null) HomeReads.rooms(connection) else Rooms.NONE
        Examples.create(texts(), known, rooms, homeName() ?: HomeReads.config(connection)?.name)
    }

    private companion object {
        const val CONNECT_WAIT = 20_000L
    }
}
