package io.github.hazymorning.malu.ui.theme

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
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.data.DashboardLook
import io.github.hazymorning.malu.design.Corners
import io.github.hazymorning.malu.design.Elevation
import io.github.hazymorning.malu.design.Radius
import io.github.hazymorning.malu.design.TypeTokens
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The app's colors: the tones come from a look, and the app has no color of its own. */
@Immutable
data class Palette(
    val canvas: Color,
    val surface: Color,
    val raised: Color,
    val sunken: Color,
    val ink: Color,
    val inkMuted: Color,
    val inkFaint: Color,
    val accentSoft: Color,
    val toast: Color,
    val onToast: Color,
    val isDark: Boolean,
) {
    val accent: Color get() = ink
    val onAccent: Color get() = canvas
    val onAccentSoft: Color get() = ink
    val toastAction: Color get() = onToast

    val danger: Color get() = if (isDark) Color(0xFFF2B8B5) else Color(0xFFB3261E)
    val dangerSoft: Color get() = if (isDark) Color(0xFF5C1D1A) else Color(0xFFF9DEDC)
    val onDangerSoft: Color get() = if (isDark) Color(0xFFF9DEDC) else Color(0xFF410E0B)
    val warning: Color get() = if (isDark) Color(0xFFFFB870) else Color(0xFF8C5000)
    val codeAttribute: Color get() = if (isDark) Color(0xFFFFB870) else Color(0xFF8C5000)
    val codeString: Color get() = if (isDark) Color(0xFF7ED492) else Color(0xFF146C2E)
    val codeNumber: Color get() = if (isDark) Color(0xFFF2B8B5) else Color(0xFFB3261E)
    val codeComment: Color get() = if (isDark) Color(0xFF8E918F) else Color(0xFF747775)
    val cardElevation: Dp get() = lifted(Elevation.card)

    /** The shadow of what lies [by] above the page; on a dark one it would not show. */
    fun lifted(by: Dp): Dp = if (isDark) Elevation.none else by
}

internal val MaluLook = DashboardLook(
    page = 0xFFF7F5F1.toInt(),
    surface = 0xFFEFEAE2.toInt(),
    raised = 0xFFFFFFFF.toInt(),
    ink = 0xFF1F1D1A.toInt(),
    inkMuted = 0xFF66615A.toInt(),
    radius = 24f,
    dark = false,
)

internal val MaluNightLook = DashboardLook(
    page = 0xFF1A1918.toInt(),
    surface = 0xFF252422.toInt(),
    raised = 0xFF312E2A.toInt(),
    ink = 0xFFE4DFD8.toInt(),
    inkMuted = 0xFF9C968D.toInt(),
    radius = 24f,
    dark = true,
)

internal val Light = checkNotNull(paletteOf(MaluLook))

internal val Dark = checkNotNull(paletteOf(MaluNightLook))

private fun Palette.scheme(): ColorScheme {
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = accentSoft,
        onPrimaryContainer = onAccentSoft,
        inversePrimary = onToast,
        secondary = accent,
        onSecondary = onAccent,
        secondaryContainer = accentSoft,
        onSecondaryContainer = onAccentSoft,
        tertiary = ink,
        onTertiary = onAccent,
        tertiaryContainer = accentSoft,
        onTertiaryContainer = onAccentSoft,
        background = canvas,
        onBackground = ink,
        surface = canvas,
        onSurface = ink,
        surfaceVariant = sunken,
        onSurfaceVariant = inkMuted,
        surfaceTint = Color.Transparent,
        inverseSurface = toast,
        inverseOnSurface = onToast,
        error = danger,
        onError = if (isDark) Color(0xFF601410) else Color(0xFFFFFFFF),
        errorContainer = dangerSoft,
        onErrorContainer = onDangerSoft,
        outline = inkFaint,
        outlineVariant = Color.Transparent,
        surfaceBright = raised,
        surfaceDim = canvas,
        surfaceContainerLowest = raised,
        surfaceContainerLow = surface,
        surfaceContainer = raised,
        surfaceContainerHigh = raised,
        surfaceContainerHighest = sunken,
    )
}

private val LightScheme = Light.scheme()

private val DarkScheme = Dark.scheme()

val Cabin = FontFamily(listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { Font(R.font.cabin, it) })

