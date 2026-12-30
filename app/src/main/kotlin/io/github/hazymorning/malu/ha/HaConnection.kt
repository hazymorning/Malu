package io.github.hazymorning.malu.ha

import io.github.hazymorning.malu.StartLog
import io.github.hazymorning.malu.util.attempt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.io.IOException
import java.security.cert.X509Certificate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

sealed interface ConnectionStatus {
    data object Idle : ConnectionStatus
    data object Connecting : ConnectionStatus
    data class Connected(val baseUrl: HttpUrl) : ConnectionStatus
    data object Offline : ConnectionStatus
    data object LoginRequired : ConnectionStatus

    data class CertificateChanged(val host: String, val port: Int, val certificate: X509Certificate) : ConnectionStatus
}

fun interface Credentials {
    suspend fun accessToken(base: HttpUrl, refresh: Boolean): String

    /** The same while [base] has yet to answer: whatever needs that waits for [answered]. */
    suspend fun accessToken(base: HttpUrl, refresh: Boolean, answered: suspend () -> Unit): String {
        answered()
        return accessToken(base, refresh)
    }

    /** [base] also refused the renewed login. */
    fun refused(base: HttpUrl) {}
}

class HaError(val code: String, message: String, val translationKey: String? = null) : Exception(message)

class NotConnectedException : IOException("not connected")

