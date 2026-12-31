package io.github.hazymorning.malu.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.layout.MeasurePolicy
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
private fun groupShape(index: Int, count: Int): Shape {
    val outer = LocalGroupCorner.current
    val top = if (index == 0) outer else Radius.between
    val bottom = if (index == count - 1) outer else Radius.between
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

@Composable
fun Note(text: String, color: Color = MaluTheme.palette.inkMuted, maxLines: Int = Int.MAX_VALUE) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = color,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(horizontal = Spacing.inset),
    )
}

class GroupScope internal constructor() {
    internal val bands = mutableListOf<Pair<Any?, @Composable () -> Unit>>()

    fun band(key: Any? = null, content: @Composable () -> Unit) {
        bands += key to content
    }
}

@Composable
fun SettingsGroup(modifier: Modifier = Modifier, label: String? = null, note: String? = null, content: GroupScope.() -> Unit) {
    val bands = GroupScope().apply(content).bands
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.heading)) {
        if (label != null) {
            Text(
                label,
                style = MaterialTheme.typography.titleSmall,
                color = MaluTheme.palette.inkMuted,
                modifier = Modifier.padding(horizontal = Spacing.inset).semantics { heading() },
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.between)) {
            bands.forEachIndexed { index, (key, band) ->
                key(key ?: index) {
                    CompositionLocalProvider(LocalBandShape provides groupShape(index, bands.size)) { band() }
                }
            }
        }
        if (note != null) Note(note)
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
    titleFont: FontFamily? = null,
    tag: String? = null,
    glyph: ImageVector? = null,
    busy: Boolean = false,
    selected: Boolean = false,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    actions: List<CustomAccessibilityAction> = emptyList(),
    leadingControl: (@Composable () -> Unit)? = null,
    trailing: ImageVector? = null,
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
    val quiet = if (selected) palette.onAccentSoft else palette.inkMuted
    Surface(shape = shape, color = if (selected) palette.accentSoft else palette.surface, modifier = modifier.fillMaxWidth()) {
        RowContent(
            modifier = pressable,
            enabled = enabled,
            leading = if (busy || glyph != null) ({ RowGlyph(glyph, busy, quiet) }) else null,
            leadingControl = leadingControl,
            trailing = trailing?.let { { RowGlyph(it) } },
            trailingControl = trailingControl,
        ) {
            RowTexts(title, state, stateColor.takeOrElse { quiet }, stateLines, titleLines, titleFont, tag)
        }
    }
}

@Composable
fun ToggleRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, state: String) {
    val palette = MaluTheme.palette
    val colors = SwitchDefaults.colors(
        checkedThumbColor = palette.onAccent,
        checkedTrackColor = palette.accent,
        checkedBorderColor = Color.Transparent,
        uncheckedThumbColor = palette.inkFaint,
        uncheckedTrackColor = palette.sunken,
        uncheckedBorderColor = palette.inkFaint,
    )
    RowContent(
        modifier = Modifier
            .clip(RoundedCornerShape(Radius.between))
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
        trailing = { Switch(checked, onCheckedChange = null, colors = colors) },
    ) {
        RowTexts(title, state)
    }
}

@Composable
fun ActionRow(title: String, glyph: ImageVector, onClick: () -> Unit, enabled: Boolean) {
    RowContent(
        modifier = Modifier
            .clip(RoundedCornerShape(Radius.between))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        enabled = enabled,
        minHeight = Sizes.option,
        leading = { RowGlyph(glyph) },
    ) {
        RowTexts(title)
    }
}

@Composable
fun OptionRow(title: String, selected: Boolean, onSelect: () -> Unit, state: String? = null, titleFont: FontFamily? = null) {
    val shape = bandShape()
    Surface(shape = shape, color = MaluTheme.palette.surface, modifier = Modifier.fillMaxWidth()) {
        RowContent(modifier = Modifier.choosable(shape, selected, onSelect), trailing = { Tick(selected) }) {
            RowTexts(title, state, titleFont = titleFont)
        }
    }
}

