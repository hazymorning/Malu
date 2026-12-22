package io.github.hazymorning.malu

import android.app.Application
import android.os.SystemClock
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import io.github.hazymorning.malu.appupdate.ApkInstaller
import io.github.hazymorning.malu.appupdate.UpdateController
import io.github.hazymorning.malu.content.Cards
import io.github.hazymorning.malu.content.MaluStyle
import io.github.hazymorning.malu.content.Transfer
import io.github.hazymorning.malu.data.CatalogStore
import io.github.hazymorning.malu.data.DraftStore
import io.github.hazymorning.malu.data.FontStore
import io.github.hazymorning.malu.data.JsonFile
import io.github.hazymorning.malu.data.LegacyData
import io.github.hazymorning.malu.data.LibraryStore
import io.github.hazymorning.malu.data.Server
import io.github.hazymorning.malu.data.ServerStore
import io.github.hazymorning.malu.data.SettingsStore
import io.github.hazymorning.malu.data.StateCache
import io.github.hazymorning.malu.data.TokenStore
import io.github.hazymorning.malu.ha.AddressPolicy
import io.github.hazymorning.malu.ha.ConnectionStatus
import io.github.hazymorning.malu.ha.EntityStore
import io.github.hazymorning.malu.ha.HaConnection
import io.github.hazymorning.malu.ha.HomeReads
import io.github.hazymorning.malu.ha.LocalAddress
import io.github.hazymorning.malu.ha.NotConnectedException
import io.github.hazymorning.malu.ha.ServerTrust
import io.github.hazymorning.malu.ha.TrustedCertificate
import io.github.hazymorning.malu.ha.httpClient
import io.github.hazymorning.malu.ha.normalizeServerUrl
import io.github.hazymorning.malu.ui.dashboard.StartPicture
import io.github.hazymorning.malu.ui.theme.Appearance
import io.github.hazymorning.malu.web.Following
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonObject
import okhttp3.Cache
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.days

