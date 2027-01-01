package io.github.hazymorning.malu.ui.theme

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
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.data.DashboardLook
import io.github.hazymorning.malu.design.Corners
import io.github.hazymorning.malu.design.Radius
import io.github.hazymorning.malu.design.TypeTokens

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

private val MaluTypography = Typography(Cabin).run {
    copy(
        displaySmall = displaySmall.copy(
            fontSize = TypeTokens.displaySize,
            lineHeight = TypeTokens.displayLine,
            fontWeight = FontWeight.Normal,
        ),
        headlineMedium = headlineMedium.copy(
            fontSize = TypeTokens.headlineSize,
            lineHeight = TypeTokens.headlineLine,
            fontWeight = FontWeight.Normal,
        ),
        headlineSmall = headlineSmall.copy(
            fontSize = TypeTokens.headlineSmallSize,
            lineHeight = TypeTokens.headlineSmallLine,
            fontWeight = FontWeight.Normal,
        ),
        titleLarge = titleLarge.copy(fontSize = TypeTokens.titleLargeSize, lineHeight = TypeTokens.titleLargeLine, fontWeight = FontWeight.Medium),
        titleMedium = titleMedium.copy(
            fontSize = TypeTokens.titleSize,
            lineHeight = TypeTokens.titleLine,
            fontWeight = FontWeight.Medium,
            letterSpacing = TypeTokens.tracking,
        ),
        bodyLarge = bodyLarge.copy(fontSize = TypeTokens.bodyLargeSize, lineHeight = TypeTokens.bodyLargeLine, letterSpacing = TypeTokens.bodyTracking),
        bodyMedium = bodyMedium.copy(fontSize = TypeTokens.bodySize, lineHeight = TypeTokens.bodyLine, letterSpacing = TypeTokens.bodyTracking),
        labelLarge = labelLarge.copy(
            fontSize = TypeTokens.labelSize,
            lineHeight = TypeTokens.labelLine,
            fontWeight = FontWeight.Medium,
            letterSpacing = TypeTokens.labelTracking,
        ),
        labelMedium = labelMedium.copy(
            fontSize = TypeTokens.labelSmallSize,
            lineHeight = TypeTokens.labelSmallLine,
            fontWeight = FontWeight.Medium,
            letterSpacing = TypeTokens.labelTracking,
        ),
    )
}

val CodeStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = TypeTokens.codeSize, lineHeight = TypeTokens.codeLine)

internal val MaluShapes = shapesOf(Radius.card)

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
