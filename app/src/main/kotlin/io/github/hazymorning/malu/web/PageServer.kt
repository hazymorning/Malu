package io.github.hazymorning.malu.web

import android.content.Context
import android.content.res.AssetManager
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.ha.COVERS
import io.github.hazymorning.malu.ha.EntitySnapshot
import io.github.hazymorning.malu.ha.withoutToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.Cache
import okhttp3.CacheControl
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.blackholeSink
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

internal class Loaded(val page: Page, val number: Int)

/**
 * Answers a page's requests on its own origin: the page, the app's files, Home Assistant's pictures and static files,
 * and the pictures of other servers that Home Assistant names, all fetched without credentials. Everything else there
 * is refused.
 */
internal class PageServer(private val context: Context, private val graph: AppGraph, private val opening: Boolean) {
    @Volatile var page: Page? = null
        private set

    @Volatile var loaded: Loaded? = null
        private set

    private val first = Job()
    private var loads = 0
    private val forwardHttp by lazy { graph.pageHttp.newBuilder().followRedirects(false).followSslRedirects(false).build() }
    private val pictures = PictureProxy(lazy { offDeviceClient(graph.pageHttp) }) { graph.entities.snapshot.value.addresses }

    /** Answers with [next] from now on, and tells whether another page went out already. */
    fun show(next: Page): Boolean = synchronized(this) {
        page = next
        first.complete()
        loaded != null
    }

    /** Reads what every page needs, before one asks for it. */
    fun prepare() {
        appFiles(context.assets)
        graph.pageHttp.cache?.initialize()
    }

    fun close() = first.cancel()

