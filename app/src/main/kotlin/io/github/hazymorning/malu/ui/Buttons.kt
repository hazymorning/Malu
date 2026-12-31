package io.github.hazymorning.malu.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import io.github.hazymorning.malu.design.Elevation
import io.github.hazymorning.malu.design.Sizes
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.theme.MaluTheme

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    busy: Boolean = false,
) {
    Button(
        onClick = { if (!busy) onClick() },
        modifier = modifier.heightIn(min = Sizes.button),
        enabled = enabled,
        shape = CircleShape,
        contentPadding = PaddingValues(horizontal = Spacing.inset, vertical = Spacing.row),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = Elevation.none, pressedElevation = Elevation.none),
    ) {
        if (busy) {
            Spinner(MaluTheme.palette.onAccent)
        } else if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(Sizes.glyphSmall))
        }
        if (busy || icon != null) Spacer(Modifier.size(Spacing.inline))
        Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

@Composable
fun QuietButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busy: Boolean = false,
    color: Color = Color.Unspecified,
) {
    TextButton(
        onClick = { if (!busy) onClick() },
        modifier = modifier.heightIn(min = Sizes.touch),
        enabled = enabled,
        shape = CircleShape,
        colors = ButtonDefaults.textButtonColors(contentColor = color),
        contentPadding = PaddingValues(horizontal = Spacing.textButton, vertical = Spacing.reach),
    ) {
        if (busy) {
            Spinner()
            Spacer(Modifier.size(Spacing.inline))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

@Composable
fun SaveBar(label: String, onSave: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(horizontal = Spacing.edge, vertical = Spacing.row)) {
        PrimaryButton(text = label, onClick = onSave, modifier = Modifier.fillMaxWidth().testTag("save"))
    }
}

@Composable
fun GlyphButton(
    glyph: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = MaluTheme.palette.inkMuted,
    enabled: Boolean = true,
) {
    IconButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        colors = IconButtonDefaults.iconButtonColors(contentColor = color),
    ) {
        Icon(glyph, contentDescription = label, modifier = Modifier.size(Sizes.glyph))
    }
}

/** The glyph of what a screen is for, on the accent as long as there is something to do. */
@Composable
fun MainGlyphButton(
    glyph: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = Sizes.touch,
) {
    val palette = MaluTheme.palette
    FilledIconButton(
        onClick = onClick,
        modifier = modifier.size(size),
        enabled = enabled,
        shape = CircleShape,
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = palette.accent,
            contentColor = palette.onAccent,
            disabledContainerColor = Color.Transparent,
            disabledContentColor = palette.inkFaint,
        ),
    ) {
        Icon(glyph, contentDescription = label, modifier = Modifier.size(Sizes.glyph))
    }
}

@Composable
fun Pill(
    onClick: () -> Unit,
    color: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    elevation: Dp = Elevation.none,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        shape = CircleShape,
        color = color,
        contentColor = contentColor,
        shadowElevation = elevation,
        modifier = modifier.heightIn(min = Sizes.touch).widthIn(min = Sizes.touch).semantics { role = Role.Button },
        content = content,
    )
}

@Composable
fun Spinner(color: Color = MaluTheme.palette.accent) {
    CircularProgressIndicator(color = color, strokeWidth = Sizes.stroke, modifier = Modifier.size(Sizes.spinner))
}

@Composable
fun LargeSpinner() {
    CircularProgressIndicator(color = MaluTheme.palette.accent, strokeWidth = Sizes.strokeLarge, modifier = Modifier.size(Sizes.spinnerLarge))
}
