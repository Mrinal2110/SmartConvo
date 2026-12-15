package app.smartconvo.communities

import android.app.Application
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smartconvo.engine.AnswerRecord
import app.smartconvo.engine.Outcome
import app.smartconvo.ui.AppViewModel
import app.smartconvo.ui.Blue
import app.smartconvo.ui.CommunitiesHost
import app.smartconvo.ui.Scope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

/** DoRe Communities, built into this APK (-Pdore.communities=true). */
object CommunitiesEntry {
    const val ENABLED = true

    private var context: Application? = null

    /** Opt-in usage analytics (beta): off until the person turns it on in the profile sheet. */
    var analytics by mutableStateOf(false)
        private set

    fun shareUsage(on: Boolean) {
        val app = context ?: return
        analytics = on
        app.getSharedPreferences("dore_beta", android.content.Context.MODE_PRIVATE).edit().putBoolean("analytics", on).apply()
        if (!on) Usage.reset()
        val client = runCatching { com.google.firebase.analytics.FirebaseAnalytics.getInstance(app) }.getOrNull()
        client?.setAnalyticsCollectionEnabled(on)
        if (on) event(Event.BETA_OPT_IN) else client?.resetAnalyticsData()
    }

    /**
     * Logs one fixed event name, with no parameters, only when analytics is on: to Firebase Analytics (GA4)
     * and to DoRe's own database (Usage), the same way iOS and Windows do (design/analytics.json).
     */
    fun event(event: Event?) {
        val app = context ?: return
        if (!analytics || event == null || !Dore.configured) return
        val name = event.name.lowercase()
        runCatching { com.google.firebase.analytics.FirebaseAnalytics.getInstance(app).logEvent(name, null) }
        Usage.add(name)
    }

    fun init(app: Application) {
        context = app
        Links.init(app)
        PushTokens.init(app)
        Dore.init(app)
        Usage.init(app)
        analytics = app.getSharedPreferences("dore_beta", android.content.Context.MODE_PRIVATE).getBoolean("analytics", false)
        if (analytics) event(Event.BETA_OPEN)
        PushTokens.register()
    }

    @Composable
    fun Screen(host: CommunitiesHost) = CommunitiesScreen(host)

    /**
     * User decision 2026-12-14: everyone signs in with Google when the app first starts. The sign-in is
     * remembered on the phone, so after that the app opens offline as before. No skip: a build without
     * its Firebase ids can't sign in, so it stops at a notice instead of opening (user decision, 2026-12-15).
     */
    @Composable
    fun StartGate(vm: AppViewModel, content: @Composable () -> Unit) {
        when {
            !Dore.configured -> SignInMissingScreen()
            !Dore.signedIn.value -> SignInScreen()
            !Dore.verified.value -> VerifyEmailScreen()
            !Dore.setupDone.value -> SetupScreen(vm)
            else -> content()
        }
    }

    /**
     * Under an answer about a community publication that the phone could not find: offer to send the
     * question privately to the publisher. Only for "not in the document" answers, never for chit-chat,
     * clarifications or answers that were found.
     */
    /** Round account button for the Library header: opens the profile sheet (name, email, sign out). */
    @Composable
    fun AccountButton() {
        if (!Dore.configured) return
        var open by remember { mutableStateOf(false) }
        app.smartconvo.ui.RoundIcon(androidx.compose.material.icons.Icons.Default.AccountCircle, "Profile") { open = true }
        if (open) ProfileSheet { open = false }
    }

    /** Answer reports go to the admin Answer review page; they wait on the phone until they are sent. */
    fun reportAnswer(report: org.json.JSONObject) {
        val app = context ?: return
        val prefs = app.getSharedPreferences("dore_beta", android.content.Context.MODE_PRIVATE)
        val queue = org.json.JSONArray(prefs.getString("answer_reports", "[]")).put(report)
        prefs.edit().putString("answer_reports", queue.toString()).apply()
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch { sendReports() }
    }

    private val sending = kotlinx.coroutines.sync.Mutex()
    private suspend fun sendReports() = sending.withLock {
        val app = context ?: return@withLock
        val prefs = app.getSharedPreferences("dore_beta", android.content.Context.MODE_PRIVATE)
        val queue = org.json.JSONArray(prefs.getString("answer_reports", "[]"))
        if (queue.length() == 0 || !Dore.configured || !Dore.signedIn.value) return@withLock
        runCatching { Api.reportAnswers(queue) }.onSuccess { prefs.edit().putString("answer_reports", "[]").apply() }
    }

    val accountName: String? get() = if (Dore.configured) Dore.displayName else null
    val accountEmail: String? get() = if (Dore.configured) Dore.email else null
    val accountKind: String get() = if (Dore.isGoogle) "Google account" else "Email account"
    val usageShared: Boolean get() = analytics
    suspend fun signOut(context: android.content.Context) = Dore.signOut(context)
    suspend fun deleteAccount(context: android.content.Context) = Dore.deleteAccount(context)

    @Composable
    fun AnswerFooter(vm: AppViewModel, question: String, answer: AnswerRecord) {
        val scope = vm.scope as? Scope.OneDocument ?: return
        val link = Links.byDoc[scope.docId] ?: return
        if (!Forwarding.offer(answer.outcome)) return
        var open by remember { mutableStateOf(false) }
        Text(
            "Ask ${link.communityName} privately", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Blue,
            modifier = Modifier.padding(top = 2.dp).clip(CircleShape).clickable { open = true }.padding(horizontal = 6.dp, vertical = 8.dp),
        )
        if (open) AskPublisherDialog(link, question) { open = false }
    }
}

/** When a question may go to the publisher (the server checks again on its side). */
object Forwarding {
    fun offer(outcome: Outcome): Boolean = outcome == Outcome.MISSING
}
