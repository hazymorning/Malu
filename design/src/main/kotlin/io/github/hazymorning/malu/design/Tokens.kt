package io.github.hazymorning.malu.design

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp

/**
 * Every gap in the app, by what it does. A screen names a role and never a number, so that the same thing keeps the
 * same room everywhere; `./gradlew designCheck` rejects a number outside this module.
 */
object Spacing {
    /** Around a message that has the whole screen to itself. */
    val screen = 24.dp

    /** Side margin of bands, toasts, and the wide button of a bar. */
    val edge = 16.dp

    /** Inside every surface at the sides; also inside fields and wide buttons. */
    val inset = 24.dp

    /** Inside rows, fields and wide buttons, above and below. */
    val row = 16.dp

    /** Between the bands of one group. */
    val between = 2.dp

    /** Between sections, with or without a title; also from a page's header to its first group. */
    val section = 32.dp

    /** Above a list whose every band brings the gap of a group, as one to reorder does: the rest of a section's gap. */
    val listTop = section - between

    /** Under a title or a label, held by the column; also above a group's note. */
    val heading = 16.dp

    /** From a glyph to its words. */
    val glyph = 20.dp

    /** From the words to a trailing element without touch room of its own, such as a switch or a tick. */
    val trail = 12.dp

    /** Between a title and its second line; above and below a tag's word. */
    val line = 4.dp

    /** The touch room a 48 dp control adds around its 24 dp glyph; also above and below a text button's word. */
    val reach = 12.dp

    /** At the side of a band where a control with touch room sits, so that what it shows lines up with the words. */
    val controlInset = inset - reach

    /** From a leading control to the words, so that they start where they start after a glyph. */
    val afterControl = glyph - reach

    /** At the sides inside a text button or a menu item. */
    val textButton = 20.dp

    /** From a glyph or a spinner to its word inside a button. */
    val inline = 12.dp

    /** Between buttons side by side. */
    val buttons = 8.dp

    /** From what a section says to its main button. */
    val action = 24.dp

    /** Between separate surfaces in one section, also those of a grid. */
    val sibling = 16.dp

    /** From a glyph to the word below it. */
    val underGlyph = 8.dp

    /** Beside the word of a tile or a tool, at the least. */
    val tile = 12.dp

    /** The same on both of its sides together. */
    val tileSides = tile * 2

    /** Between paragraphs of running text. */
    val paragraph = 12.dp

    /** Above and below a bar, such as the top bar or the editor's row of suggestions. */
    val aroundBar = 8.dp

    /** Before and after the sign-off, and at the end of every page of groups. */
    val foot = 48.dp

    /** Above the first thing on a page without a top bar. */
    val top = 48.dp

    /** Inside a tag, at the sides. */
    val tag = 12.dp

    /** Between the screen's edge and what floats above the page, such as the settings button or a note. */
    val float = 12.dp

    /** From the status bar to what floats over a page without covering its bar. */
    val belowBar = aroundBar + Sizes.bar + aroundBar

    /** The room the dashboard keeps for the tools of edit mode until their height is known. */
    val toolRoom = row + Sizes.toolMark + underGlyph + row + row + float

    /** The room the dashboard keeps at its bottom for the floating settings button and the space around it. */
    val settingsRoom = float + Sizes.touch + float

    /** Before the line numbers of the code editor. */
    val gutter = 8.dp

    /** From the line numbers to the code. */
    val gutterGap = 12.dp

    /** Above the first line of code. */
    val codeTop = 12.dp

    /** Below the last line of code, so that it can be scrolled clear of what covers the end of the editor. */
    val codeBottom = 48.dp

    /** After the end of the longest line of code. */
    val codeEnd = 16.dp
}

/** The sizes things have, by what they are. */
object Sizes {
    /** The top bar; also a toast's least height. */
    val bar = 56.dp

    /** The least a finger needs. */
    val touch = 48.dp

    /** A glyph; also the box a spinner or a tick stands in for one. */
    val glyph = 24.dp

    /** A glyph inside a button or a notice. */
    val glyphSmall = 20.dp

    /** The least height of a row in a band. */
    val row = 80.dp

