package io.github.hazymorning.malu.web

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ApplicationInfo
import android.graphics.Color
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebViewRenderProcess
import android.webkit.WebViewRenderProcessClient
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.Profile
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.data.DashboardLook
import io.github.hazymorning.malu.ha.EntityIdPattern
import io.github.hazymorning.malu.ha.EntitySnapshot
import io.github.hazymorning.malu.ha.EntityState
import io.github.hazymorning.malu.ha.HaError
import io.github.hazymorning.malu.ha.HaJson
import io.github.hazymorning.malu.ha.HomeReads
import io.github.hazymorning.malu.ha.NotConnectedException
import io.github.hazymorning.malu.ui.openLink
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt

/** Something a page reported: a refused tap, a failed action, or an error in the script of the block [script]. */
data class PageProblem(
    val code: String,
    val detail: String,
    val message: String = "",
    val script: String? = null,
    val line: Int = 0,
)

/**
 * Shows a [Page] in a WebView, and in a new one when its renderer is gone. The page reaches the app only through messages,
 * so the login never reaches it.
 */
@SuppressLint("SetJavaScriptEnabled", "RequiresFeature")
class PageHost(private val context: Context, private val graph: AppGraph, private val listener: Listener) {
    /** Why no page shows: there is no WebView, or only one too old for it, or the page itself keeps stopping. */
    enum class Trouble { MISSING, OUTDATED, STOPPING }

    interface Listener {
        fun opening(): Boolean = false
        fun onReady() {}
        fun onDrawn() {}
        fun onProblem(problem: PageProblem) {}
        fun onGone() {}
        fun onModule(id: String, leads: List<String>) {}
        fun onPopups(open: Boolean) {}
        fun onView(away: Boolean) {}
        /** Whether a part of the page in sight is scrolled from where a new load shows it. */
        fun onScrolled(scrolled: Boolean) {}
        fun onDrag(phase: String, bin: Boolean) {}
        fun onOrder(ids: List<String>) {}
        fun onRemove(id: String) {}
        fun onSettings() {}
        /** Whether the page has its own settings element, so that the app needs no button for them. */
        fun onOwnSettings(own: Boolean) {}
        fun onLook(look: DashboardLook?, dark: Boolean) {}
        /** Whether another screen of the app covers the page, so that nothing of the page may show above it. */
        fun covered(): Boolean = false
    }

    /** A page that said hello, and so can be told something, with the states it was [built] with. */
    private class Greeted(val proxy: JavaScriptReplyProxy, val built: EntitySnapshot)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val server = PageServer(context, graph, listener::opening)
    private val name = "page-${hosts.incrementAndGet()}"
    // elapsedRealtime goes on in deep sleep, so a touch from before the screen went off is old once it is on again.
    private val input = InputGate(SystemClock::elapsedRealtime)
    private val taps = OncePerInput(input)
    private val dialogs = OncePerInput(input)
    private val edits = OncePerInput(input)
    private var speaker: JavaScriptReplyProxy? = null
    private var budget = MessageBudget(MOST_MESSAGES_PER_SECOND, LEAST_MESSAGE)
    private val greeted = MutableStateFlow<Greeted?>(null)
    private var insets = Insets()
    /** The favorites the page shows: those it was built with, or what the user chose on it since. */
    private var favorites: List<String>? = null
    private var editing = false
    private var selected: String? = null
    private var changes = 0
    private var view: PageView? = null
    private var stopped: Long? = null
    private val troubleState = MutableStateFlow<Trouble?>(null)
    val trouble: StateFlow<Trouble?> = troubleState.asStateFlow()
    private val lossesState = MutableStateFlow(0)
    /** Counts the WebViews that went with their renderer. After each, the page needs a new frame to [fill]. */
    val losses: StateFlow<Int> = lossesState.asStateFlow()

    val webView: WebView? get() = view

    init {
        scope.launch { greeted.collectLatest { page -> if (page != null) tellStates(page) } }
    }

