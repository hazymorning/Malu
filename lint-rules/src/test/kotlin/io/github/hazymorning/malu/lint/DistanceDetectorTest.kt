package io.github.hazymorning.malu.lint

import com.android.tools.lint.checks.infrastructure.LintDetectorTest.kotlin
import com.android.tools.lint.checks.infrastructure.TestLintTask.lint
import org.junit.Test

class DistanceDetectorTest {
    private val unit = kotlin(
        """
        package androidx.compose.ui.unit

        @JvmInline
        value class Dp(val value: Float) {
            operator fun plus(other: Dp) = Dp(value + other.value)
            operator fun unaryMinus() = Dp(-value)
            operator fun times(by: Float) = Dp(value * by)
        }

        val Int.dp: Dp get() = Dp(toFloat())
        """,
    ).indented()

    private val layout = kotlin(
        """
        package androidx.compose.foundation.layout

        import androidx.compose.ui.unit.Dp
        import androidx.compose.ui.unit.dp

        class Modifier
        fun Modifier.padding(horizontal: Dp = 0.dp, vertical: Dp = 0.dp) = this
        fun Modifier.offset(x: Dp = 0.dp, y: Dp = 0.dp) = this
        fun Modifier.height(height: Dp) = this
        fun spacedBy(space: Dp) {}
        """,
    ).indented()

    private val tokens = kotlin(
        """
        package io.github.hazymorning.malu.design

        import androidx.compose.ui.unit.dp

        object Spacing { val row = 16.dp; val section = 32.dp }
        object Sizes { val bar = 56.dp }
        """,
    ).indented()

    private fun check(code: String) = lint()
        .files(unit, layout, tokens, kotlin(IMPORTS + code.trimIndent()))
        .issues(DistanceDetector.ISSUE)
        .run()

    @Test
    fun rolesPassAlsoWhereOneOfThemIsChosen() {
        check(
            """
            fun screen(on: Boolean) {
                Modifier().padding(horizontal = Spacing.row, vertical = if (on) Spacing.section else S.row)
                Modifier().height(Sizes.bar)
                spacedBy(Spacing.section)
            }
            """,
        ).expectClean()
    }

    @Test
    fun whateverIsNoRoleIsReportedHoweverItIsWritten() {
        check(
            """
            fun screen(on: Boolean) {
                val gap = Spacing.section
                Modifier().padding(horizontal = 5.dp)
                Modifier().padding(vertical = Sizes.bar)
                Modifier().offset(x = -Spacing.row)
                Modifier().padding(gap)
                Modifier().padding(Spacing.section.times(0.25f))
                Modifier().padding(Spacing.section +
                    S.row)
                spacedBy(if (on) Spacing.row else Dp(3f))
            }
            """,
        ).expectErrorCount(7)
    }

    private companion object {
        val IMPORTS = """
            package test

            import androidx.compose.foundation.layout.*
            import androidx.compose.ui.unit.*
            import io.github.hazymorning.malu.design.Sizes
            import io.github.hazymorning.malu.design.Spacing
            import io.github.hazymorning.malu.design.Spacing as S

        """.trimIndent() + "\n"
    }
}
