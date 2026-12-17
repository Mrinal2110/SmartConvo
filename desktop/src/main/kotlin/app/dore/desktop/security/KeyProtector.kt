package app.dore.desktop.security

import com.sun.jna.platform.win32.WinCrypt
import com.sun.jna.platform.win32.Crypt32Util

/** Protects the vault's data key at rest. On Windows this is DPAPI, tied to the signed-in Windows user. */
interface KeyProtector {
    val name: String
    fun protect(key: ByteArray): ByteArray
    fun unprotect(stored: ByteArray): ByteArray

    companion object {
        fun forThisPc(windows: Boolean): KeyProtector = if (windows) Dpapi else DevelopmentOnly
    }
}

/**
 * Windows DPAPI (CryptProtectData, user scope): only the same Windows account on the same PC can unwrap the
 * key, so copying the DoRe folder to another account or machine yields ciphertext only. The entropy ties the
 * blob to DoRe, so another program running as the user can't unwrap it by accident.
 */
object Dpapi : KeyProtector {
    override val name = "Windows DPAPI"
    private val entropy = "DoRe vault v1".toByteArray()
    override fun protect(key: ByteArray): ByteArray =
        Crypt32Util.cryptProtectData(key, entropy, WinCrypt.CRYPTPROTECT_UI_FORBIDDEN, "DoRe", null)
    override fun unprotect(stored: ByteArray): ByteArray =
        Crypt32Util.cryptUnprotectData(stored, entropy, WinCrypt.CRYPTPROTECT_UI_FORBIDDEN, null)
}

/** Development runs on macOS or Linux only: the key file is owner-readable but not wrapped. Never shipped. */
object DevelopmentOnly : KeyProtector {
    override val name = "development key file (not for release)"
    override fun protect(key: ByteArray) = key.copyOf()
    override fun unprotect(stored: ByteArray) = stored.copyOf()
}
