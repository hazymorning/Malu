package io.github.hazymorning.malu.ui.editor

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.data.Block
import io.github.hazymorning.malu.ui.PageFrame
import io.github.hazymorning.malu.ui.PageTrouble
import io.github.hazymorning.malu.ui.fromPage
import io.github.hazymorning.malu.ui.rememberPageHost
import io.github.hazymorning.malu.ui.rememberProblemText
import io.github.hazymorning.malu.ui.theme.MaluTheme
import io.github.hazymorning.malu.web.PageBuilder
import io.github.hazymorning.malu.web.PageFonts
import io.github.hazymorning.malu.web.PageHost
import io.github.hazymorning.malu.web.PageProblem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun rememberPreviewHost(graph: AppGraph, id: String, onProblem: (Diagnostic) -> Unit): PageHost {
    val report by rememberUpdatedState(onProblem)
    val describe = rememberProblemText()
    val listener = remember {
        object : PageHost.Listener {
            override fun onProblem(problem: PageProblem) = report(previewDiagnostic(problem, id, describe))
        }
    }
    return rememberPageHost(graph, listener)
}

internal fun previewDiagnostic(problem: PageProblem, id: String, describe: (PageProblem) -> String): Diagnostic =
    if (problem.code == "script" && problem.script == id && problem.line > 0) {
        Diagnostic(Severity.ERROR, Issue.SCRIPT_ERROR, fromPage(problem.detail), line = problem.line)
    } else {
        Diagnostic(Severity.ERROR, Issue.PAGE_PROBLEM, describe(problem))
    }

@Composable
internal fun Preview(graph: AppGraph, host: PageHost, draft: Block, modifier: Modifier) {
    val palette = MaluTheme.palette
    val language = LocalConfiguration.current.locales[0].toLanguageTag()
    val fonts by graph.fonts.fonts.collectAsStateWithLifecycle()
    val font = graph.settings.settings.collectAsStateWithLifecycle().value.dashboardFont
    LaunchedEffect(draft, language, fonts, font) {
        delay(PREVIEW_DELAY)
        val library = graph.library.library.value
        val snapshot = graph.entities.snapshot.value
        host.show(withContext(Dispatchers.Default) { PageBuilder.preview(library, draft, snapshot, language, PageFonts(fonts, font)) })
    }
    val description = stringResource(R.string.editor_preview)
    val trouble = host.trouble.collectAsStateWithLifecycle().value
    Surface(modifier, shape = MaterialTheme.shapes.large, color = palette.canvas, shadowElevation = palette.cardElevation) {
        if (trouble != null) PageTrouble(host, trouble) else PageFrame(host, Modifier.fillMaxSize().semantics { contentDescription = description })
    }
}

private const val PREVIEW_DELAY = 450L
