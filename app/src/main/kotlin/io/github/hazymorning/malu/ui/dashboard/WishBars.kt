package io.github.hazymorning.malu.ui.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.design.Sizes
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.AiChoice
import io.github.hazymorning.malu.ui.PrimaryButton
import io.github.hazymorning.malu.ui.QuietButton
import io.github.hazymorning.malu.ui.theme.MaluTheme

/** While the user is at their AI: what to do there, and the way back to it, which only a known app has. */
@Composable
internal fun WaitingBar(ai: AiChoice, onHeight: (Dp) -> Unit, onCancel: () -> Unit, onPaste: () -> Unit, onChat: () -> Unit) =
    WishBar(onHeight, { Line(if (ai.app == null) stringResource(R.string.wish_waiting_other) else ai.text(R.string.wish_waiting)) }) {
        QuietButton(stringResource(R.string.action_cancel), onCancel, Modifier.testTag("wish-cancel"))
        if (ai.app == null) {
            PrimaryButton(stringResource(R.string.wish_paste), onPaste, Modifier.testTag("wish-paste"))
        } else {
            PrimaryButton(stringResource(R.string.wish_chat), onChat, Modifier.testTag("wish-chat"))
        }
    }

/** The answer lies on the dashboard: the user takes it, or goes on in the chat, or gives it up. */
@Composable
internal fun PreviewBar(
    ai: AiChoice,
    onHeight: (Dp) -> Unit,
    replacesAll: Boolean,
    troubled: Boolean,
    onChat: () -> Unit,
    onDrop: () -> Unit,
    onKeep: () -> Unit,
) =
    WishBar(
        onHeight,
        {
            val state = stringResource(if (troubled) R.string.wish_trouble else R.string.wish_preview)
            Line(if (replacesAll) "$state ${stringResource(R.string.wish_replaces)}" else state)
            val chat = if (ai.app != null) R.string.wish_chat else R.string.wish_trouble_copy.takeIf { troubled }
            if (chat != null) QuietButton(stringResource(chat), onChat, Modifier.testTag("wish-chat"))
        },
    ) {
        QuietButton(stringResource(R.string.action_discard), onDrop, Modifier.testTag("wish-drop"))
        PrimaryButton(stringResource(R.string.wish_keep), onKeep, Modifier.testTag("wish-keep"))
    }

@Composable
private fun WishBar(onHeight: (Dp) -> Unit, head: @Composable RowScope.() -> Unit, buttons: @Composable () -> Unit) =
    BottomBar(onHeight, PaddingValues(Spacing.inset)) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.action)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.trail, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(Spacing.buttons),
                itemVerticalAlignment = Alignment.CenterVertically,
                content = head,
            )
            Halves(buttons)
        }
    }

/** Two buttons of the same width beside each other, or one below the other where large letters need more than that. */
@Composable
private fun Halves(content: @Composable () -> Unit) = Layout(content) { buttons, constraints ->
    val gap = Spacing.buttons.roundToPx()
    val half = (constraints.maxWidth - gap) / 2
    val beside = buttons.all { it.maxIntrinsicWidth(constraints.maxHeight) <= half }
    val (first, second) = buttons.map { it.measure(Constraints.fixedWidth(if (beside) half else constraints.maxWidth)) }
    val height = if (beside) maxOf(first.height, second.height) else first.height + gap + second.height
    layout(constraints.maxWidth, height) {
        if (beside) {
            first.placeRelative(0, (height - first.height) / 2)
            second.placeRelative(half + gap, (height - second.height) / 2)
        } else {
            first.placeRelative(0, 0)
            second.placeRelative(0, first.height + gap)
        }
    }
}

@Composable
private fun RowScope.Line(text: String) = Text(
    text,
    style = MaterialTheme.typography.bodyMedium,
    color = MaluTheme.palette.inkMuted,
    modifier = Modifier.weight(1f).widthIn(min = with(LocalDensity.current) { Sizes.words.toDp() }).semantics { liveRegion = LiveRegionMode.Polite },
)
