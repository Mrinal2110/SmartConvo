package app.smartconvo.communities

import android.app.Application
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.LifecycleResumeEffect
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.firebase.analytics.FirebaseAnalytics
import kotlinx.coroutines.launch

object CommunitiesEntry {
    private lateinit var context: Application
    private val prefs get() = context.getSharedPreferences("beta_choices", Context.MODE_PRIVATE)
    private var analytics by mutableStateOf(false)
    private var connected by mutableStateOf(false)

    fun init(app: Application) {
        context = app
        Dore.init()
        analytics = prefs.getBoolean("analytics", false)
        connected = prefs.getBoolean("connected", false)
        if (analytics) event(Event.BETA_OPEN)
    }

    fun event(event: Event) {
        if (analytics) FirebaseAnalytics.getInstance(context).logEvent(event.name.lowercase(), null)
    }

    @Composable
    fun Updates(open: () -> Unit) {
        if (!connected) return
        var count by remember { mutableIntStateOf(0) }
        val scope = rememberCoroutineScope()
        LifecycleResumeEffect(connected) {
            val job = scope.launch {
                runCatching { Api.inbox() }.onSuccess { items -> count = items.count { !it.read } }
            }
            onPauseOrDispose { job.cancel() }
        }
        if (count > 0) TextButton(onClick = { showInbox = true; open() }) { Text("Inbox · $count") }
    }

    internal var showInbox = false

    @Composable
    fun Screen(back: () -> Unit) {
        var profile by remember { mutableStateOf(false) }
        val signedIn = Dore.signedIn.value
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { profile = true }) { Text("Privacy & stats") }
                if (connected) {
                    var alerts by remember { mutableStateOf(Dore.messaging()?.isAutoInitEnabled == true) }
                    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
                        if (it) { PushTokens.enable(); alerts = true }
                    }
                    TextButton(onClick = {
                        if (alerts) {
                            val intent = android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(intent)
                        } else if (android.os.Build.VERSION.SDK_INT >= 33) notify.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        else { PushTokens.enable(); alerts = true }
                    }) { Text(if (alerts) "Alert settings" else "Enable alerts") }
                }
            }
            if (!connected) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp)) {
                    Text("Communities", style = MaterialTheme.typography.headlineLarge)
                    Spacer(Modifier.height(16.dp))
                    Text("Follow friends by @handle, share public readings and send private questions to publishers.")
                    Spacer(Modifier.height(12.dp))
                    Text("Connecting creates a guest account. Searches and follows go to DoRe. My Space stays on your phone. Publishing requires Google sign-in.")
                    Spacer(Modifier.height(20.dp))
                    Button(onClick = {
                        prefs.edit().putBoolean("connected", true).apply()
                        connected = true
                    }) { Text("Connect to Communities") }
                }
            } else {
                key(signedIn) { CommunitiesScreen(back) }
            }
        }
        if (profile) {
            val ctx = LocalContext.current
            val scope = rememberCoroutineScope()
            var leaving by remember { mutableStateOf(false) }
            AlertDialog(
                onDismissRequest = { profile = false },
                title = { Text("Beta privacy") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text("Optional usage analytics", style = MaterialTheme.typography.titleMedium)
                        Text("Share activity counts, answer outcomes, session and device information with DoRe via Google Analytics. No reading text, questions, filenames, emails or messages are included. You can stop at any time.")
                        Switch(modifier = Modifier.semantics { contentDescription = "Share optional usage analytics" }, checked = analytics, onCheckedChange = { enabled ->
                            val client = FirebaseAnalytics.getInstance(ctx)
                            analytics = enabled
                            prefs.edit().putBoolean("analytics", enabled).apply()
                            client.setAnalyticsCollectionEnabled(enabled)
                            if (enabled) event(Event.BETA_OPT_IN) else client.resetAnalyticsData()
                        })
                        if (connected) {
                            Text(Dore.email ?: "Guest account")
                            TextButton(enabled = !leaving, onClick = {
                                leaving = true
                                scope.launch {
                                    Dore.signOut(ctx)
                                    prefs.edit().putBoolean("connected", false).apply()
                                    connected = false
                                    profile = false
                                }
                            }) { Text(if (signedIn) "Sign out" else "Disconnect guest") }
                            if (!signedIn) Text("Guest follows and questions cannot be recovered after disconnecting.")
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { profile = false }) { Text("Done") } },
            )
        }
    }
}
