package com.abk.kernel.ui.components

import androidx.activity.BackEventCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal val LocalPredictiveMotion = compositionLocalOf { true }

private fun BackEventCompat.direction() = if (swipeEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f

/** Inline pages have no separate surface behind them. Only commit navigation on release. */
@Composable
internal fun rememberBackPreview(
    enabled: Boolean,
    predictive: Boolean = LocalPredictiveMotion.current,
    onBack: () -> Unit
): Modifier {
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(onBack)
    val active by rememberUpdatedState(enabled)
    val settle = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    BackHandler(enabled && !predictive) { latest() }
    PredictiveBackHandler(enabled && predictive) { events ->
        try {
            events.collect { event -> offset.snapTo(event.direction() * event.progress.coerceIn(0f, 1f)) }
            if (active) latest()
        } finally {
            scope.launch { offset.animateTo(0f, settle) }
        }
    }
    if (!enabled || !predictive) return Modifier
    return Modifier.graphicsLayer {
        val fraction = kotlin.math.abs(offset.value).coerceIn(0f, 1f)
        translationX = offset.value * minOf(64.dp.toPx(), size.width * .17f)
        scaleX = 1f - .07f * fraction
        scaleY = scaleX
        alpha = 1f - .13f * fraction
        clip = fraction > 0f
        shape = RoundedCornerShape((26f * fraction).dp)
    }
}

@Stable
class ChildPageBackController internal constructor(
    private val progress: () -> Float,
    private val edge: () -> Float,
    private val requestDismissInternal: () -> Unit,
    private val resetProgressInternal: () -> Unit,
) {
    internal val scrimAlpha get() = .28f * (1f - progress())
    fun requestDismiss() = requestDismissInternal()
    fun resetProgress() = resetProgressInternal()

    fun backTransformModifier(): Modifier = Modifier.graphicsLayer {
        val p = progress()
        val peek = (p / PEEK).coerceIn(0f, 1f)
        val slide = ((p - PEEK) / (1f - PEEK)).coerceIn(0f, 1f)
        val inset = minOf(82.dp.toPx(), size.width * .22f)
        translationX = edge() * (inset * peek + (size.width - inset) * slide)
        scaleX = 1f - .09f * peek
        scaleY = scaleX
        alpha = 1f - .06f * peek
        shape = RoundedCornerShape((32f * peek).dp)
        clip = p > 0f
    }
}

private const val PEEK = .32f

@Composable
fun rememberChildPageBackController(
    enabled: Boolean,
    predictiveBackEnabled: Boolean,
    onBack: () -> Unit,
): ChildPageBackController {
    val motion = MaterialTheme.motionScheme
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(onBack)
    val active by rememberUpdatedState(enabled)
    var direction by remember { mutableFloatStateOf(1f) }
    var dismissing by remember { mutableStateOf(false) }

    fun dismiss() {
        if (dismissing || !active) return
        dismissing = true
        scope.launch {
            try {
                if (predictiveBackEnabled) {
                    val duration = (260 * (1f - progress.value)).toInt().coerceAtLeast(110)
                    progress.animateTo(1f, tween(duration))
                }
                if (active) latest()
            } finally {
                dismissing = false
            }
        }
    }

    // Keep the back callback registered during the exit so a second swipe cannot pop the parent.
    PredictiveBackHandler(enabled = enabled && predictiveBackEnabled) { events ->
        try {
            events.collect { event ->
                if (dismissing || !active) return@collect
                direction = event.direction()
                progress.snapTo(event.progress.coerceIn(0f, 1f) * PEEK)
            }
            if (active) dismiss()
        } catch (e: CancellationException) {
            if (!dismissing) scope.launch {
                progress.animateTo(0f, motion.fastSpatialSpec())
                direction = 1f
            }
            throw e
        }
    }
    BackHandler(enabled && !predictiveBackEnabled) { dismiss() }
    return ChildPageBackController(
        progress = { progress.value.coerceIn(0f, 1f) },
        edge = { direction },
        requestDismissInternal = ::dismiss,
        resetProgressInternal = { scope.launch { progress.snapTo(0f); direction = 1f } },
    )
}

@Composable
fun childPageOverlayEnterTransition(
    predictiveBackEnabled: Boolean,
    motionScheme: MotionScheme = MaterialTheme.motionScheme,
): EnterTransition =
    fadeIn(animationSpec = motionScheme.defaultEffectsSpec()) +
        slideInHorizontally(animationSpec = motionScheme.defaultSpatialSpec()) { width ->
            if (predictiveBackEnabled) width / 3 else width / 4
        }

@Composable
fun childPageScrimExitTransition(
    predictiveBackEnabled: Boolean,
    motionScheme: MotionScheme = MaterialTheme.motionScheme,
): ExitTransition =
    if (predictiveBackEnabled) {
        ExitTransition.None
    } else {
        fadeOut(animationSpec = motionScheme.fastEffectsSpec())
    }

@Composable
fun childPageOverlayExitTransition(
    predictiveBackEnabled: Boolean,
    motionScheme: MotionScheme = MaterialTheme.motionScheme,
): ExitTransition =
    if (predictiveBackEnabled) {
        ExitTransition.None
    } else {
        fadeOut(animationSpec = motionScheme.fastEffectsSpec()) +
            slideOutHorizontally(animationSpec = motionScheme.fastSpatialSpec()) { width -> width }
    }

@Composable
fun ChildPageBackSurface(
    enabled: Boolean,
    predictiveBackEnabled: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    backgroundContent: @Composable BoxScope.() -> Unit = {},
    content: @Composable (dismiss: () -> Unit) -> Unit,
) {
    val controller = rememberChildPageBackController(
        enabled = enabled,
        predictiveBackEnabled = predictiveBackEnabled,
        onBack = onBack,
    )
    Box(modifier = modifier.fillMaxSize()) {
        backgroundContent()
        if (controller.scrimAlpha > 0f) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = controller.scrimAlpha))
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(controller.backTransformModifier())
        ) {
            content(controller::requestDismiss)
        }
    }
}

/** Keep the same composition and scroll state when switching sections. */
@Composable
internal fun rememberSectionMotion(section: Any, forward: Boolean): Modifier {
    val reveal = remember { Animatable(1f) }
    var previous by remember { mutableStateOf(section) }
    var direction by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(section) {
        if (previous == section) return@LaunchedEffect
        previous = section
        direction = if (forward) 1f else -1f
        reveal.snapTo(0f)
        reveal.animateTo(1f, tween(245))
    }
    return Modifier.graphicsLayer {
        val remaining = 1f - reveal.value
        alpha = 1f - .65f * remaining
        translationX = direction * remaining * minOf(size.width * .14f, 72.dp.toPx())
    }
}
