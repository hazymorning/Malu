package io.github.hazymorning.malu.data

import io.github.hazymorning.malu.ha.ConnectionStatus
import io.github.hazymorning.malu.ha.EntityStore
import io.github.hazymorning.malu.ha.FakeHomeAssistant
import io.github.hazymorning.malu.ha.HaConnection
import io.github.hazymorning.malu.ha.answer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import okhttp3.OkHttpClient
import okhttp3.WebSocket
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds

class CatalogStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val home = FakeHomeAssistant()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val file by lazy { File(folder.root, "catalog.json") }

    private suspend fun connect(): HaConnection {
        val connection = HaConnection(lazyOf(OkHttpClient()), scope, { listOf(home.base) }, { _, _ -> "valid" }, EntityStore())
        connection.start()
        withTimeout(10_000) { connection.status.first { it is ConnectionStatus.Connected } }
        return connection
    }

    private fun fetches() = home.messages.count { it == "get_states" }

    /** A save under way ends before the folder goes. */
    @After
    fun stop() {
        runBlocking { scope.coroutineContext.job.cancelAndJoin() }
        home.close()
    }

    @Test
    fun aCatalogThatArrivesAfterTheStoreWasClearedIsDropped(): Unit = runBlocking {
        val actionsAsked = CompletableDeferred<Pair<WebSocket, JsonObject>>()
        home.on["get_services"] = { socket, message -> actionsAsked.complete(socket to message) }
        val connection = connect()
        val store = CatalogStore(file, connection, scope)

        val refresh = async { runCatching { store.refresh() } }
        val (socket, message) = withTimeout(10_000) { actionsAsked.await() }
        store.clear()
        socket.answer(message, "{}")

        assertTrue(withTimeout(10_000) { refresh.await() }.isFailure)
        assertNull(store.catalog.value)
        connection.stop()
    }

    @Test
    fun aStartFetchesNoCatalogWhileTheLastOneIsFreshEnough(): Unit = runBlocking {
        val connection = connect()
        CatalogStore(file, connection, scope).refresh()
        withTimeout(10_000) { while (!file.exists()) delay(10) }

        val next = CatalogStore(file, connection, scope)
        // The connection may stand before the file is read.
        next.refreshIfOlderThan(1.days)
        next.load()
        delay(300)
        assertEquals(1, fetches())
        next.refreshIfOlderThan(100.milliseconds)
        withTimeout(10_000) { while (fetches() < 2) delay(10) }
        connection.stop()
    }

    @Test
    fun anOldCatalogOrOneFromAClockSetBackSinceIsFetchedAgain(): Unit = runBlocking {
        val connection = connect()
        for ((times, fetched) in listOf(0L, System.currentTimeMillis() - 25.hours.inWholeMilliseconds, Long.MAX_VALUE).withIndex()) {
            val file = File(folder.root, "$fetched.json")
            JsonFile(file, Catalog.serializer()).tryWrite(Catalog(fetched = fetched))
            CatalogStore(file, connection, scope).apply { load() }.refreshIfOlderThan(1.days)
            withTimeout(10_000) { while (fetches() == times) delay(10) }
        }
        connection.stop()
    }
}
