package io.github.hazymorning.malu.ui.settings

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.content.cards
import io.github.hazymorning.malu.ui.BandRow
import io.github.hazymorning.malu.ui.Question
import io.github.hazymorning.malu.ui.theme.Icons

/** It asks first only when it would replace cards; what came of it is said wherever the user is by then. */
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
