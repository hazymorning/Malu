package io.github.hazymorning.malu

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.WindowCompat
import io.github.hazymorning.malu.ui.MaluUi
import io.github.hazymorning.malu.ui.theme.Appearance
import io.github.hazymorning.malu.ui.theme.MaluTheme
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.CompletableFuture

class MainActivity : ComponentActivity() {
    private var opening by mutableStateOf(true)
    private var dashboardVisible by mutableStateOf(false)
    private var cover: View? = null
    // Settings asked for by the launcher's shortcut while signed in, until the screens open them: a way there that no page
    // can hide.
    private val settingsAsked = MutableStateFlow(false)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        applyOverrideConfiguration(Appearance.override(newBase.resources.configuration, newBase.graph.settings.settings.value))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        window.isNavigationBarContrastEnforced = false
        super.onCreate(savedInstanceState)
        val graph = graph
        Appearance.handOver(this, graph.settings.settings.value)
        val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val savedBackground = graph.settings.settings.value.dashboardLook(night)?.page
        if (graph.signedIn.value && savedBackground != null) window.setBackgroundDrawable(savedBackground.toDrawable())
        val openSettings = savedInstanceState == null && asksForSettings(intent)
        settingsAsked.value = openSettings && graph.signedIn.value
        // Android brings the app back to where it was, also hours after it ended the process.
        val atDashboard = savedInstanceState?.getBoolean(DASHBOARD_VISIBLE) ?: !openSettings
        val picture = if (atDashboard && graph.signedIn.value) graph.startPicture.load(this) else null
        setContent {
            MaluTheme {
                val palette = MaluTheme.palette
                val dark = isSystemInDarkTheme()
                var pageBackground by remember { mutableStateOf(savedBackground) }
                var screenBackground by remember { mutableStateOf<Int?>(null) }
                val barsBackground = if (dashboardVisible) pageBackground else screenBackground
                val lightBars = barsBackground?.let { ColorUtils.calculateLuminance(it) > 0.5 } ?: !dark
                SideEffect {
                    val controller = WindowCompat.getInsetsController(window, window.decorView)
                    controller.isAppearanceLightStatusBars = lightBars
                    controller.isAppearanceLightNavigationBars = lightBars
                }
                MaluUi(
                    graph = graph,
                    settingsAsked = settingsAsked,
                    opening = { opening },
                    onShown = ::shown,
                    onDashboardBackground = { color ->
                        pageBackground = color
                        window.setBackgroundDrawable((color ?: palette.canvas.toArgb()).toDrawable())
                    },
                    onDashboardVisible = { dashboardVisible = it },
                    onScreenBackground = { screenBackground = it },
                )
            }
        }
        cover(picture)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (graph.signedIn.value && asksForSettings(intent)) settingsAsked.value = true
    }

    private fun asksForSettings(intent: Intent): Boolean {
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return false
        return try {
            intent.getBooleanExtra(EXTRA_OPEN_SETTINGS, false)
        } catch (e: RuntimeException) {
            // Any app can start this activity, also with extras that cannot be unpacked here.
            false
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(DASHBOARD_VISIBLE, dashboardVisible)
    }

    override fun onStop() {
        super.onStop()
        graph.save()
    }

    /** Until the first screen is drawn, the window shows the splash's colour or the start [picture]. */
    private fun cover(picture: CompletableFuture<Bitmap?>?) {
        val cover = View(this).apply {
            // The splash's colour; before Android 12 it follows the system's night mode rather than the app's.
            setBackgroundColor(applicationContext.getColor(R.color.page))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        (window.decorView as ViewGroup).addView(cover, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        this.cover = cover
        if (picture != null) waitForPicture(cover, picture)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) splashScreen.setOnExitAnimationListener { it.remove() }
        cover.postDelayed(::uncover, FIRST_FRAME_LIMIT)
    }

    /** The first frame waits a moment for the picture, so that the cover's colour never shows before it. */
    private fun waitForPicture(cover: View, picture: CompletableFuture<Bitmap?>) {
        cover.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            private var until = 0L

            override fun onPreDraw(): Boolean {
                val now = SystemClock.uptimeMillis()
                if (until == 0L) until = now + PICTURE_WAIT
                if (!picture.isDone && now < until) return false
                cover.viewTreeObserver.removeOnPreDrawListener(this)
                picture.getNow(null)?.let { cover.background = it.toDrawable(resources) }
                return true
            }
        })
    }

    private fun shown() {
        uncover()
        reportFullyDrawn()
    }

    private fun uncover() {
        val cover = cover ?: return
        this.cover = null
        opening = false
        cover.animate().alpha(0f).setDuration(UNCOVER).withEndAction { (cover.parent as? ViewGroup)?.removeView(cover) }.start()
        // The update check waits until the first screen is up, so that it does not slow the start.
        graph.updates.checkAtStart(graph.settings.settings.value.lookForUpdates)
    }

    companion object {
        const val EXTRA_OPEN_SETTINGS = "io.github.hazymorning.malu.extra.OPEN_SETTINGS"

        private const val DASHBOARD_VISIBLE = "dashboardVisible"

        /** How long the start waits for the first screen; one that takes longer appears in the open window. */
        private const val FIRST_FRAME_LIMIT = 3_000L
        private const val PICTURE_WAIT = 100L
        private const val UNCOVER = 150L
    }
}
