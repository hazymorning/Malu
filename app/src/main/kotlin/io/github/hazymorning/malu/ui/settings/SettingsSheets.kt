package io.github.hazymorning.malu.ui.settings

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.appupdate.UpdateState
import io.github.hazymorning.malu.data.LanguageChoice
import io.github.hazymorning.malu.data.ThemeChoice
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.ChoiceSheet
import io.github.hazymorning.malu.ui.MaluSheet
import io.github.hazymorning.malu.ui.PrimaryButton
import io.github.hazymorning.malu.ui.SheetTitle
import io.github.hazymorning.malu.ui.ToggleRow
import io.github.hazymorning.malu.ui.theme.Appearance
import io.github.hazymorning.malu.ui.theme.MaluTheme

@Composable
internal fun ThemeSheet(graph: AppGraph, onDismiss: () -> Unit) {
    val activity = LocalActivity.current
    val settings by graph.settings.settings.collectAsStateWithLifecycle()
    ChoiceSheet(
        title = stringResource(R.string.settings_theme),
        options = ThemeChoice.entries.map { it to stringResource(it.label) },
        selected = settings.theme,
        onChoose = { choice -> activity?.let { Appearance.setTheme(it, graph.settings, choice) } },
        onDismiss = onDismiss,
    )
}

@Composable
internal fun LanguageSheet(graph: AppGraph, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val settings by graph.settings.settings.collectAsStateWithLifecycle()
    ChoiceSheet(
        title = stringResource(R.string.settings_language),
        options = LANGUAGES.map { it to stringResource(it.label) },
        selected = remember(settings) { Appearance.language(context, settings) },
        onChoose = { choice -> activity?.let { Appearance.setLanguage(it, graph.settings, choice) } },
        onDismiss = onDismiss,
    )
}

@Composable
internal fun UpdatesSheet(graph: AppGraph, onDismiss: () -> Unit) {
    val updates = graph.updates
    val state by updates.state.collectAsStateWithLifecycle()
    val settings by graph.settings.settings.collectAsStateWithLifecycle()
    val palette = MaluTheme.palette
    MaluSheet(onDismiss = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.heading)) {
            SheetTitle(stringResource(R.string.settings_updates))
            Text(
                updateLine(state, graph.version),
                style = MaterialTheme.typography.bodyLarge,
                color = if (state == UpdateState.Failed) palette.danger else palette.inkMuted,
                modifier = Modifier.padding(horizontal = Spacing.inset).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        Spacer(Modifier.height(Spacing.action))
        val now = state
        PrimaryButton(
            text = when (now) {
                is UpdateState.Available, is UpdateState.Downloading -> stringResource(R.string.updates_install)
                else -> stringResource(R.string.updates_look)
            },
            onClick = { if (now is UpdateState.Available) updates.install(now) else updates.checkNow() },
            busy = now.busy,
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.inset),
        )
        Spacer(Modifier.height(Spacing.section))
        ToggleRow(
            title = stringResource(R.string.updates_at_start),
            checked = settings.lookForUpdates,
            onCheckedChange = { on -> graph.settings.update { it.copy(lookForUpdates = on) } },
            state = stringResource(R.string.updates_at_start_detail),
        )
    }
}

@Composable
internal fun updateLine(state: UpdateState, version: String): String = when (state) {
    UpdateState.Unknown -> stringResource(R.string.updates_version, version)
    UpdateState.Checking -> stringResource(R.string.updates_looking)
    UpdateState.Newest -> stringResource(R.string.updates_version_newest, version)
    is UpdateState.Available -> stringResource(R.string.updates_available, state.version)
    is UpdateState.Downloading -> stringResource(R.string.updates_downloading_progress, state.update.version, (state.progress * PERCENT).toInt())
    UpdateState.Failed -> stringResource(R.string.updates_failed)
}

internal val UpdateState.busy: Boolean
    get() = this == UpdateState.Checking || this is UpdateState.Downloading

private const val PERCENT = 100

internal val ThemeChoice.label: Int
    get() = when (this) {
        ThemeChoice.SYSTEM -> R.string.choice_system
        ThemeChoice.LIGHT -> R.string.choice_light
        ThemeChoice.DARK -> R.string.choice_dark
    }

private val LANGUAGES = listOf(LanguageChoice.SYSTEM, LanguageChoice.GERMAN, LanguageChoice.ENGLISH)

internal val LanguageChoice.label: Int
    get() = when (this) {
        LanguageChoice.SYSTEM -> R.string.choice_system
        LanguageChoice.GERMAN -> R.string.language_german
        LanguageChoice.ENGLISH -> R.string.language_english
    }
