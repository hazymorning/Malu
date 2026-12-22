package io.github.hazymorning.malu.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.net.Uri
import androidx.activity.result.ActivityResultLauncher
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hintText
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.design.Elevation
import io.github.hazymorning.malu.design.Sizes
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.theme.MaluTheme
import io.github.hazymorning.malu.ui.theme.Motion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ReadingColumn(content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(Modifier.widthIn(max = Sizes.reading).fillMaxSize()) { content() }
    }
}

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
        when {
            busy -> {
                CircularProgressIndicator(
                    color = MaluTheme.palette.onAccent,
                    strokeWidth = Sizes.stroke,
                    modifier = Modifier.size(Sizes.spinner),
                )
                Spacer(Modifier.size(Spacing.inline))
            }
            icon != null -> {
                Icon(icon, contentDescription = null, modifier = Modifier.size(Sizes.glyphSmall))
                Spacer(Modifier.size(Spacing.inline))
            }
        }
        Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

@Composable
fun SaveBar(dirty: Boolean, onSave: () -> Unit, modifier: Modifier = Modifier, label: String? = null) {
    Box(modifier.fillMaxWidth().padding(horizontal = Spacing.edge, vertical = Spacing.row)) {
        PrimaryButton(
            text = if (dirty) label ?: stringResource(R.string.action_save) else stringResource(R.string.action_saved),
            onClick = onSave,
            enabled = dirty,
            modifier = Modifier.fillMaxWidth().testTag("save"),
        )
    }
}

/** A question over the screen. What it says scrolls, so that large letters never push its end out of sight. */
@Composable
fun Question(
    title: String,
    yes: String,
    onYes: () -> Unit,
    onNo: () -> Unit,
    no: String = stringResource(R.string.action_cancel),
    or: Pair<String, () -> Unit>? = null,
    answered: Boolean = true,
    busy: Boolean = false,
    says: @Composable ColumnScope.() -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!busy) onNo() },
        modifier = Modifier.semantics { testTagsAsResourceId = true },
        title = { Text(title) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(Spacing.paragraph), content = says) },
        confirmButton = { QuietButton(yes, onYes, Modifier.testTag("yes"), enabled = answered, busy = busy) },
        dismissButton = {
            QuietButton(no, onNo, enabled = !busy)
            if (or != null) QuietButton(or.first, or.second)
        },
    )
}

@Composable
fun DiscardQuestion(onDiscard: () -> Unit, onKeep: () -> Unit) {
    Question(
        title = stringResource(R.string.discard_title),
        yes = stringResource(R.string.action_discard),
        no = stringResource(R.string.action_keep_editing),
        onYes = onDiscard,
        onNo = onKeep,
    ) {
        Text(stringResource(R.string.discard_message))
    }
}

@Composable
fun QuietButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, busy: Boolean = false) {
    TextButton(
        onClick = { if (!busy) onClick() },
        modifier = modifier.heightIn(min = Sizes.touch),
        enabled = enabled,
        shape = CircleShape,
        contentPadding = PaddingValues(horizontal = Spacing.textButton, vertical = Spacing.reach),
    ) {
        if (busy) {
            CircularProgressIndicator(color = MaluTheme.palette.accent, strokeWidth = Sizes.stroke, modifier = Modifier.size(Sizes.spinner))
            Spacer(Modifier.size(Spacing.inline))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

@Composable
fun Field(
    state: TextFieldState,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    error: String? = null,
    hint: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: KeyboardActionHandler? = null,
    fieldModifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val palette = MaluTheme.palette
    val colors = TextFieldDefaults.colors(
        focusedTextColor = palette.ink,
        unfocusedTextColor = palette.ink,
        disabledTextColor = palette.inkMuted,
        errorTextColor = palette.ink,
        focusedContainerColor = palette.sunken,
        unfocusedContainerColor = palette.sunken,
        disabledContainerColor = palette.sunken,
        errorContainerColor = palette.dangerSoft,
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent,
        errorIndicatorColor = Color.Transparent,
        disabledIndicatorColor = Color.Transparent,
        cursorColor = palette.accent,
        errorCursorColor = palette.danger,
    )
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Spacing.heading)) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = palette.inkMuted,
            modifier = Modifier.padding(horizontal = Spacing.inset).clearAndSetSemantics {},
        )
        TextField(
            state = state,
            modifier = fieldModifier.fillMaxWidth().semantics {
                hintText = label
                if (error != null) error(error)
            },
            enabled = enabled,
            textStyle = MaterialTheme.typography.bodyLarge,
            placeholder = placeholder?.let { { Text(it, style = MaterialTheme.typography.bodyLarge, color = palette.inkFaint) } },
            isError = error != null,
            keyboardOptions = keyboardOptions,
            onKeyboardAction = onKeyboardAction,
            lineLimits = TextFieldLineLimits.SingleLine,
            shape = MaterialTheme.shapes.medium,
            colors = colors,
            contentPadding = PaddingValues(horizontal = Spacing.inset, vertical = Spacing.row),
        )
        when {
            error != null -> Text(
                error,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.danger,
                modifier = Modifier.padding(horizontal = Spacing.inset),
            )
            hint != null -> Text(
                hint,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.inkMuted,
                modifier = Modifier.padding(horizontal = Spacing.inset),
            )
        }
    }
}

