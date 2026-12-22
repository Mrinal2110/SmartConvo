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
    var reading by remember { mutableStateOf<String?>(null) } // the Terms or the Privacy policy, open over this page
    if (email) { EmailScreen(onBack = { email = false }); return }
    reading?.let { name -> androidx.activity.compose.BackHandler { reading = null }; Box(Modifier.fillMaxSize().background(app.smartconvo.ui.Bg).statusBarsPadding()) { LegalPage(name) { reading = null } }; return }
    // Morning Glacier 18: the page colour, the "dore." logo, the night lake fading in and out, then two buttons.
    val dark = app.smartconvo.ui.Colors.p.dark
    Column(
        Modifier.fillMaxSize().background(app.smartconvo.ui.Bg).statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        app.smartconvo.ui.BrandMark(64f, Modifier.padding(top = 40.dp))
        // The headline and its line were dropped (Master, 19 Dec): the first slide already says "Ask your files anything".
        // The welcome guide's four slides, where the picture was (handoff 19 Dec); setup then goes straight to hashtags.
        app.smartconvo.ui.WelcomeSlides(Modifier.padding(top = 28.dp).fillMaxWidth().height(380.dp))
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
                Text("Continue with Google", color = Color(0xFF0A0A0A), fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 17.sp)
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
                androidx.compose.ui.text.buildAnnotatedString {
                    fun link(label: String, name: String) {
                        pushLink(androidx.compose.ui.text.LinkAnnotation.Clickable(name, androidx.compose.ui.text.TextLinkStyles(androidx.compose.ui.text.SpanStyle(textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline))) { reading = name })
                        append(label); pop()
                    }
                    append("By continuing you agree to the "); link("Terms", "terms"); append(" and "); link("Privacy policy", "privacy")
                    append(".\nYou can delete your account and data at any time.")
                },
                color = app.smartconvo.ui.Muted, fontSize = 13.sp, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
            )
        }
    }
}

/**
 * Continue with email (kit 19): one screen for everyone, no separate "create account". An address that already has
 * an account signs in; a new one gets an account and a confirmation link straight away. dore can be used at once,
 * and Community unlocks once the address is confirmed.
 */
@Composable
private fun EmailScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var address by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    androidx.activity.compose.BackHandler(onBack = onBack)
    val validEmail = EMAIL.matches(address.trim())
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 20.dp)) {
        KitTop("Continue with email", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Overline("Email")
            KitField(address, { address = it.trim(); error = null }, "you@example.com", keyboard = KeyboardOptions(keyboardType = KeyboardType.Email))
            Overline("Password")
            KitField(
                password, { password = it; error = null }, "Your password",
                keyboard = KeyboardOptions(keyboardType = KeyboardType.Password),
                visual = if (show) VisualTransformation.None else PasswordVisualTransformation(),
                trailing = { Text(if (show) "Hide" else "Show", color = GoldText, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.pressable { show = !show }) },
            )
            Box(Modifier.fillMaxWidth().padding(top = 16.dp).clip(RoundedCornerShape(16.dp)).background(Tint).padding(16.dp)) {
                Text(
                    "Already use dore? Sign in with your password. New here? Choose a password of at least 10 characters " +
                        "and we'll email you a link to confirm the address. You can use dore right away.",
                    fontSize = 15.sp, lineHeight = 21.sp, color = TextHi,
                )
            }
            Status(note)
            Status(error, true)
        }
        PillButton(
            if (busy) "One moment" else "Continue", modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            enabled = !busy && validEmail && password.isNotEmpty(),
        ) {
            scope.work({ busy = it }, { error = it }) { Dore.continueWithEmail(address, password, Passwords.problem(password, address)) }
        }
        Text(
            "Forgot password?", color = GoldText, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp).pressable(enabled = !busy) {
                if (!validEmail) error = "Type your email above first."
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
 * a plain statement that files stay on the phone (0.9.3 has no cloud copy, so there is no choice to make).
 */
@Composable
internal fun SetupScreen(vm: AppViewModel) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(vm.displayName.ifEmpty { Dore.displayName.orEmpty() }) }
    var username by remember { mutableStateOf(suggestUsername(Dore.displayName ?: Dore.email.orEmpty())) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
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
                    Text(if (name.isBlank()) "Photo" else initials(name), color = GoldText, fontWeight = FontWeight.Bold, fontSize = if (name.isBlank()) 14.sp else 20.sp, maxLines = 1)
                }
                Text(
                    "You can add a photo later in your profile.",
                    fontSize = 15.sp, color = Muted, modifier = Modifier.padding(start = 14.dp),
                )
            }
            Overline("Your name")
            KitField(name, { name = it.take(60) }, "Your name")
            Text("Others see this name.", fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 6.dp))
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
            // 0.9.3: files stay on the phone; there is no cloud copy, so there is nothing to choose here.
            Row(
                Modifier.fillMaxWidth().padding(top = 24.dp).clip(RoundedCornerShape(18.dp)).background(Tint).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.nk_phone), null, Modifier.size(24.dp), tint = GoldText)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("Your files never leave your phone", fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text(
                        "dore reads and answers on this phone, offline. Your files and chats are never uploaded.",
                        fontSize = 14.sp, color = Muted, lineHeight = 20.sp, modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            Text(
                "What does go to dore: your account and profile, what you upload or ask in Community, answers you choose to " +
                    "report, and usage stats if you turn them on.",
                fontSize = 13.sp, color = Muted, lineHeight = 18.sp, modifier = Modifier.padding(top = 12.dp),
            )
            Status(error, true)
        }
        PillButton(
            if (busy) "One moment" else "Continue", modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            enabled = !busy && name.isNotBlank() && handleOk && check?.first != false,
        ) {
            scope.work({ busy = it }, { error = it }) {
                try { Api.setProfile(name.trim(), handle) } catch (e: ApiError) {
                    // An older server without profiles (404) doesn't stop setup; a taken username does.
                    if (e.code != 404) throw e
                }
                runCatching { Api.editBio("", "phone") }
                vm.updateDisplayName(name)
                vm.updateKeepFiles("phone")
                Dore.finishSetup()
            }
        }
        Text(
            "You can change your name later in Profile",
            fontSize = 14.sp, color = Muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
        )
    }
}

private fun suggestUsername(from: String): String =
    from.substringBefore('@').lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(30).let { if (it.length >= 3) it else "" }
