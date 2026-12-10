package io.github.xingguangcuican6666.abk.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.composables.ui.components.Button
import com.composables.ui.components.ButtonSize
import com.composables.ui.components.ButtonStyle as LibraryButtonStyle
import com.composables.ui.components.IconButton
import com.composables.ui.components.Icon
import com.composeunstyled.LocalContentColor as UnstyledContentColor
import io.github.xingguangcuican6666.abk.ui.icons.AbkIcon
import io.github.xingguangcuican6666.abk.ui.theme.AbkShapes
import io.github.xingguangcuican6666.abk.ui.theme.AbkSpacing
import io.github.xingguangcuican6666.abk.ui.theme.AbkTheme

public enum class AbkButtonStyle { Primary, Secondary, Soft, Outline, Ghost, Danger, Sketch }
public enum class AbkSize { Small, Medium, Large }

/**
 * Text inherits Composables UI's content colour so it stays legible on whatever surface hosts it —
 * a filled button, a tone container, a raised card. Surfaces that map to a library role publish
 * their matching on-colour; surfaces built on ABK's own roles fall back to page ink instead of
 * the library's fixed text colour.
 */
@Composable
public fun AbkText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
    color: Color = UnstyledContentColor.current.takeOrElse { AbkTheme.colors.ink },
) {
    Text(text, modifier, color = color, style = style)
}

@Composable
public fun AbkHeading(text: String, modifier: Modifier = Modifier, large: Boolean = false) {
    AbkText(text, modifier.semantics { heading() }, if (large) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.titleLarge)
}

@Composable
public fun AbkEyebrow(text: String, modifier: Modifier = Modifier) {
    AbkText(text, modifier, MaterialTheme.typography.labelMedium, AbkTheme.colors.inkMuted)
}

@Composable
public fun AbkDivider(modifier: Modifier = Modifier) {
    com.composables.ui.components.HorizontalSeparator(modifier, color = AbkTheme.colors.line)
}

@Composable
public fun AbkPanel(
    modifier: Modifier = Modifier,
    grain: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = AbkTheme.colors
    Surface(modifier, shape = AbkShapes.Large, color = colors.raised, border = BorderStroke(1.dp, colors.line)) {
        Column(
            Modifier.then(if (grain) Modifier.abkPaperGrain(colors.inkFaint) else Modifier).padding(AbkSpacing.Xl),
            verticalArrangement = Arrangement.spacedBy(AbkSpacing.Md), content = content,
        )
    }
}

@Composable
public fun AbkCluster(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(AbkSpacing.Sm), verticalArrangement = Arrangement.spacedBy(AbkSpacing.Sm)) { content() }
}

@Composable
public fun AbkInlineCode(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.background(AbkTheme.colors.sunken, AbkShapes.Small).padding(horizontal = 5.dp, vertical = 2.dp),
        color = AbkTheme.colors.inkSoft, fontFamily = AbkTheme.monoFont, style = MaterialTheme.typography.bodyMedium)
}

@Composable
public fun AbkKeycap(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.border(1.dp, AbkTheme.colors.lineStrong, AbkShapes.Small).padding(horizontal = 6.dp, vertical = 2.dp),
        color = AbkTheme.colors.inkMuted, fontFamily = AbkTheme.monoFont, style = MaterialTheme.typography.bodySmall)
}

@Composable
public fun AbkHighlight(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.background(AbkTheme.colors.accent.container, AbkShapes.Small).padding(horizontal = 3.dp),
        color = AbkTheme.colors.accent.onContainer, style = MaterialTheme.typography.bodyLarge)
}

/**
 * ABK's button on top of Composables UI's `Button`.
 *
 * The library draws the press scale, the focus ring, the disabled alpha and the clip itself. Two
 * of its own choices do not survive the mapping: its 100dp pill corners and its neutral palette.
 * ABK therefore hands the wrapper an explicit ABK shape and ABK colours, and maps its seven web
 * styles onto the library's six while keeping the two ABK-only ones (Soft, Sketch) on the
 * secondary fill plus our own border.
 */
