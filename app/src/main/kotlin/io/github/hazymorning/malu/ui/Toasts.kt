package io.github.hazymorning.malu.ui

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.design.Elevation
import io.github.hazymorning.malu.design.Sizes
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.theme.MaluTheme
import io.github.hazymorning.malu.ui.theme.Motion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * What the app says replaces what shows; a page's problem never takes the place of a toast with an action, such as an
 * Undo, and waits for it instead.
 */
@Stable
class Toaster(private val scope: CoroutineScope, private val stringOf: (id: Int, values: Array<out Any>) -> String) {
    val state = SnackbarHostState()
    private var messageJob: Job? = null
    private var problem: Job? = null
    private var problemText = ""

    fun say(@StringRes text: Int, vararg values: Any, undo: (() -> Unit)? = null) = say(stringOf(text, values), undo)

    fun say(text: String, undo: (() -> Unit)? = null) = show(text, undo?.let { stringOf(R.string.action_undo, emptyArray()) }, undo ?: {})

    fun offer(@StringRes text: Int, @StringRes action: Int, onAction: () -> Unit) =
        show(stringOf(text, emptyArray()), stringOf(action, emptyArray()), onAction)

    /** One that waits or shows already is not repeated. */
    fun problem(text: String) {
        if (problem?.isActive == true && text == problemText) return
        problem?.cancel()
        problemText = text
        problem = scope.launch {
            val current = state.currentSnackbarData
            if (current?.visuals?.actionLabel == null) current?.dismiss()
            state.showSnackbar(text)
        }
    }

    private fun show(text: String, action: String?, onAction: () -> Unit) {
        messageJob?.cancel()
        problem?.cancel()
        messageJob = scope.launch {
            state.currentSnackbarData?.dismiss()
            if (state.showSnackbar(text, action) == SnackbarResult.ActionPerformed) onAction()
        }
    }
}

@Composable
fun rememberToaster(): Toaster {
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    return remember(scope, resources) { Toaster(scope, resources::stringOf) }
}

/** Without [values], the text may hold a percent sign of its own. */
fun Resources.stringOf(@StringRes id: Int, values: Array<out Any>): String = if (values.isEmpty()) getString(id) else getString(id, *values)

@Composable
fun Toasts(toaster: Toaster, modifier: Modifier = Modifier) {
    val current = toaster.state.currentSnackbarData
    val accessibility = LocalAccessibilityManager.current
    var held by remember(current) { mutableStateOf(false) }
    LaunchedEffect(current, held) {
        if (current == null || held) return@LaunchedEffect
        val action = current.visuals.actionLabel != null
        val wanted = if (action) TOAST_WITH_ACTION else TOAST_SHORT
        delay(accessibility?.calculateRecommendedTimeoutMillis(wanted, containsIcons = false, containsText = true, containsControls = action) ?: wanted)
        current.dismiss()
    }
    AnimatedContent(
        targetState = current,
        transitionSpec = {
            (fadeIn(Motion.enter()) + slideInVertically(Motion.enter()) { it / 2 }) togetherWith
                (fadeOut(Motion.exit()) + slideOutVertically(Motion.exit()) { it / 3 }) using SizeTransform(clip = false)
        },
        contentAlignment = Alignment.BottomCenter,
        modifier = modifier.fillMaxWidth(),
    ) { data ->
        if (data != null) Toast(data, onHold = { held = it })
    }
}

/** A toast that a finger holds stays until it lets go, and one swiped aside goes. */
@Composable
private fun Toast(data: SnackbarData, onHold: (Boolean) -> Unit) {
    val palette = MaluTheme.palette
    SwipeToDismissBox(
        state = rememberSwipeToDismissBoxState(),
        backgroundContent = {},
        onDismiss = { data.dismiss() },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.edge, vertical = Spacing.row)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    onHold(true)
                    do {
                        val event = awaitPointerEvent()
                    } while (event.changes.any { it.pressed })
                    onHold(false)
                }
            },
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = palette.toast,
                contentColor = palette.onToast,
                shadowElevation = palette.lifted(Elevation.toast),
                modifier = Modifier.widthIn(max = Sizes.toast).fillMaxWidth(),
            ) {
                ToastContent(data)
            }
        }
    }
}

@Composable
private fun ToastContent(data: SnackbarData) {
    val action = data.visuals.actionLabel
    val dismiss = stringResource(R.string.action_dismiss)
    Row(
        Modifier
            .heightIn(min = Sizes.bar)
            .padding(start = Spacing.inset, end = if (action != null) Spacing.controlInset else Spacing.inset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            data.visuals.message,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f).padding(vertical = Spacing.row).semantics {
                liveRegion = LiveRegionMode.Polite
                customActions = listOf(CustomAccessibilityAction(dismiss) { data.dismiss(); true })
            },
        )
        if (action != null) {
            Spacer(Modifier.size(Spacing.trail))
            QuietButton(action, data::performAction, color = MaluTheme.palette.toastAction)
        }
    }
}

private const val TOAST_SHORT = 4_000L
private const val TOAST_WITH_ACTION = 7_000L
