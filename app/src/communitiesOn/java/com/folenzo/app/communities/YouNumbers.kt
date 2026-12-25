package com.folenzo.app.communities

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.folenzo.app.ui.Keywords
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** What can be counted for a hashtag. [key] is the cloud's name for it; [short] stands in the circle, [long] on the blocks. */
internal enum class Count(val key: String, val short: String, val long: String = short) {
    SEEN("seen", "Seen"), OPENED("opened", "Opened"), USEFUL("useful", "Useful"), SUBSCRIBED("subscribers", "Subscribed", "Subscribers"),
    COMMENTS("comments", "Comments"), BOOKMARKS("bookmarks", "Bookmarks");

    fun of(h: HashtagScore): Int = when (this) {
        SEEN -> h.seen; OPENED -> h.opened; USEFUL -> h.useful; SUBSCRIBED -> h.subscribers; COMMENTS -> h.comments; BOOKMARKS -> h.bookmarks
    }
}

/** How a number changed against the week before. [way]: 1 up, -1 down, 0 no arrow. [says]: for a screen reader. */
internal data class Change(val way: Int, val text: String, val says: String)

/** Under 10 last week a percent misleads, so it shows the plain change. No last week: "New". */
internal fun changeOf(now: Int, last: Int?): Change {
    if (last == null) return if (now > 0) Change(0, "New", "new this week") else Change(0, "None yet", "none yet")
    val d = now - last
    if (d == 0) return Change(0, "Same", "the same as last week")
    val plain = last < 10
    val n = if (plain) number(abs(d).toLong()) else "${number((abs(d) * 100.0 / last).roundToInt().coerceAtLeast(1).toLong())}%"
    return Change(if (plain) 0 else if (d > 0) 1 else -1, if (!plain) n else if (d > 0) "+$n" else "−$n", "${if (d > 0) "up" else "down"} $n from last week")
}

/**
 * How long each fan of the circle is, from 0 to 1. The square root, so that a fan's area follows its number and a small
 * one stays visible; and against the person's other hashtags, so a small hashtag draws a smaller circle.
 */
internal fun reach(mine: List<Int>, best: Int): List<Float> {
    val top = maxOf(mine.maxOrNull() ?: 0, 1).toFloat()
    val z = 0.6f + 0.4f * sqrt(top / maxOf(best, 1)).coerceAtMost(1f)
    return mine.map { if (it > 0) maxOf(0.07f, sqrt(it / top) * z) else 0f }
}

/** "15", "Fewer than 1", or null when there is nothing to divide by. */
internal fun in100(part: Int, whole: Int): String? = if (whole <= 0) null else (part * 100.0 / whole).let { if (it < 1) "Fewer than 1" else "${it.roundToInt().coerceAtMost(100)}" }

/** The advice is worked out from the numbers. [all] in the order of the page, the strongest first. */
internal fun nextStep(all: List<HashtagScore>, at: Int, subscribers: Int): String {
    fun rate(h: HashtagScore) = if (h.opened > 0) h.subscribers.toDouble() / h.opened else 0.0
    val h = all[at]
    val first = Keywords.tag(all[0].tag)
    val average = all.sumOf { it.subscribers }.toDouble() / all.sumOf { it.opened }.coerceAtLeast(1)
    return when {
        subscribers < 10 -> "Too early to say. Post a few more before you read anything into this."
        at == 0 -> "Your strongest hashtag. One more post here is the safest next step."
        h.week == 0 -> "Nobody new this week. Post here again, or leave it and put the time into $first."
        rate(h) >= rate(all[0]) * 0.9 -> "People subscribe as often as from $first, but far fewer see it. Write one more."
        rate(h) < average * 0.92 -> "Many open it, fewer subscribe. Say in the first line what comes next."
        else -> "Steady. Keep the same kind of post coming."
    }
}

/** 1,24,424, and from 10 lakh on "12.4 lakh" and "1.2 crore". */
internal fun shortNumber(n: Int): String {
    fun one(x: Double) = "%.1f".format(java.util.Locale.ENGLISH, x).removeSuffix(".0")
    return if (n < 1_000_000) number(n.toLong()) else if (n < 10_000_000) one(n / 1e5) + " lakh" else one(n / 1e7) + " crore"
}

/** Others see how many subscribers somebody has only from this many on (24 Dec). The person always sees their own. */
internal const val PUBLIC_FROM = 10

