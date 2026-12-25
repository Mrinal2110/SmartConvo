package com.folenzo.app.communities

import android.content.Context
import com.folenzo.app.BuildConfig

/**
 * The app from the QR code tells the server once for each account, after sign-in, so installs can be counted (Bru, 22 Dec:
 * one QR code). It opens nothing: only an admin gives Community.
 */
internal object InstallCode {
    /** Sends this build's mark for [uid] unless it was sent. True when it has just been taken. */
    suspend fun send(context: Context, uid: String, code: String = BuildConfig.INSTALL_CODE): Boolean {
        if (code.isEmpty()) return false
        val prefs = context.getSharedPreferences("folenzo_install", Context.MODE_PRIVATE)
        val mark = code.hashCode().toString()
        if (prefs.getString(uid, null) == mark) return false
        return try {
            Api.cameBy(code)
            prefs.edit().putString(uid, mark).apply()
            true
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { false } // tried again next time
    }
}
