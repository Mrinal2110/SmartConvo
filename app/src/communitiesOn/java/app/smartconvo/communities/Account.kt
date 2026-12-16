package app.smartconvo.communities

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smartconvo.ui.AppViewModel
import app.smartconvo.ui.Card2
import app.smartconvo.ui.Choices
import app.smartconvo.ui.Danger
import app.smartconvo.ui.Green
import app.smartconvo.ui.GoldText
import app.smartconvo.ui.Muted
import app.smartconvo.ui.PillButton
import app.smartconvo.ui.TextHi
import app.smartconvo.ui.Type
import app.smartconvo.ui.Wordmark
import app.smartconvo.ui.Yellow
import kotlinx.coroutines.launch

// ------------------------------------------------------------------ sign in

/** First launch: Google, or an email and password. Documents stay on the phone either way. */
@Composable
internal fun SignInScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var email by remember { mutableStateOf(false) }
    if (email) { EmailScreen(onBack = { email = false }); return }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 28.dp), verticalArrangement = Arrangement.Center) {
        Wordmark(56f)
        Text("Ask your documents anything, and follow your school, coaching centre or society.", fontSize = 17.sp, modifier = Modifier.padding(top = 10.dp))
        Text(
            "Your own documents stay private on this phone. Signing in is needed once, with an internet connection.",
            fontSize = 14.sp, color = Muted, modifier = Modifier.padding(top = 12.dp),
        )
        Spacer(Modifier.height(32.dp))
        PillButton("Continue with Google", modifier = Modifier.fillMaxWidth(), enabled = !busy) {
            scope.work({ busy = it }, { error = it }) {
                Dore.signInWithGoogle(context)
                if (!Dore.signedIn.value) error = "Google sign-in didn't finish. Try again."
            }
        }
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier.fillMaxWidth().height(50.dp).clip(CircleShape).background(Card2).clickable(enabled = !busy) { email = true },
            contentAlignment = androidx.compose.ui.Alignment.Center,
        ) { Text("Continue with email", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = TextHi) }
        if (busy) CircularProgressIndicator(Modifier.padding(top = 16.dp).size(22.dp), strokeWidth = 2.dp)
        Status(error, true)
    }
}

/** Email and password: create an account or sign in, with a strength meter and a reset link. */
@Composable
private fun EmailScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var creating by remember { mutableStateOf(true) }
    var address by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    androidx.activity.compose.BackHandler(onBack = onBack)
    val problem = if (creating) Passwords.problem(password, address) else null
    val validEmail = EMAIL.matches(address.trim())
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 24.dp),
    ) {
        Text("‹ Back", color = Muted, fontSize = 15.sp, modifier = Modifier.clickable(onClick = onBack).padding(vertical = 8.dp))
        Spacer(Modifier.height(18.dp))
        Text(if (creating) "Create your account" else "Sign in", style = Type.title)
        Spacer(Modifier.height(8.dp))
        Choices(listOf("new" to "New account", "old" to "I have one"), if (creating) "new" else "old") { creating = it == "new"; error = null; note = null }
        Spacer(Modifier.height(18.dp))
        OutlinedTextField(
            address, { address = it }, Modifier.fillMaxWidth(), label = { Text("Email") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            password, { password = it }, Modifier.fillMaxWidth(), label = { Text("Password") }, singleLine = true,
            visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            trailingIcon = { Text(if (show) "Hide" else "Show", color = Muted, fontSize = 13.sp, modifier = Modifier.clickable { show = !show }.padding(10.dp)) },
        )
        if (creating && password.isNotEmpty()) {
            val score = Passwords.score(password, address)
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(4) { i ->
                    val c = when { i >= score -> Card2; score <= 1 -> Danger; score == 2 -> Yellow; else -> Green }
                    Box(Modifier.weight(1f).height(5.dp).clip(CircleShape).background(c))
                }
            }
            Text(problem ?: listOf("Weak", "Weak", "Fair", "Good", "Strong")[score], fontSize = 13.sp, color = if (problem != null) Danger else Muted, modifier = Modifier.padding(top = 6.dp))
        } else if (creating) Text("At least 10 characters. Not a common password, and not your email.", fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 8.dp))
        Spacer(Modifier.height(22.dp))
        PillButton(
            if (creating) "Create account" else "Sign in", modifier = Modifier.fillMaxWidth(),
            enabled = !busy && validEmail && password.isNotEmpty() && problem == null,
        ) {
            scope.work({ busy = it }, { error = it }) {
                if (creating) Dore.createAccount(address, password) else Dore.signInWithEmail(address, password)
            }
        }
        if (!creating) Text(
            "Forgot password?", color = GoldText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
            modifier = Modifier.padding(top = 14.dp).clickable(enabled = validEmail && !busy) {
                scope.work({ busy = it }, { error = it }) { Dore.sendPasswordReset(address); note = "A reset link is on its way to ${address.trim()}." }
            }.padding(vertical = 6.dp),
        )
        if (busy) CircularProgressIndicator(Modifier.padding(top = 16.dp).size(22.dp), strokeWidth = 2.dp)
        Status(note)
        Status(error, true)
    }
}

private val EMAIL = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]{2,}$")

