package io.github.hazymorning.malu

import android.util.AndroidRuntimeException
import android.webkit.WebView
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowWebView
import java.util.concurrent.CountDownLatch

/** A phone whose WebView is missing, switched off or being updated: whoever needs it meets Android's exception. */
@Implements(WebView::class)
internal class NoWebView : ShadowWebView() {
    @Implementation
    override fun ensureProviderCreated() {
        getFactory()
    }

    companion object {
        /** Counts down when someone asked for the WebView. */
        var asked = CountDownLatch(1)

        @Implementation
        @JvmStatic
        fun getFactory(): Any {
            asked.countDown()
            throw AndroidRuntimeException("Failed to load WebView provider: No WebView installed")
        }
    }
}
