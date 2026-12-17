package app.smartconvo.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encryption at rest for document text, names and chat history.
 *
 * Envelope scheme: a random 256-bit data key encrypts the values (AES-GCM, fast, in memory);
 * the data key itself is stored only wrapped by a non-exportable AES key in the Android Keystore
 * (hardware-backed where the phone has it). Copying the app's files off the phone gives
 * ciphertext only. Values carry a "v1:" prefix so older plain rows still read and are upgraded.
 */
class Vault private constructor(private val dataKey: SecretKey) {

    fun seal(plain: String?): String? {
        if (plain == null) return null
        val iv = ByteArray(IV).also { random.nextBytes(it) }
        val c = Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, dataKey, GCMParameterSpec(TAG_BITS, iv)) }
        val ct = c.doFinal(plain.toByteArray(Charsets.UTF_8))
        return PREFIX + Base64.encodeToString(iv + ct, Base64.NO_WRAP)
    }

    fun open(stored: String?): String? {
        if (stored == null || !stored.startsWith(PREFIX)) return stored
        val raw = Base64.decode(stored.substring(PREFIX.length), Base64.NO_WRAP)
        val c = Cipher.getInstance(TRANSFORM).apply { init(Cipher.DECRYPT_MODE, dataKey, GCMParameterSpec(TAG_BITS, raw, 0, IV)) }
        return String(c.doFinal(raw, IV, raw.size - IV), Charsets.UTF_8)
    }

    /** Same envelope for whole files (the kept original of a document): IV followed by ciphertext. */
    fun sealBytes(plain: ByteArray): ByteArray {
        val iv = ByteArray(IV).also { random.nextBytes(it) }
        val c = Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, dataKey, GCMParameterSpec(TAG_BITS, iv)) }
        return iv + c.doFinal(plain)
    }

    fun openBytes(sealed: ByteArray): ByteArray {
        val c = Cipher.getInstance(TRANSFORM).apply { init(Cipher.DECRYPT_MODE, dataKey, GCMParameterSpec(TAG_BITS, sealed, 0, IV)) }
        return c.doFinal(sealed, IV, sealed.size - IV)
    }


    companion object {
        private const val PREFIX = "v1:"
        private const val TRANSFORM = "AES/GCM/NoPadding"
        private const val IV = 12
        private const val TAG_BITS = 128
        private const val WRAP_ALIAS = "smartconvo.vault.wrap"
        private const val PREFS = "vault"
        private val random = SecureRandom()
        @Volatile private var instance: Vault? = null

        fun get(context: Context): Vault = instance ?: synchronized(this) {
            instance ?: Vault(loadDataKey(context.applicationContext)).also { instance = it }
        }

        private fun wrapKey(): SecretKey {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            (ks.getKey(WRAP_ALIAS, null) as? SecretKey)?.let { return it }
            val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            gen.init(
                KeyGenParameterSpec.Builder(WRAP_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            return gen.generateKey()
        }

        private fun loadDataKey(context: Context): SecretKey {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val wrap = wrapKey()
            prefs.getString("dk", null)?.let { saved ->
                val raw = Base64.decode(saved, Base64.NO_WRAP)
                val c = Cipher.getInstance(TRANSFORM).apply { init(Cipher.DECRYPT_MODE, wrap, GCMParameterSpec(TAG_BITS, raw, 0, IV)) }
                return SecretKeySpec(c.doFinal(raw, IV, raw.size - IV), "AES")
            }
            val key = ByteArray(32).also { random.nextBytes(it) }
            val c = Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, wrap) } // Keystore picks the IV
            val wrapped = c.iv + c.doFinal(key)
            prefs.edit().putString("dk", Base64.encodeToString(wrapped, Base64.NO_WRAP)).commit()
            return SecretKeySpec(key, "AES").also { key.fill(0) }
        }
    }
}
