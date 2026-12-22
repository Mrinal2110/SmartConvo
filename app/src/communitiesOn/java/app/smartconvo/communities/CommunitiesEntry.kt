package app.smartconvo.communities

import android.app.Application
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.foundation.background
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
import app.smartconvo.ui.PlanGate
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
     * Logs one fixed event name only when analytics is on: to Firebase Analytics (GA4) and to DoRe's own database
     * (Usage), the same way iOS and Windows do (design/analytics.json). [props] are the event's fixed choices from
     * that contract (file type, page range…), never a name or any text.
     */
    fun event(event: Event?, props: Map<String, String> = emptyMap()) {
        val app = context ?: return
        if (!analytics || event == null || !Dore.configured) return
        val name = event.name.lowercase()
        val params = if (props.isEmpty()) null else android.os.Bundle().apply { props.forEach { (k, v) -> putString(k, v) } }
        runCatching { com.google.firebase.analytics.FirebaseAnalytics.getInstance(app).logEvent(name, params) }
        Usage.add(name, props)
    }

    fun init(app: Application) {
        context = app
        Links.init(app)
        Saves.init(app)
        PushTokens.init(app)
        Dore.init(app)
        Usage.init(app)
        WordPacks.init(app)
        analytics = app.getSharedPreferences("dore_beta", android.content.Context.MODE_PRIVATE).getBoolean("analytics", false)
        // The manifest turns Firebase Analytics off by default; switch it on again for people who opted in.
        runCatching { com.google.firebase.analytics.FirebaseAnalytics.getInstance(app).setAnalyticsCollectionEnabled(analytics) }
        if (analytics) event(Event.BETA_OPEN)
        PushTokens.register()
    }

    /** The bookmarked files My Space lists: those whose copy isn't on this phone already (a copy has its own row). */
    fun savedFiles(onPhone: Set<String>): List<app.smartconvo.ui.SavedFile> =
        Saves.rows.filter { r -> Links.forFile(r.pid, r.file)?.docId !in onPhone }.map(SavedRow::asSavedFile)

    fun unsave(id: String) = Saves.remove(id)

    /** The file is leaving My Space: its bookmark goes with it. Returns what brings the bookmark back, null when it had none. */
    fun dropBookmark(docId: String): (() -> Unit)? = Links.byDoc[docId]?.let { Saves.drop(it.publicationId, it.file) }

    /** Whether this person may post in Community at all (it is hidden from everyone else). */
    val canPost: Boolean get() = Dore.configured && Dore.signedIn.value && !PlanGate.communityLocked

    /** The community a My Space file came from; null for the person's own files. */
    fun sourceOf(docId: String): String? = Links.byDoc[docId]?.communityName?.takeIf { it.isNotBlank() }

    @Composable
    fun Screen(host: CommunitiesHost) = CommunityHome(host)

    /** Home, the centre place: the deck of posts. [openChat] opens the dore chat (all your files). */
    @Composable
    fun Home(host: CommunitiesHost, openChat: () -> Unit) = HomeFeed(host, openChat)

    /** Communities in the app's one Search page. */
    @Composable
    fun SearchResults(host: CommunitiesHost, query: String, withPeople: Boolean = false) {
        if (Dore.configured && Dore.signedIn.value && !PlanGate.communityLocked) CommunitySearchResults(host, query, withPeople)
    }

    private val COMMUNITY_PAGES = setOf("community", "publish", "create", "notes", "person")
    private val FEED_PAGES = setOf("publication", "read", "activity")

    /** Community pages opened full screen over the places, by route. */
    @Composable
    fun Route(host: CommunitiesHost, route: String, arg: String) {
        // A page the lock covers never opens, whichever button or alert led here (the server refuses it too).
        val closed = PlanGate.communityLocked && route in COMMUNITY_PAGES
        if (closed || (PlanGate.homeLocked && route in FEED_PAGES)) {
            androidx.compose.runtime.LaunchedEffect(route) { if (PlanGate.homeLocked) PlanGate.ask = true; host.back() }
            return
        }
        when (route) {
            "publication" -> PublicationPage(host, arg)
            "community" -> CommunityPage(host, arg.substringBefore('|'), if (arg.endsWith("|questions")) 2 else 0)
            "publish" -> NewPostPage(host, arg)
            "create" -> CreatePage(host)
            "notes" -> {
                val c = Seen.communities[arg]
                if (c != null) NotesPage(c, host.back)
                else androidx.compose.runtime.LaunchedEffect(arg) { runCatching { Seen.keep(Api.community(arg)) }.onFailure { host.back() } }
            }
            "profile" -> ProfilePage(host)
            "activity" -> ActivityPage(host)
            "people" -> PeoplePage(host, arg.toIntOrNull() ?: 0)
            "person" -> PersonPage(host, arg)
            "search" -> androidx.compose.runtime.LaunchedEffect(route) { host.back(); host.openSearch() }
            "inbox" -> ActivityPage(host)
            "legal" -> LegalPage(arg, host.back)
            "saved" -> SavedPage(host)
            "read" -> ReadPage(host, arg)
            "saved-file" -> SavedFilePage(host, arg)
            else -> androidx.compose.runtime.LaunchedEffect(route) { host.back() }
        }
    }

    /**
     * Everyone signs in when the app first starts (user decision 2026-12-14); the sign-in is remembered, so after
     * that the app opens offline. Each account has its own My Space on the phone. An email account can use dore
     * before confirming its address (kit 19); Community asks for the confirmation where it is needed. On a new
     * phone, a finished profile is read back from the server, so setup isn't asked again.
     */
    @Composable
    fun StartGate(vm: AppViewModel, content: @Composable () -> Unit) {
        val signed = Dore.signedIn.value
        val uid = if (signed) Dore.uid else null
        var restoring by remember(uid) { mutableStateOf(uid != null && !Dore.setupDone.value) }
        // What is open for this account decides the first place and the dock, so it is known before they show: the last
        // answer kept on the phone (dore still opens offline), or the server's the first time.
        val context = androidx.compose.ui.platform.LocalContext.current
        var asking by remember(uid) { mutableStateOf(!HomeCache.use(context, uid) && uid != null) }
        androidx.compose.runtime.LaunchedEffect(uid) {
            Saves.hideCopy = vm::hide
            // Before anything else: the Community QR code decides what this person may see.
            if (uid != null) kotlinx.coroutines.withTimeoutOrNull(5_000) { InstallCode.send(context, uid) }?.let { new -> if (new) HomeCache.refreshLook(context) }
            if (asking) { kotlinx.coroutines.withTimeoutOrNull(8_000) { HomeCache.refreshLook(context) }; asking = false }
        }
        // The welcome guide is for a new account or a first sign-in on this phone: someone who opened the app
        // already signed in and set up (an existing tester after an update) doesn't see it.
        val fresh = remember { !signed || !Dore.setupDone.value }
        androidx.compose.runtime.LaunchedEffect(uid) {
            vm.useAccount(uid)
            Saves.use(uid)
            if (uid != null && !Dore.setupDone.value) {
                val p = kotlinx.coroutines.withTimeoutOrNull(10_000) { runCatching { Api.myProfile() }.getOrNull() }
                if (p != null && p.setupDone) {
                    p.name?.let { vm.updateDisplayName(it) }
                    p.keepFiles?.let { vm.updateKeepFiles(it) }
                    Dore.finishSetup()
                }
                restoring = false
            }
        }
        when {
            !Dore.configured -> SignInMissingScreen()
            !signed -> SignInScreen()
            restoring || (asking && Dore.setupDone.value) -> app.smartconvo.ui.LaunchHold()
            !Dore.setupDone.value -> SetupScreen(vm)
            (fresh || vm.welcomeReplay) && !vm.welcomed -> app.smartconvo.ui.WelcomeGuide(vm, slides = vm.welcomeReplay)
            else -> {
                // My Space in numbers for the profile: counted here, only the totals are sent.
                androidx.compose.runtime.LaunchedEffect(uid, vm.documents) {
                    kotlinx.coroutines.delay(3_000) // several files added together are counted once
                    if (uid != null) runCatching { SpaceTotals.update(context, uid, vm.documents, vm.originals) }
                }
                content()
            }
        }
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

    /** Settings > Notifications, for this phone. */
    val notifications: Boolean get() = PushTokens.enabled
    fun setNotifications(on: Boolean) = PushTokens.set(on)

    val accountName: String? get() = if (Dore.configured) Dore.displayName else null
    val accountEmail: String? get() = if (Dore.configured) Dore.email else null
    val accountKind: String get() = if (Dore.isGoogle) "Google account" else "Email account"
    val usageShared: Boolean get() = analytics
    suspend fun signOut(context: android.content.Context) = Dore.signOut(context)
    /** Deletes the account on the server, then [wipe] clears this account's data on the phone, then signs out. */
    suspend fun deleteAccount(context: android.content.Context, wipe: () -> Unit = {}) = Dore.deleteAccount(context) { Saves.erase(); wipe() }

    /**
     * Settings row for DoRe staff only: opens DoRe Console in the browser, where the person signs in with
     * Google again. Hidden for everyone else. Hiding it is a convenience; the console's server checks the
     * role on every call.
     */
    /** Settings > About: download and install the newest tester build, keeping everything on the phone. */
    @Composable
    fun UpdateRow() = Updates.Row()

    @Composable
    fun StaffConsoleRow() {
        if (!Dore.configured || app.smartconvo.BuildConfig.DORE_CONSOLE_URL.isEmpty()) return
        var role by remember { mutableStateOf<String?>(null) }
        androidx.compose.runtime.LaunchedEffect(Dore.signedIn.value) { role = Dore.staffRole() }
        val r = role ?: return
        val context = androidx.compose.ui.platform.LocalContext.current
        androidx.compose.foundation.layout.Column(
            Modifier.padding(top = 12.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                .background(app.smartconvo.ui.Card2).clickable {
                    val intent = android.content.Intent(android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse(app.smartconvo.BuildConfig.DORE_CONSOLE_URL))
                        .addCategory(android.content.Intent.CATEGORY_BROWSABLE)
                    runCatching { context.startActivity(intent) }
                }.padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text("Open DoRe Console", fontSize = 16.sp)
            Text("Staff tools, signed in as ${if (r == "admin") "an admin" else "a moderator"}. Opens in your browser.",
                fontSize = 13.sp, color = app.smartconvo.ui.Muted)
        }
    }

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