    /** Puts the page into [frame], and where it has no WebView yet, builds one. */
    fun fill(frame: ViewGroup) {
        val shown = view ?: open() ?: return
        (shown.parent as? ViewGroup)?.removeView(shown)
        frame.addView(shown, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        if (shown.url == null && server.page != null) load()
    }

    private fun open(): PageView? {
        if (outdated()) {
            troubleState.value = Trouble.OUTDATED
            return null
        }
        val opened = try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) PageView(context, input) else null
        } catch (e: Exception) {
            // There is no WebView, or it updates right now.
            null
        }
        if (opened == null) troubleState.value = Trouble.MISSING else configure(opened)
        view = opened
        return opened
    }

    /** Shows [next] and tells whether that loads the page anew. */
    fun show(next: Page): Boolean {
        val current = server.page
        server.page = next
        if (view != null && current != null && next.isWithin(current) && next.favorites == favorites) {
            if (next.cards != current.cards) send(cardsMessage(next))
            return false
        }
        retry()
        load()
        return true
    }

    /** Lets a page that kept stopping start over. */
    fun retry() {
        stopped = null
        troubleState.compareAndSet(Trouble.STOPPING, null)
    }

    fun setInsets(next: Insets) {
        if (next == insets) return
        insets = next
        send(insetsMessage())
    }

    /** Frames the modules, one of them [selected]; a tap on a frame selects its module instead of reaching the page. */
    fun setEditing(on: Boolean, selected: String?) {
        if (on == editing && selected == this.selected) return
        editing = on
        this.selected = selected
        send(editingMessage())
    }

    fun closePopups() = send(buildJsonObject { put("t", "close") })

    fun back() = send(buildJsonObject { put("t", "back") })

    fun openLead(id: String, index: Int) = send(
        buildJsonObject {
            put("t", "lead")
            put("id", id)
            put("index", index)
        },
    )

    /** Whether the user has not touched the page for [time] milliseconds. */
    fun untouchedFor(time: Long): Boolean = input.untouchedFor(time)

    /** Differs whenever what the page shows may differ: after a load, a message to the page or a touch. */
    val contentVersion: String get() = "$name.$changes.${input.inputs}"

    fun destroy() {
        scope.cancel()
        graph.following.pageUses(name, emptySet(), replace = true)
        close()
    }

    private fun close() {
        greeted.value = null
        val closed = view ?: return
        view = null
        closed.stopLoading()
        (closed.parent as? ViewGroup)?.removeView(closed)
        closed.destroy()
    }

    /** Gives up a WebView whose renderer is gone. If it was in sight twice in a row, that is the page's doing, and none follows. */
    private fun lose(gone: WebView) {
        val inSight = gone.isShown && gone.windowVisibility == View.VISIBLE
        val now = SystemClock.elapsedRealtime()
        val again = inSight && stopped?.let { now - it < SOON } == true
        if (inSight) stopped = now
        close()
        listener.onGone()
        if (again) troubleState.value = Trouble.STOPPING else lossesState.value++
    }

    /** Loads the page anew, which keeps its view and where it is scrolled to. A WebView still to come loads it itself. */
    private fun load() {
        greeted.value = null
        favorites = server.page?.favorites
        val view = view ?: return
        if (view.url == null) view.loadUrl("${PageBuilder.ORIGIN}/") else view.reload()
    }

    private fun send(message: JsonObject) {
        greeted.value?.let { post(it.proxy, message.toString()) }
    }

    private fun post(proxy: JavaScriptReplyProxy, text: String) {
        changes++
        proxy.postMessage(text)
    }

    private fun editingMessage() = buildJsonObject {
        put("t", "editing")
        put("on", editing)
        selected?.let { put("selected", it) }
    }

    private fun cardsMessage(page: Page) = buildJsonObject {
        put("t", "cards")
        put("cards", JsonArray(page.cards.map { (id, name) -> JsonArray(listOf(JsonPrimitive(id), JsonPrimitive(name))) }))
    }

    private fun insetsMessage() = buildJsonObject {
        put("t", "insets")
        put("css", PageBuilder.insetsCss(insets))
        put("keyboard", insets.keyboard)
    }

    /** Tells [page] what it lacks of the home's states. It appears with the first answer, which so goes out even if it lacks nothing. */
    private suspend fun tellStates(page: Greeted) {
        var told: EntitySnapshot? = null
        graph.entities.snapshot.collect { snapshot ->
            val lacks = withContext(Dispatchers.Default) { statesMessage(snapshot, told ?: page.built) }
            if (lacks != null || told == null) post(page.proxy, lacks ?: NOTHING_NEW)
            told = snapshot
        }
    }

    private fun configure(view: PageView) {
        warmUpRenderer(view)
        with(view.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            textZoom = (view.resources.configuration.fontScale * 100).roundToInt()
            setSupportZoom(false)
            setGeolocationEnabled(false)
            offscreenPreRaster = true
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(view.settings, false)
        }
        view.setBackgroundColor(Color.TRANSPARENT)
        view.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        // A page's console may name the home's states, so only a debug build logs it.
        val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        view.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(message: ConsoleMessage): Boolean = !debuggable

            override fun onJsAlert(view: WebView, url: String, message: String, result: JsResult) =
                refuseDialog(result, message.length)

            override fun onJsConfirm(view: WebView, url: String, message: String, result: JsResult) =
                refuseDialog(result, message.length)

            override fun onJsPrompt(
                view: WebView,
                url: String,
                message: String,
                defaultValue: String?,
                result: JsPromptResult,
            ) = refuseDialog(result, message.length + defaultValue.orEmpty().length)

            override fun onJsBeforeUnload(view: WebView, url: String, message: String, result: JsResult): Boolean {
                result.confirm()
                return true
            }
        }
        view.webViewClient = Client()
        view.webViewRenderProcessClient = object : WebViewRenderProcessClient() {
            /** A touch or a load got no answer for five seconds, after which Android takes an app for hung as well. */
            override fun onRenderProcessUnresponsive(view: WebView, renderer: WebViewRenderProcess?) {
                renderer?.terminate()
            }

            override fun onRenderProcessResponsive(view: WebView, renderer: WebViewRenderProcess?) = Unit
        }
        WebViewCompat.addWebMessageListener(view, BRIDGE, setOf(PageBuilder.ORIGIN)) { _, message, _, isMainFrame, proxy ->
            val data = message.data
            if (isMainFrame && data != null) receive(data, proxy)
        }
    }

    private fun refuseDialog(result: JsResult, length: Int): Boolean {
        if (dialogShows(listener.covered(), server.loaded?.page?.preview != false, length, dialogs)) return false
        result.cancel()
        return true
    }

    private fun receive(data: String, proxy: JavaScriptReplyProxy) {
        // Each page has a budget of its own, or one that floods the app would keep the next from saying hello.
        if (proxy != speaker) {
            speaker = proxy
            budget = MessageBudget(MOST_MESSAGES_PER_SECOND, LEAST_MESSAGE)
        }
        if (!scope.isActive || data.length > MOST_MESSAGE || !budget.take(data.length, SystemClock.elapsedRealtime())) return
        val message = runCatching { HaJson.parseToJsonElement(data) as? JsonObject }.getOrNull() ?: return
        val loaded = server.loaded ?: return
        if ((message["load"] as? JsonPrimitive)?.intOrNull != loaded.number) return
        when (message.text("t")) {
            "hello" -> {
                graph.following.pageUses(name, message.texts("ids").toSet(), replace = true)
                if (insets != loaded.page.insets) post(proxy, insetsMessage().toString())
                server.page?.takeIf { it.cards != loaded.page.cards }?.let { post(proxy, cardsMessage(it).toString()) }
                greeted.value = Greeted(proxy, loaded.page.snapshot)
            }
            "ready" -> {
                if (editing) send(editingMessage())
                graph.following.pageReady()
                listener.onOwnSettings(message.flag("settings"))
                listener.onReady()
                listener.onView(message.flag("away"))
                whenDrawn(loaded.number)
            }
            "need" -> graph.following.pageUses(name, message.texts("ids").toSet(), replace = false)
            "call" -> call(message, proxy, loaded.page.preview)
            "read" -> answer(message, proxy) { read(message) }
            "settings" -> when {
                message.flag("open") -> if (opensSettings(input, dialogs)) listener.onSettings()
                message["own"] is JsonPrimitive -> listener.onOwnSettings(message.flag("own"))
            }
            "problem" -> listener.onProblem(
                PageProblem(message.text("code") ?: "failed", message.text("detail").orEmpty(), message.text("message").orEmpty()),
            )
            "error" -> listener.onProblem(
                PageProblem(
                    code = "script",
                    detail = message.text("message").orEmpty(),
                    script = message.text("source")?.let { loaded.page.scripts[it.removePrefix(PageBuilder.ORIGIN)]?.id },
                    line = (message["line"] as? JsonPrimitive)?.intOrNull ?: 0,
                ),
            )
            "tap" -> if (taps.allow()) view?.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            "module" -> message.text("id")?.let { id ->
                if (editing && edits.allow()) listener.onModule(id, message.texts("leads"))
            }
            "popups" -> listener.onPopups(message.flag("open"))
            "look" -> listener.onLook(readLook(message), message.flag("dark"))
            "view" -> listener.onView(message.flag("away"))
            "scrolled" -> listener.onScrolled(message.flag("on"))
            "drag" -> {
                val phase = message.text("phase").orEmpty()
                dragOverBin(phase, message.flag("bin"), editing, input.recent())?.let { bin -> listener.onDrag(phase, bin) }
            }
            "order" -> if (editing && edits.allow()) listener.onOrder(message.texts("ids"))
            "favorites" -> if (!loaded.page.preview) {
                favorites = message.texts("ids")
                graph.library.setFavorites(message.texts("ids"))
            }
            "remove" -> message.text("id")?.let { id -> if (editing && edits.allow()) listener.onRemove(id) }
        }
    }

    /** Tells once the next frame would show the page as it is now, also while another screen hides it. */
    private fun whenDrawn(load: Int) = view?.postVisualStateCallback(load.toLong(), object : WebView.VisualStateCallback() {
        override fun onComplete(requestId: Long) {
            if (scope.isActive && server.loaded?.number == load) listener.onDrawn()
        }
    })

    private fun call(message: JsonObject, proxy: JavaScriptReplyProxy, preview: Boolean) {
        val action = message.text("action").orEmpty()
        val data = message["data"] as? JsonObject ?: JsonObject(emptyMap())
        val refused = when {
            mayRun(action, preview, input.recent()) -> null
            preview -> HaError("preview", context.getString(R.string.problem_preview, action))
            else -> HaError("touch", context.getString(R.string.problem_touch))
        }
        answer(message, proxy) {
            if (refused != null) throw refused
            val parts = action.split('.')
            if (parts.size != 2) throw HaError("invalid_format", action)
            val responds = graph.catalog.catalog.value?.action(action)?.responds == true
            (graph.connection.callService(parts[0], parts[1], data, message["target"] as? JsonObject, responds) as? JsonObject)?.get("response")
        }
    }

    private suspend fun read(message: JsonObject): JsonElement? = when (val what = message.text("what")) {
        "areas" -> HomeReads.areas(graph.connection)
        "history" -> {
            val ids = message.texts("ids").filter(EntityIdPattern::matches)
            val hours = (message["hours"] as? JsonPrimitive)?.doubleOrNull?.roundToInt() ?: DEFAULT_HOURS
            val attribute = message.text("attribute")
            if (attribute != null && !ATTRIBUTE_NAME.matches(attribute)) throw HaError("invalid_format", attribute)
            if (ids.isEmpty()) JsonObject(emptyMap()) else HomeReads.history(graph.connection, ids, hours, attribute)
        }
        "scene" -> message.text("scene")?.takeIf { it.startsWith("scene.") && EntityIdPattern.matches(it) }
            ?.let { sceneConfigId(it) }
            ?.let { graph.sceneSettings(it) }
        else -> throw HaError("invalid_format", what.orEmpty())
    }

    private suspend fun sceneConfigId(scene: String): String? {
        graph.entities.snapshot.value.entities[scene]?.let { return it.attribute("id") }
        graph.following.pageUses(name, setOf(scene), replace = false)
        val snapshot = withTimeoutOrNull(SCENE_WAIT) {
            graph.entities.snapshot.first { scene in it.entities || scene in it.missing }
        } ?: throw NotConnectedException()
        return snapshot.entities[scene]?.attribute("id")
    }

    /** Answers the page's request [message] with what [work] returns, or with why it failed. */
    private fun answer(message: JsonObject, proxy: JavaScriptReplyProxy, work: suspend () -> JsonElement?) {
        val id = (message["id"] as? JsonPrimitive)?.intOrNull ?: return
        scope.launch {
            val answer = try {
                val response = work()
                buildJsonObject {
                    put("t", "result")
                    put("id", id)
                    put("ok", true)
                    put("response", response ?: JsonNull)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failure(id, e)
            }
            post(proxy, withContext(Dispatchers.Default) { answer.toString() })
        }
    }

    private fun failure(id: Int, e: Exception): JsonObject {
        val (code, error) = when (e) {
            is HaError -> e.code to (e.message ?: e.code)
            is NotConnectedException -> "not_connected" to context.getString(R.string.problem_not_connected)
            else -> "no_answer" to context.getString(R.string.problem_no_answer)
        }
        return buildJsonObject {
            put("t", "result")
            put("id", id)
            put("ok", false)
            put("code", code)
            put("error", error)
        }
    }

    private inner class Client : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
            server.respond(request)

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val url = request.url
            if (!request.isForMainFrame) return false
            if (url.isPage() && url.path.orEmpty().let { it.isEmpty() || it == "/" }) return false
            // Only a tap leads out of the app, never a page's script on its own.
            if (!request.hasGesture()) return true
            val outside = when {
                url.host == PageBuilder.HOST -> {
                    if (!url.isPage()) return true
                    val base = graph.routing.baseUrl() ?: return true
                    val resolved = base.resolve(url.encodedPath.orEmpty() + (url.encodedQuery?.let { "?$it" } ?: ""))
                    (resolved?.toString() ?: return true).toUri()
                }
                url.scheme in EXTERNAL_SCHEMES -> url
                else -> return true
            }
            if (!view.context.openLink(outside)) listener.onProblem(PageProblem("link", outside.toString()))
            return true
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            lose(view)
            return true
        }
    }

    companion object {
        private const val BRIDGE = "maluNative"
        private const val NOTHING_NEW = """{"t":"states"}"""
        private const val DEFAULT_HOURS = 24
        private val ATTRIBUTE_NAME = Regex("^[\\w -]{1,64}$")
        private const val SCENE_WAIT = 10_000L
        /** A page that stops again this soon after it stopped would go on so. */
        private const val SOON = 30_000L
        private val EXTERNAL_SCHEMES = setOf("http", "https", "mailto", "tel", "sms", "geo")
        private const val MOST_MESSAGE = 1 shl 20
        private const val MOST_MESSAGES_PER_SECOND = 4 shl 20
        private const val LEAST_MESSAGE = 16 shl 10
        private val hosts = AtomicInteger()
        // Popovers, @starting-style and discrete transitions, which the page is built on, came with Chromium 117.
        private const val LEAST_CHROMIUM = 117

        /** Whether the installed WebView is older than the page needs; one whose version cannot be read is taken as new. */
        private fun outdated(): Boolean {
            val version = WebView.getCurrentWebViewPackage()?.versionName ?: return false
            return (version.substringBefore('.').toIntOrNull() ?: return false) < LEAST_CHROMIUM
        }

        @OptIn(Profile.ExperimentalWarmUpRendererProcess::class)
        private fun warmUpRenderer(view: WebView) {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) &&
                WebViewFeature.isFeatureSupported(WebViewFeature.WARM_UP_RENDERER_PROCESS)
            ) {
                WebViewCompat.getProfile(view).warmUpRendererProcess()
            }
        }
    }
}

