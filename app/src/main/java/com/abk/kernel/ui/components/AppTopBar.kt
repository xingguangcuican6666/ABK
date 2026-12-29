@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.abk.kernel.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abk.kernel.R
import com.abk.kernel.ui.blur.LocalPinnedBarState
import com.abk.kernel.ui.blur.blurEffect
import com.abk.kernel.ui.blur.isBlurActive
import com.abk.kernel.ui.theme.uiSurfaceColor

val AbkScreenHorizontalPadding = 20.dp
internal val LocalBarAction = staticCompositionLocalOf { false }

// Only the backdrop fades in. The page itself supplies the background at rest.
@Composable
internal fun AppBarFrame(
    modifier: Modifier = Modifier,
    scrollBehavior: TopAppBarScrollBehavior? = null,
    enableBlur: Boolean = false,
    inset: Boolean = true,
    hasBack: Boolean = false,
    content: @Composable RowScope.(Float) -> Unit
) {
    val density = LocalDensity.current
    val state = scrollBehavior?.state
    val range = with(density) { 14.dp.toPx() }
    if (state != null) SideEffect { state.heightOffsetLimit = -range }
    val compact = (-(state?.heightOffset ?: 0f) / range).coerceIn(0f, 1f)
    val pinned = LocalPinnedBarState.current
    val surface = uiSurfaceColor(MaterialTheme.colorScheme.surface)
    val frosted = isBlurActive(enableBlur)
    Box(modifier.fillMaxWidth()) {
        if (inset) {
            Box(Modifier.matchParentSize().graphicsLayer {
                val scrolled = -(pinned?.contentOffset ?: 0f) / 8.dp.toPx()
                alpha = maxOf(compact, scrolled).coerceIn(0f, 1f)
            }.then(if (frosted) Modifier.blurEffect(surface.copy(alpha = surface.alpha * .82f))
                else Modifier.background(surface)))
        }
        val edges = if (inset) Modifier.statusBarsPadding()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .padding(start = if (hasBack) 15.dp else AbkScreenHorizontalPadding, end = 15.dp)
        else Modifier
        CompositionLocalProvider(LocalBarAction provides true,
            LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            Row(Modifier.fillMaxWidth().then(edges)
                .heightIn(min = (if (hasBack) 60.dp else 68.dp) - 14.dp * compact),
                verticalAlignment = Alignment.CenterVertically) {
                content(compact)
            }
        }
    }
}

@Composable
fun AppTopBar(
    title: String,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable (() -> Unit)? = null,
    scrollBehavior: TopAppBarScrollBehavior? = null,
    enableBlur: Boolean = false,
    inset: Boolean = true,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val child = navigationIcon != null
    AppBarFrame(modifier, scrollBehavior, enableBlur, inset, child) { compact ->
        if (navigationIcon != null) {
            navigationIcon()
            Spacer(Modifier.width(8.dp))
        }
        Text(title, Modifier.weight(1f).padding(end = 6.dp).semantics { heading() },
            fontSize = if (child) 19.sp else (24 - 5 * compact).sp,
            lineHeight = if (child) 25.sp else 30.sp, letterSpacing = (-.35).sp,
            fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

// These scroll with their list, whose parent already applies the system insets.
@Composable
internal fun ArtifactTopBar(
    title: String, subtitle: String, onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Column {
        AppTopBar(title = title, inset = false, navigationIcon = {
            AppIconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.flash_back))
            }
        }, actions = actions)
        if (subtitle.isNotBlank()) {
            Text(subtitle, Modifier.padding(bottom = 6.dp), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
