package io.github.hazymorning.malu.ha

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList

class HaConnectionTest {
    private val home = FakeHomeAssistant()
    private val base = home.base
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @After
    fun stop() {
        scope.cancel()
        home.close()
    }

    @Test
    fun aRefusedLoginIsRenewedOnceAndThenNeedsANewLogin(): Unit = runBlocking {
        val login = Login { "refused" }
        val connection = home.connection(scope, credentials = login)
        connection.start()
        withTimeout(10_000) { connection.status.first { it == ConnectionStatus.LoginRequired } }
        // At once, as nothing is left to wait for.
        withTimeout(1_000) { connection.contact.first { it == Contact.LOST } }
        assertEquals(listOf(false, true), login.asked)
        assertEquals(listOf(base), login.refusedAt)
    }

    @Test
    fun anAddressThatTakesTheRenewedLoginRefusedNothing(): Unit = runBlocking {
        val login = Login { refresh -> if (refresh) "valid" else "refused" }
        val connection = home.connection(scope, credentials = login)
        connection.start()
        connection.connected()
        assertEquals(emptyList<HttpUrl>(), login.refusedAt)
        connection.stop()
    }

    @Test
    fun anotherAddressGoesOnWhereOneRefusesTheRenewedLogin(): Unit = runBlocking {
        FakeHomeAssistant().use { other ->
            other.valid.clear()
            val login = Login { "valid" }
            val addresses = { listOf(other.base, base) - login.refusedAt.toSet() }
            val connection = HaConnection(lazyOf(OkHttpClient()), scope, addresses, login, EntityStore())
            connection.start()
            withTimeout(10_000) { connection.status.first { it == ConnectionStatus.Connected(base) } }
            assertEquals(listOf(other.base), login.refusedAt)
            connection.stop()
        }
    }

    @Test
    fun aRetryAfterARefusedLoginConnectsWithTheNewOne(): Unit = runBlocking {
        var token = "expired"
        val connection = home.connection(scope, credentials = { _, _ -> token })
        connection.start()
        withTimeout(10_000) { connection.status.first { it == ConnectionStatus.LoginRequired } }
        token = "valid"
        connection.retry()
        connection.connected()
        connection.stop()
    }

    @Test
    fun startingOverIsNoFailureAndNeverWaits(): Unit = runBlocking {
        val connection = home.connection(scope)
        connection.start()
        withTimeout(10_000) { home.logins.first { it == 1 } }
        withTimeout(8_000) {
            for (login in 2..7) {
                connection.status.first { it is ConnectionStatus.Connected }
                connection.retry(closeSession = true)
                home.logins.first { it == login }
            }
        }
        connection.stop()
    }

    @Test
    fun anotherNetworkEndsAnAttemptOnTheOneBefore(): Unit = runBlocking {
        // It takes the connection and never answers, as a network does that the phone just left.
        ServerSocket(0).use { left ->
            var addresses = listOf(base.newBuilder().port(left.localPort).build())
            val connection = HaConnection(lazyOf(OkHttpClient()), scope, { addresses }, { _, _ -> "valid" }, EntityStore())
            connection.start()
            delay(300)
            addresses = listOf(base)
            connection.retry(closeSession = true)
            withTimeout(8_000) { connection.status.first { it is ConnectionStatus.Connected } }
            connection.stop()
        }
    }

    @Test
    fun oneStartIsEnoughAndNothingButAStartEndsAStop(): Unit = runBlocking {
        val connection = home.connection(scope)
        connection.start()
        connection.start()
        connection.connected()
        connection.stop()
        connection.retry()
        connection.retry(closeSession = true)
        delay(300)
        assertEquals(ConnectionStatus.Idle, connection.status.value)
        assertEquals(1, home.logins.value)
    }

    @Test
    fun anActionAfterTheEndOfItsSessionFailsAtOnce(): Unit = runBlocking {
        val socket = OkHttpClient().newWebSocket(Request.Builder().url(base).build(), object : WebSocketListener() {})
        // OkHttp takes messages until it notices that the socket is gone, which this one never does.
        val session = HaConnection.Session(object : WebSocket by socket { override fun cancel() = Unit }, EntityStore())
        session.close()
        val action = scope.async { runCatching { session.request(JsonObject(emptyMap()), timeout = null) } }
        assertTrue(withTimeout(10_000) { action.await() }.exceptionOrNull() is NotConnectedException)
    }

