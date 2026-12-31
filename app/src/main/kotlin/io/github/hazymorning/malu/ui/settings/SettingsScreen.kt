package io.github.hazymorning.malu.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.appupdate.UpdateMessages
import io.github.hazymorning.malu.appupdate.UpdateState
import io.github.hazymorning.malu.content.MaluStyle
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.Library
import io.github.hazymorning.malu.design.Sizes
import io.github.hazymorning.malu.ha.ConnectionStatus
import io.github.hazymorning.malu.ui.BandRow
import io.github.hazymorning.malu.ui.GroupedPage
import io.github.hazymorning.malu.ui.QuietBrandMark
import io.github.hazymorning.malu.ui.Route
import io.github.hazymorning.malu.ui.SettingsGroup
import io.github.hazymorning.malu.ui.StartNotices
import io.github.hazymorning.malu.ui.Toaster
import io.github.hazymorning.malu.ui.rememberAiChoice
import io.github.hazymorning.malu.ui.rememberToaster
import io.github.hazymorning.malu.ui.texts
import io.github.hazymorning.malu.ui.theme.Appearance
import io.github.hazymorning.malu.ui.theme.Icons
import io.github.hazymorning.malu.ui.theme.MaluTheme

@Composable
fun SettingsScreen(
    graph: AppGraph,
    onBack: () -> Unit,
    onNavigate: (Route) -> Unit,
    onEditDashboard: () -> Unit,
    selected: Route? = null,
) {
    val toaster = rememberToaster()
    val links = PageLinks(selected, onNavigate)
    UpdateMessages(graph, toaster.state)
    StartNotices(graph, toaster, onEdit = onEditDashboard)

    GroupedPage(
        title = stringResource(R.string.settings_title),
        onBack = onBack,
        toaster = toaster,
        foot = { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) { QuietBrandMark(Sizes.signOff) } },
    ) {
        SettingsGroup { band { ConnectionRow(graph, links) } }
        DashboardGroup(graph, links, onEditDashboard)
        CodeGroup(graph, links)
        GeneralGroup(graph, links)
    }
}

private class PageLinks(val selected: Route?, val open: (Route) -> Unit)

@Composable
private fun PageRow(
    links: PageLinks,
    route: Route,
    title: String,
    state: String?,
    glyph: ImageVector,
    modifier: Modifier = Modifier,
    stateColor: Color = Color.Unspecified,
) {
    BandRow(
        title = title,
        state = state,
        stateColor = stateColor,
        glyph = glyph,
        selected = route == links.selected,
        onClick = { links.open(route) },
        modifier = modifier,
    )
}

@Composable
private fun ConnectionRow(graph: AppGraph, links: PageLinks) {
    val status by graph.connection.status.collectAsStateWithLifecycle()
    val localRefused by graph.routing.localRefused.collectAsStateWithLifecycle(false)
    val needsAttention = localRefused || status == ConnectionStatus.LoginRequired || status is ConnectionStatus.CertificateChanged
    PageRow(
        links,
        Route.Connection,
        title = stringResource(R.string.home_assistant),
        state = statusText(status, localRefused),
        glyph = Icons.Home,
        stateColor = if (needsAttention) MaluTheme.palette.danger else Color.Unspecified,
    )
}

@Composable
private fun DashboardGroup(graph: AppGraph, links: PageLinks, onEditDashboard: () -> Unit) {
    val settings by graph.settings.settings.collectAsStateWithLifecycle()
    SettingsGroup(label = stringResource(R.string.settings_group_dashboard)) {
        band {
            BandRow(
                title = stringResource(R.string.edit_title),
                state = rememberAiChoice(graph.ai).text(R.string.settings_edit_dashboard_detail, by = true),
                glyph = Icons.Edit,
                onClick = onEditDashboard,
            )
        }
        band {
            val font = settings.dashboardFont ?: stringResource(R.string.fonts_default)
            PageRow(links, Route.Fonts, stringResource(R.string.fonts_title), font, Icons.Fonts)
        }
        band {
            PageRow(links, Route.Backup, stringResource(R.string.settings_backup), stringResource(R.string.settings_backup_detail), Icons.Backup)
        }
        band { LoadMaluDashboardRow(graph) }
    }
}

