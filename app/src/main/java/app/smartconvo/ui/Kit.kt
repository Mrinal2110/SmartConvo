package app.smartconvo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.sp

/*
 * Building blocks from Bru's Nocturne kit, shared by every screen so the same thing looks the same
 * everywhere: the page top (back chevron, title, actions), small caps labels, chips, filled fields,
 * toggles, and kit icons. Values follow System/tokens.json.
 */

/** A kit icon (res/drawable/nk_*) as a plain tappable glyph, 44 dp target. */
@Composable
fun KitIconButton(icon: Int, description: String, tint: Color = TextHi, size: Int = 22, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).pressable(label = description, onClick = onClick)
            .semantics { contentDescription = description; role = Role.Button },
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(icon), null, Modifier.size(size.dp), tint = tint) }
}

/**
 * The kit's page top: a back chevron, the title in Inter, then actions on the right. [edge] is the side padding of
 * the page that holds it: the row reaches out to the screen so the back arrow sits at the same spot on every page.
 */
@Composable
fun KitTop(title: String, onBack: (() -> Unit)?, subtitle: String? = null, edge: Dp = 20.dp, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().bleed(edge).padding(horizontal = BAR_INSET).heightIn(min = BAR_HEIGHT),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            BackButton(onBack)
            Spacer(Modifier.width(BAR_GAP))
        } else Spacer(Modifier.width((edge - BAR_INSET).coerceAtLeast(0.dp)))
        Column(Modifier.weight(1f)) {
            Text(title, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 15.ds, lineHeight = 19.ds, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, fontSize = 12.ds, lineHeight = 16.ds, color = Muted, modifier = Modifier.padding(top = 3.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        actions()
    }
}

/** Space between the screen edge and the first or last button of every top bar. */
internal val BAR_INSET = 18.dp
/** Height of every top bar row. */
internal val BAR_HEIGHT = 60.dp
/** Every icon button in the app is a circle this big (Mrinal, 23 Dec), with the same glyph in it. */
internal val BAR_BUTTON = 44.dp
/** The glyph in it. */
internal val BAR_GLYPH = 20.dp
/** Space between the screen edge and the buttons of My Space, Home and Community: as far in as the page. */
internal val PLACE_INSET = 18.dp
/** Space between two circles beside each other. */
internal val BAR_GAP = 12.dp

/**
 * The app's one icon button: a filled circle. Black at the top of a page and for +; [Card2] beside files and posts;
 * see-through over a picture. The plain [KitIconButton] is only for what stands inside a row of text.
 */
@Composable
fun CircleButton(icon: Int, description: String, modifier: Modifier = Modifier, fill: Color = Pill, ink: Color = OnPill, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier.size(BAR_BUTTON).clip(CircleShape).background(fill).pressable(label = description, enabled = enabled, onClick = onClick)
            .semantics { contentDescription = description; role = Role.Button },
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(icon), null, Modifier.size(BAR_GLYPH), tint = ink) }
}

/**
 * Lets a row inside a page with [edge] side padding reach the screen edges, so top bars line up on every page
 * whatever padding the page itself uses.
 */
fun Modifier.bleed(edge: Dp): Modifier = layout { m, c ->
    val e = edge.roundToPx()
    if (!c.hasBoundedWidth || e == 0) {
        val p = m.measure(c); return@layout layout(p.width, p.height) { p.place(0, 0) }
    }
    val p = m.measure(c.copy(minWidth = (c.minWidth + 2 * e), maxWidth = c.maxWidth + 2 * e))
    layout(c.maxWidth, p.height) { p.place(-e, 0) }
}

/** The one back button: same size, glyph, colour and press feel on every page. */
@Composable
fun BackButton(onClick: () -> Unit, fill: Color = Pill, tint: Color = OnPill) = CircleButton(app.smartconvo.R.drawable.nk_back, "Back", fill = fill, ink = tint, onClick = onClick)

