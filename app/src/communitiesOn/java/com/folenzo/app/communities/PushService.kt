package com.folenzo.app.communities

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.folenzo.app.R
import com.folenzo.app.ui.MainActivity
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * Pushes carry ids and public titles only. New publications come through each community's topic (shown by
 * the system); private notes and replies come as data messages, and the app shows only "You have a reply"
 * and loads the text after sign-in.
 */
class PushService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        PushTokens.register(token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val type = message.data["type"] ?: return
        val (title, body) = when (type) {
            "note_reply" -> com.folenzo.app.ui.Brand.name to "A publisher replied to your question"
            "new_note" -> com.folenzo.app.ui.Brand.name to "A reader asked about one of your uploads"
            "new_comment" -> com.folenzo.app.ui.Brand.name to "New comment on your post"
            "comment_reply" -> com.folenzo.app.ui.Brand.name to "Someone answered your comment"
            "new_question" -> com.folenzo.app.ui.Brand.name to "Someone asked about your community"
            "question_answer" -> com.folenzo.app.ui.Brand.name to "A community answered your question"
            "staff_urgent" -> com.folenzo.app.ui.Brand.name to "Something was reported. Decide in the panel within 48 hours"
            "publication" -> (message.notification?.title ?: com.folenzo.app.ui.Brand.name) to (message.notification?.body ?: "New publication")
            else -> return
        }
        show(this, type, title, body, message.data["publication_id"], message.data["passage"], message.data["inbox_id"])
    }

    companion object {
        private const val CHANNEL = "communities"

        /** A tap on one about a comment opens that comment's place in the post; the others open folenzo. */
        fun show(context: Context, type: String, title: String, body: String, post: String? = null, passage: String? = null, notice: String? = null) {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, "Community", NotificationManager.IMPORTANCE_DEFAULT))
            }
            val open = PendingIntent.getActivity(
                context, type.hashCode(), Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).apply {
                    if (post != null && (type == "new_comment" || type == "comment_reply")) data = Arrived.commentLink(post, passage, notice)
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title).setContentText(body).setAutoCancel(true).setContentIntent(open)
                .build()
            runCatching { nm.notify(type.hashCode(), n) } // no permission (Android 13+ and denied): inbox still has it
        }
    }
}

/** Sends this phone's push token to the server for the signed-in account. */
object PushTokens {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var prefs: android.content.SharedPreferences? = null

    /** Alerts are opt-in (beta): nothing is sent to the server until the person turns them on. */
    val enabled: Boolean get() = prefs?.getBoolean("alerts", false) == true

    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences("folenzo_alerts", Context.MODE_PRIVATE)
    }

    /** Turns alerts on (subscribing, making a community, posting) and registers this phone. False: the person turned them off. */
    fun enable(): Boolean {
        if (prefs?.getBoolean("off", false) == true) return false // turned off in Settings: following something doesn't turn it on again
        prefs?.edit()?.putBoolean("alerts", true)?.apply()
        register()
        return true
    }

    /** Settings > Notifications on this phone. Off: the phone gives up its address, so nothing is sent to it; Activity still has every line. */
    fun set(on: Boolean) {
        prefs?.edit()?.putBoolean("alerts", on)?.putBoolean("off", !on)?.apply()
        scope.launch {
            runCatching {
                if (!on) Folenzo.messaging()?.deleteToken()?.await()
                else { register(); Api.following().first.forEach { subscribe(Api.follow(it.id), true) } } // the topics went with the old address
            }
        }
    }

    fun register(token: String? = null) {
        if (Folenzo.app == null || !enabled) return
        scope.launch {
            runCatching {
                val t = token ?: Folenzo.messaging()?.token?.await() ?: return@launch
                Api.registerPushToken(t)
            }
        }
    }

    fun subscribe(topic: String, on: Boolean) {
        val m = Folenzo.messaging() ?: return
        if (on) m.subscribeToTopic(topic) else m.unsubscribeFromTopic(topic)
    }
}
