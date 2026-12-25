package com.folenzo.app.communities

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.folenzo.app.engine.library.Hashtags
import com.folenzo.app.ui.AppViewModel
import com.folenzo.app.ui.UndoNote
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where the one button of New post is: Next, its fill moving while the files are read, "Ready", then Post. */
internal enum class PostStep { FILES, READING, READ, READY }

/** A file of the post being made, open for its small picture. */
internal class PostItem(val file: Picked) {
    val name = titleOf(file.name)
    val open = OpenedFile("new:" + file.name, file.ending)
}

/**
 * The post being made. It is kept while the app runs, so leaving the page loses nothing. The files are read on the phone
 * first, and the hashtags found in them can be changed. Until Post is tapped nothing of it leaves the phone (Bru, 25 Dec:
 * "unposted stay with user in device"); then [Posting] sends it. Used on the main thread.
 */
internal object NewPost {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var account: String? = null
    private var job: Job? = null
    /** The files as they will go up, the first one leading, with what their pages name (packed, by file) and the small picture. */
    class Made(val files: List<Picked>, val supplies: Map<Int, ByteArray>, val still: ByteArray?)
    private var made: Made? = null

    var items by mutableStateOf<List<PostItem>>(emptyList())
        private set
    var main by mutableStateOf<PostItem?>(null)
        private set
    var description by mutableStateOf("")
    var tags by mutableStateOf<List<String>>(emptyList())
        private set
    var step by mutableStateOf(PostStep.FILES)
        private set
    var progress by mutableFloatStateOf(0f)
        private set
    /** What the button says while the files are read. */
    var says by mutableStateOf("")
        private set
    /** Their first post: they have to say the files are theirs to share. */
    var askRights by mutableStateOf(false)
        private set
    var rights by mutableStateOf(false)
    /** The community this goes to; null: the person's own page. */
    var community by mutableStateOf<String?>(null)
        private set
    /** Hashtags the person typed, or came here with: the first one is the one beside the post on Home. */
    private var own: List<String> = emptyList()
    /** The ones they took out: they stay out when a file is added and looked at again. */
    private var out: Set<String> = emptySet()
    private var mine: List<String> = emptyList()

    /** What the post is, which the server adds beside its hashtags: #CodePin when code runs in it. */
    val kinds get() = if (items.any { runsCode(it.file.ending) }) listOf("code pin") else emptyList()
    val several get() = items.size > 1
    /** The one that opens first: code when there is any, unless the person tapped another. */
    val lead get() = main ?: items.firstOrNull { runsCode(it.file.ending) } ?: items.firstOrNull()

    fun use(uid: String?) { if (uid != account) { account = uid; clear() } }

    /** Empty again. */
    fun clear() {
        reset()
        items.forEach { it.open.close() }
        items = emptyList(); main = null; description = ""; own = emptyList(); out = emptySet(); community = null; askRights = false; rights = false
    }

    /** For a community, or for the person's own page (null). */
    fun into(id: String?) { if (id != community) { reset(); community = id } }

    fun add(f: Picked) {
        if (items.size >= Api.MAX_FILES || step == PostStep.READING || (f.spaceId != null && items.any { it.file.spaceId == f.spaceId })) return
        reset()
        items = items + PostItem(f)
    }

    fun remove(item: PostItem) {
        reset()
        items = items - item
        if (main === item) main = null
        item.open.close()
    }

    fun opensFirst(item: PostItem) {
        if (!several || main === item || step == PostStep.READING) return
        reset()
        main = item
    }

    /** Back to Next, for changed files or Cancel. */
    fun reset() {
        job?.cancel(); job = null
        StillMaker.done()
        made = null
        step = PostStep.FILES; progress = 0f; tags = emptyList()
    }

    /** A hashtag the post starts with. */
    fun startWith(tag: String) {
        if (tag in Hashtags.KINDS) return // it comes by itself
        own = listOf(tag) + (own - tag)
        if (step == PostStep.READY && tag !in tags && tags.size < Hashtags.MAX_ON_POST) tags = listOf(tag) + tags
    }

    /** False when it can't be a hashtag. */
    fun addTag(raw: String): Boolean {
        val t = Hashtags.typed(raw) ?: return false
        if (t in Hashtags.KINDS) return false
        if (t !in tags && tags.size < Hashtags.MAX_ON_POST) { tags = tags + t; own = own + t; out = out - t }
        return true
    }
    fun cutTag(t: String) { tags = tags - t; own = own - t; out = out + t }

