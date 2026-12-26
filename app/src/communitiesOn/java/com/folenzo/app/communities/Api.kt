package com.folenzo.app.communities

import com.folenzo.app.ui.PlanGate
import com.folenzo.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.UUID

/**
 * Home's look from admin panel > App look (cloud config/home). The defaults are Bru's monochrome file feed
 * (18 Dec), which replaced the 3D deck. Colours and fonts are the app's own.
 */
data class HomeLook(
    val pageSize: Int = 20, val pages: Int = 3, val preload: Int = 4, val pullRefresh: Boolean = true, val pullDp: Int = 60,
    val hideHead: Boolean = true, val hideAfterDp: Int = 60, val showAgainDp: Int = 4,
    val keywordChips: Boolean = true, val edgeDots: Boolean = false, val litBy: String = "visible", val ledColours: Boolean = true, val chipSp: Int = 9, val chipOpacity: Int = 42, val chipLitScale: Int = 108,
    val sideDp: Int = 32, val gapDp: Int = 14, val cardPadDp: Int = 18, val cornerDp: Int = 22,
    val descLines: Int = 4, val cardMinDp: Int = 0, val focusBorder: Boolean = true,
    val showSource: Boolean = true, val showDate: Boolean = true, val showVerified: Boolean = true, val showPinned: Boolean = true,
    val showTypeTag: Boolean = true, val showFileSize: Boolean = true, val showReason: Boolean = false,
    val markKeywords: Boolean = false, val showBookmark: Boolean = true,
    val showCounts: Boolean = true, val showCharCount: Boolean = false, val showEnd: Boolean = true,
    // 19 Dec (Master): "lines" = full-width posts with a thin line between them, "boxes" = each post in a box.
    val postBox: String = "lines",
    // 20 Dec (round 1): the bulb (Useful) and Repost replace the heart; their animations (Console "Bulb and Repost").
    val showUseful: Boolean = true, val showRepost: Boolean = true, val fxOn: Boolean = true, val fxParticles: Int = 14,
    val fxSpeed: Int = 100, val fxTint: String = "ink", val fxHex: String = "#F5B83D",
    // What is open for this person (Console > Settings "Lock Home and Community"). Not part of config/home.
    val plan: Plan = Plan(),
    val motion: com.folenzo.app.ui.MotionSettings = com.folenzo.app.ui.MotionSettings(),
    // What a post's file details show (Console "Files").
    val showOpened: Boolean = true, val showFileKeywords: Boolean = true,
    val fileDots: Boolean = true,
    // 0.9.96: the icons in a code pin's description (Console "Post icons"), and how long the name on the own profile stays.
    val iconsOn: Boolean = true, val iconsEveryMs: Int = 1800, val iconsColors: String = "color",
    /** A tap on a post's hashtag opens its card, which can show only its posts. Off (Bru, 25 Dec): a tap does nothing and nothing filters Home. */
    val hashtagFilter: Boolean = true,
    val iconSet: String = POST_ICONS.take(24).joinToString(",") { it.key }, val nameHoldS: Int = 7,
    // The two pictures behind Community (panel: Backgrounds, config/backgrounds).
    val back: BackLook = BackLook(),
)

/** Off: everything is open. On: everything after the details, except the first [previewPosts] on Home. */
data class Plan(val gate: Boolean = false, val details: Boolean = false, val previewPosts: Int = 0)

/**
 * One file of a post (a post carries 1 to 5). [index] 0 is the main file; its name is the post's title. [views]: how
 * many people opened it. [words] is null for a scan and for posts from before the cloud counted them.
 */
data class PostFile(
    val index: Int, val name: String, val mime: String?, val size: Long, val pages: Int?,
    val views: Int = 0, val comments: Int = 0, val words: Int? = null, val keywords: List<String> = emptyList(),
    /** How many tables and pictures it has (null: not known), and how many people keep it in My Space. */
    val tables: Int? = null, val pictures: Int? = null, val saves: Int = 0,
    /** The person who posted it deleted this file. The post stays, and the file can't be opened, saved or downloaded. */
    val gone: Boolean = false,
)

/** A post I bookmarked files of. [files]: which ones; null = all of them (an older cloud saves whole posts). */
/** A bookmarked file its maker removed: it stays in the list, as a name only, until [until]. [newId]: the post that took its place. */
class LeavingFile(val pid: String, val file: Int, val name: String, val kind: String, val mime: String?, val community: String, val at: Long, val until: Long, val newId: String? = null)

data class SavedPost(val publication: Publication, val files: Set<Int>?, val at: Long)

/** A file picked on the Upload page: its name, type and bytes. */
class PickedFile(val name: String, val mime: String, val bytes: ByteArray)

data class Community(
    val id: String, val handle: String, val name: String, val description: String, val verified: Boolean,
    val followers: Int, val publications: Int, val following: Boolean = false, val muted: Boolean = false,
    val role: String = "reader",
    /** school, books, society, coaching or other: Discover's chips. */
    val kind: String = "other",
    /** Its card: a colour and a drawn background. */
    val card: CardLook = CardLook(),
    /** The @username of who made it (the community's own page only). */
    val owner: String? = null,
    /** Its posts reach me because I follow the person who owns it. */
    val throughPerson: Boolean = false,
    /** What readers may do with new posts here, chosen when it was made. */
    val allowAsk: Boolean = true,
    val allowSaving: Boolean = false,
    /** The owner promised once to post only what the community may share; until then a post asks for it. */
    val promised: Boolean = false,
) {
    val isAdmin get() = role == "owner" || role == "admin"
}

/** Downloads are off everywhere for now (round 4, 23 Dec). This is the one switch that brings them back. */
internal const val DOWNLOADS = false

data class Publication(
    val id: String, val communityId: String, val communityHandle: String, val communityName: String,
    val verified: Boolean, val title: String, val kind: String, val mime: String?, val size: Long,
    val sha256: String, val status: String, val publishedAt: String?,
    /** The publisher lets readers keep a copy in their own library. Otherwise it is read in memory only. */
    val allowSaving: Boolean = false,
    /** book, notes, notice, form or other. */
    val category: String = "other",
    val description: String = "",
    val pages: Int? = null,
    val contents: List<Pair<String, Int?>> = emptyList(),
    val hasCover: Boolean = false,
    val allowDiscussions: Boolean = true,
    val pinnedUntil: String? = null,
    val discussions: Int = 0,
    val saves: Int = 0,
    val reactions: Map<String, Int> = emptyMap(),
    /** The words the cloud found in the post (search words; newer clouds only). */
    val keywords: List<String> = emptyList(),
    /** The upload's hashtags, best first, folded ("study notes"); shown as #StudyNotes. */
    val hashtags: List<String> = emptyList(),
    /** The bulb (Useful) and Repost counts (round 1). */
    val useful: Int = 0,
    val reposts: Int = 0,
    /** The post's files, main file first (empty for a text update or an older cloud: then it is one file). */
    val files: List<PostFile> = emptyList(),
    /** The publisher lets readers ask folenzo about it. Kept from the server; nothing asks while answering is parked. */
    val allowAsk: Boolean = true,
    /** Posted on the person's own page: [communityHandle] is their @username and [communityName] their name. */
    val personal: Boolean = false,
    /** The poster's own hashtag it was posted in, if any. */
    val myHashtag: String? = null,
    /** The file that opens first, picked by the poster. */
    val mainFile: Int = 0,
    /** For the round face at the top of a post on Home: a community's card, or when the person's photo was put up. */
    val card: CardLook? = null,
    val photoAt: String? = null,
    /** City and country, when the person shows them. */
    val place: String? = null,
) {
    /** Who posted it: @username for a person, the name for a community. # is only for hashtags. */
    val byline: String get() = who(communityHandle.takeIf { personal }, communityName)
}

/** A person as shown on posts and comments: @username, or the name when the cloud sent no username. */
internal fun who(username: String?, name: String): String = username?.takeIf { it.isNotBlank() }?.let { "@$it" } ?: name

/** Which uploads I marked Useful or reposted (GET /me/marks), for the icons on a new phone. Bookmarks are in [Saves]. */
data class Marks(val useful: Set<String>, val repost: Set<String>)

/** A page of uploads matching the reader's hashtags, each with the hashtags it matched. */
data class PostsPage(
    val items: List<Pair<Publication, List<String>>>, val next: String?,
    /** There are more posts, and they open once the person gives their details. */
    val locked: Boolean = false,
)

/** What the publisher chose on the New publication page. */
data class PublishOptions(
    val category: String = "other", val description: String = "", val pages: Int? = null,
    val contents: List<Pair<String, Int?>> = emptyList(), /** null: what the community lets readers do. */
    val allowSaving: Boolean? = false,
    val allowDiscussions: Boolean = true, val notify: Boolean = true, val pinUntil: String? = null,
    val cover: Pair<ByteArray, String>? = null,
    /** The hashtags the person posting confirmed, from the shared list. */
    val hashtags: List<String> = emptyList(),
)

