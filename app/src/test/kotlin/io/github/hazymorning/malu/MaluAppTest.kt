package io.github.hazymorning.malu

import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

// The package gives the test classes of its own: in those another test used, androidx.webkit has already found a WebView.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = MaluApp::class, shadows = [NoWebView::class], instrumentedPackages = ["androidx.webkit.internal"])
class MaluAppTest {
    @Test
    fun noLibraryFetchesAFontForEmoji() {
        val app = ApplicationProvider.getApplicationContext<MaluApp>()
        val startup = ComponentName(app, "androidx.startup.InitializationProvider")
        val started = app.packageManager.getProviderInfo(startup, PackageManager.GET_META_DATA).metaData.keySet().toList()
        assertTrue("$started", "androidx.lifecycle.ProcessLifecycleInitializer" in started)
        assertFalse("$started", "androidx.emoji2.text.EmojiCompatInitializer" in started)
    }

    @Test
    fun withoutAWebViewTheAppStartsAllTheSame() {
        val app = ApplicationProvider.getApplicationContext<MaluApp>()
        signedIn(app).end()
        val crashes = LinkedBlockingQueue<Throwable>()
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, crash -> crashes += crash }
        try {
            NoWebView.asked = CountDownLatch(1)
            app.onCreate()
            Robolectric.buildActivity(MainActivity::class.java).setup()
            assertTrue(NoWebView.asked.await(20, TimeUnit.SECONDS))
            assertNull(crashes.poll(1, TimeUnit.SECONDS))
        } finally {
            app.graph.end()
            Thread.setDefaultUncaughtExceptionHandler(before)
        }
    }
}
