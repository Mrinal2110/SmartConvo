package com.folenzo.app.communities

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.folenzo.app.ui.Bg
import com.folenzo.app.ui.Brand
import com.folenzo.app.ui.Choice
import com.folenzo.app.ui.Danger
import com.folenzo.app.ui.KitField
import com.folenzo.app.ui.LaunchHold
import com.folenzo.app.ui.Muted
import com.folenzo.app.ui.OnPill
import com.folenzo.app.ui.Pill
import com.folenzo.app.ui.PillButton
import com.folenzo.app.ui.QuietButton
import com.folenzo.app.ui.Steps
import com.folenzo.app.ui.TextHi
import com.folenzo.app.ui.Type
import com.folenzo.app.ui.ds
import java.time.LocalDate
import java.time.Month
import java.time.Period
import java.time.format.TextStyle
import java.util.Locale

/*
 * Who may use the app and what they agree to (Bru, 25 Dec: 18 and over, US rules first). The birth date is asked before
 * Google sign-in, so nothing about somebody younger ever reaches the server. The page doesn't say which age is needed, and
 * the phone remembers the answer: another date a minute later doesn't open it. The date itself is not kept anywhere.
 */

internal const val ADULT = 18

/** The date in the three boxes, or null while it isn't a real one. */
internal fun birthDate(month: Int, day: String, year: String, today: LocalDate = LocalDate.now()): LocalDate? =
    runCatching { LocalDate.of(year.toInt(), month, day.toInt()) }.getOrNull()?.takeIf { it <= today && it.year >= today.year - 120 }

internal fun oldEnough(born: LocalDate, today: LocalDate = LocalDate.now()): Boolean = Period.between(born, today).years >= ADULT

/** What this phone knows about the age and the agreement. */
internal object Agreed {
    private const val WAIT_MS = 30L * 24 * 60 * 60 * 1000 // how long a "too young" stays: long enough that trying again is no use

    /** "Too young" was the answer on this phone. */
    var refused by mutableStateOf(false); private set
    /** 18 or over was the answer on this phone. */
    var adult by mutableStateOf(false); private set
    /** The account that agreed, as far as this phone knows. */
    var account by mutableStateOf<String?>(null); private set
    /** The server closed this account for its age: it can only be deleted. */
    var locked by mutableStateOf(false); private set
    /** The box on the sign-in page was ticked: sent as soon as the account is there. */
    var ticked by mutableStateOf(false)
    private var prefs: SharedPreferences? = null

    fun use(context: Context) {
        val p = context.applicationContext.getSharedPreferences("folenzo_agreed", Context.MODE_PRIVATE)
        prefs = p
        refused = System.currentTimeMillis() - p.getLong("refused_at", 0) in 0 until WAIT_MS
        adult = p.getBoolean("adult", false)
        account = p.getString("account", null)
    }

    fun answered(oldEnough: Boolean) {
        if (oldEnough) { adult = true; prefs?.edit()?.putBoolean("adult", true)?.apply() }
        else { refused = true; prefs?.edit()?.putLong("refused_at", System.currentTimeMillis())?.apply() }
    }

    /** Says it to the server. True once it is on record there. */
    suspend fun send(uid: String, adult: Boolean, terms: Boolean): Boolean {
        val (agreed, tooYoung) = Api.agree(adult, terms)
        locked = tooYoung
        if (agreed) keep(uid)
        ticked = false
        return agreed
    }

    /** What the server already has for this account. */
    suspend fun ask(uid: String) { val (agreed, tooYoung) = Api.agreed(); locked = tooYoung; if (agreed) keep(uid) }

    private fun keep(uid: String) { account = uid; prefs?.edit()?.putString("account", uid)?.apply() }

    /** The server says this account hasn't agreed yet, or it signed out. */
    fun forget() { account = null; locked = false; prefs?.edit()?.remove("account")?.apply() }
}

/** Before sign-in: the age, then [signIn]. */
@Composable
internal fun AgeFirst(signIn: @Composable () -> Unit) {
    when {
        Agreed.refused -> TooYoungScreen()
        !Agreed.adult -> AgeScreen { Agreed.answered(it) }
        else -> signIn()
    }
}

/** Signed in: opens [content] once this account agreed. Somebody who signed in before 25 Dec is asked here, once. */
@Composable
internal fun AgreeFirst(uid: String, content: @Composable () -> Unit) {
    if (Agreed.account == uid) { content(); return }
    val scope = rememberCoroutineScope()
    var asking by remember(uid) { mutableStateOf(true) }
    var error by remember(uid) { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(uid) {
        try {
            if (Agreed.ticked) Agreed.send(uid, adult = true, terms = true) else Agreed.ask(uid)
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) {
            error = "Can't reach ${Brand.name} right now. Check your connection and try again."
        }
        asking = false
    }
    when {
        asking -> LaunchHold()
        Agreed.locked -> LockedScreen()
        !Agreed.adult -> AgeScreen(busy, error) { ok ->
            if (ok) Agreed.answered(true) else scope.work({ busy = it }, { error = it }) { Agreed.send(uid, adult = false, terms = false) }
        }
        else -> AgreeScreen(busy, error) { scope.work({ busy = it }, { error = it }) { Agreed.send(uid, adult = true, terms = true) } }
    }
}

@Composable
private fun Page(title: String, text: String?, foot: @Composable () -> Unit, body: @Composable () -> Unit = {}) =
    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 20.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Text(title, style = Type.title.copy(fontSize = 22.ds, lineHeight = 27.ds), modifier = Modifier.padding(top = 40.dp))
            if (text != null) Text(text, fontSize = 14.ds, lineHeight = 20.ds, color = Muted, modifier = Modifier.padding(top = 6.dp))
            body()
            Spacer(Modifier.height(20.dp))
        }
        foot()
    }

