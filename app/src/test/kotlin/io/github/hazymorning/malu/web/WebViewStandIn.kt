package io.github.hazymorning.malu.web

import android.net.Uri
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewRenderProcessClient
import androidx.core.net.toUri
import io.github.hazymorning.malu.ha.HaJson
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.chromium.support_lib_boundary.WebMessageListenerBoundaryInterface
import org.chromium.support_lib_boundary.util.BoundaryInterfaceReflectionUtil.castToSuppLibClass
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowWebView
import java.lang.reflect.InvocationHandler
import java.util.concurrent.Callable

/**
 * Robolectric's WebView with the engine's half of the bridge between page and app. A test speaks for the page: it asks for
 * an address with [request], sends the app a message with [say] and finds in [heard] what the app told the page.
 */
@Implements(WebView::class)
class WebViewStandIn : ShadowWebView() {
    @RealObject private lateinit var view: WebView
    private lateinit var listener: WebMessageListenerBoundaryInterface
    private var load = 0
    val heard = mutableListOf<JsonObject>()

    /** The app's answer to a renderer that hangs, or that is gone. */
    var renderer: WebViewRenderProcessClient? = null
        private set

    @Implementation
    fun setWebViewRenderProcessClient(client: WebViewRenderProcessClient?) {
        renderer = client
    }

    /** Says that the page is drawn, which the app asks for once a page is ready. */
    var drawn: (() -> Unit)? = null
        private set

    @Implementation
    fun postVisualStateCallback(request: Long, callback: WebView.VisualStateCallback) {
        drawn = { callback.onComplete(request) }
    }

    @Suppress("DEPRECATION")
    fun loseRenderer() = webViewClient.onRenderProcessGone(view, object : RenderProcessGoneDetail() {
        override fun didCrash() = true
        override fun rendererPriorityAtExit() = WebView.RENDERER_PRIORITY_IMPORTANT
    })

    /** Loads the page as the engine does once the app asked for that, and gives its HTML. */
    fun load(address: String = "${PageBuilder.ORIGIN}/"): String {
        val html = request(address, mainFrame = true)!!.data.reader().readText()
        load = Regex("""name="malu-load" content="(\d+)"""").find(html)!!.groupValues[1].toInt()
        page = newPage()
        return html
    }

    fun request(address: String, mainFrame: Boolean = false, method: String = "GET", headers: Map<String, String> = emptyMap()): WebResourceResponse? =
        webViewClient.shouldInterceptRequest(view, object : WebResourceRequest {
            override fun getUrl(): Uri = address.toUri()
            override fun isForMainFrame() = mainFrame
            override fun isRedirect() = false
            override fun hasGesture() = false
            override fun getMethod() = method
            override fun getRequestHeaders() = headers
        })

    /** Sends the app a message of the type [t] from the page it loaded last, with [more] as the page writes it in JSON. */
    fun say(t: String, more: String = "") {
        val text = """{"t":"$t","load":$load${if (more.isEmpty()) "" else ",$more"}}"""
        listener.onPostMessage(view, answers("getData" to { text }, "getPorts" to { emptyArray<InvocationHandler>() }), PageBuilder.ORIGIN.toUri(), true, page)
    }

    /** Each page a WebView loads has its own way of hearing the app. */
    private fun newPage(): InvocationHandler {
        var peer: Any? = null
        return answers(
            "getOrCreatePeer" to { peer ?: (it[0] as Callable<*>).call().also { made -> peer = made } },
            "postMessage" to { heard += HaJson.parseToJsonElement(it[0] as String).jsonObject; Unit },
        )
    }

    private var page = newPage()

    private val provider = answers(
        "addWebMessageListener" to {
            listener = castToSuppLibClass(WebMessageListenerBoundaryInterface::class.java, it[2] as InvocationHandler)!!
            Unit
        },
    )

    companion object {
        internal val factory = answers(
            "getSupportedFeatures" to { arrayOf("WEB_MESSAGE_LISTENER", "ALGORITHMIC_DARKENING") },
            "createWebView" to { Shadow.extract<WebViewStandIn>(it[0]).provider },
            "getWebkitToCompatConverter" to { answers("convertSettings" to { answers() }) },
        )

        @JvmStatic
        @Implementation
        fun getWebViewClassLoader(): ClassLoader = WebViewStandIn::class.java.classLoader!!

        private fun answers(vararg methods: Pair<String, (Array<Any?>) -> Any?>) = InvocationHandler { _, method, arguments ->
            methods.toMap()[method.name]?.invoke(arguments ?: emptyArray()).takeUnless { it == Unit }
        }
    }
}
