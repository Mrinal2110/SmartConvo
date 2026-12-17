package app.dore.desktop.security

import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encryption at rest for document text, names, chats, the kept originals and the sign-in session.
 * Same envelope as the Android app: a random 256-bit data key encrypts values with AES-GCM; values carry a
 * "v1:" prefix. The data key is stored only wrapped by [KeyProtector] (DPAPI on Windows).
 */
class Vault private constructor(private val dataKey: SecretKey) {

    fun seal(plain: String?): String? {
        if (plain == null) return null
        return PREFIX + b64.encodeToString(sealBytes(plain.toByteArray(Charsets.UTF_8)))
    }

    fun open(stored: String?): String? {
        if (stored == null || !stored.startsWith(PREFIX)) return stored
        return String(openBytes(b64d.decode(stored.substring(PREFIX.length))), Charsets.UTF_8)
    }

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
        private val random = SecureRandom()
        private val b64 = Base64.getEncoder()
        private val b64d = Base64.getDecoder()

        /** Opens the vault whose wrapped key lives in [dir]/vault.key, creating a new key the first time. */
        fun open(dir: File, protector: KeyProtector): Vault {
            dir.mkdirs()
            val file = File(dir, "vault.key")
            if (file.isFile) {
                val raw = protector.unprotect(b64d.decode(file.readText().trim()))
                return Vault(SecretKeySpec(raw, "AES")).also { raw.fill(0) }
            }
            val key = ByteArray(32).also { random.nextBytes(it) }
            val tmp = File(dir, "vault.key.tmp")
            tmp.writeText(b64.encodeToString(protector.protect(key)))
            ownerOnly(tmp)
            if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
            return Vault(SecretKeySpec(key, "AES")).also { key.fill(0) }
        }

        private fun ownerOnly(f: File) {
            runCatching { Files.setPosixFilePermissions(f.toPath(), PosixFilePermissions.fromString("rw-------")) }
        }
    }
}
