package io.github.hazymorning.malu.ui.settings

import android.os.Build
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.content.AiTemplate
import io.github.hazymorning.malu.content.cards
import io.github.hazymorning.malu.ui.BandRow
import io.github.hazymorning.malu.ui.Question
import io.github.hazymorning.malu.ui.Toaster
import io.github.hazymorning.malu.ui.theme.Icons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.minutes

/**
 * Builds the Malu dashboard from the home's rooms and devices. It asks first only when it would replace cards; what came
 * of it is said wherever the user is by then.
 */
@Composable
internal fun LoadMaluDashboardRow(graph: AppGraph) {
    val building by graph.onboarding.buildingExamples.collectAsStateWithLifecycle()
    var confirming by rememberSaveable { mutableStateOf(false) }
    val load = graph.onboarding::loadExamples

    BandRow(
        title = stringResource(R.string.examples_use),
        state = stringResource(if (building) R.string.setup_building else R.string.examples_use_line),
        glyph = Icons.Modules,
        busy = building,
        onClick = { if (graph.library.library.value.cards().isEmpty()) load() else confirming = true },
        modifier = Modifier.testTag("load-malu"),
    )

    if (confirming) {
        Question(
            title = stringResource(R.string.examples_title),
            yes = stringResource(R.string.examples_confirm),
            onYes = {
                confirming = false
                load()
            },
            onNo = { confirming = false },
        ) {
            Text(stringResource(R.string.examples_message))
        }
    }
}

@Composable
internal fun CopyTemplateRow(graph: AppGraph, toaster: Toaster) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { graph.catalog.refreshIfOlderThan(10.minutes) }
    BandRow(
        title = stringResource(R.string.template_copy),
        state = stringResource(R.string.template_copy_line),
        glyph = Icons.Copy,
        onClick = {
            scope.launch {
                val catalog = graph.catalog.catalog.value
                val text = withContext(Dispatchers.Default) { AiTemplate.build(context, catalog, graph.fonts.fonts.value) }
                val copied = copyToClipboard(context, resources.getString(R.string.template_label), text, sensitive = true)
                val said = when {
                    !copied -> R.string.copy_failed
                    catalog == null -> R.string.template_copied_without_entities
                    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU -> R.string.template_copied
                    else -> R.string.template_next
                }
                toaster.say(resources.getString(said))
            }
        },
        modifier = Modifier.testTag("copy-template"),
    )
}
