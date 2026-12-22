package io.github.hazymorning.malu.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import io.github.hazymorning.malu.design.Radius
import io.github.hazymorning.malu.design.Sizes
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.theme.Icons
import io.github.hazymorning.malu.ui.theme.LocalGroupCorner
import io.github.hazymorning.malu.ui.theme.MaluTheme

private val LocalBandShape = staticCompositionLocalOf<Shape?> { null }

@Composable
fun groupShape(index: Int, count: Int): Shape {
    val outer = LocalGroupCorner.current
    val top = if (index == 0) outer else Radius.between
    val bottom = if (index == count - 1) outer else Radius.between
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

@Composable
fun GroupLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaluTheme.palette.inkMuted,
        modifier = modifier.padding(horizontal = Spacing.inset).semantics { heading() },
    )
}

@Composable
fun GroupNote(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaluTheme.palette.inkMuted,
        modifier = modifier.padding(horizontal = Spacing.inset),
    )
}

@Composable
fun Group(label: String?, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.heading)) {
        if (label != null) GroupLabel(label)
        content()
    }
}

class GroupScope internal constructor() {
    internal val bands = mutableListOf<Pair<Any?, @Composable () -> Unit>>()

    /** A band that can move or go among the others keeps its state by its [key]. */
    fun band(key: Any? = null, content: @Composable () -> Unit) {
        bands += key to content
    }
}

@Composable
fun SettingsGroup(modifier: Modifier = Modifier, label: String? = null, note: String? = null, content: GroupScope.() -> Unit) {
    val bands = GroupScope().apply(content).bands
    Group(label, modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.between)) {
            bands.forEachIndexed { index, (key, band) ->
                key(key ?: index) {
                    CompositionLocalProvider(LocalBandShape provides groupShape(index, bands.size)) { band() }
                }
            }
        }
        if (note != null) GroupNote(note)
    }
}

/** The gap above a group of bands in a list, of which each band brings [Spacing.between] itself. */
fun LazyListScope.groupGap() = item(key = "gap") { Spacer(Modifier.height(Spacing.listTop)) }

@Composable
fun LazyBand(index: Int, count: Int, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth()) {
        Spacer(Modifier.height(Spacing.between))
        CompositionLocalProvider(LocalBandShape provides groupShape(index, count)) { content() }
    }
}

@Composable
fun bandShape(): Shape = LocalBandShape.current ?: RoundedCornerShape(LocalGroupCorner.current)

@Composable
fun BandRow(
    title: String,
    modifier: Modifier = Modifier,
    state: String? = null,
    stateColor: Color = Color.Unspecified,
    stateLines: Int = Int.MAX_VALUE,
    titleLines: Int = Int.MAX_VALUE,
    glyph: ImageVector? = null,
    busy: Boolean = false,
    titleFont: FontFamily? = null,
    tag: String? = null,
    selected: Boolean = false,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    actions: List<CustomAccessibilityAction> = emptyList(),
    leadingControl: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    trailingControl: (@Composable () -> Unit)? = null,
) {
    val palette = MaluTheme.palette
    val shape = bandShape()
    val pressable = if (onClick != null) {
        Modifier.clip(shape).clickable(enabled = enabled && !busy, onClickLabel = onClickLabel, role = Role.Button, onClick = onClick)
    } else {
        Modifier.semantics(mergeDescendants = true) {}
    }.then(if (actions.isEmpty()) Modifier else Modifier.semantics { customActions = actions })
        .then(if (selected) Modifier.semantics { this.selected = true } else Modifier)
    val quiet = if (selected) palette.onAccentSoft else Color.Unspecified
    Surface(shape = shape, color = if (selected) palette.accentSoft else palette.surface, modifier = modifier.fillMaxWidth()) {
        RowContent(
            title = title,
            state = state,
            stateColor = stateColor.takeOrElse { quiet },
            stateLines = stateLines,
            titleLines = titleLines,
            glyph = glyph,
            glyphColor = quiet,
            busy = busy,
            titleFont = titleFont,
            tag = tag,
            enabled = enabled,
            leadingControl = leadingControl,
            trailing = trailing,
            trailingControl = trailingControl,
            modifier = pressable,
        )
    }
}

/** A switch on a row of its own, as in a sheet. */
@Composable
fun ToggleRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, state: String? = null) {
    RowContent(
        title = title,
        state = state,
        trailing = { SettingSwitch(checked, null) },
        modifier = modifier
            .clip(RoundedCornerShape(Radius.between))
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
    )
}

/** Something to do, on a row of its own in a sheet. */
@Composable
fun ActionRow(title: String, glyph: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    RowContent(
        title = title,
        glyph = glyph,
        enabled = enabled,
        minHeight = Sizes.option,
        modifier = modifier
            .clip(RoundedCornerShape(Radius.between))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
    )
}

@Composable
fun OptionRow(
    title: String,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
    state: String? = null,
    titleFont: FontFamily? = null,
    inBand: Boolean = true,
) {
    val shape = if (inBand) bandShape() else RoundedCornerShape(Radius.between)
    Surface(shape = shape, color = if (inBand) MaluTheme.palette.surface else Color.Transparent, modifier = modifier.fillMaxWidth()) {
        RowContent(
            title = title,
            state = state,
            titleFont = titleFont,
            minHeight = if (inBand) Sizes.row else Sizes.option,
            trailing = { Tick(selected) },
            modifier = Modifier.clip(shape).selectable(selected = selected, role = Role.RadioButton, onClick = onSelect),
        )
    }
}

