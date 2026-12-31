package io.github.hazymorning.malu.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import io.github.hazymorning.malu.content.MaluStyle
import io.github.hazymorning.malu.data.DashboardLook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

class SettingsThemeTest {
    private val day = MaluLook
    private val night = MaluNightLook

    private val faint = Color(0xFF909090)
    private val readable = Color(0xFF8C8C8C)

    private val quietBelow = Color(0xFF646464)
    private val quietAbove = Color(0xFF636363)

    private val onlyThree = Color(0xFF7C7C7C)

    private fun Color.lightness() = convert(ColorSpaces.Oklab).red

    private fun Color.chroma(): Float {
        val lab = convert(ColorSpaces.Oklab)
        return hypot(lab.green, lab.blue)
    }

    private fun contrast(a: Color, b: Color) =
        (max(a.luminance(), b.luminance()) + 0.05f) / (min(a.luminance(), b.luminance()) + 0.05f)

    private fun assertApart(a: Color, b: Color) = assertTrue("$a and $b look alike", abs(a.lightness() - b.lightness()) >= 0.025f)

    private fun assertMonochrome(palette: Palette) {
        assertEquals(palette.ink, palette.accent)
        assertEquals(palette.canvas, palette.onAccent)
        assertEquals(palette.ink, palette.onAccentSoft)
        assertEquals(palette.onToast, palette.toastAction)
        val neutral = listOf(palette.accent, palette.onAccent, palette.accentSoft, palette.onAccentSoft, palette.toastAction)
        for (color in neutral) assertTrue("$color is colored", color.chroma() < 0.03f)
        assertApart(palette.accentSoft, palette.canvas)
        assertApart(palette.accentSoft, palette.surface)
    }

    /** Second lines read at 4.5:1 on every tone they lie on, and what is faint, such as a placeholder, at 3:1. */
    private fun assertReadable(palette: Palette) {
        for (tone in listOf(palette.canvas, palette.surface, palette.raised, palette.sunken)) {
            assertTrue("${palette.inkMuted} on $tone", contrast(palette.inkMuted, tone) >= 4.5f)
            assertTrue("${palette.inkFaint} on $tone", contrast(palette.inkFaint, tone) >= 3f)
        }
    }

    private fun assertOwnCodeColors(own: Palette, palette: Palette) {
        assertEquals(own.codeNumber, palette.codeNumber)
        assertEquals(own.codeString, palette.codeString)
        assertEquals(own.codeAttribute, palette.codeAttribute)
        assertEquals(own.codeComment, palette.codeComment)
    }

    @Test
    fun theAppsOwnColorsAndCornersAreThoseOfTheMaluLook() {
        assertEquals(Light, settingsPalette(MaluLook, dark = false))
        assertEquals(Dark, settingsPalette(MaluNightLook, dark = true))
        assertEquals(MaluShapes, settingsShapes(MaluLook.radius))
    }

    private fun Palette.roles(): String {
        val colors = listOf(
            canvas, surface, raised, sunken, ink, inkMuted, inkFaint, accent, onAccent, accentSoft, onAccentSoft, danger, dangerSoft,
            onDangerSoft, warning, toast, onToast, toastAction, codeAttribute, codeString, codeNumber, codeComment,
        )
        return colors.joinToString(" ") { "%08X".format(it.toArgb()) } + " $cardElevation $isDark"
    }

