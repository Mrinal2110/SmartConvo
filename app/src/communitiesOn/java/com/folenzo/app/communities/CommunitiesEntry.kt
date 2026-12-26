package com.folenzo.app.communities

import com.folenzo.app.ui.ds
import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.folenzo.app.ui.AppViewModel
import com.folenzo.app.ui.CommunitiesHost
import com.folenzo.app.ui.PlanGate
import com.folenzo.app.ui.Keywords as HomeTags
import kotlinx.coroutines.launch

/** folenzo Communities, built into this APK (-Pfolenzo.communities=true). */
object CommunitiesEntry {
    /** True when [link] is a shared post's link: Home then shows that post. */
    fun openLink(link: android.net.Uri): Boolean = Arrived.from(link)

    const val ENABLED = true

    private var context: Application? = null

    /** Opt-in usage analytics (beta): off until the person turns it on in the profile sheet. */
    var analytics by mutableStateOf(false)
        private set

    fun shareUsage(on: Boolean) {
        val app = context ?: return
        analytics = on
        app.getSharedPreferences("folenzo_beta", android.content.Context.MODE_PRIVATE).edit().putBoolean("analytics", on).apply()
        if (!on) Usage.reset()
        val client = runCatching { com.google.firebase.analytics.FirebaseAnalytics.getInstance(app) }.getOrNull()
        client?.setAnalyticsCollectionEnabled(on)
        if (on) event(Event.BETA_OPT_IN) else client?.resetAnalyticsData()
    }

    /**
     * Logs one fixed event name only when analytics is on: to Firebase Analytics (GA4) and to folenzo's own database
     * (Usage), the same way iOS and Windows do (design/analytics.json). [props] are the event's fixed choices from
     * that contract (file type, page range…), never a name or any text.
     */
    fun event(event: Event?, props: Map<String, String> = emptyMap()) {
        val app = context ?: return
        if (!analytics || event == null || !Folenzo.configured) return
        val name = event.name.lowercase()
        val params = if (props.isEmpty()) null else android.os.Bundle().apply { props.forEach { (k, v) -> putString(k, v) } }
        runCatching { com.google.firebase.analytics.FirebaseAnalytics.getInstance(app).logEvent(name, params) }
        Usage.add(name, props)
    }

    fun init(app: Application) {
        // The first pick comes before Home, so it asks for the hashtags itself.
        HomeTags.load = { kotlinx.coroutines.coroutineScope { launch { HashtagNumbers.refresh() }; loadHashtags() } }
        context = app
        Links.init(app)
        Saves.init(app)
        SpaceFiles.init(app)
        AppData.init(app)
        com.folenzo.app.ui.SpaceApps.init(app)
        Posted.init(app)
        SealedPdf.sweep(app)
        PushTokens.init(app)
        Removals.init(app)
        Folenzo.init(app)
        CrashReports.init(app)
        Removals.use(Folenzo.uid)
        Usage.init(app)
        PostViews.init(app)
        analytics = app.getSharedPreferences("folenzo_beta", android.content.Context.MODE_PRIVATE).getBoolean("analytics", false)
        // The manifest turns Firebase Analytics off by default; switch it on again for people who opted in.
        runCatching { com.google.firebase.analytics.FirebaseAnalytics.getInstance(app).setAnalyticsCollectionEnabled(analytics) }
        if (analytics) event(Event.BETA_OPEN)
        PushTokens.register()
    }

    /** The bookmarked files My Space lists under the person's own, downloaded or not. */
    fun savedFiles(): List<com.folenzo.app.ui.SavedFile> = Saves.rows.filter { it.until == null || it.until > System.currentTimeMillis() }.map(SavedRow::asSavedFile)

    /** Who a bookmarked file came from: their @username (a community: its name), or the name it was saved with until the post is read again. */
    internal fun fromOf(r: SavedRow): String = Seen.publications[r.pid]?.byline ?: r.community

    /** The person's own pictures, web pages, code and other files kept just as they are. */
    fun spaceFiles(): List<com.folenzo.app.ui.SpaceItem> = SpaceFiles.rows.filter { it.from == null }
        .map { com.folenzo.app.ui.SpaceItem(it.id, com.folenzo.app.communities.titleOf(it.name), it.ending.uppercase().ifEmpty { "FILE" }, kindWords(it.ending, it.size), it.at, pin = runsCode(it.ending), words = it.ending in EDITED, changedAt = it.changedAt) }
    /** The kinds of file whose code can be changed in My Space. */
    internal fun canEdit(f: SpaceFile) = f.ending in EDITED
    private val EDITED = setOf("html", "htm", "py", "js", "css", "json")

