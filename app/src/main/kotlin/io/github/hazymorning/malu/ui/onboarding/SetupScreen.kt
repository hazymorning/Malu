package io.github.hazymorning.malu.ui.onboarding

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.Setup
import io.github.hazymorning.malu.content.Imported
import io.github.hazymorning.malu.content.Transfer
import io.github.hazymorning.malu.content.installFonts
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ha.ConnectionStatus
import io.github.hazymorning.malu.ui.BandRow
import io.github.hazymorning.malu.ui.CurrentNetwork
import io.github.hazymorning.malu.ui.HomeQuestion
import io.github.hazymorning.malu.ui.QuietButton
import io.github.hazymorning.malu.ui.Toasts
import io.github.hazymorning.malu.ui.failure
import io.github.hazymorning.malu.ui.rememberAiChoice
import io.github.hazymorning.malu.ui.rememberFilePicker
import io.github.hazymorning.malu.ui.rememberToaster
import io.github.hazymorning.malu.ui.theme.Icons
import io.github.hazymorning.malu.ui.theme.MaluTheme
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Asked once, after the first login: start with the ready Malu dashboard, with an empty one, or with a backup. */
@Composable
fun SetupScreen(graph: AppGraph, setup: Setup) {
    val context = LocalContext.current
    val toaster = rememberToaster()
    val status by graph.connection.status.collectAsStateWithLifecycle()
    val away by graph.addresses.away.collectAsStateWithLifecycle(false)
    val outOfReach = away && status !is ConnectionStatus.Connected
    var declined by rememberSaveable { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }
    val building = setup is Setup.Building
    // The screen fades out over the dashboard that the choice started and takes no other.
    val chosen = graph.onboarding.setup.collectAsStateWithLifecycle().value == Setup.Done
    val pick = rememberFilePicker(toaster) { uri ->
        if (importing) return@rememberFilePicker
        importing = true
        val started = when (val imported = Transfer.read(context, uri)) {
            is Imported.Everything -> graph.onboarding.startWith(imported, installFonts(graph.fonts, imported))
            is Imported.Single -> graph.onboarding.startWith(Imported.Everything(listOf(imported.block)))
            else -> {
                toaster.say(imported.failure())
                false
            }
        }
        // A started dashboard takes over the screen while this one fades, still busy.
        if (!started) importing = false
    }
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
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.section)) {
                    SetupTitle()
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sibling)) {
                        MaluChoice(
                            setup = setup,
                            away = outOfReach,
                            enabled = !importing,
                            onChoose = {
                                declined = null
                                graph.onboarding.buildMaluDashboard()
                            },
                        )
                        BandRow(
                            title = stringResource(R.string.setup_skip),
                            state = rememberAiChoice(graph.ai).text(R.string.setup_skip_line, by = true),
                            glyph = Icons.Add,
                            enabled = !building && !importing,
                            onClick = graph.onboarding::startEmpty,
                            modifier = Modifier.testTag("start-empty"),
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.size(Spacing.section))
                QuietButton(
                    stringResource(R.string.import_backup_title),
                    onClick = pick,
                    enabled = !building && !chosen,
                    busy = importing,
                    modifier = Modifier.align(Alignment.CenterHorizontally).testTag("start-import"),
                )
            }
        }
        Toasts(toaster, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }
    // Many home networks look like any other to Malu, so that a local address is out of use until the user says that this
    // is home. It is needed where the login went to it, and where no other address answers.
    val network by graph.addresses.network.collectAsStateWithLifecycle()
    val server by graph.servers.server.collectAsStateWithLifecycle()
    val needsHome = server?.url?.toHttpUrlOrNull()?.isHttps == false || setup == Setup.Failed && outOfReach
    CurrentNetwork.of(network, server)?.takeIf { needsHome && it.canBeHome && !it.isHome && it.id != declined }?.let { current ->
        HomeQuestion(current, onHome = { graph.routing.makeHome(current.id) }, onDismiss = { declined = current.id })
    }
}

@Composable
private fun SetupTitle() {
    Column(Modifier.padding(horizontal = Spacing.inset), verticalArrangement = Arrangement.spacedBy(Spacing.heading)) {
        Text(
            stringResource(R.string.setup_title),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.semantics { heading() },
        )
        Text(stringResource(R.string.setup_concept), style = MaterialTheme.typography.bodyLarge, color = MaluTheme.palette.inkMuted)
    }
}

@Composable
private fun MaluChoice(setup: Setup, away: Boolean, enabled: Boolean, onChoose: () -> Unit) {
    val palette = MaluTheme.palette
    val failed = setup == Setup.Failed
    BandRow(
        title = stringResource(R.string.setup_malu),
        state = stringResource(
            when {
                setup is Setup.Building -> if (setup.connecting) R.string.setup_connecting else R.string.setup_building
                failed -> if (away) R.string.setup_away else R.string.setup_failed
                else -> R.string.examples_use_line
            },
        ),
        stateColor = if (failed) palette.danger else palette.inkMuted,
        glyph = Icons.Modules,
        busy = setup is Setup.Building,
        enabled = enabled,
        onClick = onChoose,
        onClickLabel = if (failed) stringResource(R.string.action_try_again) else null,
        tag = if (setup == Setup.Choose) stringResource(R.string.setup_recommended) else null,
        trailing = Icons.Refresh.takeIf { failed },
        modifier = Modifier.testTag("start-malu").semantics { liveRegion = LiveRegionMode.Polite },
    )
}
