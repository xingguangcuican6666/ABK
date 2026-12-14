package dev.abk.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import kotlin.math.roundToInt

@Composable
fun AbkBadge(label: String, modifier: Modifier = Modifier, tint: Color = palette.accent) {
    Row(modifier.background(tint.copy(alpha = .1f), CircleShape).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(6.dp).background(tint, CircleShape))
        AbkText(label, size = 12, color = tint)
    }
}

@Composable
fun AbkRing(value: Float, modifier: Modifier = Modifier) {
    val c = palette
    val target = value.coerceIn(0f, 1f)
    val progress by animateFloatAsState(target, tween(350))
    Box(modifier.size(76.dp).progressSemantics(target), Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(3.dp)) {
            val stroke = Stroke(4.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(c.line, style = stroke)
            drawArc(c.accent, -90f, 360f * progress, false, style = stroke)
        }
        AbkText("${(progress * 100).roundToInt()}%", size = 14, mono = true)
    }
}

@Composable
fun AbkSpinner(modifier: Modifier = Modifier, color: Color = palette.accent, strokeWidth: Dp = 3.dp) {
    val rotation by rememberInfiniteTransition().animateFloat(0f, 360f,
        infiniteRepeatable(tween(980, easing = LinearEasing)))
    Canvas(modifier.size(30.dp).progressSemantics().padding(2.dp).rotate(rotation)) {
        drawArc(color, 0f, 250f, false, style = Stroke(strokeWidth.toPx(), cap = StrokeCap.Round))
    }
}

@Composable
fun AbkSkeleton(modifier: Modifier = Modifier) {
    val opacity by rememberInfiniteTransition().animateFloat(.06f, .16f,
        infiniteRepeatable(tween(920), RepeatMode.Reverse))
    Box(modifier.fillMaxWidth().height(14.dp).background(palette.ink.copy(alpha = opacity), CircleShape))
}

@Composable
fun AbkSnackbar(message: String, visible: Boolean, modifier: Modifier = Modifier,
                action: @Composable () -> Unit = {}) {
    AnimatedVisibility(visible, modifier, enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 }) {
        Row(Modifier.fillMaxWidth().background(palette.panel, RoundedCornerShape(14.dp))
            .border(1.dp, palette.line, RoundedCornerShape(14.dp)).padding(start = 16.dp, end = 6.dp)
            .heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
            AbkText(message, Modifier.weight(1f), 14)
            action()
        }
    }
}

@Composable
fun AbkDialog(title: String, message: String, confirm: String, onConfirm: () -> Unit,
              onDismiss: () -> Unit, cancel: String = "取消") {
    Dialog(onDismissRequest = onDismiss) {
        val reveal = remember { Animatable(0f) }
        LaunchedEffect(Unit) { reveal.animateTo(1f, tween(210)) }
        AbkPanel(Modifier.graphicsLayer {
            alpha = reveal.value
            scaleX = .96f + reveal.value * .04f
            scaleY = scaleX
            translationY = (1f - reveal.value) * 10.dp.toPx()
        }) {
            Spacer(Modifier.height(16.dp))
            AbkText(title, size = 20, weight = FontWeight.SemiBold)
            AbkText(message, Modifier.padding(vertical = 16.dp), 14, palette.muted)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                AbkTextButton(cancel, onDismiss)
                Spacer(Modifier.width(12.dp))
                AbkButton(confirm, onConfirm)
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
fun AbkEmptyState(title: String, detail: String, modifier: Modifier = Modifier,
                  action: @Composable () -> Unit = {}) {
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        AbkText(title, weight = FontWeight.SemiBold)
        AbkText(detail, size = 13, color = palette.muted)
        action()
    }
}