@Composable
public fun AbkButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: AbkButtonStyle = AbkButtonStyle.Secondary,
    size: AbkSize = AbkSize.Medium,
    enabled: Boolean = true,
    loading: Boolean = false,
    loadingDescription: String = "加载中",
    content: @Composable RowScope.() -> Unit,
) {
    val c = AbkTheme.colors
    val background = when (style) {
        AbkButtonStyle.Primary -> c.accent.color
        AbkButtonStyle.Danger -> c.danger.color
        AbkButtonStyle.Soft -> c.accent.container
        AbkButtonStyle.Secondary, AbkButtonStyle.Sketch -> c.raised
        else -> Color.Transparent
    }
    val foreground = when (style) {
        AbkButtonStyle.Primary -> c.accent.onColor
        AbkButtonStyle.Danger -> c.danger.onColor
        AbkButtonStyle.Soft -> c.accent.onContainer
        else -> c.ink
    }
    // ABK's corner language survives: the library's capsule is the one fixed decoration the
    // wrapper must override, and Sketch keeps its four uneven corners.
    val shape = if (style == AbkButtonStyle.Sketch) RoundedCornerShape(14.dp, 10.dp, 15.dp, 11.dp) else AbkShapes.Pill
    val interactions = remember { MutableInteractionSource() }
    // The library owns the 48dp touch height band; ABK still owns how much room the label gets,
    // because our three size names are the web's `sm` / default / `lg` gutters.
    val gutter = when (size) {
        AbkSize.Small -> 12.dp
        AbkSize.Medium -> 18.dp
        AbkSize.Large -> 24.dp
    }
    Button(
        onClick = onClick,
        modifier = modifier.defaultMinSize(minHeight = 48.dp)
            .then(if (loading) Modifier.semantics { stateDescription = loadingDescription } else Modifier),
        enabled = enabled && !loading,
        // Every ABK style carries its own fill below, so the library style only needs to supply
        // the neutral base: its Secondary is the one whose press layer stays quiet.
        style = LibraryButtonStyle.Secondary,
        shape = shape,
        buttonSize = when (size) {
            AbkSize.Small -> ButtonSize.Small
            AbkSize.Medium -> ButtonSize.Regular
            AbkSize.Large -> ButtonSize.Large
        },
        contentPadding = PaddingValues(horizontal = gutter, vertical = 2.dp),
        interactionSource = interactions,
        contentColor = foreground,
    ) {
        // The ABK fill covers the library's own secondary fill on exactly the button's bounds, so
        // the pressed/disabled layer stays visible underneath only where our fill is transparent.
        CompositionLocalProvider(UnstyledContentColor provides foreground) {
            Box(
                Modifier
                    .clip(shape)
                    .background(background, shape)
                    .then(abkButtonBorder(style, shape)),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (loading) AbkSpinner(
                        Modifier.padding(end = 8.dp), size = AbkSize.Small,
                        label = loadingDescription, color = foreground,
                    )
                    content()
                }
            }
        }
    }
}

/** ABK outlines belong to two of the seven styles; the rest close on their fill alone. */
@Composable
private fun abkButtonBorder(style: AbkButtonStyle, shape: androidx.compose.ui.graphics.Shape): Modifier {
    val c = AbkTheme.colors
    return when (style) {
        AbkButtonStyle.Outline -> Modifier.border(1.dp, c.lineStrong, shape)
        AbkButtonStyle.Sketch -> Modifier.border(1.dp, c.inkSoft, shape)
        AbkButtonStyle.Secondary -> Modifier.border(1.dp, c.line, shape)
        else -> Modifier
    }
}

@Composable
public fun AbkIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: AbkSize = AbkSize.Medium,
) {
    IconButton(
        onClick = onClick,
        modifier = modifier.defaultMinSize(48.dp, 48.dp),
        enabled = enabled,
        style = LibraryButtonStyle.Ghost,
        contentColor = if (enabled) AbkTheme.colors.inkSoft else AbkTheme.colors.inkFaint,
    ) {
        Icon(imageVector = icon, contentDescription = contentDescription, modifier = Modifier.size(if (size == AbkSize.Small) 18.dp else 22.dp))
    }
}

@Composable
public fun AbkAvatar(
    initials: String,
    modifier: Modifier = Modifier,
    size: AbkSize = AbkSize.Medium,
    online: Boolean? = null,
    statusDescription: String? = null,
) {
    val diameter = when (size) { AbkSize.Small -> 30.dp; AbkSize.Medium -> 40.dp; AbkSize.Large -> 56.dp }
    Box(modifier.then(if (statusDescription != null) Modifier.semantics { stateDescription = statusDescription } else Modifier)) {
        Box(Modifier.size(diameter).clip(CircleShape).background(AbkTheme.colors.accent.container), contentAlignment = Alignment.Center) {
            AbkText(initials, style = MaterialTheme.typography.titleMedium, color = AbkTheme.colors.accent.onContainer)
        }
        if (online != null) Box(Modifier.align(Alignment.BottomEnd).size(10.dp).border(2.dp, AbkTheme.colors.raised, CircleShape)
            .background(if (online) AbkTheme.colors.success.color else AbkTheme.colors.inkFaint, CircleShape))
    }
}
