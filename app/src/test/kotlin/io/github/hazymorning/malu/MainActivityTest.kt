package io.github.hazymorning.malu

import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.os.Looper
import android.view.ViewGroup
import android.webkit.WebView
import androidx.core.graphics.createBitmap
import androidx.core.view.children
import androidx.core.view.descendants
import androidx.test.core.app.ApplicationProvider
import io.github.hazymorning.malu.data.DashboardLook
import io.github.hazymorning.malu.data.LegacyData
import io.github.hazymorning.malu.ui.dashboard.PictureKey
import io.github.hazymorning.malu.ui.dashboard.writePicture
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
import org.robolectric.fakes.RoboSplashScreen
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
        val folder = File(app.noBackupFilesDir, "${LegacyData.OWN}/start").apply { mkdirs() }
        writePicture(folder.resolve(picture.name("page")), createBitmap(picture.width, picture.height), emptyList())
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val cover = (activity.window.decorView as ViewGroup).children.last()
        assertTrue("${cover.background}", cover.background is BitmapDrawable)
        assertEquals("the WebView keeps the main thread busy as it starts", 0, activity.webViews())
        activity.frameDrawn()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
        assertEquals("without a splash screen to wait for, it starts all the same", 1, activity.webViews())
    }

    @Test
    fun theSplashAfterADarkDashboardIsDarkAsWell() {
        app.graph.settings.update { it.withDashboardLook(DashboardLook(page = Color.BLACK), dark = false) }
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().pause().stop().get()
        assertEquals(R.style.Theme_Malu_Dark, (activity.splashScreen as RoboSplashScreen).splashScreenTheme)
    }

    @Test
    fun withoutAPictureThePageOpensAtOnce() {
        assertEquals(1, Robolectric.buildActivity(MainActivity::class.java).setup().get().webViews())
    }
}
