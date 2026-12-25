package com.folenzo.app.communities

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.folenzo.app.ui.AskPanel
import com.folenzo.app.ui.UndoNote

/*
 * Subscribing (Master, 24 Dec): it replaces following, and nobody sees a list of who subscribed to whom. The person subscribed
 * to may see a new subscriber's name (Bru, 25 Dec), which is said once before the first time. The cloud's own
 * words for it are still "follow", which the apps already on phones use.
 */

/** The post that led to a person or a community, and the hashtag it was found by, so a subscriber counts for both. */
internal object Came {
    private val by = HashMap<String, Pair<String, String?>>()

    fun from(p: Publication, hashtag: String? = null) {
        val tag = hashtag ?: by[makerOf(p)]?.takeIf { it.first == p.id }?.second
        by[makerOf(p)] = p.id to tag
    }

    operator fun get(maker: String): Pair<String, String?>? = by[maker]
    fun clear() = by.clear()
    private fun makerOf(p: Publication) = if (p.personal) p.communityHandle else p.communityId
}

/** Who I subscribed to or left since the pages were read, by @username or community, so every page says the same. */
internal val subscribed = mutableStateMapOf<String, Boolean>()

/** Subscribes to a person, or stops. */
internal suspend fun subscribePerson(username: String, name: String, on: Boolean) {
    if (on) Came[username].let { Api.followPerson(username, it?.first, it?.second) } else Api.unfollowPerson(username)
    done(username, name, on)
}

/** Subscribes to a community, or stops. Its notices reach this phone while subscribed. */
internal suspend fun subscribeCommunity(c: Community, on: Boolean) {
    val topic = if (on) Came[c.id].let { Api.follow(c.id, post = it?.first, hashtag = it?.second) } else Api.unfollow(c.id)
    PushTokens.subscribe(topic, on)
    if (on) { PushTokens.enable(); CommunitiesEntry.event(Event.COMMUNITY_FOLLOW) }
    Seen.communities[c.id]?.let { Seen.keep(it.copy(following = on, followers = (it.followers + if (on == it.following) 0 else if (on) 1 else -1).coerceAtLeast(0))) }
    done(c.id, c.name, on)
}

private fun done(id: String, name: String, on: Boolean) {
    subscribed[id] = on
    You.subsStale = true
    UndoNote.show(if (on) "Subscribed. $name is on your Community page" else "Unsubscribed from $name")
}

/**
 * What a Subscribe button calls first: (name, whether it is a community, what to do then). The first time it says that they may see
 * who subscribed, and goes on only after a yes; later it goes on at once.
 */
@Composable
internal fun rememberSubscribeAsk(): (String, Boolean, () -> Unit) -> Unit {
    val prefs = LocalContext.current.getSharedPreferences("folenzo_you", Context.MODE_PRIVATE)
    var asking by remember { mutableStateOf<Triple<String, Boolean, () -> Unit>?>(null) }
    asking?.let { (name, community, go) ->
        AskPanel("Subscribe to $name?", "${if (community) "Its owner" else "They"} may see your name. We say this once.", "Subscribe", onClose = { asking = null }) {
            prefs.edit().putBoolean("told subscribe ${Folenzo.uid}", true).apply(); asking = null; go()
        }
    }
    return { name, community, go -> if (prefs.getBoolean("told subscribe ${Folenzo.uid}", false)) go() else asking = Triple(name, community, go) }
}

/** Asks once whether this phone may show notices; call it when somebody subscribes to a community or posts. */
@Composable
internal fun rememberNoticeAsk(): () -> Unit {
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    return { if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) }
}
