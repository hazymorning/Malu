package io.github.hazymorning.malu.ui.cards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.content.Cards
import io.github.hazymorning.malu.content.MaluStyle
import io.github.hazymorning.malu.content.placeOf
import io.github.hazymorning.malu.content.withMaluStyle
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.LibraryStore
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.AiButton
import io.github.hazymorning.malu.ui.Asking
import io.github.hazymorning.malu.ui.GroupTitle
import io.github.hazymorning.malu.ui.MaluSheet
import io.github.hazymorning.malu.ui.MaluStyleRow
import io.github.hazymorning.malu.ui.NameQuestion
import io.github.hazymorning.malu.ui.SettingsGroup
import io.github.hazymorning.malu.ui.SheetTitle
import io.github.hazymorning.malu.ui.Tile
import io.github.hazymorning.malu.ui.TileGrid
import io.github.hazymorning.malu.ui.Toaster
import io.github.hazymorning.malu.ui.WishSheet
import kotlin.time.Duration.Companion.minutes

private enum class AddStep { CHOOSE, WISH, HEADING, OWN }

/** Adds what the user describes to their AI, or a card for one of their devices, which [onDevice] lets them choose. */
@Composable
internal fun AddCard(
    graph: AppGraph,
    toaster: Toaster,
    after: String?,
    view: String?,
    onWish: (String) -> Unit,
    onDevice: (CardKind) -> Unit,
    onAdded: (Block) -> Unit,
    onOwn: (Block) -> Unit,
    onDismiss: () -> Unit,
) {
    val texts = Cards.Texts(LocalContext.current)
    val resources = LocalResources.current
    val library by graph.library.library.collectAsStateWithLifecycle()
    var step by rememberSaveable { mutableStateOf(AddStep.CHOOSE) }
    when (step) {
        AddStep.CHOOSE -> AddSheet(
            graph,
            toaster,
            onWish = { step = AddStep.WISH },
            onKind = { kind ->
                when (kind) {
                    CardKind.HEADING -> step = AddStep.HEADING
                    CardKind.OWN -> step = AddStep.OWN
                    else -> onDevice(kind)
                }
            },
            onDismiss = onDismiss,
        )
        AddStep.WISH -> WishSheet(graph.ai, Asking.ADD, onWish, onDismiss)
        AddStep.HEADING -> NameQuestion(
            title = stringResource(R.string.card_heading),
            confirm = stringResource(R.string.action_create),
            initial = "",
            onConfirm = { name -> onAdded(graph.library.addCard(name, Cards.sectionTitle(name), texts, after, view)) },
            onDismiss = onDismiss,
        )
        AddStep.OWN -> NameQuestion(
            title = stringResource(R.string.card_own),
            confirm = stringResource(R.string.action_create),
            initial = stringResource(R.string.modules_default_name, library.of(BlockKind.MODULE).size + 1),
            onConfirm = { name -> onOwn(graph.library.add(name, resources.getString(R.string.modules_starter), after, view)) },
            onDismiss = onDismiss,
        )
    }
}

@Composable
private fun AddSheet(graph: AppGraph, toaster: Toaster, onWish: () -> Unit, onKind: (CardKind) -> Unit, onDismiss: () -> Unit) {
    val catalog by graph.catalog.catalog.collectAsStateWithLifecycle()
    val library by graph.library.library.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { graph.catalog.refreshIfOlderThan(1.minutes) }
    // What the home has no device for would only lead to an empty list.
    val kinds = CardKind.entries.filter { kind -> kind.domains.isEmpty() || catalog?.entities?.any { it.domain in kind.domains } != false }
    MaluSheet(onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.section)) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.action)) {
                SheetTitle(stringResource(R.string.edit_add))
                AiButton(R.string.wish_create, onWish, Modifier.fillMaxWidth().padding(horizontal = Spacing.inset))
            }
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.heading)) {
                GroupTitle(stringResource(R.string.card_templates))
                TileGrid(kinds.map { it.tile(onKind) }, Modifier.padding(horizontal = Spacing.inset))
            }
            // A dashboard with stylesheets of its own is asked, never changed behind its back.
            if (library.of(BlockKind.STYLE).isNotEmpty() && !MaluStyle.isOn(library)) {
                SettingsGroup(Modifier.padding(horizontal = Spacing.inset)) {
                    band { MaluStyleRow(graph, library, toaster, state = stringResource(R.string.card_style_missing)) }
                }
            }
        }
    }
}

@Composable
private fun CardKind.tile(onKind: (CardKind) -> Unit) =
    Tile(stringResource(title), "card-${name.lowercase()}", { Icon(icon, contentDescription = null) }, onClick = { onKind(this) })

/** A new card right after the module [after], in the views that one shows in, or else at the end of the [view] in sight. */
private fun LibraryStore.add(name: String, content: String, after: String?, view: String?): Block {
    val place = library.value.placeOf(after, view)
    return add(BlockKind.MODULE, name, if (place.views.isEmpty()) content else Cards.inViews(content, place.views), place.after)
}

/** Cards are made for the Malu style: on a dashboard without any stylesheet the first one brings it along. */
internal fun LibraryStore.addCard(name: String, content: String, texts: Cards.Texts, after: String?, view: String?): Block {
    if (library.value.of(BlockKind.STYLE).isEmpty()) update { it.withMaluStyle(texts) }
    return add(name, content, after, view)
}
