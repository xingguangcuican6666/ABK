package dev.abk.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import kotlin.math.*

@Immutable
data class AbkColors(val background: Color, val panel: Color, val ink: Color,
                     val muted: Color, val accent: Color, val onAccent: Color) {
    val line get() = ink.copy(alpha = .11f)
}

val Graphite = AbkColors(Color(0xff101114), Color(0xff191a1f), Color(0xfff4f4f7),
    Color(0xffa3a4b0), Color(0xffbcb0ff), Color(0xff201938))
val Paper = AbkColors(Color(0xfff3f3f6), Color.White, Color(0xff191921),
    Color(0xff636473), Color(0xff624bc2), Color.White)
val LocalAbkColors = staticCompositionLocalOf { Graphite }

@Composable
fun AbkTheme(colors: AbkColors = if (isSystemInDarkTheme()) Graphite else Paper,
             content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalAbkColors provides colors, content = content)

@Composable
fun AbkText(value: String, modifier: Modifier = Modifier, size: Int = 15,
            color: Color = LocalAbkColors.current.ink, mono: Boolean = false,
            weight: FontWeight = FontWeight.Normal) {
    BasicText(value, modifier, style = TextStyle(color = color, fontSize = size.sp,
        fontWeight = weight, fontFamily = if (mono) FontFamily.Monospace else FontFamily.SansSerif))
}

@Composable
fun AbkPanel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val c = LocalAbkColors.current
    val shape = RoundedCornerShape(18.dp)
    Column(modifier.fillMaxWidth().clip(shape).background(c.panel)
        .border(1.dp, c.line, shape).padding(horizontal = 18.dp, vertical = 6.dp), content = content)
}

@Composable
fun AbkButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier,
              enabled: Boolean = true, primary: Boolean = true) {
    val c = LocalAbkColors.current
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (down) .965f else 1f, tween(if (down) 80 else 180))
    Box(modifier.heightIn(min = 50.dp).scale(scale).alpha(if (enabled) 1f else .42f)
        .clip(RoundedCornerShape(13.dp)).background(if (primary) c.accent else c.line)
        .clickable(source, null, enabled, role = Role.Button, onClick = onClick)
        .padding(14.dp), contentAlignment = Alignment.Center) {
        AnimatedContent(label, transitionSpec = {
            (fadeIn(tween(150, 45)) + slideInVertically(tween(195)) { it / 3 }) togetherWith
                (fadeOut(tween(100)) + slideOutVertically(tween(120)) { -it / 3 })
        }, contentAlignment = Alignment.Center, label = "Button label") { text ->
            AbkText(text, color = if (primary) c.onAccent else c.ink, weight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun AbkTabs(items: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    require(selected in items.indices)
    val c = LocalAbkColors.current
    val index by animateFloatAsState(selected.toFloat(), tween(220))
    BoxWithConstraints(modifier.fillMaxWidth().selectableGroup()) {
        val step = maxWidth / items.size
        Row(Modifier.fillMaxWidth()) {
            items.forEachIndexed { i, title ->
                val color by animateColorAsState(if (i == selected) c.ink else c.muted, tween(160))
                Box(Modifier.weight(1f).heightIn(min = 48.dp)
                    .selectable(i == selected, role = Role.Tab) { onSelect(i) },
                    contentAlignment = Alignment.Center) { AbkText(title, color = color) }
            }
        }
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(1.dp).background(c.line))
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(1f / items.size)
            .offset { IntOffset((step.toPx() * index).roundToInt(), 0) }
            .height(2.dp).background(c.accent))
    }
}

@Composable
fun AbkToggleRow(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit,
                 modifier: Modifier = Modifier, enabled: Boolean = true) {
    val c = LocalAbkColors.current
    Row(modifier.fillMaxWidth().alpha(if (enabled) 1f else .45f)
        .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange).padding(vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            AbkText(title)
            AbkText(detail, size = 12, color = c.muted)
        }
        AbkSwitchMark(checked)
    }
}

@Composable
fun AbkProgress(value: Float, modifier: Modifier = Modifier) {
    val c = LocalAbkColors.current
    val target = value.coerceIn(0f, 1f)
    val fraction by animateFloatAsState(target, tween(350))
    Box(modifier.fillMaxWidth().progressSemantics(target).height(4.dp).clip(CircleShape).background(c.line)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(c.accent))
    }
}

// A family of contour lines rises with progress.
@Composable
fun AbkContours(progress: Float, modifier: Modifier = Modifier) {
    val color = LocalAbkColors.current.accent
    val p by animateFloatAsState(progress.coerceIn(0f, 1f), tween(480))
    Canvas(modifier.clipToBounds()) {
        repeat(28) { i ->
            val t = i / 27f
            val path = Path()
            for (j in 0..120) {
                val x = j / 120f
                val y = .76f + .39f*t - (.48f + .28f*p) *
                    exp(-((x - .68f - .32f*t)*5).pow(2)) - .23f*sin(8*x + 3*t)
                val point = Offset(x * size.width, (.18f + .58f * y) * size.height)
                if (j == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
            }
            drawPath(path, color.copy(alpha = .82f - .65f*t),
                style = androidx.compose.ui.graphics.drawscope.Stroke(.8.dp.toPx()))
        }
    }
}
