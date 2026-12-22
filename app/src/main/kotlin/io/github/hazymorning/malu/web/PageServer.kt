package io.github.hazymorning.malu.web

import android.content.Context
import android.content.res.AssetManager
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import io.github.hazymorning.malu.AppGraph
import okhttp3.HttpUrl
import okhttp3.Request
import java.io.ByteArrayInputStream
import java.io.IOException

/** A page as the WebView loaded it, with the number that its messages carry. */
internal class Loaded(val page: Page, val number: Int)

/**
 * Answers a page's requests on its own origin: the page, the app's files, Home Assistant's pictures and static files,
 * and the pictures of other servers that Home Assistant names, all fetched without credentials. Everything else there
 * is refused.
 */
internal class PageServer(private val context: Context, private val graph: AppGraph, private val opening: () -> Boolean) {
    /** The page that the next load shows. */
    @Volatile var page: Page? = null

    @Volatile var loaded: Loaded? = null
        private set

    private var loads = 0
    private val forwardHttp by lazy { graph.proxyHttp.newBuilder().followRedirects(false).followSslRedirects(false).build() }
    private val pictures = PictureProxy(lazy { offDeviceClient(graph.proxyHttp) }) { graph.entities.snapshot.value.addresses }

    fun respond(request: WebResourceRequest): WebResourceResponse? {
        val url = request.url
        val reads = request.method == "GET"
        // Only the page is ever shown, whatever address a script gave it. A form that a script sends leaves it as it is.
        if (request.isForMainFrame) return page?.takeIf { url.isPage() && reads }?.let(::serve) ?: status(204, "No Content")
        if (!url.isPage()) return null
        if (!reads) return status(405, "Method Not Allowed")
        val path = url.path.orEmpty()
        val encodedPath = url.encodedPath.orEmpty()
        val files = appFiles(context.assets)
        val current = loaded?.page
        return when {
            path == files.runtime.path -> files.runtime.response()
            path == files.base.path -> files.base.response()
            path == PageBuilder.CABIN_PATH ->
                WebResourceResponse("font/woff2", null, 200, "OK", LONG_CACHE, context.assets.open("web/cabin.woff2"))
            path.startsWith(PageBuilder.FONT_PATH) -> font(path)
            path.startsWith(PageBuilder.SCRIPT_PATH) ->
                current?.scripts?.get(path)?.let { bytes("text/javascript", it.content.encodeToByteArray(), LONG_CACHE) }
                    ?: status(404, "Not Found")
            // The preview's code may only have been pasted to look at: the app asks no server but the home for it.
            path == IMAGE_PATH -> if (current?.preview == false) picture(url.getQueryParameter("url")) else status(403, "Forbidden")
            path.startsWith("/_malu/") -> status(404, "Not Found")
            forwarded(encodedPath) -> forward(request, encodedPath)
            else -> status(403, "Forbidden")
        }
    }

    private fun serve(page: Page): WebResourceResponse {
        val files = appFiles(context.assets)
        val number = synchronized(this) { (++loads).also { loaded = Loaded(page, it) } }
        val html = page.html(number, opening(), files.runtime.path, files.base.path)
        return bytes("text/html", html.encodeToByteArray(), if (page.preview) PREVIEW_HEADERS else NO_STORE)
    }

    private fun font(path: String): WebResourceResponse {
        val face = graph.fonts.fonts.value.firstOrNull { PageBuilder.fontPath(it) == path } ?: return status(404, "Not Found")
        return try {
            WebResourceResponse("font/${face.format}", null, 200, "OK", LONG_CACHE, graph.fonts.file(face).inputStream())
        } catch (e: IOException) {
            status(404, "Not Found")
        }
    }

    private fun forward(request: WebResourceRequest, path: String): WebResourceResponse {
        val base = graph.routing.baseUrl() ?: return status(404, "Not Found")
        val target = base.newBuilder().encodedPath(path).encodedQuery(request.url.encodedQuery).build()
        val builder = Request.Builder().url(target)
        for (name in FORWARDED_REQUEST_HEADERS) {
            // A script may ask with any text, and OkHttp throws at one that no server takes.
            request.requestHeaders.entries.firstOrNull { it.key.equals(name, ignoreCase = true) && it.value.all { char -> char in ' '..'~' } }
                ?.let { builder.header(name, it.value) }
        }
        return try {
            var response = forwardHttp.newCall(builder.build()).execute()
            var hops = 0
            while (hops++ < MOST_REDIRECTS) {
                // Another server's answer would land in the page's origin.
                val next = response.takeIf { it.isRedirect }?.header("Location")?.let(response.request.url::resolve)
                    ?.takeIf { it.sameOrigin(target) && forwarded(it.encodedPath) } ?: break
                response.close()
                response = forwardHttp.newCall(builder.url(next).build()).execute()
            }
            // A WebResourceResponse throws at a redirect, at a status beyond the known ones and at some servers' words for it.
            val code = response.code.takeIf { it in 200..299 || it in 400..599 } ?: 502
            val type = response.body.contentType()
            val headers = response.headers.names()
                .filter { it.lowercase() in FORWARDED_RESPONSE_HEADERS }
                .associateWith { response.headers.values(it).joinToString(", ") } + FORWARDED_GUARD
            WebResourceResponse(
                type?.let { "${it.type}/${it.subtype}" } ?: "application/octet-stream",
                type?.charset()?.name(),
                code,
                if (code < 300) "OK" else "Error",
                headers,
                response.body.byteStream(),
            )
        } catch (e: IOException) {
            status(502, "Bad Gateway")
        }
    }

