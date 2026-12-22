package io.github.hazymorning.malu.ha

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

@Serializable
data class Tokens(
    @SerialName("access") val accessToken: String,
    @SerialName("refresh") val refreshToken: String,
    @SerialName("expires") val expiresAt: Long,
)

/** The server refused a code or refresh token: only a new login helps. */
class AuthRejectedException(message: String) : Exception(message)

/**
 * Home Assistant only accepts a redirect URI on the client ID's host, and this app has no website, so both sit on a
 * `localhost` name.
 */
class HaAuth(client: Lazy<OkHttpClient>) {
    private val http by client

    fun authorizeUrl(base: HttpUrl, state: String): HttpUrl = base.newBuilder()
        .encodedPath("/auth/authorize")
        .addQueryParameter("response_type", "code")
        .addQueryParameter("client_id", CLIENT_ID)
        .addQueryParameter("redirect_uri", REDIRECT_URI)
        .addQueryParameter("state", state)
        .build()

    fun codeFromRedirect(url: String, state: String): Result<String>? {
        val parsed = url.toHttpUrlOrNull() ?: return null
        if (parsed.host != REDIRECT_HOST || parsed.encodedPath != REDIRECT_PATH) return null
        val code = parsed.queryParameter("code")
        return when {
            parsed.queryParameter("state") != state -> Result.failure(AuthRejectedException("state"))
            code.isNullOrEmpty() -> Result.failure(AuthRejectedException(parsed.queryParameter("error") ?: "code"))
            else -> Result.success(code)
        }
    }

    suspend fun exchange(base: HttpUrl, code: String): Tokens {
        val response = token(base, FormBody.Builder().add("grant_type", "authorization_code").add("code", code))
        return Tokens(response.accessToken, response.refreshToken ?: throw AuthRejectedException("refresh_token"), expiry(response))
    }

    suspend fun refresh(base: HttpUrl, tokens: Tokens): Tokens {
        val form = FormBody.Builder().add("grant_type", "refresh_token").add("refresh_token", tokens.refreshToken)
        val response = token(base, form)
        return tokens.copy(accessToken = response.accessToken, expiresAt = expiry(response))
    }

    suspend fun revoke(base: HttpUrl, refreshToken: String) {
        val request = Request.Builder()
            .url(base.newBuilder().encodedPath("/auth/revoke").build())
            .post(FormBody.Builder().add("token", refreshToken).build())
            .build()
        http.newCall(request).await { response -> if (!response.isSuccessful) throw IOException("HTTP ${response.code}") }
    }

    /**
     * Only Home Assistant's own answers that the grant is void end the login; anything else, such as a proxy in front
     * of the server that refuses the request, leaves the next address to be tried.
     */
    private suspend fun token(base: HttpUrl, form: FormBody.Builder): TokenResponse {
        val request = Request.Builder()
            .url(base.newBuilder().encodedPath("/auth/token").build())
            .post(form.add("client_id", CLIENT_ID).build())
            .build()
        return http.newCall(request).await { response ->
            if (response.code == 400 || response.code == 403) {
                val error = errorOf(response.body.text(ANSWER_LIMIT))
                if (error != null && error in REJECTIONS) throw AuthRejectedException(error)
            }
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            try {
                HaJson.decodeFromString(TokenResponse.serializer(), response.body.text(ANSWER_LIMIT))
            } catch (e: SerializationException) {
                throw IOException("Not a token", e)
            }
        }
    }

    private fun errorOf(body: String): String? = try {
        (HaJson.parseToJsonElement(body) as? JsonObject)?.text("error")
    } catch (e: SerializationException) {
        null
    }

    private fun expiry(response: TokenResponse) = System.currentTimeMillis() + response.expiresIn * 1000L

    @Serializable
    private data class TokenResponse(
        @SerialName("access_token") val accessToken: String,
        @SerialName("expires_in") val expiresIn: Long,
        @SerialName("refresh_token") val refreshToken: String? = null,
    )

    companion object {
        private const val REDIRECT_HOST = "malu.localhost"
        private const val REDIRECT_PATH = "/auth-callback"
        const val CLIENT_ID = "https://$REDIRECT_HOST/"
        const val REDIRECT_URI = "https://$REDIRECT_HOST$REDIRECT_PATH"
        private const val ANSWER_LIMIT = 16L * 1024
        private val REJECTIONS = setOf("invalid_grant", "invalid_request", "access_denied")
    }
}
