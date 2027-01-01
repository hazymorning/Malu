package io.github.hazymorning.malu.ui.navigation

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.hazymorning.malu.signedIn
import io.github.hazymorning.malu.ui.dashboard.DashboardPage
import io.github.hazymorning.malu.ui.theme.MaluTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** On a wide window, such as a phone on its side, the settings show as list and page side by side. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-w911dp-h911dp", application = Application::class)
class TurningTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private class Phone : WindowInfo {
        override val isWindowFocused = true
        override var containerDpSize by mutableStateOf(DpSize(411.dp, 911.dp))
    }

    @Test
    fun aTypedAddressStaysWhenThePhoneTurns() {
        val graph = signedIn(rule.activity.application)
        val phone = Phone()
        rule.setContent {
            CompositionLocalProvider(LocalWindowInfo provides phone) {
                MaluTheme {
                    MaluUi(
                        graph,
                        settingsAsked = MutableStateFlow(true),
                        dashboard = { DashboardPage(rule.activity, graph, opening = false) },
                        onShown = {},
                        onDashboardBackground = { _, _ -> },
                        onDashboardVisible = {},
                        onScreenBackground = {},
                    )
                }
            }
        }
        rule.onNodeWithText("Home Assistant").performClick()
        rule.onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("https://typed.example")
        phone.containerDpSize = DpSize(911.dp, 411.dp)
        rule.onNodeWithText("Edit dashboard").assertExists()
        rule.onNodeWithText("https://typed.example").assertExists()
        phone.containerDpSize = DpSize(411.dp, 911.dp)
        rule.onNodeWithText("Edit dashboard").assertDoesNotExist()
        rule.onNodeWithText("https://typed.example").assertExists()
    }
}
