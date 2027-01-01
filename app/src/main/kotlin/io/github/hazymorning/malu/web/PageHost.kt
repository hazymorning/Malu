package io.github.hazymorning.malu.web

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.net.toUri
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import androidx.webkit.WebViewOutcomeReceiver
import androidx.webkit.WebViewStartUpConfig
import androidx.webkit.WebViewStartUpResult
import androidx.webkit.WebViewStartupException
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.data.DashboardLook
import io.github.hazymorning.malu.ha.EntitySnapshot
import io.github.hazymorning.malu.ha.HaJson
import io.github.hazymorning.malu.ha.asInt
import io.github.hazymorning.malu.ha.flag
import io.github.hazymorning.malu.ha.text
import io.github.hazymorning.malu.ha.texts
import io.github.hazymorning.malu.util.attempt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.put
import java.util.concurrent.atomic.AtomicInteger

data class PageProblem(
    val code: String,
    val detail: String,
    val message: String = "",
    val script: String? = null,
    val line: Int = 0,
)

/** The page reaches the app only through messages, so the login never reaches it. [opening]: its first page opens the app. */
@SuppressLint("SetJavaScriptEnabled", "RequiresFeature")
class PageHost(private val context: Context, private val graph: AppGraph, opening: Boolean = false) {
    enum class Trouble { MISSING, OUTDATED, STOPPING }

    interface Listener {
        fun onLoad() {}
        fun onReady() {}
        fun onDrawn() {}
        fun onProblem(problem: PageProblem) {}
        fun onGone() {}
        fun onModule(id: String, leads: List<String>) {}
        fun onPopups(open: Boolean) {}
        /** The page shows [view], or none where the dashboard has no views; [away]: another one than its first. */
        fun onView(away: Boolean, view: String?) {}
        fun onScrolled(scrolled: Boolean) {}
        fun onDrag(phase: String, bin: Boolean) {}
        fun onOrder(ids: List<String>) {}
        fun onRemove(id: String) {}
        fun onSettings() {}
        /** Whether the page has its own settings element, so that the app needs no button for them. */
        fun onOwnSettings(own: Boolean) {}
        fun onLook(look: DashboardLook?, dark: Boolean) {}
        /** The user picked the element whose code starts at [place] of the card in the preview. */
        fun onPick(place: Int) {}
        /** Whether another screen of the app covers the page, so that nothing of the page may show above it. */
        fun covered(): Boolean = false
    }

    private class ConnectedPage(val proxy: JavaScriptReplyProxy, val builtWith: EntitySnapshot)

    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val server = PageServer(context, graph, opening)
    private val name = "page-${hosts.incrementAndGet()}"
    // elapsedRealtime goes on in deep sleep, so a touch from before the screen went off is old once it is on again.
    private val input = InputGate(SystemClock::elapsedRealtime)
    private val taps = OncePerInput(input)
    private val dialogs = OncePerInput(input)
    private val edits = OncePerInput(input)
    private val requests = PageRequests(context, graph, name, input)
    private var listener: Listener? = null
    private val untold = mutableListOf<Listener.() -> Unit>()
    private var lastSender: JavaScriptReplyProxy? = null
    private var budget = MessageBudget(MAX_MESSAGES_PER_SECOND, MIN_MESSAGE)
    private val connectedPage = MutableStateFlow<ConnectedPage?>(null)
    @Volatile internal var insets = Insets()
        private set
    private var favorites: List<String>? = null
    private var editing = false
    private var selected: String? = null

    /** Whether a tap picks an element of the card that the editor shows, instead of working it. */
    var picking = false
        set(on) {
            if (field == on) return
            field = on
            send(pickingMessage(on))
        }
    private var view: PageView? = null
    private var stoppedAt: Long? = null
    private var asked: CompletableDeferred<List<Passing>>? = null

    val trouble: StateFlow<Trouble?>
        field = MutableStateFlow<Trouble?>(null)

    /** Counts the WebViews that went with their renderer. After each, the page needs a new frame to [fill]. */
    val losses: StateFlow<Int>
        field = MutableStateFlow(0)