/** A round top-bar button for the three places (Search, Profile, Inbox, Chats): one size, one fill, one glyph size. */
@Composable
internal fun PlaceAction(icon: Int, description: String, fill: Color = Pill, ink: Color = OnPill, onClick: () -> Unit) = CircleButton(icon, description, fill = fill, ink = ink, onClick = onClick)

/**
 * The top bar of My Space, dore and Community: [start] on the left, then [extra] buttons, then Search and Profile,
 * always at the same height, size and distance from the screen edge, so nothing jumps when you swipe between places.
 * [edge] is the side padding of the page that holds it.
 */
@Composable
internal fun PlaceTopBar(
    edge: Dp, fill: Color = Pill, ink: Color = OnPill,
    extra: @Composable RowScope.() -> Unit = {}, start: @Composable RowScope.() -> Unit = {},
    /** Which place's things Search looks through: "space", "community" or "all". */
    searchScope: String = "all",
    /** A dot on the profile button (Community: unread inbox, since the inbox lives in the profile). */
    profileDot: Boolean = false,
) {
    val shell = LocalShell.current
    Row(
        Modifier.fillMaxWidth().bleed(edge).padding(horizontal = PLACE_INSET).height(BAR_HEIGHT),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        start()
        Spacer(Modifier.weight(1f))
        extra()
        PlaceAction(app.smartconvo.R.drawable.nk_search, "Search", fill, ink) { if (searchScope == "all") shell.onSearch() else shell.onSearchIn(searchScope) }
        Spacer(Modifier.width(BAR_GAP))
        Box {
            PlaceAction(app.smartconvo.R.drawable.nk_person, if (profileDot) "Profile and settings, new in your inbox" else "Profile and settings", fill, ink) { shell.onProfile() }
            if (profileDot) Box(Modifier.align(Alignment.TopEnd).size(12.dp).clip(CircleShape).background(Bg).padding(2.dp).clip(CircleShape).background(Gold))
        }
    }
}

/** The heading over a group, in plain sentence case with the same space above each one (visual rules, 22 Dec). */
@Composable
fun Overline(text: String, modifier: Modifier = Modifier, color: Color = TextHi) {
    Text(text, fontWeight = FontWeight.SemiBold, fontSize = 14.ds, lineHeight = 20.ds, color = color, modifier = modifier.padding(top = 28.dp, bottom = 8.dp))
}

/** One rounded chip: amber when chosen, the raised card colour otherwise. */
@Composable
fun KitChip(label: String, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.height(40.dp).clip(RoundedCornerShape(12.dp)).background(if (on) Pill else Card2)
            .pressable(onClick = onClick).semantics { role = Role.Tab; selected = on }.padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, fontSize = 15.sp, fontFamily = Serif, fontWeight = FontWeight.SemiBold, color = if (on) OnPill else TextHi, maxLines = 1) }
}

/** A row of chips that scrolls sideways when it doesn't fit. */
@Composable
fun KitChips(labels: List<String>, selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    Row(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { i, l -> KitChip(l, i == selected) { onSelect(i) } }
    }
}

/** Text tabs, left aligned, with an ink underline under the chosen one. */
@Composable
fun KitTabs(labels: List<String>, selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            labels.forEachIndexed { i, l ->
                val on = i == selected
                Column(Modifier.width(androidx.compose.foundation.layout.IntrinsicSize.Max).pressable { onSelect(i) }.semantics { role = Role.Tab; this.selected = on }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(l, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = if (on) TextHi else Muted, modifier = Modifier.padding(vertical = 10.dp))
                    Box(Modifier.height(2.5.dp).fillMaxWidth().clip(CircleShape).background(if (on) TextHi else Color.Transparent))
                }
            }
        }
    }
}

