package io.github.hazymorning.malu.ui.dashboard

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.hazymorning.malu.data.DashboardLook
import io.github.hazymorning.malu.web.PageHost

@Stable
internal class PageState(private val view: View) : PageHost.Listener {
    var drawn by mutableStateOf(false)
        private set

    var popups by mutableStateOf(false)
        private set

    /** The page shows another view than its first, which back returns from. */
    var away by mutableStateOf(false)
        private set

    /** The view in sight, if the dashboard has views. */
    var viewName by mutableStateOf<String?>(null)
        private set

    /** The look of the view in sight, which may have one of its own. Null until the page tells. */
    var look by mutableStateOf<DashboardLook?>(null)
        private set

    var scrolled by mutableStateOf(false)
        private set

    /** Null until the page tells. */
    var ownSettings by mutableStateOf<Boolean?>(null)
        private set

    var dragging by mutableStateOf(false)
        private set
    var overBin by mutableStateOf(false)
        private set

    override fun onLoad() {
        drawn = false
    }

    override fun onReady() {
        popups = false
        scrolled = false
    }

    override fun onDrawn() {
        drawn = true
    }

    override fun onPopups(open: Boolean) {
        popups = open
    }

    override fun onView(away: Boolean, view: String?) {
        this.away = away
        viewName = view
    }

    override fun onLook(look: DashboardLook?, dark: Boolean) {
        this.look = look
    }

    override fun onScrolled(scrolled: Boolean) {
        this.scrolled = scrolled
    }

    override fun onOwnSettings(own: Boolean) {
        ownSettings = own
    }

    override fun onDrag(phase: String, bin: Boolean) {
        dragging = phase != "end"
        if (bin && !overBin) view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        overBin = dragging && bin
    }

    override fun onGone() {
        drawn = false
        popups = false
        away = false
        scrolled = false
        ownSettings = null
        dragging = false
        overBin = false
    }
}