    @Test
    fun everyRoleKeepsItsColor() {
        val ocean = DashboardLook(page = 0xFFEAF2F8.toInt(), surface = 0xFFD5E3EE.toInt(), raised = null, ink = 0xFF10212E.toInt(), inkMuted = null, radius = 12f, dark = false)
        val black = DashboardLook(page = 0xFF000000.toInt(), surface = 0xFF151A1F.toInt(), raised = 0xFF22282E.toInt(), ink = 0xFFE8EEF2.toInt(), inkMuted = 0xFF9AA6B0.toInt(), radius = 30f, dark = true)
        assertEquals(
            "FFF7F5F1 FFEFEAE2 FFFFFFFF FFE3DFD7 FF1F1D1A FF66615A FF817D76 FF1F1D1A FFF7F5F1 FFD8D3CB FF1F1D1A FFB3261E FFF9DEDC " +
                "FF410E0B FF8C5000 FF35332F FFF7F5F1 FFF7F5F1 FF8C5000 FF146C2E FFB3261E FF747775 1.0.dp false",
            Light.roles(),
        )
        assertEquals(
            "FF1A1918 FF252422 FF312E2A FF131211 FFE4DFD8 FF9C968D FF7F7B73 FFE4DFD8 FF1A1918 FF3E3C3A FFE4DFD8 FFF2B8B5 FF5C1D1A " +
                "FFF9DEDC FFFFB870 FF44413C FFE4DFD8 FFE4DFD8 FFFFB870 FF7ED492 FFF2B8B5 FF8E918F 0.0.dp true",
            Dark.roles(),
        )
        assertEquals(
            "FFEAF2F8 FFD5E3EE FFF7FAFC FFCAD8E3 FF10212E FF4A5965 FF677581 FF10212E FFEAF2F8 FFBFCDD9 FF10212E FFB3261E FFF9DEDC " +
                "FF410E0B FF8C5000 FF263643 FFEAF2F8 FFEAF2F8 FF8C5000 FF146C2E FFB3261E FF747775 1.0.dp false",
            settingsPalette(ocean, dark = false).roles(),
        )
        assertEquals(
            "FF000000 FF151A1F FF22282E FF0F1317 FFE8EEF2 FF9AA6B0 FF717A82 FFE8EEF2 FF000000 FF2F353A FFE8EEF2 FFF2B8B5 FF5C1D1A " +
                "FFF9DEDC FFFFB870 FF363C42 FFE8EEF2 FFE8EEF2 FFFFB870 FF7ED492 FFF2B8B5 FF8E918F 0.0.dp true",
            settingsPalette(black, dark = true).roles(),
        )
    }

    @Test
    fun theMaluTonesAreTheOnesItsStylesheetGivesTheApp() {
        val css = MaluStyle.Part.BASICS.content
        val night = css.substring(css.indexOf("@media (prefers-color-scheme: dark)"))
        val day = css.substring(0, css.indexOf("@media"))
        val given = Regex("""--malu-([a-z-]+): var\(--([a-z-]+)\);""").findAll(css).associate { it.groupValues[1] to it.groupValues[2] }
        fun value(block: String, name: String): String = checkNotNull(Regex("""--$name: ([^;]+);""").find(block)) { "no $name" }.groupValues[1]
        fun tone(block: String, name: String): Int {
            val text = value(block, name)
            val (color, share, ground) = MIX.matchEntire(text)?.destructured ?: return text.removePrefix("#").toInt(16)
            val below = tone(block, ground)
            return listOf(16, 8, 0).sumOf { shift ->
                fun channel(of: Int) = of shr shift and 0xFF
                (channel(color.toInt(16)) * share.toInt() + channel(below) * (100 - share.toInt()) + 50) / 100 shl shift
            }
        }
        fun color(block: String, role: String) = 0xFF000000.toInt() or tone(block, given.getValue(role))
        for ((look, block) in listOf(MaluLook to day, MaluNightLook to night)) {
            assertEquals(color(block, "page"), look.page)
            assertEquals(color(block, "surface"), look.surface)
            assertEquals(color(block, "raised"), look.raised)
            assertEquals(color(block, "ink"), look.ink)
            assertEquals(color(block, "ink-muted"), look.inkMuted)
        }
        assertEquals(value(day, given.getValue("radius")).removeSuffix("px").toFloat(), MaluLook.radius)
        assertEquals(MaluLook.radius, MaluNightLook.radius)
    }

    @Test
    fun theAppHasNoColorOfItsOwnAndWithoutALookTheSettingsUseIt() {
        for ((dark, own) in listOf(false to Light, true to Dark)) {
            assertMonochrome(own)
            assertEquals(own, settingsPalette(null, dark))
        }
        assertEquals(MaluShapes, settingsShapes(null))
    }

    @Test
    fun aLookColorsTheSettingsInTheLightOrDarkItWasTakenIn() {
        for ((look, own) in listOf(day to Light, night to Dark)) {
            val palette = settingsPalette(look, look.dark)
            assertEquals(Color(look.page!!), palette.canvas)
            assertEquals(Color(look.surface!!), palette.surface)
            assertEquals(Color(look.raised!!), palette.raised)
            assertEquals(Color(look.ink!!), palette.ink)
            assertEquals(Color(look.inkMuted!!), palette.inkMuted)
            assertMonochrome(palette)
            for (tone in listOf(palette.canvas, palette.surface, palette.raised)) assertApart(palette.sunken, tone)
            assertTrue(palette.inkFaint.lightness() in min(palette.inkMuted.lightness(), palette.canvas.lightness())..max(palette.inkMuted.lightness(), palette.canvas.lightness()))
            assertReadable(palette)
            assertTrue(contrast(palette.onToast, palette.toast) >= 4.5f)
            assertEquals(look.dark, palette.isDark)
            assertEquals(own.cardElevation, palette.cardElevation)
            assertEquals(own.danger, palette.danger)
            assertEquals(own.dangerSoft, palette.dangerSoft)
            assertEquals(own.warning, palette.warning)
            assertOwnCodeColors(own, palette)
        }
    }

