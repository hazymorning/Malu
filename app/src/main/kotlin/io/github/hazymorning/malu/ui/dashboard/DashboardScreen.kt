package io.github.hazymorning.malu.ui.dashboard

import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.appupdate.UpdateMessages
import io.github.hazymorning.malu.content.cards
import io.github.hazymorning.malu.data.BlockKind
import io.github.hazymorning.malu.data.DashboardLook
import io.github.hazymorning.malu.data.Library
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.PageFrame
import io.github.hazymorning.malu.ui.PageTrouble
import io.github.hazymorning.malu.ui.RenameQuestion
import io.github.hazymorning.malu.ui.Route
import io.github.hazymorning.malu.ui.StartNotices
import io.github.hazymorning.malu.ui.StateMessage
import io.github.hazymorning.malu.ui.Toaster
import io.github.hazymorning.malu.ui.Toasts
import io.github.hazymorning.malu.ui.rememberPageHost
import io.github.hazymorning.malu.ui.rememberProblemText
import io.github.hazymorning.malu.ui.rememberToaster
import io.github.hazymorning.malu.ui.theme.Appearing
import io.github.hazymorning.malu.ui.theme.Icons
import io.github.hazymorning.malu.ui.theme.MaluTheme
import io.github.hazymorning.malu.ui.theme.Motion
import io.github.hazymorning.malu.ui.theme.SettingsTheme
import io.github.hazymorning.malu.web.EntityRefs
import io.github.hazymorning.malu.web.Insets
import io.github.hazymorning.malu.web.PageBuilder
import io.github.hazymorning.malu.web.PageFonts
import io.github.hazymorning.malu.web.PageHost
import io.github.hazymorning.malu.web.PageProblem
import io.github.hazymorning.malu.web.openLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * [covered]: another screen is over the dashboard or on its way. [hidden]: it has come all the way. A hidden page is
 * not paused, as it would let go of what it has drawn and come back blank for a moment.
 */
