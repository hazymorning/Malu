package io.github.hazymorning.malu.ui.navigation

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Transition
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.data.Wish
import io.github.hazymorning.malu.ui.ReadingColumn
import io.github.hazymorning.malu.ui.Route
import io.github.hazymorning.malu.ui.blocks.BlocksScreen
import io.github.hazymorning.malu.ui.cards.AddCardScreen
import io.github.hazymorning.malu.ui.editor.EditorScreen
import io.github.hazymorning.malu.ui.onboarding.LoginScreen
import io.github.hazymorning.malu.ui.settings.BackupScreen
import io.github.hazymorning.malu.ui.settings.ConnectionScreen
import io.github.hazymorning.malu.ui.settings.FontsScreen
import io.github.hazymorning.malu.ui.settings.LeaveGuard
import io.github.hazymorning.malu.ui.settings.LicencesScreen
import io.github.hazymorning.malu.ui.settings.LocalLeaveGuard
import io.github.hazymorning.malu.ui.settings.SettingsScreen
import io.github.hazymorning.malu.ui.theme.MaluTheme
import io.github.hazymorning.malu.ui.theme.Motion

internal data class VisibleScreens(val route: Route, val beside: Route?) {
    val key: String get() = if (beside != null) "panes" else route.key
}

private data class ScreenNavigation(
    val open: (Route) -> Unit,
    val back: () -> Unit,
    val editDashboard: () -> Unit,
    val beside: Route? = null,
)

@Composable
internal fun Screens(graph: AppGraph, navigator: Navigator, screen: Transition<VisibleScreens?>) {
    // Each screen is one content that moves, with all the user left in it, when the window turns to two panes or back.
    val contents = remember { mutableMapOf<Route, @Composable (ScreenNavigation) -> Unit>() }
    val page: @Composable (Route, ScreenNavigation) -> Unit = { route, navigation ->
        contents.getOrPut(route) {
            movableContentOf { current -> navigator.stateHolder.SaveableStateProvider(route.key) { Screen(graph, navigator, route, current) } }
        }(navigation)
    }
    val navigation = ScreenNavigation(navigator::open, navigator::back, navigator::editDashboard)
    screen.AnimatedContent(transitionSpec = { fade() }, contentKey = { it?.key }) { shown ->
        if (shown != null) {
            Surface(Modifier.fillMaxSize(), color = MaluTheme.palette.canvas) {
                when {
                    shown.beside != null -> SettingsPanes(navigator, shown.beside, navigation, page)
                    shown.route is Route.Editor -> page(shown.route, navigation)
                    else -> ReadingColumn { page(shown.route, navigation) }
                }
            }
        }
    }
}

@Composable
private fun SettingsPanes(navigator: Navigator, beside: Route, navigation: ScreenNavigation, page: @Composable (Route, ScreenNavigation) -> Unit) {
    val guard = remember { LeaveGuard() }
    Panes(
        list = {
            page(
                Route.Settings,
                ScreenNavigation(
                    open = { route -> if (route != beside) guard.leave { navigator.openBeside(route) } },
                    back = { guard.leave(navigator::closeSettings) },
                    editDashboard = { guard.leave(navigator::editDashboard) },
                    beside = beside,
                ),
            )
        },
        page = {
            CompositionLocalProvider(LocalLeaveGuard provides guard) {
                AnimatedContent(beside, transitionSpec = { fade() }, contentKey = Route::key) { shown ->
                    page(shown, navigation.copy(back = navigator::closeSettings))
                }
            }
        },
    )
}

@Composable
private fun Screen(graph: AppGraph, navigator: Navigator, route: Route, navigation: ScreenNavigation) {
    when (route) {
        Route.Settings -> SettingsScreen(graph, navigation.back, navigation.open, navigation.editDashboard, selected = navigation.beside)
        Route.Backup -> BackupScreen(graph, onBack = navigation.back)
        is Route.Blocks -> BlocksScreen(
            graph,
            route.kind,
            onBack = navigation.back,
            onOpen = { id, find -> navigation.open(Route.Editor(id, find)) },
            onAddCard = { navigation.open(Route.AddCard()) },
            onWish = { about, text -> navigator.wishFor(Wish(text, about)) },
        )
        is Route.AddCard -> AddCardScreen(
            graph,
            route.after,
            route.view,
            onBack = navigation.back,
            onWish = { text -> navigator.wishFor(Wish(text, Wish.About.NewCard(route.after), route.view)) },
            onAdded = navigator::cardAdded,
            onOwn = navigator::ownCard,
        )
        is Route.Editor -> EditorScreen(
            graph,
            route.id,
            route.find,
            onBack = navigation.back,
            onWish = { about, text -> navigator.wishFor(Wish(text, about)) },
        )
        Route.Connection -> ConnectionScreen(graph, onBack = navigation.back, onNavigate = navigation.open)
        Route.Fonts -> FontsScreen(graph, onBack = navigation.back)
        Route.Licences -> LicencesScreen(onBack = navigation.back)
        is Route.Login -> LoginScreen(graph, route.url, onBack = navigation.back, onSignedIn = navigation.back)
    }
}

internal fun <S> AnimatedContentTransitionScope<S>.fade(): ContentTransform = (Motion.show() togetherWith Motion.hide()) using null
