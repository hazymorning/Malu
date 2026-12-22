package io.github.hazymorning.malu.lint

import com.android.tools.lint.client.api.UElementHandler
import com.android.tools.lint.detector.api.Category
import com.android.tools.lint.detector.api.ConstantEvaluator
import com.android.tools.lint.detector.api.Detector
import com.android.tools.lint.detector.api.Implementation
import com.android.tools.lint.detector.api.Issue
import com.android.tools.lint.detector.api.JavaContext
import com.android.tools.lint.detector.api.Scope
import com.android.tools.lint.detector.api.Severity
import com.android.tools.lint.detector.api.SourceCodeScanner
import com.intellij.psi.PsiMethod
import org.jetbrains.uast.UBinaryExpression
import org.jetbrains.uast.UCallExpression
import org.jetbrains.uast.UElement
import org.jetbrains.uast.UExpression
import org.jetbrains.uast.ULiteralExpression
import org.jetbrains.uast.UPolyadicExpression
import org.jetbrains.uast.UQualifiedReferenceExpression
import org.jetbrains.uast.USimpleNameReferenceExpression
import org.jetbrains.uast.UastBinaryOperator
import org.jetbrains.uast.skipParenthesizedExprDown

class HardcodedTextDetector : Detector(), SourceCodeScanner {

    override fun getApplicableUastTypes(): List<Class<out UElement>> =
        listOf(UCallExpression::class.java, UBinaryExpression::class.java)

    override fun createUastHandler(context: JavaContext): UElementHandler = object : UElementHandler() {
        override fun visitCallExpression(node: UCallExpression) {
            val method = node.resolve() ?: return
            if (!isUserInterface(method)) return
            for ((argument, parameter) in context.evaluator.computeArgumentMapping(node, method)) {
                if (parameter.name in TEXT_PARAMETERS) check(context, argument)
            }
        }

        override fun visitBinaryExpression(node: UBinaryExpression) {
            if (node.operator != UastBinaryOperator.ASSIGN) return
            // By the name as written: a property resolves to its setter.
            val left = node.leftOperand.skipParenthesizedExprDown()
            val target = (left as? UQualifiedReferenceExpression)?.selector ?: left
            if ((target as? USimpleNameReferenceExpression)?.identifier in SEMANTIC_PROPERTIES) check(context, node.rightOperand)
        }
    }

    private fun isUserInterface(method: PsiMethod): Boolean {
        if (method.hasAnnotation("androidx.compose.runtime.Composable")) return true
        val owner = method.containingClass?.qualifiedName ?: return false
        return owner in UI_CLASSES || UI_PACKAGES.any { owner.startsWith(it) }
    }

    private fun check(context: JavaContext, argument: UExpression) {
        for (value in values(argument)) {
            val text = constantText(value) ?: continue
            if (text.none { it.isLetter() }) continue
            context.report(
                ISSUE,
                value,
                context.getLocation(value),
                "User-facing text \"${text.take(40)}\" is hardcoded; move it to a string resource.",
            )
        }
    }

    /** The expressions whose value [expression] takes, of words with their action only the words. */
    private fun values(expression: UExpression): List<UExpression> =
        expression.outcomes().flatMap { wordsOfPair(it)?.let(::values) ?: listOf(it) }

    private fun constantText(expression: UExpression): String? = when (val inner = expression.skipParenthesizedExprDown()) {
        is ULiteralExpression -> inner.value as? String
        is UPolyadicExpression -> inner.operands.mapNotNull(::constantText).joinToString("")
        else -> ConstantEvaluator.evaluateString(null, inner, false)
    }

    /** Words with their action, as `words to action`, `words.to(action)` or `Pair(words, action)`, are checked by their words. */
    private fun wordsOfPair(expression: UExpression): UExpression? = when (expression) {
        is UBinaryExpression -> expression.leftOperand.takeIf { expression.operatorIdentifier?.name == "to" }
        is UQualifiedReferenceExpression ->
            if ((expression.selector as? UCallExpression)?.methodName == "to") expression.receiver else wordsOfPair(expression.selector)
        is UCallExpression -> expression.valueArguments.firstOrNull()?.takeIf { expression.resolve()?.containingClass?.qualifiedName == "kotlin.Pair" }
        else -> null
    }

    companion object {
        private val TEXT_PARAMETERS = setOf(
            "text", "contentDescription", "label", "title", "message", "placeholder", "actionLabel",
            "stateDescription", "onClickLabel", "onLongClickLabel", "supportingText", "hint",
            "subtitle", "error", "confirm", "action", "secondary", "yes", "no", "or",
        )
        private val SEMANTIC_PROPERTIES = setOf("contentDescription", "stateDescription", "paneTitle", "hintText")
        private val UI_PACKAGES = listOf("androidx.compose.", "android.widget.", "android.app.")
        // The app's own classes that put text in front of people outside of a composable.
        private val UI_CLASSES = setOf("io.github.hazymorning.malu.ui.Toaster")

        val ISSUE: Issue = Issue.create(
            id = "ComposeHardcodedText",
            briefDescription = "Hardcoded user-facing text",
            explanation = "Text that people read belongs in string resources, so that every language gets it.",
            category = Category.I18N,
            priority = 6,
            severity = Severity.ERROR,
            implementation = Implementation(HardcodedTextDetector::class.java, Scope.JAVA_FILE_SCOPE),
        )
    }
}