    @Test
    fun theStatesComeBeforeHomeAssistantSaysWhetherItRuns(): Unit = runBlocking {
        val asked = CompletableDeferred<Pair<WebSocket, JsonObject>>()
        home.on["get_config"] = { socket, message -> asked.complete(socket to message) }
        val store = EntityStore()
        val connection = home.connection(scope, store)
        connection.follow(setOf("light.kitchen", "light.gone"))
        connection.start()
        val states = withTimeout(10_000) { store.snapshot.first { it.live } }
        assertEquals(setOf("light.kitchen"), states.entities.keys)
        assertEquals(emptySet<String>(), states.missing)
        val (socket, message) = withTimeout(10_000) { asked.await() }
        socket.answer(message, """{"state":"RUNNING"}""")
        withTimeout(10_000) { store.snapshot.first { it.missing == setOf("light.gone") } }
        connection.stop()
    }

    @Test
    fun theStatesAreAskedForRightBehindTheLogin(): Unit = runBlocking {
        // Home Assistant answers nothing before it has let the app in.
        home.on["auth"] = { _, _ -> }
        home.on["supported_features"] = { _, _ -> }
        home.on["subscribe_entities"] = { socket, message ->
            socket.send("""{"type":"auth_ok"}""")
            socket.send("""{"id":${message["id"]},"type":"event","event":{"a":{"light.kitchen":{"s":"on"}}}}""")
        }
        val store = EntityStore()
        val connection = home.connection(scope, store)
        connection.follow(setOf("light.kitchen"))
        connection.start()
        withTimeout(10_000) { store.snapshot.first { it.live } }
        assertEquals(listOf("auth", "supported_features", "subscribe_entities"), home.messages.take(3))
        connection.stop()
    }

    @Test
    fun eachStartSeeksTheHomeUntilItsStatesCome(): Unit = runBlocking {
        val asked = Channel<Pair<WebSocket, JsonObject>>(Channel.UNLIMITED)
        home.on["subscribe_entities"] = { socket, message -> asked.trySend(socket to message) }
        val connection = home.connection(scope)
        connection.follow(setOf("light.kitchen"))
        assertEquals(Contact.NONE, connection.contact.value)
        repeat(2) {
            connection.start()
            assertEquals(Contact.SOUGHT, connection.contact.value)
            val (socket, message) = withTimeout(10_000) { asked.receive() }
            connection.connected()
            assertNotEquals("a login alone says nothing of the home", Contact.MADE, connection.contact.value)
            socket.send("""{"id":${message["id"]},"type":"event","event":{"a":{}}}""")
            withTimeout(10_000) { connection.contact.first { it == Contact.MADE } }
            connection.stop()
            assertEquals(Contact.NONE, connection.contact.value)
        }
    }

    @Test
    fun aConnectionThatComesBackAtOnceWasNeverLost(): Unit = runBlocking {
        val connection = home.connection(scope)
        connection.follow(setOf("light.kitchen"))
        connection.start()
        withTimeout(10_000) { connection.contact.first { it == Contact.MADE } }
        val told = CopyOnWriteArrayList<Contact>()
        scope.launch(Dispatchers.Unconfined) { connection.contact.collect(told::add) }
        for (login in 2..4) {
            connection.retry(closeSession = true)
            withTimeout(10_000) { home.logins.first { it == login } }
            connection.connected()
        }
        assertEquals(listOf(Contact.MADE), told)
        connection.stop()
    }

    @Test
    fun aHomeThatStaysSilentIsLostUntilItsStatesCome(): Unit = runBlocking {
        val asked = CompletableDeferred<Pair<WebSocket, JsonObject>>()
        home.on["subscribe_entities"] = { socket, message -> asked.complete(socket to message) }
        ServerSocket(0).use { silent ->
            var addresses = listOf(base.newBuilder().port(silent.localPort).build())
            val connection = HaConnection(lazyOf(OkHttpClient()), scope, { addresses }, { _, _ -> "valid" }, EntityStore())
            connection.follow(setOf("light.kitchen"))
            val start = System.nanoTime()
            connection.start()
            delay(1_000)
            connection.retry(closeSession = true)
            withTimeout(10_000) { connection.contact.first { it == Contact.LOST } }
            val waited = (System.nanoTime() - start) / 1_000_000
            assertTrue("another try grants no more time: $waited ms", waited in 2_000 until 3_000)
            addresses = listOf(base)
            connection.retry()
            val (socket, message) = withTimeout(10_000) { asked.await() }
            assertEquals("another try finds nothing yet", Contact.LOST, connection.contact.value)
            socket.send("""{"id":${message["id"]},"type":"event","event":{"a":{}}}""")
            withTimeout(10_000) { connection.contact.first { it == Contact.MADE } }
            connection.stop()
        }
    }

