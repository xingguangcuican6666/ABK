package io.github.xingguangcuican6666.abk.ui.components

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.composables.ui.components.BottomSheet
import com.composables.ui.components.DropdownMenu
import com.composables.ui.components.DropdownMenuAlignment
import com.composables.ui.components.DropdownMenuLabel
import com.composables.ui.components.DropdownMenuItem
import com.composables.ui.components.DropdownMenuItemStyle
import com.composables.ui.components.DropdownMenuPanel
import com.composables.ui.components.DropdownMenuSeparator
import com.composables.ui.components.DropdownMenuSide
import com.composables.ui.components.Tooltip
import com.composables.ui.components.TooltipAlignment
import com.composables.ui.components.TooltipPanel
import com.composables.ui.components.TooltipSide
import com.composables.ui.components.rememberBottomSheetState
import io.github.xingguangcuican6666.abk.ui.icons.AbkIcon
import io.github.xingguangcuican6666.abk.ui.icons.AbkIcons
import io.github.xingguangcuican6666.abk.ui.theme.AbkShapes
import io.github.xingguangcuican6666.abk.ui.theme.AbkSpacing
import io.github.xingguangcuican6666.abk.ui.theme.AbkTheme
import io.github.xingguangcuican6666.abk.ui.theme.AbkMotion
import io.github.xingguangcuican6666.abk.ui.theme.AbkTone
import io.github.xingguangcuican6666.abk.ui.theme.abkTween
import com.composeunstyled.DialogPanel
import com.composeunstyled.DialogProperties
import com.composeunstyled.Scrim
import com.composeunstyled.UnstyledDialog

/**
 * ABK's dialog on top of Composables UI's dialog machinery.
 *
 * The library owns the modal layer: its scrim, its focus trap, the Enter/Escape handling and the
 * scale-in panel. What it does not own is ABK's content language — a tone glyph beside the
 * heading, a close control TalkBack can name, and a flow row of actions instead of stacked
 * full-width buttons. The wrapper therefore uses the generic overload, tells the library the
 * pane title, and draws the header and footer itself.
 */
@Composable
public fun AbkDialog(
    title: String,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    wide: Boolean = false,
    dismissDescription: String = "关闭对话框",
    dismissOnBackPress: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    tone: AbkTone? = null,
    actions: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = AbkTheme.colors
    // The library's AlertDialog fixes the panel padding and the pane-title placement; ABK's
    // header owns both, so the modal machinery (scrim, focus, dismiss gestures) is taken
    // directly and the panel is drawn here.
    UnstyledDialog(
        visible = true,
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(dismissOnBackPress, dismissOnClickOutside),
        overlay = {
            Scrim(scrimColor = c.scrim)
        },
    ) {
        Box(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 24.dp), contentAlignment = Alignment.Center) {
            DialogPanel(
                modifier = modifier.widthIn(max = if (wide) 640.dp else 420.dp)
                    .clip(AbkShapes.ExtraLarge)
                    .background(c.raised)
                    .border(1.dp, c.line, AbkShapes.ExtraLarge),
                paneTitle = title,
                enter = fadeIn(abkTween(AbkMotion.Base, AbkMotion.EaseOut)) +
                    scaleIn(abkTween(AbkMotion.Base, AbkMotion.EaseSpring), initialScale = 0.97f),
            ) {
                // The panel caps its own height so the body scrolls and the header and actions
                // stay where the thumb expects them.
                Column(Modifier.heightIn(max = 560.dp)) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = AbkSpacing.Xl, end = AbkSpacing.Sm, top = AbkSpacing.Sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // The mark sits beside the title, not above it, so long titles wrap under themselves.
                        // It is outlined rather than a filled disc so the glyph, not a coloured badge, names the state.
                        if (tone != null) AbkStatusGlyph(tone, Modifier.padding(end = 10.dp), size = 24.dp)
                        AbkText(title, Modifier.weight(1f).semantics { heading() }, MaterialTheme.typography.titleLarge)
                        AbkIconButton(AbkIcons.Close, dismissDescription, onDismissRequest)
                    }
                    Column(
                        Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                            .padding(horizontal = AbkSpacing.Xl, vertical = AbkSpacing.Md),
                        verticalArrangement = Arrangement.spacedBy(AbkSpacing.Md), content = content,
                    )
                    FlowRow(
                        Modifier.fillMaxWidth().padding(AbkSpacing.Xl),
                        horizontalArrangement = Arrangement.spacedBy(AbkSpacing.Sm, Alignment.End),
                        verticalArrangement = Arrangement.spacedBy(AbkSpacing.Sm),
                    ) { actions() }
                }
            }
        }
    }
}

/** ABK surfaces never lift: overlays reuse a fully transparent shadow so the token type holds. */
@Composable
internal fun abkOverlayShadow(): Shadow = Shadow(
    radius = 0.dp, color = Color.Transparent, offset = DpOffset(0.dp, 0.dp), alpha = 0f,
)

/**
 * ABK's bottom sheet on the library's sheet. The library supplies the detents, the drag handle,
 * the scrim and the dismiss gesture; ABK keeps its header (heading, optional description and a
 * named close control) and its divider-plus-actions footer, and its body scrolls inside.
 */
