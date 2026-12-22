package org.chromium.support_lib_glue

import io.github.hazymorning.malu.web.WebViewStandIn
import java.lang.reflect.InvocationHandler

/** Where androidx.webkit looks, by this name, for the WebView's side of itself. */
@Suppress("unused")
object SupportLibReflectionUtil {
    @JvmStatic fun createWebViewProviderFactory(): InvocationHandler = WebViewStandIn.factory
}