/** A round surface to tap, for what is no button of a form: a symbol, a suggestion, a way on. */
@Composable
fun Pill(
    onClick: () -> Unit,
    color: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    elevation: Dp = Elevation.none,
    content: @Composable () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = color,
        contentColor = contentColor,
        shadowElevation = elevation,
        modifier = modifier.heightIn(min = Sizes.touch).widthIn(min = Sizes.touch).semantics { role = Role.Button },
        content = content,
    )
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
        Row(
            Modifier
                .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
                .padding(horizontal = Spacing.inset, vertical = Spacing.reach),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.inline),
        ) {
            Icon(glyph, contentDescription = null, modifier = Modifier.size(Sizes.glyphSmall))
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun switchColors(): SwitchColors {
    val palette = MaluTheme.palette
    return SwitchDefaults.colors(
        checkedThumbColor = palette.onAccent,
        checkedTrackColor = palette.accent,
        checkedBorderColor = Color.Transparent,
        uncheckedThumbColor = palette.inkFaint,
        uncheckedTrackColor = palette.sunken,
        uncheckedBorderColor = palette.inkFaint,
    )
}

@Composable
fun StateMessage(
    title: String,
    modifier: Modifier = Modifier,
    message: String? = null,
    icon: ImageVector? = null,
    loading: Boolean = false,
    action: Pair<String, () -> Unit>? = null,
    secondary: Pair<String, () -> Unit>? = null,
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
                when {
                    loading -> CircularProgressIndicator(color = palette.accent, strokeWidth = Sizes.strokeLarge, modifier = Modifier.size(Sizes.spinnerLarge))
                    icon != null -> Surface(shape = CircleShape, color = palette.accentSoft, modifier = Modifier.size(Sizes.stateMark)) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(icon, contentDescription = null, tint = palette.onAccentSoft, modifier = Modifier.size(Sizes.stateGlyph))
                        }
                    }
                }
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
            if (action != null || secondary != null) {
                Spacer(Modifier.size(Spacing.action))
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.sibling)) {
                    if (action != null) PrimaryButton(action.first, action.second)
                    if (secondary != null) QuietButton(secondary.first, secondary.second)
                }
            }
        }
    }
}

/**
 * Says things in toasts. What the app says replaces what shows; a page's problem never takes the place of a toast with
 * an action, such as an Undo, and waits for it instead.
 */
@Stable
class Toaster(private val scope: CoroutineScope, private val undoLabel: String) {
    val state = SnackbarHostState()
    private var said: Job? = null
    private var problem: Job? = null
    private var problemText = ""

    /** Shows [text]; [undo] is offered with it when given. */
    fun say(text: String, undo: (() -> Unit)? = null) = show(text, undo?.let { undoLabel }, undo ?: {})

    /** Shows [text] with [action], which runs [onAction] when taken. */
    fun say(text: String, action: String, onAction: () -> Unit) = show(text, action, onAction)

    /** Shows a page's problem [text]; one that waits or shows already is not repeated. */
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
        said?.cancel()
        problem?.cancel()
        said = scope.launch {
            state.currentSnackbarData?.dismiss()
            if (state.showSnackbar(text, action) == SnackbarResult.ActionPerformed) onAction()
        }
    }
}

@Composable
fun rememberToaster(): Toaster {
    val scope = rememberCoroutineScope()
    val undo = stringResource(R.string.action_undo)
    return remember(scope, undo) { Toaster(scope, undo) }
}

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
    val dismiss = stringResource(R.string.action_dismiss)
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
                modifier = Modifier
                    .widthIn(max = Sizes.toast)
                    .fillMaxWidth(),
            ) {
                val action = data.visuals.actionLabel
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
                        TextButton(
                            onClick = data::performAction,
                            shape = CircleShape,
                            colors = ButtonDefaults.textButtonColors(contentColor = palette.toastAction),
                            contentPadding = PaddingValues(horizontal = Spacing.textButton, vertical = Spacing.reach),
                            modifier = Modifier.heightIn(min = Sizes.touch),
                        ) {
                            Text(action, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NameQuestion(
    title: String,
    confirm: String,
    initial: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val name = rememberTextFieldState(initial)
    val done = { if (name.text.isNotBlank()) onConfirm(name.text.toString().trim()) }
    Question(title = title, yes = confirm, onYes = done, onNo = onDismiss, answered = name.text.isNotBlank()) {
        Field(
            state = name,
            label = stringResource(R.string.block_name),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            onKeyboardAction = { done() },
            fieldModifier = Modifier.testTag("block-name"),
        )
    }
}

/** Runs [work] and tells whether it went through; a cancellation is passed on. */
suspend fun succeeds(work: suspend () -> Unit): Boolean = try {
    work()
    true
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    false
}

/** Opens the system's file picker with [input], or says that this phone has none. */
fun <T> ActivityResultLauncher<T>.open(input: T, toaster: Toaster, resources: Resources) = try {
    launch(input)
} catch (e: ActivityNotFoundException) {
    toaster.say(resources.getString(R.string.no_file_picker))
}

/** Opens [uri] in the app that takes it, such as the browser; false when there is none. */
fun Context.openLink(uri: Uri): Boolean = try {
    startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))
    true
} catch (e: ActivityNotFoundException) {
    false
}

private const val TOAST_SHORT = 4_000L
private const val TOAST_WITH_ACTION = 7_000L
