@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.abk.kernel.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abk.kernel.R

/** One title stays on the same baseline as the actions throughout collapse. */
@Composable
internal fun HomeTopBar(
    onSwitch: () -> Unit,
    switchLabel: String,
    scrollBehavior: TopAppBarScrollBehavior? = null,
    enableBlur: Boolean = false,
    onRefresh: (() -> Unit)? = null
) {
    val density = LocalDensity.current
    val c = MaterialTheme.colorScheme
    val name = stringResource(R.string.app_name)
    AppBarFrame(scrollBehavior = scrollBehavior, enableBlur = enableBlur) { compact ->
        Canvas(Modifier.size((26 - 4 * compact).dp)) {
            val w = size.width
            val stroke = w * .105f
            fun peak(x: Float, y: Float, top: Float) {
                val apex = Offset(w * .5f, w * top)
                drawLine(c.primary, Offset(w * x, w * y), apex, stroke, StrokeCap.Round)
                drawLine(c.primary, apex, Offset(w * (1f - x), w * y), stroke, StrokeCap.Round)
            }
            peak(.06f, .86f, .12f)
            peak(.33f, .86f, .57f)
        }
        Spacer(Modifier.width(10.dp))
        BoxWithConstraints(Modifier.weight(1f).padding(end = 8.dp)) {
            val short = maxWidth < 166.dp * density.fontScale
            Text(
                if (short) "ABK" else name,
                modifier = Modifier.semantics {
                    heading()
                    if (short) contentDescription = name
                },
                fontSize = (21 - 2 * compact).sp, lineHeight = 28.sp,
                letterSpacing = if (short) 1.sp else (-.45).sp,
                fontWeight = FontWeight.SemiBold, color = c.onSurface,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        if (onRefresh != null) {
            val rotation = remember { Animatable(0f) }
            var taps by remember { mutableIntStateOf(0) }
            LaunchedEffect(taps) {
                if (taps != 0) rotation.animateTo(360f, tween(430))
                rotation.snapTo(0f)
            }
            AppIconButton(onClick = { taps++; onRefresh() }) {
                Icon(Icons.Default.Refresh, stringResource(R.string.runtime_refresh),
                    Modifier.size(21.dp).graphicsLayer { rotationZ = rotation.value })
            }
        }
        AppIconButton(onClick = onSwitch) {
            Icon(Icons.Default.SwapHoriz, switchLabel, Modifier.size(22.dp))
        }
    }
}
