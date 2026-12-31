package io.github.hazymorning.malu.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalResources
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.util.onOneLine
import io.github.hazymorning.malu.util.shortened
import io.github.hazymorning.malu.web.PageProblem

@Composable
fun rememberProblemText(): (PageProblem) -> String {
    val resources = LocalResources.current
    return remember(resources) { { problem -> problemText(problem, resources::stringOf) } }
}

/** A page may report anything, also in the app's own wording, so the text is marked as the dashboard's. */
internal fun problemText(problem: PageProblem, stringOf: (Int, Array<out Any>) -> String): String =
    stringOf(R.string.problem_from_page, arrayOf(plainProblemText(problem, stringOf)))

/** What the page wrote is kept to one short line. */
internal fun plainProblemText(problem: PageProblem, stringOf: (Int, Array<out Any>) -> String): String {
    val detail = fromPage(problem.detail)
    val known = PROBLEM_TEXTS[problem.code]
    return when {
        problem.code == "action" && detail.isEmpty() -> stringOf(R.string.problem_action_empty, emptyArray())
        known != null -> stringOf(known, arrayOf(detail))
        else -> {
            val answer = fromPage(problem.message).ifEmpty { stringOf(R.string.problem_no_answer, emptyArray()) }
            stringOf(R.string.problem_failed, arrayOf(detail, answer))
        }
    }
}

/** What the page reports with one detail, by its code; any other code is an action that failed. */
private val PROBLEM_TEXTS = mapOf(
    "entity" to R.string.problem_entity,
    "entity_id" to R.string.problem_entity_id,
    "unavailable" to R.string.problem_unavailable,
    "params_json" to R.string.problem_params_json,
    "params_object" to R.string.problem_params_object,
    "params_value" to R.string.problem_params_value,
    "action" to R.string.problem_action,
    "preview" to R.string.problem_preview,
    "script" to R.string.problem_script,
    "link" to R.string.problem_link,
)

internal fun fromPage(text: String): String = text.take(MAX_READ).onOneLine().shortened(MAX_SHOWN)

private const val MAX_READ = 1_000
private const val MAX_SHOWN = 100