@Composable
private fun CodeGroup(graph: AppGraph, links: PageLinks) {
    val library by graph.library.library.collectAsStateWithLifecycle()
    val ready by graph.ready.collectAsStateWithLifecycle()
    SettingsGroup(label = stringResource(R.string.settings_group_code)) {
        listOf(BlockKind.MODULE, BlockKind.STYLE, BlockKind.SCRIPT).forEach { kind ->
            band {
                PageRow(
                    links,
                    Route.Blocks(kind),
                    title = stringResource(kind.texts.plural),
                    state = if (ready) countLine(library, kind) else null,
                    glyph = kind.texts.icon,
                    modifier = Modifier.testTag("open-${kind.name.lowercase()}"),
                )
            }
        }
    }
}

private enum class SettingsSheet { THEME, LANGUAGE, UPDATES }

@Composable
private fun GeneralGroup(graph: AppGraph, links: PageLinks) {
    val context = LocalContext.current
    val settings by graph.settings.settings.collectAsStateWithLifecycle()
    val update by graph.updates.state.collectAsStateWithLifecycle()
    var sheet by rememberSaveable { mutableStateOf<SettingsSheet?>(null) }
    SettingsGroup(label = stringResource(R.string.settings_group_general)) {
        band {
            BandRow(
                title = stringResource(R.string.settings_theme),
                state = stringResource(settings.theme.label),
                glyph = Icons.Appearance,
                onClick = { sheet = SettingsSheet.THEME },
            )
        }
        band {
            BandRow(
                title = stringResource(R.string.settings_language),
                state = stringResource(remember(settings) { Appearance.language(context, settings) }.label),
                glyph = Icons.Language,
                onClick = { sheet = SettingsSheet.LANGUAGE },
            )
        }
        band {
            BandRow(
                title = stringResource(R.string.settings_updates),
                state = updateLine(update, graph.version),
                stateColor = if (update == UpdateState.Failed) MaluTheme.palette.danger else Color.Unspecified,
                glyph = Icons.Download,
                busy = update.busy,
                onClick = { sheet = SettingsSheet.UPDATES },
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        band { PageRow(links, Route.Licences, stringResource(R.string.licences), stringResource(R.string.licences_detail), Icons.Privacy) }
    }
    val close = { sheet = null }
    when (sheet) {
        SettingsSheet.THEME -> ThemeSheet(graph, close)
        SettingsSheet.LANGUAGE -> LanguageSheet(graph, close)
        SettingsSheet.UPDATES -> UpdatesSheet(graph, close)
        null -> Unit
    }
}

/** The Malu icons count as no card. */
@Composable
private fun countLine(library: Library, kind: BlockKind): String {
    val all = library.of(kind).filterNot { kind == BlockKind.MODULE && MaluStyle.isSprite(it.content) }
    val used = all.count { it.enabled }
    val aside = all.size - used
    return when {
        all.isEmpty() -> stringResource(R.string.blocks_none)
        aside == 0 -> stringResource(R.string.blocks_in_use, used)
        kind == BlockKind.MODULE -> stringResource(R.string.cards_in_use_hidden, used, aside)
        else -> stringResource(R.string.blocks_in_use_off, used, aside)
    }
}

@Composable
internal fun statusText(status: ConnectionStatus, localRefused: Boolean): String {
    if (localRefused) return stringResource(R.string.connection_local_refused)
    return when (status) {
        is ConnectionStatus.Connected -> stringResource(R.string.status_connected, breakable(status.baseUrl.host))
        is ConnectionStatus.CertificateChanged -> stringResource(R.string.status_certificate_changed, breakable(status.host))
        ConnectionStatus.Connecting -> stringResource(R.string.status_connecting)
        ConnectionStatus.Offline -> stringResource(R.string.status_offline)
        ConnectionStatus.LoginRequired -> stringResource(R.string.status_login_required)
        ConnectionStatus.Idle -> stringResource(R.string.status_idle)
    }
}

internal fun breakable(address: String): String = address.replace(".", ".$WRAP").replace("/", "/$WRAP")

private const val WRAP = '\u200B'
