package app.smartconvo.communities

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.smartconvo.ui.ds
import app.smartconvo.ui.AppViewModel
import app.smartconvo.ui.Card2
import app.smartconvo.ui.Danger
import app.smartconvo.ui.GoldText
import app.smartconvo.ui.Muted
import app.smartconvo.ui.PillButton
import app.smartconvo.ui.TextHi
import app.smartconvo.ui.Type
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.Icon
import app.smartconvo.R
import app.smartconvo.ui.KitField
import app.smartconvo.ui.KitTop
import app.smartconvo.ui.Line
import app.smartconvo.ui.Ok
import app.smartconvo.ui.Overline
import app.smartconvo.ui.Pill
import app.smartconvo.ui.Serif
import app.smartconvo.ui.Tint
import app.smartconvo.ui.pressable
import kotlinx.coroutines.launch
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion

// ------------------------------------------------------------------ sign in (kit 18)

/** First launch: the dore name, two lines, and Continue with Google. Documents stay on the phone. */
@Composable
internal fun SignInScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var email by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf<String?>(null) } // the Terms or the Privacy policy, open over this page
    var second by remember { mutableStateOf("") } // what is open over it, kept while it slides away
    if (email) second = "" else reading?.let { second = it }
    fun back() { email = false; reading = null }
    app.smartconvo.ui.Steps(if (email || reading != null) 1 else 0, onBack = ::back) { step ->
    if (step == 1) {
        if (second.isEmpty()) EmailScreen(onBack = ::back) else Box(Modifier.fillMaxSize().statusBarsPadding()) { LegalPage(second) { back() } }
        return@Steps
    }
    val dark = app.smartconvo.ui.Colors.p.dark
    // Words only for now (round 4): the name, two lines, and Google at the foot. On a short phone it scrolls.
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().background(app.smartconvo.ui.Bg).statusBarsPadding().navigationBarsPadding()) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(horizontal = 22.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Spacer(Modifier.height(24.dp))
        Column {
            app.smartconvo.ui.BrandMark(40f)
            Text(
                "Your files can\nhave fun too.", fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 32.ds, lineHeight = 35.ds, letterSpacing = (-0.03).em, color = TextHi,
                modifier = Modifier.padding(top = 18.dp),
            )
            Text("Keep your files in one place. Post the ones you want to share.", fontSize = 16.ds, lineHeight = 23.ds, color = app.smartconvo.ui.Muted, modifier = Modifier.padding(top = 14.dp, end = 24.dp))
        }
        Column(Modifier.padding(top = 32.dp, bottom = 12.dp)) {
            val line = app.smartconvo.ui.Line
            Row(
                Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(18.dp)).background(Color.White)
                    .then(if (dark) Modifier else Modifier.border(1.dp, line, RoundedCornerShape(18.dp)))
                    .pressable(enabled = !busy, label = "Continue with Google") {
                        scope.work({ busy = it }, { error = it }) {
                            Dore.signInWithGoogle(context)
                            if (!Dore.signedIn.value) error = "Google sign-in didn't finish. Try again."
                        }
                    },
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
            ) {
                androidx.compose.foundation.Image(painterResource(R.drawable.google_g), null, Modifier.size(19.dp))
                Spacer(Modifier.width(10.dp))
                Text("Continue with Google", color = Color(0xFF0A0A0A), fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 16.ds)
            }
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
                    append(".")
                },
                color = app.smartconvo.ui.Muted, fontSize = 13.ds, lineHeight = 19.ds,
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            )
            // New people come in with Google only. Someone who made an email account earlier still gets to their things.
            Text(
                "I signed up with email before", color = app.smartconvo.ui.Muted, fontSize = 13.ds,
                modifier = Modifier.fillMaxWidth().pressable(enabled = !busy) { email = true }.padding(vertical = 12.dp),
            )
        }
    }
    }
    }
}