    /** What goes up: the file that opens first leads. */
    private fun sending(): List<Picked> = lead!!.file.let { first -> listOf(first) + (items.map { it.file } - first) }

    /** Files of one piece of code become one, whichever order they were added in. */
    suspend fun join() {
        val now = items.map { it.file }
        val one = withContext(Dispatchers.Default) { joined(now) }
        if (one == now || step == PostStep.READING || items.map { it.file } != now) return
        reset()
        become(one)
    }

    private fun become(one: List<Picked>) {
        val kept = items.filter { it.file in one }
        (items - kept.toSet()).forEach { it.open.close() }
        items = one.map { f -> kept.firstOrNull { it.file === f } ?: PostItem(f) }
        main = null
    }

    /** The small picture of the post's main file, as it looks when it is opened. A web page or code is drawn by [StillMaker]. */
    private suspend fun stillOf(first: Picked, supplies: Supplies): ByteArray? = runCatching {
        if (runsCode(first.ending)) StillMaker.make(first, supplies) else stillOf(lead!!.open)
    }.onFailure { if (it is CancellationException) throw it }.getOrNull()

    /** What the web pages among [files] name, by the file's place in the post. */
    private suspend fun suppliesOf(context: Context, files: List<Picked>): Map<Int, Supplies> = files.withIndex().filter { it.value.ending in setOf("html", "htm", "js") }
        .associate { (i, f) -> i to Suppliers.gather(context, withContext(Dispatchers.Default) { OpenedFile.livePage(context, f.ending, f.bytes) }) }

    /** Whether they still have to say the files are theirs to share. When that can't be told now, the server says it at Post. */
    private suspend fun promiseMissing(): Boolean = !rights && try {
        community?.let { Seen.communities[it]?.promised == false } ?: Api.myPosts().isEmpty()
    } catch (e: CancellationException) { throw e } catch (_: Exception) { false }

    /** Reads the files on the phone and finds their hashtags. Nothing of them is sent: that is for Post. */
    fun read(context: Context) {
        if (step != PostStep.FILES || items.isEmpty()) return
        step = PostStep.READING; progress = 0.1f; says = if (several) "Reading your files" else "Reading your file"
        job = scope.launch {
            try {
                // Files from My Space, or added a moment ago, may not be together yet.
                val now = items.map { it.file }
                val one = withContext(Dispatchers.Default) { joined(now) }
                if (one != now) become(one)
                val files = sending()
                val first = files.first()
                val supplies = suppliesOf(context.applicationContext, files)
                progress = 0.4f
                val still = scope.async { stillOf(first, supplies[0] ?: Supplies.NONE) }
                try {
                    val packed = withContext(Dispatchers.Default) { supplies.filterValues { !it.isEmpty }.mapValues { it.value.pack() } }
                    val about = description
                    val found = withContext(Dispatchers.Default) { picked(files, about) }
                    mine = runCatching { Api.myHashtags().map { it.first } }.getOrDefault(mine)
                    askRights = promiseMissing()
                    progress = 0.7f
                    made = Made(files, packed, kotlinx.coroutines.withTimeoutOrNull(STILL_WAIT) { still.await() })
                    tags = (own + found.filter { it !in out }).distinct().take(Hashtags.MAX_ON_POST)
                } finally { still.cancel(); StillMaker.done() }
                progress = 1f
                step = PostStep.READ
                delay(700)
                step = PostStep.READY
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) {
                made = null; step = PostStep.FILES; progress = 0f
                UndoNote.show((e as? ApiError)?.message ?: "Couldn't read these files. Try again.")
            }
        }
    }

    /** Hands the post over to [Posting] and empties the page. Says what is missing, or null when it is on its way. */
    fun post(vm: AppViewModel): String? {
        val m = made
        if (step != PostStep.READY || m == null) return ""
        if (description.isBlank()) return "Say something about it first"
        if (tags.isEmpty()) return "Keep at least one hashtag"
        if (askRights && !rights) return "Tick the promise first"
        if (Posting.busy) return "Your last post is still going out. Try again when it's up"
        val lead = lead!!
        // Their own hashtag leads, so it is the one beside the post.
        val ordered = tags.sortedByDescending { it in own }
        val left = Posting.Left(m, community, extOf("file", lead.file.mime).let { if (it == "FILE") lead.file.ending.uppercase() else it }, description.trim(), ordered, ordered.firstOrNull { community == null && it in mine }, items.map { it.file }, rights)
        clear()
        Posting.start(vm, left)
        return null
    }