    @Test
    fun atNightWhatLiesSunkGoesBelowThePageAndWhatIsChosenLiftsAboveItsTrack() {
        assertTrue(Dark.sunken.lightness() < Dark.canvas.lightness())
        for (look in listOf(night, night.copy(raised = null, inkMuted = null))) {
            val palette = settingsPalette(look, dark = true)
            assertTrue(palette.sunken.lightness() < palette.canvas.lightness())
            assertTrue(palette.sunken.lightness() < palette.surface.lightness())
            assertTrue(palette.surface.lightness() < palette.raised.lightness())
            assertTrue(palette.sunken.lightness() < palette.raised.lightness())
            for (tone in listOf(palette.canvas, palette.surface, palette.raised)) assertApart(palette.sunken, tone)
        }
        val black = settingsPalette(night.copy(page = 0xFF000000.toInt(), surface = 0xFF201F1D.toInt(), raised = 0xFF2E2C29.toInt()), dark = true)
        assertTrue(black.sunken.lightness() > black.canvas.lightness())
        assertTrue(black.sunken.lightness() < black.surface.lightness())
        assertTrue(black.sunken.lightness() < black.raised.lightness())
        for (tone in listOf(black.canvas, black.surface, black.raised)) assertApart(black.sunken, tone)
        for (cards in listOf(0xFF000000, 0xFF010101, 0xFF020202)) {
            val blackCards = settingsPalette(night.copy(page = 0xFF000000.toInt(), surface = cards.toInt(), raised = null), dark = true)
            assertTrue(blackCards.surface.lightness() < blackCards.sunken.lightness())
            assertTrue(blackCards.sunken.lightness() < blackCards.raised.lightness())
            for (tone in listOf(blackCards.canvas, blackCards.surface, blackCards.raised)) assertApart(blackCards.sunken, tone)
        }
        val light = settingsPalette(day, dark = false)
        assertTrue(abs(light.sunken.lightness() - light.ink.lightness()) < abs(light.surface.lightness() - light.ink.lightness()))
        assertTrue(light.sunken.lightness() < light.surface.lightness())
        assertTrue(light.sunken.lightness() < light.raised.lightness())
    }

    @Test
    fun aLookWhoseInkCannotBeReadOnItsPageLeavesTheAppsColors() {
        assertEquals(settingsPalette(null, dark = false), settingsPalette(day.copy(ink = day.page), dark = false))
        assertEquals(settingsPalette(null, dark = true), settingsPalette(night.copy(ink = day.ink), dark = true))
        val page = Color(day.page!!)
        assertTrue(contrast(faint, page) < 3f && contrast(readable, page) > 3f)
        assertEquals(settingsPalette(null, dark = false), settingsPalette(day.copy(ink = faint.toArgb()), dark = false))
        val applied = settingsPalette(day.copy(ink = readable.toArgb()), dark = false)
        assertEquals(readable, applied.ink)
        assertEquals(page, applied.canvas)
    }

    @Test
    fun aQuieterInkThatCannotBeReadWhereItLiesComesFromTheInk() {
        for (look in listOf(night.copy(inkMuted = day.inkMuted), day.copy(inkMuted = day.page))) {
            assertTrue(contrast(Color(look.inkMuted!!), Color(look.page!!)) < 3f)
            val palette = settingsPalette(look, look.dark)
            assertEquals(settingsPalette(look.copy(inkMuted = null), look.dark), palette)
            assertEquals(Color(look.ink!!), palette.ink)
            assertTrue(contrast(palette.inkMuted, palette.canvas) >= 4.5f)
            assertTrue(contrast(palette.inkFaint, palette.canvas) >= 3f)
        }
        for (cards in listOf(0xFF252422.toInt(), 0xFF1F1F1F.toInt())) {
            val look = night.copy(page = 0xFF000000.toInt(), surface = cards, inkMuted = day.inkMuted)
            assertTrue(contrast(Color(look.inkMuted!!), Color(look.page!!)) >= 3f)
            val palette = settingsPalette(look, dark = true)
            assertEquals(settingsPalette(look.copy(inkMuted = null), dark = true), palette)
            assertTrue(contrast(palette.inkMuted, palette.canvas) >= 4.5f)
            for (tone in listOf(palette.surface, palette.raised, palette.sunken)) {
                assertTrue("${palette.inkMuted} on $tone", contrast(palette.inkMuted, tone) >= 3f)
            }
        }
        val track = settingsPalette(day, dark = false).sunken
        assertTrue(contrast(quietBelow, track) < 4.5f && contrast(quietAbove, track) >= 4.5f)
        assertTrue(contrast(quietBelow, Color(day.page!!)) >= 4.5f)
        assertNotEquals(quietBelow, settingsPalette(day.copy(inkMuted = quietBelow.toArgb()), dark = false).inkMuted)
        assertEquals(quietAbove, settingsPalette(day.copy(inkMuted = quietAbove.toArgb()), dark = false).inkMuted)
        val tones = with(settingsPalette(day, dark = false)) { listOf(canvas, surface, raised, sunken) }
        assertTrue(tones.all { contrast(onlyThree, it) >= 3f } && contrast(onlyThree, Color(day.page)) < 4.5f)
        assertEquals(settingsPalette(day.copy(inkMuted = null), dark = false), settingsPalette(day.copy(inkMuted = onlyThree.toArgb()), dark = false))
        assertEquals(Color(day.inkMuted!!), settingsPalette(day, dark = false).inkMuted)
        assertEquals(Color(night.inkMuted!!), settingsPalette(night, dark = true).inkMuted)
    }

