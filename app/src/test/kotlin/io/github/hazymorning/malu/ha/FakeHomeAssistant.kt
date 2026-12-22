package io.github.hazymorning.malu.ha

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.HttpUrl
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import java.io.Closeable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CopyOnWriteArraySet

/** Home Assistant as far as the app speaks with it: its login, and its websocket with two lights. */
internal class FakeHomeAssistant(certificate: HeldCertificate? = null) : Closeable {
    private val states = mapOf("light.kitchen" to "on", "light.hall" to "off")
    private val server = MockWebServer()

    /** The access tokens it takes; each login and each renewal adds one. */
    val valid = CopyOnWriteArraySet(setOf("valid"))

    /** How long an access token lasts, in seconds. */
    @Volatile var lasts = 1800

    /** The forms sent to its login, and the types of the messages to its websocket, in the order they came. */
    val forms = CopyOnWriteArrayList<String>()
    val messages = CopyOnWriteArrayList<String>()
    val subscriptions = CopyOnWriteArrayList<List<String>>()

    /** How many sockets logged in. */
    val logins = MutableStateFlow(0)

    /** What it does at a path or with a type of message in place of the usual answer. */
    val at = ConcurrentHashMap<String, (RecordedRequest) -> MockResponse>()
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
                at[path]?.let { return it(request) }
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

    override fun close() = server.close()
}

/** Answers [message] with [result]. */
internal fun WebSocket.answer(message: JsonObject, result: String) {
    send("""{"id":${message["id"]},"type":"result","success":true,"result":$result}""")
}
