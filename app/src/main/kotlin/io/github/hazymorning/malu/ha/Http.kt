package io.github.hazymorning.malu.ha

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.ResponseBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException

fun httpClient(trust: ServerTrust): OkHttpClient {
    val plain = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .pingInterval(15, TimeUnit.SECONDS)
        .build()
    return plain.newBuilder()
        // OkHttp reads this one only to clean certificate chains; the socket factory decides the trust.
        .sslSocketFactory(trust.socketFactory, trust.platform)
        .hostnameVerifier(trust.hostnameVerifier(plain.hostnameVerifier))
        .build()
}

/** [read] is part of the call, so that signing out never waits for a server that stalls in the middle of an answer. */
suspend fun <T> Call.await(read: (Response) -> T): T = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onResponse(call: Call, response: Response) = continuation.resumeWith(runCatching { response.use(read) })
        override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)
    })
}

fun ResponseBody.text(limit: Long): String {
    val source = source()
    if (contentLength() > limit || source.request(limit + 1)) throw IOException("Longer than $limit bytes")
    return source.readUtf8()
}

private val EXPLICIT_PORT = Regex("^(?:[a-z]+://)?(?:\\[[^]]+]|[^/:]+):\\d+", RegexOption.IGNORE_CASE)

/**
 * `homeassistant.local` becomes `http://homeassistant.local:8123/`; a URL with a scheme is taken as it is, minus any
 * path.
 */
fun normalizeServerUrl(input: String): HttpUrl? {
    val text = input.trim().trimEnd('/')
    if (text.isEmpty() || text.any { it.isWhitespace() }) return null
    val hasScheme = text.contains("://")
    val parsed = (if (hasScheme) text else "http://$text").toHttpUrlOrNull() ?: return null
    val builder = parsed.newBuilder().encodedPath("/").query(null).fragment(null)
    if (!hasScheme && !EXPLICIT_PORT.containsMatchIn(text)) builder.port(8123)
    return builder.build()
}
