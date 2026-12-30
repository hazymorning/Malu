package io.github.hazymorning.malu.ui.dashboard

import android.view.View
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import io.github.hazymorning.malu.web.Insets
import kotlin.math.roundToInt

@Composable
internal fun rememberPageInsets(): State<Insets> {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val view = LocalView.current
    val bars = WindowInsets.systemBars
    val cutout = WindowInsets.displayCutout
    val keyboard = WindowInsets.ime
    val gestures = WindowInsets.systemGestures
    return remember(density, direction, view) {
        // The page ends above the keyboard, so what the keyboard covers needs no room on it.
        val safe = bars.union(cutout).exclude(keyboard)
        derivedStateOf {
            val scale = density.density
            val insets = Insets(
                top = safe.getTop(density).toCss(scale),
                right = safe.getRight(density, direction).toCss(scale),
                bottom = safe.getBottom(density).toCss(scale),
                left = safe.getLeft(density, direction).toCss(scale),
                edgeLeft = gestures.getLeft(density, direction).toCss(scale),
                edgeRight = gestures.getRight(density, direction).toCss(scale),
                keyboard = keyboard.getBottom(density) > 0,
            )
            // The view learns the window's insets before Compose does, in time for the first page.
            if (insets == Insets()) viewInsets(view) ?: insets else insets
        }
    }
}

private fun viewInsets(view: View): Insets? =
    ViewCompat.getRootWindowInsets(view)?.let { pageInsets(it, view.resources.displayMetrics.density) }

internal fun pageInsets(window: WindowInsetsCompat, scale: Float): Insets {
    val safe = window.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
    val keyboard = window.getInsets(WindowInsetsCompat.Type.ime())
    val gestures = window.getInsets(WindowInsetsCompat.Type.systemGestures())
    return Insets(
        top = safe.top.toCss(scale),
        right = safe.right.toCss(scale),
        bottom = (safe.bottom - keyboard.bottom).coerceAtLeast(0).toCss(scale),
        left = safe.left.toCss(scale),
        edgeLeft = gestures.left.toCss(scale),
        edgeRight = gestures.right.toCss(scale),
        keyboard = keyboard.bottom > 0,
    )
}

private fun Int.toCss(density: Float): Int = (this / density).roundToInt()
