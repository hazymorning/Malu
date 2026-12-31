package io.github.hazymorning.malu.ui.dashboard

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.ui.theme.Icons

/** While the user is at their AI: what to do there, the way back to it, and the way to another one. */
@Composable
internal fun WaitingBar(picked: Boolean, onHeight: (Dp) -> Unit, onCancel: () -> Unit, onOther: () -> Unit, onChat: () -> Unit) = ToolBar(
    listOf(Tool(stringResource(R.string.action_cancel), "wish-cancel", Icons.Close, onClick = onCancel)) + if (picked) {
        listOf(
            Tool(stringResource(R.string.wish_other), "wish-other", Icons.Share, onClick = onOther),
            Tool(stringResource(R.string.wish_chat), "wish-chat", Icons.Chat, main = true, onClick = onChat),
        )
    } else {
        listOf(Tool(stringResource(R.string.wish_pick), "wish-other", Icons.Chat, main = true, onClick = onOther))
    },
    onHeight,
    note = stringResource(if (picked) R.string.wish_waiting else R.string.wish_waiting_copied),
)

/** The answer lies on the dashboard: the user takes it, or goes on in the chat, or gives it up. */
@Composable
internal fun PreviewBar(
    picked: Boolean,
    onHeight: (Dp) -> Unit,
    replacesAll: Boolean,
    troubled: Boolean,
    onChat: () -> Unit,
    onDrop: () -> Unit,
    onKeep: () -> Unit,
) = ToolBar(
    listOfNotNull(
        Tool(stringResource(R.string.action_discard), "wish-drop", Icons.Close, onClick = onDrop),
        when {
            picked -> Tool(stringResource(if (troubled) R.string.wish_mend else R.string.wish_go_on), "wish-chat", Icons.Chat, onClick = onChat)
            troubled -> Tool(stringResource(R.string.wish_mend), "wish-chat", Icons.Copy, onClick = onChat)
            else -> null
        },
        Tool(stringResource(R.string.wish_keep), "wish-keep", Icons.Check, main = true, onClick = onKeep),
    ),
    onHeight,
    note = stringResource(
        when {
            troubled -> R.string.wish_trouble
            replacesAll -> R.string.wish_replaces
            else -> R.string.wish_preview
        },
    ),
)
