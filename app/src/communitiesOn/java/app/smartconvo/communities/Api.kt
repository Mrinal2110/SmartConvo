package app.smartconvo.communities

import app.smartconvo.BuildConfig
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

/** Home deck feel from DoRe Console > Settings > Home deck feel. The defaults are the built-in look. */
data class DeckLook(
    val shrinkPct: Int = 8, val fadePct: Int = 85, val lagPct: Int = 100, val snap: Boolean = false, val snapMs: Int = 0,
    val pageSize: Int = 20, val cornerDp: Int = 22,
    val gapDp: Int = 14, val pages: Int = 5, val descLines: Int = 6,
    val hideHead: Boolean = true, val pullRefresh: Boolean = true, val doubleTapSource: Boolean = true,
    val showSources: Boolean = true, val showTypes: Boolean = true, val showReason: Boolean = true, val markKeywords: Boolean = true,
    val showBookmark: Boolean = true, val showLoved: Boolean = true, val showAsk: Boolean = true, val showEnd: Boolean = true,
    /** "deck" = the prototype's 3D stack, "list" = a plain list. */
    val style: String = "deck", val behind: Int = 4, val tilt10: Int = 32, val maxTilt: Int = 16, val awayTilt10: Int = 55,
    val awayDp: Int = 280, val depth: Int = 90, val backShrink10: Int = 35, val dimPct: Int = 50, val speedPct: Int = 100,
    val flingPct: Int = 100, val keywordChips: Boolean = true,
    val followPct: Int = 20, val tapFocus: Boolean = true, val showCounts: Boolean = true, val showHud: Boolean = true,
    val showCharCount: Boolean = true,
    /** Card colours (#RRGGBB) and which posts get the dark card: people, verified, unverified, all or none. */
    val lightBg: String = "#FFFFFF", val lightText: String = "#0A0A0A", val lightMuted: String = "#6B7280", val lightAccent: String = "#005EA8",
    val darkBg: String = "#161616", val darkText: String = "#FAFAFA", val darkMuted: String = "#9CA3AF", val darkAccent: String = "#78CAFF",
    val darkFor: String = "people",
    val frontHeightPct: Int = 60,
    val stripDp: Int = 22,
    val sideDp: Int = 22,
    val topGapDp: Int = 12,
    val cardPadDp: Int = 18,
    val titleSp: Int = 21,
    val bodySp: Int = 15,
    val awayFadePct: Int = 110,
    val awayGrow10: Int = 40,
    val chipSp: Int = 9,
    val chipBlur10: Int = 18,
    val chipOpacity: Int = 65,
    val chipLitScale: Int = 108,
    val pullDp: Int = 60,
    val preload: Int = 4,
    /** The whole deck's size (percent), 3D strength (camera distance; lower = stronger), lean of the cards behind. */
    val zoomPct: Int = 100,
    val camera: Int = 14,
    val lean: String = "back",
    /** Each part of a card can be switched off in the Console; [cardMinDp] 0 = as tall as the content. */
    val showSource: Boolean = true, val showDate: Boolean = true, val showVerified: Boolean = true, val showPinned: Boolean = true,
    val showFile: Boolean = true, val showFileSize: Boolean = true, val showTypeTag: Boolean = true, val cardMinDp: Int = 0,
)

data class Community(
    val id: String, val handle: String, val name: String, val description: String, val verified: Boolean,
    val followers: Int, val publications: Int, val following: Boolean = false, val muted: Boolean = false,
    val role: String = "reader",
    /** school, books, society, coaching or other: Discover's chips. */
    val kind: String = "other",
) {
    val isAdmin get() = role == "owner" || role == "admin"
}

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
)

/** What the publisher chose on the New publication page. */
data class PublishOptions(
    val category: String = "other", val description: String = "", val pages: Int? = null,
    val contents: List<Pair<String, Int?>> = emptyList(), val allowSaving: Boolean = false,
    val allowDiscussions: Boolean = true, val notify: Boolean = true, val pinUntil: String? = null,
    val cover: Pair<ByteArray, String>? = null,
)

/** Where a publish is, for the moving bar (no percentage): sending the file, then the server reading it. */
enum class PublishStage { UPLOADING, PREPARING }

