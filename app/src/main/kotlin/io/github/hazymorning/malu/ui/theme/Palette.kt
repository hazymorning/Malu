package io.github.hazymorning.malu.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import io.github.hazymorning.malu.data.DashboardLook
import io.github.hazymorning.malu.design.Elevation
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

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
    val codeAttribute: Color get() = warning
    val codeString: Color get() = if (isDark) Color(0xFF7ED492) else Color(0xFF146C2E)
    val codeNumber: Color get() = danger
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
    while (steps < MAX_STEPS && !tone(steps).standsApartFrom(others)) steps++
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

private const val INK_CONTRAST = 3f
private const val STEP = 0.05f
private const val APART = 0.025f
private const val MAX_STEPS = 6
private const val RAISED_LIGHT = 0.6f
private const val MUTED_SHARE = 0.3f
private const val MUTED_CONTRAST = 4.5f
private const val FAINT_SHARE = 0.3f
private const val FAINT_CONTRAST = 3f
private const val SHARES = 6
private const val TOAST_SHARE = 0.12f