@Composable
public fun AbkBottomSheet(
    title: String,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    dismissDescription: String = "关闭弹层",
    actions: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = AbkTheme.colors
    val state = rememberBottomSheetState()
    LaunchedEffect(Unit) { state.show() }
    BottomSheet(
        state = state,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        toolbar = {
            Row(
                Modifier.fillMaxWidth().padding(start = AbkSpacing.Xl, end = AbkSpacing.Sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    AbkHeading(title)
                    if (description != null) {
                        AbkText(description, style = MaterialTheme.typography.bodyMedium, color = c.inkMuted)
                    }
                }
                AbkIconButton(AbkIcons.Close, dismissDescription, onDismissRequest)
            }
        },
        footer = {
            AbkDivider()
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = AbkSpacing.Xl, vertical = AbkSpacing.Md),
                horizontalArrangement = Arrangement.spacedBy(AbkSpacing.Sm),
                verticalArrangement = Arrangement.spacedBy(AbkSpacing.Sm),
            ) { actions() }
        },
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
        backgroundColor = c.raised,
        contentColor = c.ink,
        contentPadding = PaddingValues(horizontal = AbkSpacing.Xl, vertical = AbkSpacing.Lg),
        shadow = abkOverlayShadow(),
    ) {
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(AbkSpacing.Md), content = content,
        )
    }
}

public sealed interface AbkMenuEntry {
    public data class Action(
        val id: String, val label: String, val icon: ImageVector? = null, val shortcut: String? = null,
        val enabled: Boolean = true, val danger: Boolean = false,
    ) : AbkMenuEntry
    public data class Label(val text: String) : AbkMenuEntry
    public data object Divider : AbkMenuEntry
}

/**
 * ABK's menu over the library's anchored dropdown.
 *
 * The library brings positioning against the anchor, the scale/fade entrance, and the roving
 * focus between items. [anchor] is the trigger itself: pass the button (or row) that opens the
 * menu, and the panel opens on the side the library picks without clipping off-screen. The host
 * still owns the expansion flag; an item click dismisses before reporting its action so the
 * caller never acts on a menu that is still visible.
 */
@Composable
public fun AbkMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    entries: List<AbkMenuEntry>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    anchor: @Composable () -> Unit,
) {
    val c = AbkTheme.colors
    val actions = entries.filterIsInstance<AbkMenuEntry.Action>()
    require(actions.map { it.id }.distinct().size == actions.size) { "Menu action IDs must be unique" }
    DropdownMenu(
        expanded = expanded,
        // Outside taps and Escape only ever ask to close; the host stays the single source of truth.
        onExpandedChange = { if (!it) onDismissRequest() },
        modifier = modifier,
        side = DropdownMenuSide.Bottom,
        alignment = DropdownMenuAlignment.Start,
        sideOffset = 4.dp,
        panel = {
            DropdownMenuPanel(
                shape = AbkShapes.Medium,
                backgroundColor = c.raised,
                contentColor = c.ink,
                shadow = abkOverlayShadow(),
                minWidth = 184.dp,
                maxWidth = 320.dp,
                enter = fadeIn(tween(80, easing = LinearOutSlowInEasing)) +
                    scaleIn(tween(120, easing = LinearOutSlowInEasing), initialScale = 0.96f),
                exit = fadeOut(tween(70)) + scaleOut(tween(70), targetScale = 0.99f),
            ) {
                entries.forEach { entry ->
                    when (entry) {
                        is AbkMenuEntry.Label -> DropdownMenuLabel(Modifier.semantics { heading() }) {
                            AbkText(entry.text, style = MaterialTheme.typography.labelSmall, color = c.inkMuted)
                        }
                        AbkMenuEntry.Divider -> DropdownMenuSeparator()
                        is AbkMenuEntry.Action -> DropdownMenuItem(
                            // Dismiss first, then report: the host's action runs against a menu
                            // that is already leaving, matching the ABK ordering rule.
                            onClick = { onDismissRequest(); onSelect(entry.id) },
                            closeOnClick = false,
                            enabled = entry.enabled,
                            style = if (entry.danger) DropdownMenuItemStyle.Destructive else DropdownMenuItemStyle.Default,
                            leading = entry.icon?.let { icon -> { AbkIcon(icon, null) } },
                            trailing = entry.shortcut?.let { shortcut -> { AbkKeycap(shortcut) } },
                        ) {
                            AbkText(entry.label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        },
        anchor = anchor,
    )
}

/** Where an ABK tooltip rests relative to its anchor. */
public enum class AbkTooltipSide { Top, Bottom }

/**
 * A tooltip on the library's tooltip. The library owns the long-press timing and the anchor
 * hosting; ABK owns the ink-on-paper bubble so it reads as a caption, never as a card.
 */
@Composable
public fun AbkTooltip(
    text: String,
    modifier: Modifier = Modifier,
    side: AbkTooltipSide = AbkTooltipSide.Top,
    content: @Composable () -> Unit,
) {
    val c = AbkTheme.colors
    Tooltip(
        side = if (side == AbkTooltipSide.Top) TooltipSide.Top else TooltipSide.Bottom,
        alignment = TooltipAlignment.Center,
        sideOffset = 8.dp,
        panel = {
            TooltipPanel(
                modifier = modifier,
                shape = AbkShapes.Small,
                backgroundColor = c.ink,
                contentColor = c.raised,
                outlineColor = c.lineStrong,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            ) {
                AbkText(text, style = MaterialTheme.typography.bodySmall, color = c.raised)
            }
        },
        anchor = content,
    )
}
