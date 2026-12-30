package io.github.hazymorning.malu

import android.app.Application
import android.content.Context
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewOutcomeReceiver
import androidx.webkit.WebViewStartUpConfig
import androidx.webkit.WebViewStartUpResult
import androidx.webkit.WebViewStartupException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MaluApp : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
io.github.hazymorning.malu.StartLog.mark("app")
        Migration.run(this)
        graph = AppGraph(this).also { it.load() }
io.github.hazymorning.malu.StartLog.mark("graph")
        if (graph.signedIn.value && StartLog.variant != "later") startWebView()
    }

    fun startWebView() {
        run {
            WebViewCompat.startUpWebView(
                this,
                // Its work on the main thread waits until the dashboard's picture shows.
                WebViewStartUpConfig.Builder(::inBackground).setShouldRunUiThreadStartUpTasks(StartLog.variant == "uitasks").build(),
                object : WebViewOutcomeReceiver<WebViewStartUpResult, WebViewStartupException> {
                    override fun onResult(result: WebViewStartUpResult) = StartLog.mark("webview started")

                    override fun onError(error: WebViewStartupException) = Unit
                },
            )
        }
    }

    private fun inBackground(work: Runnable) {
        graph.scope.launch(Dispatchers.IO) {
            try {
io.github.hazymorning.malu.StartLog.mark("webview start begins")
                work.run()
                StartLog.mark("webview background part done")
            } catch (e: RuntimeException) {
                // Without a WebView, or while it updates, this fails; the dashboard then finds it missing and says so.
            }
        }
    }
}

val Context.graph: AppGraph get() = (applicationContext as MaluApp).graph
