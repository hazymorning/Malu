package io.github.hazymorning.malu.ui.dashboard

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.design.Elevation
import io.github.hazymorning.malu.design.Sizes
import io.github.hazymorning.malu.ha.ConnectionStatus
import io.github.hazymorning.malu.ui.AiApps
import io.github.hazymorning.malu.ui.FloatingNote
import io.github.hazymorning.malu.ui.Pill
import io.github.hazymorning.malu.ui.Route
import io.github.hazymorning.malu.ui.StateMessage
import io.github.hazymorning.malu.ui.WishField
import io.github.hazymorning.malu.ui.theme.Icons
import io.github.hazymorning.malu.ui.theme.MaluTheme
import kotlinx.coroutines.delay

@Composable
internal fun DashboardEmpty(
    ai: AiApps,
    building: Boolean,
    onWish: (String) -> Unit,
    onAdd: () -> Unit,
    onLoad: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (building) {
        StateMessage(
            title = stringResource(R.string.dashboard_building),
            message = stringResource(R.string.dashboard_building_message),
            loading = true,
            modifier = modifier.testTag("dashboard-building"),
        )
    } else {
        StateMessage(
            title = stringResource(R.string.modules_empty),
            icon = Icons.Modules,
            action = stringResource(R.string.dashboard_empty_action) to onAdd,
            secondary = stringResource(R.string.examples_use) to onLoad,
            field = { WishField(ai, R.string.wish_new, onWish) },
            modifier = modifier.testTag("dashboard-empty"),
        )
    }
}

@Composable
internal fun SettingsButton(onClick: () -> Unit) {
    val palette = MaluTheme.palette
    Pill(
        onClick,
        color = palette.raised,
        contentColor = palette.inkMuted,
        modifier = Modifier.testTag("open-settings"),
        elevation = palette.lifted(Elevation.float),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(Icons.Settings, contentDescription = stringResource(R.string.settings_title), modifier = Modifier.size(Sizes.glyph))
        }
    }
}

/** What keeps the app from the home. */
internal enum class ConnectionProblem(@StringRes val text: Int) {
    LOGIN(R.string.hint_login_required),
    CERTIFICATE(R.string.hint_certificate_changed),
    AWAY(R.string.hint_away),
    OFFLINE(R.string.hint_offline),
}

/** The likely problem, and whether there is one. */
@Composable
internal fun rememberConnectionProblem(graph: AppGraph): Pair<ConnectionProblem, Boolean> {
    val status by graph.connection.status.collectAsStateWithLifecycle()
    val away by graph.addresses.away.collectAsStateWithLifecycle(false)
    val localRefused by graph.routing.localRefused.collectAsStateWithLifecycle(false)
    val disconnected = status is ConnectionStatus.Offline || status is ConnectionStatus.Connecting
    var lasts by remember { mutableStateOf(false) }
    // A connection that comes back within a moment never shows the note.
    LaunchedEffect(disconnected) {
        if (disconnected) delay(OFFLINE_HINT_DELAY)
        lasts = disconnected
    }
    return when {
        status is ConnectionStatus.LoginRequired || localRefused -> ConnectionProblem.LOGIN to true
        status is ConnectionStatus.CertificateChanged -> ConnectionProblem.CERTIFICATE to true
        else -> (if (away) ConnectionProblem.AWAY else ConnectionProblem.OFFLINE) to lasts
    }
}

@Composable
internal fun ConnectionHint(problem: ConnectionProblem, onRetry: () -> Unit, onNavigate: (Route) -> Unit) {
    FloatingNote(
        text = stringResource(problem.text),
        glyph = Icons.Offline,
        onClick = when (problem) {
            ConnectionProblem.LOGIN -> ({ onNavigate(Route.Login()) })
            // The connection settings are where the user trusts a new certificate, or says that this network is home.
            ConnectionProblem.CERTIFICATE, ConnectionProblem.AWAY -> ({ onNavigate(Route.Connection) })
            ConnectionProblem.OFFLINE -> onRetry
        },
        modifier = Modifier.testTag("connection-hint"),
    )
}

private const val OFFLINE_HINT_DELAY = 2_000L
