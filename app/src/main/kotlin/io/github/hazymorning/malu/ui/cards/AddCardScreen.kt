package io.github.hazymorning.malu.ui.cards

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.content.Cards
import io.github.hazymorning.malu.content.MaluStyle
import io.github.hazymorning.malu.content.placeOf
import io.github.hazymorning.malu.content.withMaluStyle
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.Catalog
import io.github.hazymorning.malu.data.Library
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ha.EntityState
import io.github.hazymorning.malu.ui.BandRow
import io.github.hazymorning.malu.ui.Field
import io.github.hazymorning.malu.ui.GroupedPage
import io.github.hazymorning.malu.ui.LazyBand
import io.github.hazymorning.malu.ui.ListPage
import io.github.hazymorning.malu.ui.MaluStyleRow
import io.github.hazymorning.malu.ui.NameQuestion
import io.github.hazymorning.malu.ui.PageHeader
import io.github.hazymorning.malu.ui.SettingsGroup
import io.github.hazymorning.malu.ui.Toaster
import io.github.hazymorning.malu.ui.WishField
import io.github.hazymorning.malu.ui.groupGap
import io.github.hazymorning.malu.ui.rememberToaster
import io.github.hazymorning.malu.ui.section
import io.github.hazymorning.malu.ui.theme.Icons
import io.github.hazymorning.malu.ui.theme.MaluTheme
import kotlin.time.Duration.Companion.minutes

/** A kind of card to add, made for one of the devices of its [domains]; without any, it only needs a name. */
private enum class CardKind(@StringRes val title: Int, @StringRes val hint: Int, val icon: ImageVector, val domains: Set<String>) {
    LIGHT(R.string.card_light, R.string.card_light_hint, Icons.Lightbulb, setOf("light")),
    SWITCH(R.string.card_switch, R.string.card_switch_hint, Icons.Power, setOf("switch", "input_boolean", "fan", "automation", "siren", "humidifier")),
    THERMOSTAT(R.string.card_thermostat, R.string.card_thermostat_hint, Icons.Thermostat, setOf("climate")),
    READING(R.string.card_reading, R.string.card_reading_hint, Icons.Sensors, setOf("sensor", "binary_sensor")),
    STARTER(R.string.card_starter, R.string.card_starter_hint, Icons.Scene, setOf("scene", "script")),
    MEDIA(R.string.card_media, R.string.card_media_hint, Icons.MusicNote, setOf("media_player")),
    CAMERA(R.string.card_camera, R.string.card_camera_hint, Icons.Videocam, setOf("camera")),
    HEADING(R.string.card_heading, R.string.card_heading_hint, Icons.Title, emptySet()),
    OWN(R.string.card_own, R.string.card_own_hint, Icons.Code, emptySet()),
}

/** The new card goes right after the module [after], into the views that module shows in, or else to the end of the [view] in sight. */
@Composable
fun AddCardScreen(
    graph: AppGraph,
    after: String?,
    view: String?,
    onBack: () -> Unit,
    onWish: (String) -> Unit,
    onAdded: (Block) -> Unit,
    onOwn: (Block) -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val toaster = rememberToaster()
    val catalog by graph.catalog.catalog.collectAsStateWithLifecycle()
    val library by graph.library.library.collectAsStateWithLifecycle()
    var kind by rememberSaveable { mutableStateOf<CardKind?>(null) }
    var naming by rememberSaveable { mutableStateOf<CardKind?>(null) }
    LaunchedEffect(Unit) { graph.catalog.refreshIfOlderThan(1.minutes) }

    fun new(name: String, content: String): Block {
        val place = graph.library.library.value.placeOf(after, view)
        return graph.library.add(BlockKind.MODULE, name, if (place.views.isEmpty()) content else Cards.inViews(content, place.views), place.after)
    }

    // Cards are made for the Malu style: on a dashboard without any stylesheet the first one brings it along.
    fun add(name: String, content: String) {
        if (graph.library.library.value.of(BlockKind.STYLE).isEmpty()) {
            graph.library.update { it.withMaluStyle(Cards.Texts(context)) }
        }
        onAdded(new(name, content))
    }

    val chosen = kind
    if (chosen == null) {
        KindPage(graph, library, catalog, toaster, onBack, onWish, onChoose = { if (it.domains.isEmpty()) naming = it else kind = it })
    } else {
        BackHandler { kind = null }
        DevicePage(
            kind = chosen,
            catalog = catalog,
            toaster = toaster,
            onBack = { kind = null },
            onChoose = { entity -> add(entity.friendlyName, Cards.card(entity, Cards.Texts(context))) },
        )
    }

    naming?.let { option ->
        val own = option == CardKind.OWN
        NameQuestion(
            title = stringResource(option.title),
            confirm = stringResource(R.string.action_create),
            initial = if (own) stringResource(R.string.modules_default_name, library.of(BlockKind.MODULE).size + 1) else "",
            onConfirm = { name ->
                naming = null
                if (own) onOwn(new(name, resources.getString(R.string.modules_starter))) else add(name, Cards.sectionTitle(name))
            },
            onDismiss = { naming = null },
        )
    }
}

