package io.github.hazymorning.malu.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.Setup
import io.github.hazymorning.malu.content.cards
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.design.Sizes
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.blocks.BlocksScreen
import io.github.hazymorning.malu.ui.cards.AddCardScreen
import io.github.hazymorning.malu.ui.dashboard.DashboardScreen
import io.github.hazymorning.malu.ui.editor.EditorScreen
import io.github.hazymorning.malu.ui.onboarding.LoginScreen
import io.github.hazymorning.malu.ui.onboarding.SetupScreen
import io.github.hazymorning.malu.ui.onboarding.WelcomeScreen
import io.github.hazymorning.malu.ui.settings.BackupScreen
import io.github.hazymorning.malu.ui.settings.ConnectionScreen
import io.github.hazymorning.malu.ui.settings.FontsScreen
import io.github.hazymorning.malu.ui.settings.LeaveGuard
import io.github.hazymorning.malu.ui.settings.LicencesScreen
import io.github.hazymorning.malu.ui.settings.LocalLeaveGuard
import io.github.hazymorning.malu.ui.settings.SettingsPanes
import io.github.hazymorning.malu.ui.settings.SettingsScreen
import io.github.hazymorning.malu.ui.settings.besideList
import io.github.hazymorning.malu.ui.settings.pageBeside
import io.github.hazymorning.malu.ui.theme.Icons
import io.github.hazymorning.malu.ui.theme.MaluTheme
import io.github.hazymorning.malu.ui.theme.Motion
import io.github.hazymorning.malu.ui.theme.SettingsTheme
import io.github.hazymorning.malu.ui.theme.rememberSettingsPalette
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The app's screens. [settingsAsked] holds an open request for the settings, which the screens of a signed-in account
 * take; [onShown] is called whenever what the user sees has been drawn, first of all at the start.
 */
@Composable
fun MaluUi(
    graph: AppGraph,
    settingsAsked: MutableStateFlow<Boolean>,
    opening: () -> Boolean,
    onShown: () -> Unit,
    onDashboardBackground: (Int?) -> Unit,
    onDashboardVisible: (Boolean) -> Unit,
    onScreenBackground: (Int?) -> Unit,
) {
    val signedIn by graph.signedIn.collectAsStateWithLifecycle()
    Surface(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }, color = MaluTheme.palette.canvas) {
        // Each side keeps its state to itself, so nothing an account leaves open, such as a typed address, reaches the next.
        if (signedIn) {
            SignedIn(graph, settingsAsked, opening, onShown, onDashboardBackground, onDashboardVisible, onScreenBackground)
        } else {
            SignedOut(graph, onShown, onDashboardVisible, onScreenBackground)
        }
    }
}

@Composable
private fun SignedOut(graph: AppGraph, onShown: () -> Unit, onDashboardVisible: (Boolean) -> Unit, onScreenBackground: (Int?) -> Unit) {
    // The server whose login shows over the welcome.
    var server by rememberSaveable { mutableStateOf<String?>(null) }
    val screens = rememberSaveableStateHolder()
    LaunchedEffect(Unit) {
        onDashboardVisible(false)
        onScreenBackground(null)
        onShown()
    }
    val back = {
        server?.let { screens.removeState(it) }
        server = null
    }
    BackHandler(enabled = server != null, onBack = back)
    AnimatedContent(server, transitionSpec = { fade() }) { url ->
        screens.SaveableStateProvider(url ?: WELCOME) {
            ReadingColumn {
                if (url == null) {
                    WelcomeScreen(graph, onServer = { server = it })
                } else {
                    LoginScreen(graph, url, onBack = back, onSignedIn = {})
                }
            }
        }
    }
}

