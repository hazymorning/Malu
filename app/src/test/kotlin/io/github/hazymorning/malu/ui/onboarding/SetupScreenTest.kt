package io.github.hazymorning.malu.ui.onboarding

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.hazymorning.malu.AppGraph
import io.github.hazymorning.malu.FakeKeystore
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.Setup
import io.github.hazymorning.malu.data.Server
import io.github.hazymorning.malu.end
import io.github.hazymorning.malu.ha.FakeHomeAssistant
import io.github.hazymorning.malu.ha.NetworkFingerprint
import io.github.hazymorning.malu.ha.answer
import io.github.hazymorning.malu.ui.theme.MaluTheme
import io.github.hazymorning.malu.waitUntil
import kotlinx.coroutines.launch
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SetupScreenTest {
    @get:Rule(order = 0) val keystore = FakeKeystore()
    @get:Rule(order = 1) val rule = createAndroidComposeRule<ComponentActivity>()

    private val graph by lazy { AppGraph(rule.activity.application) }

    @After
    fun stop() = graph.end()

    private fun show(setup: Setup) = rule.setContent { MaluTheme { SetupScreen(graph, setup) } }

    @Test
    fun aNetworkThatIsNotKnownAsHomeIsAskedAboutOnceAfterALoginOverHttp() {
        // This VPN does not lead to the name, also once it is confirmed.
        graph.routing.onNetwork(NetworkFingerprint.Network("vpn", NetworkFingerprint.Kind.VPN))
        graph.servers.update { Server("http://homeassistant.local:8123/") }
        show(Setup.Choose)
        rule.onNodeWithTag("yes").performClick()
        rule.onNodeWithTag("yes").assertDoesNotExist()
        assertEquals(listOf("vpn"), graph.servers.server.value?.homeNetworks)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun afterALoginOverHttpsTheNetworkIsOnlyAskedAboutWhereTheServerIsOutOfReach() {
        val certificate = HeldCertificate.Builder().commonName("home").build()
        FakeHomeAssistant(certificate).use { home ->
            home.on["get_config"] = { socket, message -> socket.answer(message, """{"state":"RUNNING","internal_url":"http://192.168.1.20:8123"}""") }
            graph.load()
            graph.routing.onNetwork(NetworkFingerprint.Network("home", NetworkFingerprint.Kind.WIFI))
            graph.trust.accept(home.base, certificate.certificate)
            graph.scope.launch { graph.signIn(home.base, "code") }
            waitUntil("the local address") { graph.servers.server.value?.internalUrl != null }
            show(Setup.Failed)
            rule.onNodeWithText(rule.activity.getString(R.string.setup_failed)).assertIsDisplayed()
            rule.onNodeWithTag("yes").assertDoesNotExist()
        }
        rule.waitUntilExactlyOneExists(hasTestTag("yes"), 20_000)
        rule.onNodeWithText(rule.activity.getString(R.string.setup_away)).assertExists()
    }
}
