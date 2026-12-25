package com.folenzo.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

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
fun KitTop(title: String, onBack: (() -> Unit)?, subtitle: String? = null, edge: Dp = 20.dp, line: Boolean = true, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().bleed(edge).barLine(line).padding(horizontal = BAR_INSET).heightIn(min = BAR_HEIGHT),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            // Its arrow, not its circle, stands level with the page.
            BackButton(onBack, Modifier.offset(x = (-10).dp))
            Spacer(Modifier.width(BAR_GAP - 10.dp))
        } else Spacer(Modifier.width((edge - BAR_INSET).coerceAtLeast(0.dp)))
        Column(Modifier.weight(1f)) {
            Text(title, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = if (subtitle == null) 22.ds else 15.ds, lineHeight = if (subtitle == null) 27.ds else 18.ds, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
 * The app's one icon button: a circle. Filled for the one main thing (+, #, Send); page colour with a thin edge at the top
 * of a page ([BarButton]); no fill beside files and posts ([MoreButton]); see-through over a picture. The plain [KitIconButton] is only for what stands inside a row of text.
 */
@Composable
fun CircleButton(icon: Int, description: String, modifier: Modifier = Modifier, fill: Color = Pill, ink: Color = OnPill, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier.size(BAR_BUTTON).clip(CircleShape).background(fill).then(if (fill == Bg) Modifier.border(1.dp, Line, CircleShape) else Modifier).pressable(label = description, enabled = enabled, onClick = onClick)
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

/** A button in a bar at the top of a page. */
@Composable
fun BarButton(icon: Int, description: String, modifier: Modifier = Modifier, onClick: () -> Unit) = CircleButton(icon, description, modifier, fill = Bg, ink = TextHi, onClick = onClick)

/** The quiet one beside a file or a post, and the ✕ of a panel. */
@Composable
fun MoreButton(icon: Int, description: String, modifier: Modifier = Modifier, onClick: () -> Unit) = CircleButton(icon, description, modifier, fill = Color.Transparent, ink = Muted, onClick = onClick)

/** The line under a bar at the top of a page. */
@Composable
fun Modifier.barLine(on: Boolean = true): Modifier {
    if (!on) return this
    val line = Line
    return drawBehind { drawRect(line, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }
}

/** The one back button: same size, glyph, colour and press feel on every page. */
@Composable
fun BackButton(onClick: () -> Unit, modifier: Modifier = Modifier, fill: Color = Color.Transparent, tint: Color = TextHi) = CircleButton(com.folenzo.app.R.drawable.nk_back, "Back", modifier, fill = fill, ink = tint, onClick = onClick)

/** A round top-bar button for the three places (Search, Profile, Inbox, Chats): one size, one fill, one glyph size. */
@Composable
internal fun PlaceAction(icon: Int, description: String, fill: Color = Bg, ink: Color = TextHi, onClick: () -> Unit) = CircleButton(icon, description, fill = fill, ink = ink, onClick = onClick)

/** The heading over a group, in plain sentence case with the same space above each one (visual rules, 22 Dec). */
@Composable
fun Overline(text: String, modifier: Modifier = Modifier, color: Color = TextHi) {
    Text(text, fontWeight = FontWeight.SemiBold, fontSize = 14.ds, lineHeight = 20.ds, color = color, modifier = modifier.padding(top = 28.dp, bottom = 8.dp))
}

/** One chip: filled when chosen, a thin edge otherwise. */
@Composable
fun KitChip(label: String, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.height(40.dp).clip(RoundedCornerShape(8.dp)).background(if (on) Pill else Bg).border(1.dp, if (on) Pill else Line, RoundedCornerShape(8.dp))
            .pressable(onClick = onClick).semantics { role = Role.Tab; selected = on }.padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, fontSize = 13.ds, fontFamily = Serif, fontWeight = FontWeight.Medium, color = if (on) OnPill else TextHi, maxLines = 1) }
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
                    Text(l, fontFamily = Serif, fontWeight = FontWeight.Medium, fontSize = 14.ds, color = if (on) TextHi else Muted, modifier = Modifier.padding(vertical = 10.dp))
                    Box(Modifier.height(2.dp).fillMaxWidth().clip(CircleShape).background(if (on) TextHi else Color.Transparent))
                }
            }
        }
    }
}

