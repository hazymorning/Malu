package io.github.hazymorning.malu.ui.onboarding

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.NoWebView
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.ui.theme.MaluTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, shadows = [NoWebView::class])
class LoginScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun withoutAWebViewItSaysThatOneIsMissing() {
        val graph = AppGraph(rule.activity.application)
        rule.setContent { MaluTheme { LoginScreen(graph, "https://home.invalid/", {}, {}) } }
        rule.onNodeWithText(rule.activity.getString(R.string.webview_missing_title)).assertIsDisplayed()
    }
}
