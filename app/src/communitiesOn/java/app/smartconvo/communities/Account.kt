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
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.Icon
import app.smartconvo.R
import app.smartconvo.ui.Card
import app.smartconvo.ui.KitField
import app.smartconvo.ui.KitTop
import app.smartconvo.ui.LaunchBlack
import app.smartconvo.ui.LaunchMark
import app.smartconvo.ui.Line
import app.smartconvo.ui.Ok
import app.smartconvo.ui.Overline
import app.smartconvo.ui.Pill
import app.smartconvo.ui.Segmented
import app.smartconvo.ui.Serif
import app.smartconvo.ui.Tint
import app.smartconvo.ui.pressable

// ------------------------------------------------------------------ sign in (kit 18)

/** First launch (kit 18): the launch artwork on black, then Google or email. Documents stay on the phone. */
@Composable
internal fun SignInScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var email by remember { mutableStateOf(false) }
    if (email) { EmailScreen(onBack = { email = false }); return }
    // Morning Glacier 18: the page colour, the "dore." logo, the night lake fading in and out, then two buttons.
    val dark = app.smartconvo.ui.Colors.p.dark
    Column(
        Modifier.fillMaxSize().background(app.smartconvo.ui.Bg).statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        app.smartconvo.ui.BrandMark(64f, Modifier.padding(top = 40.dp))
        Text(
            "Ask your documents anything", color = app.smartconvo.ui.TextHi, textAlign = TextAlign.Center,
            style = Type.display.copy(fontSize = 32.sp, lineHeight = 34.sp, letterSpacing = (-0.8).sp), modifier = Modifier.padding(top = 18.dp, start = 28.dp, end = 28.dp),
        )
        Text(
            "Answers come from your own files, with the page they came from.", color = app.smartconvo.ui.Muted,
            fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp, start = 36.dp, end = 36.dp),
        )
        val bg = app.smartconvo.ui.Bg
        Box(Modifier.padding(top = 22.dp).fillMaxWidth().height(270.dp)) {
            Image(painterResource(R.drawable.scene_night), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(0f to bg, 0.16f to Color.Transparent, 0.84f to Color.Transparent, 1f to bg)))
        }
        Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
            val line = app.smartconvo.ui.Line
            Row(
                Modifier.fillMaxWidth().height(54.dp).clip(CircleShape).background(Color.White)
                    .then(if (dark) Modifier else Modifier.border(1.dp, line, CircleShape))
                    .pressable(enabled = !busy, label = "Continue with Google") {
                        scope.work({ busy = it }, { error = it }) {
                            Dore.signInWithGoogle(context)
                            if (!Dore.signedIn.value) error = "Google sign-in didn't finish. Try again."
                        }
                    },
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("G", color = Color(0xFF4285F4), fontWeight = FontWeight.Bold, fontSize = 19.sp)
                Spacer(Modifier.width(12.dp))
                Text("Continue with Google", color = Color(0xFF102338), fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier.fillMaxWidth().height(54.dp).clip(CircleShape).background(if (dark) app.smartconvo.ui.Card else Color.White)
                    .border(1.dp, line, CircleShape).pressable(enabled = !busy) { email = true },
                contentAlignment = Alignment.Center,
            ) { Text("Continue with email", color = app.smartconvo.ui.TextHi, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 17.sp) }
            if (busy) androidx.compose.material3.LinearProgressIndicator(
                Modifier.fillMaxWidth().padding(top = 16.dp).height(3.dp).clip(CircleShape), color = app.smartconvo.ui.Pill, trackColor = app.smartconvo.ui.Card2,
            )
            error?.let { Text(it, color = app.smartconvo.ui.Danger, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp)) }
            Text(
                "By continuing you agree to the Terms and Privacy policy.\nYou can delete your account and data at any time.",
                color = app.smartconvo.ui.Muted, fontSize = 13.sp, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
            )
        }
    }
}