@Composable
fun DashboardScreen(
    graph: AppGraph,
    covered: Boolean,
    hidden: Boolean,
    editing: Boolean,
    onEditingChange: (Boolean) -> Unit,
    focus: String?,
    onFocused: () -> Unit,
    onNavigate: (Route) -> Unit,
    opening: () -> Boolean,
    onShown: () -> Unit,
    onBackground: (Int?) -> Unit,
) {
    val view = LocalView.current
    val toaster = rememberToaster()
    val library by graph.library.library.collectAsStateWithLifecycle()
    val loaded by graph.ready.collectAsStateWithLifecycle()
    val settings by graph.settings.settings.collectAsStateWithLifecycle()
    if (!covered) {
        UpdateMessages(graph, toaster.state)
        StartNotices(graph, toaster, onEdit = { onEditingChange(true) })
    }

    val page = remember { PageState(view) }
    val cards = rememberCardEditState(graph.library, toaster)
    val host = rememberDashboardHost(
        graph, page, cards, toaster, covered, opening, onShown,
        onSettings = { if (!editing && !covered) onNavigate(Route.Settings) },
    )
    val trouble = host.trouble.collectAsStateWithLifecycle().value
    val empty = loaded && library.cards().isEmpty()
    // Without a page, or with no card for it to draw, the screen shows as it is.
    LaunchedEffect(trouble != null, empty) { if (trouble != null || empty) onShown() }
    val look = settings.dashboardLook(isSystemInDarkTheme())
    LaunchedEffect(look?.page) { onBackground(look?.page) }

    // Until the page tells, one that names the settings element is taken to have its own.
    val namesSettings = remember(library) { library.namesSettings() }
    val ownSettings = page.ownSettings ?: namesSettings
    var editBar by remember { mutableStateOf(Spacing.editRoom) }
    val insets by rememberPageInsets()
    val addRoom = Spacing.editRoom.value.roundToInt()
    val settingsRoom = Spacing.settingsRoom.value.roundToInt()
    val pageInsets = when {
        editing -> insets.copy(top = insets.top + ceil(editBar.value).toInt(), bottom = insets.bottom + addRoom)
        !ownSettings -> insets.copy(bottom = insets.bottom + settingsRoom, room = settingsRoom)
        else -> insets
    }
    ShowLibrary(graph, host, page, library, settings.dashboardFont, pageInsets, covered)

    val card = cards.chosen?.let { library[it] }
    LaunchedEffect(editing) { if (!editing) cards.end() }
    LaunchedEffect(focus, covered) {
        if (focus == null || covered) return@LaunchedEffect
        cards.added(focus)
        onFocused()
    }
    LaunchedEffect(editing, card?.id, cards.marked) { host.setEditing(editing, card?.id ?: cards.marked) }
    BackHandler(enabled = editing && !covered) { onEditingChange(false) }
    BackHandler(enabled = page.away && !covered) { host.back() }
    BackHandler(enabled = page.popups && !editing && !covered) { host.closePopups() }

    val (connectionProblem, problemLasts) = rememberConnectionProblem(graph)
    val atStart = page.drawn && !hidden && !empty && !covered && !editing && !page.popups && !page.away && !page.scrolled &&
        !problemLasts && !insets.keyboard && toaster.state.currentSnackbarData == null && !opening()
    KeepStartPicture(graph.startPicture, host, page.key, atStart)

    val unreadable by graph.library.loadFailed.collectAsStateWithLifecycle()
    val editable = editing && !covered
    Box(Modifier.fillMaxSize()) {
        if (trouble == null) {
            val description = stringResource(R.string.dashboard_description)
            val background = look?.page ?: MaluTheme.palette.canvas.toArgb()
            // The page takes its new height once, not anew for every frame of the keyboard's way.
            val room = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.imeAnimationTarget)
            PageFrame(host, room.semantics { contentDescription = description }) {
                it.visibility = if (hidden || empty) View.INVISIBLE else View.VISIBLE
                it.setBackgroundColor(background)
            }
        }
        if (trouble != null || empty) PageReplacement(graph, host, trouble, unreadable, toaster, onNavigate)
        // What the app puts over the page takes on the page's look.
        SettingsTheme(look) {
            Appearing(
                visible = trouble == null && !hidden && !editing && !page.popups && if (empty) !unreadable else !ownSettings,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = Spacing.float),
            ) {
                SettingsButton(onClick = { onNavigate(Route.Settings) })
            }
            Appearing(
                visible = problemLasts && trouble == null && !covered && !editing,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = Spacing.edge, vertical = Spacing.float),
            ) {
                ConnectionHint(connectionProblem, onRetry = { graph.connection.retry() }, onNavigate)
            }
            Appearing(editable, Modifier.align(Alignment.TopCenter), from = -0.5f) {
                EditBar(onHeight = { editBar = it }, onDone = { onEditingChange(false) })
            }
            Appearing(editable, Modifier.align(Alignment.BottomCenter), from = 0.5f) {
                AnimatedContent(page.dragging, transitionSpec = { Motion.show() togetherWith Motion.hide() }) { held ->
                    if (held) BinBar(page.overBin) else AddBar(onAdd = { onNavigate(Route.AddCard()) })
                }
            }
            Toasts(
                toaster,
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .then(if (editing) Modifier.padding(bottom = Spacing.editRoom) else Modifier),
            )
            if (editable && card != null) {
                val catalog by graph.catalog.catalog.collectAsStateWithLifecycle()
                ModuleSheet(
                    block = card,
                    uses = remember(card.content, catalog) { EntityRefs.namesInModule(card.content, catalog) },
                    leads = cards.leadsOf(card),
                    onLead = { index ->
                        cards.close()
                        host.openLead(card.id, index)
                    },
                    actions = cards.actionsFor(card, onNavigate),
                    onDismiss = cards::close,
                )
            }
            cards.renaming?.let { library[it] }?.let { block ->
                RenameQuestion(graph.library, block, onDone = { cards.renaming = null })
            }
        }
    }
}

@Composable
private fun PageReplacement(
    graph: AppGraph,
    host: PageHost,
    trouble: PageHost.Trouble?,
    unreadable: Boolean,
    toaster: Toaster,
    onNavigate: (Route) -> Unit,
) {
    val context = LocalContext.current
    val building by graph.onboarding.buildingExamples.collectAsStateWithLifecycle()
    val settings = stringResource(R.string.settings_title) to { onNavigate(Route.Settings) }
    when {
        trouble != null -> PageTrouble(host, trouble, onUpdate = {
            if (!context.openLink(WEBVIEW_IN_STORE.toUri()) && !context.openLink(WEBVIEW_ON_WEB.toUri())) {
                toaster.say(R.string.problem_link, WEBVIEW_ON_WEB)
            }
        }, secondary = settings)
        unreadable -> StateMessage(
            title = stringResource(R.string.library_unreadable),
            message = stringResource(R.string.library_unreadable_message),
            icon = Icons.Warning,
            action = settings,
            secondary = stringResource(R.string.action_dismiss) to graph.library::dismissLoadFailure,
        )
        else -> DashboardEmpty(
            building = building,
            onAdd = { onNavigate(Route.AddCard()) },
            onLoad = graph.onboarding::loadExamples,
            modifier = Modifier.navigationBarsPadding().padding(bottom = Spacing.settingsRoom),
        )
    }
}