    @Test
    fun aLookFromTheOtherLightOrDarkIsNotUsed() {
        assertEquals(settingsPalette(null, dark = true), settingsPalette(day, dark = true))
        assertEquals(settingsPalette(null, dark = false), settingsPalette(night, dark = false))
    }

    @Test
    fun aLookWithoutAPageASurfaceOrAnInkLeavesTheAppsColors() {
        assertEquals(settingsPalette(null, dark = false), settingsPalette(day.copy(surface = null), dark = false))
        assertEquals(settingsPalette(null, dark = false), settingsPalette(day.copy(ink = null), dark = false))
        assertEquals(settingsPalette(null, dark = true), settingsPalette(night.copy(page = null), dark = true))
    }

    @Test
    fun whatALookLeavesOutComesFromIt() {
        val light = settingsPalette(day.copy(raised = null, inkMuted = null), dark = false)
        assertTrue(light.raised.lightness() > light.canvas.lightness())
        assertTrue(light.raised.lightness() > light.surface.lightness())
        assertTrue(light.inkMuted.lightness() > light.ink.lightness())
        assertTrue(contrast(light.inkMuted, light.canvas) >= 4.5f)
        val dark = settingsPalette(night.copy(raised = null, inkMuted = null), dark = true)
        assertTrue(dark.raised.lightness() > dark.surface.lightness())
        assertApart(dark.raised, dark.surface)
        assertTrue(dark.inkMuted.lightness() < dark.ink.lightness())
        assertTrue(contrast(dark.inkMuted, dark.canvas) >= 4.5f)
        for (palette in listOf(light, dark)) {
            for (tone in listOf(palette.canvas, palette.surface, palette.raised)) assertApart(palette.sunken, tone)
            assertReadable(palette)
        }
    }

    @Test
    fun cardsAsThePageStillStandOutByTheirTone() {
        val palette = settingsPalette(night.copy(surface = night.page), dark = true)
        assertApart(palette.surface, palette.canvas)
        assertTrue(palette.surface.lightness() > palette.canvas.lightness())
    }

    @Test
    fun cornersFollowTheCardsRadius() {
        val shapes = settingsShapes(24f)
        assertEquals(RoundedCornerShape(24.dp), shapes.large)
        assertEquals(RoundedCornerShape(20.dp), shapes.medium)
        assertEquals(RoundedCornerShape(14.dp), shapes.small)
        assertEquals(RoundedCornerShape(10.dp), shapes.extraSmall)
        assertEquals(RoundedCornerShape(30.dp), shapes.extraLarge)
        val square = settingsShapes(0f)
        assertEquals(RoundedCornerShape(0.dp), square.large)
        assertEquals(RoundedCornerShape(0.dp), square.small)
        assertEquals(RoundedCornerShape(4.dp), square.extraSmall)
        assertEquals(RoundedCornerShape(6.dp), square.extraLarge)
        assertEquals(RoundedCornerShape(48.dp), settingsShapes(999f).large)
        assertEquals(RoundedCornerShape(48.dp), settingsShapes(33554400f).large)
    }

    private companion object {
        /** A tone that follows from the one below it. */
        val MIX = Regex("""color-mix\(in srgb, #(\w{6}) (\d+)%, var\(--([a-z-]+)\)\)""")
    }
}