/** A field with a thin edge, 8 dp corners; [hint] shows while it is empty. [labelled]: its name already stands above it, so the box stays empty. */
@Composable
fun KitField(
    value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, minLines: Int = 1,
    singleLine: Boolean = minLines == 1, enabled: Boolean = true, keyboard: KeyboardOptions = KeyboardOptions.Default,
    prefix: String? = null, trailing: @Composable (() -> Unit)? = null,
    visual: androidx.compose.ui.text.input.VisualTransformation = androidx.compose.ui.text.input.VisualTransformation.None, labelled: Boolean = false,
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).background(FieldFill)
            .border(1.dp, FieldLine, RoundedCornerShape(8.dp)).padding(horizontal = 12.dp, vertical = if (value.isEmpty() || labelled) 12.dp else 5.dp),
        verticalAlignment = if (minLines > 1) Alignment.Top else Alignment.CenterVertically,
    ) {
        if (prefix != null) Text(prefix, fontSize = 14.ds, color = Muted)
        Column(Modifier.weight(1f)) {
            // Once something is typed the hint moves up as a small label, so the field never loses its name.
            if (value.isNotEmpty() && !labelled) Text(hint, fontSize = 12.ds, lineHeight = 14.ds, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box {
                if (value.isEmpty() && !labelled) Text(hint, fontSize = 14.ds, color = Muted)
                BasicTextField(
                    value, onChange, Modifier.fillMaxWidth().semantics { contentDescription = hint }, enabled = enabled, singleLine = singleLine, minLines = minLines,
                    textStyle = TextStyle(fontSize = 14.ds, lineHeight = 19.ds, color = TextHi, fontFamily = Sans),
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
            Text(title, fontSize = 14.ds)
            if (subtitle != null) Text(subtitle, fontSize = 12.ds, color = Muted)
        }
        Spacer(Modifier.width(12.dp))
        KitSwitch(on, onChange = onChange)
    }
}

/** A quiet second button: the page's colour with a thin edge (the fill stays for the one main action). */
@Composable
fun QuietButton(text: String, modifier: Modifier = Modifier, icon: Int? = null, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        modifier.height(44.dp).clip(RoundedCornerShape(8.dp)).background(quietFill()).border(1.dp, Line, RoundedCornerShape(8.dp)).pressable(enabled = enabled, onClick = onClick).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) { Icon(painterResource(icon), null, Modifier.size(18.dp), tint = if (enabled) TextHi else Muted); Spacer(Modifier.width(8.dp)) }
        Text(text, fontFamily = Serif, fontWeight = FontWeight.Medium, fontSize = 14.ds, color = if (enabled) TextHi else Muted, maxLines = 1)
    }
}

/** The face of a chip or button: filled when [on], a thin edge otherwise. */
@Composable
fun Modifier.faced(on: Boolean, corner: Dp = 8.dp): Modifier {
    val shape = RoundedCornerShape(corner)
    return clip(shape).background(if (on) Pill else Bg).border(1.dp, if (on) Pill else Line, shape)
}

/** A thin edge with round corners around whatever it is put on, with no fill of its own. */
@Composable
fun Modifier.edged(corner: Dp = 14.dp, fill: Color = Color.Transparent): Modifier = RoundedCornerShape(corner).let { clip(it).background(fill).border(1.dp, Line, it) }

/** The fill of a quiet button: the page's own. */
internal fun quietFill(): Color = Bg

/** Every switch: ink when on, grey when off. 36 by 21, as the design draws it. */
@Composable
internal fun KitSwitch(on: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    val at by animateFloatAsState(if (on) 1f else 0f, tween(if (LocalReduceMotion.current) 0 else 220), label = "switch")
    Box(
        modifier.toggleable(on, role = Role.Switch, onValueChange = onChange).size(36.dp, 21.dp).clip(CircleShape).background(lerp(Tint, Pill, at)),
        contentAlignment = Alignment.CenterStart,
    ) { Box(Modifier.offset { IntOffset((2.dp + 15.dp * at).roundToPx(), 0) }.size(17.dp).background(if (Colors.p.dark) lerp(TextHi, OnPill, at) else Color.White, CircleShape)) }
}

