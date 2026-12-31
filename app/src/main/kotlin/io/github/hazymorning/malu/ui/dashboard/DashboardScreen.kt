package io.github.hazymorning.malu.ui.dashboard

import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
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
import io.github.hazymorning.malu.data.Wish
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.Asking
import io.github.hazymorning.malu.ui.PageFrame
import io.github.hazymorning.malu.ui.PageHostEffect
import io.github.hazymorning.malu.ui.PageTrouble
import io.github.hazymorning.malu.ui.RenameQuestion
import io.github.hazymorning.malu.ui.Route
import io.github.hazymorning.malu.ui.StartNotices
import io.github.hazymorning.malu.ui.StateMessage
import io.github.hazymorning.malu.ui.Toaster
import io.github.hazymorning.malu.ui.Toasts
import io.github.hazymorning.malu.ui.WishSheet
import io.github.hazymorning.malu.ui.cards.AddCard
import io.github.hazymorning.malu.ui.rememberProblemText
import io.github.hazymorning.malu.ui.rememberToaster
import io.github.hazymorning.malu.ui.theme.Appearing
import io.github.hazymorning.malu.ui.theme.Icons
import io.github.hazymorning.malu.ui.theme.MaluTheme
import io.github.hazymorning.malu.ui.theme.SettingsTheme
import io.github.hazymorning.malu.web.EntityRefs
import io.github.hazymorning.malu.web.PageHost
import io.github.hazymorning.malu.web.PageProblem
import io.github.hazymorning.malu.web.openLink
import kotlinx.coroutines.delay
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.minutes

/**
 * [covered]: another screen is over the dashboard or on its way. [hidden]: it has come all the way. A hidden page is
 * not paused, as it would let go of what it has drawn and come back blank for a moment.
 */