private val MaluTypography = Typography().let { base ->
    base.copy(
        displaySmall = base.displaySmall.copy(
            fontSize = TypeTokens.displaySize,
            lineHeight = TypeTokens.displayLine,
            fontWeight = FontWeight.Normal,
        ),
        headlineMedium = base.headlineMedium.copy(
            fontSize = TypeTokens.headlineSize,
            lineHeight = TypeTokens.headlineLine,
            fontWeight = FontWeight.Normal,
        ),
        headlineSmall = base.headlineSmall.copy(
            fontSize = TypeTokens.headlineSmallSize,
            lineHeight = TypeTokens.headlineSmallLine,
            fontWeight = FontWeight.Normal,
        ),
        titleLarge = base.titleLarge.copy(fontSize = TypeTokens.titleLargeSize, lineHeight = TypeTokens.titleLargeLine, fontWeight = FontWeight.Medium),
        titleMedium = base.titleMedium.copy(
            fontSize = TypeTokens.titleSize,
            lineHeight = TypeTokens.titleLine,
            fontWeight = FontWeight.Medium,
            letterSpacing = TypeTokens.tracking,
        ),
        bodyLarge = base.bodyLarge.copy(fontSize = TypeTokens.bodyLargeSize, lineHeight = TypeTokens.bodyLargeLine, letterSpacing = TypeTokens.bodyTracking),
        bodyMedium = base.bodyMedium.copy(fontSize = TypeTokens.bodySize, lineHeight = TypeTokens.bodyLine, letterSpacing = TypeTokens.bodyTracking),
        labelLarge = base.labelLarge.copy(
            fontSize = TypeTokens.labelSize,
            lineHeight = TypeTokens.labelLine,
            fontWeight = FontWeight.Medium,
            letterSpacing = TypeTokens.labelTracking,
        ),
    )
}.let { type ->
    type.copy(
        displayLarge = type.displayLarge.copy(fontFamily = Cabin),
        displayMedium = type.displayMedium.copy(fontFamily = Cabin),
        displaySmall = type.displaySmall.copy(fontFamily = Cabin),
        headlineLarge = type.headlineLarge.copy(fontFamily = Cabin),
        headlineMedium = type.headlineMedium.copy(fontFamily = Cabin),
        headlineSmall = type.headlineSmall.copy(fontFamily = Cabin),
        titleLarge = type.titleLarge.copy(fontFamily = Cabin),
        titleMedium = type.titleMedium.copy(fontFamily = Cabin),
        titleSmall = type.titleSmall.copy(fontFamily = Cabin),
        bodyLarge = type.bodyLarge.copy(fontFamily = Cabin),
        bodyMedium = type.bodyMedium.copy(fontFamily = Cabin),
        bodySmall = type.bodySmall.copy(fontFamily = Cabin),
        labelLarge = type.labelLarge.copy(fontFamily = Cabin),
        labelMedium = type.labelMedium.copy(fontFamily = Cabin),
        labelSmall = type.labelSmall.copy(fontFamily = Cabin),
    )
}

val CodeStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = TypeTokens.codeSize, lineHeight = TypeTokens.codeLine)

internal val MaluShapes = shapesOf(Radius.card)

object Motion {
    const val ENTER = 220
    const val EXIT = 160
    private val Settle = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    fun <T> enter(): FiniteAnimationSpec<T> = tween(ENTER, easing = Settle)

    fun <T> exit(): FiniteAnimationSpec<T> = tween(EXIT, easing = FastOutLinearInEasing)

    /** Shows something in place, or as it comes [from] a share of its height further down, or up below zero. */
    fun show(from: Float = 0f): EnterTransition = fadeIn(enter()) + slideInVertically(enter()) { (it * from).roundToInt() }

    fun hide(to: Float = 0f): ExitTransition = fadeOut(exit()) + slideOutVertically(exit()) { (it * to).roundToInt() }
}

val LocalGroupCorner = staticCompositionLocalOf { Radius.groupMax }

val LocalPalette = staticCompositionLocalOf { Light }

object MaluTheme {
    val palette: Palette @Composable get() = LocalPalette.current
}

@Composable
fun MaluTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalPalette provides if (dark) Dark else Light) {
        MaterialTheme(
            colorScheme = if (dark) DarkScheme else LightScheme,
            typography = MaluTypography,
            shapes = MaluShapes,
            content = content,
        )
    }
}

/** The screens above the dashboard take the colors and corners of its [look] where its page declares them. */
@Composable
fun SettingsTheme(look: DashboardLook?, content: @Composable () -> Unit) {
    val palette = rememberSettingsPalette(look)
    val scheme = remember(palette) { palette.scheme() }
    val shapes = remember(look?.radius) { settingsShapes(look?.radius) }
    val corner = look?.radius?.let(Radius::fromLook)?.coerceAtMost(Radius.groupMax) ?: Radius.groupMax
    CompositionLocalProvider(LocalPalette provides palette, LocalGroupCorner provides corner) {
        MaterialTheme(colorScheme = scheme, typography = MaluTypography, shapes = shapes, content = content)
    }
}