@Composable
private fun rememberDashboardHost(
    graph: AppGraph,
    page: PageState,
    cards: CardEditState,
    toaster: Toaster,
    covered: Boolean,
    opening: () -> Boolean,
    onShown: () -> Unit,
    onSettings: () -> Unit,
): PageHost {
    val describe = rememberProblemText()
    val currentlyCovered by rememberUpdatedState(covered)
    val currentOpening by rememberUpdatedState(opening)
    val shown by rememberUpdatedState(onShown)
    val settings by rememberUpdatedState(onSettings)
    val listener = remember {
        object : PageHost.Listener by page {
            override fun opening(): Boolean = currentOpening()

            override fun covered(): Boolean = currentlyCovered

            override fun onDrawn() {
                page.onDrawn()
                shown()
            }

            override fun onProblem(problem: PageProblem) = toaster.problem(describe(problem))

            override fun onModule(id: String, leads: List<String>) = cards.choose(id, leads)

            override fun onOrder(ids: List<String>) = graph.library.reorder(BlockKind.MODULE, ids)

            override fun onRemove(id: String) {
                if (graph.library.library.value[id]?.kind == BlockKind.MODULE) cards.remove(id)
            }

            override fun onSettings() = settings()

            override fun onLook(look: DashboardLook?, dark: Boolean) = graph.settings.update { it.withDashboardLook(look, dark) }
        }
    }
    val host = rememberPageHost(graph, listener)
    // Pausing the timers of one WebView pauses those of all, so a host that goes leaves them running.
    DisposableEffect(host) {
        onDispose { host.webView?.resumeTimers() }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { host.webView?.pauseTimers() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { host.webView?.resumeTimers() }
    return host
}

@Composable
private fun ShowLibrary(
    graph: AppGraph,
    host: PageHost,
    page: PageState,
    library: Library,
    font: String?,
    insets: Insets,
    covered: Boolean,
) {
    val loaded by graph.ready.collectAsStateWithLifecycle()
    val fonts by graph.fonts.fonts.collectAsStateWithLifecycle()
    val language = LocalConfiguration.current.locales[0].toLanguageTag()
    val currentlyCovered by rememberUpdatedState(covered)
    val currentInsets by rememberUpdatedState(insets)
    LaunchedEffect(library, language, loaded, fonts, font) {
        if (!loaded) return@LaunchedEffect
        // While another screen covers a dashboard with cards, as the editor does, a rebuild waits for the changes to
        // pause, so that a run of them loads the page once; the dashboard showing again ends the wait.
        if (page.cards) withTimeoutOrNull(COVERED_REBUILD_WAIT) { snapshotFlow { currentlyCovered }.first { !it } }
        val snapshot = graph.entities.snapshot.value
        val room = currentInsets
        val next = withContext(Dispatchers.Default) { PageBuilder.dashboard(library, snapshot, room, language, PageFonts(fonts, font)) }
        if (host.show(next)) page.drawn = false
        page.cards = library.cards().isNotEmpty()
        page.key = withContext(Dispatchers.Default) { next.key }.also(graph.startPicture::keepOnly)
    }
    LaunchedEffect(insets) { host.setInsets(insets) }
}

private fun Library.namesSettings(): Boolean =
    listOf(BlockKind.MODULE, BlockKind.SCRIPT).any { kind -> enabled(kind).any { SETTINGS_MARK in it.content } }

private const val SETTINGS_MARK = "malu-settings"
private const val WEBVIEW_IN_STORE = "market://details?id=com.google.android.webview"
private const val WEBVIEW_ON_WEB = "https://play.google.com/store/apps/details?id=com.google.android.webview"
private const val COVERED_REBUILD_WAIT = 750L