class HaConnection(
    client: Lazy<OkHttpClient>,
    private val scope: CoroutineScope,
    private val endpoints: () -> List<HttpUrl>,
    private val credentials: Credentials,
    private val entities: EntityStore,
) {
    private val http by client
    val status: StateFlow<ConnectionStatus>
        field = MutableStateFlow<ConnectionStatus>(ConnectionStatus.Idle)

    private val followed = MutableStateFlow<Set<String>?>(null)
    private val session = MutableStateFlow<Session?>(null)
    private val turn = Mutex()
    private var loop: Job? = null

    @Synchronized
    fun start() {
        if (status.value != ConnectionStatus.Connecting && status.value !is ConnectionStatus.Connected) begin()
    }

    @Synchronized
    fun stop() {
        loop?.cancel()
        status.value = ConnectionStatus.Idle
    }

    /** Stops, and returns once nothing of the last session can reach the entities any more. */
    suspend fun stopAndWait() {
        stop()
        turn.withLock {}
    }

    /**
     * Starts over, as the attempt under way may lead the wrong way now. A connection that stands is only given up for
     * [closeSession].
     */
    @Synchronized
    fun retry(closeSession: Boolean = false) {
        if (status.value != ConnectionStatus.Idle && (closeSession || status.value !is ConnectionStatus.Connected)) begin()
    }

    private fun begin() {
        loop?.cancel()
        status.value = ConnectionStatus.Connecting
        loop = scope.launch { turn.withLock { run() } }
    }

    fun follow(ids: Set<String>) {
        followed.value = ids
    }

    /**
     * Scripts may run for minutes, so only a lost connection ends the wait for the answer. When Home Assistant says
     * the action handles [returnResponse] the other way, it is asked once more that way.
     */
    suspend fun callService(
        domain: String,
        service: String,
        data: JsonObject,
        target: JsonObject?,
        returnResponse: Boolean = false,
    ): JsonElement? {
        suspend fun call(returnResponse: Boolean) = request(
            command("call_service") {
                put("domain", domain)
                put("service", service)
                put("service_data", data)
                if (target != null) put("target", target)
                if (returnResponse) put("return_response", true)
            },
            timeout = null,
        )
        return try {
            call(returnResponse)
        } catch (e: HaError) {
            when (e.translationKey) {
                "service_lacks_response_request" -> call(returnResponse = true)
                "service_does_not_support_response" -> call(returnResponse = false)
                else -> throw e
            }
        }
    }

    suspend fun request(command: JsonObject, timeout: Long? = REQUEST_TIMEOUT): JsonElement? {
        val live = withTimeoutOrNull(CONNECT_WAIT) { session.first { it != null } } ?: throw NotConnectedException()
        return live.request(command, timeout)
    }

    private suspend fun report(next: ConnectionStatus) {
        val job = currentCoroutineContext().job
        synchronized(this) { if (job.isActive) status.value = next }
    }

    private suspend fun run() {
        var failures = 0
        var refreshToken = false
        while (true) {
            report(ConnectionStatus.Connecting)
            io.github.hazymorning.malu.StartLog.mark("attempt")
            val end = attempt { connect(refreshToken) }.getOrElse { e ->
                when (e) {
                    is AuthRejectedException -> return report(ConnectionStatus.LoginRequired)
                    is CertificateChangedException -> return report(ConnectionStatus.CertificateChanged(e.host, e.port, e.certificate))
                    else -> End.FAILED
                }
            }
            io.github.hazymorning.malu.StartLog.mark("attempt ends: $end")
            refreshToken = end == End.TOKEN_REFUSED
            if (refreshToken) continue
            failures = if (end == End.CLOSED) 0 else failures + 1
            // The next attempt follows at once as long as one failure may be all there is: a session that ends while the
            // phone is put away, or Android keeping an app out of the network for a moment as it starts.
            if (failures > SHORT_PAUSES) report(ConnectionStatus.Offline)
            delay(PAUSES[failures.coerceAtMost(PAUSES.lastIndex)])
        }
    }

    private suspend fun connect(refreshToken: Boolean): End = coroutineScope {
        val addresses = endpoints()
        val first = addresses.firstOrNull() ?: return@coroutineScope End.FAILED
        // A login that ran out is renewed while the socket opens, as the one takes about as long as the other.
        val answered = CompletableDeferred<Unit>()
        val early = async { attempt { credentials.accessToken(first, refreshToken, answered::await) } }
        val opened = open(addresses)
        io.github.hazymorning.malu.StartLog.mark("socket open")
        val live = Session(opened.socket, entities)
        try {
            if (opened.answer() != "auth_required") return@coroutineScope End.FAILED
            // The phone may have left the network that allowed http while the socket opened.
            if (!opened.base.isHttps && opened.base !in endpoints()) return@coroutineScope End.FAILED
            val token = if (opened.base == first) {
                answered.complete(Unit)
                early.await().getOrThrow()
            } else {
                early.cancel()
                credentials.accessToken(opened.base, refreshToken)
            }
            io.github.hazymorning.malu.StartLog.mark("token there, follows ${followed.value?.size}")
            opened.socket.send(command("auth") { put("access_token", token) }.toString())
            // Home Assistant takes what comes right behind a login once it has let the app in, which spares a round trip.
            live.send(command("supported_features") { putJsonObject("features") { put("coalesce_messages", 1) } })
            followed.value?.ifEmpty { null }?.let(live::follow)
            refusal(opened, refreshToken)?.let { return@coroutineScope it }
            session.value = live
            io.github.hazymorning.malu.StartLog.mark("let in")
            report(ConnectionStatus.Connected(opened.base))
            val since = TimeSource.Monotonic.markNow()
            launch {
                // Right after a start, Home Assistant accepts connections before its integrations add their entities.
                launch {
                    while (!running(live)) delay(STARTUP_CHECK)
                    entities.settle()
                }
                followed.collect { ids -> if (ids != null) live.follow(ids) }
            }
            for (frame in opened.messages) live.dispatch(frame)
            // Only a session that lasted counts as one; a server that drops each socket at once is waited for longer.
            if (since.elapsedNow() >= STEADY) End.CLOSED else End.FAILED
        } catch (e: TimeoutCancellationException) {
            End.FAILED
        } finally {
            coroutineContext.cancelChildren()
            session.value = null
            live.close()
            entities.offline()
        }
    }

    /** Null once Home Assistant has let the app in. */
    private suspend fun refusal(opened: Opened, refreshToken: Boolean): End? =
        when (opened.answer()) {
            "auth_ok" -> null
            "auth_invalid" -> {
                // A refused token is renewed once; refused again, the login only goes on where another address is left.
                if (refreshToken) {
                    credentials.refused(opened.base)
                    if (opened.base in endpoints()) throw AuthRejectedException("refused")
                }
                End.TOKEN_REFUSED
            }
            else -> End.FAILED
        }

    /** A server that does not say it is starting counts as running, so that the IDs it lacks show as missing. */
    private suspend fun running(live: Session): Boolean = attempt {
        val config = live.request(command("get_config"), REQUEST_TIMEOUT) as? JsonObject
        config?.text("state").let { it == null || it == "RUNNING" }
    }.getOrDefault(true)

    private suspend fun open(addresses: List<HttpUrl>): Opened = coroutineScope {
        val winner = CompletableDeferred<Opened>()
        val failures = AtomicInteger(0)
        val changed = AtomicReference<CertificateChangedException>()
        val attempts = addresses.mapIndexed { index, base ->
            launch {
                delay(index * HEAD_START)
                attempt { openSocket(base) }.onSuccess { if (!winner.complete(it)) it.socket.cancel() }.onFailure { e ->
                    e.certificateChange()?.let(changed::set)
                    // Of all failures, a changed certificate is the one the user can mend, so it is the one told.
                    if (failures.incrementAndGet() == addresses.size) winner.completeExceptionally(changed.get() ?: e)
                }
            }
        }
        try {
            winner.await()
        } finally {
            attempts.forEach { it.cancel() }
        }
    }

    private suspend fun openSocket(base: HttpUrl): Opened {
        val opened = CompletableDeferred<Unit>()
        val messages = Channel<List<JsonObject>>(Channel.UNLIMITED)
        val request = Request.Builder().url(base.newBuilder().encodedPath("/api/websocket").build()).build()
        val socket = http.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                opened.complete(Unit)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                // With coalescing on, Home Assistant sends several messages as one array.
                when (val parsed = runCatching { HaJson.parseToJsonElement(text) }.getOrNull()) {
                    is JsonArray -> messages.trySend(parsed.filterIsInstance<JsonObject>())
                    is JsonObject -> messages.trySend(listOf(parsed))
                    else -> Unit
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                messages.close()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                messages.close()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                opened.completeExceptionally(t)
                messages.close()
            }
        })
        try {
            opened.await()
        } catch (e: Throwable) {
            socket.cancel()
            throw e
        }
        return Opened(base, socket, messages)
    }

    private class Opened(val base: HttpUrl, val socket: WebSocket, val messages: ReceiveChannel<List<JsonObject>>) {
        suspend fun answer(): String? = withTimeout(HANDSHAKE_TIMEOUT) { messages.receive() }.singleOrNull()?.type
    }

    private enum class End { TOKEN_REFUSED, CLOSED, FAILED }

    internal class Session(private val socket: WebSocket, private val entities: EntityStore) {
        private var lastId = 0
        private val pending = ConcurrentHashMap<Int, CompletableDeferred<JsonObject>>()
        private val subscribed = HashSet<String>()
        private val announcing = HashMap<Int, Set<String>>()
        private var announced = false
        private var closed = false

        /** Home Assistant refuses an ID lower than one it already saw, so each is taken and sent in one go. */
        @Synchronized
        fun send(command: JsonObject, register: (Int) -> Unit = {}): Int {
            val id = ++lastId
            register(id)
            if (closed || !socket.send(JsonObject(command + ("id" to JsonPrimitive(id))).toString())) throw NotConnectedException()
            return id
        }

        suspend fun request(command: JsonObject, timeout: Long?): JsonElement? {
            val answer = CompletableDeferred<JsonObject>()
            var id = 0
            try {
                send(command) {
                    id = it
                    pending[it] = answer
                }
                val result = if (timeout == null) {
                    answer.await()
                } else {
                    withTimeoutOrNull(timeout) { answer.await() } ?: throw IOException("timeout")
                }
                if (result["success"] != JsonPrimitive(true)) {
                    val error = result["error"] as? JsonObject
                    throw HaError(
                        error?.text("code") ?: "unknown",
                        error?.text("message") ?: "failed",
                        error?.text("translation_key"),
                    )
                }
                return result["result"]
            } finally {
                pending.remove(id)
            }
        }

        /** IDs no longer wanted stay subscribed until the next session. */
        @Synchronized
        fun follow(ids: Set<String>) {
            if (closed) return
            val adding = ids.filterTo(HashSet()) { EntityIdPattern.matches(it) && it !in subscribed }
            if (adding.isEmpty()) {
                // An empty list would subscribe to every entity; following none is known at once.
                if (subscribed.isEmpty() && !announced) announce(emptySet(), JsonObject(emptyMap()))
                return
            }
            subscribed += adding
            val id = send(command("subscribe_entities") { putJsonArray("entity_ids") { adding.sorted().forEach { add(JsonPrimitive(it)) } } })
            announcing[id] = adding
        }

        @Synchronized
        fun dispatch(frame: List<JsonObject>) {
            val changes = ArrayList<JsonObject>()
            for (message in frame) {
                val id = message["id"].asInt() ?: continue
                if (message.type == "result") {
                    pending[id]?.complete(message)
                    // The next follow asks again for the IDs of a refused subscription.
                    if (message["success"] != JsonPrimitive(true)) announcing.remove(id)?.let { subscribed -= it }
                    continue
                }
                val event = (message["event"] as? JsonObject)?.takeIf { message.type == "event" } ?: continue
                val ids = announcing.remove(id)
                if (ids == null) {
                    changes += event
                } else {
                    entities.apply(changes)
                    changes.clear()
                    announce(ids, event)
                }
            }
            entities.apply(changes)
        }

        private fun announce(ids: Set<String>, event: JsonObject) {
            entities.announce(ids, event, if (announced) null else subscribed.toSet())
            announced = true
        }

        @Synchronized
        fun close() {
            closed = true
            socket.cancel()
            pending.values.forEach { it.completeExceptionally(NotConnectedException()) }
        }
    }

    private companion object {
        const val HEAD_START = 150L
        const val HANDSHAKE_TIMEOUT = 10_000L
        const val REQUEST_TIMEOUT = 15_000L
        const val CONNECT_WAIT = 5_000L
        const val STARTUP_CHECK = 2_000L
        val STEADY = 30.seconds
        /** By the failures in a row. */
        val PAUSES = longArrayOf(0, 50, 150, 400, 1_000, 2_000, 4_000, 7_000, 10_000)
        const val SHORT_PAUSES = 2
    }
}

private val JsonObject.type: String? get() = text("type")

internal fun command(type: String, build: JsonObjectBuilder.() -> Unit = {}): JsonObject = buildJsonObject {
    put("type", type)
    build()
}