/** A hairline between rows. */
@Composable
fun Hairline(modifier: Modifier = Modifier) { Box(modifier.fillMaxWidth().height(1.dp).background(Line)) }

/** A small filled count at the corner of a button. */
@Composable
fun CountBadge(n: Int, modifier: Modifier = Modifier) = Box(
    modifier.height(20.dp).widthIn(min = 20.dp).clip(CircleShape).background(Bg).padding(2.dp).clip(CircleShape).background(Pill).padding(horizontal = 4.dp),
    contentAlignment = Alignment.Center,
) { Rolling(if (n > 99) 99 else n, style = TextStyle(fontSize = 12.ds, lineHeight = 16.ds, fontWeight = FontWeight.SemiBold, color = OnPill), after = if (n > 99) "+" else "") }

/** Rows in one card with a thin edge and a line between them. [fill]: see-through where something moves behind the page. */
@Composable
fun RowsCard(modifier: Modifier = Modifier, fill: Color = Card, side: Dp = 14.dp, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val line = Line
    val at = remember { mutableListOf<Int>() } // where the lines go; written before it is drawn
    androidx.compose.ui.layout.Layout(
        content,
        modifier.fillMaxWidth().clip(shape).background(fill).border(1.dp, line, shape).drawBehind {
            at.forEach { y -> drawRect(line, Offset(side.toPx(), y.toFloat()), Size(size.width - 2 * side.toPx(), 1.dp.toPx())) }
        }.padding(horizontal = side),
    ) { all, c ->
        val placed = all.map { it.measure(c.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity)) }.filter { it.height > 0 }
        at.clear()
        var y = 0
        val tops = placed.mapIndexed { i, p -> if (i > 0) at += y; y.also { y += p.height } }
        layout(c.maxWidth, y) { placed.forEachIndexed { i, p -> p.place(0, tops[i]) } }
    }
}

/** The same card for rows of a long list, which are drawn one by one: [first] and [last] carry its round ends. */
@Composable
fun Modifier.inCard(first: Boolean, last: Boolean, fill: Color = Card): Modifier {
    val r = 14.dp
    val line = Line
    return clip(RoundedCornerShape(if (first) r else 0.dp, if (first) r else 0.dp, if (last) r else 0.dp, if (last) r else 0.dp)).background(fill).drawWithContent {
        drawContent()
        val w = 1.dp.toPx(); val c = r.toPx()
        val top = if (first) w / 2 else -2 * c
        val end = if (last) size.height - w / 2 else size.height + 2 * c
        drawRoundRect(line, Offset(w / 2, top), Size(size.width - w, end - top), CornerRadius(c - w / 2), style = androidx.compose.ui.graphics.drawscope.Stroke(w))
        if (!first) drawRect(line, Offset(0f, 0f), Size(size.width, w))
    }
}

/** Every menu that opens from a button. */
@Composable
fun KitMenu(open: Boolean, onClose: () -> Unit, modifier: Modifier = Modifier, offset: androidx.compose.ui.unit.DpOffset = androidx.compose.ui.unit.DpOffset(0.dp, 0.dp), content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    if (open) androidx.compose.runtime.DisposableEffect(Unit) { BehindPanel.menus++; onDispose { BehindPanel.menus-- } }
    androidx.compose.material3.DropdownMenu(open, onClose, modifier, offset, shape = RoundedCornerShape(10.dp), containerColor = Card, border = androidx.compose.foundation.BorderStroke(1.dp, Line), content = content)
}

/** A kit icon (res/drawable/nk_*) as an ImageVector, for places that take one. */
@Composable
fun kit(id: Int): androidx.compose.ui.graphics.vector.ImageVector = androidx.compose.ui.graphics.vector.ImageVector.vectorResource(id)