    fun respond(request: WebResourceRequest): WebResourceResponse? {
        val url = request.url
        val reads = request.method == "GET"
        // Only the page is ever shown, whatever address a script gave it. A form that a script sends leaves it as it is.
        if (request.isForMainFrame) return (if (url.isPage() && reads) load() else null)?.let(::serve) ?: status(204, "No Content")
        if (!url.isPage()) return null
        if (!reads) return status(405, "Method Not Allowed")
        val path = url.path.orEmpty()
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
            forwarded(url.encodedPath.orEmpty()) -> forward(request)
            else -> status(403, "Forbidden")
        }
    }

    /** As the app opens, the WebView asks for the page while that is still made, and waits for it here, on a thread of its own. */
    private fun load(): Loaded? {
        if (page == null) runBlocking { first.join() }
        return synchronized(this) { page?.let { Loaded(it, ++loads) }?.also { loaded = it } }
    }

    private fun serve(load: Loaded): WebResourceResponse {
        val files = appFiles(context.assets)
        val html = load.page.html(load.number, opening && load.number == 1, files.runtime.path, files.base.path)
        return bytes("text/html", html.encodeToByteArray(), if (load.page.preview) PREVIEW_HEADERS else NO_STORE)
    }

    private fun font(path: String): WebResourceResponse {
        val face = graph.fonts.fonts.value.firstOrNull { PageBuilder.fontPath(it) == path } ?: return status(404, "Not Found")
        return try {
            WebResourceResponse("font/${face.format}", null, 200, "OK", LONG_CACHE, graph.fonts.file(face).inputStream())
        } catch (e: IOException) {
            status(404, "Not Found")
        }
    }

    private fun forward(request: WebResourceRequest): WebResourceResponse {
        val base = graph.routing.baseUrl() ?: return status(404, "Not Found")
        val target = base.withPathOf(request.url)
        val builder = requestOf(target)
        for (name in FORWARDED_REQUEST_HEADERS) {
            // A script may ask with any text, and OkHttp throws at one that no server takes.
            request.requestHeaders.entries.firstOrNull { it.key.equals(name, ignoreCase = true) && it.value.all { char -> char in ' '..'~' } }
                ?.let { builder.header(name, it.value) }
        }
        return try {
            var response = forwardHttp.newCall(builder.build()).execute()
            var hops = 0
            while (hops++ < MAX_REDIRECTS) {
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

    /**
     * A cover goes by its address without the token. One that is asked for without, as the states of the last run name it, is
     * there only if the phone kept it.
     */
    private fun requestOf(target: HttpUrl): Request.Builder {
        val builder = Request.Builder().url(target)
        if (!target.encodedPath.startsWith(COVERS)) return builder
        val name = target.newBuilder().removeAllQueryParameters("token").build()
        return if (name == target) builder.cacheControl(CacheControl.FORCE_CACHE) else builder.cacheUrlOverride(name)
    }

    /** Gets the covers of what plays as soon as the home tells of them, which is mostly before the page can ask. */
    suspend fun fetchCovers() = coroutineScope {
        val covers = graph.entities.snapshot.first { it.live }.covers.values
        val base = graph.routing.baseUrl() ?: return@coroutineScope
        for (cover in covers) launch(Dispatchers.IO) {
            val target = base.resolve(cover) ?: return@launch
            try {
                forwardHttp.newCall(requestOf(target).build()).execute().use { it.body.source().readAll(blackholeSink()) }
            } catch (e: IOException) {
                // The page asks for it again.
            }
        }
    }

    private fun picture(source: String?): WebResourceResponse = when (val answer = pictures.fetch(source)) {
        is PictureProxy.Answer.Picture -> WebResourceResponse(answer.type, null, 200, "OK", IMAGE_HEADERS, answer.body)
        is PictureProxy.Answer.Refused -> status(answer.code, answer.reason)
    }

    private class AppFile(name: String, extension: String, private val type: String, text: String) {
        private val content = text.encodeToByteArray()
        val path = "/_malu/$name.${address(content)}.$extension"

        fun response() = bytes(type, content, LONG_CACHE)
    }

    private class AppFiles(assets: AssetManager) {
        val runtime = AppFile("runtime", "js", "text/javascript", runtime(assets))
        val base = AppFile("base", "css", "text/css", assets.text("web/base.css"))
    }

    private companion object {
        const val IMAGE_PATH = "/_malu/image"
        const val MAX_REDIRECTS = 3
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

        @Synchronized
        fun appFiles(assets: AssetManager): AppFiles = cachedFiles ?: AppFiles(assets).also { cachedFiles = it }

        fun bytes(type: String, content: ByteArray, headers: Map<String, String>) =
            WebResourceResponse(type, "utf-8", 200, "OK", headers, ByteArrayInputStream(content))

        fun status(code: Int, reason: String) =
            WebResourceResponse("text/plain", "utf-8", code, reason, NO_STORE, ByteArrayInputStream(ByteArray(0)))
    }
}

/** The page's runtime: its files, in the order of their names, share one scope that no script of the page can reach. */
private fun runtime(assets: AssetManager): String = assets.list("web/runtime").orEmpty().sorted()
    .joinToString("", prefix = "$COMPILE_WHOLE\"use strict\";\n(() => {\n", postfix = "})();\n") { assets.text("web/runtime/$it") }

private fun AssetManager.text(path: String): String = open(path).bufferedReader().use { it.readText() }

private val FORWARDED = listOf(
    "/local/", "/api/image_proxy/", "/api/camera_proxy/", "/api/media_player_proxy/", "/api/image/serve/", "/media/",
    "/static/", "/hacsfiles/",
)

/** Whether a [path] is forwarded to Home Assistant: pictures and static files only, as others, such as webhooks, may act. */
internal fun forwarded(path: String): Boolean = FORWARDED.any(path::startsWith)

/**
 * The client for what pages fetch, which keeps of the [home]'s answers only files that stay the same in [cache], and covers.
 * Home Assistant answers with what plays, whatever the address names, so a cover is kept only while the [states] still name it.
 */
internal fun pageClient(base: OkHttpClient, cache: File, states: () -> EntitySnapshot, home: () -> List<HttpUrl>): OkHttpClient = base.newBuilder()
    .pingInterval(0, TimeUnit.MILLISECONDS)
    .cache(Cache(cache, PAGE_CACHE_SIZE))
    .addNetworkInterceptor { chain ->
        val url = chain.request().url
        val response = chain.proceed(chain.request())
        val kept = home().none { it.host == url.host && it.port == url.port } || STATIC_PATHS.any(url.encodedPath::startsWith) ||
            states().let { it.live && withoutToken("${url.encodedPath}?${url.encodedQuery}") in it.covers }
        if (kept) response else response.newBuilder().header("Cache-Control", "no-store").build()
    }
    .build()

private const val PAGE_CACHE_SIZE = 32L * 1024 * 1024

/** Home Assistant's frontend, icons and fonts, the cards HACS installs, and photos such as those of rooms and people. */
private val STATIC_PATHS = listOf("/frontend_latest/", "/frontend_es5/", "/static/", "/hacsfiles/", "/api/image/serve/")

internal fun HttpUrl.withPathOf(url: Uri): HttpUrl = newBuilder().encodedPath(url.encodedPath.orEmpty()).encodedQuery(url.encodedQuery).build()

private fun HttpUrl.sameOrigin(other: HttpUrl) = scheme == other.scheme && host == other.host && port == other.port

internal fun Uri.isPage(): Boolean = scheme == "https" && host == PageBuilder.HOST && (port == -1 || port == 443)
