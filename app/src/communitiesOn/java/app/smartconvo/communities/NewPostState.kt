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
    private var mine: List<String> = emptyList()

    val several get() = items.size > 1
    /** Several files with code in them, and the one that opens first isn't chosen. */
    val needsMain get() = several && main == null && items.any { runsCode(it.file.ending) || it.file.ending == "css" }
    val lead get() = main ?: items.firstOrNull()

    fun use(uid: String?) { if (uid != account) { account = uid; clear() } }

    /** Empty again. What went up and was never posted is taken down. */
    fun clear() {
        reset()
        items.forEach { it.open.close() }
        items = emptyList(); main = null; description = ""; own = emptyList(); community = null; askRights = false; rights = false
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
        if (t !in tags && tags.size < Hashtags.MAX_ON_POST) { tags = tags + t; own = own + t }
        return true
    }
    fun cutTag(t: String) { tags = tags - t; own = own - t }

    /** What goes up: the file that opens first leads. A web page takes in the styles and scripts it names, so it is whole wherever it opens. */
    private fun sending(): List<Picked> {
        val first = lead!!.file
        val others = items.map { it.file } - first
        if (first.ending != "html") return listOf(first) + others
        val (page, used) = wholePage(first.bytes.decodeToString(), others.associateBy { it.name.lowercase() })
        return listOf(if (used.isEmpty()) first else Picked(first.name, first.mime, page.toByteArray(), null, emptyList(), first.text, first.spaceId)) + (others - used)
    }

    /** The small picture of the post's main file, as it looks when it is opened. A web page or code is drawn by [StillMaker]. */
    private suspend fun stillOf(first: Picked, supplies: Supplies): ByteArray? = runCatching {
        if (runsCode(first.ending)) StillMaker.make(first, supplies) else stillOf(lead!!.open)
    }.onFailure { if (it is CancellationException) throw it }.getOrNull()

    /** What the web pages among [files] name, by the file's place in the post. */
    private suspend fun suppliesOf(context: Context, files: List<Picked>): Map<Int, Supplies> = files.withIndex().filter { it.value.ending in setOf("html", "htm", "js") }
        .associate { (i, f) -> i to Suppliers.gather(context, withContext(Dispatchers.Default) { OpenedFile.livePage(context, f.ending, f.bytes) }) }

    fun upload(context: Context) {
        if (step != PostStep.FILES || items.isEmpty() || needsMain) return
        if (askRights && !rights) { UndoNote.show("Tick the promise first"); return }
        step = PostStep.SENDING; progress = 0f; says = "Uploading 0%"
        job = scope.launch {
            try {
                val files = withContext(Dispatchers.Default) { sending() }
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
                tags = (own + found).distinct()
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

/** The hashtags dore picks from a post's files: always [Hashtags.PICKED], without the ones an admin hid. */
internal fun picked(files: List<Picked>, description: String): List<String> =
    Hashtags.pick(files.joinToString(" . ") { titleOf(it.name) }, description, files.joinToString(" ") { it.text }, files.map { it.ending }, app.smartconvo.ui.Keywords::offered)

/** A web page with the styles and scripts it names, and the pictures, written into it, and which files those were. */
internal fun wholePage(html: String, files: Map<String, Picked>): Pair<String, Set<Picked>> {
    val used = LinkedHashSet<Picked>()
    fun find(link: String) = files[link.substringBefore('?').substringBefore('#').trimEnd('/').substringAfterLast('/').lowercase()]
    fun text(f: Picked) = f.bytes.decodeToString()
    var page = Regex("(?i)<link\\b[^>]*?href\\s*=\\s*[\"']?([^\"'>\\s]+)[^>]*>").replace(html) { m ->
        val f = find(m.groupValues[1])?.takeIf { it.ending == "css" } ?: return@replace m.value
        used += f; "<style>${text(f)}</style>"
    }
    page = Regex("(?is)<script\\b([^>]*?)\\bsrc\\s*=\\s*[\"']?([^\"'>\\s]+)[\"']?([^>]*)>\\s*</script>").replace(page) { m ->
        val f = find(m.groupValues[2])?.takeIf { it.ending == "js" } ?: return@replace m.value
        used += f; "<script${m.groupValues[1]}${m.groupValues[3]}>${text(f).replace(Regex("(?i)</script"), "<\\\\/script")}</script>"
    }
    page = Regex("(?i)(<img\\b[^>]*?\\bsrc\\s*=\\s*[\"']?)([^\"'>\\s]+)").replace(page) { m ->
        val f = find(m.groupValues[2])?.takeIf { isPicture(it.ending) } ?: return@replace m.value
        used += f; m.groupValues[1] + "data:${f.mime};base64," + java.util.Base64.getEncoder().encodeToString(f.bytes)
    }
    return page to used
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