    val webView: WebView? get() = view

    init {
        if (opening) {
            scope.launch(Dispatchers.IO) { server.prepare() }
            scope.launch { server.fetchCovers() }
            startWebView()
        }
        scope.launch { connectedPage.collectLatest { page -> if (page != null) sendStates(page) } }
    }

    /** Does ahead what the first WebView takes to start, as far as that works off the main thread. */
    private fun startWebView() = WebViewCompat.startUpWebView(
        context.applicationContext,
        // Where this fails, the dashboard finds the WebView missing and says so.
        WebViewStartUpConfig.Builder { work -> scope.launch(Dispatchers.IO) { withWebView(work::run) } }
            .setShouldRunUiThreadStartUpTasks(false).build(),
        object : WebViewOutcomeReceiver<WebViewStartUpResult, WebViewStartupException> {
            override fun onResult(result: WebViewStartUpResult) = Unit

            override fun onError(error: WebViewStartupException) = Unit
        },
    )

    /** What the page said before anyone listened, as it may while the app opens, [next] hears first. */
    fun listen(next: Listener) {
        listener = next
        untold.forEach(next::apply)
        untold.clear()
    }

    private fun tell(what: Listener.() -> Unit) {
        val listener = listener
        if (listener != null) listener.what() else untold += what
    }

    /** Has the WebView load the page before a frame shows it, at the size it is about to get, and also before there is one to [show]. */
    fun open(width: Int, height: Int) {
        val view = view ?: build() ?: return
        view.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
        view.layout(0, 0, width, height)
        load()
    }

    fun fill(frame: ViewGroup) {
        val shown = view ?: build() ?: return
        (shown.parent as? ViewGroup)?.removeView(shown)
        frame.addView(shown, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        if (shown.url == null && server.page != null) load()
    }

    private fun build(): PageView? {
        if (outdated()) {
            trouble.value = Trouble.OUTDATED
            return null
        }
        val opened = withWebView {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) PageView(context, input) else null
        }.getOrNull()
        if (opened == null) trouble.value = Trouble.MISSING else connect(opened)
        view = opened
        return opened
    }

    /**
     * On any thread: a WebView that waits for its first page gets it at once, however busy the main thread is. Any other page
     * is in the place of the last one only once the job is done.
     */
    fun show(next: Page): Job {
        val current = server.page
        val replaces = server.show(next)
        return scope.launch {
            if (view != null && current != null && next.isWithin(current) && next.favorites == favorites) {
                if (next.cards != current.cards) send(cardsMessage(next))
                return@launch
            }
            retry()
            if (replaces || view?.url == null) load() else favorites = next.favorites
        }
    }

    fun retry() {
        stoppedAt = null
        trouble.compareAndSet(Trouble.STOPPING, null)
    }

    fun setInsets(next: Insets) {
        if (next == insets) return
        insets = next
        send(insetsMessage(next))
    }

    fun setEditing(on: Boolean, selected: String?) {
        if (on == editing && selected == this.selected) return
        editing = on
        this.selected = selected
        send(editingMessage(on, selected))
    }

    fun closePopups() = send(message("close"))

    fun back() = send(message("back"))

    fun openLead(id: String, index: Int) = send(message("lead") {
        put("id", id)
        put("index", index)
    })

    fun untouchedFor(time: Long): Boolean = input.untouchedFor(time)

    /** What the page shows for now only, null if it does not say. */
    fun passing(): Deferred<List<Passing>?> = scope.async {
        val answer = CompletableDeferred<List<Passing>>().also { asked = it }
        send(message("passing"))
        withTimeoutOrNull(PASSING_WAIT) { answer.await() }
    }

    fun destroy() {
        scope.cancel()
        server.close()
        graph.following.pageUses(name, emptySet(), replace = true)
        close()
    }

    private fun close() {
        connectedPage.value = null
        val closed = view ?: return
        view = null
        closed.stopLoading()
        (closed.parent as? ViewGroup)?.removeView(closed)
        closed.destroy()
    }

