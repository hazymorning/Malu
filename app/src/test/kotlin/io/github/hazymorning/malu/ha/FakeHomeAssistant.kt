package io.github.hazymorning.malu.ha

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import java.io.Closeable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CopyOnWriteArraySet

internal class FakeHomeAssistant(certificate: HeldCertificate? = null) : Closeable {
    private val states = mapOf("light.kitchen" to "on", "light.hall" to "off")
    private val server = MockWebServer()

    val valid = CopyOnWriteArraySet(setOf("valid"))

    @Volatile var lasts = 1800

    val forms = CopyOnWriteArrayList<String>()
    val messages = CopyOnWriteArrayList<String>()
    val subscriptions = CopyOnWriteArrayList<List<String>>()

    val logins = MutableStateFlow(0)

    /** What it does at a path, or with a type of message, in place of the usual answer; at a path, null leaves it at that. */
    val at = ConcurrentHashMap<String, (RecordedRequest) -> MockResponse?>()
    val on = ConcurrentHashMap<String, (WebSocket, JsonObject) -> Unit>()

    private val socket = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            webSocket.send("""{"type":"auth_required","ha_version":"2026.12.0"}""")
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val message = HaJson.parseToJsonElement(text).jsonObject
            val type = message.getValue("type").jsonPrimitive.content
            messages += type
            on[type]?.let { return it(webSocket, message) }
            when (type) {
                "auth" -> if (message.getValue("access_token").jsonPrimitive.content in valid) {
                    logins.update { it + 1 }
                    webSocket.send("""{"type":"auth_ok"}""")
                } else {
                    webSocket.send("""{"type":"auth_invalid","message":"Invalid access token"}""")
                }
                "subscribe_entities" -> {
                    val ids = message.getValue("entity_ids").jsonArray.map { it.jsonPrimitive.content }
                    subscriptions += ids
                    webSocket.answer(message, "null")
                    val added = ids.filter { it in states }.joinToString(",") { """"$it":{"s":"${states.getValue(it)}","a":{},"lc":1700000000}""" }
                    webSocket.send("""{"id":${message["id"]},"type":"event","event":{"a":{$added}}}""")
                }
                "get_config" -> webSocket.answer(message, """{"state":"RUNNING"}""")
                else -> webSocket.answer(message, "null")
            }
        }
    }

    init {
        if (certificate != null) server.useHttps(HandshakeCertificates.Builder().heldCertificate(certificate).build().sslSocketFactory())
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                if (path.startsWith("/auth/")) forms += request.body?.utf8().orEmpty()
                at[path]?.invoke(request)?.let { return it }
                val response = MockResponse.Builder()
                return when (path) {
                    "/api/websocket" -> response.webSocketUpgrade(socket)
                    "/auth/token" -> {
                        val token = "token ${valid.size}".also(valid::add)
                        response.body("""{"access_token":"$token","refresh_token":"refresh","expires_in":$lasts}""")
                    }
                    "/auth/revoke" -> response
                    else -> response.code(404)
                }.build()
            }
        }
        server.start()
    }

    val base: HttpUrl = server.url("/")

    fun connection(
        scope: CoroutineScope,
        entities: EntityStore = EntityStore(),
        credentials: Credentials = Credentials { _, _ -> "valid" },
    ) = HaConnection(lazyOf(OkHttpClient()), scope, { listOf(base) }, credentials, entities)

    override fun close() = server.close()
}

internal suspend fun HaConnection.connected() = withTimeout(10_000) { status.first { it is ConnectionStatus.Connected } }

internal fun WebSocket.answer(message: JsonObject, result: String) {
    send("""{"id":${message["id"]},"type":"result","success":true,"result":$result}""")
}
