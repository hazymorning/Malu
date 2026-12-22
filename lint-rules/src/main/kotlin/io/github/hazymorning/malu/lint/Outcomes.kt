package io.github.hazymorning.malu.lint

import org.jetbrains.uast.UBlockExpression
import org.jetbrains.uast.UExpression
import org.jetbrains.uast.UExpressionList
import org.jetbrains.uast.UIfExpression
import org.jetbrains.uast.USwitchClauseExpressionWithBody
import org.jetbrains.uast.USwitchExpression
import org.jetbrains.uast.UYieldExpression
import org.jetbrains.uast.skipParenthesizedExprDown

/** The expressions whose value this one takes: itself, or each branch it chooses from. */
internal fun UExpression.outcomes(): List<UExpression> = when (val inner = skipParenthesizedExprDown()) {
    is UIfExpression -> listOfNotNull(inner.thenExpression, inner.elseExpression).flatMap { it.outcomes() }
    is USwitchExpression -> inner.body.expressions.filterIsInstance<USwitchClauseExpressionWithBody>()
        .mapNotNull { it.body.expressions.lastOrNull() }
        .flatMap { it.outcomes() }
    is UYieldExpression -> inner.expression?.outcomes().orEmpty()
    is UBlockExpression -> inner.expressions.lastOrNull()?.outcomes().orEmpty()
    is UExpressionList -> inner.expressions.lastOrNull()?.outcomes().orEmpty()
    else -> listOf(inner)
}
