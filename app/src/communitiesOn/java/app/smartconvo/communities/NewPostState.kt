package app.smartconvo.communities

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.smartconvo.engine.library.Hashtags
import app.smartconvo.ui.AppViewModel
import app.smartconvo.ui.UndoNote
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where the one button of New post is: Upload, its fill moving, "Uploaded", then Post. */
internal enum class PostStep { FILES, SENDING, SENT, READY }

/** A file of the post being made, open for its small picture. */
internal class PostItem(val file: Picked) {
    val name = titleOf(file.name)
    val open = OpenedFile("new:" + file.name, file.ending)
}

/**
 * The post being made. It is kept while the app runs, so leaving the page loses nothing and an upload goes on. The files
 * go up first; the hashtags found in them can then be changed before Post makes it public. Used on the main thread.
 */
internal object NewPost {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var account: String? = null
    private var job: Job? = null
    /** The files are on the server under this post, which only its owner can see until Post. */
    private var sent: Publication? = null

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
    /** What the button says while the files go up. */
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

    val several get() = items.size > 1
    /** The one that opens first: code when there is any, unless the person tapped another. */
    val lead get() = main ?: items.firstOrNull { runsCode(it.file.ending) } ?: items.firstOrNull()

    fun use(uid: String?) { if (uid != account) { account = uid; clear() } }

    /** Empty again. What went up and was never posted is taken down. */
    fun clear() {
        reset()
        items.forEach { it.open.close() }
        items = emptyList(); main = null; description = ""; own = emptyList(); out = emptySet(); community = null; askRights = false; rights = false
    }

    /** For a community, or for the person's own page (null). What was uploaded for the other place doesn't count. */
    fun into(id: String?) { if (id != community) { reset(); community = id } }

    fun add(f: Picked) {
        if (items.size >= Api.MAX_FILES || step == PostStep.SENDING || (f.spaceId != null && items.any { it.file.spaceId == f.spaceId })) return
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
        if (!several || main === item || step == PostStep.SENDING) return
        reset()
        main = item
    }

    /** Back to Upload, for changed files or Cancel. */
    fun reset() {
        job?.cancel(); job = null
        StillMaker.done()
        sent?.let { p -> scope.launch { Api.drop(p.id) } }
        sent = null
        step = PostStep.FILES; progress = 0f; tags = emptyList()
    }

    /** A hashtag the post starts with. */
    fun startWith(tag: String) {
        own = listOf(tag) + (own - tag)
        if (step == PostStep.READY && tag !in tags && tags.size < Hashtags.MAX_ON_POST) tags = listOf(tag) + tags
    }

