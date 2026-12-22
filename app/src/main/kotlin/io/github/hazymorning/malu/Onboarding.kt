package io.github.hazymorning.malu

import io.github.hazymorning.malu.content.Cards
import io.github.hazymorning.malu.content.Examples
import io.github.hazymorning.malu.content.cards
import io.github.hazymorning.malu.content.Imported
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.CatalogStore
import io.github.hazymorning.malu.data.LibraryStore
import io.github.hazymorning.malu.data.SettingsStore
import io.github.hazymorning.malu.ha.ConnectionStatus
import io.github.hazymorning.malu.ha.HaConnection
import io.github.hazymorning.malu.ha.HomeReads
import io.github.hazymorning.malu.ha.NotConnectedException
import io.github.hazymorning.malu.ha.Rooms
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** How the dashboard starts, asked once after the first login. */
sealed interface Setup {
    data object Done : Setup
    data object Choose : Setup
    data class Building(val connecting: Boolean) : Setup
    data object Failed : Setup
}

/** What came of a dashboard the user chose or loaded, said once by whichever screen shows then. */
sealed interface StartNotice {
    data object Built : StartNotice

    /** The library was there before the first login, as Android restores it on a new phone. */
    data object Restored : StartNotice

    data class Imported(val count: Int, val lostFonts: Int) : StartNotice

    /** The Malu dashboard took the place of [former], which an undo brings back. */
    data class Replaced(val former: List<Block>) : StartNotice

    data object NotBuilt : StartNotice
}

/** The choice of how the dashboard starts, and the Malu dashboard built from the home. */
class Onboarding(
    private val scope: CoroutineScope,
    private val connection: HaConnection,
    private val catalog: CatalogStore,
    private val library: LibraryStore,
    private val settings: SettingsStore,
    private val homeName: () -> String?,
    private val texts: () -> Cards.Texts,
) {
    private val setupState = MutableStateFlow<Setup>(Setup.Done)
    val setup: StateFlow<Setup> = setupState.asStateFlow()

    private val noticeState = MutableStateFlow<StartNotice?>(null)
    val startNotice: StateFlow<StartNotice?> = noticeState.asStateFlow()

    private val examplesState = MutableStateFlow(false)
    val buildingExamples: StateFlow<Boolean> = examplesState.asStateFlow()

    private val asking: Boolean get() = setupState.value.let { it == Setup.Choose || it == Setup.Failed }

    /**
     * Asks how the dashboard starts, once the library is loaded after the first login. A library that is there already
     * stays as it is, and so does one that could not be read.
     */
    @Synchronized
    fun ask() {
        if (!library.loaded.value || settings.settings.value.examplesCreated || setupState.value != Setup.Done) return
        val current = library.library.value
        if (current.blocks.isEmpty() && !library.loadFailed.value) {
            setupState.value = Setup.Choose
            return
        }
        settings.update { it.copy(examplesCreated = true) }
        if (current.cards().isNotEmpty()) noticeState.value = StartNotice.Restored
    }

    fun buildMaluDashboard() {
        if (!asking) return
        setupState.value = Setup.Building(connecting = connection.status.value !is ConnectionStatus.Connected)
        scope.launch {
            setupState.value = try {
                withTimeoutOrNull(CONNECT_WAIT) { connection.status.first { it is ConnectionStatus.Connected } }
                setupState.value = Setup.Building(connecting = false)
                library.addAll(examples())
                // The dashboard is on the disk before the start counts as chosen.
                library.flush()
                chosen(StartNotice.Built)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Setup.Failed
            }
        }
    }

    fun startEmpty() {
        if (asking) setupState.value = chosen(null)
    }

    /** Starts with [backup], of whose fonts [lostFonts] could not be added; false when the start was chosen already. */
    suspend fun startWith(backup: Imported.Everything, lostFonts: Int = 0): Boolean {
        if (!asking) return false
        backup.replace(library, settings)
        // The dashboard is on the disk before the start counts as chosen.
        withContext(Dispatchers.IO) { library.flush() }
        setupState.value = chosen(StartNotice.Imported(backup.blocks.size, lostFonts))
        return true
    }

    fun noticeShown() {
        noticeState.value = null
    }

    /** Puts the Malu dashboard in place and keeps the former blocks switched off, also when the user leaves the screen meanwhile. */
    fun loadExamples() {
        if (!examplesState.compareAndSet(expect = false, update = true)) return
        scope.launch {
            try {
                val examples = examples()
                val former = library.library.value.blocks
                library.update { it.copy(blocks = former.map { block -> block.copy(enabled = false) } + examples) }
                noticeState.value = StartNotice.Replaced(former)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                noticeState.value = StartNotice.NotBuilt
            } finally {
                examplesState.value = false
            }
        }
    }

    /** Forgets the choice of the login that went. */
    fun reset() {
        setupState.value = Setup.Done
        noticeState.value = null
    }

    private fun chosen(notice: StartNotice?): Setup {
        settings.update { it.copy(examplesCreated = true) }
        noticeState.value = notice
        return Setup.Done
    }

    /** The Malu dashboard for this home; without a connection from the catalog fetched last, with the home as one room. */
    private suspend fun examples(): List<Block> = withContext(Dispatchers.Default) {
        val fresh = try {
            catalog.refresh()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        val known = fresh ?: catalog.catalog.value ?: throw NotConnectedException()
        val rooms = if (fresh != null) HomeReads.rooms(connection) else Rooms.NONE
        Examples.create(texts(), known, rooms, homeName() ?: HomeReads.config(connection)?.name)
    }

    private companion object {
        const val CONNECT_WAIT = 20_000L
    }
}