/** Where a publish is, for the moving bar (no percentage): sending the file, then the server reading it. */
enum class PublishStage { UPLOADING, PREPARING }

/** Where a publish is, with the file being sent for a post of several files ("2 of 5"). */
data class PublishProgress(
    val stage: PublishStage, val file: Int = 1, val files: Int = 1,
    /** How much of all the files has left the phone, 0 to 1. */
    val sent: Float = 0f,
)

/** A person (0.9.6): friends = you follow each other. */
data class Person(
    val username: String, val name: String, val bio: String = "", val followers: Int = 0, val following: Int = 0,
    val youFollow: Boolean = false, val followsYou: Boolean = false, val friend: Boolean = false, val me: Boolean = false,
    /** Where they are, in their own words. */
    val place: String = "",
    /** When they joined. */
    val since: String? = null,
)

/** The photo a person added to their profile: a short-lived link to it, and when it was put up. The Google account's is never used. */
data class Photo(val url: String, val at: String)

data class PersonView(val person: Person, val communities: List<Community>, val posts: List<Publication>, val totals: Totals? = null, val work: Work? = null)

data class Profile(
    val name: String?, val username: String?, val bio: String, val keepFiles: String?, val setupDone: Boolean,
    val followers: Int, val following: Int, val communities: List<Community>,
    /** People (0.9.6): who follows you, and how many people you follow. */
    val peopleFollowers: Int = 0, val peopleFollowing: Int = 0,
    val place: String = "",
    /** How many times readers found my files useful, and how many posts I may still make today (null: an older cloud). */
    val useful: Int? = null, val postsLeft: Int? = null,
    /** When they joined. */
    val since: String? = null,
    /** The hashtags kept with the account. Null from an older cloud. */
    val homeTags: List<String>? = null,
)

data class Discussion(
    val id: String, val passage: String, val quote: String, val label: String, val text: String, val name: String,
    val publisher: Boolean, val mine: Boolean, val replyTo: String?, val createdAt: String?, val publicationId: String? = null,
    /** Its writer took it back; only its place is left, because someone answered it. */
    val deleted: Boolean = false,
    /** Mine, or on a post of mine: whoever posted looks after the comments (Master, 24 Dec). */
    val canDelete: Boolean = mine,
)

/** What a report did: [away], whoever it is about is out of my sight until our team decides, and their [username] when it is known here. */
data class Reported(val away: Boolean, val username: String?)

/** The numbers at the top of a community's page. */
data class CommunityStats(val documents: Int, val followers: Int, val useful: Int, val doubts: Int)

/**
 * One of my hashtags: my posts under it that are up, how many people had them on screen and opened them, and the subscribers
 * it brought, in all and in the last seven days. [weeks]: "seen", "opened", "useful", "subscribers", "comments" and "bookmarks",
 * each as what came new this week and last week. Null: there was no last week to compare with. No key: not counted.
 */
data class HashtagScore(
    val tag: String, val posts: Int, val seen: Int, val opened: Int, val subscribers: Int, val week: Int,
    val useful: Int = 0, val comments: Int = 0, val bookmarks: Int = 0, val weeks: Map<String, Pair<Int, Int?>> = emptyMap(),
)

/** One row of "From who you follow": a person or a community, and its newest post (null: none yet). */
data class Sub(val username: String?, val name: String, val community: Community?, val mine: Boolean, val last: Publication?) {
    val id: String get() = community?.id ?: username.orEmpty()
}

/** Who came: one person by name, or a number of them. [community]: they subscribed to it, and not to me. [on]: today, yesterday or week. */
data class News(val on: String, val at: String?, val count: Int, val username: String?, val name: String?, val communityId: String?, val community: String?)

/** Somebody who posts under the same hashtags as I do, and their newest post there. */
data class Alike(val username: String, val name: String, val hashtags: List<String>, val post: Publication)

/** The Community page's news and people. */
data class MyCircle(val news: List<News>, val people: List<Alike>)

/** Whether a community may have a name: free, taken, near (too close to a verified one's) or bad. [other]: a free one like it. */
data class NameCheck(val state: String, val other: String?)

/** [made] and [most]: how many communities this account made, and may make in all. */
data class Subs(val items: List<Sub>, val made: Int, val most: Int)

/** What somebody's live posts add up to, and how many there are for each hashtag, the most first. */
data class Work(val posts: Int, val useful: Int, val hashtags: List<Pair<String, Int>>)

/** My subscribers. [other]: the ones no post brought, or from before that was kept. [updatedAt]: when a view last came in. */
data class MyNumbers(val subscribers: Int, val week: Int, val other: Int, val otherWeek: Int, val updatedAt: String?, val hashtags: List<HashtagScore>)

/** How one of my posts does. [days]: new people who saw it on each of the last 14 days, today last. */
data class PostNumbers(val seen: Int, val opened: Int, val useful: Int, val subscribers: Int, val comments: Int, val bookmarks: Int, val days: List<Int>, val used: Int = 0)

data class PostNumbersPage(val seen: Int, val opened: Int, val subscribers: Int, val updatedAt: String?, val items: List<Pair<Publication, PostNumbers>>)

/** My own numbers as (this week, the week before), and my files most people found useful: id, name, how many. */
data class MyWeek(
    val followers: Pair<Int, Int>, val joined: Pair<Int, Int>, val useful: Pair<Int, Int>, val saves: Pair<Int, Int>, val doubts: Pair<Int, Int>,
    val top: List<Triple<String, String, Int>>,
)

data class Discover(
    val popular: List<Publication>, val verifiedNew: List<Publication>, val communities: List<Community>,
    /** People to follow (newer clouds only). */
    val people: List<Person> = emptyList(),
)

/** One line of Activity: a comment on what I posted, an answer to my comment, new subscribers. */
data class Notice(
    val id: String, val title: String, val communityId: String, val kind: String, val read: Boolean,
    val publicationId: String? = null, val passage: String? = null, val count: Int = 1, val createdAt: String? = null,
    /** Who it was, when it was one person: their @username and name. */
    val who: Pair<String, String>? = null,
)

/** Activity's lines, and whether this person has an Activity at all (something happened, or they run a community). */
data class Inbox(val items: List<Notice>, val show: Boolean) { val unread get() = items.count { !it.read } }

/** The numbers on my own profile: My Space, my communities' files, and people. */
data class MyTotals(
    val space: Totals, val community: Totals, val saved: Int, val comments: Int, val questions: Int,
    val communitiesRun: Int, val communitiesFollowing: Int, val peopleFollowing: Int, val followers: Int,
)

/** A refusal from the server, with its message (and the structured detail when there is one). */
class ApiError(val code: Int, message: String, val detail: JSONObject? = null) : Exception(message)

/**
 * The Communities API on Cloud Run. Every call carries the Firebase sign-in token and an App Check token;
 * the server decides what this account may do. Nothing here talks to Firestore or Storage directly,
 * except the short signed links the server hands out.
 */
object Api {
    private val base get() = BuildConfig.FOLENZO_API_URL.trimEnd('/') + "/v1/c"

    /** Tests only: answers calls instead of the server (screenshots of the Community pages). */
    @Volatile internal var fake: ((method: String, path: String, body: JSONObject?) -> JSONObject)? = null
    /** Tests only: what a download link gives. */
    @Volatile internal var fakeBytes: ((url: String) -> ByteArray)? = null
    /** Tests only: takes an upload and says how much of it went. */
    @Volatile internal var fakePut: ((bytes: ByteArray, sent: (Int) -> Unit) -> Unit)? = null

    /**
     * One server call. On a weak signal it gives up sooner than before (it could spin for two minutes): shorter
     * waits, one quiet retry for reads (a GET is safe to repeat; the retry also lands on a warmed-up Cloud Run), and
     * a plain "you're offline" when the phone has no connection at all.
     */
    private suspend fun call(method: String, path: String, body: JSONObject? = null): JSONObject {
        return try { send(method, path, body) } catch (e: ApiError) {
            // The server's lock is the real one: when it says no, the app catches up with it.
            if (e.detail?.optString("code") == "details_needed") { PlanGate.gate = true; PlanGate.details = false; PlanGate.ask = true }
            if (e.detail?.optString("code") == "agree_first") Agreed.forget()
            throw e
        }
    }