    /** False when it can't be a hashtag. */
    fun addTag(raw: String): Boolean {
        val t = Hashtags.typed(raw) ?: return false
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
        if (one == now || step == PostStep.SENDING || items.map { it.file } != now) return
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

    fun upload(context: Context) {
        if (step != PostStep.FILES || items.isEmpty()) return
        if (askRights && !rights) { UndoNote.show("Tick the promise first"); return }
        step = PostStep.SENDING; progress = 0f; says = "Uploading 0%"
        job = scope.launch {
            try {
                // Files from My Space, or added a moment ago, may not be together yet.
                val now = items.map { it.file }
                val one = withContext(Dispatchers.Default) { joined(now) }
                if (one != now) become(one)
                val files = sending()
                val first = files.first()
                val supplies = suppliesOf(context.applicationContext, files)
                val still = scope.async { stillOf(first, supplies[0] ?: Supplies.NONE) }
                val draft = Api.startPost(
                    community, titleOf(first.name), files.map { PickedFile(titleOf(it.name), it.mime, it.bytes) },
                    PublishOptions(description = description.trim(), pages = first.pages, contents = first.contents, allowSaving = null), rights,
                ) { p -> scope.launch { if (step == PostStep.SENDING && p.sent > progress) { progress = p.sent; says = "Uploading ${(p.sent * 100).toInt()}%" } } }
                sent = draft
                // Without them the page would open broken for everyone else, so a failure here is a failed upload.
                supplies.filterValues { !it.isEmpty }.forEach { (i, s) -> Api.putSupplies(draft.id, i, withContext(Dispatchers.Default) { s.pack() }) }
                askRights = false
                kotlinx.coroutines.withTimeoutOrNull(STILL_WAIT) { still.await() }?.let { Api.putCover(draft.id, it, "image/webp") }
                still.cancel(); StillMaker.done()
                progress = 1f; says = if (items.size == 1) "Reading your file" else "Reading your files"
                val about = description
                val found = withContext(Dispatchers.Default) { picked(files, about) }
                mine = runCatching { Api.myHashtags().map { it.first } }.getOrDefault(mine)
                tags = (own + found.filter { it !in out }).distinct().take(Hashtags.MAX_ON_POST)
                step = PostStep.SENT
                delay(700)
                step = PostStep.READY
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) {
                sent?.let { p -> scope.launch { Api.drop(p.id) } }
                sent = null; step = PostStep.FILES; progress = 0f
                if (e is ApiError && e.code == 422 && !rights && e.message.orEmpty().startsWith("confirm that you own")) askRights = true
                else UndoNote.show((e as? ApiError)?.message ?: "Can't reach dore right now. Check your connection.")
            }
        }
    }

    /** Hands the post over to [Posting] and empties the page. Says what is missing, or null when it is on its way. */
    fun post(vm: AppViewModel): String? {
        val p = sent
        if (step != PostStep.READY || p == null) return ""
        if (description.isBlank()) return "Say something about it first"
        if (tags.isEmpty()) return "Keep at least one hashtag"
        val lead = lead!!
        // Their own hashtag leads, so it is the one beside the post.
        val ordered = tags.sortedByDescending { it in own }
        val left = Posting.Left(p, extOf("file", lead.file.mime).let { if (it == "FILE") lead.file.ending.uppercase() else it }, description.trim(), ordered, ordered.firstOrNull { community == null && it in mine }, items.map { it.file })
        sent = null
        clear()
        Posting.start(vm, left)
        return null
    }

    /** A post that didn't go out comes back to the page, still uploaded when the server has it. */
    fun again(left: Posting.Left) {
        clear()
        community = left.draft.communityId.takeIf { !left.draft.personal }
        items = left.files.map { PostItem(it) }
        main = null
        description = left.description
        own = left.tags
        if (left.kept) { sent = left.draft; tags = left.tags; step = PostStep.READY; progress = 1f }
        main = if (several) items.firstOrNull { titleOf(it.file.name) == left.draft.title } else null
    }
}

/** The hashtags dore picks from a post's files: up to [Hashtags.PICKED], without the ones an admin hid. */
internal fun picked(files: List<Picked>, description: String): List<String> =
    Hashtags.pick(files.joinToString(" . ") { titleOf(it.name) }, description, files.joinToString("\n") { it.text }, files.map { it.ending }, app.smartconvo.ui.Keywords::offered, app.smartconvo.ui.Keywords.added)

/**
 * Code that was added together acts as one: the files a page or script uses go into it, and whatever it doesn't name stays
 * a file of its own. Nothing changes when there is no code, or none that dore can put together.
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
    /** What was posted. [kept]: the server still has its files, so trying again needs no new upload. */
    class Left(val draft: Publication, val type: String, val description: String, val tags: List<String>, val myHashtag: String?, val files: List<Picked>) { var kept = true }
    enum class State { GOING, DONE, FAILED }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    var now by mutableStateOf<Left?>(null)
        private set
    var state by mutableStateOf(State.GOING)
        private set
    /** Why it didn't go out. */
    var problem by mutableStateOf("")
        private set
    /** The newest post that went out, for Home to put on top. */
    var made by mutableStateOf<Publication?>(null)
        private set

    fun start(vm: AppViewModel, left: Left) {
        now = left; state = State.GOING; problem = ""
        scope.launch {
            try {
                val began = System.currentTimeMillis()
                val p = Seen.keep(Api.finishPost(left.draft.id, left.description, left.tags, left.myHashtag))
                CommunitiesEntry.event(Event.PUBLICATION_PUBLISH)
                PushTokens.enable() // who posts hears about the comments, unless they turned notices off
                keep(vm, left.files, p.id)
                delay((1_500 - (System.currentTimeMillis() - began)).coerceAtLeast(0))
                state = State.DONE
                delay(600)
                if (p.status == "waiting") UndoNote.show("We look at this file before it goes up. You'll find it in your posts.")
                else { HomeCache.posts = listOf(HomePost(p, "New")) + HomeCache.posts.orEmpty(); made = p }
                now = null
            } catch (e: Exception) {
                // 422: the server looked at the files and refused them, so they have to be chosen again.
                left.kept = !(e is ApiError && e.code in setOf(404, 409, 422))
                problem = (e as? ApiError)?.message ?: "Can't reach dore right now."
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
    fun forget() { now = null; made = null }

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
    private fun prefs() = account?.let { ctx?.getSharedPreferences("dore_posted_$it", Context.MODE_PRIVATE) }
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
