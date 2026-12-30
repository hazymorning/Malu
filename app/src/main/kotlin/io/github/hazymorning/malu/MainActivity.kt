package io.github.hazymorning.malu

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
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
import androidx.core.view.doOnPreDraw
import androidx.core.view.postDelayed
import io.github.hazymorning.malu.ui.dashboard.DashboardPage
import io.github.hazymorning.malu.ui.navigation.MaluUi
import io.github.hazymorning.malu.ui.theme.Appearance
import io.github.hazymorning.malu.ui.theme.MaluTheme
import io.github.hazymorning.malu.util.attempt
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

class MainActivity : ComponentActivity() {
    private var dashboardVisible by mutableStateOf(false)
    private var savedBackground: Int? = null
    private var lightBars = true
    private var cover: View? = null
    private var open = false
    // Made ahead of the first dashboard screen, which takes it.
    private var dashboard: DashboardPage? = null
    // Settings asked for by the launcher's shortcut while signed in, until the screens open them: a way there that no page
    // can hide.
    private val settingsAsked = MutableStateFlow(false)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        applyOverrideConfiguration(Appearance.override(newBase.resources.configuration, newBase.graph.settings.settings.value))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val graph = graph
        val signedIn = graph.signedIn.value
        val openSettings = savedInstanceState == null && asksForSettings(intent)
        settingsAsked.value = openSettings && signedIn
        // Android brings the app back to where it was, also hours after it ended the process.
        val atDashboard = savedInstanceState?.getBoolean(DASHBOARD_VISIBLE) ?: !openSettings
io.github.hazymorning.malu.StartLog.mark("activity")
        // Before anything else, as the first frame waits for it.
        val picture = if (atDashboard && signedIn) graph.startPicture.load(this) else null
        enableEdgeToEdge()
        window.isNavigationBarContrastEnforced = false
        super.onCreate(savedInstanceState)
        Appearance.handOver(this, graph.settings.settings.value)
        val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        savedBackground = graph.settings.settings.value.dashboardLook(night)?.page
        if (signedIn) savedBackground?.let { window.setBackgroundDrawable(it.toDrawable()) }
        lightBars = lightBarsOn(savedBackground, night)
        applyBars()
io.github.hazymorning.malu.StartLog.mark("activity ready")
        if (picture != null) {
            if (StartLog.variant == "early") prepare()
            cover(picture)
        } else {
            prepare()
            open()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) splashScreen.setOnExitAnimationListener { splash ->
            StartLog.mark("splash handed over")
            splash.remove()
            // Android 12 then puts the bars back as the splash found them.
            applyBars()
            window.decorView.viewTreeObserver.registerFrameCommitCallback { StartLog.mark("frame without splash committed") }
            window.decorView.doOnPreDraw { it.post(::open) }
        }
        window.decorView.postDelayed(START_LIMIT) {
            open()
            uncover()
        }
    }

    /**
     * Covers the window with the [picture] of the dashboard until that itself is drawn. Nothing else begins before the picture
     * is there, and what keeps the main thread busy, as a WebView does while it starts, only without a splash screen over it.
     */
    private fun cover(picture: CompletableFuture<Bitmap?>) {
        // From Android 12 on, one lies there unless Android makes the activity anew, as for another night mode.
        val splash = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && lastNonConfigurationInstance == null
        val cover = View(this)
        cover.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        (window.decorView as ViewGroup).addView(cover, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        this.cover = cover
        cover.doOnPreDraw {
            StartLog.mark("before the first draw")
            cover.background = attempt { picture.get(PICTURE_LIMIT, TimeUnit.MILLISECONDS) }.getOrNull()?.toDrawable(resources)
            StartLog.mark("picture there: ${cover.background != null}")
            if (StartLog.variant != "commit" && StartLog.variant != "early") cover.post(::prepare)
            cover.viewTreeObserver.registerFrameCommitCallback {
                StartLog.mark("first frame committed")
                if (StartLog.variant == "commit") prepare()
                cover.postDelayed(::open, if (splash) SPLASH_LIMIT else 0)
            }
        }
    }

    private fun prepare() {
        StartLog.mark("prepares")
        if (graph.signedIn.value && !isDestroyed) dashboard = DashboardPage(this, graph, opening = true)
        StartLog.mark("prepared")
    }

    private fun open() {
        if (open || isDestroyed) return
        open = true
        StartLog.mark("opens")
        dashboard?.open()
        StartLog.mark("webview built")
        setContent {
            MaluTheme {
                val palette = MaluTheme.palette
                val dark = isSystemInDarkTheme()
                var pageBackground by remember { mutableStateOf(savedBackground) }
                var screenBackground by remember { mutableStateOf<Int?>(null) }
                val light = lightBarsOn(if (dashboardVisible) pageBackground else screenBackground, dark)
                SideEffect {
                    lightBars = light
                    applyBars()
                }
                MaluUi(
                    graph = graph,
                    settingsAsked = settingsAsked,
                    dashboard = { dashboard?.also { dashboard = null } ?: DashboardPage(this, graph, opening = false) },
                    onShown = {
                        StartLog.mark("drawn")
                        uncover()
                        reportFullyDrawn()
                    },
                    onDashboardBackground = { color ->
                        pageBackground = color
                        window.setBackgroundDrawable((color ?: palette.canvas.toArgb()).toDrawable())
                    },
                    onDashboardVisible = { dashboardVisible = it },
                    onScreenBackground = { screenBackground = it },
                )
            }
        }
    }

    /** Also after a while without a page, as an update may be what mends it. */
    private fun uncover() {
        cover?.let { it.animate().alpha(0f).setDuration(UNCOVER).withEndAction { (it.parent as? ViewGroup)?.removeView(it) }.start() }
        cover = null
        graph.updates.checkAtStart(graph.settings.settings.value.lookForUpdates)
    }

    private fun lightBarsOn(background: Int?, dark: Boolean) = background?.let { ColorUtils.calculateLuminance(it) > 0.5 } ?: !dark

    private fun applyBars() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = lightBars
        controller.isAppearanceLightNavigationBars = lightBars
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

    override fun onDestroy() {
        super.onDestroy()
        dashboard?.host?.destroy()
    }

    companion object {
        const val EXTRA_OPEN_SETTINGS = "io.github.hazymorning.malu.extra.OPEN_SETTINGS"

        private const val DASHBOARD_VISIBLE = "dashboardVisible"

        private const val PICTURE_LIMIT = 500L
        private const val SPLASH_LIMIT = 500L
        private const val START_LIMIT = 3_000L
        private const val UNCOVER = 150L
    }
}