    /** A renderer that goes twice in a row while its page is in sight is the page's doing, so no other follows. */
    private fun rendererGone(gone: WebView) {
        val inSight = gone.isShown && gone.windowVisibility == View.VISIBLE
        val now = SystemClock.elapsedRealtime()
        val stoppedAgain = inSight && stoppedAt?.let { now - it < REPEATED_STOP_TIME } == true
        if (inSight) stoppedAt = now
        close()
        tell { onGone() }
        if (stoppedAgain) trouble.value = Trouble.STOPPING else losses.value++
    }

    private fun load() {
        connectedPage.value = null
        favorites = server.page?.favorites
        val view = view ?: return
        tell { onLoad() }
        if (view.url == null) view.loadUrl("${PageBuilder.ORIGIN}/") else view.reload()
    }

    private fun send(message: String) {
        connectedPage.value?.proxy?.postMessage(message)
    }

    /** The page appears with the first answer, so that one goes out even if the page lacks nothing. */
    private suspend fun sendStates(page: ConnectedPage) {
        var sent: EntitySnapshot? = null
        graph.entities.snapshot.collect { snapshot ->
            // A page takes the states it was built with for old ones.
            val update = withContext(Dispatchers.Default) { statesMessage(snapshot, sent ?: page.builtWith.copy(live = false)) }
            if (update != null || sent == null) page.proxy.postMessage(update ?: message("states"))
            sent = snapshot
        }
    }

    private fun connect(view: PageView) {
        view.webChromeClient = PageChromeClient(context) { length ->
            dialogShows(listener?.covered() != false, server.loaded?.page?.preview != false, length, dialogs)
        }
        view.webViewClient = Client()
        WebViewCompat.addWebMessageListener(view, BRIDGE, setOf(PageBuilder.ORIGIN)) { _, message, _, isMainFrame, proxy ->
            val data = message.data
            if (isMainFrame && data != null) receive(data, proxy)
        }
    }

    private fun receive(data: String, proxy: JavaScriptReplyProxy) {
        // Each page has a budget of its own, or one that floods the app would keep the next from saying hello.
        if (proxy != lastSender) {
            lastSender = proxy
            budget = MessageBudget(MAX_MESSAGES_PER_SECOND, MIN_MESSAGE)
        }
        if (!scope.isActive || data.length > MAX_MESSAGE || !budget.take(data.length, SystemClock.elapsedRealtime())) return
        val message = runCatching { HaJson.parseToJsonElement(data) as? JsonObject }.getOrNull() ?: return
        val loaded = server.loaded ?: return
        if (message["load"].asInt() != loaded.number) return
        when (message.text("t")) {
            "hello" -> {
                graph.following.pageUses(name, message.texts("ids").toSet(), replace = true)
                if (insets != loaded.page.insets) proxy.postMessage(insetsMessage(insets))
                server.page?.takeIf { it.cards != loaded.page.cards }?.let { proxy.postMessage(cardsMessage(it)) }
                connectedPage.value = ConnectedPage(proxy, loaded.page.snapshot)
            }
            "ready" -> {
                if (editing) send(editingMessage(true, selected))
                if (picking) send(pickingMessage(true))
                graph.following.pageReady()
                tell {
                    onOwnSettings(message.flag("settings"))
                    onReady()
                    onView(message.flag("away"), message.text("view")?.ifEmpty { null })
                }
                whenDrawn(loaded.number)
            }
            "need" -> graph.following.pageUses(name, message.texts("ids").toSet(), replace = false)
            "call", "read" -> scope.launch { requests.answer(message, loaded.page.preview)?.let(proxy::postMessage) }
            "settings" -> when {
                message.flag("open") -> if (opensSettings(input, dialogs)) tell { onSettings() }
                message["own"] is JsonPrimitive -> tell { onOwnSettings(message.flag("own")) }
            }
            "problem" -> report(
                PageProblem(message.text("code") ?: "failed", message.text("detail").orEmpty(), message.text("message").orEmpty()),
            )
            "error" -> {
                val line = message["line"].asInt() ?: 0
                val place = message.text("source")?.let { loaded.page.scripts[it.removePrefix(PageBuilder.ORIGIN)] }?.locate(line)
                report(
                    PageProblem(code = "script", detail = message.text("message").orEmpty(), script = place?.first?.id, line = place?.second ?: line),
                )
            }
            "passing" -> view?.let {
                val (left, top) = IntArray(2).also(it::getLocationInWindow)
                asked?.complete(readPassing(message, it.resources.displayMetrics.density, left, top))
            }
            "tap" -> if (taps.allow()) view?.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            "module" -> message.text("id")?.let { id -> if (edits()) tell { onModule(id, message.texts("leads")) } }
            "popups" -> tell { onPopups(message.flag("open")) }
            "look" -> tell { onLook(readLook(message), message.flag("dark")) }
            "view" -> tell { onView(message.flag("away"), message.text("view")?.ifEmpty { null }) }
            "scrolled" -> tell { onScrolled(message.flag("on")) }
            "drag" -> {
                val phase = message.text("phase").orEmpty()
                dragOverBin(phase, message.flag("bin"), editing, input.recent())?.let { bin -> tell { onDrag(phase, bin) } }
            }
            "pick" -> message["at"].asInt()?.let { place -> if (picking && edits.allow()) tell { onPick(place) } }
            "order" -> if (edits()) tell { onOrder(message.texts("ids")) }
            "favorites" -> if (!loaded.page.preview) {
                favorites = message.texts("ids")
                graph.library.setFavorites(message.texts("ids"))
            }
            "remove" -> message.text("id")?.let { id -> if (edits()) tell { onRemove(id) } }
        }
    }

