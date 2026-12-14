@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.abk.kernel.ui.blur

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarState
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp

internal val LocalPinnedBarState = staticCompositionLocalOf<TopAppBarState?> { null }

/** Screen scaffold hosting a [LocalBlurState] backdrop for frosted-glass bars. */
@Composable
fun BlurScreenScaffold(
    blurConfig: BlurConfig,
    modifier: Modifier = Modifier,
    containerColor: Color,
    topBar: @Composable (() -> Unit)? = null,
    content: @Composable (topBarHeight: Dp) -> Unit,
) {
    val density = LocalDensity.current
    // Observe scroll without consuming it, including on detail screens with a fixed bar.
    val pinned = TopAppBarDefaults.pinnedScrollBehavior()
    BlurHost(blurConfig = blurConfig) {
        SubcomposeLayout(
            modifier = modifier.fillMaxSize().background(containerColor).nestedScroll(pinned.nestedScrollConnection)
        ) { constraints ->
            val barPlaceables = if (topBar != null) {
                subcompose("abk-top-bar") {
                    CompositionLocalProvider(LocalPinnedBarState provides pinned.state, content = topBar)
                }
                    .map { it.measure(constraints.copy(minHeight = 0)) }
            } else {
                emptyList()
            }
            val barHeightPx = barPlaceables.maxOfOrNull { it.height } ?: 0
            val contentPlaceable = subcompose("abk-body") {
                Box(
                    Modifier
                        .fillMaxSize()
                        .blurSourceBody()
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(
                                WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
                            )
                        )
                ) {
                    content(with(density) { barHeightPx.toDp() })
                }
            }.first().measure(constraints)
            layout(constraints.maxWidth, constraints.maxHeight) {
                contentPlaceable.place(0, 0)
                barPlaceables.forEach { it.place(0, 0) }
            }
        }
    }
}