    /** A post that didn't go out comes back to the page, ready to post again unless the server refused its files. */
    fun again(left: Posting.Left) {
        clear()
        community = left.community
        items = left.files.map { PostItem(it) }
        main = if (several) items.firstOrNull { it.file === left.made.files.first() } else null
        description = left.description
        own = left.tags
        rights = left.rights
        askRights = left.askRights
        if (!left.refused) { made = left.made; tags = left.tags; mine = listOfNotNull(left.myHashtag); step = PostStep.READY; progress = 1f }
    }
}

/** The hashtags folenzo picks from a post's files: up to [Hashtags.PICKED], without the ones an admin hid. */
internal fun picked(files: List<Picked>, description: String): List<String> =
    Hashtags.pick(files.joinToString(" . ") { titleOf(it.name) }, description, files.joinToString("\n") { it.text }, files.map { it.ending }, com.folenzo.app.ui.Keywords::offered, com.folenzo.app.ui.Keywords.added)

/**
 * Code that was added together acts as one: the files a page or script uses go into it, and whatever it doesn't name stays
 * a file of its own. Nothing changes when there is no code, or none that folenzo can put together.
 */
internal fun joined(files: List<Picked>): List<Picked> {
    val code = files.filter { CodeBox.isCode(it.ending) || it.name.substringAfterLast('.').lowercase() in setOf("jsx", "tsx", "mjs") }
    if (code.isEmpty() || (files.size == 1 && code[0].ending in setOf("html", "htm", "js", "py"))) return files
    val loose = files.associateWith { Loose(it.name, it.bytes) }
    val words = files.filter { it in code || it.ending == "css" || it.ending == "json" }.associateWith { it.bytes.decodeToString() }
    fun named(f: Picked) = words.any { (by, text) -> by !== f && f.name in text }
    val together = files.filter { it in code || it.ending == "css" || (named(it) && it.ending !in setOf("pdf", "docx", "pptx", "ppsx")) }
    val b = CodeBox.of(together.map(loose::getValue)) as? Boxed.Runs ?: return files
    val taken = together.filter { loose.getValue(it) in b.taken }
    if (b.ending == "py") return files
    val lead = taken.firstOrNull { it.ending == "html" || it.ending == "htm" } ?: taken.first()
    val made = Picked("${b.name}.html", "text/html", b.bytes, null, emptyList(), taken.joinToString(" ") { it.text }, lead.spaceId?.takeIf { taken.size == 1 })
    return listOf(made) + (files - taken.toSet())
}

/** The post on its way out: Home shows it as one slim line at the top, which then becomes the post. */
internal object Posting {
    /** What was posted: [files] as they stand on the page, [made] as they go up. */
    class Left(val made: NewPost.Made, val community: String?, val type: String, val description: String, val tags: List<String>, val myHashtag: String?, val files: List<Picked>, val rights: Boolean) {
        /** The server looked at the files and refused them, so they have to be chosen again. */
        var refused = false
        /** The server wants to hear first that the files are theirs to share. */
        var askRights = false
    }
    enum class State { GOING, DONE, FAILED }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    var now by mutableStateOf<Left?>(null)
        private set
    var state by mutableStateOf(State.GOING)
        private set
    /** How much of the files is up, 0 to 1. */
    var progress by mutableFloatStateOf(0f)
        private set
    /** Why it didn't go out. */
    var problem by mutableStateOf("")
        private set
    /** The newest post that went out, for Home to put on top. */
    var made by mutableStateOf<Publication?>(null)
        private set
    val busy get() = now != null && state == State.GOING