/** A filled field on the raised card colour, 14 dp corners; [hint] shows while it is empty. [labelled]: its name already stands above it, so the box stays empty. */
@Composable
fun KitField(
    value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, minLines: Int = 1,
    singleLine: Boolean = minLines == 1, enabled: Boolean = true, keyboard: KeyboardOptions = KeyboardOptions.Default,
    prefix: String? = null, trailing: @Composable (() -> Unit)? = null,
    visual: androidx.compose.ui.text.input.VisualTransformation = androidx.compose.ui.text.input.VisualTransformation.None, labelled: Boolean = false,
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(14.dp)).background(Card)
            .border(0.5.dp, Line, RoundedCornerShape(14.dp)).padding(horizontal = 16.dp, vertical = if (value.isEmpty() || labelled) 14.dp else 7.dp),
        verticalAlignment = if (minLines > 1) Alignment.Top else Alignment.CenterVertically,
    ) {
        if (prefix != null) Text(prefix, fontSize = 16.sp, color = Muted)
        Column(Modifier.weight(1f)) {
            // Once something is typed the hint moves up as a small label, so the field never loses its name.
            if (value.isNotEmpty() && !labelled) Text(hint, fontSize = 12.sp, lineHeight = 14.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box {
                if (value.isEmpty() && !labelled) Text(hint, fontSize = 16.sp, color = Muted)
                BasicTextField(
                    value, onChange, Modifier.fillMaxWidth().semantics { contentDescription = hint }, enabled = enabled, singleLine = singleLine, minLines = minLines,
                    textStyle = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, color = TextHi, fontFamily = Sans),
                    cursorBrush = SolidColor(GoldText), keyboardOptions = keyboard, visualTransformation = visual,
                )
            }
        }
        if (trailing != null) { Spacer(Modifier.width(8.dp)); trailing() }
    }
}

/** A label with a switch on the right, in the kit's amber. */
@Composable
fun KitToggle(title: String, on: Boolean, subtitle: String? = null, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().pressable { onChange(!on) }.semantics(mergeDescendants = true) { role = Role.Switch }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp)
            if (subtitle != null) Text(subtitle, fontSize = 13.sp, color = Muted)
        }
        Spacer(Modifier.width(12.dp))
        KitSwitch(on, onChange = onChange)
    }
}

/** A quiet secondary button: raised card colour, ink label (the amber fill stays for the one main action). */
@Composable
fun QuietButton(text: String, modifier: Modifier = Modifier, icon: Int? = null, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        modifier.height(46.dp).clip(RoundedCornerShape(14.dp)).background(Card2).pressable(enabled = enabled, onClick = onClick).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) { Icon(painterResource(icon), null, Modifier.size(18.dp), tint = if (enabled) TextHi else Muted); Spacer(Modifier.width(8.dp)) }
        Text(text, fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = if (enabled) TextHi else Muted, maxLines = 1)
    }
}

/** Every switch: blue when on (one of the few places with color, 22 Dec), grey when off. 38 by 23, as the design draws it. */
@Composable
internal fun KitSwitch(on: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    val at by animateFloatAsState(if (on) 1f else 0f, tween(if (LocalReduceMotion.current) 0 else 220), label = "switch")
    Box(
        modifier.toggleable(on, role = Role.Switch, onValueChange = onChange).size(38.dp, 23.dp).clip(CircleShape).background(lerp(Tint, Gold, at)),
        contentAlignment = Alignment.CenterStart,
    ) { Box(Modifier.offset { IntOffset((3.dp + 15.dp * at).roundToPx(), 0) }.size(17.dp).background(Color.White, CircleShape)) }
}

/** A hairline between rows. */
@Composable
fun Hairline(modifier: Modifier = Modifier) { Box(modifier.fillMaxWidth().height(0.5.dp).background(Line)) }

/** A kit icon (res/drawable/nk_*) as an ImageVector, for places that take one. */
@Composable
fun kit(id: Int): androidx.compose.ui.graphics.vector.ImageVector = androidx.compose.ui.graphics.vector.ImageVector.vectorResource(id)
