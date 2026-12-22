package app.smartconvo.communities

import android.app.Application
import androidx.compose.runtime.Composable
import app.smartconvo.engine.AnswerRecord
import app.smartconvo.ui.AppViewModel
import app.smartconvo.ui.CommunitiesHost

/** Communities is not built into this APK (the default, offline-only build). Same API as the real module. */
object CommunitiesEntry {
    const val ENABLED = false
    fun init(app: Application) {}
    fun event(event: Event?, props: Map<String, String> = emptyMap()) {}
    /** No account in the offline build: the app opens straight away. */
    @Composable fun StartGate(vm: AppViewModel, content: @Composable () -> Unit) = content()
    /** Nothing can be bookmarked without Community. */
    fun savedFiles(onPhone: Set<String>): List<app.smartconvo.ui.SavedFile> = emptyList()
    fun unsave(id: String) {}
    fun dropBookmark(docId: String): (() -> Unit)? = null
    val canPost: Boolean get() = false
    fun sourceOf(docId: String): String? = null
    @Composable fun Screen(host: CommunitiesHost) {}
    /** No Home deck without Community: the offline build keeps the dore chat in the middle. */
    @Composable fun Home(host: CommunitiesHost, openChat: () -> Unit) {}
    /** No communities to search in this build. */
    @Composable fun SearchResults(host: CommunitiesHost, query: String, withPeople: Boolean = false) {}
    /** Community pages: none in this build. */
    @Composable fun Route(host: CommunitiesHost, route: String, arg: String) {}
    /** The offline build never goes online, so it has no update check. */
    @Composable fun UpdateRow() {}
    @Composable fun StaffConsoleRow() {}
    @Composable fun AnswerFooter(vm: AppViewModel, question: String, answer: AnswerRecord) {}
    /** Answer reports wait on the phone; this build has no account to send them with. */
    fun reportAnswer(report: org.json.JSONObject) {}
    val accountName: String? get() = null
    val notifications: Boolean get() = false
    fun setNotifications(on: Boolean) {}
    val accountEmail: String? get() = null
    val accountKind: String get() = "This phone only"
    val usageShared: Boolean get() = false
    fun shareUsage(on: Boolean) {}
    suspend fun signOut(context: android.content.Context) {}
    /** Deletes the account and everything it holds on the server. Nothing to delete without an account. */
    suspend fun deleteAccount(context: android.content.Context, wipe: () -> Unit = {}) {}
}
