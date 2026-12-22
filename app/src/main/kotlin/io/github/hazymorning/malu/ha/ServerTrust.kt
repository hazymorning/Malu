package io.github.hazymorning.malu.ha

import android.annotation.SuppressLint
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl
import java.net.Socket
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSession
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509ExtendedTrustManager

/** A server's own certificate that the user trusted at one host and port, by the SHA-256 of the certificate in hex. */
@Serializable
data class TrustedCertificate(val host: String, val port: Int, val sha256: String)

/** The server at [host] and [port] shows a [certificate] that no authority vouches for, not the one the user trusted. */
internal class CertificateChangedException(
    val host: String,
    val port: Int,
    val certificate: X509Certificate,
    cause: CertificateException,
) : CertificateException("The certificate at $host:$port changed", cause)

/**
 * The [CertificateChangedException] behind a failed connection. TLS reports it inside its own exception, and a host with
 * several addresses may report the failure of another address, with this one beside it.
 */
internal fun Throwable.certificateChange(): CertificateChangedException? =
    this as? CertificateChangedException ?: cause?.certificateChange() ?: suppressed.firstNotNullOfOrNull { it.certificateChange() }

/**
 * The trust of every connection: the platform's, and beside it the certificates the user trusted for a server that no
 * authority vouches for, each only at its own host and port. [stored] gives those kept with the server. TLS is set up
 * by the first connection, which keeps it off the main thread at the start.
 */
class ServerTrust(private val stored: () -> Collection<TrustedCertificate>) {
    private val accepted = ConcurrentHashMap.newKeySet<TrustedCertificate>()
    private val refused = ConcurrentHashMap<String, X509Certificate>()

    val platform: X509ExtendedTrustManager by lazy {
        TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            .apply { init(null as KeyStore?) }
            .trustManagers.filterIsInstance<X509ExtendedTrustManager>().first()
    }

    val socketFactory: SSLSocketFactory by lazy {
        SSLContext.getInstance("TLS").apply { init(null, arrayOf(Manager()), null) }.socketFactory
    }

    /** Takes a trusted certificate whatever names it holds, and leaves every other one to [names]. */
    fun hostnameVerifier(names: HostnameVerifier) = HostnameVerifier { host, session ->
        val leaf = session.peerCertificates.firstOrNull() as? X509Certificate
        when {
            leaf != null && trusts(host, session.peerPort, leaf) -> true
            names.verify(host, session) -> true
            else -> {
                leaf?.let { refused[key(host, session.peerPort)] = it }
                false
            }
        }
    }

    fun trusts(host: String, port: Int, certificate: X509Certificate): Boolean {
        val trusted = TrustedCertificate(host, port, sha256(certificate))
        return trusted in accepted || trusted in stored()
    }

    /** Trusts [certificate] at [url]'s host and port while the app runs; signing in keeps it with the server. */
    fun accept(url: HttpUrl, certificate: X509Certificate) {
        accepted += TrustedCertificate(url.host, url.port, sha256(certificate))
    }

    fun accepted(): Set<TrustedCertificate> = accepted.toSet()

    fun forgetAccepted() = accepted.clear()

    /** The certificate that [url]'s host and port showed when it was last refused; each refusal is told once. */
    fun refusal(url: HttpUrl): X509Certificate? = refused.remove(key(url.host, url.port))

    private fun check(chain: Array<X509Certificate>, session: SSLSession?, platformCheck: () -> Unit) {
        val leaf = chain.firstOrNull()
        val host = session?.peerHost
        if (leaf != null && host != null && trusts(host, session.peerPort, leaf)) return
        try {
            platformCheck()
        } catch (e: CertificateException) {
            if (leaf == null || host == null) throw e
            val port = session.peerPort
            refused[key(host, port)] = leaf
            val trustedAnother = (accepted + stored()).any { it.host == host && it.port == port }
            throw if (trustedAnother) CertificateChangedException(host, port, leaf, e) else e
        }
    }

    // It adds only the exact certificates the user trusted and leaves every other check to the platform.
    @SuppressLint("CustomX509TrustManager")
    private inner class Manager : X509ExtendedTrustManager() {
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String, socket: Socket) =
            check(chain, (socket as? SSLSocket)?.handshakeSession) { platform.checkServerTrusted(chain, authType, socket) }

        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String, engine: SSLEngine) =
            check(chain, engine.handshakeSession) { platform.checkServerTrusted(chain, authType, engine) }

        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) =
            platform.checkServerTrusted(chain, authType)

        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String, socket: Socket) =
            platform.checkClientTrusted(chain, authType, socket)

        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String, engine: SSLEngine) =
            platform.checkClientTrusted(chain, authType, engine)

        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) =
            platform.checkClientTrusted(chain, authType)

        override fun getAcceptedIssuers(): Array<X509Certificate> = platform.acceptedIssuers
    }

    companion object {
        fun sha256(certificate: X509Certificate): String =
            MessageDigest.getInstance("SHA-256").digest(certificate.encoded).toHexString()

        /** The SHA-256 as servers and browsers show it: in pairs, eight to a line. */
        fun fingerprint(certificate: X509Certificate): String =
            sha256(certificate).uppercase().chunked(2).chunked(8).joinToString("\n") { it.joinToString(":") }

        private fun key(host: String, port: Int) = "$host:$port"
    }
}
