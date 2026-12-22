package io.github.hazymorning.malu.ui.onboarding

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.Here
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.Setup
import io.github.hazymorning.malu.content.Imported
import io.github.hazymorning.malu.content.Transfer
import io.github.hazymorning.malu.design.Sizes
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.BandRow
import io.github.hazymorning.malu.ui.QuietButton
import io.github.hazymorning.malu.ui.Toaster
import io.github.hazymorning.malu.ui.Toasts
import io.github.hazymorning.malu.ui.open
import io.github.hazymorning.malu.ui.rememberToaster
import io.github.hazymorning.malu.ui.settings.failure
import io.github.hazymorning.malu.ui.settings.installFonts
import io.github.hazymorning.malu.ui.theme.Icons
import io.github.hazymorning.malu.ui.theme.MaluTheme
import kotlinx.coroutines.launch

/** Asked once, after the first login: start with the ready Malu dashboard, with an empty one, or with a backup. */
@Composable
fun SetupScreen(graph: AppGraph, setup: Setup) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val toaster = rememberToaster()
    var importing by remember { mutableStateOf(false) }
    val away by graph.routing.away.collectAsStateWithLifecycle()
    val network by graph.routing.network.collectAsStateWithLifecycle()
    val server by graph.servers.server.collectAsStateWithLifecycle()
    var declined by rememberSaveable { mutableStateOf<String?>(null) }
    // The screen fades out over the dashboard that the choice started and takes no other.
    val chosen = graph.onboarding.setup.collectAsStateWithLifecycle().value == Setup.Done
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || importing) return@rememberLauncherForActivityResult
        importing = true
        scope.launch {
            val started = when (val imported = Transfer.read(context, uri)) {
                is Imported.Everything -> graph.onboarding.startWith(imported, installFonts(graph.fonts, imported))
                is Imported.Single -> graph.onboarding.startWith(Imported.Everything(listOf(imported.block)))
                else -> {
                    toaster.say(resources.getString(imported.failure()))
                    false
                }
            }
            // A started dashboard takes over the screen while this one fades, still busy.
            if (!started) importing = false
        }
    }
    StartChoice(
        setup = setup,
        importing = importing,
        chosen = chosen,
        toaster = toaster,
        away = away,
        onMalu = {
            declined = null
            graph.onboarding.buildMaluDashboard()
        },
        onEmpty = graph.onboarding::startEmpty,
        onImport = { pick.open(arrayOf("*/*"), toaster, resources) },
    )
    // Many home networks look like any other to Malu, so that the local address it just signed in at is out of use until
    // the user says that this is home.
    Here.of(network, server)?.takeIf { away && it.canBeHome && it.id != declined }?.let { here ->
        HomeQuestion(here, onHome = { graph.routing.makeHome(here.id) }, onDismiss = { declined = here.id })
    }
}

@Composable
private fun StartChoice(
    setup: Setup,
    importing: Boolean,
    chosen: Boolean,
    away: Boolean,
    toaster: Toaster,
    onMalu: () -> Unit,
    onEmpty: () -> Unit,
    onImport: () -> Unit,
) {
    val building = setup is Setup.Building
    Box(Modifier.fillMaxSize().testTag("setup")) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = Spacing.edge)
                    .padding(top = Spacing.top, bottom = Spacing.section),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.section)) { Choices(setup, importing, away, onMalu, onEmpty) }
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.size(Spacing.section))
                QuietButton(
                    stringResource(R.string.import_backup_title),
                    onClick = onImport,
                    enabled = !building && !chosen,
                    busy = importing,
                    modifier = Modifier.align(Alignment.CenterHorizontally).testTag("start-import"),
                )
            }
        }
        Toasts(toaster, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }
}

@Composable
private fun Choices(setup: Setup, importing: Boolean, away: Boolean, onMalu: () -> Unit, onEmpty: () -> Unit) {
    val palette = MaluTheme.palette
    val building = setup is Setup.Building
    Column(Modifier.padding(horizontal = Spacing.inset), verticalArrangement = Arrangement.spacedBy(Spacing.heading)) {
        Text(
            stringResource(R.string.setup_title),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.semantics { heading() },
        )
        Text(stringResource(R.string.setup_concept), style = MaterialTheme.typography.bodyLarge, color = palette.inkMuted)
    }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sibling)) {
        BandRow(
            title = stringResource(R.string.setup_malu),
            state = stringResource(
                when (setup) {
                    is Setup.Building -> if (setup.connecting) R.string.setup_connecting else R.string.setup_building
                    Setup.Failed -> if (away) R.string.setup_away else R.string.setup_failed
                    else -> R.string.examples_use_line
                },
            ),
            stateColor = if (setup == Setup.Failed) palette.danger else palette.inkMuted,
            glyph = Icons.Modules,
            busy = building,
            enabled = !importing,
            onClick = onMalu,
            onClickLabel = if (setup == Setup.Failed) stringResource(R.string.action_try_again) else null,
            tag = if (setup == Setup.Choose) stringResource(R.string.setup_recommended) else null,
            trailing = if (setup == Setup.Failed) {
                { Icon(Icons.Refresh, contentDescription = null, tint = palette.inkMuted, modifier = Modifier.size(Sizes.glyph)) }
            } else {
                null
            },
            modifier = Modifier.testTag("start-malu").semantics { liveRegion = LiveRegionMode.Polite },
        )
        BandRow(
            title = stringResource(R.string.setup_skip),
            state = stringResource(R.string.setup_skip_line),
            glyph = Icons.Add,
            enabled = !building && !importing,
            onClick = onEmpty,
            modifier = Modifier.testTag("start-empty"),
        )
    }
}
