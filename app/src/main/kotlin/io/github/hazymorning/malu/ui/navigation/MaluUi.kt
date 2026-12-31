package io.github.hazymorning.malu.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import io.github.hazymorning.malu.design.Sizes
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.FloatingNote
import io.github.hazymorning.malu.ui.ReadingColumn
import io.github.hazymorning.malu.ui.Route
import io.github.hazymorning.malu.ui.dashboard.DashboardPage
import io.github.hazymorning.malu.ui.dashboard.DashboardScreen
import io.github.hazymorning.malu.ui.onboarding.LoginScreen
import io.github.hazymorning.malu.ui.onboarding.SetupScreen
import io.github.hazymorning.malu.ui.onboarding.WelcomeScreen
import io.github.hazymorning.malu.ui.theme.Appearing
import io.github.hazymorning.malu.ui.theme.Icons
import io.github.hazymorning.malu.ui.theme.MaluTheme
import io.github.hazymorning.malu.ui.theme.SettingsTheme
import io.github.hazymorning.malu.ui.theme.rememberSettingsPalette
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** [onShown] is called whenever what the user sees has been drawn. */
@Composable
internal fun MaluUi(
    graph: AppGraph,
    settingsAsked: MutableStateFlow<Boolean>,
    dashboard: () -> DashboardPage,
    onShown: () -> Unit,
    onDashboardBackground: (top: Int?, bottom: Int?) -> Unit,
    onDashboardVisible: (Boolean) -> Unit,
    onScreenBackground: (Int?) -> Unit,
) {
    val signedIn by graph.signedIn.collectAsStateWithLifecycle()
    Surface(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }, color = MaluTheme.palette.canvas) {
        // Each side keeps its state to itself, so nothing an account leaves open, such as a typed address, reaches the next.
        if (signedIn) {
            SignedIn(graph, settingsAsked, dashboard, onShown, onDashboardBackground, onDashboardVisible, onScreenBackground)
        } else {
            LaunchedEffect(Unit) {
                onDashboardVisible(false)
                onScreenBackground(null)
                onShown()
            }
            SignedOut(graph)
        }
    }
}

@Composable
private fun SignedOut(graph: AppGraph) {
    var server by rememberSaveable { mutableStateOf<String?>(null) }
    val stateHolder = rememberSaveableStateHolder()
    val back = {
        server?.let(stateHolder::removeState)
        server = null
    }
    BackHandler(enabled = server != null, onBack = back)
    AnimatedContent(server, transitionSpec = { fade() }) { url ->
        stateHolder.SaveableStateProvider(url ?: WELCOME) {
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
    dashboard: () -> DashboardPage,
    onShown: () -> Unit,
    onDashboardBackground: (top: Int?, bottom: Int?) -> Unit,
    onDashboardVisible: (Boolean) -> Unit,
    onScreenBackground: (Int?) -> Unit,
) {
    val navigator = rememberNavigator(start = { Route.Settings.takeIf { settingsAsked.value } })
    val asked by settingsAsked.collectAsStateWithLifecycle()
    LaunchedEffect(asked) {
        if (!asked) return@LaunchedEffect
        if (navigator.top != Route.Settings) navigator.open(Route.Settings)
        settingsAsked.value = false
    }
    val dashboardShown = remember { MutableSharedFlow<Unit>(extraBufferCapacity = 1) }
    val setup = rememberShownSetup(graph, dashboardShown)

    val top = navigator.top
    val beside = if (LocalWindowInfo.current.containerDpSize.width >= Sizes.twoPanes) pageBeside(navigator.stack) else null
    BackHandler(enabled = top != null, onBack = navigator::back)
    BackHandler(enabled = beside != null, onBack = navigator::closeSettings)
    // A change between one pane and two shows the new layout at once, with the same screens in it.
    val screen = key(beside != null) { updateTransition(top?.let { VisibleScreens(it, beside) }) }
    val layer = updateTransition(setup)
    val covered = top != null || setup != null
    LaunchedEffect(covered) {
        onDashboardVisible(!covered)
        // What shows then is the screen on top, such as the settings the launcher's shortcut opens, not the page.
        if (covered) onShown()
    }
    val look = graph.settings.settings.collectAsStateWithLifecycle().value.dashboardLook(isSystemInDarkTheme())
    val canvas = rememberSettingsPalette(look).canvas.toArgb()
    val screenBackground = canvas.takeIf { setup == null && top != null }
    LaunchedEffect(screenBackground) { onScreenBackground(screenBackground) }

    Box(Modifier.fillMaxSize()) {
        DashboardScreen(
            graph = graph,
            dashboard = dashboard,
            covered = covered,
            hidden = screen.covers() || layer.covers(),
            editing = navigator.editing,
            onEditingChange = { navigator.editing = it },
            focus = navigator.added,
            onFocused = { navigator.added = null },
            wished = navigator.wish,
            onWished = { navigator.wish = null },
            onNavigate = navigator::open,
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
        if (setup == null) SettingsTheme(look) { Screens(graph, navigator, screen) }
        val saveFailed by graph.library.saveFailed.collectAsStateWithLifecycle()
        // Below the bar, whose keys lead out of the page.
        Appearing(saveFailed, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = Spacing.belowBar)) {
            FloatingNote(
                text = stringResource(R.string.save_failed),
                glyph = Icons.Warning,
                contentColor = MaluTheme.palette.danger,
                modifier = Modifier.padding(horizontal = Spacing.edge).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

/** It stays over the dashboard it made until that is drawn, or for a moment at most. */
@Composable
private fun rememberShownSetup(graph: AppGraph, dashboardShown: Flow<Unit>): Setup? {
    val setup by graph.onboarding.setup.collectAsStateWithLifecycle()
    var shown by remember { mutableStateOf(setup.takeIf { it != Setup.Done }) }
    LaunchedEffect(setup) {
        if (setup != Setup.Done) {
            shown = setup
        } else if (shown != null) {
            if (graph.library.library.value.cards().isNotEmpty()) withTimeoutOrNull(REVEAL_WAIT) { dashboardShown.first() }
            shown = null
        }
    }
    return shown
}

private fun Transition<*>.covers() = currentState != null && targetState != null

private const val WELCOME = "welcome"
private const val REVEAL_WAIT = 1_500L