/** The dashboard stays alive under the other screens, so coming back to it is instant and keeps open popups. */
@Composable
private fun SignedIn(
    graph: AppGraph,
    settingsAsked: MutableStateFlow<Boolean>,
    opening: () -> Boolean,
    onShown: () -> Unit,
    onDashboardBackground: (Int?) -> Unit,
    onDashboardVisible: (Boolean) -> Unit,
    onScreenBackground: (Int?) -> Unit,
) {
    val setup by graph.onboarding.setup.collectAsStateWithLifecycle()
    val saveFailed by graph.library.saveFailed.collectAsStateWithLifecycle()
    val look = graph.settings.settings.collectAsStateWithLifecycle().value.dashboardLook(isSystemInDarkTheme())
    val stack = rememberSaveable(saver = RouteStackSaver) {
        mutableStateListOf<Route>().apply { if (settingsAsked.value) add(Route.Settings) }
    }
    val asked by settingsAsked.collectAsStateWithLifecycle()
    LaunchedEffect(asked) {
        if (!asked) return@LaunchedEffect
        if (stack.lastOrNull() != Route.Settings) stack.add(Route.Settings)
        settingsAsked.value = false
    }
    val screens = rememberSaveableStateHolder()
    // Each screen is one content that moves, with all the user left in it, when the window turns to two panes or back.
    val contents = remember { mutableMapOf<Route, @Composable (Moves) -> Unit>() }
    val page: @Composable (Route, Moves) -> Unit = { route, moves ->
        contents.getOrPut(route) {
            movableContentOf { its -> screens.SaveableStateProvider(route.encode()) { Page(graph, route, its) } }
        }(moves)
    }
    val navigate: (Route) -> Unit = { stack.add(it) }
    val back: () -> Unit = {
        if (stack.isNotEmpty()) {
            val closed = stack.removeAt(stack.lastIndex)
            if (closed !in stack) screens.removeState(closed.encode())
            if (closed == Route.Settings && Route.Connection !in stack) screens.removeState(Route.Connection.encode())
        }
    }
    BackHandler(enabled = stack.isNotEmpty(), onBack = back)
    val closeSettings: () -> Unit = {
        val list = stack.lastIndexOf(Route.Settings)
        if (list < 0) back() else while (stack.size > list) back()
    }
    val guard = remember { LeaveGuard() }
    val showBeside: (Route) -> Unit = { route ->
        if (route.besideList && stack.lastOrNull() != route) {
            val list = stack.lastIndexOf(Route.Settings)
            while (stack.lastIndex > list) back()
            navigate(route)
        } else if (!route.besideList) {
            navigate(route)
        }
    }

    var editing by rememberSaveable { mutableStateOf(false) }
    var added by rememberSaveable { mutableStateOf<String?>(null) }
    val editDashboard: () -> Unit = {
        while (stack.isNotEmpty()) back()
        editing = true
    }
    val cardAdded: (Block) -> Unit = { block ->
        // Added from the list of modules, the list shows it; otherwise the dashboard does, in its edit mode.
        if (stack.getOrNull(stack.lastIndex - 1) is Route.Blocks) {
            back()
        } else {
            editDashboard()
            added = block.id
        }
    }
    val ownCard: (Block) -> Unit = { block ->
        back()
        navigate(Route.Editor(block.id))
    }
    val moves = Moves(navigate, back, editDashboard, cardAdded, ownCard)

    // The setup stays over the dashboard it made until that is drawn, or for a moment at most.
    var shownSetup by remember { mutableStateOf(setup.takeIf { it != Setup.Done }) }
    val dashboardShown = remember { MutableSharedFlow<Unit>(extraBufferCapacity = 1) }
    LaunchedEffect(setup) {
        if (setup != Setup.Done) {
            shownSetup = setup
        } else if (shownSetup != null) {
            if (graph.library.library.value.cards().isNotEmpty()) withTimeoutOrNull(REVEAL_WAIT) { dashboardShown.first() }
            shownSetup = null
        }
    }

    val top = stack.lastOrNull()
    val beside = if (top != null && LocalWindowInfo.current.containerDpSize.width >= Sizes.twoPanes) pageBeside(stack) else null
    BackHandler(enabled = beside != null, onBack = closeSettings)
    // A change between one pane and two shows the new layout at once, with the same screens in it.
    val screen = key(beside != null) { updateTransition(top?.let { Shown(it, beside) }) }
    val layer = updateTransition(shownSetup)
    val covered = top != null || shownSetup != null
    LaunchedEffect(covered) {
        onDashboardVisible(!covered)
        // What shows then is the screen on top, such as the settings the launcher's shortcut opens, not the page.
        if (covered) onShown()
    }
    val canvas = rememberSettingsPalette(look).canvas.toArgb()
    val screenBackground = canvas.takeIf { shownSetup == null && top != null }
    LaunchedEffect(screenBackground) { onScreenBackground(screenBackground) }

    Box(Modifier.fillMaxSize()) {
        DashboardScreen(
            graph = graph,
            covered = covered,
            hidden = screen.covers() || layer.covers(),
            editing = editing,
            onEditingChange = { editing = it },
            focus = added,
            onFocused = { added = null },
            onNavigate = navigate,
            opening = opening,
            onShown = {
                dashboardShown.tryEmit(Unit)
                onShown()
            },
            onBackground = onDashboardBackground,
        )
        layer.AnimatedContent(transitionSpec = { fade() }, contentKey = { it != null }) { start ->
            if (start != null) {
                Surface(Modifier.fillMaxSize(), color = MaluTheme.palette.canvas) {
                    ReadingColumn { SetupScreen(graph, start) }
                }
            }
        }
        if (shownSetup == null) {
            SettingsTheme(look) {
                screen.AnimatedContent(transitionSpec = { fade() }, contentKey = { it?.key }) { shown ->
                    if (shown != null) {
                        Surface(Modifier.fillMaxSize(), color = MaluTheme.palette.canvas) {
                            when {
                                shown.beside != null -> Panes(shown.beside, page, guard, moves, close = closeSettings, show = showBeside)
                                shown.route is Route.Editor -> page(shown.route, moves)
                                else -> ReadingColumn { page(shown.route, moves) }
                            }
                        }
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = saveFailed,
            enter = Motion.show(),
            exit = Motion.hide(),
            // Below the bar, whose keys lead out of the page.
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = Spacing.belowBar),
        ) {
            SaveFailedNotice()
        }
    }
}

@Composable
private fun SaveFailedNotice() {
    FloatingNote(
        text = stringResource(R.string.save_failed),
        glyph = Icons.Warning,
        contentColor = MaluTheme.palette.danger,
        modifier = Modifier.padding(horizontal = Spacing.edge).semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun Panes(
    beside: Route,
    page: @Composable (Route, Moves) -> Unit,
    guard: LeaveGuard,
    moves: Moves,
    close: () -> Unit,
    show: (Route) -> Unit,
) {
    SettingsPanes(
        list = {
            page(
                Route.Settings,
                moves.copy(
                    navigate = { route -> if (route != beside) guard.leave { show(route) } },
                    back = { guard.leave(close) },
                    editDashboard = { guard.leave(moves.editDashboard) },
                    beside = beside,
                ),
            )
        },
        page = {
            CompositionLocalProvider(LocalLeaveGuard provides guard) {
                AnimatedContent(beside, transitionSpec = { fade() }, contentKey = Route::encode) { shown -> page(shown, moves.copy(back = close)) }
            }
        },
    )
}

private fun <S> AnimatedContentTransitionScope<S>.fade(): ContentTransform = (Motion.show() togetherWith Motion.hide()) using null

/** Whether a screen is all the way over the dashboard: it has come in, and is not on its way out. */
private fun Transition<*>.covers() = currentState != null && targetState != null

private data class Shown(val route: Route, val beside: Route?) {
    val key: String get() = if (beside != null) "panes" else route.encode()
}

/** Where a screen can go from where it shows, and the page that shows beside the settings. */
private data class Moves(
    val navigate: (Route) -> Unit,
    val back: () -> Unit,
    val editDashboard: () -> Unit,
    val cardAdded: (Block) -> Unit,
    val ownCard: (Block) -> Unit,
    val beside: Route? = null,
)

@Composable
private fun Page(graph: AppGraph, route: Route, moves: Moves) {
    when (route) {
        Route.Settings -> SettingsScreen(graph, moves.back, moves.navigate, moves.editDashboard, selected = moves.beside)
        Route.Backup -> BackupScreen(graph, onBack = moves.back)
        is Route.Blocks -> BlocksScreen(
            graph,
            route.kind,
            onBack = moves.back,
            onOpen = { moves.navigate(Route.Editor(it)) },
            onAddCard = { moves.navigate(Route.AddCard()) },
        )
        is Route.AddCard -> AddCardScreen(graph, route.after, onBack = moves.back, onAdded = moves.cardAdded, onOwn = moves.ownCard)
        is Route.Editor -> EditorScreen(graph, route.id, onBack = moves.back)
        Route.Connection -> ConnectionScreen(graph, onBack = moves.back, onNavigate = moves.navigate)
        Route.Fonts -> FontsScreen(graph, onBack = moves.back)
        Route.Licences -> LicencesScreen(onBack = moves.back)
        is Route.Login -> LoginScreen(graph, route.url, onBack = moves.back, onSignedIn = moves.back)
    }
}

private const val WELCOME = "welcome"
private const val REVEAL_WAIT = 1_500L