/** Kit 19: Create your account / Sign in with email. The password checklist shows what is still missing. */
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
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 20.dp)) {
        KitTop(if (creating) "Create your account" else "Sign in", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Segmented(listOf("Create account", "Sign in"), if (creating) 0 else 1, { creating = it == 0; error = null; note = null }, Modifier.padding(top = 8.dp))
            Overline("Email")
            KitField(address, { address = it.trim() }, "you@example.com", keyboard = KeyboardOptions(keyboardType = KeyboardType.Email))
            Overline("Password")
            KitField(
                password, { password = it }, if (creating) "At least 10 characters" else "Your password",
                keyboard = KeyboardOptions(keyboardType = KeyboardType.Password),
                visual = if (show) VisualTransformation.None else PasswordVisualTransformation(),
                trailing = { Text(if (show) "Hide" else "Show", color = GoldText, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.pressable { show = !show }) },
            )
            if (creating) {
                val score = Passwords.score(password, address)
                if (password.isNotEmpty()) {
                    Text(listOf("Weak", "Weak", "Fair", "Good", "Strong")[score], color = if (score >= 3) Ok else if (score == 2) GoldText else Danger, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(top = 14.dp))
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        repeat(4) { i -> Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(if (i < score) (if (score >= 3) Ok else if (score == 2) GoldText else Danger) else Card2)) }
                    }
                }
                Column(Modifier.padding(top = 12.dp)) {
                    Passwords.checks(password, address).forEach { (label, ok) ->
                        Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(painterResource(R.drawable.nk_check), null, Modifier.size(16.dp), tint = if (ok) Ok else Muted)
                            Text(label, color = if (ok) Ok else Muted, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 10.dp))
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().padding(top = 16.dp).clip(RoundedCornerShape(16.dp)).background(Tint).padding(16.dp)) {
                    Text("We'll send a link to confirm this email. You can use dore right away, and Community unlocks once it's confirmed.", fontSize = 16.sp, lineHeight = 22.sp, color = TextHi)
                }
            }
            Status(note)
            Status(error, true)
        }
        PillButton(
            if (busy) "One moment" else if (creating) "Create account" else "Sign in", modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            enabled = !busy && validEmail && password.isNotEmpty() && problem == null,
        ) {
            scope.work({ busy = it }, { error = it }) {
                if (creating) Dore.createAccount(address, password) else Dore.signInWithEmail(address, password)
            }
        }
        Text(
            "Forgot password?", color = GoldText, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp).pressable(enabled = !busy) {
                if (!validEmail) { error = "Type your email above first."; creating = false }
                else scope.work({ busy = it }, { error = it }) { Dore.sendPasswordReset(address); note = "A reset link is on its way to ${address.trim()}." }
            }.padding(6.dp),
        )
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
    /** The kit's checklist: each rule and whether the password meets it. */
    fun checks(p: String, email: String): List<Pair<String, Boolean>> {
        val name = email.trim().substringBefore('@').lowercase()
        return listOf(
            "At least 10 characters" to (p.length >= 10),
            "Not a common or leaked password" to (p.isNotEmpty() && p.lowercase() !in COMMON && p.toSet().size > 2),
            "Doesn't contain your email" to (p.isNotEmpty() && !(name.length >= 3 && name in p.lowercase())),
        )
    }
    /** 0..4 for the meter. */
    fun score(p: String, email: String): Int {
        if (problem(p, email) != null) return 1
        val kinds = listOf(p.any { it.isLowerCase() }, p.any { it.isUpperCase() }, p.any { it.isDigit() }, p.any { !it.isLetterOrDigit() }).count { it }
        return when { p.length >= 14 && kinds >= 3 -> 4; p.length >= 12 || kinds >= 3 -> 3; else -> 2 }
    }
}


// ------------------------------------------------------------------ setup after sign-in (kit 20)

