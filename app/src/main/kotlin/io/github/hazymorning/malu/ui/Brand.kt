package io.github.hazymorning.malu.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.systemBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.onLayoutRectChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.ui.theme.MaluTheme
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun BrandMark(height: Dp) {
    val mark = painterResource(if (MaluTheme.palette.isDark) R.drawable.brand_mark_on_dark else R.drawable.brand_mark_on_light)
    Image(mark, contentDescription = null, modifier = Modifier.height(height).aspectRatio(mark.ratio))
}

/** The mark that closes a page: its door opens each time the mark comes fully into view and shuts once it is out of sight. */
@Composable
fun QuietBrandMark(height: Dp) {
    val house = painterResource(R.drawable.brand_mark_house)
    val door = painterResource(R.drawable.brand_mark_door)
    val doorway = painterResource(R.drawable.brand_mark_doorway)
    val palette = MaluTheme.palette
    val ink = palette.ink.copy(alpha = QUIET)
    val ground = palette.canvas
    val lamp = if (palette.isDark) LAMP_AT_NIGHT else LAMP_BY_DAY
    val name = stringResource(R.string.app_name)
    val opening = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val bars = WindowInsets.systemBars
    val density = LocalDensity.current
    Spacer(
        Modifier
            .height(height)
            .aspectRatio(house.ratio)
            .semantics {
                contentDescription = name
                role = Role.Image
            }
            .onLayoutRectChanged { bounds ->
                val seen = bounds.fractionVisibleInWindowWithInsets(
                    IntOffset(0, bars.getTop(density)),
                    IntOffset(0, bars.getBottom(density)),
                )
                if (seen >= 1f && opening.targetValue == 0f) {
                    scope.launch { opening.animateTo(1f, tween(OPEN_MS, delayMillis = SETTLE_MS, easing = FastOutSlowInEasing)) }
                } else if (seen == 0f && opening.targetValue != 0f) {
                    scope.launch { opening.snapTo(0f) }
                }
            }
            .drawWithCache {
                val walls = ColorFilter.tint(ink)
                val shut = ColorFilter.tint(ground)
                val light = ColorFilter.tint(lamp)
                val threshold = size.height * THRESHOLD
                val reach = size.height * REACH
                val left = size.width * POOL_LEFT
                val right = size.width * POOL_RIGHT
                val widen = (right - left) * (SPREAD - 1f) / 2f
                val pool = Path().apply {
                    moveTo(left, threshold)
                    lineTo(right, threshold)
                    lineTo(right + widen, threshold + reach)
                    lineTo(left - widen, threshold + reach)
                    close()
                }
                val fall = Brush.verticalGradient(
                    *FADE.map { (at, share) -> at to lamp.copy(alpha = share) }.toTypedArray(),
                    startY = threshold,
                    endY = threshold + reach,
                )
                val swing = Matrix()
                onDrawBehind {
                    val open = opening.value
                    with(house) { draw(size, colorFilter = walls) }
                    if (open == 0f) {
                        with(door) { draw(size, colorFilter = walls) }
                        return@onDrawBehind
                    }
                    with(doorway) { draw(size, alpha = GLOW * open, colorFilter = light) }
                    scale(scaleX = 1f, scaleY = open, pivot = Offset(0f, threshold)) { drawPath(pool, fall, alpha = POOL * open) }
                    swing.turnDoor(WIDEST_TURN * open, size)
                    withTransform({ transform(swing) }) {
                        with(doorway) { draw(size, colorFilter = shut) }
                        with(door) { draw(size, colorFilter = walls) }
                    }
                }
            },
    )
}

/** The door turned by [degrees] into the house, as seen from straight in front of the middle of the mark. */
private fun Matrix.turnDoor(degrees: Float, size: Size) {
    val turn = Math.toRadians(degrees.toDouble())
    val away = sin(turn).toFloat()
    val hinge = size.width * HINGE
    val eyeX = size.width / 2f
    val eyeY = size.height / 2f
    val distance = size.height * DISTANCE
    val across = cos(turn).toFloat() - eyeX * away / distance
    reset()
    values[Matrix.ScaleX] = across
    values[Matrix.TranslateX] = hinge * (1f - across)
    values[Matrix.SkewY] = -eyeY * away / distance
    values[Matrix.TranslateY] = eyeY * hinge * away / distance
    values[Matrix.Perspective0] = -away / distance
    values[Matrix.Perspective2] = 1f + hinge * away / distance
}

private val Painter.ratio: Float get() = intrinsicSize.width / intrinsicSize.height

private const val QUIET = 0.32f

private val LAMP_BY_DAY = Color(0xFFF0C476)
private val LAMP_AT_NIGHT = Color(0xFFFFE0A8)

private const val GLOW = 0.62f
private const val POOL = 0.4f

private val FADE = List(5) {
    val t = it / 4f
    t to (1 - t) * (1 - t)
}

private const val OPEN_MS = 1400
private const val SETTLE_MS = 120
private const val WIDEST_TURN = 72f

// Where the door sits in the mark, as shares of its width and height.
private const val HINGE = 477.47f / 1050f
private const val THRESHOLD = 682f / 688f
private const val POOL_LEFT = 218.43f / 1050f
private const val POOL_RIGHT = 459.47f / 1050f

/** How far the pool reaches, and how much wider it gets on the way, measured against the mark. */
private const val REACH = 260f / 688f
private const val SPREAD = 1.5f

/** How far in front of the mark it is seen from, in heights of the mark. */
private const val DISTANCE = 1600f / 688f