    private fun edits(): Boolean = editing && edits.allow()

    private fun report(problem: PageProblem) = tell { onProblem(problem) }

    private fun whenDrawn(load: Int) = view?.postVisualStateCallback(load.toLong(), object : WebView.VisualStateCallback() {
        override fun onComplete(requestId: Long) {
            if (scope.isActive && server.loaded?.number == load) tell { onDrawn() }
        }
    })

    private inner class Client : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
            server.respond(request)

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val url = request.url
            if (!request.isForMainFrame) return false
            if (url.isPage() && url.path.orEmpty().let { it.isEmpty() || it == "/" }) return false
            // Only a tap leads out of the app, never a page's script on its own.
            val outside = if (request.hasGesture()) outside(url) else null
            if (outside != null && !view.context.openLink(outside)) report(PageProblem("link", outside.toString()))
            return true
        }

        private fun outside(url: Uri): Uri? = when {
            url.isPage() -> graph.routing.baseUrl()?.withPathOf(url)?.toString()?.toUri()
            url.host != PageBuilder.HOST && url.scheme in EXTERNAL_SCHEMES -> url
            else -> null
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            rendererGone(view)
            return true
        }
    }

    companion object {
        private const val BRIDGE = "maluNative"
        private const val REPEATED_STOP_TIME = 30_000L
        private const val PASSING_WAIT = 1_000L
        private val EXTERNAL_SCHEMES = setOf("http", "https", "mailto", "tel", "sms", "geo")
        private const val MAX_MESSAGE = 1 shl 20
        private const val MAX_MESSAGES_PER_SECOND = 4 shl 20
        private const val MIN_MESSAGE = 16 shl 10
        private val hosts = AtomicInteger()
        // Popovers and discrete transitions, which the page is built on, came with Chromium 117, and the scope that a card's
        // own style stays in with 118.
        private const val MIN_CHROMIUM = 118

        /**
         * There may be no WebView, or one that updates right now. Android throws an exception then, but androidx.webkit, asked
         * before it, an error, and one for as long as the app runs.
         */
        private inline fun <T> withWebView(work: () -> T): Result<T> = attempt {
            WebView.getWebViewClassLoader()
            work()
        }

        private fun outdated(): Boolean {
            val version = WebView.getCurrentWebViewPackage()?.versionName ?: return false
            return (version.substringBefore('.').toIntOrNull() ?: return false) < MIN_CHROMIUM
        }
    }
}
