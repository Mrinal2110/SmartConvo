package com.folenzo.app.communities

import android.content.Context
import com.folenzo.app.ui.Keywords
import com.folenzo.app.ui.UndoNote
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

private val AGAIN_MS = listOf(30_000L, 120_000L, 600_000L, 1_800_000L)

/**
 * Keeps the hashtags [uid] follows with their account, a moment after they change, so a new phone starts with them. Without a
 * connection it tries again later, and once more at the next start. Fewer than [Keywords.LEAST] are never sent.
 * [told]: they picked their hashtags on an earlier version, which kept them on the phone only, so they are told once.
 */
internal suspend fun keepTags(context: Context, uid: String, tags: List<String>, told: Boolean) {
    val prefs = context.getSharedPreferences("folenzo_hashtags", Context.MODE_PRIVATE)
    val sent = prefs.getString("sent $uid", null)
    val now = tags.joinToString("\n")
    if (now == sent) return
    delay(1_500) // several taps are one change
    if (tags.size < Keywords.LEAST) {
        if (sent == null && told && !prefs.getBoolean("few $uid", false)) {
            prefs.edit().putBoolean("few $uid", true).apply()
            UndoNote.show("Home now needs ${Keywords.LEAST} hashtags. Tap # to add ${Keywords.LEAST - tags.size} more.")
        }
        return
    }
    for (wait in AGAIN_MS + 0L) {
        try {
            Api.keepHomeTags(tags)
            prefs.edit().putString("sent $uid", now).apply()
            if (sent == null && told) UndoNote.show("Your hashtags are now kept with your account. Only you see them.")
            return
        } catch (e: CancellationException) { throw e }
        catch (e: ApiError) { if (e.code in 400..499 && e.code != 429) return }
        catch (_: Exception) { }
        if (wait > 0) delay(wait)
    }
}
