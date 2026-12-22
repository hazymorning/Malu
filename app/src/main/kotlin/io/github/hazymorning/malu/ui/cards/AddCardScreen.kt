package io.github.hazymorning.malu.ui.cards

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.clearText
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
import androidx.compose.ui.Alignment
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
import io.github.hazymorning.malu.content.withMaluStyle
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.BandRow
import io.github.hazymorning.malu.ui.Field
import io.github.hazymorning.malu.ui.GroupedPage
import io.github.hazymorning.malu.ui.LazyBand
import io.github.hazymorning.malu.ui.NameQuestion
import io.github.hazymorning.malu.ui.PageHeader
import io.github.hazymorning.malu.ui.SettingsGroup
import io.github.hazymorning.malu.ui.Toasts
import io.github.hazymorning.malu.ui.blocks.MaluStyleRow
import io.github.hazymorning.malu.ui.groupGap
import io.github.hazymorning.malu.ui.rememberToaster
import io.github.hazymorning.malu.ui.theme.Icons
import io.github.hazymorning.malu.ui.theme.MaluTheme
import kotlin.time.Duration.Companion.minutes

enum class CardKind(val title: Int, val hint: Int, val icon: ImageVector, val domains: Set<String>) {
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

/** The new card goes right after the module [after], into the views that module shows in, or else at the end. */
@Composable
fun AddCardScreen(graph: AppGraph, after: String?, onBack: () -> Unit, onAdded: (Block) -> Unit, onOwn: (Block) -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val toaster = rememberToaster()
    val catalog by graph.catalog.catalog.collectAsStateWithLifecycle()
    val library by graph.library.library.collectAsStateWithLifecycle()
    var kind by rememberSaveable { mutableStateOf<CardKind?>(null) }
    val query = rememberTextFieldState()
    var naming by rememberSaveable { mutableStateOf<CardKind?>(null) }
    val entities = catalog?.entities.orEmpty()
    LaunchedEffect(Unit) { graph.catalog.refreshIfOlderThan(1.minutes) }

    fun inPlace(content: String): String {
        val views = after?.let { library[it] }?.let { Cards.viewsOf(it.content) }.orEmpty()
        return if (views.isEmpty()) content else Cards.inViews(content, views)
    }

    // Cards are made for the Malu style: on a dashboard without any stylesheet the first one brings it along.
    fun add(name: String, content: String) {
        if (graph.library.library.value.of(BlockKind.STYLE).isEmpty()) {
            graph.library.update { it.withMaluStyle(Cards.Texts(context)) }
        }
        onAdded(graph.library.add(BlockKind.MODULE, name, inPlace(content), after))
    }

    fun choose(option: CardKind) {
        if (option == CardKind.HEADING || option == CardKind.OWN) naming = option else kind = option
    }

    BackHandler(enabled = kind != null) {
        kind = null
        query.clearText()
    }

    Box(Modifier.fillMaxSize()) {
        val chosen = kind
        if (chosen == null) {
            val styles = library.of(BlockKind.STYLE)
            // A dashboard with stylesheets of its own is asked, never changed behind its back.
            val asked = styles.isNotEmpty() && !MaluStyle.isOn(library)
            GroupedPage(title = stringResource(R.string.card_add), hint = stringResource(R.string.card_add_hint), onBack = onBack) {
                if (asked) SettingsGroup { band { MaluStyleRow(graph, library, toaster, state = stringResource(R.string.card_style_missing)) } }
                SettingsGroup {
                    CardKind.entries.forEach { option ->
                        val count = entities.count { it.domain in option.domains }
                        if (option.domains.isNotEmpty() && catalog != null && count == 0) return@forEach
                        band {
                            BandRow(
                                title = stringResource(option.title),
                                state = stringResource(option.hint),
                                glyph = option.icon,
                                onClick = { choose(option) },
                                modifier = Modifier.testTag("card-${option.name.lowercase()}"),
                            )
                        }
                    }
                }
            }
        } else {
            val candidates = remember(entities, chosen) {
                entities.filter { it.domain in chosen.domains }.map { it to it.friendlyName.lowercase() }.sortedBy { it.second }
            }
            val typed = query.text.toString()
            val found = remember(candidates, typed) {
                val words = typed.trim().lowercase().split(' ').filter { it.isNotEmpty() }
                candidates.filter { (entity, name) -> words.all { name.contains(it) || entity.entityId.contains(it) } }.map { it.first }
            }
            val keyboard = LocalSoftwareKeyboardController.current
            LazyColumn(
                Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding(),
                contentPadding = PaddingValues(start = Spacing.edge, end = Spacing.edge, bottom = Spacing.foot),
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.section)) {
                        PageHeader(
                            title = stringResource(chosen.title),
                            hint = stringResource(R.string.card_choose_entity),
                            onBack = {
                                kind = null
                                query.clearText()
                            },
                        )
                        Field(
                            state = query,
                            label = stringResource(R.string.card_search),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            // The list follows each letter, so the search key only makes room for it.
                            onKeyboardAction = { keyboard?.hide() },
                        )
                    }
                }
                if (found.isEmpty()) {
                    item {
                        Column {
                            Spacer(Modifier.height(Spacing.section))
                            Column(Modifier.padding(horizontal = Spacing.inset), verticalArrangement = Arrangement.spacedBy(Spacing.line)) {
                                Text(
                                    stringResource(if (catalog == null) R.string.card_no_catalog else R.string.card_none_found),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    stringResource(if (catalog == null) R.string.card_no_catalog_message else R.string.card_none_found_message),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaluTheme.palette.inkMuted,
                                )
                            }
                        }
                    }
                }
                if (found.isNotEmpty()) groupGap()
                itemsIndexed(found, key = { _, entity -> entity.entityId }) { index, entity ->
                    LazyBand(index, found.size) {
                        BandRow(
                            title = entity.friendlyName,
                            state = entity.entityId,
                            stateLines = 1,
                            glyph = chosen.icon,
                            onClick = { add(entity.friendlyName, Cards.card(entity, Cards.Texts(context))) },
                        )
                    }
                }
            }
        }
        Toasts(toaster, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }

    naming?.let { option ->
        NameQuestion(
            title = stringResource(option.title),
            confirm = stringResource(R.string.action_create),
            initial = if (option == CardKind.OWN) stringResource(R.string.modules_default_name, library.of(BlockKind.MODULE).size + 1) else "",
            onConfirm = { text ->
                naming = null
                if (option == CardKind.HEADING) {
                    add(text, Cards.sectionTitle(text))
                } else {
                    val starter = inPlace(resources.getString(R.string.modules_starter))
                    onOwn(graph.library.add(BlockKind.MODULE, text, starter, after))
                }
            },
            onDismiss = { naming = null },
        )
    }
}
