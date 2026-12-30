package io.github.hazymorning.malu.ui.dashboard

import io.github.hazymorning.malu.StartLog
import android.app.Activity
import android.graphics.Point
import android.os.Build
import androidx.core.view.WindowInsetsCompat
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.content.cards
import io.github.hazymorning.malu.web.Insets
import io.github.hazymorning.malu.web.PageBuilder
import io.github.hazymorning.malu.web.PageFonts
import io.github.hazymorning.malu.web.PageHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The page that shows the library, and each change of it. As the app opens, the activity makes it before its screens: the
 * WebView then starts while the library loads, and the page while the screens are made.
 */
internal class DashboardPage(private val activity: Activity, private val graph: AppGraph, opening: Boolean) {
    val host = PageHost(activity, graph, opening)

    /** Whether another screen is over the page. */
    val covered = MutableStateFlow(false)

    init {
        if (opening) open()
        host.scope.launch(Dispatchers.Default) { follow() }
    }

    private fun open() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val window = activity.windowManager.currentWindowMetrics
            val insets = WindowInsetsCompat.toWindowInsetsCompat(window.windowInsets)
            host.open(window.bounds.width(), window.bounds.height(), pageInsets(insets, activity.resources.displayMetrics.density))
        } else {
            @Suppress("DEPRECATION")
            val size = Point().also(activity.windowManager.defaultDisplay::getRealSize)
            host.open(size.x, size.y, Insets())
        }
    }

    private suspend fun follow() {
        graph.ready.first { it }
        val language = activity.resources.configuration.locales[0].toLanguageTag()
        val font = graph.settings.settings.map { it.dashboardFont }.distinctUntilChanged()
        var shown = false
        combine(graph.library.library, graph.fonts.fonts, font, ::Triple).collectLatest { (library, fonts, font) ->
            // While another screen covers a dashboard with cards, as the editor does, a rebuild waits for the changes to
            // pause, so that a run of them loads the page once; the dashboard showing again ends the wait.
            if (shown) withTimeoutOrNull(COVERED_REBUILD_WAIT) { covered.first { !it } }
            io.github.hazymorning.malu.StartLog.mark("page is made")
            host.show(PageBuilder.dashboard(library, graph.entities.snapshot.value, host.insets, language, PageFonts(fonts, font)))
            io.github.hazymorning.malu.StartLog.mark("page made")
            shown = library.cards().isNotEmpty()
        }
    }

    private companion object {
        const val COVERED_REBUILD_WAIT = 750L
    }
}