    /** Whether one of the person's own files is in a post of theirs. */
    fun isPosted(id: String): Boolean = id in Posted.of

    /** Takes one of the person's own kept files out, with Undo. */
    fun deleteSpaceFile(id: String) {
        val name = SpaceFiles.find(id)?.name?.let { com.folenzo.app.communities.titleOf(it) } ?: return
        val back = SpaceFiles.hide(id)
        com.folenzo.app.ui.UndoNote.show("Deleted $name", back)
    }

    /** A bookmarked file can be brought to the phone when its maker allows it and it isn't here yet. */
    fun canDownload(id: String): Boolean {
        val pid = id.substringBefore('|'); val file = id.substringAfter('|').toIntOrNull() ?: 0
        return Seen.publications[pid]?.allowSaving == true && SpaceFiles.forFile(pid, file) == null && Links.forFile(pid, file) == null && id !in Downloads.running
    }
    fun download(vm: AppViewModel, id: String) {
        val p = Seen.publications[id.substringBefore('|')] ?: return
        filesOf(p).firstOrNull { it.index == id.substringAfter('|').toIntOrNull() }?.let { Downloads.start(vm, p, it) }
    }

    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate)
    /** Keeps the pictures, web pages, code and other files among [uris], and returns the documents for the library to read. */
    fun keepAnyFile(uris: List<android.net.Uri>): List<android.net.Uri> {
        val phone = context ?: return uris
        val cr = phone.contentResolver
        fun nameOf(uri: android.net.Uri) = runCatching { cr.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } }.getOrNull().orEmpty()
        val (documents, others) = uris.partition { uri ->
            val ending = nameOf(uri).substringAfterLast('.', "").lowercase()
            ending in com.folenzo.app.ui.LinkedFolder.DOCUMENTS || (ending.isEmpty() && cr.getType(uri).orEmpty() in com.folenzo.app.ui.PICK_MIMES)
        }
        if (others.isNotEmpty()) scope.launch {
            var added = 0
            for (uri in others) try {
                val f = anyFileFrom(phone, uri)
                com.folenzo.app.ui.SpaceTab.now = if (runsCode(SpaceFiles.add(f.name, f.mime, f.bytes).ending)) 1 else 0; added++
            } catch (e: kotlinx.coroutines.CancellationException) { throw e
            } catch (e: Exception) { com.folenzo.app.ui.UndoNote.show((e as? ApiError)?.message ?: "This file couldn't be kept on this phone."); added = -99 }
            if (added > 0) com.folenzo.app.ui.UndoNote.show(if (added == 1) "In My Space" else "$added files in My Space")
        }
        return documents
    }

    /**
     * Keeps something from a linked folder: one file, or a web page with the files it uses, which become one piece the way
     * the code box joins them. [local] is what it was kept as before, and then only its contents change. Returns its id in
     * My Space, or null when it can't be kept.
     */
    suspend fun keepLinked(parts: List<Pair<String, android.net.Uri>>, main: String, local: String?): String? {
        val phone = context ?: return null
        return try {
            val (name, bytes) = if (parts.size == 1) anyFileFrom(phone, parts[0].second).let { it.name to it.bytes } else {
                var room = OwnFiles.MOST_BYTES
                val loose = parts.sortedByDescending { it.first == main }.map { (path, uri) ->
                    val b = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { phone.contentResolver.openInputStream(uri)?.use { it.upTo(room) } } ?: return null
                    room -= b.size
                    Loose(path, b)
                }
                val made = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { CodeBox.of(loose) } as? Boxed.Runs ?: return null
                "${made.name}.${made.ending}" to made.bytes
            }
            if (local != null) { SpaceFiles.find(local)?.let { SpaceFiles.change(local, it.name, bytes) }; local } else SpaceFiles.add(name, mimeOf(name), bytes).id
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
    }

    /** Takes out a file that came in by itself from a linked folder and is now part of a web page there. A posted one stays. */
    fun dropLinked(id: String) { if (!isPosted(id)) SpaceFiles.hide(id) }

    /** The one code box, opened from My Space. */
    @Composable internal fun CodeBoxSheet(vm: AppViewModel, title: String, onClose: () -> Unit, onKept: () -> Unit, onPost: (id: String) -> Unit) {
        fun keep(m: MadeCode, then: (String) -> Unit) {
            onClose()
            scope.launch {
                runCatching { SpaceFiles.add("${m.name}.${m.ending}", mimeOf("x.${m.ending}"), m.bytes) }
                    .onSuccess { com.folenzo.app.ui.SpaceTab.now = if (runsCode(it.ending)) 1 else 0; then(it.id) }.onFailure { com.folenzo.app.ui.UndoNote.show("This file couldn't be kept on this phone.") }
            }
        }
        CodeSheet(onClose, title = title, canPost = canPost,
            onKeep = { m -> if (m.ending == "txt") { onClose(); vm.importText(m.name, m.bytes.decodeToString()); onKept() } else keep(m) { com.folenzo.app.ui.UndoNote.show("In My Space"); onKept() } },
            onPost = { m -> keep(m, onPost) })
    }

    /** What Edit opens for one of the person's kept files: its code. */
    internal suspend fun editing(id: String): com.folenzo.app.ui.Editing? {
        val f = SpaceFiles.find(id) ?: return null
        val kind = if (f.ending == "py") com.folenzo.app.ui.Paste.PYTHON else com.folenzo.app.ui.Paste.WEB
        val body = (if (f.ending in EDITED) SpaceFiles.read(id) else null)?.let { OwnFiles.split(it).first.decodeToString() } ?: return null
        return com.folenzo.app.ui.Editing(id, com.folenzo.app.communities.titleOf(f.name), kind, body, wrap = f.ending == "html" || f.ending == "htm")
    }
    fun saveEdit(id: String, body: String) {
        val f = SpaceFiles.find(id) ?: return
        scope.launch {
            runCatching { SpaceFiles.change(id, f.name, OwnFiles.split(SpaceFiles.read(id) ?: ByteArray(0)).second.into(body.toByteArray())) }
                .onSuccess { com.folenzo.app.ui.UndoNote.show("Saved") }.onFailure { com.folenzo.app.ui.UndoNote.show("This file couldn't be kept on this phone.") }
        }
    }

    /** What pasted text or code makes, before it is kept. */
    @Composable fun Preview(ending: String, body: String, onProblem: (String) -> Unit) = PastePreview(ending, body, onProblem)

    fun unsave(id: String) = Saves.remove(id)

    /** The file is leaving My Space: its bookmark goes with it. Returns what brings the bookmark back, null when it had none. */
    fun dropBookmark(docId: String): (() -> Unit)? = Links.byDoc[docId]?.let { Saves.drop(it.publicationId, it.file) }

    /** Whether this person may post. Anyone signed in can, on their own page. */
    val canPost: Boolean get() = Folenzo.configured && Folenzo.signedIn.value && !PlanGate.homeLocked

    /** The community a My Space file came from; null for the person's own files. */
    fun sourceOf(docId: String): String? = Links.byDoc[docId]?.communityName?.takeIf { it.isNotBlank() }

    @Composable
    fun Screen(host: CommunitiesHost) = CommunityHome(host)

    /** Community opens on You: My Space's profile button leads there. */
    fun showYou() { You.place = 0 }

    /** Home, the centre place: the deck of posts. */
    @Composable
    fun Home(host: CommunitiesHost) = HomeFeed(host)

    /** What an admin put behind My Space, the same for everybody. It knows nothing of what is in it. */
    @Composable
    fun SpaceBehind(modifier: androidx.compose.ui.Modifier) {
        BackLook.now().space?.let { p -> PictureBehind(p, null, null, { com.folenzo.app.ui.DockFilter.place == com.folenzo.app.ui.TAB_SPACE && com.folenzo.app.ui.nothingOver() }, modifier) }
    }

    private val COMMUNITY_PAGES = setOf("community", "create")
    private val FEED_PAGES = setOf("publication", "read", "activity", "publish", "article", "person")

    /**
     * A code pin never opens as a page to read: it runs in its own sheet, over whichever page it was tapped on. A comment on
     * a whole post that isn't an article opens there too, with the comments up: a picture has nothing to read. True when it did.
     */
    fun opensHere(route: String, arg: String): Boolean {
        val p = Seen.publications[arg.substringBefore('|')]?.takeIf { route == "publication" || route == "read" } ?: return false
        val at = arg.split('|').getOrNull(2).orEmpty()
        if (PlanGate.homeLocked || !(isCodePin(p) || at == WHOLE_POST && p.kind != "text")) return false
        OpenHere.talk = at.isNotEmpty(); OpenHere.post = p; OpenHere.file = arg.split('|').getOrNull(1)?.toIntOrNull() ?: p.mainFile
        return true
    }

    /** The code pin [opensHere] opened. */
    @Composable fun OpenedHere(host: CommunitiesHost) { OpenHere.post?.let { p -> androidx.compose.runtime.key(p.id) { OpenHere.Sheet(host, p) } } }

    /** Community pages opened full screen over the places, by route. */
    @Composable
    fun Route(host: CommunitiesHost, route: String, arg: String) {
        // A page the lock covers never opens, whichever button or alert led here (the server refuses it too).
        if (PlanGate.homeLocked && (route in FEED_PAGES || route in COMMUNITY_PAGES)) {
            androidx.compose.runtime.LaunchedEffect(route) { PlanGate.ask = true; host.back() }
            return
        }
        when (route) {
            "hashtags" -> HashtagPage(host.vm, onSee = null, onClose = host.back)
            "publication" -> PublicationPage(host, arg)
            "community" -> CommunityPage(host, arg.substringBefore('|'))
            "publish" -> NewPostPage(host, arg)
            "article" -> NewArticlePage(host, arg)
            "create" -> CreatePage(host)
            "profile", "people" -> YouAlone(host)
            "my-hashtag" -> MyHashtagPage(host, arg)
            "activity" -> ActivityPage(host)
            "analytics" -> FilesAnalyticsPage(host)
            "person" -> PersonPage(host, arg)
            "inbox" -> ActivityPage(host)
            "legal" -> LegalPage(arg, host.back)
            "saved" -> SavedPage(host)
            "read" -> ReadPage(host, arg)
            "saved-file", "space-file" -> SpaceFilePage(host, arg)
            else -> androidx.compose.runtime.LaunchedEffect(route) { host.back() }
        }
    }

    /**
     * Everyone signs in when the app first starts (user decision 2026-12-14); the sign-in is remembered, so after
     * that the app opens offline. Each account has its own My Space on the phone. An email account can use folenzo
     * before confirming its address (kit 19); Community asks for the confirmation where it is needed. On a new
     * phone, a finished profile is read back from the server, so setup isn't asked again.
     */
    @Composable
    fun StartGate(vm: AppViewModel, content: @Composable () -> Unit) {
        val signed = Folenzo.signedIn.value
        val uid = if (signed) Folenzo.uid else null
        var restoring by remember(uid) { mutableStateOf(uid != null && !Folenzo.setupDone.value) }
        // What is open for this account decides the first place and the dock, so it is known before they show: the last
        // answer kept on the phone (folenzo still opens offline), or the server's the first time.
        val context = androidx.compose.ui.platform.LocalContext.current
        var asking by remember(uid) { mutableStateOf(!HomeCache.use(context, uid) && uid != null) }
        androidx.compose.runtime.LaunchedEffect(uid) {
            Saves.hideCopy = vm::hide
            if (asking) { kotlinx.coroutines.withTimeoutOrNull(8_000) { HomeCache.refreshLook(context) }; asking = false }
            if (uid != null) InstallCode.send(context, uid) // counted after the first page is up; it opens nothing
        }
        // The welcome guide is for a new account or a first sign-in on this phone: someone who opened the app
        // already signed in and set up (an existing tester after an update) doesn't see it.
        val fresh = remember(uid) { !signed || !Folenzo.setupDone.value }
        androidx.compose.runtime.LaunchedEffect(uid) {
            vm.useAccount(uid)
            com.folenzo.app.ui.SpaceApps.use(uid)
            AppData.use(uid) // first: the list below may find an app whose last day is over
            Saves.use(uid)
            SpaceFiles.use(uid)
            Posted.use(uid)
            NewPost.use(uid)
            NewArticle.use(uid)
            Removals.use(uid)
            if (uid == null) Posting.forget()
        }
        // The server says nothing about the account before it agreed, so its profile is read back after that.
        androidx.compose.runtime.LaunchedEffect(uid, Agreed.account == uid) {
            if (uid != null && Agreed.account == uid && !Folenzo.setupDone.value) {
                val p = kotlinx.coroutines.withTimeoutOrNull(10_000) { runCatching { Api.myProfile() }.getOrNull() }
                if (p != null && p.setupDone) {
                    p.name?.let { vm.updateDisplayName(it) }
                    p.keepFiles?.let { vm.updateKeepFiles(it) }
                    // The hashtags come back on a new phone, and then there is nothing to pick.
                    if (vm.keywords.size < com.folenzo.app.ui.Keywords.LEAST && !p.homeTags.isNullOrEmpty()) { vm.updateKeywords(p.homeTags); vm.finishWelcome() }
                    Folenzo.finishSetup()
                }
                restoring = false
            }
        }
        androidx.compose.runtime.LaunchedEffect(uid, Agreed.account == uid, Folenzo.setupDone.value, vm.keywords) {
            if (uid != null && Agreed.account == uid && Folenzo.setupDone.value) keepTags(context, uid, vm.keywords, told = vm.welcomed)
        }
        CrashReports.Ask()
        when {
            !Folenzo.configured -> SignInMissingScreen()
            !signed -> AgeFirst { SignInScreen() }
            uid != null && Agreed.account != uid -> AgreeFirst(uid) {}
            restoring || (asking && Folenzo.setupDone.value) -> com.folenzo.app.ui.LaunchHold()
            !Folenzo.setupDone.value -> SetupScreen(vm)
            (fresh || vm.welcomeReplay) && !vm.welcomed -> com.folenzo.app.ui.WelcomeGuide(vm, slides = vm.welcomeReplay)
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

    /** Settings > Notifications, for this phone. */
    val notifications: Boolean get() = PushTokens.enabled
    fun setNotifications(on: Boolean) = PushTokens.set(on)

    val accountName: String? get() = if (Folenzo.configured) Folenzo.displayName else null
    val accountEmail: String? get() = if (Folenzo.configured) Folenzo.email else null
    val accountKind: String get() = if (Folenzo.isGoogle) "Google account" else "Email account"
    val usageShared: Boolean get() = analytics
    /** Crash reports go without asking first. Off until the person turns it on. */
    val crashReports: Boolean get() = CrashReports.always
    fun sendCrashReports(on: Boolean) = CrashReports.set(on)
    suspend fun signOut(context: android.content.Context) {
        // What was just deleted goes first: once signed out, this phone may not delete it any more.
        kotlinx.coroutines.withTimeoutOrNull(8_000) { Removals.sendAll(now = true) }
        com.folenzo.app.ui.UndoNote.clear()
        Folenzo.signOut(context)
    }
    /** Deletes the account on the server, then [wipe] clears this account's data on the phone, then signs out. */
    suspend fun deleteAccount(context: android.content.Context, wipe: () -> Unit = {}) = Folenzo.deleteAccount(context) { Saves.erase(); SpaceFiles.erase(); AppData.erase(); com.folenzo.app.ui.SpaceApps.erase(); Posted.erase(); Removals.erase(); NewPost.clear(); NewArticle.clear(); Suppliers.erase(context); wipe() }

    /**
     * Settings row for folenzo staff only: opens admin panel in the browser, where the person signs in with
     * Google again. Hidden for everyone else. Hiding it is a convenience; the console's server checks the
     * role on every call.
     */
    /** Settings > About: download and install the newest tester build, keeping everything on the phone. */
    @Composable
    fun UpdateRow() = Updates.Row()

    /** Settings > Account: the people I blocked. The only place to block somebody (Bru, 25 Dec). */
    @Composable
    fun BlockedRow() {
        var open by remember { mutableStateOf(false) }
        var n by remember { mutableStateOf<Int?>(null) }
        androidx.compose.runtime.LaunchedEffect(Folenzo.signedIn.value) { runCatching { Api.blocked() }.getOrNull()?.let { n = it.size } }
        com.folenzo.app.ui.SetRow("Blocked people", n?.let { if (it == 0) "None" else "$it" }) { open = true }
        if (open) BlockedPanel({ n = it }) { open = false }
    }

    @Composable
    fun StaffConsoleRow() {
        if (!Folenzo.configured || com.folenzo.app.BuildConfig.FOLENZO_CONSOLE_URL.isEmpty()) return
        var role by remember { mutableStateOf<String?>(null) }
        androidx.compose.runtime.LaunchedEffect(Folenzo.signedIn.value) { role = Folenzo.staffRole() }
        val r = role ?: return
        val context = androidx.compose.ui.platform.LocalContext.current
        androidx.compose.foundation.layout.Column(
            Modifier.padding(top = 12.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                .background(com.folenzo.app.ui.Card2).clickable {
                    val intent = android.content.Intent(android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse(com.folenzo.app.BuildConfig.FOLENZO_CONSOLE_URL))
                        .addCategory(android.content.Intent.CATEGORY_BROWSABLE)
                    runCatching { context.startActivity(intent) }
                }.padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text("Open ${com.folenzo.app.ui.Brand.name} Console", fontSize = 14.ds)
            Text("Staff tools, signed in as ${if (r == "admin") "an admin" else "a moderator"}. Opens in your browser.",
                fontSize = 12.ds, color = com.folenzo.app.ui.Muted)
        }
    }
}
