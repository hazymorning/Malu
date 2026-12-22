package io.github.hazymorning.malu.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.design.Sizes
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.ui.theme.Icons
import io.github.hazymorning.malu.ui.theme.MaluTheme
import io.github.hazymorning.malu.ui.theme.Motion

val LocalBesideList = staticCompositionLocalOf { false }

@Composable
fun ReadingColumn(content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(Modifier.widthIn(max = Sizes.reading).fillMaxSize()) { content() }
    }
}

@Composable
fun PageHeader(title: String, onBack: () -> Unit, modifier: Modifier = Modifier, hint: String? = null) {
    Column(modifier.fillMaxWidth()) {
        Spacer(Modifier.height(Spacing.aroundBar))
        Row(Modifier.fillMaxWidth().height(Sizes.bar).padding(start = Spacing.controlInset), verticalAlignment = Alignment.CenterVertically) {
            if (!LocalBesideList.current) {
                GlyphButton(Icons.Back, stringResource(R.string.action_back), onBack, Modifier.size(Sizes.touch), color = MaluTheme.palette.ink)
            }
        }
        Spacer(Modifier.height(Spacing.aroundBar))
        Column(Modifier.padding(horizontal = Spacing.inset), verticalArrangement = Arrangement.spacedBy(Spacing.heading)) {
            Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaluTheme.palette.inkMuted)
        }
    }
}

@Composable
fun GroupedPage(
    title: String,
    onBack: () -> Unit,
    toaster: Toaster,
    modifier: Modifier = Modifier,
    hint: String? = null,
    bottomBar: (@Composable () -> Unit)? = null,
    foot: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val clear = if (bottomBar == null) Modifier.navigationBarsPadding() else Modifier
    Column(modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .statusBarsPadding()
                    .then(clear)
                    .padding(horizontal = Spacing.edge)
                    .padding(bottom = Spacing.foot),
                verticalArrangement = Arrangement.spacedBy(Spacing.foot),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.section)) {
                    PageHeader(title, onBack, hint = hint)
                    content()
                }
                foot?.invoke()
            }
            Toasts(toaster, Modifier.align(Alignment.BottomCenter).then(clear))
        }
        AnimatedContent(bottomBar, contentKey = { it != null }, transitionSpec = { Motion.show() togetherWith Motion.hide() }) { bar ->
            bar?.invoke()
        }
    }
}

@Composable
fun ListPage(
    toaster: Toaster,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    head: @Composable ColumnScope.() -> Unit,
    list: LazyListScope.() -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().then(modifier),
            contentPadding = PaddingValues(start = Spacing.edge, end = Spacing.edge, bottom = Spacing.foot),
        ) {
            item(key = "head") { Column(verticalArrangement = Arrangement.spacedBy(Spacing.section), content = head) }
            list()
        }
        Toasts(toaster, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }
}

fun LazyListScope.section(key: String, content: @Composable () -> Unit) = item(key = key) {
    Column(Modifier.fillMaxWidth()) {
        Spacer(Modifier.height(Spacing.section))
        content()
    }
}
