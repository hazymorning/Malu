package io.github.hazymorning.malu.ui.dashboard

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import io.github.hazymorning.malu.design.Elevation
import io.github.hazymorning.malu.design.Sizes
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.theme.MaluTheme
import io.github.hazymorning.malu.ui.widthOf

/** Something to do with the dashboard in sight. The [main] one is what the others lead up to. */
internal class Tool(val name: String, val tag: String, val glyph: ImageVector, val main: Boolean = false, val onClick: () -> Unit)

/**
 * All there is to do while the dashboard is edited or shows a preview, in one place within a thumb's reach. It floats over the
 * lower end of the page, which keeps clear of its height. [cover] may lie over the tools. With a [ground], nothing of the page
 * shows below it.
 */
@Composable
internal fun ToolBar(
    tools: List<Tool>,
    onHeight: (Dp) -> Unit,
    note: String? = null,
    ground: Color = Color.Transparent,
    cover: @Composable BoxScope.() -> Unit = {},
) {
    val palette = MaluTheme.palette
    val density = LocalDensity.current
    Box(
        Modifier
            .fillMaxWidth()
            .drawBehind { drawRect(ground, topLeft = Offset(0f, size.height / 2)) }
            .navigationBarsPadding()
            .onSizeChanged { onHeight(with(density) { it.height.toDp() }) }
            .padding(start = Spacing.edge, end = Spacing.edge, bottom = Spacing.float),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = palette.raised,
            contentColor = palette.ink,
            shadowElevation = palette.lifted(Elevation.bar),
            modifier = Modifier.widthIn(max = Sizes.tools).fillMaxWidth(),
        ) {
            Box {
                Tools(tools, note)
                cover()
            }
        }
    }
}

@Composable
private fun Tools(tools: List<Tool>, note: String?) {
    Column(Modifier.padding(vertical = Spacing.row), verticalArrangement = Arrangement.spacedBy(Spacing.heading)) {
        if (note != null) {
            Text(
                note,
                style = MaterialTheme.typography.bodyMedium.copy(lineBreak = LineBreak.Heading),
                color = MaluTheme.palette.inkMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.inset).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        BoxWithConstraints(Modifier.padding(horizontal = Spacing.tile)) {
            if (widthOf(tools.map { it.name }, MaterialTheme.typography.labelMedium, Spacing.tileSides) <= maxWidth / tools.size) {
                Row { tools.forEach { tool -> ToolFace(tool, Modifier.weight(1f)) } }
            } else {
                Column { tools.forEach { tool -> WideTool(tool) } }
            }
        }
    }
}

@Composable
private fun ToolFace(tool: Tool, modifier: Modifier) = Column(
    modifier.pressable(tool).padding(vertical = Spacing.line),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(Spacing.underGlyph),
) {
    ToolMark(tool)
    Text(tool.name, style = MaterialTheme.typography.labelMedium, maxLines = 1)
}

@Composable
private fun WideTool(tool: Tool) = Row(
    Modifier.fillMaxWidth().pressable(tool).padding(horizontal = Spacing.row, vertical = Spacing.aroundBar),
    horizontalArrangement = Arrangement.spacedBy(Spacing.sibling),
    verticalAlignment = Alignment.CenterVertically,
) {
    ToolMark(tool)
    Text(tool.name, style = MaterialTheme.typography.labelMedium)
}

@Composable
private fun Modifier.pressable(tool: Tool) =
    clip(MaterialTheme.shapes.medium).clickable(role = Role.Button, onClick = tool.onClick).testTag(tool.tag)

@Composable
private fun ToolMark(tool: Tool) {
    val palette = MaluTheme.palette
    Surface(
        shape = CircleShape,
        color = if (tool.main) palette.accent else palette.surface,
        contentColor = if (tool.main) palette.onAccent else palette.ink,
        modifier = Modifier.size(Sizes.toolMarkWidth, Sizes.toolMark),
    ) {
        Box(contentAlignment = Alignment.Center) { Icon(tool.glyph, contentDescription = null, modifier = Modifier.size(Sizes.glyph)) }
    }
}
