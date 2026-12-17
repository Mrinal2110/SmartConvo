package app.smartconvo.admin

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Staff screens show account and report data: keep them out of screenshots and the recents preview.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        setContent { AdminTheme { Root() } }
    }
}

@Composable
private fun Root() {
    val me by Session.me
    var checking by remember { mutableStateOf(Session.hasFirebaseUser) }
    // A Firebase session from earlier: ask the server again before showing anything.
    LaunchedEffect(Unit) {
        if (checking) {
            runCatching { Session.confirm() }.onFailure { if (it is ApiError) Session.notice.value = it.message }
            checking = false
        }
    }
    Box(Modifier.fillMaxSize()) {
        when {
            checking -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Loading() }
            me == null -> SignInScreen()
            else -> Shell(me!!)
        }
    }
}

@Composable
private fun SignInScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val notice by Session.notice
    Scaffold { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).padding(32.dp),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Brand(44)
            Spacer(Modifier.height(8.dp))
            Text("Admin DORE v1", style = MaterialTheme.typography.titleMedium, color = P.p.text)
            Spacer(Modifier.height(4.dp))
            Text("For DoRe staff. Sign in with the Google account that has an admin or moderator role.",
                style = MaterialTheme.typography.bodyMedium, color = P.p.muted, textAlign = TextAlign.Center)
            Spacer(Modifier.height(28.dp))
            Button(
                enabled = !busy && Session.configured,
                onClick = {
                    busy = true; error = null
                    scope.launch {
                        try { Session.signIn(context) } catch (e: Exception) { error = e.message ?: "Sign-in failed." }
                        busy = false
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = P.p.text, contentColor = P.p.bg),
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text(if (busy) "Signing in…" else "Sign in with Google") }
            Spacer(Modifier.height(16.dp))
            val msg = error ?: notice ?: if (!Session.configured) "This build has no admin server address or Google sign-in ids. Use the APK from the DoRe releases page." else null
            msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = P.p.danger, textAlign = TextAlign.Center) }
        }
    }
}

private enum class Tab(val title: String, val icon: ImageVector) {
    Overview("Overview", Icons.Outlined.Insights),
    Moderation("Moderation", Icons.Outlined.Flag),
    Users("Users", Icons.Outlined.Group),
    Audit("Audit log", Icons.Outlined.ReceiptLong),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Shell(me: Me) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableStateOf(Tab.Overview) }
    var open by remember { mutableIntStateOf(-1) }
    val tabs = Tab.entries.filter { it != Tab.Users || me.admin }
    LaunchedEffect(Unit) { runCatching { open = Api.get("/v1/admin/reports").objs("items").size } }
    Scaffold(
        topBar = {
            Column {
                CenterAlignedTopAppBar(
                    title = { Brand() },
                    navigationIcon = { Box(Modifier.padding(start = 12.dp)) { Chip(label(me.role)) } },
                    actions = {
                        IconButton(onClick = { scope.launch { Session.signOut(context, "Signed out.") } }) {
                            Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = "Sign out")
                        }
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = P.p.bg),
                )
                HorizontalDivider(color = P.p.line)
            }
        },
        bottomBar = {
            NavigationBar(containerColor = P.p.card) {
                for (t in tabs) {
                    NavigationBarItem(
                        selected = tab == t, onClick = { tab = t }, label = { Text(t.title) },
                        icon = {
                            if (t == Tab.Moderation && open > 0) BadgedBox(badge = { Badge(containerColor = P.p.gold, contentColor = P.p.bg) { Text("$open") } }) { Icon(t.icon, null) }
                            else Icon(t.icon, null)
                        },
                        colors = NavigationBarItemDefaults.colors(indicatorColor = P.p.card2, selectedIconColor = P.p.text,
                            selectedTextColor = P.p.text, unselectedIconColor = P.p.muted, unselectedTextColor = P.p.muted),
                    )
                }
            }
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            when (tab) {
                Tab.Overview -> OverviewScreen()
                Tab.Moderation -> ModerationScreen { open = it }
                Tab.Users -> UsersScreen()
                Tab.Audit -> AuditScreen(me.admin)
            }
        }
    }
}
