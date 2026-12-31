package io.github.hazymorning.malu.ui.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.PrimaryButton
import io.github.hazymorning.malu.ui.QuietButton
import io.github.hazymorning.malu.ui.theme.MaluTheme

/** While the user is at their AI: what to do there, and a way in for an answer that does not come by itself. */
@Composable
internal fun WaitingBar(onHeight: (Dp) -> Unit, onCancel: () -> Unit, onPaste: () -> Unit) =
    WishBar(onHeight, { Line(stringResource(R.string.wish_waiting)) }) {
        QuietButton(stringResource(R.string.action_cancel), onCancel, Modifier.weight(1f).testTag("wish-cancel"))
        PrimaryButton(stringResource(R.string.wish_paste), onPaste, Modifier.weight(1f).testTag("wish-paste"))
    }

/** The answer lies on the dashboard: the user keeps it, or goes on in the chat, or gives it up. */
@Composable
internal fun PreviewBar(onHeight: (Dp) -> Unit, troubled: Boolean, onCopyTroubles: () -> Unit, onDrop: () -> Unit, onKeep: () -> Unit) =
    WishBar(
        onHeight,
        {
            Line(stringResource(if (troubled) R.string.wish_trouble else R.string.wish_preview))
            if (troubled) QuietButton(stringResource(R.string.wish_trouble_copy), onCopyTroubles, Modifier.testTag("wish-troubles"))
        },
    ) {
        QuietButton(stringResource(R.string.action_discard), onDrop, Modifier.weight(1f).testTag("wish-drop"))
        PrimaryButton(stringResource(R.string.wish_keep), onKeep, Modifier.weight(1f).testTag("wish-keep"))
    }

@Composable
private fun WishBar(onHeight: (Dp) -> Unit, head: @Composable RowScope.() -> Unit, buttons: @Composable RowScope.() -> Unit) =
    BottomBar(onHeight, PaddingValues(Spacing.inset)) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.action)) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.trail), verticalAlignment = Alignment.CenterVertically, content = head)
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.buttons), verticalAlignment = Alignment.CenterVertically, content = buttons)
        }
    }

@Composable
private fun RowScope.Line(text: String) = Text(
    text,
    style = MaterialTheme.typography.bodyMedium,
    color = MaluTheme.palette.inkMuted,
    modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
)