/** A person (0.9.6): friends = you follow each other. */
data class Person(
    val username: String, val name: String, val bio: String = "", val followers: Int = 0, val following: Int = 0,
    val youFollow: Boolean = false, val followsYou: Boolean = false, val friend: Boolean = false, val me: Boolean = false,
)

data class People(val followers: List<Person>, val following: List<Person>, val friends: List<Person>)

data class PersonView(val person: Person, val communities: List<Community>, val posts: List<Publication>)

data class Profile(
    val name: String?, val username: String?, val bio: String, val keepFiles: String?, val setupDone: Boolean,
    val followers: Int, val following: Int, val communities: List<Community>,
    /** People (0.9.6): who follows you, and how many people you follow. */
    val peopleFollowers: Int = 0, val peopleFollowing: Int = 0,
)

data class Discussion(
    val id: String, val passage: String, val quote: String, val label: String, val text: String, val name: String,
    val publisher: Boolean, val mine: Boolean, val replyTo: String?, val createdAt: String?, val publicationId: String? = null,
)

/** One passage's counts, and which reactions this reader gave. */
data class PassageStats(
    val discussions: Int, val understood: Int, val loved: Int, val doubt: Int, val mine: Set<String>, val label: String,
)

data class Discover(val popular: List<Publication>, val verifiedNew: List<Publication>, val communities: List<Community>)

/** A publication of mine with its busiest passage, for Activity. */
data class ShelfActivity(val publication: Publication, val busiestLabel: String?, val busiestDiscussions: Int, val busiestDoubts: Int)

data class Activity(val shelf: List<ShelfActivity>, val replies: List<Discussion>, val fromCommunities: List<Publication>)

/** An inbox item: a new private question for a publisher, or a reply for the reader who asked. */
data class Notice(val id: String, val title: String, val communityId: String, val kind: String, val read: Boolean)

data class Note(
    val id: String, val publicationId: String, val publicationTitle: String, val communityId: String,
    val question: String, val status: String, val reply: String?, val createdAt: String?, val relevance: String?,
)

/** A refusal from the server, with its message (and the structured detail when there is one). */
class ApiError(val code: Int, message: String, val detail: JSONObject? = null) : Exception(message)

/**
 * The Communities API on Cloud Run. Every call carries the Firebase sign-in token and an App Check token;
 * the server decides what this account may do. Nothing here talks to Firestore or Storage directly,
 * except the short signed links the server hands out.
 */
object Api {
    private val base get() = BuildConfig.DORE_API_URL.trimEnd('/') + "/v1/c"

    /** Tests only: answers calls instead of the server (screenshots of the Community pages). */
    @Volatile internal var fake: ((method: String, path: String, body: JSONObject?) -> JSONObject)? = null

