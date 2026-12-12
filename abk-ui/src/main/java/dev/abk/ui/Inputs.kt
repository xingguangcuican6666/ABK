package dev.abk.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.*

internal val palette @Composable get() = LocalAbkColors.current

@Composable
fun AbkIconButton(description: String, onClick: () -> Unit, modifier: Modifier = Modifier,
                  enabled: Boolean = true, icon: @Composable () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val zoom by animateFloatAsState(if (pressed) .9f else 1f, tween(120))
    Box(modifier.size(48.dp).scale(zoom).alpha(if (enabled) 1f else .4f)
        .clip(CircleShape).background(palette.line).semantics { contentDescription = description }
        .clickable(source, null, enabled, role = Role.Button, onClick = onClick), Alignment.Center) { icon() }
}

@Composable
fun AbkTextButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Box(modifier.heightIn(min = 48.dp).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(horizontal = 10.dp).alpha(if (enabled) 1f else .4f), Alignment.Center) {
        AbkText(label, color = palette.accent)
    }
}

@Composable
fun AbkChip(label: String, selected: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val c = palette
    val tint by animateColorAsState(if (selected) c.accent else c.muted, tween(160))
    val scale by animateFloatAsState(if (selected) 1f else .96f,
        spring(dampingRatio = .6f, stiffness = 650f))
    Box(modifier.heightIn(min = 48.dp).toggleable(selected, role = Role.Checkbox, onValueChange = onChange),
        Alignment.Center) {
        AbkText(label, Modifier.scale(scale).background(tint.copy(alpha = .1f), CircleShape)
            .border(1.dp, tint.copy(alpha = if (selected) .5f else .15f), CircleShape)
            .padding(horizontal = 14.dp, vertical = 7.dp), 13, tint)
    }
}

@Composable
fun AbkSwitchMark(checked: Boolean) {
    val c = palette
    val x by animateDpAsState(if (checked) 20.dp else 3.dp,
        spring(dampingRatio = .7f, stiffness = 720f))
    val track by animateColorAsState(if (checked) c.accent else c.line, tween(180))
    Box(Modifier.size(44.dp, 27.dp).background(track, CircleShape)) {
        val travel = ((x.value - 3f) / 17f).coerceIn(0f, 1f)
        val stretch = 4f * travel * (1f - travel)
        Box(Modifier.offset(x, 3.dp).size(21.dp).graphicsLayer {
            scaleX = 1f + stretch * .17f
            scaleY = 1f - stretch * .08f
        }.background(if (checked) c.onAccent else c.ink, CircleShape))
    }
}

@Composable
fun AbkSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier,
              enabled: Boolean = true) {
    Box(modifier.size(48.dp).alpha(if (enabled) 1f else .4f).semantics { if (label.isNotBlank()) contentDescription = label }
        .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        Alignment.Center) { AbkSwitchMark(checked) }
}

@Composable
fun AbkCheckbox(label: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier,
                enabled: Boolean = true) {
    val c = palette
    val trace by animateFloatAsState(if (checked) 1f else 0f,
        if (checked) tween(185, 35) else tween(100))
    val fill by animateColorAsState(if (checked) c.accent else Color.Transparent, tween(160))
    Row(modifier.heightIn(min = 48.dp).alpha(if (enabled) 1f else .4f)
        .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val shape = RoundedCornerShape(6.dp)
        Box(Modifier.size(21.dp).background(fill, shape)
            .border(1.dp, if (checked) c.accent else c.muted, shape), Alignment.Center) {
            Canvas(Modifier.size(14.dp)) {
                val start = Offset(size.width * .08f, size.height * .5f)
                val joint = Offset(size.width * .38f, size.height * .8f)
                val end = Offset(size.width * .92f, size.height * .2f)
                if (trace > 0f) drawLine(c.onAccent, start,
                    start + (joint - start) * (trace / .35f).coerceAtMost(1f),
                    2.dp.toPx(), StrokeCap.Round)
                if (trace > .35f) drawLine(c.onAccent, joint,
                    joint + (end - joint) * ((trace - .35f) / .65f),
                    2.dp.toPx(), StrokeCap.Round)
            }
        }
        if (label.isNotEmpty()) AbkText(label)
    }
}

@Composable
fun AbkRadio(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = palette
    val scale by animateFloatAsState(if (selected) 1f else 0f,
        spring(dampingRatio = .62f, stiffness = 700f))
    Row(modifier.heightIn(min = 48.dp).selectable(selected, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(21.dp).border(1.dp, if (selected) c.accent else c.muted, CircleShape), Alignment.Center) {
            Box(Modifier.size(11.dp).scale(scale).background(c.accent, CircleShape))
        }
        if (label.isNotEmpty()) AbkText(label)
    }
}

