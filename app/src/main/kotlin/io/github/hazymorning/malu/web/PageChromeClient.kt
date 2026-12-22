package io.github.hazymorning.malu.web

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ApplicationInfo
import android.webkit.ConsoleMessage
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.WebChromeClient
import android.webkit.WebView
import kotlin.math.roundToInt

/**
 * What a page shows beside itself. Its console may name the user or the home's states, so only a debug build logs it.
 * Its dialogs could pose as the app's, so one shows only where [allows] says so for the length of its text.
 */
class PageChromeClient(context: Context, private val allows: (Int) -> Boolean = { false }) : WebChromeClient() {
    private val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    override fun onConsoleMessage(message: ConsoleMessage): Boolean = !debuggable

    override fun onJsAlert(view: WebView, url: String?, message: String?, result: JsResult): Boolean = refused(result, message)

    override fun onJsConfirm(view: WebView, url: String?, message: String?, result: JsResult): Boolean = refused(result, message)

    override fun onJsPrompt(view: WebView, url: String?, message: String?, defaultValue: String?, result: JsPromptResult): Boolean =
        refused(result, message, defaultValue)

    override fun onJsBeforeUnload(view: WebView, url: String?, message: String?, result: JsResult): Boolean {
        result.confirm()
        return true
    }

    private fun refused(result: JsResult, vararg texts: String?): Boolean {
        if (allows(texts.sumOf { it.orEmpty().length })) return false
        result.cancel()
        return true
    }
}

/** Lets a page run its scripts and keep what it stores, in letters of the phone's size, but reach none of its files. */
@SuppressLint("SetJavaScriptEnabled")
fun WebView.allowScriptsAndStorage() = with(settings) {
    javaScriptEnabled = true
    domStorageEnabled = true
    allowFileAccess = false
    allowContentAccess = false
    textZoom = (resources.configuration.fontScale * 100).roundToInt()
}