    private suspend fun send(method: String, path: String, body: JSONObject?): JSONObject {
        fake?.let { f -> return withContext(Dispatchers.IO) { f(method, path, body) } }
        return try {
            try { callOnce(method, path, body) } catch (e: ApiError) {
                if (e.code != 401 || path.startsWith("/me/push-token") || !Folenzo.renew()) throw e
                callOnce(method, path, body)
            }
        } catch (e: java.net.UnknownHostException) {
            throw ApiError(0, OFFLINE)
        } catch (e: java.io.IOException) {
            if (method != "GET") throw e
            try { callOnce(method, path, body) } catch (_: java.net.UnknownHostException) { throw ApiError(0, OFFLINE) }
        }
    }

    private const val OFFLINE = "You're offline. Check your connection and pull down to refresh."

    private suspend fun callOnce(method: String, path: String, body: JSONObject?): JSONObject = withContext(Dispatchers.IO) {
        // A stuck Google Play services call must not hang the screen (beta).
        val token = withTimeoutOrNull(20_000L) { Folenzo.idToken() }
            ?: throw ApiError(0, "Sign-in timed out. Check your connection and pull down to refresh.")
        val check = Folenzo.appCheckToken()
        val conn = https(base + path)
        try {
            conn.requestMethod = method
            conn.connectTimeout = 10_000
            // Reads: a cold Cloud Run start fits in 25 s, and a GET that runs out is tried once more. Writes (publish,
            // follow, post) keep the long wait, so a slow server never makes a done action look failed.
            conn.readTimeout = if (method == "GET") 25_000 else 75_000
            conn.setRequestProperty("Authorization", "Bearer $token")
            if (check != null) conn.setRequestProperty("X-Firebase-AppCheck", check)
            conn.setRequestProperty("Accept", "application/json")
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val code = conn.responseCode
            val text = (if (code < 400) conn.inputStream else conn.errorStream)?.use { it.readBytes().decodeToString() }.orEmpty()
            if (code >= 400) {
                val json = runCatching { JSONObject(text) }.getOrNull()
                val detail = json?.opt("detail")
                val message = when (detail) {
                    is String -> detail
                    is JSONObject -> detail.optString("message", detail.optString("code"))
                    else -> friendly(code)
                }
                throw ApiError(code, message.replaceFirstChar { it.uppercase() }, detail as? JSONObject)
            }
            if (text.isBlank()) JSONObject() else JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }

    private fun friendly(code: Int) = when (code) {
        401 -> "Sign in again"
        403 -> "You can't do that here"
        404 -> "Not found"
        429 -> "Daily limit reached, try again tomorrow"
        else -> "Something went wrong, try again"
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    // ---------------------------------------------------------------- parsing

    private fun community(o: JSONObject) = Community(
        o.getString("id"), o.getString("handle"), o.getString("name"), o.str("description").orEmpty(),
        o.optBoolean("verified"), o.optInt("followers"), o.optInt("publications"), o.optBoolean("following"),
        o.optBoolean("muted"), o.optString("role", "reader"), o.optString("kind", "other"),
        card(o) ?: CardLook(), o.str("owner"), o.optBoolean("through_person"),
        o.optBoolean("allow_ask", true), o.optBoolean("allow_saving"), o.optBoolean("rights_confirmed"),
    )

    private fun card(o: JSONObject): CardLook? = o.optJSONObject("card")?.let { CardLook(it.optString("colour", "stone"), it.optString("art", "plain")) }

    private fun publication(o: JSONObject) = Publication(
        o.getString("id"), o.getString("community_id"), o.str("community_handle").orEmpty(), o.str("community_name").orEmpty(),
        o.optBoolean("verified"), o.getString("title"), o.getString("kind"), o.str("mime"),
        o.optLong("size"), o.str("sha256").orEmpty(), o.str("status").orEmpty(), o.str("published_at"),
        DOWNLOADS && o.optBoolean("allow_saving"), o.optString("category", "other"), o.str("description").orEmpty(),
        if (o.has("pages") && !o.isNull("pages")) o.optInt("pages") else null,
        o.optJSONArray("contents").map { it.getString("title") to (if (it.isNull("page")) null else it.optInt("page")) },
        o.optBoolean("has_cover"), o.optBoolean("allow_discussions", true), o.str("pinned_until"),
        o.optInt("discussions"), o.optInt("saves"),
        o.optJSONObject("reactions")?.let { r -> r.keys().asSequence().associateWith { r.optInt(it) } } ?: emptyMap(),
        o.optJSONArray("keywords")?.let { a -> (0 until a.length()).mapNotNull { a.optString(it).takeIf(String::isNotBlank) } } ?: emptyList(),
        o.optJSONArray("hashtags")?.let { a -> (0 until a.length()).mapNotNull { a.optString(it).takeIf(String::isNotBlank) } } ?: emptyList(),
        o.optInt("useful"), o.optInt("reposts"),
        o.optJSONArray("files").map { f ->
            PostFile(
                f.optInt("index"), f.optString("name"), f.str("mime"), f.optLong("size"), if (!f.has("pages") || f.isNull("pages")) null else f.optInt("pages"),
                f.optInt("views"), f.optInt("comments"), f.optInt("words").takeIf { it > 0 },
                f.optJSONArray("keywords")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter(String::isNotBlank) } ?: emptyList(),
                f.intOrNull("tables"), f.intOrNull("pictures"), f.optInt("saves"), f.optBoolean("gone"),
            )
        },
        o.optBoolean("allow_ask", true), o.optBoolean("personal"), o.str("my_hashtag"), o.optInt("main_file"),
        card(o), o.str("photo_at"), o.str("place"),
    )

    private fun discussion(o: JSONObject) = Discussion(
        o.getString("id"), o.getString("passage"), o.str("quote").orEmpty(), o.str("label").orEmpty(), o.getString("text"),
        who(o.str("username"), o.optString("name", "Reader")), o.optBoolean("publisher"), o.optBoolean("mine"), o.str("reply_to"), o.str("created_at"),
        o.str("publication_id"), o.optBoolean("deleted"), o.optBoolean("can_delete", o.optBoolean("mine")),
    )

    private inline fun <T> JSONArray?.map(f: (JSONObject) -> T): List<T> =
        if (this == null) emptyList() else (0 until length()).map { f(getJSONObject(it)) }

    // ---------------------------------------------------------------- endpoints

    suspend fun search(q: String) = call("GET", "/search?q=${enc(q)}").optJSONArray("results").map(::community)
    suspend fun community(id: String) = community(call("GET", "/communities/$id"))

    /**
     * Makes a community. [role] and [proof] (an official website or email) are for folenzo's staff only. The access and
     * the promise hold for every post in it, so posts don't ask again.
     */
    suspend fun create(
        name: String, description: String, kind: String, role: String, proof: String, allowAsk: Boolean, allowSaving: Boolean, requestId: String, card: CardLook,
    ): Community {
        val body = JSONObject().put("name", name).put("description", description).put("kind", kind).put("role", role).put("proof", proof)
            .put("allow_ask", allowAsk).put("allow_saving", allowSaving).put("rights_confirmed", true).put("request_id", requestId).put("colour", card.colour).put("art", card.art)
        return community(call("POST", "/communities", body).getJSONObject("community")).copy(role = "owner")
    }

    /** The owner's one promise for a community made before it was asked at the start. */
    suspend fun promise(id: String) = community(call("POST", "/communities/$id/settings", JSONObject().put("rights_confirmed", true)).getJSONObject("community"))

    /** Changes the community's card. */
    suspend fun setCard(id: String, card: CardLook) { call("POST", "/communities/$id/settings", JSONObject().put("colour", card.colour).put("art", card.art)) }

    suspend fun stats(id: String): CommunityStats {
        val o = call("GET", "/communities/$id/stats")
        return CommunityStats(o.optInt("documents"), o.optInt("followers"), o.optInt("useful"), o.optInt("doubts"))
    }

    /** My own numbers, this week against the week before: counts only, never who. */
    suspend fun myWeek(): MyWeek {
        val o = call("GET", "/me/analytics")
        fun n(k: String) = o.optJSONObject(k)?.let { it.optInt("this_week") to it.optInt("last_week") } ?: (0 to 0)
        return MyWeek(n("followers"), n("community_followers"), n("useful"), n("saves"), n("doubts"),
            o.optJSONArray("top_documents").map { Triple(it.getString("id"), it.optString("title"), it.optInt("useful")) }.filter { it.third > 0 }.sortedByDescending { it.third }.take(3))
    }

    /** Returns the push topic; the caller subscribes or unsubscribes the phone. */
    suspend fun follow(id: String, muted: Boolean = false, post: String? = null, hashtag: String? = null): String =
        call("PUT", "/communities/$id/follow${came(post, hashtag)}", JSONObject().put("muted", muted)).getString("topic")

    /** What brought somebody to subscribe: the [post] they were at, and the hashtag they were looking through. */
    private fun came(post: String?, hashtag: String?): String =
        if (post == null) "" else "?post=${enc(post)}" + hashtag?.let { "&hashtag=${enc(it)}" }.orEmpty()

    suspend fun unfollow(id: String): String = call("DELETE", "/communities/$id/follow").getString("topic")

    /** How many communities this account made, and how many it may make in all; null on an older cloud. */
    suspend fun communityCount(): Pair<Int, Int>? = call("GET", "/me/following").let { if (it.has("made")) it.getInt("made") to it.getInt("communities_total") else null }

    suspend fun following(): Pair<List<Community>, List<Community>> {
        val o = call("GET", "/me/following")
        return o.optJSONArray("following").map(::community) to o.optJSONArray("owned").map { community(it).copy(role = "owner") }
    }

    suspend fun feed(before: String? = null, limit: Int? = null): Pair<List<Publication>, String?> {
        val q = listOfNotNull(before?.let { "before=${enc(it)}" }, limit?.let { "limit=$it" }).joinToString("&")
        val o = call("GET", "/feed" + (if (q.isEmpty()) "" else "?$q"))
        return o.optJSONArray("items").map(::publication) to o.str("next_before")
    }

    /** The Home look as the cloud sent it, so Home can use it at once on the next app open. */
    @Volatile var lastLookRaw: String? = null

    /** A Home look saved from [lastLookRaw]. */
    fun lookOf(raw: String): HomeLook = runCatching { lookOf(JSONObject(raw)) }.getOrDefault(HomeLook())

    /** The upload drawer and My Space lines (Console App look). Defaults when an older cloud sends none. */
    private fun motionOf(o: JSONObject?): com.folenzo.app.ui.MotionSettings {
        val d = com.folenzo.app.ui.MotionSettings()
        if (o == null) return d
        fun i(k: String, def: Int, lo: Int, hi: Int) = if (o.has(k)) o.optInt(k, def).coerceIn(lo, hi) else def
        return com.folenzo.app.ui.MotionSettings(
            planeMs = i("plane_ms", d.planeMs, 300, 3000), planeCloseMs = i("plane_close_ms", d.planeCloseMs, 0, 3000),
            hideBtnMs = i("hide_btn_ms", d.hideBtnMs, 500, 10000), spaceLines = o.optBoolean("space_lines", d.spaceLines),
            detailsMs = i("details_ms", d.detailsMs, 0, 1500), deleteHoldMs = i("delete_hold_ms", d.deleteHoldMs, 500, 5000), tagDriftS = i("tag_drift_s", d.tagDriftS, 4, 60),
        )
    }

    /** Home's look, set by admins in admin panel (same for everyone). Defaults when the cloud has none. */
    suspend fun look(): HomeLook {
        val o = call("GET", "/app/look")
        lastLookRaw = o.toString()
        o.optJSONObject("brand")?.let { com.folenzo.app.ui.Brand.take(com.folenzo.app.ui.Brand.Look(it.optString("name"), it.optString("view"), it.optString("path"), it.optString("word_view"), it.optString("word_path"))) }
        return lookOf(o)
    }

    private fun lookOf(o: JSONObject): HomeLook {
        val files = o.optJSONObject("files")
        return lookFrom(o.optJSONObject("home"), o.optJSONObject("plan")).copy(
            motion = motionOf(o.optJSONObject("motion")), back = BackLook.of(o.optJSONObject("backgrounds"), o.optJSONObject("pictures")),
            showOpened = files?.optBoolean("show_opened", true) ?: true, showFileKeywords = files?.optBoolean("show_keywords", true) ?: true,
        )
    }

    /** An older cloud knows only "signed_up", which opened everything. */
    private fun planOf(o: JSONObject?): Plan {
        if (o == null) return Plan()
        val signed = o.optBoolean("signed_up")
        return Plan(o.optBoolean("premium_gate"), o.optBoolean("details", signed), o.optInt("preview_posts"))
    }

    private fun lookFrom(d: JSONObject?, plan: JSONObject? = null): HomeLook {
        if (d == null) return HomeLook(plan = planOf(plan))
        val x = HomeLook()
        fun i(k: String, v: Int, lo: Int, hi: Int) = d.optInt(k, v).coerceIn(lo, hi)
        fun b(k: String, v: Boolean) = d.optBoolean(k, v)
        fun t(k: String, v: String) = d.optString(k, v)
        return HomeLook(
            pageSize = i("page_size", x.pageSize, 5, 50), pages = i("pages", x.pages, 1, 10), preload = i("preload", x.preload, 1, 15),
            pullRefresh = b("pull_refresh", x.pullRefresh), pullDp = i("pull_dp", x.pullDp, 30, 150),
            hideHead = b("hide_head", x.hideHead), hideAfterDp = i("hide_after_dp", x.hideAfterDp, 0, 300), showAgainDp = i("show_again_dp", x.showAgainDp, 0, 60),
            keywordChips = b("keyword_chips", x.keywordChips), edgeDots = b("edge_dots", x.edgeDots), litBy = if (t("lit_by", x.litBy) == "top") "top" else "visible",
            ledColours = b("led_colours", x.ledColours), chipSp = i("chip_sp", x.chipSp, 7, 14), chipOpacity = i("chip_opacity", x.chipOpacity, 10, 100), chipLitScale = i("chip_lit_scale", x.chipLitScale, 100, 130),
            sideDp = i("side_dp", x.sideDp, 0, 48), gapDp = i("gap_dp", x.gapDp, 0, 40), cardPadDp = i("card_pad_dp", x.cardPadDp, 6, 32),
            cornerDp = i("corner_dp", x.cornerDp, 0, 40),
            descLines = i("desc_lines", x.descLines, 0, 12), cardMinDp = i("card_min_dp", x.cardMinDp, 0, 600), focusBorder = b("focus_border", x.focusBorder),
            showSource = b("show_source", x.showSource), showDate = b("show_date", x.showDate), showVerified = b("show_verified", x.showVerified),
            hashtagFilter = b("hashtag_filter", x.hashtagFilter),
            showPinned = b("show_pinned", x.showPinned), showTypeTag = b("show_type_tag", x.showTypeTag), showFileSize = b("show_file_size", x.showFileSize),
            showReason = b("show_reason", x.showReason),
            markKeywords = b("mark_keywords", x.markKeywords), showBookmark = b("show_bookmark", x.showBookmark),
            showCounts = b("show_counts", x.showCounts),
            showCharCount = b("show_char_count", x.showCharCount), showEnd = b("show_end", x.showEnd),
            postBox = if (t("post_box", x.postBox) == "boxes") "boxes" else "lines", fileDots = b("file_dots", x.fileDots),
            showUseful = b("show_useful", x.showUseful), showRepost = b("show_repost", x.showRepost), fxOn = b("fx_on", x.fxOn),
            fxParticles = i("fx_particles", x.fxParticles, 0, 30), fxSpeed = i("fx_speed", x.fxSpeed, 50, 200),
            fxTint = if (t("fx_tint", x.fxTint) == "colour") "colour" else "ink",
            fxHex = t("fx_hex", x.fxHex).takeIf { Regex("^#[0-9A-Fa-f]{6}$").matches(it) } ?: x.fxHex,
            iconsOn = b("icons_on", x.iconsOn), iconsEveryMs = i("icons_every_ms", x.iconsEveryMs, 600, 10_000),
            iconsColors = t("icons_colors", x.iconsColors).takeIf { it == "soft" || it == "mono" } ?: "color",
            iconSet = t("icon_set", x.iconSet), nameHoldS = i("name_hold_s", x.nameHoldS, 3, 60),
            plan = planOf(plan),
        )
    }

    suspend fun publications(communityId: String): Pair<List<Publication>, List<Publication>> {
        val o = call("GET", "/communities/$communityId/publications")
        return o.optJSONArray("items").map(::publication) to o.optJSONArray("drafts").map(::publication)
    }

    suspend fun publication(id: String) = publication(call("GET", "/publications/$id").getJSONObject("publication"))

    /** A post of 1 to [MAX_FILES] files (Master, 20 Dec): the first file is the post's main file, the rest go with it. */
    suspend fun publishFiles(
        communityId: String, title: String, files: List<PickedFile>, options: PublishOptions = PublishOptions(),
        progress: (PublishProgress) -> Unit = {},
    ): Publication {
        val draft = startPost(communityId, title, files, options, rights = true, progress = progress)
        try {
            progress(PublishProgress(PublishStage.PREPARING, files.size, files.size, 1f))
            return publication(call("POST", "/publications/${draft.id}/publish").getJSONObject("publication")).also { Removals.posted(it.id) }
        } catch (e: Exception) {
            drop(draft.id)
            throw e
        }
    }

    /**
     * Sends a post's files, once the person tapped Post, and leaves it waiting for [finishPost]; nobody else sees it yet. [communityId] null: on the
     * person's own page. [rights]: they say the files are theirs to share, which their first post needs.
     */
    suspend fun startPost(
        communityId: String?, title: String, files: List<PickedFile>, options: PublishOptions, rights: Boolean, progress: (PublishProgress) -> Unit = {},
    ): Publication {
        require(files.isNotEmpty() && files.size <= MAX_FILES) { "1 to $MAX_FILES files" }
        val first = files.first()
        val extras = files.drop(1)
        val body = options.json(JSONObject().put("title", title).put("file_name", first.name.take(200)).put("kind", "file").put("mime", first.mime).put("size", first.bytes.size)
            .put("sha256", sha256(first.bytes)).put("rights_confirmed", rights).put("request_id", UUID.randomUUID().toString()))
        if (extras.isNotEmpty()) body.put("files", JSONArray(extras.map { f ->
            JSONObject().put("name", f.name.take(140).ifBlank { "File" }).put("mime", f.mime).put("size", f.bytes.size).put("sha256", sha256(f.bytes))
        }))
        val all = files.sumOf { it.bytes.size.toLong() }.coerceAtLeast(1)
        progress(PublishProgress(PublishStage.UPLOADING, 1, files.size))
        val draft = call("POST", if (communityId == null) "/me/publications" else "/communities/$communityId/publications", body)
        val pub = publication(draft.getJSONObject("publication")).also { Removals.going(it.id) }
        val uploads = draft.optJSONArray("uploads")
        try {
            files.forEachIndexed { i, f ->
                val before = files.take(i).sumOf { it.bytes.size.toLong() }
                val sent = { n: Int -> progress(PublishProgress(PublishStage.UPLOADING, i + 1, files.size, ((before + n).toFloat() / all).coerceAtMost(1f))) }
                sent(0)
                val link = if (i == 0) draft.optJSONObject("upload")
                    else uploads?.let { a -> (0 until a.length()).map { a.getJSONObject(it) }.firstOrNull { it.optInt("file") == i } }
                try {
                    // No signed link (the server couldn't sign one): send the file through the API instead.
                    if (link == null) throw UploadRefused(0, "no_signed_url", "server sent no upload link")
                    put(link.getString("url"), link.getJSONObject("headers"), f.bytes, sent)
                } catch (e: UploadRefused) {
                    // Storage refused the signed link: say why in the server log, then send the file through the API.
                    runCatching { call("POST", "/publications/${pub.id}/upload-error", JSONObject().put("status", e.status).put("code", e.code).put("message", e.detail.take(300))) }
                    if (f.bytes.size > API_UPLOAD_LIMIT) throw ApiError(e.status, "Upload failed (${e.code.ifEmpty { "storage ${e.status}" }}). Try a smaller file.")
                    putThroughApi("/publications/${pub.id}/content" + (if (i > 0) "?file=$i" else ""), f.mime, f.bytes, sent)
                }
            }
            // Its small picture. A post without one still goes out.
            options.cover?.let { (img, type) -> putCover(pub.id, img, type) }
            return pub
        } catch (e: Exception) {
            drop(pub.id)
            throw e
        }
    }

    suspend fun putCover(id: String, image: ByteArray, type: String) {
        try { putThroughApi("/publications/$id/cover", type, image) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) {}
    }

    /** What a page in the post names from the internet ([Supplies]), beside the file itself. */
    suspend fun putSupplies(id: String, file: Int, zip: ByteArray) {
        // A cloud from before 23 December doesn't know them: the post then goes up as it always did.
        try { putThroughApi("/publications/$id/supplies?file=$file", "application/zip", zip) } catch (e: ApiError) { if (e.code != 404 && e.code != 405) throw e }
    }
    /** Null when the page brought nothing along. */
    suspend fun supplies(id: String, file: Int): ByteArray? = try { get(call("GET", "/publications/$id/supplies?file=$file").getString("url")) } catch (e: ApiError) { if (e.code == 404) null else throw e }

    /** Makes a sent post public with its words and hashtags. "waiting" in its status: someone at folenzo looks at a file first. */
    suspend fun finishPost(id: String, description: String, hashtags: List<String>, myHashtag: String?): Publication =
        publication(call("POST", "/publications/$id/publish", JSONObject().put("description", description).put("hashtags", JSONArray(hashtags))
            .apply { myHashtag?.let { put("my_hashtag", it) } }).getJSONObject("publication")).also { Removals.posted(it.id) }

    /** Posts an article. [communityId] null: under the person's own name. Its picture goes up between the draft and the post. */
    suspend fun postArticle(communityId: String?, title: String, text: String, lead: String, hashtags: List<String>, picture: ByteArray?): Publication {
        val body = PublishOptions(description = lead, allowSaving = null, hashtags = hashtags).json(JSONObject().put("title", title).put("kind", "text").put("text", text)
            .put("rights_confirmed", true).put("request_id", UUID.randomUUID().toString()))
        val draft = publication(call("POST", if (communityId == null) "/me/publications" else "/communities/$communityId/publications", body).getJSONObject("publication")).also { Removals.going(it.id) }
        try {
            picture?.let { putCover(draft.id, it, "image/jpeg") }
            return finishPost(draft.id, lead, hashtags, null)
        } catch (e: Exception) { drop(draft.id); throw e }
    }

    /** My own posts, newest first, with the ones that aren't live yet. */
    suspend fun myPosts(): List<Publication> = call("GET", "/me/publications").optJSONArray("items").map(::publication)

    /** Never leaves a half-made draft behind, also when the person left the page. */
    suspend fun drop(id: String) = Removals.drop(id)

    /** The hashtags I made (up to five), in the order I made them, each with how many posts it has. */
    suspend fun myHashtags(): List<Pair<String, Int>> = hashtagRows(call("GET", "/me/hashtags"))
    suspend fun makeHashtag(tag: String): List<Pair<String, Int>> = hashtagRows(call("POST", "/me/hashtags", JSONObject().put("tag", tag)))
    /** The hashtags I follow, kept with my account so they come back on a new phone. Nobody else sees them. */
    suspend fun keepHomeTags(tags: List<String>) { call("PUT", "/me/home-hashtags", JSONObject().put("hashtags", JSONArray(tags))) }
    private fun hashtagRows(o: JSONObject): List<Pair<String, Int>> = o.optJSONArray("items").let { a -> (0 until (a?.length() ?: 0)).map { a!!.getJSONObject(it).let { r -> r.getString("tag") to r.optInt("posts") } } }

    suspend fun publishText(
        communityId: String, title: String, text: String, options: PublishOptions = PublishOptions(),
        stage: (PublishStage) -> Unit = {},
    ): Publication {
        val body = options.json(JSONObject().put("title", title).put("kind", "text").put("text", text)
            .put("rights_confirmed", true).put("request_id", UUID.randomUUID().toString()))
        stage(PublishStage.UPLOADING)
        val pub = publication(call("POST", "/communities/$communityId/publications", body).getJSONObject("publication")).also { Removals.going(it.id) }
        try {
            options.cover?.let { (img, type) -> putThroughApi("/publications/${pub.id}/cover", type, img) }
            stage(PublishStage.PREPARING)
            return publication(call("POST", "/publications/${pub.id}/publish").getJSONObject("publication")).also { Removals.posted(it.id) }
        } catch (e: Exception) {
            drop(pub.id)
            throw e
        }
    }

    private fun PublishOptions.json(o: JSONObject): JSONObject = o.put("category", category).put("description", description)
        .apply { allowSaving?.let { put("allow_saving", it) } }.put("allow_discussions", allowDiscussions).put("notify", notify)
        .apply { pages?.let { put("pages", it) }; pinUntil?.let { put("pin_until", it) } }
        .put("contents", JSONArray(contents.take(200).map { (t, pg) -> JSONObject().put("title", t.take(120)).apply { pg?.let { put("page", it) } } }))
        .put("hashtags", JSONArray(hashtags))

    // ---------------------------------------------------------------- 0.9.1: profile, discover, passages, activity

    private fun person(o: JSONObject) = Person(
        o.optString("username"), o.optString("name", "Reader"), o.optString("bio"), o.optInt("followers"), o.optInt("following"),
        o.optBoolean("you_follow"), o.optBoolean("follows_you"), o.optBoolean("friend"), o.optBoolean("me"),
        o.str("place").orEmpty(), o.str("since"),
    )

    suspend fun personPage(username: String): PersonView {
        val o = call("GET", "/people/${enc(username)}")
        return PersonView(person(o), o.optJSONArray("communities").map(::community), o.optJSONArray("posts").map(::publication), o.optJSONObject("totals")?.let(::totals),
            o.optJSONObject("work")?.let { w -> Work(w.optInt("posts"), w.optInt("useful"), hashtagRows(JSONObject().put("items", w.optJSONArray("hashtags")))) })
    }

    /** What a person posted, newest first, and where the next page starts. [about]: only the latest under this hashtag. */
    suspend fun postsOfPerson(username: String, about: String? = null, before: String? = null): Pair<List<Publication>, String?> {
        val q = listOfNotNull(about?.let { "about=${enc(it)}" }, before?.let { "before=${enc(it)}" }).joinToString("&")
        val o = call("GET", "/people/${enc(username)}/publications" + if (q.isEmpty()) "" else "?$q")
        return o.optJSONArray("items").map(::publication) to o.str("next_before")
    }

    /** Everyone and everything I subscribe to, and the communities I run. */
    suspend fun mySubs(): Subs {
        val o = call("GET", "/me/subs")
        return Subs(o.optJSONArray("items").map { r ->
            val mine = r.optBoolean("mine")
            val c = r.optJSONObject("community")?.let(::community)?.let { if (mine) it.copy(role = "owner") else it }
            val p = r.optJSONObject("person")
            Sub(p?.str("username"), c?.name ?: p?.optString("name").orEmpty(), c, mine, r.optJSONObject("last")?.let(::publication))
        }, o.optInt("made"), o.optInt("communities_total"))
    }

    suspend fun myCircle(): MyCircle {
        val o = call("GET", "/me/circle?tz=${java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60_000}")
        return MyCircle(
            o.optJSONArray("news").map { n ->
                val p = n.optJSONObject("person"); val c = n.optJSONObject("community")
                News(n.optString("when"), n.str("at"), n.optInt("count", 1), p?.str("username"), p?.str("name"), c?.str("id"), c?.str("name"))
            },
            o.optJSONArray("people").map { x -> Alike(x.getString("username"), x.optString("name"), x.optJSONArray("hashtags").let { a -> (0 until (a?.length() ?: 0)).map(a!!::getString) }, publication(x.getJSONObject("post"))) },
        )
    }

    suspend fun communityName(name: String): NameCheck = call("GET", "/community-names?name=${enc(name)}").let { NameCheck(it.optString("state"), it.str("try")) }

    suspend fun followPerson(username: String, post: String? = null, hashtag: String? = null) = person(call("PUT", "/people/${enc(username)}/follow${came(post, hashtag)}"))
    suspend fun unfollowPerson(username: String) = person(call("DELETE", "/people/${enc(username)}/follow"))
    suspend fun searchPeople(q: String) = call("GET", "/people?q=${enc(q)}").optJSONArray("people").map(::person)

    suspend fun myProfile(): Profile {
        val o = call("GET", "/me/profile")
        return Profile(o.str("name"), o.str("username"), o.str("bio").orEmpty(), o.str("keep_files"), o.optBoolean("setup_done"),
            o.optInt("followers"), o.optInt("following"), o.optJSONArray("communities").map { community(it).copy(role = "owner") },
            o.optInt("followers_people"), o.optInt("following_people"), o.str("place").orEmpty(),
            if (o.has("useful")) o.optInt("useful") else null, if (o.has("posts_left")) o.optInt("posts_left") else null, o.str("since"),
            o.optJSONArray("home_hashtags")?.let { a -> (0 until a.length()).map(a::getString) })
    }

    /** Someone's photo ([username] null: mine); null when there is none, or it can't be reached now. */
    suspend fun photo(username: String?): Photo? =
        try { call("GET", if (username == null) "/me/photo" else "/people/${enc(username)}/photo").let { Photo(it.getString("url"), it.str("photo_at").orEmpty()) } }
        catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
    suspend fun picture(url: String): ByteArray = get(url)
    /** A background an admin uploaded, the same for everybody. */
    suspend fun background(id: String, night: Boolean): ByteArray = get(call("GET", "/app/backgrounds/$id/${if (night) "dark" else "light"}").getString("url"))
    suspend fun putPhoto(jpeg: ByteArray) = putThroughApi("/me/photo", "image/jpeg", jpeg)
    /** Back to no photo. */
    suspend fun dropPhoto() { call("DELETE", "/me/photo") }

    suspend fun editBio(bio: String, keepFiles: String? = null, place: String? = null) {
        call("POST", "/me/profile", JSONObject().put("bio", bio).apply {
            place?.let { put("place", it) }
            keepFiles?.let { put("keep_files", it) }
        })
    }

    /** True when free (or already yours); a reason when the name breaks the rules. */
    suspend fun usernameAvailable(u: String): Pair<Boolean, String?> {
        val o = call("GET", "/usernames/${enc(u.removePrefix("@"))}")
        return o.optBoolean("available") to o.str("problem")
    }

    /**
     * Every published post that mentions one of [keywords] (title, description or the document's own words),
     * newest first, with the keywords each one matched; with no keywords, every post. What a person follows is kept apart ([keepHomeTags]).
     */
    suspend fun posts(keywords: Collection<String>, before: String? = null, limit: Int? = null): PostsPage {
        val q = listOfNotNull(if (keywords.isEmpty()) null else "keywords=${enc(keywords.take(30).joinToString(","))}", before?.let { "before=${enc(it)}" }, limit?.let { "limit=${it.coerceIn(1, 60)}" })
        val o = call("GET", "/posts?" + q.joinToString("&"))
        if (before == null) lastPostsRaw = o.toString()
        return postsFrom(o)
    }

    private fun postsFrom(o: JSONObject) = PostsPage(o.optJSONArray("items").map { p ->
        val m = p.optJSONArray("matched")
        publication(p) to (0 until (m?.length() ?: 0)).map { m!!.getString(it) }
    }, o.str("next_before"), o.optBoolean("locked"))

    /** The first page of hashtag matches as the cloud sent it, so Home shows it at once on the next app open. */
    @Volatile var lastPostsRaw: String? = null

    /** A page saved from [lastPostsRaw]; empty when it doesn't parse. */
    fun postsOf(raw: String): PostsPage = runCatching { postsFrom(JSONObject(raw)) }.getOrDefault(PostsPage(emptyList(), null))

    /** Fills [com.folenzo.app.ui.Keywords]: the hashtags with live posts by group, the ones an admin hid, and the ones an admin added to the list. */
    suspend fun hashtags() {
        val o = call("GET", "/hashtags?active=true")
        val k = com.folenzo.app.ui.Keywords
        k.hidden = o.optJSONArray("hidden")?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty().toSet()
        k.added = o.optJSONArray("added").map { it.getString("tag") to it.optString("group") }.toMap()
        k.cloud = o.optJSONArray("groups").map { g -> g.optString("kind") to g.optJSONArray("tags").map { it.getString("tag") } }
    }

    /** Hashtags that hold [q] and that a live post carries, people's own ones too. */
    /** The small numbers on the hashtag page, for the hashtags that have posts. */
    suspend fun hashtagNumbers(): Map<String, TagNumbers> {
        val tags = call("GET", "/hashtags/numbers").optJSONObject("tags") ?: return emptyMap()
        return tags.keys().asSequence().associateWith { t ->
            val o = tags.getJSONObject(t)
            val week = o.optJSONArray("week")?.let { a -> (0 until a.length()).map(a::optInt) }.orEmpty()
            TagNumbers(o.optInt("posts"), if (week.size == 7) week else List(7) { 0 }, o.optInt("people"), o.optInt("reach"), if (o.has("before")) o.optInt("before") else null)
        }
    }

    suspend fun findHashtags(q: String): List<String> =
        call("GET", "/hashtags/find?q=${enc(q)}").optJSONArray("tags")?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty()

    suspend fun discover(kind: String = "all"): Discover {
        val o = call("GET", "/discover?kind=${enc(kind)}")
        return Discover(o.optJSONArray("popular").map(::publication), o.optJSONArray("verified_new").map(::publication),
            o.optJSONArray("communities").map(::community), o.optJSONArray("people").map(::person))
    }

    /** The cover image bytes, or null when the publication has none. */
    suspend fun cover(id: String): ByteArray? = runCatching { get(call("GET", "/publications/$id/cover").getString("url")) }.getOrNull()

    /** Bookmarks one file of a post, or takes the bookmark off. */
    suspend fun save(id: String, on: Boolean, file: Int) { call(if (on) "PUT" else "DELETE", "/publications/$id/save?file=$file"); PostViews.send() }

    /** I opened this file: each person counts once, and only the number is ever shown. [used]: from My Space, which counts once a week. */
    suspend fun view(id: String, file: Int, used: Boolean = false) { call("PUT", "/publications/$id/view?file=$file" + if (used) "&used=true" else "") }

    /** The alarm: a posted file (or my own, [id] null) tried to leave the sealed box. folenzo already closed it. */
    suspend fun blocked(id: String?, file: Int, kind: String) {
        call("POST", "/blocked", JSONObject().put("publication_id", id ?: JSONObject.NULL).put("file", file).put("kind", kind).put("app_version", BuildConfig.VERSION_NAME.take(20)))
    }

    /** The bulb (Useful) or Repost, on or off; returns the upload's new count. */
    suspend fun mark(id: String, kind: String, on: Boolean): Int {
        require(kind == "useful" || kind == "repost")
        return call(if (on) "PUT" else "DELETE", "/publications/$id/$kind").optInt("count").also { PostViews.send() }
    }

    /** The posts that were on this phone's screen (PostViews). */
    internal suspend fun seen(ids: List<String>) { call("POST", "/me/seen", JSONObject().put("ids", JSONArray(ids))) }

    /** My subscribers, what brought them, and how my posts do for each hashtag. Nobody else can ask for them. */
    suspend fun myNumbers(): MyNumbers = call("GET", "/me/numbers").let { o ->
        MyNumbers(o.optInt("subscribers"), o.optInt("week"), o.optInt("other"), o.optInt("other_week"), o.str("updated_at"), o.optJSONArray("hashtags").map { h ->
            HashtagScore(h.getString("tag"), h.optInt("posts"), h.optInt("seen"), h.optInt("opened"), h.optInt("subscribers"), h.optInt("week"),
                h.optInt("useful"), h.optInt("comments"), h.optInt("bookmarks"),
                h.optJSONObject("weeks")?.let { w -> w.keys().asSequence().associateWith { k -> w.getJSONArray(k).let { it.optInt(0) to if (it.isNull(1)) null else it.getInt(1) } } }.orEmpty())
        })
    }

    /** My posts under [hashtag] (null: all of them), newest first, each with its numbers. */
    suspend fun myPostNumbers(hashtag: String? = null): PostNumbersPage {
        val o = call("GET", "/me/numbers/posts" + hashtag?.let { "?hashtag=${enc(it)}" }.orEmpty())
        return PostNumbersPage(o.optInt("seen"), o.optInt("opened"), o.optInt("subscribers"), o.str("updated_at"), o.optJSONArray("items").map { i ->
            val n = i.getJSONObject("numbers")
            publication(i) to PostNumbers(n.optInt("seen"), n.optInt("opened"), n.optInt("useful"), n.optInt("subscribers"), n.optInt("comments"), n.optInt("bookmarks"),
                n.optJSONArray("days")?.let { d -> List(d.length()) { d.optInt(it) } }.orEmpty(), n.optInt("used"))
        })
    }

    /** What the person registers with: a first and a last name. */
    internal suspend fun details(): com.folenzo.app.ui.FeedDetails = detailsOf(call("GET", "/me/details"))

    /** Whether this account said it is 18 or over and agreed to the terms, and whether it was closed for its age. */
    internal suspend fun agreed(): Pair<Boolean, Boolean> = agreedOf(call("GET", "/me/agree"))
    internal suspend fun agree(adult: Boolean, terms: Boolean): Pair<Boolean, Boolean> =
        agreedOf(call("PUT", "/me/agree", JSONObject().put("adult", adult).put("terms", terms)))
    private fun agreedOf(o: JSONObject) = o.optBoolean("agreed") to o.optBoolean("under_age")

    /** The people I blocked, and people to block: each one's username and name. */
    internal suspend fun blocked(): List<Pair<String, String>> = people(call("GET", "/me/blocks"))
    internal suspend fun findToBlock(q: String): List<Pair<String, String>> = people(call("GET", "/me/blocks/find?q=${enc(q)}"))
    internal suspend fun block(username: String, on: Boolean): List<Pair<String, String>> = people(call(if (on) "PUT" else "DELETE", "/people/${enc(username)}/block"))
    private fun people(o: JSONObject) = o.optJSONArray("items").map { it.getString("username") to it.str("name").orEmpty().ifBlank { "@" + it.getString("username") } }

    /** Saves what the person registers with. The boxes the server refuses come back as a [DetailsProblem]. */
    internal suspend fun saveDetails(v: Map<String, String>): com.folenzo.app.ui.FeedDetails = try {
        detailsOf(call("PUT", "/me/details", JSONObject(v)))
    } catch (e: ApiError) {
        val f = e.detail?.optJSONObject("fields") ?: throw e
        throw com.folenzo.app.ui.DetailsProblem(f.keys().asSequence().associateWith { f.getString(it) })
    }

    private fun detailsOf(o: JSONObject): com.folenzo.app.ui.FeedDetails {
        fun list(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
        return com.folenzo.app.ui.FeedDetails(
            listOf("first_name", "last_name", "country", "email").associateWith { o.str(it).orEmpty() },
            list("missing"), o.optBoolean("complete"),
        )
    }

    /** What I marked, for the icons. */
    suspend fun marks(): Marks {
        val o = call("GET", "/me/marks")
        fun set(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: emptySet()
        return Marks(set("useful"), set("repost"))
    }

    /** The posts I bookmarked files of, newest first, and which files. */
    /** What I bookmarked, and the bookmarked files whose maker removed them in the last day (none from an older cloud). */
    suspend fun saves(): Pair<List<SavedPost>, List<LeavingFile>> {
        val got = call("GET", "/me/saves")
        fun millis(s: String?) = s?.let { runCatching { java.time.OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull() } ?: 0L
        return got.optJSONArray("items").map { o ->
            val files = o.optJSONArray("saved_files")?.let { a -> (0 until a.length()).map { a.getInt(it) }.toSet() }
            SavedPost(publication(o), files, millis(o.str("saved_at") ?: o.str("published_at")))
        } to got.optJSONArray("leaving").map { o ->
            LeavingFile(o.getString("id"), o.getInt("file"), o.getString("name"), o.optString("kind", "file"), o.str("mime"), who(o.str("community_handle").takeIf { o.optBoolean("personal") }, o.optString("community_name")), millis(o.str("saved_at")), millis(o.str("until")), o.str("new_id"))
        }
    }

    /** [chain]: with a place for each deleted comment that was answered. */
    suspend fun discussions(id: String, passage: String? = null, chain: Boolean = false): List<Discussion> =
        call("GET", "/publications/$id/discussions" + (passage?.let { "?passage=${enc(it)}" + if (chain) "&chain=true" else "" } ?: "")).optJSONArray("items").map(::discussion)

    suspend fun discuss(id: String, passage: String, quote: String, label: String, text: String, replyTo: String? = null): Discussion {
        val body = JSONObject().put("passage", passage).put("quote", quote.take(300)).put("label", label.take(60)).put("text", text)
        replyTo?.let { body.put("reply_to", it) }
        return discussion(call("POST", "/publications/$id/discussions", body).getJSONObject("discussion"))
    }

    suspend fun deleteDiscussion(id: String) { call("DELETE", "/discussions/$id") }

    /** How many comments each paragraph has. */
    suspend fun passages(id: String): Map<String, Int> {
        val o = call("GET", "/publications/$id/passages").optJSONObject("passages") ?: return emptyMap()
        return o.keys().asSequence().associateWith { o.getJSONObject(it).optInt("discussions") }
    }

    /** Deletes this account's data on the server (DPDP: erasure on request). */
    suspend fun deleteMe() { call("DELETE", "/me") }

    /** Settings > Check for updates: the newest tester build (404 when CI hasn't uploaded one). */
    suspend fun latestApp(): JSONObject = call("GET", "/app/latest")

    /** Streams a signed link to [file] (no size cap, unlike [get]) and returns the file's SHA-256 in hex. */
    suspend fun downloadTo(url: String, file: java.io.File, progress: (Long) -> Unit): String = withContext(Dispatchers.IO) {
        val conn = https(url)
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 120_000
            if (conn.responseCode >= 300) throw ApiError(conn.responseCode, "Download failed, try again")
            val digest = MessageDigest.getInstance("SHA-256")
            file.parentFile?.mkdirs()
            conn.inputStream.use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = input.read(buf); if (n < 0) break
                        out.write(buf, 0, n); digest.update(buf, 0, n)
                        total += n; progress(total)
                    }
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        } finally {
            conn.disconnect()
        }
    }

    /** The name and @username from the setup page; 409 when the username is taken. */
    suspend fun setProfile(name: String, username: String): JSONObject =
        call("PUT", "/me/profile", JSONObject().put("name", name).put("username", username))

    suspend fun withdraw(publicationId: String) { call("DELETE", "/publications/$publicationId") }

    /** Deletes one file of my post. The post, its comments and its other files stay. */
    suspend fun deleteFile(publicationId: String, file: Int): Publication =
        Seen.keep(publication(call("DELETE", "/publications/$publicationId/files/$file").getJSONObject("publication")))

    /** Counts an install from the QR code (see [InstallCode]). */
    suspend fun cameBy(code: String) { call("PUT", "/me/came-by", JSONObject().put("code", code)) }

    /** File [index] of a post (0 = main file): its name, type and checked bytes, for the post sheet's Download. */
    suspend fun downloadFile(p: Publication, index: Int): PickedFile {
        if (index == 0) return PickedFile(p.title, p.mime ?: "application/octet-stream", download(p))
        val o = call("GET", "/publications/${p.id}/download?file=$index")
        val bytes = get(o.getString("url"))
        if (sha256(bytes) != o.getString("sha256")) throw ApiError(0, "The download was damaged, try again")
        return PickedFile(o.optString("title", "File $index"), o.optString("mime", "application/octet-stream"), bytes)
    }

    /** The publication's bytes (file) or text, checked against the SHA-256 the server recorded. */
    suspend fun download(p: Publication): ByteArray {
        val o = call("GET", "/publications/${p.id}/download")
        val bytes = if (o.getString("kind") == "text") o.getString("text").toByteArray() else get(o.getString("url"))
        // The file must match both the version listed and the version the server hands out.
        if (p.sha256 != o.getString("sha256") || sha256(bytes) != o.getString("sha256")) throw ApiError(0, "The download was damaged, try again")
        return bytes
    }

    /** Lines about private questions, which the app no longer has: they stay on the server and are not shown or counted. */
    private val OLD_LINES = setOf("new_question", "question_answer", "new_note", "note_reply")

    suspend fun inbox(): Inbox {
        val o = call("GET", "/me/inbox?every=true")
        val items = o.optJSONArray("items").map {
            Notice(it.getString("id"), it.str("title").orEmpty(), it.getString("community_id"), it.getString("kind"), it.optBoolean("read"),
                it.str("publication_id"), it.str("passage"), it.optInt("count", 1), it.str("created_at"),
                it.optJSONObject("who")?.let { w -> w.getString("username") to w.optString("name") })
        }.filter { it.kind !in OLD_LINES }
        return Inbox(items, o.optBoolean("show", true)) // an older cloud doesn't say: shown, as before
    }

    private fun totals(o: JSONObject?) = if (o == null) Totals() else
        Totals(o.optInt("files"), o.optInt("pages"), o.optLong("words"), o.optInt("pictures"), o.optInt("tables"), o.optInt("topics"),
            o.optJSONObject("types")?.let { t -> t.keys().asSequence().associateWith { t.optInt(it) } } ?: emptyMap())

    suspend fun myTotals(): MyTotals = call("GET", "/me/totals").let { o ->
        MyTotals(totals(o.optJSONObject("space")), totals(o.optJSONObject("community")), o.optInt("saved"), o.optInt("comments"), o.optInt("questions"),
            o.optInt("communities_run"), o.optInt("communities_following"), o.optInt("people_following"), o.optInt("followers"))
    }

    /** My Space as counts and nothing else; the server refuses anything more. */
    suspend fun sendSpace(device: String, t: Totals) {
        call("PUT", "/me/space", JSONObject().put("device", device).put("files", t.files).put("pages", t.pages).put("words", t.words)
            .put("pictures", t.pictures).put("tables", t.tables).put("topics", t.topics).put("types", JSONObject(t.types)))
    }

    /** The Privacy policy or the Terms. Public: no sign-in is sent. */
    suspend fun legal(name: String): String =
        (fake?.invoke("GET", "/legal/$name", null) ?: JSONObject(get(BuildConfig.FOLENZO_API_URL.trimEnd('/') + "/v1/legal/" + enc(name)).decodeToString())).getString("text")

    suspend fun readNotice(id: String) { call("POST", "/me/inbox/${enc(id)}/read") }

    suspend fun report(target: String, id: String, reason: String): Reported =
        call("POST", "/reports", JSONObject().put("target", target).put("id", id).put("reason", reason)).let { Reported(it.optBoolean("away"), it.str("username")) }

    suspend fun registerPushToken(token: String) { call("POST", "/me/push-token", JSONObject().put("token", token)) }
    suspend fun unregisterPushToken(token: String) { call("DELETE", "/me/push-token", JSONObject().put("token", token)) }
    /** Opt-in usage events (design/analytics.json); the caller only sends after the person turned sharing on. */
    suspend fun usage(body: JSONObject) { call("POST", "/me/usage", body) }

    // ---------------------------------------------------------------- signed links

    /** HTTPS only, and no redirects: a link is used exactly as the server gave it (beta). */
    private fun https(url: String): HttpURLConnection {
        val u = URL(url)
        require(u.protocol == "https") { "Only secure links are used" }
        return (u.openConnection() as HttpURLConnection).also { it.instanceFollowRedirects = false }
    }

    /** Storage refused a signed upload; [code] is its XML error code. */
    class UploadRefused(val status: Int, val code: String, val detail: String) : Exception("upload refused: $status $code")

    /** The file through the API itself (fallback; Cloud Run takes requests up to 32 MB). */
    private suspend fun putThroughApi(path: String, mime: String, bytes: ByteArray, sent: (Int) -> Unit = {}) = withContext(Dispatchers.IO) {
        val token = withTimeoutOrNull(45_000L) { Folenzo.idToken() } ?: throw ApiError(0, "Sign-in timed out, try again")
        val check = Folenzo.appCheckToken()
        val conn = https(base + path)
        try {
            conn.requestMethod = "PUT"
            conn.doOutput = true
            conn.connectTimeout = 15_000
            conn.readTimeout = 120_000
            conn.setRequestProperty("Authorization", "Bearer $token")
            if (check != null) conn.setRequestProperty("X-Firebase-AppCheck", check)
            conn.setRequestProperty("Content-Type", mime)
            conn.setFixedLengthStreamingMode(bytes.size)
            conn.outputStream.use { it.send(bytes, sent) }
            if (conn.responseCode >= 300) throw ApiError(conn.responseCode, "Upload failed, try again")
        } finally {
            conn.disconnect()
        }
    }

    /** Writes in parts, so [sent] can say how far it is. */
    private fun java.io.OutputStream.send(bytes: ByteArray, sent: (Int) -> Unit) {
        var at = 0
        while (at < bytes.size) {
            val n = minOf(64 * 1024, bytes.size - at)
            write(bytes, at, n); at += n; sent(at)
        }
    }

    private suspend fun put(url: String, headers: JSONObject, bytes: ByteArray, sent: (Int) -> Unit = {}) = withContext(Dispatchers.IO) {
        fakePut?.let { it(bytes, sent); return@withContext }
        val conn = https(url)
        try {
            conn.requestMethod = "PUT"
            conn.doOutput = true
            conn.connectTimeout = 15_000
            conn.readTimeout = 120_000
            headers.keys().forEach { conn.setRequestProperty(it, headers.getString(it)) }
            conn.setFixedLengthStreamingMode(bytes.size)
            conn.outputStream.use { it.send(bytes, sent) }
            val code = conn.responseCode
            if (code >= 300) {
                // Storage answers in XML: <Error><Code>SignatureDoesNotMatch</Code><Message>…</Message></Error>.
                val body = runCatching { conn.errorStream?.use { it.readBytes().decodeToString() } }.getOrNull().orEmpty()
                val gcsCode = Regex("<Code>([^<]+)</Code>").find(body)?.groupValues?.get(1).orEmpty()
                val msg = Regex("<Message>([^<]+)</Message>").find(body)?.groupValues?.get(1).orEmpty()
                android.util.Log.w("folenzo.upload", "signed upload refused: $code $gcsCode $msg")
                throw UploadRefused(code, gcsCode, msg)
            }
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun get(url: String): ByteArray = withContext(Dispatchers.IO) {
        fakeBytes?.let { return@withContext it(url) }
        val conn = https(url)
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 120_000
            if (conn.responseCode >= 300) throw ApiError(conn.responseCode, "Download failed, try again")
            val out = ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val buf = ByteArray(64 * 1024)
                var total = 0
                while (true) {
                    val n = input.read(buf); if (n < 0) break
                    total += n
                    if (total > 26 * 1024 * 1024) throw ApiError(0, "The file is too large")
                    out.write(buf, 0, n)
                }
            }
            out.toByteArray()
        } finally {
            conn.disconnect()
        }
    }

    /** Files in one post (Master, 20 Dec). */
    const val MAX_FILES = 5

    /** Files above this go only through the signed link: the API itself takes requests up to 32 MB. */
    private const val API_UPLOAD_LIMIT = 30 * 1024 * 1024

    /** A string field, or null when it is missing or JSON null (optString turns null into the word "null"). */
    fun JSONObject.str(key: String): String? = if (!has(key) || isNull(key)) null else optString(key).ifEmpty { null }
    fun JSONObject.intOrNull(k: String): Int? = if (!has(k) || isNull(k)) null else optInt(k)

    fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
