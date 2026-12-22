package io.github.hazymorning.malu.web

import io.github.hazymorning.malu.data.CappedStream
import io.github.hazymorning.malu.ha.LocalAddress
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.io.InputStream

/**
 * Fetches the pictures of other servers, which a page may not reach itself. Only an address that Home Assistant names, one
 * of [named], is asked for; where that redirects, the picture may come from anywhere but the home.
 */
internal class PictureProxy(client: Lazy<OkHttpClient>, private val named: () -> Set<HttpUrl>) {
    private val http by lazy { client.value.newBuilder().addNetworkInterceptor(::stayOutOfHome).build() }

    sealed interface Answer {
        class Picture(val type: String, val body: InputStream) : Answer
        class Refused(val code: Int, val reason: String) : Answer
    }

    fun fetch(source: String?): Answer {
        val target = source?.toHttpUrlOrNull()?.takeIf { it in named() } ?: return Answer.Refused(403, "Forbidden")
        return try {
            val response = http.newCall(Request.Builder().url(target).header("Accept", "image/*").build()).execute()
            val type = response.body.contentType()
            if (!response.isSuccessful || type?.type != "image" || response.body.contentLength() > MOST_BYTES) {
                response.close()
                return Answer.Refused(if (response.isSuccessful) 415 else 502, "Not A Picture")
            }
            Answer.Picture("${type.type}/${type.subtype}", CappedStream(response.body.byteStream(), MOST_BYTES))
        } catch (e: IOException) {
            Answer.Refused(502, "Bad Gateway")
        }
    }

    /** A request alone may switch something at home, so there each address needs a name. */
    private fun stayOutOfHome(chain: Interceptor.Chain): Response {
        val address = chain.connection()?.route()?.socketAddress?.address
        if (chain.request().url !in named() && (address == null || LocalAddress.isPrivate(address))) throw IOException("Not named: $address")
        return chain.proceed(chain.request())
    }

    private companion object {
        const val MOST_BYTES = 20L * 1024 * 1024
    }
}