    private fun picture(source: String?): WebResourceResponse = when (val answer = pictures.fetch(source)) {
        is PictureProxy.Answer.Picture -> WebResourceResponse(answer.type, null, 200, "OK", IMAGE_HEADERS, answer.body)
        is PictureProxy.Answer.Refused -> status(answer.code, answer.reason)
    }

    /** One of the app's files that every page loads, served under the address of its content. */
    private class AppFile(assets: AssetManager, name: String, extension: String, private val type: String) {
        private val content = assets.open("web/$name.$extension").use { it.readBytes() }
        val path = "/_malu/$name.${address(content)}.$extension"

        fun response() = bytes(type, content, LONG_CACHE)
    }

    private class AppFiles(assets: AssetManager) {
        val runtime = AppFile(assets, "runtime", "js", "text/javascript")
        val base = AppFile(assets, "base", "css", "text/css")
    }

    private companion object {
        const val IMAGE_PATH = "/_malu/image"
        const val MOST_REDIRECTS = 3
        val NO_STORE = mapOf("Cache-Control" to "no-store")
        val LONG_CACHE = mapOf("Cache-Control" to "max-age=31536000, immutable")
        // Keeps the preview's code on the app's origin; Chromium leaves WebRTC outside any policy.
        const val PREVIEW_POLICY = "default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; " +
            "img-src 'self' data: blob:; media-src 'self' blob:; font-src 'self' data:; connect-src 'self'; frame-src 'none'; " +
            "object-src 'none'; form-action 'none'; base-uri 'none'"
        val PREVIEW_HEADERS = NO_STORE + ("Content-Security-Policy" to PREVIEW_POLICY)
        val FORWARDED_REQUEST_HEADERS = listOf("Accept", "Range")
        val FORWARDED_RESPONSE_HEADERS =
            setOf("cache-control", "content-range", "accept-ranges", "etag", "last-modified", "expires")
        // Forwarded files and pictures, such as an SVG opened as a document, run apart from the page's origin and its bridge.
        val FORWARDED_GUARD = mapOf(
            "Content-Security-Policy" to "sandbox allow-scripts allow-forms allow-popups",
            "X-Content-Type-Options" to "nosniff",
        )
        val IMAGE_HEADERS = mapOf(
            "Cache-Control" to "max-age=3600",
            "Content-Security-Policy" to "sandbox; default-src 'none'; img-src data:; style-src 'unsafe-inline'",
            "X-Content-Type-Options" to "nosniff",
        )

        var cachedFiles: AppFiles? = null

        /** The app's files change only with the app, so a process reads them once. */
        @Synchronized
        fun appFiles(assets: AssetManager): AppFiles = cachedFiles ?: AppFiles(assets).also { cachedFiles = it }

        fun bytes(type: String, content: ByteArray, headers: Map<String, String>) =
            WebResourceResponse(type, "utf-8", 200, "OK", headers, ByteArrayInputStream(content))

        fun status(code: Int, reason: String) =
            WebResourceResponse("text/plain", "utf-8", code, reason, NO_STORE, ByteArrayInputStream(ByteArray(0)))
    }
}

private val FORWARDED = listOf(
    "/local/", "/api/image_proxy/", "/api/camera_proxy/", "/api/media_player_proxy/", "/api/image/serve/", "/media/",
    "/static/", "/hacsfiles/",
)

/** Whether a [path] is forwarded to Home Assistant: pictures and static files only, as others, such as webhooks, may act. */
internal fun forwarded(path: String): Boolean = FORWARDED.any(path::startsWith)

private fun HttpUrl.sameOrigin(other: HttpUrl) = scheme == other.scheme && host == other.host && port == other.port

internal fun Uri.isPage(): Boolean = scheme == "https" && host == PageBuilder.HOST && (port == -1 || port == 443)