    @Test
    fun followingMoreSubscribesOnlyTheEntitiesNotFollowedYet(): Unit = runBlocking {
        val store = EntityStore()
        val connection = home.connection(scope, store)
        connection.follow(setOf("light.kitchen", "sensor.unknown"))
        connection.start()
        withTimeout(10_000) { store.snapshot.first { it.missing == setOf("sensor.unknown") } }
        connection.follow(setOf("light.kitchen", "light.hall", "sensor.later"))
        withTimeout(10_000) { store.snapshot.first { "light.hall" in it.entities } }
        assertEquals(listOf(listOf("light.kitchen", "sensor.unknown"), listOf("light.hall", "sensor.later")), home.subscriptions)
        assertEquals(setOf("sensor.unknown", "sensor.later"), store.snapshot.value.missing)
        assertEquals("on", store.snapshot.value.entities.getValue("light.kitchen").state)
        connection.stop()
    }

    @Test
    fun entitiesLetGoStaySubscribedSoOnlyNewOnesAreAskedFor(): Unit = runBlocking {
        val store = EntityStore()
        val connection = home.connection(scope, store)
        connection.follow(setOf("light.kitchen", "light.hall"))
        connection.start()
        withTimeout(10_000) { store.snapshot.first { "light.hall" in it.entities } }
        // The catalog arrives: the IDs of the last run are let go, and the library names one more.
        connection.follow(setOf("light.kitchen", "sensor.new"))
        withTimeout(10_000) { store.snapshot.first { "sensor.new" in it.missing } }
        // A page asks again for an entity that was let go.
        connection.follow(setOf("light.kitchen", "light.hall", "sensor.new", "sensor.later"))
        withTimeout(10_000) { store.snapshot.first { "sensor.later" in it.missing } }
        assertEquals(listOf(listOf("light.hall", "light.kitchen"), listOf("sensor.new"), listOf("sensor.later")), home.subscriptions)
        connection.stop()
    }

    @Test
    fun aChangedCertificateIsToldOverOtherFailuresUntilTheNewOneIsTrusted(): Unit = runBlocking {
        val shown = HeldCertificate.Builder().commonName("homeassistant").build()
        FakeHomeAssistant(shown).use { secure ->
            val url = secure.base
            // The address tried second fails last, as nothing listens there.
            val nowhere = url.newBuilder().port(ServerSocket(0).use { it.localPort }).build()
            val before = HeldCertificate.Builder().commonName("homeassistant").build()
            var trusted = listOf(TrustedCertificate(url.host, url.port, ServerTrust.sha256(before.certificate)))
            val client = httpClient(ServerTrust { trusted })
            val connection = HaConnection(lazyOf(client), scope, { listOf(url, nowhere) }, { _, _ -> "valid" }, EntityStore())
            connection.start()
            val changed = withTimeout(10_000) { connection.status.first { it is ConnectionStatus.CertificateChanged } }
            assertEquals(ConnectionStatus.CertificateChanged(url.host, url.port, shown.certificate), changed)
            trusted = listOf(TrustedCertificate(url.host, url.port, ServerTrust.sha256(shown.certificate)))
            connection.retry()
            connection.connected()
            connection.stop()
        }
    }

    @Test
    fun nothingOfTheLastSessionReachesTheEntitiesAfterAStopThatWaited(): Unit = runBlocking {
        home.on["get_config"] = { socket, message ->
            socket.answer(message, """{"state":"RUNNING"}""")
            // In a large home, changes come faster than the app takes them, so some still wait when it stops.
            val lamps = (1..10_000).joinToString(",") { """"light.lamp_$it":{"s":"on"}""" }
            socket.send("""{"id":2,"type":"event","event":{"a":{$lamps}}}""")
            repeat(1_000) { socket.send("""{"id":2,"type":"event","event":{"a":{"light.kitchen":{"s":"$it"}}}}""") }
        }
        val store = EntityStore()
        val connection = home.connection(scope, store)
        connection.follow(setOf("light.kitchen"))
        connection.start()
        withTimeout(10_000) { store.snapshot.first { it.entities["light.kitchen"]?.state?.toIntOrNull() != null } }
        connection.stopAndWait()
        store.clear()
        delay(200)
        assertEquals(EntitySnapshot(), store.snapshot.value)
    }

    private class Login(private val token: (refresh: Boolean) -> String) : Credentials {
        val asked = CopyOnWriteArrayList<Boolean>()
        val refusedAt = CopyOnWriteArrayList<HttpUrl>()

        override suspend fun accessToken(base: HttpUrl, refresh: Boolean): String {
            asked += refresh
            return token(refresh)
        }

        override fun refused(base: HttpUrl) {
            refusedAt += base
        }
    }
}
