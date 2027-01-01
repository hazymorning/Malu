package io.github.hazymorning.malu.ui.cards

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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.content.Cards
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.BandRow
import io.github.hazymorning.malu.ui.Field
import io.github.hazymorning.malu.ui.LazyBand
import io.github.hazymorning.malu.ui.ListPage
import io.github.hazymorning.malu.ui.PageHeader
import io.github.hazymorning.malu.ui.groupGap
import io.github.hazymorning.malu.ui.rememberToaster
import io.github.hazymorning.malu.ui.section
import io.github.hazymorning.malu.ui.theme.MaluTheme
import kotlin.time.Duration.Companion.minutes

/** The devices that a card of [kind] can be made for. */
@Composable
fun AddCardScreen(graph: AppGraph, kind: CardKind, after: String?, view: String?, onBack: () -> Unit, onAdded: (Block) -> Unit) {
    val texts = Cards.Texts(LocalContext.current)
    val toaster = rememberToaster()
    val catalog by graph.catalog.catalog.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { graph.catalog.refreshIfOlderThan(1.minutes) }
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
                        onClick = { onAdded(graph.library.addCard(entity.friendlyName, Cards.card(entity, texts), texts, after, view)) },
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
