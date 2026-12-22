package io.github.hazymorning.malu.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.hazymorning.malu.design.Sizes
import io.github.hazymorning.malu.ui.LocalBesideList
import io.github.hazymorning.malu.ui.Route

private val Route.besideList: Boolean
    get() = this == Route.Connection || this == Route.Fonts || this == Route.Backup || this is Route.Blocks || this == Route.Licences

internal fun pageBeside(stack: List<Route>): Route? {
    val top = stack.lastOrNull() ?: return null
    return when {
        top == Route.Settings -> Route.Connection
        top.besideList && stack.getOrNull(stack.lastIndex - 1) == Route.Settings -> top
        else -> null
    }
}

@Composable
internal fun Panes(list: @Composable () -> Unit, page: @Composable () -> Unit) {
    Row(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
        Box(Modifier.width(Sizes.listPane).fillMaxHeight()) { list() }
        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = Sizes.reading).fillMaxSize()) {
                CompositionLocalProvider(LocalBesideList provides true) { page() }
            }
        }
    }
}
