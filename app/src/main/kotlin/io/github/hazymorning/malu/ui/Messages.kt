package io.github.hazymorning.malu.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import io.github.hazymorning.malu.design.Elevation
import io.github.hazymorning.malu.design.Sizes
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.theme.MaluTheme

@Composable
fun StateMessage(
    title: String,
    modifier: Modifier = Modifier,
    message: String? = null,
    icon: ImageVector? = null,
    loading: Boolean = false,
    actions: (@Composable () -> Unit)? = null,
) {
    val palette = MaluTheme.palette
    BoxWithConstraints(modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .padding(Spacing.screen),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Column(
                Modifier.widthIn(max = Sizes.message),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.section),
            ) {
                if (loading) LargeSpinner() else if (icon != null) StateMark(icon)
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.heading)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { heading() },
                    )
                    if (message != null) Text(message, style = MaterialTheme.typography.bodyLarge, color = palette.inkMuted, textAlign = TextAlign.Center)
                }
            }
            if (actions != null) {
                Spacer(Modifier.size(Spacing.action))
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.sibling)) { actions() }
            }
        }
    }
}

@Composable
fun StateMessage(
    title: String,
    action: Pair<String, () -> Unit>?,
    modifier: Modifier = Modifier,
    message: String? = null,
    icon: ImageVector? = null,
    secondary: Pair<String, () -> Unit>? = null,
) = StateMessage(title, modifier, message, icon, actions = if (action == null && secondary == null) null else ({
    if (action != null) PrimaryButton(action.first, action.second)
    if (secondary != null) QuietButton(secondary.first, secondary.second)
}))

@Composable
private fun StateMark(icon: ImageVector) {
    val palette = MaluTheme.palette
    Surface(shape = CircleShape, color = palette.accentSoft, modifier = Modifier.size(Sizes.stateMark)) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = palette.onAccentSoft, modifier = Modifier.size(Sizes.stateGlyph))
        }
    }
}

@Composable
fun FloatingNote(
    text: String,
    glyph: ImageVector,
    modifier: Modifier = Modifier,
    contentColor: Color = MaluTheme.palette.inkMuted,
    onClick: (() -> Unit)? = null,
) {
    val palette = MaluTheme.palette
    Surface(
        shape = CircleShape,
        color = palette.raised,
        contentColor = contentColor,
        shadowElevation = palette.lifted(Elevation.float),
        modifier = modifier.heightIn(min = Sizes.touch),
    ) {
        GlyphText(
            glyph,
            text,
            Modifier
                .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
                .padding(horizontal = Spacing.inset, vertical = Spacing.reach),
        )
    }
}

@Composable
fun GlyphText(glyph: ImageVector, text: String, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(Spacing.inline, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        Icon(glyph, contentDescription = null, modifier = Modifier.size(Sizes.glyphSmall))
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}