    /** The files leave the phone here, and nowhere before it. */
    fun start(vm: AppViewModel, left: Left) {
        now = left; state = State.GOING; problem = ""; progress = 0f
        job = scope.launch {
            var draft: String? = null
            try {
                val began = System.currentTimeMillis()
                val first = left.made.files.first()
                val id = Api.startPost(
                    left.community, titleOf(first.name), left.made.files.map { PickedFile(titleOf(it.name), it.mime, it.bytes) },
                    PublishOptions(description = left.description, pages = first.pages, contents = first.contents, allowSaving = null), left.rights,
                ) { p -> scope.launch { if (now === left && p.sent > progress) progress = p.sent } }.id
                draft = id
                // Without them the page would open broken for everyone else, so a failure here is a post that didn't go out.
                left.made.supplies.forEach { (i, zip) -> Api.putSupplies(id, i, zip) }
                left.made.still?.let { Api.putCover(id, it, "image/webp") }
                progress = 1f
                val p = Seen.keep(Api.finishPost(id, left.description, left.tags, left.myHashtag))
                draft = null // it is out: nothing after this may take it down
                CommunitiesEntry.event(Event.PUBLICATION_PUBLISH)
                try { keep(vm, left.files, p.id) } catch (e: CancellationException) { throw e } catch (_: Exception) {}
                delay((1_500 - (System.currentTimeMillis() - began)).coerceAtLeast(0))
                state = State.DONE
                delay(600)
                if (p.status == "waiting") UndoNote.show("We look at this file before it goes up. You'll find it in your posts.")
                else { HomeCache.posts = listOf(HomePost(p, "New")) + HomeCache.posts.orEmpty(); made = p }
                now = null
            } catch (e: Exception) {
                // Not posted, so nothing of it stays on the server.
                draft?.let { id -> scope.launch { Api.drop(id) } }
                if (e is CancellationException) throw e
                val code = (e as? ApiError)?.code
                left.askRights = code == 422 && !left.rights && e.message.orEmpty().startsWith("confirm that you own", ignoreCase = true)
                left.refused = code in setOf(404, 409, 422) && !left.askRights
                problem = if (left.askRights) "Say first that the files are yours to share" else (e as? ApiError)?.message ?: "Can't reach ${com.folenzo.app.ui.Brand.name} right now."
                state = State.FAILED
            }
        }
    }

    /** An article went out: Home puts it on top. */
    fun out(p: Publication) {
        if (p.status == "waiting") { UndoNote.show("We look at this before it goes up. You'll find it in your posts."); return }
        HomeCache.posts = listOf(HomePost(p, "New")) + HomeCache.posts.orEmpty(); made = p
    }

    /** Takes a post that didn't go out back to New post. */
    fun back() { now?.let { NewPost.again(it) }; now = null }
    /** Signed out. A post on its way is stopped, and what had gone up is taken down. */
    fun forget() { job?.cancel(); job = null; now = null; made = null }

    /** What was posted is in My Space too, marked as posted. */
    private suspend fun keep(vm: AppViewModel, files: List<Picked>, pid: String) = files.forEach { f ->
        if (f.spaceId != null) Posted.mark(f.spaceId, pid)
        else if (f.ending in Downloads.READ_HERE) vm.importBytes(f.name, f.bytes, quiet = true) { id ->
            if (id != null) Posted.mark(id, pid) else scope.launch { runCatching { Posted.mark(SpaceFiles.add(titleOf(f.name), f.mime, f.bytes).id, pid) } }
        }
        else runCatching { Posted.mark(SpaceFiles.add(titleOf(f.name), f.mime, f.bytes).id, pid) }
    }
}

/** Which My Space files are posted, and in which post. Each account has its own list. */
internal object Posted {
    private var ctx: Context? = null
    private var account: String? = null
    var of by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    fun init(context: Context) { ctx = context.applicationContext }
    private fun prefs() = account?.let { ctx?.getSharedPreferences("folenzo_posted_$it", Context.MODE_PRIVATE) }
    fun use(uid: String?) { if (uid != account) { account = uid; of = prefs()?.all.orEmpty().mapValues { it.value.toString() } } }
    fun mark(file: String, pid: String) { of = of + (file to pid); prefs()?.edit()?.putString(file, pid)?.apply() }
    /** The post is gone, or its files are private again. */
    fun forget(pid: String) {
        val gone = of.filterValues { it == pid }.keys
        if (gone.isEmpty()) return
        of = of - gone
        prefs()?.edit()?.apply { gone.forEach { remove(it) } }?.apply()
    }
    fun erase() { prefs()?.edit()?.clear()?.apply(); of = emptyMap(); account = null }
}
