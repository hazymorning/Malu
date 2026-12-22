package io.github.hazymorning.malu.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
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
import io.github.hazymorning.malu.data.ThemeChoice
import io.github.hazymorning.malu.design.Sizes
import io.github.hazymorning.malu.ha.ConnectionStatus
import io.github.hazymorning.malu.ui.BandRow
import io.github.hazymorning.malu.ui.GroupedPage
import io.github.hazymorning.malu.ui.QuietBrandMark
import io.github.hazymorning.malu.ui.Route
import io.github.hazymorning.malu.ui.SettingsGroup
import io.github.hazymorning.malu.ui.StartNotices
import io.github.hazymorning.malu.ui.rememberToaster
import io.github.hazymorning.malu.ui.theme.Appearance
import io.github.hazymorning.malu.ui.theme.Icons
import io.github.hazymorning.malu.ui.theme.MaluTheme

enum class SettingsSheet { THEME, LANGUAGE, UPDATES }

@Composable
fun SettingsScreen(
    graph: AppGraph,
    onBack: () -> Unit,
    onNavigate: (Route) -> Unit,
    onEditDashboard: () -> Unit,
    selected: Route? = null,
) {
    val context = LocalContext.current
    val library by graph.library.library.collectAsStateWithLifecycle()
    val ready by graph.ready.collectAsStateWithLifecycle()
    val status by graph.connection.status.collectAsStateWithLifecycle()
    val localRefused by graph.routing.localRefused.collectAsStateWithLifecycle(false)
    val settings by graph.settings.settings.collectAsStateWithLifecycle()
    val update by graph.updates.state.collectAsStateWithLifecycle()
    val palette = MaluTheme.palette
    val toaster = rememberToaster()
    var sheet by rememberSaveable { mutableStateOf<SettingsSheet?>(null) }
    UpdateMessages(graph, toaster.state)
    StartNotices(graph, toaster, onEdit = onEditDashboard)

    GroupedPage(
        title = stringResource(R.string.settings_title),
        onBack = onBack,
        toaster = toaster,
        foot = { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) { QuietBrandMark(Sizes.signOff) } },
    ) {
        SettingsGroup {
            band {
                BandRow(
                    title = stringResource(R.string.settings_server),
                    state = statusText(status, localRefused),
                    stateColor = when {
                        localRefused || status == ConnectionStatus.LoginRequired || status is ConnectionStatus.CertificateChanged -> palette.danger
                        else -> Color.Unspecified
                    },
                    glyph = Icons.Home,
                    selected = selected == Route.Connection,
                    onClick = { onNavigate(Route.Connection) },
                )
            }
        }
        SettingsGroup(label = stringResource(R.string.settings_group_dashboard)) {
            band {
                BandRow(
                    title = stringResource(R.string.settings_edit_dashboard),
                    state = stringResource(R.string.settings_edit_dashboard_detail),
                    glyph = Icons.Edit,
                    onClick = onEditDashboard,
                )
            }
            band {
                BandRow(
                    title = stringResource(R.string.fonts_title),
                    state = settings.dashboardFont ?: stringResource(R.string.fonts_default),
                    glyph = Icons.Fonts,
                    selected = selected == Route.Fonts,
                    onClick = { onNavigate(Route.Fonts) },
                )
            }
            band {
                BandRow(
                    title = stringResource(R.string.settings_backup),
                    state = stringResource(R.string.settings_backup_detail),
                    glyph = Icons.Backup,
                    selected = selected == Route.Backup,
                    onClick = { onNavigate(Route.Backup) },
                )
            }
            band { LoadMaluDashboardRow(graph) }
        }
        SettingsGroup(label = stringResource(R.string.settings_group_code)) {
            listOf(BlockKind.MODULE, BlockKind.STYLE, BlockKind.SCRIPT).forEach { kind ->
                band {
                    BandRow(
                        title = stringResource(kind.title),
                        state = if (ready) countLine(library, kind) else null,
                        glyph = kind.icon,
                        selected = selected == Route.Blocks(kind),
                        onClick = { onNavigate(Route.Blocks(kind)) },
                        modifier = Modifier.testTag("open-${kind.name.lowercase()}"),
                    )
                }
            }
            band { CopyTemplateRow(graph, toaster) }
        }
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
                    stateColor = if (update == UpdateState.Failed) palette.danger else Color.Unspecified,
                    glyph = Icons.Download,
                    busy = update.busy,
                    onClick = { sheet = SettingsSheet.UPDATES },
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            band {
                BandRow(
                    title = stringResource(R.string.licences),
                    state = stringResource(R.string.licences_detail),
                    glyph = Icons.Privacy,
                    selected = selected == Route.Licences,
                    onClick = { onNavigate(Route.Licences) },
                )
            }
        }
    }

    val close = { sheet = null }
    when (sheet) {
        SettingsSheet.THEME -> ThemeSheet(graph, close)
        SettingsSheet.LANGUAGE -> LanguageSheet(graph, close)
        SettingsSheet.UPDATES -> UpdatesSheet(graph, close)
        null -> Unit
    }
}

/** How many of a kind the dashboard uses, and how many it keeps aside. The Malu icons count as no card. */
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

val ThemeChoice.label: Int
    get() = when (this) {
        ThemeChoice.SYSTEM -> R.string.choice_system
        ThemeChoice.LIGHT -> R.string.choice_light
        ThemeChoice.DARK -> R.string.choice_dark
    }

/** How the connection is, in words; [localRefused] says that only a new login brings it back. */
@Composable
fun statusText(status: ConnectionStatus, localRefused: Boolean): String = if (localRefused) {
    stringResource(R.string.connection_local_refused)
} else {
    statusText(status)
}

@Composable
private fun statusText(status: ConnectionStatus): String = when (status) {
    is ConnectionStatus.Connected -> stringResource(R.string.status_connected, breakable(status.baseUrl.host))
    is ConnectionStatus.CertificateChanged -> stringResource(R.string.status_certificate_changed, breakable(status.host))
    ConnectionStatus.Connecting -> stringResource(R.string.status_connecting)
    ConnectionStatus.Offline -> stringResource(R.string.status_offline)
    ConnectionStatus.LoginRequired -> stringResource(R.string.status_login_required)
    ConnectionStatus.Idle -> stringResource(R.string.status_idle)
}

fun breakable(address: String): String = address.replace(".", ".$WRAP").replace("/", "/$WRAP")

private const val WRAP = '\u200B'

// The clipboard refuses a text too large to hand to the system, with a RuntimeException.
fun copyToClipboard(context: Context, label: String, text: String, sensitive: Boolean = false): Boolean = try {
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    val clip = ClipData.newPlainText(label, text)
    if (sensitive) clip.description.extras = PersistableBundle().apply { putBoolean(EXTRA_IS_SENSITIVE, true) }
    clipboard?.setPrimaryClip(clip)
    clipboard != null
} catch (e: RuntimeException) {
    false
}

private const val EXTRA_IS_SENSITIVE = "android.content.extra.IS_SENSITIVE"

val BlockKind.title: Int
    get() = when (this) {
        BlockKind.STYLE -> R.string.kind_styles
        BlockKind.MODULE -> R.string.kind_modules
        BlockKind.SCRIPT -> R.string.kind_scripts
    }

val BlockKind.icon
    get() = when (this) {
        BlockKind.STYLE -> Icons.Palette
        BlockKind.MODULE -> Icons.Cards
        BlockKind.SCRIPT -> Icons.Code
    }