private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

private fun JsonObject.flag(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull == true

private fun JsonObject.texts(key: String): List<String> =
    (this[key] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }

private val READ_ONLY = setOf("weather.get_forecasts", "calendar.get_events", "todo.get_items")

/** Whether a page may run [action] now: one that only reads at any time, others right after input and never in a preview. */
internal fun mayRun(action: String, preview: Boolean, recentInput: Boolean): Boolean =
    action in READ_ONLY || !preview && recentInput

/** The most text a page's dialog may hold, in characters. */
private const val MOST_DIALOG_TEXT = 1_000

/** Whether a page's dialog may show: once for each input, never above another screen of the app or in a preview. */
internal fun dialogShows(covered: Boolean, preview: Boolean, length: Int, dialogs: OncePerInput): Boolean =
    !covered && !preview && length <= MOST_DIALOG_TEXT && dialogs.allow()

/** Whether a page may open Settings: right after the user's input, which then opens no dialog of the page. */
internal fun opensSettings(input: InputGate, dialogs: OncePerInput): Boolean {
    if (!input.recent()) return false
    dialogs.allow()
    return true
}

/** Whether a dragged card is over the bin: only in the user's own drag while editing, and never at its end. */
internal fun dragOverBin(phase: String, bin: Boolean, editing: Boolean, recentInput: Boolean): Boolean? = when {
    phase == "end" -> false
    editing && recentInput -> bin
    else -> null
}

private val OPAQUE = Regex("#([0-9a-fA-F]{6})(?:[fF]{2})?")

/** The color of "#rrggbb" or "#rrggbbff"; a translucent one could leave the app's text unreadable. */
internal fun opaqueColor(hex: String?): Int? =
    OPAQUE.matchEntire(hex ?: return null)?.let { 0xFF000000.toInt() or it.groupValues[1].toInt(16) }

internal fun readLook(message: JsonObject): DashboardLook? {
    val look = message["look"] as? JsonObject ?: return null
    fun color(key: String) = opaqueColor(look.text(key))
    val read = DashboardLook(
        page = color("page"),
        surface = color("surface"),
        raised = color("raised"),
        ink = color("ink"),
        inkMuted = color("inkMuted"),
        radius = (look["radius"] as? JsonPrimitive)?.floatOrNull?.takeIf { it.isFinite() && it >= 0f },
        dark = message.flag("dark"),
    )
    return read.takeIf { it != DashboardLook(dark = it.dark) }
}

internal fun statesMessage(snapshot: EntitySnapshot, sent: EntitySnapshot): String? {
    val changed = snapshot.entities.filter { (id, entity) -> sent.entities[id] != entity }
    val removed = sent.entities.keys - snapshot.entities.keys
    val missingChanged = snapshot.missing != sent.missing
    if (changed.isEmpty() && removed.isEmpty() && !missingChanged) return null
    val message = buildJsonObject {
        put("t", "states")
        put("changed", JsonObject(changed.mapValues { HaJson.encodeToJsonElement(EntityState.serializer(), it.value) }))
        put("removed", JsonArray(removed.map(::JsonPrimitive)))
        if (missingChanged) put("missing", JsonArray(snapshot.missing.map(::JsonPrimitive)))
    }
    return message.toString()
}

internal class MessageBudget(private val perSecond: Int, private val least: Int) {
    private var second = -1L
    private var spent = 0L

    fun take(length: Int, now: Long): Boolean {
        if (now / 1000 != second) {
            second = now / 1000
            spent = 0
        }
        val cost = maxOf(length, least)
        if (spent + cost > perSecond) {
            spent = perSecond.toLong()
            return false
        }
        spent += cost
        return true
    }
}