/** The password rule: 10+ characters, not a common password, not containing the email's name. */
internal object Passwords {
    private val COMMON = setOf(
        "password", "password1", "password123", "1234567890", "12345678910", "qwertyuiop", "iloveyou12", "abcdefghij",
        "qwerty1234", "1q2w3e4r5t", "0987654321", "1111111111", "welcome123", "letmein123", "india12345", "password@123",
    )
    fun problem(p: String, email: String): String? {
        val name = email.trim().substringBefore('@').lowercase()
        return when {
            p.length < 10 -> "Use at least 10 characters."
            p.lowercase() in COMMON || p.toSet().size <= 2 -> "That password is too common."
            name.length >= 3 && name in p.lowercase() -> "Don't use your email in the password."
            else -> null
        }
    }
    /** 0..4 for the meter. */
    fun score(p: String, email: String): Int {
        if (problem(p, email) != null) return 1
        val kinds = listOf(p.any { it.isLowerCase() }, p.any { it.isUpperCase() }, p.any { it.isDigit() }, p.any { !it.isLetterOrDigit() }).count { it }
        return when { p.length >= 14 && kinds >= 3 -> 4; p.length >= 12 || kinds >= 3 -> 3; else -> 2 }
    }
}

// ------------------------------------------------------------------ confirm the email

@Composable
internal fun VerifyEmailScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 28.dp), verticalArrangement = Arrangement.Center) {
        Text("Check your inbox", style = Type.title)
        Text(
            "We sent a link to ${Dore.email.orEmpty()}. Tap it to confirm your email, then come back here.",
            fontSize = 16.sp, color = Muted, modifier = Modifier.padding(top = 10.dp),
        )
        Spacer(Modifier.height(28.dp))
        PillButton("I've confirmed it", modifier = Modifier.fillMaxWidth(), enabled = !busy) {
            scope.work({ busy = it }, { error = it }) { if (!Dore.refreshVerified()) error = "Not confirmed yet. Open the link in the email first." }
        }
        Text(
            "Send the link again", color = GoldText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
            modifier = Modifier.padding(top = 16.dp).clickable(enabled = !busy) {
                scope.work({ busy = it }, { error = it }) { Dore.resendVerification(); note = "Sent. Check spam too." }
            }.padding(vertical = 6.dp),
        )
        Text(
            "Use another account", color = Muted, fontSize = 14.sp,
            modifier = Modifier.padding(top = 6.dp).clickable(enabled = !busy) { scope.launch { Dore.signOut(context) } }.padding(vertical = 6.dp),
        )
        Status(note)
        Status(error, true)
    }
}

// ------------------------------------------------------------------ setup after sign-in

/**
 * Once per account on this phone: the name for the greeting, a @username (shared with community handles), and
 * where files are kept. In beta builds (BuildConfig.BETA_CLOUD_DEFAULT) the cloud choice starts selected and a
 * tester notice is shown; with the flag off, the two choices are equal and neither is preselected (DPDP).
 */
@Composable
internal fun SetupScreen(vm: AppViewModel) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(vm.displayName.ifEmpty { Dore.displayName.orEmpty() }) }
    var username by remember { mutableStateOf(suggestUsername(Dore.displayName ?: Dore.email.orEmpty())) }
    val beta = app.smartconvo.BuildConfig.BETA_CLOUD_DEFAULT
    var keep by remember { mutableStateOf(vm.keepFiles ?: if (beta) "cloud" else null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val handleOk = Regex("^[a-z0-9_]{3,30}$").matches(username.trim().removePrefix("@").lowercase())
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 32.dp),
    ) {
        Text("Set up dore", style = Type.title)
        Text("You can change these later in Settings.", fontSize = 15.sp, color = Muted, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(24.dp))
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            app.smartconvo.ui.Avatar(name, 64.dp)
            Text("Your photo comes from your Google account when you have one.", fontSize = 13.sp, color = Muted, modifier = Modifier.padding(start = 14.dp))
        }
        Spacer(Modifier.height(18.dp))
        OutlinedTextField(name, { name = it.take(60) }, Modifier.fillMaxWidth(), label = { Text("Your name") }, singleLine = true)
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            username, { username = it.take(31) }, Modifier.fillMaxWidth(), label = { Text("Username") }, singleLine = true,
            prefix = { Text("@") }, isError = username.isNotEmpty() && !handleOk,
            supportingText = { Text("3 to 30 lowercase letters, digits or _.", color = Muted) },
        )
        Spacer(Modifier.height(18.dp))
        Text("Where should your files be kept?", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Choices(listOf("phone" to "This phone only", "cloud" to "Phone and dore cloud"), keep ?: "") { keep = it }
        Text(
            when (keep) {
                "phone" -> "Files, chats and answers stay on this phone."
                "cloud" -> "Recommended for this beta. Backup starts in a later update; until then nothing is uploaded. You can switch to phone only anytime in Settings."
                else -> "Choose one to continue."
            },
            fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 8.dp),
        )
        if (beta) Text(
            "This is a beta test build. To help dore get better, it records what it understood about your files and " +
                "how well it answered, never the files or their text. By continuing you agree to this.",
            fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 14.dp),
        )
        Spacer(Modifier.height(26.dp))
        PillButton("Continue", modifier = Modifier.fillMaxWidth(), enabled = !busy && name.isNotBlank() && handleOk && keep != null) {
            scope.work({ busy = it }, { error = it }) {
                val handle = username.trim().removePrefix("@").lowercase()
                try { Api.setProfile(name.trim(), handle) } catch (e: ApiError) {
                    // An older server without profiles (404) doesn't stop setup; a taken username does.
                    if (e.code != 404) throw e
                }
                vm.updateDisplayName(name)
                vm.updateKeepFiles(keep!!)
                Dore.finishSetup()
            }
        }
        if (busy) CircularProgressIndicator(Modifier.padding(top = 16.dp).size(22.dp), strokeWidth = 2.dp)
        Status(error, true)
    }
}

private fun suggestUsername(from: String): String =
    from.substringBefore('@').lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(30).let { if (it.length >= 3) it else "" }
