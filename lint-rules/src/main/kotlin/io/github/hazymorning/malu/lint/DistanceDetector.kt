package io.github.hazymorning.malu.lint

import com.android.tools.lint.client.api.UElementHandler
import com.android.tools.lint.detector.api.Category
import com.android.tools.lint.detector.api.Detector
import com.android.tools.lint.detector.api.Implementation
import com.android.tools.lint.detector.api.Issue
import com.android.tools.lint.detector.api.JavaContext
import com.android.tools.lint.detector.api.Scope
import com.android.tools.lint.detector.api.Severity
import com.android.tools.lint.detector.api.SourceCodeScanner
import com.intellij.psi.PsiMember
import org.jetbrains.uast.UCallExpression
import org.jetbrains.uast.UElement
import org.jetbrains.uast.UExpression
import org.jetbrains.uast.UReferenceExpression

/** Whatever pads, spaces or shifts takes a role from `Spacing` as it is, never a number, a size or a sum. */
class DistanceDetector : Detector(), SourceCodeScanner {

    override fun getApplicableUastTypes(): List<Class<out UElement>> = listOf(UCallExpression::class.java)

    override fun createUastHandler(context: JavaContext): UElementHandler = object : UElementHandler() {
        override fun visitCallExpression(node: UCallExpression) {
            if (node.methodIdentifier?.name !in DISTANCES) return
            if (node.resolve()?.containingClass?.qualifiedName?.startsWith("androidx.compose.") != true) return
            for (value in node.valueArguments.flatMap { it.outcomes() }) {
                if (value.getExpressionType()?.canonicalText !in LENGTHS || isRole(value)) continue
                context.report(ISSUE, value, context.getLocation(value), "This is no role from `Spacing`; take one, or give this distance a name there.")
            }
        }
    }

    private fun isRole(value: UExpression): Boolean =
        ((value as? UReferenceExpression)?.resolve() as? PsiMember)?.containingClass?.qualifiedName == ROLES

    companion object {
        private val DISTANCES = setOf("padding", "absolutePadding", "PaddingValues", "spacedBy", "offset", "absoluteOffset")
        // A Dp from a compiled library is the float it wraps.
        private val LENGTHS = setOf("androidx.compose.ui.unit.Dp", "float")
        private const val ROLES = "io.github.hazymorning.malu.design.Spacing"

        val ISSUE: Issue = Issue.create(
            id = "DistanceWithoutRole",
            briefDescription = "Distance that is no role from Spacing",
            explanation = "The same thing keeps the same room everywhere, so every distance in the app is a role from `Spacing`.",
            category = Category.CORRECTNESS,
            priority = 6,
            severity = Severity.ERROR,
            implementation = Implementation(DistanceDetector::class.java, Scope.JAVA_FILE_SCOPE),
        )
    }
}
