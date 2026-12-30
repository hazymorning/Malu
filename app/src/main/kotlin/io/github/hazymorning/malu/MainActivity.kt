package io.github.hazymorning.malu

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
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
import io.github.hazymorning.malu.ui.dashboard.DashboardPage
import io.github.hazymorning.malu.ui.navigation.MaluUi
import io.github.hazymorning.malu.ui.theme.Appearance
import io.github.hazymorning.malu.ui.theme.MaluTheme
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    private var dashboardVisible by mutableStateOf(false)
    private var lightBars = true
    // Opened with the activity, for its first dashboard screen.
    private var dashboard: DashboardPage? = null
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
        StartLog.mark("activity")
        if (graph.signedIn.value) dashboard = DashboardPage(this, graph, opening = true)
        StartLog.mark("page asked for")
        setContent {
            MaluTheme {
                val palette = MaluTheme.palette
                val dark = isSystemInDarkTheme()
                var pageBackground by remember { mutableStateOf(savedBackground) }
                var screenBackground by remember { mutableStateOf<Int?>(null) }
                val barsBackground = if (dashboardVisible) pageBackground else screenBackground
                val light = barsBackground?.let { ColorUtils.calculateLuminance(it) > 0.5 } ?: !dark
                SideEffect {
                    lightBars = light
                    applyBars()
                }
                MaluUi(
                    graph = graph,
                    settingsAsked = settingsAsked,
                    dashboard = { dashboard?.also { dashboard = null } ?: DashboardPage(this, graph, opening = false) },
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) splashScreen.setOnExitAnimationListener { splash ->
            splash.remove()
            // Android 12 then puts the bars back as the splash found them.
            applyBars()
        }
        window.decorView.postDelayed(::started, START_LIMIT)
        StartLog.mark("screens set")
        window.decorView.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                window.decorView.viewTreeObserver.removeOnPreDrawListener(this)
                StartLog.mark("first frame")
                return true
            }
        })
    }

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

    override fun onStop() {
        super.onStop()
        graph.save()
    }

    override fun onDestroy() {
        super.onDestroy()
        dashboard?.host?.destroy()
    }

    private fun shown() {
        StartLog.mark("drawn")
        reportFullyDrawn()
        started()
    }

    /** Also without a page, as an update may be what mends it. */
    private fun started() = graph.updates.checkAtStart(graph.settings.settings.value.lookForUpdates)

    companion object {
        const val EXTRA_OPEN_SETTINGS = "io.github.hazymorning.malu.extra.OPEN_SETTINGS"

        private const val START_LIMIT = 3_000L
    }
}