@Composable
fun rememberSettingsPalette(look: DashboardLook?): Palette {
    val dark = isSystemInDarkTheme()
    return remember(look, dark) { settingsPalette(look, dark) }
}

fun settingsPalette(look: DashboardLook?, dark: Boolean): Palette =
    look?.takeIf { it.dark == dark }?.let(::paletteOf) ?: if (dark) Dark else Light

private fun paletteOf(look: DashboardLook): Palette? {
    val canvas = Color(look.page ?: return null)
    val ink = Color(look.ink ?: return null)
    // Unreadable settings would also hide the way to fix the stylesheet, so the app's own colors stay instead.
    if (contrast(ink, canvas) < INK_CONTRAST) return null
    val surface = apart(Color(look.surface ?: return null), ink, listOf(canvas), from = 0)
    val darkTones = ink.lightness() > canvas.lightness()
    val lift = look.raised?.let(::Color) ?: if (darkTones) {
        apart(surface, ink, listOf(canvas, surface))
    } else {
        lerp(if (canvas.lightness() > surface.lightness()) canvas else surface, Color.White, RAISED_LIGHT)
    }
    val tones = listOf(canvas, surface, lift)
    val sunk = if (darkTones) sunkAtNight(canvas, surface, tones) else null
    val track = sunk ?: apart(surface, ink, tones)
    val (sunken, raised) =
        if (darkTones && look.raised == null && track.lightness() > lift.lightness()) lift to track else track to lift
    val grounds = listOf(canvas, surface, raised, sunken)
    val inkMuted = look.inkMuted?.let(::Color)
        ?.takeIf { muted -> grounds.all { contrast(muted, it) >= MUTED_CONTRAST } }
        ?: readable(ink, grounds, MUTED_SHARE, MUTED_CONTRAST)
    return Palette(
        canvas = canvas,
        surface = surface,
        raised = raised,
        sunken = sunken,
        ink = ink,
        inkMuted = inkMuted,
        inkFaint = readable(inkMuted, grounds, FAINT_SHARE, FAINT_CONTRAST),
        accentSoft = apart(surface, ink, grounds, from = 2),
        toast = if (darkTones) lerp(raised, ink, TOAST_SHARE) else lerp(ink, canvas, TOAST_SHARE),
        onToast = if (darkTones) ink else canvas,
        isDark = darkTones,
    )
}

private fun sunkAtNight(canvas: Color, surface: Color, tones: List<Color>): Color? =
    listOf(if (canvas.lightness() < surface.lightness()) canvas else surface, surface)
        .map { apart(it, Color.Black, tones) }
        .firstOrNull { it.standsApartFrom(tones) }

private fun apart(start: Color, toward: Color, others: List<Color>, from: Int = 1): Color {
    fun tone(steps: Int) = if (steps == 0) start else lerp(start, toward, STEP * steps)
    var steps = from
    while (steps < MOST_STEPS && !tone(steps).standsApartFrom(others)) steps++
    return tone(steps)
}

private fun Color.standsApartFrom(others: List<Color>): Boolean = others.all { abs(it.lightness() - lightness()) >= APART }

private fun readable(from: Color, grounds: List<Color>, share: Float, contrast: Float): Color =
    (SHARES downTo 1).map { lerp(from, grounds.first(), share * it / SHARES) }
        .firstOrNull { tone -> grounds.all { contrast(tone, it) >= contrast } } ?: from

private fun Color.lightness(): Float = convert(ColorSpaces.Oklab).red

private fun contrast(a: Color, b: Color): Float {
    val light = max(a.luminance(), b.luminance())
    val dark = min(a.luminance(), b.luminance())
    return (light + 0.05f) / (dark + 0.05f)
}

fun settingsShapes(radius: Float?): Shapes = radius?.let { shapesOf(Radius.fromLook(it)) } ?: MaluShapes

private fun shapesOf(card: Dp): Shapes {
    val corners = Corners(card)
    return Shapes(
        extraSmall = RoundedCornerShape(corners.extraSmall),
        small = RoundedCornerShape(corners.small),
        medium = RoundedCornerShape(corners.medium),
        large = RoundedCornerShape(corners.large),
        extraLarge = RoundedCornerShape(corners.extraLarge),
    )
}

private const val INK_CONTRAST = 3f
private const val STEP = 0.05f
private const val APART = 0.025f
private const val MOST_STEPS = 6
private const val RAISED_LIGHT = 0.6f
private const val MUTED_SHARE = 0.3f
private const val MUTED_CONTRAST = 4.5f
private const val FAINT_SHARE = 0.3f
private const val FAINT_CONTRAST = 3f
private const val SHARES = 6
private const val TOAST_SHARE = 0.12f
