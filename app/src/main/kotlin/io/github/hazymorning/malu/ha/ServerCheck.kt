package io.github.hazymorning.malu.ha

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.security.cert.X509Certificate

object ServerCheck {
    enum class Problem { INVALID, INSECURE, UNREACHABLE, NOT_HOME_ASSISTANT }

    sealed interface Result {
        data class Ok(val url: HttpUrl) : Result
        data class Failed(val problem: Problem, val host: String) : Result

        data class Untrusted(val url: HttpUrl, val certificate: X509Certificate) : Result
    }

    suspend fun check(http: OkHttpClient, trust: ServerTrust, input: String): Result = withContext(Dispatchers.IO) {
        val text = input.trim()
        var url = normalizeServerUrl(text) ?: return@withContext Result.Failed(Problem.INVALID, text)
        // Without a scheme, a name outside the home network most likely means https.
        if (!text.contains("://") && !LocalAddress.isLocalName(url.host)) {
            url = normalizeServerUrl("https://$text") ?: url
        }
        if (!LocalAddress.allowed(url)) return@withContext Result.Failed(Problem.INSECURE, url.host)
        val request = Request.Builder().url(url.newBuilder().encodedPath("/auth/providers").build()).build()
        try {
            http.newCall(request).await { response ->
                if (response.isSuccessful && response.peekBody(ANSWER_LIMIT).string().contains("\"providers\"")) {
                    val reached = response.request.url
                    Result.Ok(if (AddressPolicy.isUpgrade(url, reached)) reached.newBuilder().encodedPath("/").query(null).build() else url)
                } else {
                    Result.Failed(Problem.NOT_HOME_ASSISTANT, url.host)
                }
            }
        } catch (e: IOException) {
            // A host with several addresses may report the failure of another address, so the trust says what it refused.
            trust.refusal(url)?.let { Result.Untrusted(url, it) } ?: Result.Failed(Problem.UNREACHABLE, url.host)
        }
    }

    private const val ANSWER_LIMIT = 64 * 1024L
}