    private suspend fun call(method: String, path: String, body: JSONObject? = null): JSONObject = withContext(Dispatchers.IO) {
        fake?.let { f -> return@withContext f(method, path, body) }
        // A stuck Google Play services call must not hang the screen (beta).
        val token = withTimeoutOrNull(45_000L) { Dore.idToken() }
            ?: throw ApiError(0, "Sign-in timed out. Check Google Play services and pull down to refresh.")
        val check = Dore.appCheckToken()
        val conn = https(base + path)
        try {
            conn.requestMethod = method
            conn.connectTimeout = 15_000
            conn.readTimeout = 75_000 // Cloud Run cold starts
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
    )

    private fun publication(o: JSONObject) = Publication(
        o.getString("id"), o.getString("community_id"), o.str("community_handle").orEmpty(), o.str("community_name").orEmpty(),
        o.optBoolean("verified"), o.getString("title"), o.getString("kind"), o.str("mime"),
        o.optLong("size"), o.str("sha256").orEmpty(), o.str("status").orEmpty(), o.str("published_at"),
        o.optBoolean("allow_saving"), o.optString("category", "other"), o.str("description").orEmpty(),
        if (o.has("pages") && !o.isNull("pages")) o.optInt("pages") else null,
        o.optJSONArray("contents").map { it.getString("title") to (if (it.isNull("page")) null else it.optInt("page")) },
        o.optBoolean("has_cover"), o.optBoolean("allow_discussions", true), o.str("pinned_until"),
        o.optInt("discussions"), o.optInt("saves"),
        o.optJSONObject("reactions")?.let { r -> r.keys().asSequence().associateWith { r.optInt(it) } } ?: emptyMap(),
    )

    private fun discussion(o: JSONObject) = Discussion(
        o.getString("id"), o.getString("passage"), o.str("quote").orEmpty(), o.str("label").orEmpty(), o.getString("text"),
        o.optString("name", "Reader"), o.optBoolean("publisher"), o.optBoolean("mine"), o.str("reply_to"), o.str("created_at"),
        o.str("publication_id"),
    )

    private fun note(o: JSONObject) = Note(
        o.getString("id"), o.getString("publication_id"), o.str("publication_title").orEmpty(), o.getString("community_id"),
        o.getString("question"), o.getString("status"), o.str("reply"),
        o.str("created_at"), o.str("relevance"),
    )

    private inline fun <T> JSONArray?.map(f: (JSONObject) -> T): List<T> =
        if (this == null) emptyList() else (0 until length()).map { f(getJSONObject(it)) }

    // ---------------------------------------------------------------- endpoints

    suspend fun search(q: String) = call("GET", "/search?q=${enc(q)}").optJSONArray("results").map(::community)
    suspend fun community(id: String) = community(call("GET", "/communities/$id"))
    suspend fun byHandle(handle: String) = community(call("GET", "/handles/${enc(handle.removePrefix("@"))}"))

    suspend fun create(handle: String, name: String, description: String, kind: String = "other"): Community {
        val body = JSONObject().put("handle", handle).put("name", name).put("description", description).put("kind", kind)
            .put("request_id", UUID.randomUUID().toString())
        return community(call("POST", "/communities", body).getJSONObject("community")).copy(role = "owner")
    }

    /** Returns the push topic; the caller subscribes or unsubscribes the phone. */
    suspend fun follow(id: String, muted: Boolean = false): String =
        call("PUT", "/communities/$id/follow", JSONObject().put("muted", muted)).getString("topic")

    suspend fun unfollow(id: String): String = call("DELETE", "/communities/$id/follow").getString("topic")

    suspend fun following(): Pair<List<Community>, List<Community>> {
        val o = call("GET", "/me/following")
        return o.optJSONArray("following").map(::community) to o.optJSONArray("owned").map { community(it).copy(role = "owner") }
    }

    suspend fun feed(before: String? = null, limit: Int? = null): Pair<List<Publication>, String?> {
        val q = listOfNotNull(before?.let { "before=${enc(it)}" }, limit?.let { "limit=$it" }).joinToString("&")
        val o = call("GET", "/feed" + (if (q.isEmpty()) "" else "?$q"))
        return o.optJSONArray("items").map(::publication) to o.str("next_before")
    }

    /** The Home deck's feel, set by admins in DoRe Console (same for everyone). Defaults when the cloud has none. */
    suspend fun look(): DeckLook {
        val d = call("GET", "/app/look").optJSONObject("deck") ?: return DeckLook()
        val x = DeckLook()
        return DeckLook(
            d.optInt("shrink_pct", x.shrinkPct), d.optInt("fade_pct", x.fadePct), d.optInt("lag_pct", x.lagPct),
            d.optBoolean("snap", x.snap), d.optInt("snap_ms", x.snapMs), d.optInt("page_size", x.pageSize), d.optInt("corner_dp", x.cornerDp),
            d.optInt("gap_dp", x.gapDp), d.optInt("pages", x.pages).coerceIn(1, 10), d.optInt("desc_lines", x.descLines),
            d.optBoolean("hide_head", x.hideHead), d.optBoolean("pull_refresh", x.pullRefresh), d.optBoolean("double_tap_source", x.doubleTapSource),
            d.optBoolean("show_sources", x.showSources), d.optBoolean("show_types", x.showTypes), d.optBoolean("show_reason", x.showReason),
            d.optBoolean("mark_keywords", x.markKeywords), d.optBoolean("show_bookmark", x.showBookmark), d.optBoolean("show_loved", x.showLoved),
            d.optBoolean("show_ask", x.showAsk), d.optBoolean("show_end", x.showEnd),
            d.optString("style", x.style).let { if (it == "list") "list" else "deck" }, d.optInt("behind", x.behind).coerceIn(1, 8),
            d.optInt("tilt10", x.tilt10), d.optInt("max_tilt", x.maxTilt), d.optInt("away_tilt10", x.awayTilt10),
            d.optInt("away_dp", x.awayDp), d.optInt("depth", x.depth), d.optInt("back_shrink10", x.backShrink10),
            d.optInt("dim_pct", x.dimPct), d.optInt("speed_pct", x.speedPct).coerceAtLeast(10), d.optInt("fling_pct", x.flingPct),
            d.optBoolean("keyword_chips", x.keywordChips),
            d.optInt("follow_pct", x.followPct).coerceIn(5, 100), d.optBoolean("tap_focus", x.tapFocus),
            d.optBoolean("show_counts", x.showCounts), d.optBoolean("show_hud", x.showHud), d.optBoolean("show_char_count", x.showCharCount),
            d.optString("light_bg_hex", x.lightBg), d.optString("light_text_hex", x.lightText), d.optString("light_muted_hex", x.lightMuted),
            d.optString("light_accent_hex", x.lightAccent), d.optString("dark_bg_hex", x.darkBg), d.optString("dark_text_hex", x.darkText),
            d.optString("dark_muted_hex", x.darkMuted), d.optString("dark_accent_hex", x.darkAccent), d.optString("dark_for", x.darkFor),
            d.optInt("front_height_pct", x.frontHeightPct).coerceIn(30, 90),
            d.optInt("strip_dp", x.stripDp).coerceIn(8, 60),
            d.optInt("side_dp", x.sideDp).coerceIn(0, 48),
            d.optInt("top_gap_dp", x.topGapDp).coerceIn(0, 48),
            d.optInt("card_pad_dp", x.cardPadDp).coerceIn(8, 32),
            d.optInt("title_sp", x.titleSp).coerceIn(14, 30),
            d.optInt("body_sp", x.bodySp).coerceIn(11, 20),
            d.optInt("away_fade_pct", x.awayFadePct).coerceIn(20, 300),
            d.optInt("away_grow10", x.awayGrow10).coerceIn(0, 150),
            d.optInt("chip_sp", x.chipSp).coerceIn(7, 14),
            d.optInt("chip_blur10", x.chipBlur10).coerceIn(0, 60),
            d.optInt("chip_opacity", x.chipOpacity).coerceIn(10, 100),
            d.optInt("chip_lit_scale", x.chipLitScale).coerceIn(100, 130),
            d.optInt("pull_dp", x.pullDp).coerceIn(30, 150),
            d.optInt("preload", x.preload).coerceIn(1, 15),
            d.optInt("zoom_pct", x.zoomPct).coerceIn(70, 130),
            d.optInt("camera", x.camera).coerceIn(4, 40),
            d.optString("lean", x.lean).takeIf { it == "back" || it == "forward" } ?: x.lean,
            d.optBoolean("show_source", x.showSource), d.optBoolean("show_date", x.showDate), d.optBoolean("show_verified", x.showVerified),
            d.optBoolean("show_pinned", x.showPinned), d.optBoolean("show_file", x.showFile), d.optBoolean("show_file_size", x.showFileSize),
            d.optBoolean("show_type_tag", x.showTypeTag), d.optInt("card_min_dp", x.cardMinDp).coerceIn(0, 600),
        )
    }

    suspend fun publications(communityId: String): Pair<List<Publication>, List<Publication>> {
        val o = call("GET", "/communities/$communityId/publications")
        return o.optJSONArray("items").map(::publication) to o.optJSONArray("drafts").map(::publication)
    }

    suspend fun publication(id: String) = publication(call("GET", "/publications/$id").getJSONObject("publication"))

    /** Draft + signed upload (file) or direct text, then publish. Returns the published item. */
    suspend fun publishFile(
        communityId: String, title: String, mime: String, bytes: ByteArray, options: PublishOptions = PublishOptions(),
        stage: (PublishStage) -> Unit = {},
    ): Publication {
        val sha = sha256(bytes)
        val body = options.json(JSONObject().put("title", title).put("kind", "file").put("mime", mime).put("size", bytes.size)
            .put("sha256", sha).put("rights_confirmed", true).put("request_id", UUID.randomUUID().toString()))
        stage(PublishStage.UPLOADING)
        val draft = call("POST", "/communities/$communityId/publications", body)
        val pub = publication(draft.getJSONObject("publication"))
        val upload = draft.optJSONObject("upload")
        try {
            try {
                // No signed link (the server couldn't sign one): send the file through the API instead.
                if (upload == null) throw UploadRefused(0, "no_signed_url", "server sent no upload link")
                put(upload.getString("url"), upload.getJSONObject("headers"), bytes)
            } catch (e: UploadRefused) {
                // Storage refused the signed link: say why in the server log, then send the file through the API.
                runCatching { call("POST", "/publications/${pub.id}/upload-error", JSONObject().put("status", e.status).put("code", e.code).put("message", e.detail.take(300))) }
                if (bytes.size > API_UPLOAD_LIMIT) throw ApiError(e.status, "Upload failed (${e.code.ifEmpty { "storage ${e.status}" }}). Try a smaller file.")
                putThroughApi("/publications/${pub.id}/content", mime, bytes)
            }
            options.cover?.let { (img, type) -> putThroughApi("/publications/${pub.id}/cover", type, img) }
            stage(PublishStage.PREPARING)
            return publication(call("POST", "/publications/${pub.id}/publish").getJSONObject("publication"))
        } catch (e: Exception) {
            // Never leave a half-made draft behind.
            runCatching { withdraw(pub.id) }
            throw e
        }
    }

    suspend fun publishText(
        communityId: String, title: String, text: String, options: PublishOptions = PublishOptions(),
        stage: (PublishStage) -> Unit = {},
    ): Publication {
        val body = options.json(JSONObject().put("title", title).put("kind", "text").put("text", text)
            .put("rights_confirmed", true).put("request_id", UUID.randomUUID().toString()))
        stage(PublishStage.UPLOADING)
        val pub = publication(call("POST", "/communities/$communityId/publications", body).getJSONObject("publication"))
        try {
            options.cover?.let { (img, type) -> putThroughApi("/publications/${pub.id}/cover", type, img) }
            stage(PublishStage.PREPARING)
            return publication(call("POST", "/publications/${pub.id}/publish").getJSONObject("publication"))
        } catch (e: Exception) {
            runCatching { withdraw(pub.id) }
            throw e
        }
    }

    private fun PublishOptions.json(o: JSONObject): JSONObject = o.put("category", category).put("description", description)
        .put("allow_saving", allowSaving).put("allow_discussions", allowDiscussions).put("notify", notify)
        .apply { pages?.let { put("pages", it) }; pinUntil?.let { put("pin_until", it) } }
        .put("contents", JSONArray(contents.take(200).map { (t, pg) -> JSONObject().put("title", t.take(120)).apply { pg?.let { put("page", it) } } }))

    // ---------------------------------------------------------------- 0.9.1: profile, discover, passages, activity

    private fun person(o: JSONObject) = Person(
        o.optString("username"), o.optString("name", "Reader"), o.optString("bio"), o.optInt("followers"), o.optInt("following"),
        o.optBoolean("you_follow"), o.optBoolean("follows_you"), o.optBoolean("friend"), o.optBoolean("me"),
    )

    suspend fun myPeople(): People {
        val o = call("GET", "/me/people")
        return People(o.optJSONArray("followers").map(::person), o.optJSONArray("following").map(::person), o.optJSONArray("friends").map(::person))
    }

    suspend fun personPage(username: String): PersonView {
        val o = call("GET", "/people/${enc(username)}")
        return PersonView(person(o), o.optJSONArray("communities").map(::community), o.optJSONArray("posts").map(::publication))
    }

    suspend fun followPerson(username: String) = person(call("PUT", "/people/${enc(username)}/follow"))
    suspend fun unfollowPerson(username: String) = person(call("DELETE", "/people/${enc(username)}/follow"))
    suspend fun removeFollower(username: String) = person(call("DELETE", "/me/followers/${enc(username)}"))
    suspend fun unfriend(username: String) = person(call("DELETE", "/people/${enc(username)}/friend"))
    suspend fun searchPeople(q: String) = call("GET", "/people?q=${enc(q)}").optJSONArray("people").map(::person)

    suspend fun myProfile(): Profile {
        val o = call("GET", "/me/profile")
        return Profile(o.str("name"), o.str("username"), o.str("bio").orEmpty(), o.str("keep_files"), o.optBoolean("setup_done"),
            o.optInt("followers"), o.optInt("following"), o.optJSONArray("communities").map { community(it).copy(role = "owner") },
            o.optInt("followers_people"), o.optInt("following_people"))
    }

    suspend fun editBio(bio: String, keepFiles: String? = null) {
        call("POST", "/me/profile", JSONObject().put("bio", bio).apply { keepFiles?.let { put("keep_files", it) } })
    }

    /** True when free (or already yours); a reason when the name breaks the rules. */
    suspend fun usernameAvailable(u: String): Pair<Boolean, String?> {
        val o = call("GET", "/usernames/${enc(u.removePrefix("@"))}")
        return o.optBoolean("available") to o.str("problem")
    }

    /**
     * Every published post that mentions one of [keywords] (title, description or the document's own words),
     * newest first, with the keywords each one matched. The keywords are sent for this search only; the server
     * doesn't keep them.
     */
    suspend fun posts(keywords: Collection<String>): List<Pair<Publication, List<String>>> {
        if (keywords.isEmpty()) return emptyList()
        val o = call("GET", "/posts?keywords=${enc(keywords.take(30).joinToString(","))}")
        return o.optJSONArray("items").map { p ->
            val m = p.optJSONArray("matched")
            publication(p) to (0 until (m?.length() ?: 0)).map { m!!.getString(it) }
        }
    }

    suspend fun discover(kind: String = "all"): Discover {
        val o = call("GET", "/discover?kind=${enc(kind)}")
        return Discover(o.optJSONArray("popular").map(::publication), o.optJSONArray("verified_new").map(::publication),
            o.optJSONArray("communities").map(::community))
    }

    /** The cover image bytes, or null when the publication has none. */
    suspend fun cover(id: String): ByteArray? = runCatching { get(call("GET", "/publications/$id/cover").getString("url")) }.getOrNull()

    suspend fun save(id: String, on: Boolean) { call(if (on) "PUT" else "DELETE", "/publications/$id/save") }

    suspend fun discussions(id: String, passage: String? = null): List<Discussion> =
        call("GET", "/publications/$id/discussions" + (passage?.let { "?passage=${enc(it)}" } ?: "")).optJSONArray("items").map(::discussion)

    suspend fun discuss(id: String, passage: String, quote: String, label: String, text: String, replyTo: String? = null): Discussion {
        val body = JSONObject().put("passage", passage).put("quote", quote.take(300)).put("label", label.take(60)).put("text", text)
        replyTo?.let { body.put("reply_to", it) }
        return discussion(call("POST", "/publications/$id/discussions", body).getJSONObject("discussion"))
    }

    suspend fun deleteDiscussion(id: String) { call("DELETE", "/discussions/$id") }

    suspend fun react(id: String, passage: String, kind: String, on: Boolean, label: String = "") {
        call("PUT", "/publications/$id/reactions", JSONObject().put("passage", passage).put("kind", kind).put("on", on).put("label", label.take(60)))
    }

    suspend fun passages(id: String): Map<String, PassageStats> {
        val o = call("GET", "/publications/$id/passages").optJSONObject("passages") ?: return emptyMap()
        return o.keys().asSequence().associateWith { k ->
            val x = o.getJSONObject(k)
            PassageStats(x.optInt("discussions"), x.optInt("understood"), x.optInt("loved"), x.optInt("doubt"),
                x.optJSONArray("mine")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: emptySet(), x.optString("label"))
        }
    }

    suspend fun activity(): Activity {
        val o = call("GET", "/me/activity")
        return Activity(
            o.optJSONArray("shelf").map { x ->
                val b = x.optJSONObject("busiest")
                ShelfActivity(publication(x), b?.str("label"), b?.optInt("discussions") ?: 0, b?.optInt("doubts") ?: 0)
            },
            o.optJSONArray("replies").map(::discussion),
            o.optJSONArray("from_communities").map(::publication),
        )
    }

    /** Answer reports for the admin Answer review page: question, answer, the kind of value and the checks. */
    suspend fun reportAnswers(reports: org.json.JSONArray) { call("POST", "/answer-reports", JSONObject().put("reports", reports)) }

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

    /** The publication's bytes (file) or text, checked against the SHA-256 the server recorded. */
    suspend fun download(p: Publication): ByteArray {
        val o = call("GET", "/publications/${p.id}/download")
        val bytes = if (o.getString("kind") == "text") o.getString("text").toByteArray() else get(o.getString("url"))
        // The file must match both the version listed and the version the server hands out.
        if (p.sha256 != o.getString("sha256") || sha256(bytes) != o.getString("sha256")) throw ApiError(0, "The download was damaged, try again")
        return bytes
    }

    suspend fun askPublisher(publicationId: String, question: String, sha: String, confirmed: Boolean, requestId: String): Note {
        val body = JSONObject().put("question", question).put("content_sha256", sha).put("confirmed", confirmed)
            .put("request_id", requestId)
        val n = call("POST", "/publications/$publicationId/notes", body).getJSONObject("note")
        return Note(n.getString("id"), publicationId, "", "", n.getString("question"), n.getString("status"), null, null, null)
    }

    suspend fun notes(communityId: String, status: String) =
        call("GET", "/communities/$communityId/notes?status=$status").optJSONArray("notes").map(::note)

    suspend fun reply(noteId: String, text: String) = note(call("POST", "/notes/$noteId/reply", JSONObject().put("text", text)).getJSONObject("note"))
    suspend fun myQuestions() = call("GET", "/me/questions").optJSONArray("questions").map(::note)

    suspend fun inbox() = call("GET", "/me/inbox").optJSONArray("items").map {
        Notice(it.getString("id"), it.str("title").orEmpty(), it.getString("community_id"), it.getString("kind"), it.optBoolean("read"))
    }

    suspend fun readNotice(id: String) { call("POST", "/me/inbox/${enc(id)}/read") }

    suspend fun report(target: String, id: String, reason: String) {
        call("POST", "/reports", JSONObject().put("target", target).put("id", id).put("reason", reason))
    }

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
    private suspend fun putThroughApi(path: String, mime: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        val token = withTimeoutOrNull(45_000L) { Dore.idToken() } ?: throw ApiError(0, "Sign-in timed out, try again")
        val check = Dore.appCheckToken()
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
            conn.outputStream.use { it.write(bytes) }
            if (conn.responseCode >= 300) throw ApiError(conn.responseCode, "Upload failed, try again")
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun put(url: String, headers: JSONObject, bytes: ByteArray) = withContext(Dispatchers.IO) {
        val conn = https(url)
        try {
            conn.requestMethod = "PUT"
            conn.doOutput = true
            conn.connectTimeout = 15_000
            conn.readTimeout = 120_000
            headers.keys().forEach { conn.setRequestProperty(it, headers.getString(it)) }
            conn.setFixedLengthStreamingMode(bytes.size)
            conn.outputStream.use { it.write(bytes) }
            val code = conn.responseCode
            if (code >= 300) {
                // Storage answers in XML: <Error><Code>SignatureDoesNotMatch</Code><Message>…</Message></Error>.
                val body = runCatching { conn.errorStream?.use { it.readBytes().decodeToString() } }.getOrNull().orEmpty()
                val gcsCode = Regex("<Code>([^<]+)</Code>").find(body)?.groupValues?.get(1).orEmpty()
                val msg = Regex("<Message>([^<]+)</Message>").find(body)?.groupValues?.get(1).orEmpty()
                android.util.Log.w("dore.upload", "signed upload refused: $code $gcsCode $msg")
                throw UploadRefused(code, gcsCode, msg)
            }
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun get(url: String): ByteArray = withContext(Dispatchers.IO) {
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

    /** Files above this go only through the signed link: the API itself takes requests up to 32 MB. */
    private const val API_UPLOAD_LIMIT = 30 * 1024 * 1024

    /** A string field, or null when it is missing or JSON null (optString turns null into the word "null"). */
    fun JSONObject.str(key: String): String? = if (!has(key) || isNull(key)) null else optString(key).ifEmpty { null }

    fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
