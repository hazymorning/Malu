package io.github.hazymorning.malu

import io.github.hazymorning.malu.data.Server
import io.github.hazymorning.malu.data.ServerStore
import io.github.hazymorning.malu.data.TokenStore
import io.github.hazymorning.malu.ha.AddressPolicy
import io.github.hazymorning.malu.ha.AuthRejectedException
import io.github.hazymorning.malu.ha.Credentials
import io.github.hazymorning.malu.ha.HaAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

/** The login at Home Assistant: which address it goes to, how it is renewed, and how it ends. */
class Login(
    http: Lazy<OkHttpClient>,
    private val tokens: TokenStore,
    private val servers: ServerStore,
    private val routing: () -> HomeRouting,
) : Credentials {
    /** What carries the login goes to the address it was meant for and nowhere else. */
    val client = lazy { http.value.newBuilder().followRedirects(false).followSslRedirects(false).addInterceptor(::upgradeOnly).build() }
    val auth = HaAuth(client)
    private val quickAuth =
        HaAuth(lazy { client.value.newBuilder().connectTimeout(QUICK_CONNECT_TIMEOUT, TimeUnit.MILLISECONDS).build() })
    private val renewing = Mutex()

    override suspend fun accessToken(base: HttpUrl, refresh: Boolean): String = renewing.withLock {
        val current = withContext(Dispatchers.IO) { tokens.load() } ?: throw AuthRejectedException("signed out")
        if (!refresh && current.expiresAt - System.currentTimeMillis() > TOKEN_MARGIN) return current.accessToken
        val targets = targets(base, servers.server.value ?: throw AuthRejectedException("signed out"))
        // Only a new login helps where an http address refused this one and no https address is left.
        if (targets.isEmpty() && routing().refused(base)) throw AuthRejectedException("refused")
        var failure: Exception = IOException("no address")
        for ((target, via) in targets) {
            try {
                val renewed = via.refresh(target, current)
                withContext(Dispatchers.IO) { tokens.renew(renewed) }
                return renewed.accessToken
            } catch (e: IOException) {
                failure = e
            }
        }
        throw failure
    }

    override fun refused(base: HttpUrl) {
        if (!base.isHttps) routing().refusedOverHttp(base)
    }

    /** Ends the login that [base] gave: the phone forgets it, and the server too if it can be reached. */
    suspend fun end(base: HttpUrl?) = withContext(Dispatchers.IO) {
        // A login the Keystore cannot open now is not revoked; signing out goes on all the same.
        val stored = runCatching { tokens.load() }.getOrNull()
        val server = servers.server.value
        if (base != null && server != null && stored != null) {
            // Signing out on this phone must not depend on the server hearing about it.
            withTimeoutOrNull(REVOKE_TIMEOUT) {
                for ((target, via) in targets(base, server)) {
                    try {
                        via.revoke(target, stored.refreshToken)
                        break
                    } catch (e: IOException) {
                        continue
                    }
                }
            }
        }
        tokens.clear()
    }

    /** Where the login that [base] gave may be renewed or revoked from here: https first, at home only for a moment. */
    private fun targets(base: HttpUrl, server: Server): List<Pair<HttpUrl, HaAuth>> {
        val bases = routing().refreshBases(base, server)
        val fallback = bases.any { !it.isHttps }
        return bases.map { it to if (fallback && it.isHttps) quickAuth else auth }
    }

    private fun upgradeOnly(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)
        if (!response.isRedirect) return response
        val next = response.header("Location")?.let(request.url::resolve) ?: return response
        if (!AddressPolicy.isUpgrade(request.url, next) || request.method != "GET" && response.code !in KEEPS_METHOD) return response
        response.close()
        return chain.proceed(request.newBuilder().url(next).build())
    }

    private companion object {
        val KEEPS_METHOD = setOf(307, 308)
        const val TOKEN_MARGIN = 60_000L
        const val REVOKE_TIMEOUT = 5_000L
        /** From inside the home, an address outside either answers at once or its router leads nowhere. */
        const val QUICK_CONNECT_TIMEOUT = 500L
    }
}
