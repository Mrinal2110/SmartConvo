package com.folenzo.app.communities

import com.folenzo.app.ui.ds
import android.app.Application
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.folenzo.app.ui.AppViewModel
import com.folenzo.app.ui.CommunitiesHost

/** Communities is not built into this APK (the default, offline-only build). Same API as the real module. */
object CommunitiesEntry {
    fun openLink(link: android.net.Uri): Boolean = false
    const val ENABLED = false
    fun init(app: Application) {}
    fun event(event: Event?, props: Map<String, String> = emptyMap()) {}
    /** No account in the offline build: the app opens straight away. */
    @Composable fun StartGate(vm: AppViewModel, content: @Composable () -> Unit) = content()
    /** Nothing can be bookmarked without Community. */
    fun savedFiles(): List<com.folenzo.app.ui.SavedFile> = emptyList()
    /** This build keeps only documents folenzo reads. */
    fun spaceFiles(): List<com.folenzo.app.ui.SpaceItem> = emptyList()
    fun isPosted(id: String): Boolean = false
    fun deleteSpaceFile(id: String) {}
    fun canDownload(id: String): Boolean = false
    fun download(vm: AppViewModel, id: String) {}
    suspend fun keepLinked(parts: List<Pair<String, android.net.Uri>>, main: String, local: String?): String? = null
    fun dropLinked(id: String) {}
    fun keepAnyFile(uris: List<android.net.Uri>): List<android.net.Uri> = uris
    @Composable internal fun CodeBoxSheet(vm: AppViewModel, title: String, onClose: () -> Unit, onKept: () -> Unit, onPost: (id: String) -> Unit) {}
    internal suspend fun editing(id: String): com.folenzo.app.ui.Editing? = null
    fun saveEdit(id: String, body: String) {}
    /** Only text can be pasted here, so it is shown as it is. */
    @Composable fun Preview(ending: String, body: String, onProblem: (String) -> Unit) = androidx.compose.material3.Text(
        body, fontSize = 13.ds, color = com.folenzo.app.ui.TextHi, modifier = Modifier.padding(16.dp),
    )
    fun unsave(id: String) {}
    fun dropBookmark(docId: String): (() -> Unit)? = null
    val canPost: Boolean get() = false
    fun sourceOf(docId: String): String? = null
    fun opensHere(route: String, arg: String): Boolean = false
    fun showYou() {}
    @Composable fun OpenedHere(host: CommunitiesHost) {}
    @Composable fun Screen(host: CommunitiesHost) {}
    /** No Home deck without Community: the offline build has My Space alone. */
    @Composable fun Home(host: CommunitiesHost) {}
    @Composable fun SpaceBehind(modifier: Modifier) {}
    /** Community pages: none in this build. */
    @Composable fun Route(host: CommunitiesHost, route: String, arg: String) {}
    /** The offline build never goes online, so it has no update check. */
    @Composable fun UpdateRow() {}
    @Composable fun StaffConsoleRow() {}
    @Composable fun BlockedRow() {}
    val accountName: String? get() = null
    val notifications: Boolean get() = false
    fun setNotifications(on: Boolean) {}
    val accountEmail: String? get() = null
    val accountKind: String get() = "This phone only"
    val usageShared: Boolean get() = false
    fun shareUsage(on: Boolean) {}
    val crashReports: Boolean get() = false
    fun sendCrashReports(on: Boolean) {}
    suspend fun signOut(context: android.content.Context) {}
    /** Deletes the account and everything it holds on the server. Nothing to delete without an account. */
    suspend fun deleteAccount(context: android.content.Context, wipe: () -> Unit = {}) {}
}