/**
 * Kit 20, once per account: photo, name, a @username (checked as you type; shared with community handles), and
 * where files are kept. In beta builds (BuildConfig.BETA_CLOUD_DEFAULT) the cloud choice starts selected and a
 * tester notice is shown; with the flag off, neither is preselected (DPDP).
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
    var cloudInfo by remember { mutableStateOf(false) }
    var check by remember { mutableStateOf<Pair<Boolean, String?>?>(null) }
    val handle = username.trim().removePrefix("@").lowercase()
    val handleOk = Regex("^[a-z0-9_]{3,30}$").matches(handle)
    androidx.compose.runtime.LaunchedEffect(handle) {
        check = null
        if (!handleOk) return@LaunchedEffect
        kotlinx.coroutines.delay(350)
        check = runCatching { Api.usernameAvailable(handle) }.getOrNull()
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(3) { i -> Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(if (i < 2) Pill else Card2)) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Text("Set up your profile", style = Type.title.copy(fontSize = 30.sp, lineHeight = 36.sp), modifier = Modifier.padding(top = 22.dp))
            Row(Modifier.padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(64.dp).clip(CircleShape).background(Tint), contentAlignment = Alignment.Center) {
                    Text(name.trim().take(1).uppercase().ifEmpty { "Photo" }, color = GoldText, fontWeight = FontWeight.Bold, fontSize = if (name.isBlank()) 14.sp else 24.sp)
                }
                Text(
                    if (Dore.isGoogle) "Your Google photo is used." else "Optional. Your Google photo is used if you signed in with Google.",
                    fontSize = 15.sp, color = Muted, modifier = Modifier.padding(start = 14.dp),
                )
            }
            Overline("Your name")
            KitField(name, { name = it.take(60) }, "Your name")
            Overline("Username")
            KitField(
                username, { username = it.lowercase().filter { c -> c.isLetterOrDigit() || c == '_' }.take(30) }, "username", prefix = "@",
                trailing = {
                    when {
                        username.isNotEmpty() && !handleOk -> Text("3 to 30", color = Danger, fontSize = 14.sp)
                        check?.first == true -> Text("✓ available", color = Ok, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        check?.first == false -> Text(check?.second ?: "taken", color = Danger, fontSize = 14.sp)
                    }
                },
            )
            Text("Where should dore keep your files?", fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 20.sp, modifier = Modifier.padding(top = 24.dp))
            Text("Pick one. You can change it any time in Settings.", fontSize = 15.sp, color = Muted, modifier = Modifier.padding(top = 4.dp))
            Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StorageCard("phone", "Keep everything on this phone", "Works offline. Nothing leaves the phone.", R.drawable.nk_phone, keep == "phone", Modifier.weight(1f)) { keep = "phone" }
                StorageCard("cloud", "Use the cloud for better answers", "Backup across phones. Delete it all any time.", R.drawable.nk_cloud, keep == "cloud", Modifier.weight(1f)) { keep = "cloud" }
            }
            Text(
                "What the cloud stores and for how long", color = GoldText, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
                modifier = Modifier.padding(top = 14.dp).pressable { cloudInfo = !cloudInfo }.padding(vertical = 4.dp),
            )
            if (cloudInfo) Text(
                "In this beta nothing is uploaded yet: backup comes in a later update. When it does, the cloud keeps what dore " +
                    "understood about your files (not the files) until you delete it in Settings, or delete your account.",
                fontSize = 14.sp, color = Muted, modifier = Modifier.padding(top = 4.dp),
            )
            if (beta) Text(
                "This is a beta test build. To help dore get better, it records what it understood about your files and " +
                    "how well it answered, never the files or their text. By continuing you agree to this.",
                fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 14.dp),
            )
            Status(error, true)
        }
        PillButton(
            if (busy) "One moment" else "Continue", modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            enabled = !busy && name.isNotBlank() && handleOk && keep != null && check?.first != false,
        ) {
            scope.work({ busy = it }, { error = it }) {
                try { Api.setProfile(name.trim(), handle) } catch (e: ApiError) {
                    // An older server without profiles (404) doesn't stop setup; a taken username does.
                    if (e.code != 404) throw e
                }
                runCatching { Api.editBio("", keep) }
                vm.updateDisplayName(name)
                vm.updateKeepFiles(keep!!)
                Dore.finishSetup()
            }
        }
        Text(
            if (keep == null) "Choose where to keep your files to continue" else "You can change these later in Settings",
            fontSize = 14.sp, color = Muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
        )
    }
}

@Composable
private fun StorageCard(key: String, title: String, sub: String, icon: Int, on: Boolean, modifier: Modifier, onPick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(if (on) Tint else Card)
            .border(if (on) 1.5.dp else 0.5.dp, if (on) GoldText else Line, RoundedCornerShape(18.dp))
            .pressable(label = title, onClick = onPick).padding(14.dp),
    ) {
        Row(Modifier.fillMaxWidth()) {
            Icon(painterResource(icon), null, Modifier.size(24.dp), tint = GoldText)
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(20.dp).clip(CircleShape).border(1.5.dp, if (on) GoldText else Muted, CircleShape), contentAlignment = Alignment.Center) {
                if (on) Box(Modifier.size(10.dp).clip(CircleShape).background(GoldText))
            }
        }
        Text(title, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 21.sp, modifier = Modifier.padding(top = 12.dp))
        Text(sub, fontSize = 14.sp, color = Muted, modifier = Modifier.padding(top = 6.dp))
    }
}

private fun suggestUsername(from: String): String =
    from.substringBefore('@').lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(30).let { if (it.length >= 3) it else "" }
