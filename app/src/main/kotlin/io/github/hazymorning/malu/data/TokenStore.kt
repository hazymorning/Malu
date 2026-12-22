package io.github.hazymorning.malu.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import androidx.core.util.AtomicFile
import io.github.hazymorning.malu.ha.HaJson
import io.github.hazymorning.malu.ha.Tokens
import kotlinx.serialization.Serializable
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** The login, sealed with a key the Android Keystore never lets out; the file is never backed up. */
class TokenStore(file: File) {
    private val atomic = AtomicFile(file)
    private var cached: Tokens? = null
    private var loaded = false

    @Synchronized
    fun exists(): Boolean = cached != null || (!loaded && atomic.baseFile.exists())

    /** The login; null when there is none. A Keystore that fails for now throws, and the next call tries again. */
    @Synchronized
    fun load(): Tokens? {
        if (loaded) return cached
        cached = try {
            open(atomic.readFully())
        } catch (e: FileNotFoundException) {
            null
        } catch (e: AEADBadTagException) {
            unreadable()
        } catch (e: KeyPermanentlyInvalidatedException) {
            unreadable()
        } catch (e: IllegalArgumentException) {
            unreadable()
        }
        loaded = true
        return cached
    }

    @Synchronized
    fun save(tokens: Tokens) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val plain = HaJson.encodeToString(Stored.serializer(), Stored(tokens.accessToken, tokens.refreshToken, tokens.expiresAt))
        atomic.write(cipher.iv + cipher.doFinal(plain.encodeToByteArray()))
        cached = tokens
        loaded = true
    }

    /** Takes over a renewed login, also where it cannot be stored. */
    @Synchronized
    fun renew(tokens: Tokens) {
        try {
            save(tokens)
        } catch (e: Exception) {
            // The one stored before stays good for the next renewal.
            cached = tokens
        }
    }

    @Synchronized
    fun clear() {
        atomic.delete()
        cached = null
        loaded = true
    }

    private fun open(bytes: ByteArray): Tokens {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, bytes, 0, IV_SIZE))
        val stored = HaJson.decodeFromString(Stored.serializer(), cipher.doFinal(bytes, IV_SIZE, bytes.size - IV_SIZE).decodeToString())
        return Tokens(stored.access, stored.refresh, stored.expires)
    }

    /** A file this device's key cannot open stays that way: it goes, and the user signs in again. */
    private fun unreadable(): Tokens? {
        atomic.delete()
        return null
    }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
        }.generateKey()
    }

    @Serializable
    private data class Stored(val access: String, val refresh: String, val expires: Long)

    companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "malu.login"
        const val FILE = "login.bin"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_SIZE = 12
        private const val TAG_BITS = 128
    }
}
