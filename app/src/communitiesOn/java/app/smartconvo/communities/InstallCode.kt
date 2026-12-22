package app.smartconvo.communities

import android.content.Context
import app.smartconvo.BuildConfig

/**
 * The two QR codes (Bru, 22 Dec). Both install dore; the Community one installs a build that carries a secret code. It is
 * sent once for each account after sign-in, and the server decides: it lets the person into Community, counts the install,
 * and an admin can take it away again. The app never decides this itself.
 */
internal object InstallCode {
    /** Sends this build's code for [uid] unless it was sent. True when it has just been taken. */
    suspend fun send(context: Context, uid: String, code: String = BuildConfig.INSTALL_CODE): Boolean {
        if (code.isEmpty()) return false
        val prefs = context.getSharedPreferences("dore_install", Context.MODE_PRIVATE)
        val mark = code.hashCode().toString()
        if (prefs.getString(uid, null) == mark) return false
        return try {
            Api.cameBy(code)
            prefs.edit().putString(uid, mark).apply()
            true
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { false } // tried again next time
    }
}
