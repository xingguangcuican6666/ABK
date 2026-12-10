package io.github.xingguangcuican6666.abk.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.xingguangcuican6666.abk.ui.theme.AbkMotion
import io.github.xingguangcuican6666.abk.ui.theme.AbkMotionSpring
import io.github.xingguangcuican6666.abk.ui.theme.AbkTheme
import io.github.xingguangcuican6666.abk.ui.theme.abkTween
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin


/*
 * Motion primitives rebuilt from Animate UI's effects and buttons families.
 *
 * Animate UI ships React sources plus a CLI that edits JSX, so there is no Kotlin
 * code to copy. Each effect here is written from the behaviour its demo shows.
 * Three rules hold for all of them:
 *
 * - reduced motion removes the travel but keeps the end state, matching the web
 *   catalogue's `prefers-reduced-motion` contract;
 * - every moving part decorates something already announced to TalkBack (a text
 *   label, a content description), never the only signal;
 * - they take their colours and timing from the ABK tokens, not from Animate UI's
 *   Tailwind palette.
 */

// ── effects/highlight ────────────────────────────────────────────────────

/**
 * A sliding light behind a row of slots, ported from `effects/highlight`.
 *
 * The light travels between slots and stretches on the way, the way a cursor
 * glides across a menu. Each slot's measured width is kept by its own index, so
 * the light never borrows a neighbour's width while a slot is still being laid
 * out; it fades in once every slot has been measured and never flashes at the
 * wrong place. The slots stay fully readable with the light standing still.
 */
@Composable
public fun AbkHighlightRow(
    count: Int,
    selectedIndex: Int,
    modifier: Modifier = Modifier,
    color: Color = AbkTheme.colors.accent.container,
    cornerRadius: Dp = 10.dp,
    gap: Dp = 6.dp,
    content: @Composable (index: Int) -> Unit,
) {
    require(count > 0) { "A highlight row needs at least one slot" }
    var widths by remember(count) { mutableStateOf(IntArray(count)) }
    val measured = (0 until count).all { widths[it] > 0 }
    val progress = remember { Animatable(selectedIndex.toFloat()) }
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(measured) {
        if (measured && !ready) {
            progress.snapTo(selectedIndex.toFloat())
            ready = true
        }
    }
    LaunchedEffect(selectedIndex, ready) {
        if (ready) progress.animateTo(selectedIndex.toFloat(), AbkMotionSpring)
    }
    val density = LocalDensity.current
    val gapPx = with(density) { gap.toPx() }
    val cornerPx = with(density) { cornerRadius.toPx() }
    val position = progress.value

    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) {
            if (!ready) return@Canvas
            fun left(i: Int) = (0 until i).sumOf { widths[it] }.toFloat() + i * gapPx
            val at = position.coerceIn(0f, (count - 1).toFloat())
            val a = at.toInt().coerceIn(0, count - 1)
            val b = (a + 1).coerceAtMost(count - 1)
            val t = at - a
            val x = left(a) + (left(b) - left(a)) * t
            val w = widths[a] + (widths[b] - widths[a]) * t
            drawRoundRect(
                color = color,
                topLeft = Offset(x, 0f),
                size = Size(w, size.height),
                cornerRadius = CornerRadius(cornerPx),
            )
        }
        Row(
            // One dp of padding keeps the measured slot inside the light's rounded edge:
            // a slot as tall as the row would draw its label on the corner radius.
            modifier = Modifier.fillMaxHeight().padding(1.dp),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(count) { index ->
                Box(
                    Modifier.onSizeChanged {
                        // Measuring a slot is a state change, so the light redraws at its
                        // real width instead of waiting for the next unrelated recomposition.
                        if (it.width > 0 && it.width != widths[index]) {
                            widths = widths.copyOf().also { next -> next[index] = it.width }
                        }
                    },
                ) { content(index) }
            }
        }
    }
}

// ── buttons/copy ─────────────────────────────────────────────────────────

/**
 * A glyph that swaps a copy symbol for a check with a vertical cross-fade,
 * ported from `buttons/copy`.
 *
 * The old glyph leaves upward while the new one arrives from below, which reads
 * as "the same control, new state". The caller's label carries the message, so
 * the swap is never the only signal.
 */
/**
 * The vertical cross-fade shared by the copy glyph, the icon swap and each
 * counter slot: the old state leaves upward while the new one arrives from below.
 * Built in a composable scope so its reduced-motion tween can be read there;
 * `transitionSpec` takes a plain lambda, which could not read it itself.
 */