@Composable
fun AbkField(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier,
             error: String? = null, enabled: Boolean = true) {
    val c = palette
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val danger = if (c.ink.luminance() > .5f) Color(0xffff999a) else Color(0xffae2533)
    val stroke by animateColorAsState(when {
        error != null -> danger
        focused -> c.accent
        else -> c.line
    }, tween(150))
    Column(modifier.alpha(if (enabled) 1f else .45f)) {
        BasicTextField(value, onChange, Modifier.fillMaxWidth().heightIn(min = 50.dp)
            .semantics { contentDescription = placeholder; if (error != null) this.error(error) }
            .border(1.dp, stroke, RoundedCornerShape(12.dp)).padding(14.dp),
            enabled = enabled, singleLine = true, interactionSource = source,
            textStyle = TextStyle(color = c.ink, fontSize = 15.sp), cursorBrush = SolidColor(c.accent),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) AbkText(placeholder, color = c.muted)
                    inner()
                }
            })
        if (error != null) AbkText(error, Modifier.padding(top = 6.dp), 12, danger)
    }
}

@Composable
fun AbkSlider(value: Float, onChange: (Float) -> Unit, modifier: Modifier = Modifier) {
    val current by rememberUpdatedState(value.coerceIn(0f, 1f))
    val update by rememberUpdatedState(onChange)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    BoxWithConstraints(modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.CenterStart) {
        val width = (constraints.maxWidth - with(androidx.compose.ui.platform.LocalDensity.current) {
            20.dp.roundToPx()
        }).coerceAtLeast(1)
        val drag = rememberDraggableState { delta -> update((current + delta / width).coerceIn(0f, 1f)) }
        Box(Modifier.fillMaxSize().progressSemantics(current).semantics {
            setProgress { update(it.coerceIn(0f, 1f)); true }
        }.draggable(drag, Orientation.Horizontal, reverseDirection = rtl)
            .pointerInput(width, rtl) {
                detectTapGestures {
                    val x = ((it.x - 10.dp.toPx()) / width).coerceIn(0f, 1f)
                    update(if (rtl) 1f - x else x)
                }
            }.padding(horizontal = 10.dp), contentAlignment = Alignment.CenterStart) {
            Box(Modifier.fillMaxWidth().height(4.dp).background(palette.line, CircleShape))
            Box(Modifier.fillMaxWidth(current).height(4.dp).background(palette.accent, CircleShape))
        }
        Box(Modifier.offset { IntOffset((width * current).toInt(), 0) }.size(20.dp)
            .background(palette.accent, CircleShape).border(3.dp, palette.panel, CircleShape))
    }
}

@Composable
fun AbkOutlinedButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier,
                      enabled: Boolean = true) {
    val shape = RoundedCornerShape(13.dp)
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val tint by animateColorAsState(if (pressed) palette.accent else palette.muted, tween(140))
    Box(modifier.heightIn(min = 50.dp).alpha(if (enabled) 1f else .42f)
        .clip(shape).border(1.dp, tint, shape)
        .clickable(source, null, enabled, role = Role.Button, onClick = onClick)
        .padding(14.dp), Alignment.Center) {
        AbkText(label, color = palette.ink)
    }
}

@Composable
fun AbkSearch(query: String, onChange: (String) -> Unit, modifier: Modifier = Modifier,
              placeholder: String = "搜索", clearLabel: String = "清空") {
    val c = palette
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val stroke by animateColorAsState(if (focused) c.accent else Color.Transparent, tween(150))
    Row(modifier.fillMaxWidth().background(c.line, CircleShape).border(1.dp, stroke, CircleShape)
        .heightIn(min = 50.dp).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(18.dp)) {
            drawCircle(c.muted, 6.dp.toPx(), androidx.compose.ui.geometry.Offset(7.dp.toPx(), 7.dp.toPx()),
                style = androidx.compose.ui.graphics.drawscope.Stroke(1.6.dp.toPx()))
            drawLine(c.muted, center * 1.25f, center * 1.9f, 1.6.dp.toPx())
        }
        BasicTextField(query, onChange, Modifier.weight(1f).padding(10.dp)
            .semantics { contentDescription = placeholder }, singleLine = true, interactionSource = source,
            textStyle = TextStyle(color = c.ink, fontSize = 15.sp), cursorBrush = SolidColor(c.accent),
            decorationBox = { inner ->
                Box {
                    if (query.isEmpty()) AbkText(placeholder, color = c.muted)
                    inner()
                }
            })
        if (query.isNotEmpty()) AbkTextButton(clearLabel, { onChange("") })
    }
}