/** What You last showed, so coming back finds it at once. It goes when somebody else signs in. */
internal object You {
    var profile by mutableStateOf<Profile?>(null)
    var numbers by mutableStateOf<MyNumbers?>(null)
    var posts by mutableStateOf<PostNumbersPage?>(null)
    var drafts by mutableStateOf<List<Publication>>(emptyList())
    var usefulThisWeek by mutableStateOf<Int?>(null)
    var unread by mutableStateOf(0)
    var photo by mutableStateOf<Photo?>(null)
    var page by mutableStateOf<PersonView?>(null) // my own page as others see it
    /** Every post of mine, also the ones being checked or taken down. */
    var mine by mutableStateOf<List<Publication>>(emptyList())
    var subs by mutableStateOf<Subs?>(null)
    /** I subscribed or left somewhere since Subs was read. */
    var subsStale by mutableStateOf(false)
    /** My posts under a hashtag, asked for when it is picked. */
    val under = mutableStateMapOf<String, PostNumbersPage>()
    /** The hashtag in the middle. */
    var tag by mutableStateOf<String?>(null)
    /** 0: You. 1: Subs. */
    var place: Int by com.folenzo.app.ui.DockFilter::community
    var public by mutableStateOf(false)
    var loadedAt = 0L
        private set

    fun clear() {
        profile = null; numbers = null; posts = null; drafts = emptyList(); usefulThisWeek = null; unread = 0; photo = null; page = null; subs = null; mine = emptyList(); subsStale = false
        subscribed.clear(); Came.clear()
        under.clear(); tag = null; place = 0; public = false; loadedAt = 0L
    }

    /** Everything at once, so the page fills as fast as the slowest answer and not their sum. */
    suspend fun load() = coroutineScope {
        suspend fun quiet(block: suspend () -> Unit) { try { block() } catch (e: CancellationException) { throw e } catch (_: Exception) { } }
        launch { quiet { photo = Api.photo(null) } }
        launch { quiet { unread = Api.inbox().let { HomeCache.hasActivity = it.show; it.unread } } }
        launch { quiet { usefulThisWeek = Api.myWeek().useful.first } }
        launch { quiet { posts = Api.myPostNumbers().also { p -> Seen.keepAll(p.items.map { it.first }) } } }
        launch { numbers = Api.myNumbers(); under.clear() }
        val me = Api.myProfile()
        profile = me
        loadedAt = System.currentTimeMillis()
        launch {
            // Uploads that stopped, on their own page and in the communities they run.
            val open = mutableListOf<Publication>()
            quiet { mine = Seen.keepAll(Api.myPosts()); open += mine.filter { it.status == "draft" } }
            me.communities.take(3).forEach { c -> quiet { open += Api.publications(c.id).second } }
            drafts = Seen.keepAll(open.distinctBy { it.id })
        }
    }

    private fun prefs(context: Context) = context.getSharedPreferences("folenzo_you", Context.MODE_PRIVATE)
    fun circle(context: Context): Set<Count> = prefs(context).getString("circle", null)?.split(' ')?.mapNotNull { k -> Count.entries.firstOrNull { it.key == k } }?.toSet()?.takeIf { it.isNotEmpty() }
        ?: setOf(Count.SEEN, Count.OPENED, Count.USEFUL, Count.SUBSCRIBED)
    fun keepCircle(context: Context, on: Set<Count>) = prefs(context).edit().putString("circle", on.joinToString(" ") { it.key }).apply()
    fun compared(context: Context): Count = prefs(context).getString("blocks", null).let { k -> Count.entries.firstOrNull { it.key == k } } ?: Count.SEEN
    fun keepCompared(context: Context, c: Count) = prefs(context).edit().putString("blocks", c.key).apply()
    /** When Subs was last looked at: a later post is new. */
    fun subsSeen(context: Context): Long = prefs(context).getLong("subs ${Folenzo.uid}", 0L)
    fun sawSubs(context: Context) = prefs(context).edit().putLong("subs ${Folenzo.uid}", System.currentTimeMillis()).apply()
}

/** What can be shown now: Seen only once views are counted for this person. */
internal fun counted(n: MyNumbers): List<Count> = if (n.updatedAt == null) Count.entries - Count.SEEN else Count.entries

/** This week and the week before for one number of a hashtag. */
internal fun HashtagScore.week(c: Count): Pair<Int, Int?> = weeks[c.key] ?: (if (c == Count.SUBSCRIBED) week else 0) to null