/** For accounts made with an email before Google became the only way in: sign in or reset the password. Makes no new ones. */
@Composable
private fun EmailScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var address by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    val validEmail = EMAIL.matches(address.trim())
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 20.dp)) {
        KitTop("Sign in with email", onBack)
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
                    "This is for accounts made with an email earlier. New here? Go back and continue with Google.",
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
            scope.work({ busy = it }, { error = it }) { Dore.signInWithEmail(address, password) }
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


// ------------------------------------------------------------------ setup after sign-in (kit 20)

/**
 * Check your details (round 4), once per account: what Google gave is filled in, and only the rest is asked. It takes the
 * place of the old profile page and of the form on Home. Hashtags come right after.
 */
@Composable
internal fun SetupScreen(vm: AppViewModel) {
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()
    var have by remember { mutableStateOf<app.smartconvo.ui.FeedDetails?>(null) }
    var values by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var username by remember { mutableStateOf(suggestUsername(Dore.displayName ?: Dore.email.orEmpty())) }
    var wrong by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var tries by remember { mutableStateOf(0) }
    var free by remember { mutableStateOf<Pair<Boolean, String?>?>(null) }
    val handle = username.trim().removePrefix("@").lowercase()
    val handleOk = Regex("^[a-z0-9_]{3,30}$").matches(handle)
    androidx.compose.runtime.LaunchedEffect(handle) {
        free = null
        if (!handleOk) return@LaunchedEffect
        kotlinx.coroutines.delay(350)
        free = try { Api.usernameAvailable(handle) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
    }
    androidx.compose.runtime.LaunchedEffect(tries) {
        error = null
        try {
            val d = Api.details()
            have = d
            val (first, last) = (vm.displayName.ifEmpty { Dore.displayName.orEmpty() }).trim().let { it.substringBefore(' ') to it.substringAfter(' ', "").trim() }
            values = d.values + mapOf("first_name" to d.values["first_name"].orEmpty().ifEmpty { first }, "last_name" to d.values["last_name"].orEmpty().ifEmpty { last }) + values
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { error = "Can't reach dore right now. Check your connection." }
    }
    fun set(k: String, v: String) { values = values + (k to v); wrong = wrong - k; error = null }
    val d = have
    @Composable fun box(k: String, name: String, modifier: Modifier = Modifier, note: String? = null, field: @Composable () -> Unit) = Column(modifier) {
        Text(androidx.compose.ui.text.buildAnnotatedString {
            append(name.substringBefore(" ("))
            if ("(" in name) { pushStyle(androidx.compose.ui.text.SpanStyle(color = Muted, fontWeight = FontWeight.Normal)); append(" (" + name.substringAfter("(")); pop() }
        }, fontSize = 13.ds, fontWeight = FontWeight.SemiBold, color = TextHi, modifier = Modifier.padding(bottom = 6.dp))
        field()
        wrong[k]?.let { Text(it, fontSize = 13.ds, color = Danger, modifier = Modifier.padding(top = 5.dp).semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }) }
            ?: note?.let { Text(it, fontSize = 13.ds, color = Muted, modifier = Modifier.padding(top = 5.dp)) }
    }
    val words = KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Words)
    @Composable fun text(k: String, hint: String, most: Int = 40, keyboard: KeyboardOptions = words) = KitField(values[k].orEmpty(), { set(k, it.take(most)) }, hint, keyboard = keyboard, labelled = true)
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 20.dp)) {
        Column(Modifier.weight(1f).verticalScroll(scroll)) {
            Text("Check your details", style = Type.title.copy(fontSize = 27.ds, lineHeight = 33.ds), modifier = Modifier.padding(top = 40.dp))
            Text("You do this once. Then you pick your hashtags.", fontSize = 15.ds, lineHeight = 21.ds, color = Muted, modifier = Modifier.padding(top = 6.dp))
            if (d == null) { if (error == null) Spinner() }
            else {
                Row(Modifier.padding(top = 24.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (Dore.isGoogle) { androidx.compose.foundation.Image(painterResource(R.drawable.google_g), null, Modifier.size(18.dp)); Spacer(Modifier.width(10.dp)) }
                    Text(if (Dore.isGoogle) "From Google" else "Your name", fontSize = 16.ds, fontWeight = FontWeight.SemiBold, color = TextHi)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    box("first_name", "First name", Modifier.weight(1f)) { text("first_name", "First name") }
                    box("last_name", "Last name", Modifier.weight(1f)) { text("last_name", "Last name") }
                }
                values["email"].orEmpty().ifEmpty { Dore.email.orEmpty() }.takeIf { it.isNotEmpty() }?.let { mail ->
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(mail, fontSize = 14.5.ds, fontWeight = FontWeight.Medium, color = TextHi, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text("Not shown to others", fontSize = 13.ds, color = Muted, modifier = Modifier.padding(start = 10.dp))
                    }
                }
                Text("Add the rest", fontSize = 16.ds, fontWeight = FontWeight.SemiBold, color = TextHi, modifier = Modifier.padding(top = 26.dp, bottom = 14.dp))
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    val taken = if (username.isNotEmpty() && !handleOk) "Use 3 to 30 small letters, numbers or _" else free?.takeIf { !it.first }?.let { it.second?.replaceFirstChar(Char::uppercase) ?: "This one is taken" }
                    box("username", "Username", note = taken ?: if (free?.first == true) "This one is free. Others see it." else "Others see this one.") {
                        KitField(username, { username = it.lowercase().filter { c -> c in 'a'..'z' || c in '0'..'9' || c == '_' }.take(30); wrong = wrong - "username" }, "Username", prefix = "@", labelled = true)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        box("country", "Country", Modifier.weight(1f)) { app.smartconvo.ui.Choice("Country", values["country"].orEmpty(), app.smartconvo.ui.COUNTRIES, labelled = true) { if (it != values["country"]) set("state", ""); set("country", it) } }
                        box("state", "State", Modifier.weight(1f)) {
                            if (values["country"] == app.smartconvo.ui.INDIA) app.smartconvo.ui.Choice("State", values["state"].orEmpty(), d.states, labelled = true) { set("state", it) } else text("state", "State")
                        }
                    }
                    box("city", "City") { text("city", "City") }
                    box("mobile", "Mobile (optional)", note = "Not shown to others.") { text("mobile", "Mobile", 20, KeyboardOptions(keyboardType = KeyboardType.Phone)) }
                }
            }
            Status(error, true)
            Spacer(Modifier.height(20.dp))
        }
        if (d == null) { if (error != null) PillButton("Try again", modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp), visual = 52.dp) { tries++ } }
        else PillButton("Save and pick hashtags", modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp), visual = 52.dp, enabled = !busy, busy = busy) {
            wrong = app.smartconvo.ui.detailProblems(values, app.smartconvo.ui.DETAILS) + when {
                !handleOk -> mapOf("username" to "Use 3 to 30 small letters, numbers or _")
                free?.first == false -> mapOf("username" to (free?.second?.replaceFirstChar(Char::uppercase) ?: "This one is taken"))
                else -> emptyMap()
            }
            if (wrong.isNotEmpty()) { scope.launch { scroll.animateScrollTo(if (wrong.keys.any { it.endsWith("_name") }) 0 else scroll.maxValue) }; return@PillButton }
            scope.work({ busy = it }, { error = it }) {
                val name = "${values["first_name"].orEmpty().trim()} ${values["last_name"].orEmpty().trim()}"
                try { Api.setProfile(name, handle) } catch (e: ApiError) {
                    if (e.code == 409) { wrong = mapOf("username" to (e.message ?: "This one is taken")); return@work }
                    throw e
                }
                try { Api.saveDetails(app.smartconvo.ui.DETAILS.associateWith { values[it].orEmpty().trim() }) } catch (e: app.smartconvo.ui.DetailsProblem) { wrong = e.fields; return@work }
                runCatching { Api.editBio("", "phone") }
                app.smartconvo.ui.PlanGate.details = true
                vm.updateDisplayName(name)
                vm.updateKeepFiles("phone")
                Dore.finishSetup()
            }
        }
    }
}

private fun suggestUsername(from: String): String =
    from.substringBefore('@').lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(30).let { if (it.length >= 3) it else "" }
