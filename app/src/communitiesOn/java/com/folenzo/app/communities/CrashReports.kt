package com.folenzo.app.communities

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.folenzo.app.BuildConfig
import com.folenzo.app.ui.AskPanel
import com.google.firebase.crashlytics.FirebaseCrashlytics

/**
 * Crash reports (Firebase Crashlytics), off until the person says yes.
 *
 * After a crash the report waits on the phone. The next time the app opens it asks once: send this report, or throw it
 * away. A switch in Settings sends them without asking. A report says where in the app's code it stopped, the phone's
 * model and the app's build. The words of an error can hold a file's name or a line of its text, so they are taken out
 * on the phone before the report is written. No account, name or email is attached.
 */
internal object CrashReports {
    private const val PREFS = "folenzo_beta"
    private const val ALWAYS = "crash_reports"

    /** Reports go without asking. */
    var always by mutableStateOf(false)
        private set
    /** A report from the last time is waiting for an answer. */
    var waiting by mutableStateOf(false)
        internal set
    private var app: Application? = null

    private fun client() = runCatching { FirebaseCrashlytics.getInstance() }.getOrNull()

    /** After Folenzo.init, which starts Firebase and with it Crashlytics. */
    fun init(context: Application) {
        app = context
        if (!Folenzo.configured) return
        val c = client() ?: return
        always = context.getSharedPreferences(PREFS, Application.MODE_PRIVATE).getBoolean(ALWAYS, false)
        cleanFirst()
        c.setCustomKey("build", BuildConfig.BUILD_NUMBER)
        if (!always) c.checkForUnsentReports().addOnSuccessListener { waiting = it == true }
    }

    /** Settings: send without asking, or stop. */
    fun set(on: Boolean) {
        val context = app ?: return
        always = on
        context.getSharedPreferences(PREFS, Application.MODE_PRIVATE).edit().putBoolean(ALWAYS, on).apply()
        client()?.setCrashlyticsCollectionEnabled(on)
        if (on) waiting = false
    }

    /** The answer to the question after a crash. */
    fun answer(send: Boolean) {
        waiting = false
        client()?.let { if (send) it.sendUnsentReports() else it.deleteUnsentReports() }
    }

    /** Asks after a crash, over whichever page is open. */
    @Composable
    fun Ask() {
        if (waiting) AskPanel(
            "Send a crash report?",
            "The app stopped by mistake last time. The report says where in the app it happened, your phone's model and the app's version. It never holds your files, their names or your account.",
            "Send", onClose = { answer(false) },
        ) { answer(true) }
    }

    /** Puts a step before Crashlytics' own: every crash reaches it without the words of the error. */
    internal fun cleanFirst() {
        val next = Thread.getDefaultUncaughtExceptionHandler() ?: return
        if (next is Clean) return
        Thread.setDefaultUncaughtExceptionHandler(Clean(next))
    }

    internal class Clean(private val next: Thread.UncaughtExceptionHandler) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(t: Thread, e: Throwable) {
            if (BuildConfig.DEBUG) runCatching { android.util.Log.e("folenzo", "crash", e) } // the full words, on a developer's own cable only
            next.uncaughtException(t, runCatching { clean(e) }.getOrElse { Stopped("unknown", null) })
        }
    }

    /** What is left of an error: its kind and the lines of code it passed through. */
    internal class Stopped(kind: String, cause: Throwable?) : RuntimeException(kind, cause, false, true) {
        override fun fillInStackTrace(): Throwable = this
    }

    /** [e] and what caused it, without messages. Errors attached to the side are dropped. */
    internal fun clean(e: Throwable, deep: Int = 0): Throwable {
        val cause = e.cause?.takeIf { it !== e && deep < 8 }
        return Stopped(e.javaClass.name, cause?.let { clean(it, deep + 1) }).apply { stackTrace = e.stackTrace }
    }
}