@Composable
fun ChoiceRow(title: String, selected: Boolean, onSelect: () -> Unit, leading: (@Composable () -> Unit)? = null) {
    RowContent(
        modifier = Modifier.choosable(RoundedCornerShape(Radius.between), selected, onSelect),
        minHeight = Sizes.option,
        leading = leading,
        trailing = { Tick(selected) },
    ) {
        RowTexts(title)
    }
}

private fun Modifier.choosable(shape: Shape, selected: Boolean, onSelect: () -> Unit) =
    clip(shape).selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)

@Composable
private fun RowContent(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    minHeight: Dp = Sizes.row,
    leading: (@Composable () -> Unit)? = null,
    leadingControl: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    trailingControl: (@Composable () -> Unit)? = null,
    texts: @Composable () -> Unit,
) {
    Layout(
        content = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                (leadingControl ?: leading)?.let { lead ->
                    lead()
                    Spacer(Modifier.width(if (leadingControl != null) Spacing.afterControl else Spacing.glyph))
                }
            }
            texts()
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
        measurePolicy = RowLayout,
    )
}

/** Puts a row's parts side by side, and its control below the texts where these would get less room than that. */
private val RowLayout = MeasurePolicy { (leadPart, textsPart, trailPart, controlPart), constraints ->
    val loose = constraints.copy(minWidth = 0, minHeight = 0)
    val lead = leadPart.measure(loose)
    val trail = trailPart.measure(loose)
    val control = controlPart.measure(loose)
    val width = constraints.maxWidth
    val room = width - lead.width - trail.width - control.width
    val below = control.width > 0 && room < control.width
    val reach = Spacing.reach.roundToPx()
    val textsWidth = (if (below) width - lead.width - trail.width - reach else room).coerceAtLeast(0)
    val texts = textsPart.measure(loose.copy(minWidth = textsWidth, maxWidth = textsWidth))
    val line = maxOf(lead.height, texts.height, trail.height, if (below) 0 else control.height)
    val height = maxOf(constraints.minHeight, if (below) line + control.height else line)
    val middle = if (below) line else height
    layout(width, height) {
        lead.placeRelative(0, (middle - lead.height) / 2)
        texts.placeRelative(lead.width, (middle - texts.height) / 2)
        trail.placeRelative(lead.width + textsWidth, (middle - trail.height) / 2)
        control.placeRelative(width - control.width, if (below) line else (height - control.height) / 2)
    }
}

@Composable
private fun RowTexts(
    title: String,
    state: String? = null,
    stateColor: Color = MaluTheme.palette.inkMuted,
    stateLines: Int = Int.MAX_VALUE,
    titleLines: Int = Int.MAX_VALUE,
    titleFont: FontFamily? = null,
    tag: String? = null,
) {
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
                color = stateColor,
                maxLines = stateLines,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun RowGlyph(glyph: ImageVector?, busy: Boolean = false, tint: Color = MaluTheme.palette.inkMuted) {
    Box(Modifier.size(Sizes.glyph), contentAlignment = Alignment.Center) {
        if (busy) Spinner() else if (glyph != null) Icon(glyph, contentDescription = null, tint = tint, modifier = Modifier.size(Sizes.glyph))
    }
}

@Composable
private fun Tick(shown: Boolean) = RowGlyph(Icons.Check.takeIf { shown }, tint = MaluTheme.palette.accent)

@Composable
private fun Tag(text: String) {
    val palette = MaluTheme.palette
    Surface(shape = CircleShape, color = palette.accentSoft, contentColor = palette.onAccentSoft) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = Spacing.tag, vertical = Spacing.line),
        )
    }
}

@Composable
fun NoticeBand(title: String, message: String, actions: List<Pair<String, () -> Unit>>) {
    val palette = MaluTheme.palette
    Surface(shape = bandShape(), color = palette.accentSoft, contentColor = palette.onAccentSoft, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Spacing.inset), verticalArrangement = Arrangement.spacedBy(Spacing.heading)) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.line)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(message, style = MaterialTheme.typography.bodyMedium)
            }
            FlowRow(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(Spacing.buttons, Alignment.End)) {
                actions.forEach { (label, action) -> QuietButton(label, action) }
            }
        }
    }
}

private const val DISABLED = 0.38f