class AppGraph(private val app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val io = scope + Dispatchers.IO
    private val shared = File(app.filesDir, LegacyData.OWN)
    private val local = File(app.noBackupFilesDir, LegacyData.OWN)

    /** The certificates the user trusted for the server, beside those every authority vouches for. */
    val trust = ServerTrust { servers.server.value?.certificates.orEmpty() }
    val http: OkHttpClient by lazy { httpClient(trust) }
    val proxyHttp: OkHttpClient by lazy {
        http.newBuilder()
            .pingInterval(0, TimeUnit.MILLISECONDS)
            .cache(Cache(File(app.cacheDir, "${LegacyData.OWN}-http"), PROXY_CACHE_SIZE))
            .addNetworkInterceptor(::keepOutOfCache)
            .build()
    }
    val entities = EntityStore()
    val servers = ServerStore(File(local, ServerStore.FILE), io)
    private val tokens = TokenStore(File(local, TokenStore.FILE))
    val settings = SettingsStore(File(local, "settings.json"), io)
    val drafts = DraftStore(File(local, "drafts.json"), io)
    val library = LibraryStore(File(shared, "library.json"), io)
    val fonts = FontStore(File(shared, "fonts"))
    private val stateCache = StateCache(File(local, "states.json"), entities)
    private val login = Login(lazy { http }, tokens, servers) { routing }
    val auth get() = login.auth
    val connection: HaConnection = HaConnection(login.client, scope, { routing.candidates() }, login, entities)
    val routing: HomeRouting = HomeRouting(servers, connection)
    val catalog = CatalogStore(File(local, "catalog.json"), connection, io)
    val following = Following(connection::follow, scope)
    val onboarding =
        Onboarding(scope, connection, catalog, library, settings, { servers.server.value?.name }, { Cards.Texts(texts()) })
    private val apkInstaller = ApkInstaller(app)
    /** When the app was installed or last updated, which tells one build from the next. */
    @Suppress("DEPRECATION")
    private val build = lazy { app.packageManager.getPackageInfo(app.packageName, 0).lastUpdateTime }

    val version: String = BuildConfig.VERSION_NAME
    val startPicture = StartPicture(File(local, "start"), build, scope)

    val updates = UpdateController(
        lazy { http.newBuilder().followSslRedirects(false).build() },
        version,
        scope,
        File(app.cacheDir, "update"),
        apkInstaller::refusal,
        apkInstaller::install,
    )

    private val signedInState = MutableStateFlow(false)
    val signedIn: StateFlow<Boolean> = signedInState.asStateFlow()

    private val readyState = MutableStateFlow(false)
    /** The library, the fonts, the last states and the drafts are loaded, which is all the dashboard and the editor need. */
    val ready: StateFlow<Boolean> = readyState.asStateFlow()

    private var stopping: Job? = null
    private var leftAt = 0L

    fun load() {
        servers.load()
        settings.load()
        signedInState.value = servers.server.value != null && tokens.exists()
        scope.launch(Dispatchers.IO) {
            launch { catalog.load() }
            val blocks = launch {
                library.load()
                renewStyle()
            }
            joinAll(blocks, launch { fonts.load() }, launch { stateCache.load() }, launch { drafts.load() })
            following.resume(entities.snapshot.value.let { it.entities.keys + it.missing })
            if (signedIn.value) onboarding.ask()
            readyState.value = true
            Transfer.forgetShared(app.cacheDir)
        }
        scope.launch { connection.status.collect(::onStatus) }
        routing.watch(app)
        ProcessLifecycleOwner.get().lifecycle.addObserver(lifecycle)
        if (signedIn.value) {
            // The Keystore opens the login while the socket opens, so that the connection need not wait for it.
            scope.launch(Dispatchers.IO) {
                try {
                    tokens.load()
                } catch (e: Exception) {
                    // The connection reads the login again and meets the failure there.
                }
            }
            connection.start()
            stopLater()
        }
    }

    /** The settings a scene made in Home Assistant's editor keeps, read for a page with the login it never sees. */
    suspend fun sceneSettings(configId: String): JsonObject? {
        // The login goes only where the connection already logged in.
        val live = withTimeoutOrNull(READ_WAIT) { connection.status.first { it is ConnectionStatus.Connected } }
        val base = (live as? ConnectionStatus.Connected)?.baseUrl ?: throw NotConnectedException()
        val token = login.accessToken(base, refresh = false)
        if (!base.isHttps && base !in routing.candidates()) throw NotConnectedException()
        return HomeReads.scene(login.client.value, base, token, configId)
    }

    suspend fun signIn(base: HttpUrl, code: String) {
        val received = auth.exchange(base, code)
        // Once stored it counts, also when the user leaves the screen meanwhile.
        withContext(NonCancellable) {
            val trusted = trust.accepted()
            val network = if (base.isHttps) null else routing.network.value?.takeIf { it.homeBySignIn }?.id
            var switched = false
            withContext(Dispatchers.IO) {
                tokens.save(received)
                servers.update { current ->
                    val same = current != null &&
                        (current.url == base.toString() || AddressPolicy.sameServer(current.addresses, base))
                    switched = current != null && !same
                    val server = if (current != null && same) {
                        val upgraded = current.url.toHttpUrlOrNull()?.let { AddressPolicy.isUpgrade(it, base) } == true
                        current.copy(url = if (upgraded) base.toString() else current.url, lastUrl = base.toString())
                    } else {
                        Server(url = base.toString(), lastUrl = base.toString())
                    }
                    (if (network != null) server.withHomeNetwork(network) else server).trusting(trusted)
                }
            }
            if (switched) leaveHome()
            trust.forgetAccepted()
            routing.reset()
            connection.stop()
            signedInState.value = true
            connection.start()
            onboarding.ask()
        }
    }

    /** Keeps the certificate the server shows now in place of the one trusted before at its address, and connects. */
    fun trustNewCertificate(changed: ConnectionStatus.CertificateChanged) {
        val trusted = TrustedCertificate(changed.host, changed.port, ServerTrust.sha256(changed.certificate))
        servers.update { it?.trusting(listOf(trusted)) }
        connection.retry()
    }

    /** Logs out and forgets the server; the stylesheets, modules and scripts stay. Once begun, it is done to its end. */
    suspend fun signOut() = withContext(NonCancellable) {
        val base = routing.baseUrl()
        leaveHome()
        login.end(base)
        servers.update { null }
        withContext(Dispatchers.IO) { Transfer.forgetShared(app.cacheDir) }
        withContext(Dispatchers.Main) {
            // Whatever the sign-in page, or a proxy in front of the server, kept in cookies goes with the login.
            runCatching { CookieManager.getInstance().removeAllCookies(null) }
        }
        trust.forgetAccepted()
        routing.reset()
        onboarding.reset()
        signedInState.value = false
    }

    /** Drops all the app holds of the home it leaves, so that none of it goes to the next one. */
    private suspend fun leaveHome() {
        connection.stop()
        entities.clear()
        withContext(Dispatchers.IO) {
            stateCache.clear()
            startPicture.forget()
            catalog.clear()
            try {
                proxyHttp.cache?.evictAll()
            } catch (e: IOException) {
                // Leaving goes on: a file the system does not let go of now goes when the cache is full.
            }
        }
        withContext(Dispatchers.Main) {
            try {
                WebStorage.getInstance().deleteAllData()
                WebView(app).apply { clearCache(true) }.destroy()
            } catch (e: Exception) {
                // Without a working WebView, no page kept anything.
            }
        }
    }

    /** Of what a page fetches from the home only files that stay the same go to the disk. */
    private fun keepOutOfCache(chain: Interceptor.Chain): Response {
        val url = chain.request().url
        val response = chain.proceed(chain.request())
        val home = servers.server.value?.addresses.orEmpty().any { it.host == url.host && it.port == url.port }
        val kept = !home || STATIC_PATHS.any(url.encodedPath::startsWith)
        return if (kept) response else response.newBuilder().header("Cache-Control", "no-store").build()
    }

    private fun texts() = Appearance.localized(app, settings.settings.value)

    /** Gives the Malu parts the user left unchanged their current release, once for each build of the app. */
    private fun renewStyle() {
        val renewed = JsonFile(File(local, "style-build.json"), Long.serializer())
        val build = build.value
        if (renewed.read() == build) return
        library.update { MaluStyle.renewed(it, Cards.Texts(texts())) }
        if (library.flush()) renewed.tryWrite(build)
    }

    private fun onStatus(status: ConnectionStatus) {
        routing.checkPlain()
        if (status !is ConnectionStatus.Connected) return
        servers.update { it?.copy(lastUrl = status.baseUrl.toString()) }
        val trusted = routing.trusts(status.baseUrl)
        scope.launch { refreshServerInfo(trusted) }
        scope.launch {
            withTimeoutOrNull(CONNECT_WAIT) { entities.snapshot.first { it.live } }
            catalog.refreshIfOlderThan(CATALOG_AGE)
        }
    }

    /** Takes over the home's name, and the addresses it names where the user set none; http only to a local address. */
    private suspend fun refreshServerInfo(trusted: Boolean) {
        val config = HomeReads.config(connection) ?: return
        suspend fun checked(address: String?) = address?.let(::normalizeServerUrl)
            ?.takeIf { withContext(Dispatchers.IO) { LocalAddress.allowed(it) } }?.toString()
        val internal = if (trusted) checked(config.internalUrl) else null
        val external = if (trusted) checked(config.externalUrl) else null
        servers.update { server ->
            val renamed = server?.copy(name = config.name ?: server.name)
            when {
                renamed == null || renamed.addressesSet || !trusted -> renamed
                else -> renamed.copy(internalUrl = internal, externalUrl = external)
            }
        }
    }

    fun save() {
        scope.launch(Dispatchers.IO) {
            library.flush()
            stateCache.flush()
            drafts.flush()
        }
    }

    private val lifecycle = object : DefaultLifecycleObserver {
        override fun onStart(owner: LifecycleOwner) {
            stopping?.cancel()
            // The grace period stands still while the phone sleeps, and the connection seldom outlives that.
            if (SystemClock.elapsedRealtime() - leftAt > BACKGROUND_GRACE) connection.stop()
            if (signedIn.value) connection.start()
            updates.setInFront(true)
        }

        override fun onStop(owner: LifecycleOwner) {
            updates.setInFront(false)
            stopLater()
        }
    }

    /** Stops the connection after a grace period, on the main thread where it also starts. */
    private fun stopLater() {
        leftAt = SystemClock.elapsedRealtime()
        stopping?.cancel()
        stopping = scope.launch(Dispatchers.Main) {
            delay(BACKGROUND_GRACE)
            connection.stop()
        }
    }

    private companion object {
        const val PROXY_CACHE_SIZE = 32L * 1024 * 1024
        /** Home Assistant's frontend, icons and fonts, the cards HACS installs, and photos such as those of rooms and people. */
        val STATIC_PATHS = listOf("/frontend_latest/", "/frontend_es5/", "/static/", "/hacsfiles/", "/api/image/serve/")
        const val CONNECT_WAIT = 20_000L
        const val READ_WAIT = 5_000L
        /** The start itself needs no catalog, and a screen that shows it asks for a newer one. */
        val CATALOG_AGE = 1.days
        const val BACKGROUND_GRACE = 60_000L
    }
}