@Composable
internal fun DashboardScreen(
    graph: AppGraph,
    dashboard: () -> DashboardPage,
    covered: Boolean,
    hidden: Boolean,
    editing: Boolean,
    onEditingChange: (Boolean) -> Unit,
    focus: String?,
    onFocused: () -> Unit,
    wished: Wish?,
    onWished: () -> Unit,
    onNavigate: (Route) -> Unit,
    onShown: () -> Unit,
    onBackground: (top: Int?, bottom: Int?) -> Unit,
) {
    val view = LocalView.current
    val toaster = rememberToaster()
    val library by graph.library.library.collectAsStateWithLifecycle()
    val wish by graph.wishes.wish.collectAsStateWithLifecycle()
    val catalog by graph.catalog.catalog.collectAsStateWithLifecycle()
    val loaded by graph.ready.collectAsStateWithLifecycle()
    val settings by graph.settings.settings.collectAsStateWithLifecycle()
    if (!covered) {
        UpdateMessages(graph, toaster.state)
        StartNotices(graph, toaster, onEdit = { onEditingChange(true) })
    }

    val page = remember { PageState(view) }
    val cards = rememberCardEditState(graph.library, toaster)
    val wishes = rememberWishState(graph, toaster)
    val current = rememberDashboardPage(
        graph, dashboard, page, cards, wishes, toaster, covered, editing, onShown,
        onSettings = { if (!editing && !covered) onNavigate(Route.Settings) },
    )
    val host = current.host
    val trouble = host.trouble.collectAsStateWithLifecycle().value
    val preview by current.preview.collectAsStateWithLifecycle()
    val shown = preview?.library ?: library
    val empty = loaded && shown.cards().isEmpty()
    // Without a page, or with no card for it to draw, the screen shows as it is.
    LaunchedEffect(trouble != null, empty) { if (trouble != null || empty) onShown() }
    val dark = isSystemInDarkTheme()
    val look = page.look?.takeIf { it.dark == dark } ?: settings.dashboardLook(dark)

    // Until the page tells, one that names the settings element is taken to have its own.
    val namesSettings = remember(shown) { shown.namesSettings() }
    val ownSettings = page.ownSettings ?: namesSettings
    val wishing = wish != null && !editing
    val toolsShow = editing || wishing
    // The page lies behind the phone's bars as well.
    LaunchedEffect(look, toolsShow) { onBackground(look?.top, if (toolsShow) look?.page else look?.top) }
    var toolRoom by remember { mutableStateOf(Spacing.toolRoom) }
    val insets by rememberPageInsets()
    val barRoom = ceil(toolRoom.value).toInt()
    val settingsRoom = Spacing.settingsRoom.value.roundToInt()
    val pageInsets = when {
        editing -> insets.copy(bottom = insets.bottom + barRoom)
        wishing -> insets.copy(bottom = insets.bottom + barRoom, room = barRoom)
        !ownSettings -> insets.copy(bottom = insets.bottom + settingsRoom, room = settingsRoom)
        else -> insets
    }
    LaunchedEffect(pageInsets, loaded) { if (loaded) host.setInsets(pageInsets) }
    // The app's button for the settings and the question about a preview come with the page, and without one that does not get ready.
    val waited = remember(wish?.answer) { mutableStateOf(false) }
    LaunchedEffect(waited) {
        delay(PAGE_LIMIT)
        waited.value = true
    }

    val card = cards.chosen?.let { library[it] }
    var adding by rememberSaveable { mutableStateOf(false) }
    var asking by rememberSaveable { mutableStateOf<Asking?>(null) }
    val close = {
        adding = false
        asking = null
        cards.close()
    }
    LaunchedEffect(editing) { if (!editing) cards.end() }
    LaunchedEffect(focus, covered) {
        if (focus == null || covered) return@LaunchedEffect
        cards.added(focus)
        onFocused()
    }
    LaunchedEffect(editing, card?.id, cards.marked) { host.setEditing(editing, card?.id ?: cards.marked) }
    LaunchedEffect(wished) {
        if (wished == null) return@LaunchedEffect
        // Made on another screen, it is about the view that the user left for that one.
        wishes.send(if (wished.view == null) wished.copy(view = page.viewName) else wished)
        onWished()
    }
    LookForAnswer(wishes, wish, covered)
    LaunchedEffect(preview, catalog) { wishes.check(preview, library, catalog) }
    LaunchedEffect(trouble) { if (trouble == PageHost.Trouble.STOPPING && preview != null) wishes.reportStopping() }
    // What the AI is told of the home, and what its answer is checked with.
    LaunchedEffect(editing, empty, preview != null) { if (editing || empty || preview != null) graph.catalog.refreshIfOlderThan(1.minutes) }
    val send = { about: Wish.About, text: String ->
        close()
        onEditingChange(false)
        wishes.send(Wish(text, about, page.viewName, editing = editing))
    }
    // Who was editing goes on from there, with the card that has changed in sight.
    val settle = { settled: Wish, changed: String? ->
        if (settled.editing) {
            cards.mark(changed)
            onEditingChange(true)
        }
    }
    BackHandler(enabled = editing && !covered) { onEditingChange(false) }
    BackHandler(enabled = page.away && !covered) { host.back() }
    BackHandler(enabled = page.popups && !editing && !covered) { host.closePopups() }

    val (connectionProblem, problemLasts) = rememberConnectionProblem(graph)
    val atStart = page.drawn && !hidden && !empty && !covered && !editing && !wishing && !page.popups && !page.away && !page.scrolled &&
        !problemLasts && !insets.keyboard && toaster.state.currentSnackbarData == null
    KeepStartPicture(graph.startPicture, host, current.key.collectAsStateWithLifecycle().value, atStart)
    val unreadable by graph.library.loadFailed.collectAsStateWithLifecycle()
    val editable = editing && !covered
    val picked = graph.ai.isPicked()
    Box(Modifier.fillMaxSize()) {
        if (trouble == null) {
            val description = stringResource(R.string.dashboard_description)
            val background = look?.top ?: MaluTheme.palette.canvas.toArgb()
            // The page takes its new height once, not anew for every frame of the keyboard's way.
            val room = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.imeAnimationTarget)
            PageFrame(host, room.semantics { contentDescription = description }) {
                it.visibility = if (hidden || empty) View.INVISIBLE else View.VISIBLE
                it.setBackgroundColor(background)
            }
        }
        if (trouble != null || empty) {
            PageReplacement(
                graph, host, trouble, unreadable, toaster,
                below = if (toolsShow) toolRoom else Spacing.settingsRoom,
                onWish = { asking = Asking.START },
                onAdd = { adding = true },
                onNavigate,
            )
        }
        // What the app puts over the page takes on the page's look.
        SettingsTheme(look) {
            Appearing(
                visible = trouble == null && !hidden && !editing && !wishing && !page.popups &&
                    if (empty) !unreadable else !ownSettings && (page.ownSettings != null || waited.value),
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
            Appearing(editable, Modifier.align(Alignment.BottomCenter), from = 0.5f) {
                EditBar(
                    page.dragging,
                    page.overBin,
                    onHeight = { toolRoom = it },
                    onAdd = { adding = true },
                    onLook = { asking = Asking.LOOK },
                    onDone = { onEditingChange(false) },
                )
            }
            // The bar leaves with what it was about still in it, and asks about an answer as soon as that is in sight.
            val inSight = waited.value || trouble != null || page.drawn && preview?.wish == wish
            val asked = lastOf(wish?.takeIf { it.answer == null || inSight })
            val answered = lastOf(preview?.takeIf { it.wish == asked })
            val drop = { dropped: Wish -> wishes.drop(dropped, onReturn = { onEditingChange(false) }) }
            Appearing(wishing && asked != null && !covered && !page.popups, Modifier.align(Alignment.BottomCenter), from = 0.5f) {
                if (asked?.answer == null) {
                    WaitingBar(
                        picked,
                        onHeight = { toolRoom = it },
                        onCancel = { if (asked != null && drop(asked)) settle(asked, null) },
                        onOther = { asked?.let { wishes.send(it, elsewhere = true) } },
                        onChat = { asked?.let(wishes::openChat) },
                    )
                } else {
                    PreviewBar(
                        picked,
                        onHeight = { toolRoom = it },
                        replacesAll = answered?.replacesAll == true,
                        troubled = wishes.troubles.isNotEmpty(),
                        onChat = { wishes.openChat(asked) },
                        onDrop = { if (drop(asked)) settle(asked, null) },
                        onKeep = { if (wishes.keep(asked)) settle(asked, answered?.shows) },
                    )
                }
            }
            val bars = WindowInsets.navigationBars
            Toasts(toaster, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(if (toolsShow) bars.add(WindowInsets(bottom = toolRoom)) else bars))
            when {
                covered -> Unit
                adding -> AddCard(
                    graph,
                    toaster,
                    after = card?.id,
                    view = page.viewName,
                    onWish = { send(Wish.About.NewCard(card?.id), it) },
                    onDevice = { kind ->
                        close()
                        onNavigate(Route.AddCard(kind, card?.id, page.viewName))
                    },
                    onAdded = { added ->
                        close()
                        onEditingChange(true)
                        cards.added(added.id)
                    },
                    onOwn = { own ->
                        close()
                        onNavigate(Route.Editor(own.id))
                    },
                    onDismiss = close,
                )
                asking == Asking.CHANGE && card != null ->
                    WishSheet(graph.ai, Asking.CHANGE, onWish = { send(Wish.About.Card(card.id), it) }, onDismiss = close, called = card.name)
                else -> asking?.let { WishSheet(graph.ai, it, onWish = { text -> send(Wish.About.Dashboard(), text) }, onDismiss = close) }
            }
            if (editable && card != null && !adding && asking == null) {
                CardSheet(
                    card,
                    library,
                    uses = remember(card.content, catalog) { EntityRefs.namesInModule(card.content, catalog, most = MOST_NAMED) },
                    leads = cards.leadsOf(card),
                    onLead = { index ->
                        close()
                        host.openLead(card.id, index)
                    },
                    onWish = { asking = Asking.CHANGE },
                    cards,
                    onCode = {
                        close()
                        onNavigate(Route.Editor(card.id))
                    },
                    onAdd = { adding = true },
                    onDismiss = close,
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
    below: Dp,
    onWish: () -> Unit,
    onAdd: () -> Unit,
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
            onWish = onWish,
            onAdd = onAdd,
            onLoad = graph.onboarding::loadExamples,
            modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars.add(WindowInsets(bottom = below))),
        )
    }
}

@Composable
private fun rememberDashboardPage(
    graph: AppGraph,
    dashboard: () -> DashboardPage,
    page: PageState,
    cards: CardEditState,
    wishes: WishState,
    toaster: Toaster,
    covered: Boolean,
    editing: Boolean,
    onShown: () -> Unit,
    onSettings: () -> Unit,
): DashboardPage {
    val describe = rememberProblemText()
    val shown by rememberUpdatedState(onShown)
    val settings by rememberUpdatedState(onSettings)
    val current = remember { dashboard() }
    SideEffect {
        current.covered.value = covered
        current.editing.value = editing
    }
    val listener = remember {
        object : PageHost.Listener by page {
            override fun covered(): Boolean = current.covered.value

            override fun onDrawn() {
                page.onDrawn()
                shown()
            }

            // What fails in a preview is for the AI that wrote it, other than a tap that a preview does not carry out.
            override fun onProblem(problem: PageProblem) =
                if (current.preview.value == null || problem.code == PREVIEW_ONLY) toaster.problem(describe(problem)) else wishes.report(problem)

            override fun onModule(id: String, leads: List<String>) = cards.choose(id, leads)

            override fun onOrder(ids: List<String>) = graph.library.reorder(BlockKind.MODULE, ids)

            override fun onRemove(id: String) {
                if (graph.library.library.value[id]?.kind == BlockKind.MODULE) cards.remove(id)
            }

            override fun onSettings() = settings()

            // The next start opens with the first view, as it is without a preview.
            override fun onLook(look: DashboardLook?, dark: Boolean) {
                page.onLook(look, dark)
                if (!page.away && current.preview.value == null) graph.settings.update { it.withDashboardLook(look, dark) }
            }
        }
    }
    val host = current.host
    PageHostEffect(host, listener)
    // Pausing the timers of one WebView pauses those of all, so a host that goes leaves them running.
    DisposableEffect(host) {
        onDispose { host.webView?.resumeTimers() }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { host.webView?.pauseTimers() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { host.webView?.resumeTimers() }
    return current
}

private fun Library.namesSettings(): Boolean =
    listOf(BlockKind.MODULE, BlockKind.SCRIPT).any { kind -> enabled(kind).any { SETTINGS_MARK in it.content } }

/** This value, or what it was before it went. */
@Composable
private fun <T : Any> lastOf(value: T?): T? {
    val last = remember { mutableStateOf(value) }
    if (value != null) last.value = value
    return last.value
}

private const val SETTINGS_MARK = "malu-settings"
private const val PREVIEW_ONLY = "preview"
private const val PAGE_LIMIT = 3_000L
private const val MOST_NAMED = 3
private const val WEBVIEW_IN_STORE = "market://details?id=com.google.android.webview"
private const val WEBVIEW_ON_WEB = "https://play.google.com/store/apps/details?id=com.google.android.webview"