@Composable
private fun RowContent(
    title: String,
    modifier: Modifier = Modifier,
    state: String? = null,
    stateColor: Color = Color.Unspecified,
    stateLines: Int = Int.MAX_VALUE,
    titleLines: Int = Int.MAX_VALUE,
    glyph: ImageVector? = null,
    glyphColor: Color = Color.Unspecified,
    busy: Boolean = false,
    titleFont: FontFamily? = null,
    tag: String? = null,
    enabled: Boolean = true,
    minHeight: Dp = Sizes.row,
    leadingControl: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    trailingControl: (@Composable () -> Unit)? = null,
) {
    val palette = MaluTheme.palette
    Layout(
        content = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                when {
                    leadingControl != null -> {
                        leadingControl()
                        Spacer(Modifier.width(Spacing.afterControl))
                    }
                    busy -> {
                        Box(Modifier.size(Sizes.glyph), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = palette.accent, strokeWidth = Sizes.stroke, modifier = Modifier.size(Sizes.spinner))
                        }
                        Spacer(Modifier.width(Spacing.glyph))
                    }
                    glyph != null -> {
                        Icon(glyph, contentDescription = null, tint = glyphColor.takeOrElse { palette.inkMuted }, modifier = Modifier.size(Sizes.glyph))
                        Spacer(Modifier.width(Spacing.glyph))
                    }
                }
            }
            Words(title, state, stateColor, stateLines, titleLines, titleFont, tag)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (trailing != null) {
                    Spacer(Modifier.width(Spacing.trail))
                    trailing()
                }
            }
            Box { trailingControl?.invoke() }
        },
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else DISABLED)
            .heightIn(min = minHeight)
            .padding(
                start = if (leadingControl != null) Spacing.controlInset else Spacing.inset,
                end = if (trailingControl != null) Spacing.controlInset else Spacing.inset,
            )
            .padding(vertical = Spacing.row),
    ) { (leadPart, wordsPart, trailPart, controlPart), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val lead = leadPart.measure(loose)
        val trail = trailPart.measure(loose)
        val control = controlPart.measure(loose)
        val width = constraints.maxWidth
        val room = width - lead.width - trail.width - control.width
        val below = control.width > 0 && room < control.width
        val reach = Spacing.reach.roundToPx()
        val wordsWidth = (if (below) width - lead.width - trail.width - reach else room).coerceAtLeast(0)
        val words = wordsPart.measure(loose.copy(minWidth = wordsWidth, maxWidth = wordsWidth))
        val line = maxOf(lead.height, words.height, trail.height, if (below) 0 else control.height)
        val height = maxOf(constraints.minHeight, if (below) line + control.height else line)
        val middle = if (below) line else height
        layout(width, height) {
            lead.placeRelative(0, (middle - lead.height) / 2)
            words.placeRelative(lead.width, (middle - words.height) / 2)
            trail.placeRelative(lead.width + wordsWidth, (middle - trail.height) / 2)
            if (below) {
                control.placeRelative(width - control.width, line)
            } else {
                control.placeRelative(width - control.width, (height - control.height) / 2)
            }
        }
    }
}

@Composable
private fun Words(
    title: String,
    state: String?,
    stateColor: Color,
    stateLines: Int,
    titleLines: Int,
    titleFont: FontFamily?,
    tag: String?,
) {
    val palette = MaluTheme.palette
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.line)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Spacing.inline),
            verticalArrangement = Arrangement.spacedBy(Spacing.line),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontFamily = titleFont,
                maxLines = titleLines,
                overflow = TextOverflow.Ellipsis,
            )
            if (tag != null) Tag(tag)
        }
        if (state != null) {
            Text(
                state,
                style = MaterialTheme.typography.bodyMedium,
                color = stateColor.takeOrElse { palette.inkMuted },
                maxLines = stateLines,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun SettingSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?) {
    Switch(checked = checked, onCheckedChange = onCheckedChange, colors = switchColors())
}

@Composable
fun Tick(shown: Boolean) {
    Box(Modifier.size(Sizes.glyph), contentAlignment = Alignment.Center) {
        if (shown) Icon(Icons.Check, contentDescription = null, tint = MaluTheme.palette.accent, modifier = Modifier.size(Sizes.glyph))
    }
}

@Composable
fun RowIconButton(glyph: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(Sizes.touch)) {
        Icon(glyph, contentDescription = label, tint = MaluTheme.palette.inkMuted, modifier = Modifier.size(Sizes.glyph))
    }
}

@Composable
fun Tag(text: String, modifier: Modifier = Modifier) {
    val palette = MaluTheme.palette
    Surface(shape = CircleShape, color = palette.accentSoft, contentColor = palette.onAccentSoft, modifier = modifier) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = Spacing.tag, vertical = Spacing.line),
        )
    }
}

private const val DISABLED = 0.38f