@Composable
private fun mirrorTransform(durationMs: Int): ContentTransform = ContentTransform(
    targetContentEnter = fadeIn(abkTween(durationMs, AbkMotion.EaseOut)) +
        slideInVertically(abkTween(durationMs, AbkMotion.EaseOut)) { it },
    initialContentExit = fadeOut(abkTween(durationMs, AbkMotion.EaseOut)) +
        slideOutVertically(abkTween(durationMs, AbkMotion.EaseOut)) { -it },
)

@Composable
public fun AbkCopyGlyph(
    copied: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    durationMs: Int = 200,
) {
    val transform = mirrorTransform(durationMs)
    AnimatedContent(
        targetState = copied,
        modifier = modifier.size(size),
        transitionSpec = { transform },
        label = "abkCopyGlyph",
    ) { isCopied ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CopyCheckGlyph(isCopied, Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun CopyCheckGlyph(copied: Boolean, modifier: Modifier) {
    val color = if (copied) AbkTheme.colors.success.color else AbkTheme.colors.inkMuted
    Canvas(modifier) {
        val width = this.size.minDimension * 0.1f
        if (copied) {
            val path = Path().apply {
                moveTo(this@Canvas.size.width * 0.22f, this@Canvas.size.height * 0.52f)
                lineTo(this@Canvas.size.width * 0.42f, this@Canvas.size.height * 0.72f)
                lineTo(this@Canvas.size.width * 0.78f, this@Canvas.size.height * 0.3f)
            }
            drawPath(
                path,
                color,
                style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        } else {
            // Two rounded sheets, like Lucide's Copy.
            val r = size.minDimension
            val stroke = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawRoundRect(
                color = color,
                topLeft = Offset(r * 0.12f, r * 0.06f),
                size = Size(r * 0.58f, r * 0.58f),
                cornerRadius = CornerRadius(r * 0.12f),
                style = stroke,
            )
            drawRoundRect(
                color = color,
                topLeft = Offset(r * 0.3f, r * 0.3f),
                size = Size(r * 0.58f, r * 0.58f),
                cornerRadius = CornerRadius(r * 0.12f),
                style = stroke,
            )
        }
    }
}

// ── buttons/icon ─────────────────────────────────────────────────────────

/**
 * An icon that swaps with a short vertical cross-fade when its state changes,
 * ported from `buttons/icon`.
 *
 * Built for state glyphs (play/pause, copy/check) whose change a label already
 * announces; the motion keeps the eye on the same spot, it does not carry
 * meaning on its own.
 */
@Composable
public fun <T> AbkIconSwap(
    target: T,
    modifier: Modifier = Modifier,
    durationMs: Int = 200,
    content: @Composable (T) -> Unit,
) {
    val transform = mirrorTransform(durationMs)
    AnimatedContent(
        targetState = target,
        modifier = modifier,
        transitionSpec = { transform },
        label = "abkIconSwap",
    ) { content(it) }
}

// ── buttons/ripple ───────────────────────────────────────────────────────

/**
 * A calm bloom under the finger while a control is held, ported from
 * `buttons/ripple` but aimed at ABK's flat surfaces.
 *
 * It is feedback, not decoration: it exists only while a press is in flight and
 * fades as it expands. Reduced motion jumps straight to the final alpha.
 */
@Composable
public fun Modifier.abkPressRipple(
    interactionSource: MutableInteractionSource,
    color: Color = AbkTheme.colors.ink,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val progress = remember { Animatable(0f) }
    // The specs are composable values; the effect that runs them is not.
    val bloom = abkTween<Float>(420, AbkMotion.EaseOut)
    val settle = abkTween<Float>(200, AbkMotion.EaseOut)
    LaunchedEffect(pressed) {
        if (pressed) {
            progress.snapTo(0f)
            progress.animateTo(1f, bloom)
        } else {
            progress.animateTo(0f, settle)
        }
    }
    val reach = progress.value
    return this.drawWithContent {
        drawContent()
        if (reach > 0f) {
            drawCircle(
                color = color.copy(alpha = 0.08f * (1f - reach)),
                radius = size.maxDimension * 0.5f * (0.4f + 0.6f * reach),
                center = center,
            )
        }
    }
}

// ── texts/counting-number ─────────────────────────────────────────────

/**
 * Text that rolls digit groups as they change, ported from
 * `texts/counting-number`.
 *
 * Only the groups that changed move: the thousands stay put while the units
 * tick, each changed group fades out upward and in from below inside a fixed
 * width, so the line never reflows mid-animation. A number smaller than 1000 is
 * one group and rolls whole.
 *
 * TalkBack follows the rendered text; with reduced motion every group is swapped
 * without travel, so the read-out is already final when it is announced.
 */
@Composable
public fun AbkCountingText(
    value: Int,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    durationMs: Int = AbkMotion.Base,
) {
    val groups = remember(value) { digitGroups(value) }
    val transform = mirrorTransform(durationMs)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        // `repeat` is inline, so its body runs in a composable scope; `forEachIndexed`
        // takes a plain lambda and could not call composables.
        repeat(groups.size) { index ->
            if (index > 0) {
                // A thin gap instead of a space inside the digits, so each group is its
                // own fixed-width slot and a change never moves its neighbours.
                Text("\u2009", style = style, color = color)
            }
            AnimatedContent(
                targetState = groups[index],
                transitionSpec = { transform },
                label = "abkCountingGroup",
            ) { shown -> Text(shown, style = style, color = color) }
        }
    }
}

/**
 * Splits a number into three-digit groups in reading order, the way Animate UI's
 * counter does, so only the group that changed animates. A negative number keeps
 * the minus sign on its leftmost group.
 */
public fun digitGroups(value: Int): List<String> {
    val digits = kotlin.math.abs(value).toString()
    val sign = if (value < 0) "\u2212" else ""
    // Groups start at the left edge: 12345 reads as 12 · 345, not 123 · 45, and the sign stays
    // attached to the leftmost group so it travels with the number.
    val firstGroupLength = digits.length % 3
    val firstLength = if (firstGroupLength == 0) 3 else firstGroupLength
    val groups = mutableListOf(digits.take(firstLength))
    var index = firstLength
    while (index < digits.length) {
        groups += digits.substring(index, minOf(index + 3, digits.length))
        index += 3
    }
    groups[0] = sign + groups[0]
    return groups
}

// ── effects/theme-toggler ────────────────────────────────────────────────

/**
 * A sun or moon glyph that turns like a coin when the theme changes, ported from
 * `effects/theme-toggler`.
 *
 * [dark] is the theme in force. "Follow system" has no third glyph of its own, so
 * it shows the theme it currently resolves to; the caller's label is what names
 * the choice, and the turn is skipped under reduced motion.
 */
@Composable
public fun AbkThemeGlyph(
    dark: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    color: Color = AbkTheme.colors.inkMuted,
) {
    val spin = remember { Animatable(if (dark) 1f else 0f) }
    // Read from the composition, not the effect: reduceMotion is a composable value.
    val reduced = AbkTheme.reduceMotion
    LaunchedEffect(dark, reduced) {
        if (reduced) spin.snapTo(if (dark) 1f else 0f)
        else spin.animateTo(if (dark) 1f else 0f, AbkMotionSpring)
    }
    Canvas(
        Modifier.size(size).rotate(spin.value * 180f),
    ) {
        val r = this.size.minDimension / 2f
        if (dark) {
            // A crescent: the lit disc with an offset oval cut out of it. A closed shape
            // with a hole rather than an outline, so it reads at 16dp as well as at 24dp.
            val disc = Path().apply { addOval(Rect(center, r * 0.8f)) }
            val cut = Path().apply {
                addOval(Rect(Offset(center.x + r * 0.55f, center.y - r * 0.4f), Size(r * 1.3f, r * 1.3f)))
            }
            drawPath(Path().apply { op(disc, cut, PathOperation.Difference) }, color)
        } else {
            drawCircle(color, radius = r * 0.42f)
            repeat(8) { i ->
                val a = i * (Math.PI / 4).toFloat()
                drawLine(
                    color = color,
                    start = Offset(center.x + cos(a) * r * 0.66f, center.y + sin(a) * r * 0.66f),
                    end = Offset(center.x + cos(a) * r * 0.92f, center.y + sin(a) * r * 0.92f),
                    strokeWidth = r * 0.13f,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

// ── effects/scroll-fade ─────────────────────────────────────────────────

/**
 * How much of a scrollable has slid under a sticky header, 0..1, ported from
 * `effects/scroll-fade`.
 *
 * Callers use it for a header shadow that fades in as content reaches it. The
 * header keeps its full text and contrast either way; the fade only softens the
 * edge between the two.
 */
public fun abkScrollEdgeAlpha(scrollOffsetPx: Float, thresholdPx: Float): Float =
    (scrollOffsetPx / thresholdPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