/** "When were you born?" [onAnswer] hears whether that makes 18. The date goes no further than this page. */
@Composable
internal fun AgeScreen(busy: Boolean = false, error: String? = null, onAnswer: (Boolean) -> Unit) {
    var month by remember { mutableStateOf(0) }
    var day by remember { mutableStateOf("") }
    var year by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    val months = remember { Month.entries.map { it.getDisplayName(TextStyle.FULL, Locale.ENGLISH) } }
    val number = KeyboardOptions(keyboardType = KeyboardType.Number)
    @Composable fun box(name: String, modifier: Modifier, field: @Composable () -> Unit) = Column(modifier) {
        Text(name, fontSize = 13.ds, fontWeight = FontWeight.SemiBold, color = TextHi, modifier = Modifier.padding(bottom = 6.dp)); field()
    }
    Page("When were you born?", "We check your age and don't keep this date.", foot = {
        PillButton("Continue", modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp), visual = 52.dp, enabled = !busy && month > 0 && day.isNotEmpty() && year.isNotEmpty(), busy = busy) {
            val born = birthDate(month, day, year)
            wrong = born == null
            if (born != null) onAnswer(oldEnough(born))
        }
    }) {
        Row(Modifier.padding(top = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            box("Month", Modifier.weight(1.5f)) { Choice("Month", if (month > 0) months[month - 1] else "", months, labelled = true) { month = months.indexOf(it) + 1; wrong = false } }
            box("Day", Modifier.weight(0.8f)) { KitField(day, { day = it.filter(Char::isDigit).take(2); wrong = false }, "Day", keyboard = number, labelled = true) }
            box("Year", Modifier.weight(1f)) { KitField(year, { year = it.filter(Char::isDigit).take(4); wrong = false }, "Year", keyboard = number, labelled = true) }
        }
        val say = if (wrong) "Check this date. Write the year with four numbers." else error
        say?.let { Text(it, fontSize = 13.ds, color = Danger, modifier = Modifier.padding(top = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }) }
    }
}

/** Too young, before any account. */
@Composable
internal fun TooYoungScreen() {
    val context = LocalContext.current
    Page("You can't join ${Brand.name} yet", "Thanks for your interest. We can't open an account for you right now.", foot = {
        PillButton("Close", modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp), visual = 52.dp) { (context as? android.app.Activity)?.finish() }
    })
}

/** Too young, with an account from before: it can only be deleted. */
@Composable
private fun LockedScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Page("You can't use ${Brand.name} yet", "We closed your account and nobody can see it. Delete it to remove everything we have about you. Your files on this phone stay until you remove the app.", foot = {
        Status(error, true)
        PillButton("Delete my account", modifier = Modifier.fillMaxWidth().padding(top = 12.dp), visual = 52.dp, enabled = !busy, busy = busy) {
            scope.work({ busy = it }, { error = it }) { CommunitiesEntry.deleteAccount(context) }
        }
        Box(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp), contentAlignment = Alignment.Center) { QuietButton("Sign out") { scope.work({ busy = it }, { error = it }) { CommunitiesEntry.signOut(context) } } }
    })
}

/** For an account from before 25 Dec: the box, once. */
@Composable
internal fun AgreeScreen(busy: Boolean, error: String?, onAgree: () -> Unit) {
    var on by rememberSaveable { mutableStateOf(false) }
    var asked by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf<String?>(null) }
    var last by remember { mutableStateOf("terms") }
    reading?.let { last = it }
    Steps(if (reading != null) 1 else 0, onBack = { reading = null }) { step ->
        if (step == 1) { Box(Modifier.fillMaxSize().statusBarsPadding()) { LegalPage(last) { reading = null } }; return@Steps }
        Page("Before you go on", "Our Terms and Privacy policy are new. Please read them and tick the box.", foot = {
            Status(error, true)
            PillButton("Continue", modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp), visual = 52.dp, enabled = !busy, busy = busy) { if (on) onAgree() else asked = true }
        }) { AgreeBox(on, asked, { on = it; asked = false }, Modifier.padding(top = 20.dp)) { reading = it } }
    }
}

/** The box that starts empty. [asked]: somebody went on without it. [onRead] opens "terms" or "privacy". */
@Composable
internal fun AgreeBox(on: Boolean, asked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, onRead: (String) -> Unit) = Column(modifier.fillMaxWidth()) {
    val said = "I agree to the Terms and have read the Privacy policy."
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(on, onChange, Modifier.offset(x = (-14).dp).semantics { contentDescription = said }, colors = CheckboxDefaults.colors(checkedColor = Pill, checkmarkColor = OnPill, uncheckedColor = if (asked) Danger else TextHi))
        Text(buildAnnotatedString {
            fun link(label: String, name: String) {
                pushLink(LinkAnnotation.Clickable(name, TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline, fontWeight = FontWeight.SemiBold))) { onRead(name) })
                append(label); pop()
            }
            append("I agree to the "); link("Terms", "terms"); append(" and have read the "); link("Privacy policy", "privacy"); append(".")
        }, fontSize = 14.ds, lineHeight = 20.ds, color = TextHi, modifier = Modifier.weight(1f).offset(x = (-10).dp))
    }
    if (asked) Text("Tick the box to go on.", fontSize = 13.ds, color = Danger, modifier = Modifier.padding(top = 2.dp).semantics { liveRegion = LiveRegionMode.Polite })
}
