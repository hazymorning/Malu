package io.github.hazymorning.malu.ui.theme

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kotlin.math.roundToInt

object Motion {
    const val ENTER = 220
    const val EXIT = 160
    private val Settle = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    fun <T> enter(): FiniteAnimationSpec<T> = tween(ENTER, easing = Settle)

    fun <T> exit(): FiniteAnimationSpec<T> = tween(EXIT, easing = FastOutLinearInEasing)

    fun show(from: Float = 0f): EnterTransition = fadeIn(enter()) + slideInVertically(enter()) { (it * from).roundToInt() }

    fun hide(to: Float = 0f): ExitTransition = fadeOut(exit()) + slideOutVertically(exit()) { (it * to).roundToInt() }
}

@Composable
fun Appearing(visible: Boolean, modifier: Modifier = Modifier, from: Float = 0f, content: @Composable () -> Unit) {
    AnimatedVisibility(visible, modifier, enter = Motion.show(from), exit = Motion.hide(from)) { content() }
}