@Composable
private fun KindPage(
    graph: AppGraph,
    library: Library,
    catalog: Catalog?,
    toaster: Toaster,
    onBack: () -> Unit,
    onWish: (String) -> Unit,
    onChoose: (CardKind) -> Unit,
) {
    GroupedPage(stringResource(R.string.card_add), onBack, toaster, hint = stringResource(R.string.card_add_hint)) {
        WishField(stringResource(R.string.wish_new), onWish)
        // A dashboard with stylesheets of its own is asked, never changed behind its back.
        if (library.of(BlockKind.STYLE).isNotEmpty() && !MaluStyle.isOn(library)) {
            SettingsGroup { band { MaluStyleRow(graph, library, toaster, state = stringResource(R.string.card_style_missing)) } }
        }
        SettingsGroup {
            for (kind in CardKind.entries) {
                val noDevice = catalog != null && catalog.entities.none { it.domain in kind.domains }
                if (kind.domains.isNotEmpty() && noDevice) continue
                band {
                    BandRow(
                        title = stringResource(kind.title),
                        state = stringResource(kind.hint),
                        glyph = kind.icon,
                        onClick = { onChoose(kind) },
                        modifier = Modifier.testTag("card-${kind.name.lowercase()}"),
                    )
                }
            }
        }
    }
}

@Composable
private fun DevicePage(kind: CardKind, catalog: Catalog?, toaster: Toaster, onBack: () -> Unit, onChoose: (EntityState) -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    val query = rememberTextFieldState()
    val devices = remember(catalog, kind) {
        catalog?.entities.orEmpty().filter { it.domain in kind.domains }.map { it to it.friendlyName.lowercase() }.sortedBy { it.second }
    }
    val typed = query.text.toString()
    val found = remember(devices, typed) {
        val words = typed.lowercase().split(' ').filter { it.isNotBlank() }
        devices.filter { (entity, name) -> words.all { it in name || it in entity.entityId } }.map { it.first }
    }
    ListPage(
        toaster = toaster,
        modifier = Modifier.imePadding(),
        head = {
            PageHeader(stringResource(kind.title), onBack, hint = stringResource(R.string.card_choose_entity))
            Field(
                state = query,
                label = stringResource(R.string.card_search),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                // The list follows each letter, so the search key only makes room for it.
                onKeyboardAction = { keyboard?.hide() },
            )
        },
    ) {
        if (found.isEmpty()) {
            section("none") { NoneFound(offline = catalog == null) }
        } else {
            groupGap()
            itemsIndexed(found, key = { _, entity -> entity.entityId }) { index, entity ->
                LazyBand(index, found.size) {
                    BandRow(
                        title = entity.friendlyName,
                        state = entity.entityId,
                        stateLines = 1,
                        glyph = kind.icon,
                        onClick = { onChoose(entity) },
                    )
                }
            }
        }
    }
}

@Composable
private fun NoneFound(offline: Boolean) {
    Column(Modifier.padding(horizontal = Spacing.inset), verticalArrangement = Arrangement.spacedBy(Spacing.line)) {
        Text(stringResource(if (offline) R.string.status_offline else R.string.card_none_found), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(if (offline) R.string.card_no_catalog_message else R.string.card_none_found_message),
            style = MaterialTheme.typography.bodyMedium,
            color = MaluTheme.palette.inkMuted,
        )
    }
}
