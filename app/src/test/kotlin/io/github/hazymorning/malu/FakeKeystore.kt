package io.github.hazymorning.malu

import org.junit.rules.ExternalResource
import java.io.InputStream
import java.io.OutputStream
import java.security.Key
import java.security.KeyStoreSpi
import java.security.Provider
import java.security.SecureRandom
import java.security.Security
import java.security.cert.Certificate
import java.security.spec.AlgorithmParameterSpec
import java.util.Collections
import java.util.Date
import java.util.Enumeration
import javax.crypto.KeyGeneratorSpi
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

/** Android's Keystore as far as the login needs it, which Robolectric lacks: one key, held while a test runs. */
class FakeKeystore : ExternalResource() {
    private var key: SecretKey? = null

    /** Runs whenever the app turns to the Keystore, and may fail or take its time as a real one does. */
    @Volatile var asked: () -> Unit = {}

    override fun before() {
        Security.addProvider(Keys())
    }

    override fun after() = Security.removeProvider(NAME)

    private inner class Keys : Provider(NAME, 1.0, "") {
        init {
            offer("KeyStore", NAME) { Store() }
            offer("KeyGenerator", "AES") { Generator() }
        }

        private fun offer(type: String, algorithm: String, create: () -> Any) =
            putService(object : Service(this, type, algorithm, NAME, null, null) {
                override fun newInstance(parameter: Any?): Any = create()
            })
    }

    private inner class Generator : KeyGeneratorSpi() {
        override fun engineInit(random: SecureRandom?) = Unit
        override fun engineInit(params: AlgorithmParameterSpec?, random: SecureRandom?) = Unit
        override fun engineInit(keysize: Int, random: SecureRandom?) = Unit
        override fun engineGenerateKey(): SecretKey = SecretKeySpec(ByteArray(32).also(SecureRandom()::nextBytes), "AES").also { key = it }
    }

    private inner class Store : KeyStoreSpi() {
        override fun engineLoad(stream: InputStream?, password: CharArray?) = asked()
        override fun engineGetKey(alias: String?, password: CharArray?): Key? = key
        override fun engineAliases(): Enumeration<String> = Collections.emptyEnumeration()
        override fun engineContainsAlias(alias: String?) = key != null
        override fun engineIsKeyEntry(alias: String?) = key != null
        override fun engineSize() = if (key == null) 0 else 1
        override fun engineDeleteEntry(alias: String?) = Unit
        override fun engineGetCertificateChain(alias: String?): Array<Certificate>? = null
        override fun engineGetCertificate(alias: String?): Certificate? = null
        override fun engineGetCertificateAlias(cert: Certificate?): String? = null
        override fun engineGetCreationDate(alias: String?): Date? = null
        override fun engineIsCertificateEntry(alias: String?) = false
        override fun engineSetKeyEntry(alias: String?, key: Key?, password: CharArray?, chain: Array<out Certificate>?) = Unit
        override fun engineSetKeyEntry(alias: String?, key: ByteArray?, chain: Array<out Certificate>?) = Unit
        override fun engineSetCertificateEntry(alias: String?, cert: Certificate?) = Unit
        override fun engineStore(stream: OutputStream?, password: CharArray?) = Unit
    }

    private companion object {
        const val NAME = "AndroidKeyStore"
    }
}
