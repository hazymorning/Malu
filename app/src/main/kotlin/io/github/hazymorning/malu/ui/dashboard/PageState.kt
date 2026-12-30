package io.github.hazymorning.malu.ui.dashboard

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.hazymorning.malu.web.PageHost

@Stable
internal class PageState(private val view: View) : PageHost.Listener {
    var popups by mutableStateOf(false)
        private set

    /** The page shows another view than its first, which back returns from. */
    var away by mutableStateOf(false)
        private set

    /** Null until the page tells. */
    var ownSettings by mutableStateOf<Boolean?>(null)
        private set

    var dragging by mutableStateOf(false)
        private set
    var overBin by mutableStateOf(false)
        private set

    var cards = false

    override fun onReady() {
        popups = false
    }

    override fun onPopups(open: Boolean) {
        popups = open
    }

    override fun onView(away: Boolean) {
        this.away = away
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
        popups = false
        away = false
        ownSettings = null
        dragging = false
        overBin = false
    }
}