    /** The least height of an option in a sheet. */
    val option = 64.dp

    /** The least height of a wide button. */
    val button = 52.dp

    /** The height of a menu's item. */
    val menuItem = 52.dp

    /** The mark that a tool's glyph lies on, and how wide it is. */
    val toolMark = 40.dp
    val toolMarkWidth = 72.dp

    /** A spinner in place of a glyph, and its stroke. */
    val spinner = 20.dp
    val stroke = 2.dp

    /** The spinner of a whole screen, and its stroke. */
    val spinnerLarge = 36.dp
    val strokeLarge = 3.dp

    /** The glyph a whole screen's message shows, and the round mark it sits in. */
    val stateGlyph = 28.dp
    val stateMark = 60.dp

    /** The least a sentence keeps beside a button, growing with its letters; with less, the button goes below it. */
    val words = 120.sp

    /** The widest a whole screen's message gets. */
    val message = 420.dp

    /** The widest a toast gets, and the widest that the tools over the dashboard get. */
    val toast = 560.dp
    val tools = 420.dp

    /** Screens of words and switches keep to this width, a bottom sheet's, in the middle of a wider window. */
    val reading = 640.dp

    /** The list beside a page, on a wide screen. */
    val listPane = 360.dp

    /** The window width from which the settings show their list beside the page. */
    val twoPanes = 840.dp

    /** The window width from which the editor shows the code and its preview side by side. */
    val sideBySide = 720.dp

    /** The height of the Malu mark above the welcome. */
    val mark = 48.dp

    /** The height of the Malu mark that ends the settings: wide enough for its door knob, which the logo asks 48 dp for. */
    val signOff = 32.dp
}

object Radius {
    /** The outer corners of a group of bands, at most: a band row must not turn into a pill. */
    val groupMax = 24.dp

    /** Where two bands of a group meet. */
    val between = 4.dp

    /** The cards of the Malu style, from which the app's other corners follow as they do from a look's. */
    val card = 24.dp

    private val mostFromLook = 48.dp

    /** The corners of the cards a look declares, in CSS pixels; pill cards declare far more than a screen can round. */
    fun fromLook(pixels: Float): Dp = pixels.coerceIn(0f, mostFromLook.value).dp
}

/** The corners of a theme, in steps from those of its [card]s. */
class Corners(card: Dp) {
    val extraSmall = max(card - 14.dp, 4.dp)
    val small = max(card - 10.dp, 0.dp)
    val medium = max(card - 4.dp, 0.dp)
    val large = card
    val extraLarge = card + 6.dp
}

/** The code editor's column of line numbers, for numbers [numbers] wide. */
class Gutter(numbers: Dp) {
    val numbersEnd = Spacing.gutter + numbers
    val codeStart = numbersEnd + Spacing.gutterGap
}

object Elevation {
    val none = 0.dp

    /** A card in the light design. */
    val card = 1.dp

    /** A bar resting on the dashboard, such as the one of edit mode, in the light design. */
    val bar = 2.dp

    /** The buttons that float above the dashboard. */
    val float = 3.dp

    /** A toast, in the light design. */
    val toast = 6.dp

    /** A row while it is dragged. */
    val lift = 12.dp
}

/** Type sizes and line heights, by the role the text has. */
object TypeTokens {
    val displaySize = 32.sp
    val displayLine = 40.sp
    val headlineSize = 28.sp
    val headlineLine = 36.sp
    val headlineSmallSize = 22.sp
    val headlineSmallLine = 30.sp
    val titleLargeSize = 20.sp
    val titleLargeLine = 28.sp
    val titleSize = 17.sp
    val titleLine = 24.sp
    val bodyLargeSize = 16.sp
    val bodyLargeLine = 24.sp
    val bodySize = 15.sp
    val bodyLine = 22.sp
    val labelSize = 15.sp
    val labelLine = 20.sp
    val labelSmallSize = 13.sp
    val labelSmallLine = 18.sp
    val codeSize = 14.sp
    val codeLine = 22.sp

    val tracking = 0.sp
    val bodyTracking = 0.1.sp
    val labelTracking = 0.2.sp
}
