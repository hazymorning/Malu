package io.github.hazymorning.malu.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.hazymorning.malu.ui.DiscardQuestion

/** Lets the page beside the settings list ask before the list moves away from it, as about unsaved changes. */
class LeaveGuard {
    var ask: ((move: () -> Unit) -> Unit)? = null

    fun leave(move: () -> Unit) {
        ask?.invoke(move) ?: move()
    }
}

val LocalLeaveGuard = staticCompositionLocalOf<LeaveGuard?> { null }

@Composable
internal fun rememberLeaveConfirmation(unsaved: Boolean): (move: () -> Unit) -> Unit {
    var pendingMove by remember { mutableStateOf<(() -> Unit)?>(null) }
    val leave: (() -> Unit) -> Unit = { move -> if (unsaved) pendingMove = move else move() }
    val guard = LocalLeaveGuard.current
    DisposableEffect(guard, unsaved) {
        guard?.ask = leave
        onDispose { if (guard?.ask === leave) guard.ask = null }
    }
    pendingMove?.let { move ->
        DiscardQuestion(
            onDiscard = {
                pendingMove = null
                move()
            },
            onKeep = { pendingMove = null },
        )
    }
    return leave
}
