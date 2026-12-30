package io.github.hazymorning.malu

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.os.Looper
import android.view.ViewGroup
import android.webkit.WebView
import androidx.core.graphics.createBitmap
import androidx.core.view.children
import androidx.core.view.descendants
import androidx.test.core.app.ApplicationProvider
import io.github.hazymorning.malu.data.LegacyData
import io.github.hazymorning.malu.ui.dashboard.PictureKey
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.io.File
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = MaluApp::class)
class MainActivityTest {
    private val app = ApplicationProvider.getApplicationContext<MaluApp>()

    @Before
    fun signIn() {
        signedIn(app).end()
        app.onCreate()
    }

    @After
    fun end() = app.graph.end()

    private fun MainActivity.webViews() = (window.decorView as ViewGroup).descendants.count { it is WebView }

    /** Robolectric draws without the graphics hardware, which tells when a frame is on its way to the screen. */
    private fun MainActivity.frameDrawn() =
        ReflectionHelpers.callInstanceMethod<List<Runnable>>(window.decorView.viewTreeObserver, "captureFrameCommitCallbacks").forEach(Runnable::run)

    @Test
    fun theDashboardsPictureShowsBeforeTheWebViewStarts() {
        val picture = PictureKey(night = false, width = 320, height = 470, density = 160, fontScale = 1f, language = "en-US")
        File(app.noBackupFilesDir, "${LegacyData.OWN}/start").apply { mkdirs() }.resolve(picture.name("page")).outputStream().use {
            createBitmap(picture.width, picture.height).compress(Bitmap.CompressFormat.JPEG, 80, it)
        }
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val cover = (activity.window.decorView as ViewGroup).children.last()
        assertTrue("${cover.background}", cover.background is BitmapDrawable)
        assertEquals("the WebView keeps the main thread busy as it starts", 0, activity.webViews())
        activity.frameDrawn()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
        assertEquals("without a splash screen to wait for, it starts all the same", 1, activity.webViews())
    }

    @Test
    fun withoutAPictureThePageOpensAtOnce() {
        assertEquals(1, Robolectric.buildActivity(MainActivity::class.java).setup().get().webViews())
    }
}
