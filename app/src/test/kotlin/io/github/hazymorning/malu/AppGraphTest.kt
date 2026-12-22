package io.github.hazymorning.malu

import android.app.Application
import android.os.Looper
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import io.github.hazymorning.malu.data.LegacyData
import io.github.hazymorning.malu.data.ServerStore
import io.github.hazymorning.malu.data.TokenStore
import io.github.hazymorning.malu.ha.ConnectionStatus
import io.github.hazymorning.malu.ha.FakeHomeAssistant
import io.github.hazymorning.malu.ha.NetworkFingerprint
import kotlinx.coroutines.cancel
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import mockwebserver3.MockResponse
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.net.ServerSocket
import java.nio.channels.SocketChannel
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger

/** The app without its screens, from the first login on, against a home that answers over https. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AppGraphTest {
    @get:Rule val keystore = FakeKeystore()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val local = File(app.noBackupFilesDir, LegacyData.OWN)
    private val certificate = HeldCertificate.Builder().commonName("home").build()
    private val home = FakeHomeAssistant(certificate)
    private val graph by lazy { AppGraph(app).also { it.load() } }

    @After
    fun stop() {
        graph.end()
        home.close()
    }

    private fun signIn() {
        graph.trust.accept(home.base, certificate.certificate)
        graph.scope.launch { graph.signIn(home.base, "code") }
        until("the connection") { graph.connection.status.value is ConnectionStatus.Connected }
    }

    @Test
    fun signingInConnectsAndSigningOutForgetsTheHome() {
        signIn()
        assertTrue(graph.signedIn.value)
        until("the files") { File(local, ServerStore.FILE).exists() && File(local, "catalog.json").exists() }
        assertTrue(File(local, TokenStore.FILE).exists())

        val out = graph.scope.launch { graph.signOut() }
        until("the sign-out") { out.isCompleted }
        assertFalse(graph.signedIn.value)
        assertEquals(ConnectionStatus.Idle, graph.connection.status.value)
        assertTrue("the server forgets the login: ${home.forms}", home.forms.last().startsWith("token="))
        until("the files to go") { local.list().orEmpty().none { it in setOf(ServerStore.FILE, TokenStore.FILE, "catalog.json", "states.json") } }
    }

    @Test
    fun aSignInWhoseScreenIsLeftWhileItIsStoredIsDoneAllTheSame() {
        graph.trust.accept(home.base, certificate.certificate)
        val storing = CountDownLatch(1)
        val goOn = CountDownLatch(1)
        keystore.asked = {
            storing.countDown()
            goOn.await()
        }
        val screen = graph.scope.launch { graph.signIn(home.base, "code") }
        until("the login to be stored") { storing.count == 0L }
        screen.cancel()
        goOn.countDown()
        until("the sign-in") { graph.signedIn.value }
        until("the connection") { graph.connection.status.value is ConnectionStatus.Connected }
    }

    @Test
    fun aSignOutWhoseScreenIsLeftIsDoneAllTheSame() {
        signIn()
        val asked = CountDownLatch(1)
        val goOn = CountDownLatch(1)
        home.at["/auth/revoke"] = {
            asked.countDown()
            goOn.await()
            MockResponse()
        }
        val screen = graph.scope.launch { graph.signOut() }
        until("the server to hear of it") { asked.count == 0L }
        screen.cancel()
        goOn.countDown()
        until("the sign-out") { !graph.signedIn.value }
        assertFalse(File(local, TokenStore.FILE).exists())
    }

    @Test
    fun aLoginThatCannotBeStoredIsNone() {
        graph.trust.accept(home.base, certificate.certificate)
        keystore.asked = { error("Keystore operation failed") }
        var failure: Throwable? = null
        val signIn = graph.scope.launch { failure = runCatching { graph.signIn(home.base, "code") }.exceptionOrNull() }
        until("the sign-in") { signIn.isCompleted }
        assertEquals("Keystore operation failed", failure?.message)
        assertFalse(graph.signedIn.value)
        assertEquals(ConnectionStatus.Idle, graph.connection.status.value)
    }
    @Test
    fun afterTheMinuteAwayTheConnectionStartsAnewAlsoWhenThePhoneSleptThroughIt() {
        signIn()
        val shown = ProcessLifecycleOwner.get().lifecycle as LifecycleRegistry
        fun away(time: Duration) {
            shown.currentState = Lifecycle.State.CREATED
            ShadowSystemClock.simulateDeepSleep(time)
            shown.currentState = Lifecycle.State.STARTED
        }
        shown.currentState = Lifecycle.State.STARTED
        away(Duration.ofSeconds(30))
        assertTrue(graph.connection.status.value is ConnectionStatus.Connected)
        away(Duration.ofMinutes(5))
        until("a new connection") { home.logins.value == 2 }
    }

    @Test
    fun aRenewedLoginIsUsedThoughItCannotBeStored() {
        home.lasts = 1
        val stored = AtomicInteger()
        keystore.asked = { if (stored.incrementAndGet() > 1) error("Keystore operation failed") }
        signIn()
        assertTrue("$stored", stored.get() > 1)
    }

    @Test
    fun atHomeASilentAddressOutsideHoldsTheRenewalUpOnlyBriefly() {
        FakeHomeAssistant().use { local ->
            silent().use { outside ->
                graph.routing.onNetwork(NetworkFingerprint.Network("home", NetworkFingerprint.Kind.WIFI, router = true))
                graph.scope.launch { graph.signIn(local.base, "code") }
                until("the connection") { local.logins.value == 1 }
                graph.servers.update { it?.copy(externalUrl = "https://localhost:${outside.localPort}/", addressesSet = true) }
                local.valid.clear()
                val start = System.nanoTime()
                graph.connection.retry(closeSession = true)
                until("the renewed login") { local.logins.value == 2 }
                val waited = (System.nanoTime() - start) / 1_000_000
                assertTrue("$waited ms", waited in 400 until 2_000)
            }
        }
    }

    /** Takes no connection and refuses none, as an address does behind a router that leads nowhere from inside. */
    private fun silent() = ServerSocket(0, 1).also { full ->
        repeat(4) { SocketChannel.open().apply { configureBlocking(false) }.connect(full.localSocketAddress) }
    }
}

/** Waits for [done] while the main thread goes on. */
private fun until(what: String, done: () -> Boolean) {
    val end = System.nanoTime() + 20_000_000_000
    while (!done()) {
        shadowOf(Looper.getMainLooper()).idle()
        check(System.nanoTime() < end) { "waited for $what" }
        Thread.sleep(5)
    }
}

/** Ends all the app does, and waits for it, so that nothing of it reaches into the next test. */
internal fun AppGraph.end() {
    scope.cancel()
    until("the end of the app") { scope.coroutineContext.job.isCompleted }
}
