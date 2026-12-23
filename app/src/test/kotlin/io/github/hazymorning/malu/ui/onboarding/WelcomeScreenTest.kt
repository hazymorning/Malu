package io.github.hazymorning.malu.ui.onboarding

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.ui.theme.MaluTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class WelcomeScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun aWrongAddressIsMarkedUntilItChanges() {
        val graph = AppGraph(rule.activity.application)
        rule.setContent { MaluTheme { WelcomeScreen(graph) {} } }
        val address = rule.onNodeWithTag("server-address")
        val reason = SemanticsMatcher.expectValue(SemanticsProperties.Error, rule.activity.getString(R.string.address_invalid))

        address.performTextReplacement("no address")
        rule.onNodeWithTag("connect").performScrollTo().performClick()
        rule.waitUntilExactlyOneExists(hasTestTag("server-address") and reason, 10_000)

        address.performTextReplacement("no address yet")
        address.assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Error))
    }
}
