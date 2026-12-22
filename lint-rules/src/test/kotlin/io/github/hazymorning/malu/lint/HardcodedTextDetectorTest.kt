package io.github.hazymorning.malu.lint

import com.android.tools.lint.checks.infrastructure.LintDetectorTest.kotlin
import com.android.tools.lint.checks.infrastructure.TestLintTask.lint
import org.junit.Test

class HardcodedTextDetectorTest {
    private val ui = kotlin(
        """
        package androidx.compose.runtime

        annotation class Composable
        """,
    ).indented()

    private val screen = kotlin(
        """
        package test

        import androidx.compose.runtime.Composable

        @Composable
        fun StateMessage(title: String, action: Pair<String, () -> Unit>? = null) {}

        fun stringResource(id: Int): String = id.toString()
        """,
    ).indented()

    private val toaster = kotlin(
        """
        package io.github.hazymorning.malu.ui

        class Toaster {
            fun say(text: String, undo: (() -> Unit)? = null) {}
            fun say(text: String, action: String, onAction: () -> Unit) {}
            fun problem(text: String) {}
        }
        """,
    ).indented()

    private fun check(code: String) = lint()
        .files(ui, screen, toaster, kotlin(code).indented())
        .issues(HardcodedTextDetector.ISSUE)
        .run()

    @Test
    fun wordsWrittenIntoTheCodeAreReportedAlsoWhenTheyComeWithTheirAction() {
        check(
            """
            package test

            import androidx.compose.runtime.Composable

            @Composable
            fun Missing(onBack: () -> Unit) {
                StateMessage(title = "Nothing here")
                StateMessage(title = stringResource(1), action = "Back" to onBack)
                StateMessage(title = stringResource(1), action = "Close".to(onBack))
                StateMessage(title = stringResource(1), action = Pair("Try again", onBack))
            }
            """,
        ).expectErrorCount(4)
    }

    @Test
    fun wordsAreReportedInEachBranchThatCanBecomeTheText() {
        check(
            """
            package test

            import androidx.compose.runtime.Composable

            @Composable
            fun Result(ok: Boolean, count: Int, name: String?) {
                StateMessage(title = if (ok) "Done" else "Failed")
                StateMessage(title = name ?: "Unnamed")
                StateMessage(title = when (count) { 1 -> "One" else -> "Many" })
                StateMessage(title = if (ok) stringResource(1) else { "Not saved" })
            }
            """,
        ).expect(
            """
            src/test/test2.kt:7: Error: User-facing text "Done" is hardcoded; move it to a string resource. [ComposeHardcodedText]
                StateMessage(title = if (ok) "Done" else "Failed")
                                             ~~~~~~
            src/test/test2.kt:7: Error: User-facing text "Failed" is hardcoded; move it to a string resource. [ComposeHardcodedText]
                StateMessage(title = if (ok) "Done" else "Failed")
                                                         ~~~~~~~~
            src/test/test2.kt:8: Error: User-facing text "Unnamed" is hardcoded; move it to a string resource. [ComposeHardcodedText]
                StateMessage(title = name ?: "Unnamed")
                                             ~~~~~~~~~
            src/test/test2.kt:9: Error: User-facing text "Many" is hardcoded; move it to a string resource. [ComposeHardcodedText]
                StateMessage(title = when (count) { 1 -> "One" else -> "Many" })
                                                                       ~~~~~~
            src/test/test2.kt:9: Error: User-facing text "One" is hardcoded; move it to a string resource. [ComposeHardcodedText]
                StateMessage(title = when (count) { 1 -> "One" else -> "Many" })
                                                         ~~~~~
            src/test/test2.kt:10: Error: User-facing text "Not saved" is hardcoded; move it to a string resource. [ComposeHardcodedText]
                StateMessage(title = if (ok) stringResource(1) else { "Not saved" })
                                                                      ~~~~~~~~~~~
            6 errors
            """,
        )
    }

    @Test
    fun wordsWrittenIntoAToastAreReported() {
        check(
            """
            package test

            import io.github.hazymorning.malu.ui.Toaster

            fun saved(toaster: Toaster, onUndo: () -> Unit) {
                toaster.say("Saved")
                toaster.say(stringResource(1), "Undo", onUndo)
                toaster.problem("Something went wrong")
            }
            """,
        ).expectErrorCount(3)
    }

    @Test
    fun aToastWithWordsFromTheResourcesPasses() {
        check(
            """
            package test

            import io.github.hazymorning.malu.ui.Toaster

            fun saved(toaster: Toaster, onUndo: () -> Unit) {
                toaster.say(stringResource(1), undo = onUndo)
                toaster.say(stringResource(1), stringResource(2), onUndo)
                toaster.problem(stringResource(3))
            }
            """,
        ).expectClean()
    }

    @Test
    fun wordsFromTheResourcesPass() {
        check(
            """
            package test

            import androidx.compose.runtime.Composable

            @Composable
            fun Missing(ok: Boolean, count: Int, name: String?, onBack: () -> Unit) {
                StateMessage(title = stringResource(1), action = stringResource(2) to onBack)
                StateMessage(title = stringResource(1), action = stringResource(2).to(onBack))
                StateMessage(title = stringResource(1), action = Pair(stringResource(2), onBack))
                StateMessage(title = if (ok) stringResource(1) else stringResource(2))
                StateMessage(title = name ?: stringResource(1))
                StateMessage(title = when (count) { 1 -> stringResource(1) else -> "42" })
            }
            """,
        ).expectClean()
    }

    @Test
    fun wordsOnlyAScreenReaderSaysAreReportedToo() {
        check(
            """
            package test

            class Semantics {
                var contentDescription: String = ""
                var stateDescription: String = ""
                var paneTitle: String = ""
                var hintText: String = ""
                var testTag: String = ""
            }

            fun Semantics.describe() {
                contentDescription = "Lamp"
                this.stateDescription = "On"
                paneTitle = stringResource(1)
                hintText = "Address"
                testTag = "lamp"
            }
            """,
        ).expectErrorCount(3)
    }
}
