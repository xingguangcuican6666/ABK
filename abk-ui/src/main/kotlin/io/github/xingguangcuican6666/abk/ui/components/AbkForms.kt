package io.github.xingguangcuican6666.abk.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.ui.components.DropdownMenu
import com.composables.ui.components.DropdownMenuItem
import com.composables.ui.components.DropdownMenuItemStyle
import com.composables.ui.components.DropdownMenuPanel
import com.composables.ui.components.Tab
import com.composables.ui.components.TabList
import com.composables.ui.components.Tabs
import com.composables.ui.components.TextField
import io.github.xingguangcuican6666.abk.ui.icons.AbkIcon
import io.github.xingguangcuican6666.abk.ui.icons.AbkIcons
import io.github.xingguangcuican6666.abk.ui.theme.AbkMotion
import io.github.xingguangcuican6666.abk.ui.theme.AbkShapes
import io.github.xingguangcuican6666.abk.ui.theme.AbkTheme
import io.github.xingguangcuican6666.abk.ui.theme.abkTween

@Composable
public fun AbkField(
    label: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    error: String? = null,
    optionalLabel: String? = null,
    content: @Composable () -> Unit,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = AbkTheme.colors.inkSoft)
            if (optionalLabel != null) Text(optionalLabel, style = MaterialTheme.typography.bodySmall, color = AbkTheme.colors.inkFaint)
        }
        content()
        if (error != null) Text(error, Modifier.semantics { this.error(error) }, color = AbkTheme.colors.danger.color, style = MaterialTheme.typography.bodySmall)
        else if (hint != null) Text(hint, color = AbkTheme.colors.inkMuted, style = MaterialTheme.typography.bodySmall)
    }
}

/**
 * ABK's field on top of Composables UI's `TextField`.
 *
 * The library's field is a `TextFieldState`-driven input that draws its own filled container,
 * focus ring and disabled alpha. ABK keeps its external, undecorated label in [AbkField] and uses
 * the field only for the box: the border, fill and danger tint animate from our own colours, and
 * the value round-trips through [value] so callers stay on the platform-neutral String contract.
 *
 * A non-empty [visualTransformation] is not supported yet: the library field has no output
 * transformation hook, and rewriting the buffer in place would corrupt the caller's text once a
 * masked rune is deleted. Callers that need a mask must wait for a field that exposes the hook.
 */
@Composable
public fun AbkTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    hint: String? = null,
    error: String? = null,
    optionalLabel: String? = null,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    @Suppress("UNUSED_PARAMETER") keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    prefix: (@Composable () -> Unit)? = null,
    suffix: (@Composable () -> Unit)? = null,
) {
    val c = AbkTheme.colors
    val state = rememberTextFieldStateFrom(value)
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    // The border colour, the border width and the fill all cross-fade into the focused state
    // over the fast duration, the way the web catalogue's `.input` does.
    val borderColor by animateColorAsState(
        targetValue = if (error != null) c.danger.color else if (focused) c.accent.color else c.lineStrong,
        animationSpec = abkTween(AbkMotion.Fast, AbkMotion.EaseOut),
        label = "abkFieldBorder",
    )
    val borderWidth by animateDpAsState(
        targetValue = if (focused) 2.dp else 1.dp,
        animationSpec = abkTween(AbkMotion.Fast, AbkMotion.EaseOut),
        label = "abkFieldBorderWidth",
    )
    val fill by animateColorAsState(
        targetValue = if (error != null) c.danger.container else if (focused) c.raised else c.input,
        animationSpec = abkTween(AbkMotion.Fast, AbkMotion.EaseOut),
        label = "abkFieldFill",
    )
    AbkField(label, modifier, hint, error, optionalLabel) {
        TextField(
            state = state,
            modifier = Modifier.fillMaxWidth().semantics {
                contentDescription = label
                if (error != null) this.error(error)
            },
            enabled = enabled,
            readOnly = readOnly,
            placeholder = if (placeholder.isEmpty()) null else ({ Text(placeholder, color = c.inkFaint, style = MaterialTheme.typography.bodyLarge) }),
            leading = prefix,
            trailing = suffix,
            shape = AbkShapes.Medium,
            backgroundColor = fill,
            contentColor = if (enabled) c.ink else c.inkFaint,
            placeholderColor = c.inkFaint,
            borderColor = borderColor,
            contentPadding = PaddingValues(horizontal = 12.dp),
            cursorBrush = SolidColor(c.accent.color),
            textStyle = MaterialTheme.typography.bodyLarge,
            lineLimits = if (singleLine) androidx.compose.foundation.text.input.TextFieldLineLimits.SingleLine else androidx.compose.foundation.text.input.TextFieldLineLimits.MultiLine(maxHeightInLines = maxLines),
            keyboardOptions = keyboardOptions,
            interactionSource = interactions,
        )
    }

    // Two directions, one buffer: a user edit moves the value up, an external change moves it
    // down. Comparing against the caller's value first keeps an echo from scrolling the caret.
    val currentValue by rememberUpdatedState(value)
    val currentOnChange by rememberUpdatedState(onValueChange)
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { text ->
            if (text != currentValue) currentOnChange(text)
        }
    }
    LaunchedEffect(state, value) {
        if (state.text.toString() != value) state.setTextAndPlaceCursorAtEnd(value)
    }
}

/** A remembered field state seeded from [value]; the caller's String stays the source of truth. */
@Composable
private fun rememberTextFieldStateFrom(value: String): TextFieldState =
    remember { TextFieldState(value) }

public data class AbkOption(val id: String, val label: String, val description: String? = null, val enabled: Boolean = true)

/**
 * ABK's select on top of Composables UI's dropdown.
 *
 * The trigger keeps the ABK field box (external label, 48dp row, chevron) and the panel is the
 * library's `DropdownMenuPanel`, so focus trapping, keyboard traversal and dismissal come from
 * the library. The selected row is marked with a check and announced as the trigger's state.
 */
@Composable
public fun AbkSelect(
    options: List<AbkOption>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "请选择",
    enabled: Boolean = true,
    hint: String? = null,
    error: String? = null,
) {
    require(options.map { it.id }.distinct().size == options.size) { "Option IDs must be unique" }
    var expanded by remember { mutableStateOf(false) }
    val selected = options.firstOrNull { it.id == selectedId }
    val c = AbkTheme.colors
    AbkField(label, modifier, hint, error) {
        DropdownMenu(
            expanded = expanded,
            onExpandedChange = { expanded = it },
            anchor = {
                Surface(
                    shape = AbkShapes.Medium, color = c.input,
                    border = BorderStroke(1.dp, if (error != null) c.danger.color else c.lineStrong),
                ) {
                    Row(Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                        .clickable(enabled = enabled, role = Role.Button) { expanded = true }
                        .semantics { contentDescription = label; stateDescription = selected?.label ?: placeholder }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        AbkText(selected?.label ?: placeholder, Modifier.weight(1f), color = if (enabled) c.ink else c.inkFaint)
                        AbkIcon(AbkIcons.Forward, null, Modifier.rotate(90f))
                    }
                }
            },
            panel = {
                DropdownMenuPanel {
                    options.forEach { option ->
                        DropdownMenuItem(
                            onClick = { expanded = false; onSelect(option.id) },
                            enabled = option.enabled,
                            style = DropdownMenuItemStyle.Default,
                            trailing = if (option.id == selectedId) ({ AbkIcon(AbkIcons.Check, null) }) else null,
                        ) {
                            AbkText(option.label, color = if (option.enabled) c.ink else c.inkFaint)
                        }
                    }
                }
            },
        )
    }
}

/**
 * ABK's checkbox on top of Composables UI's tri-state checkbox.
 *
 * The library's indicator needs one shared target, so the row carries the toggle and the
 * indicator only draws the state — the same split ABK used with Material's `TriStateCheckbox`,
 * and the one the host tests assert.
 */
@Composable
public fun AbkCheckbox(
    state: ToggleableState,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    enabled: Boolean = true,
) {
    Row(modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
        .triStateToggleable(state, enabled = enabled, role = Role.Checkbox, onClick = { onClick() })
        .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AbkChoiceIndicator(checked = state != ToggleableState.Off, indeterminate = state == ToggleableState.Indeterminate)
        ChoiceLabel(label, description, enabled, Modifier.weight(1f))
    }
}

@Composable
public fun AbkRadioOption(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    enabled: Boolean = true,
    card: Boolean = false,
) {
    val c = AbkTheme.colors
    Surface(modifier, color = if (card && selected) c.accent.container else if (card) c.raised else androidx.compose.ui.graphics.Color.Transparent,
        shape = AbkShapes.Large, border = if (card) BorderStroke(1.dp, if (selected) c.accent.color else c.line) else null) {
        Row(Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
            .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = if (card) 16.dp else 4.dp, vertical = if (card) 14.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // The row owns the touch target, so the ring keeps its 20dp visual size instead of a
            // 48dp touch box that pushes the label away from the mark.
            AbkRadioRing(selected, enabled)
            ChoiceLabel(label, description, enabled, Modifier.weight(1f))
        }
    }
}

@Composable
public fun AbkRadioGroup(
    options: List<AbkOption>, selectedId: String?, onSelect: (String) -> Unit,
    modifier: Modifier = Modifier, cards: Boolean = false,
) {
    require(options.map { it.id }.distinct().size == options.size) { "Option IDs must be unique" }
    Column(modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(if (cards) 8.dp else 0.dp)) {
        options.forEach { option ->
            AbkRadioOption(option.id == selectedId, { onSelect(option.id) }, option.label,
                description = option.description, enabled = option.enabled, card = cards)
        }
    }
}

@Composable
public fun AbkSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: AbkSize = AbkSize.Medium,
) {
    val c = AbkTheme.colors
    Row(modifier.defaultMinSize(minHeight = 48.dp)
        .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
        .padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        // The library switch is its own target; drawing it here would create a second one, so
        // the row keeps the toggle and the visual track is the shared ABK track.
        SwitchThumbTrack(checked, enabled, size)
        AbkText(label, color = if (enabled) c.ink else c.inkFaint)
    }
}

@Composable
public fun AbkSettingSwitch(
    title: String,
    description: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Row(modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp)
        .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
        .padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        ChoiceLabel(title, description, enabled, Modifier.weight(1f))
        SwitchThumbTrack(checked, enabled, AbkSize.Medium)
    }
}

/**
 * The visible switch. Composables UI's `Switch` owns the same geometry (44×24dp track, 20dp
 * thumb), so [abkSwitchMetrics] and the colours stay in one place and both wrappers read them.
 */
@Composable
internal fun SwitchThumbTrack(checked: Boolean, enabled: Boolean, size: AbkSize) {
    val c = AbkTheme.colors
    val small = size == AbkSize.Small
    val trackWidth = if (small) 40.dp else 48.dp
    val thumbSize = if (small) 16.dp else 20.dp
    val padding = 4.dp
    // The thumb slides to the other end of the track, the way the web catalogue's thumb
    // does with `translateX(20px)` on a spring curve.
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) trackWidth - padding * 2 - thumbSize else 0.dp,
        animationSpec = abkTween(AbkMotion.Base, AbkMotion.EaseSpring),
        label = "abkSwitchThumb",
    )
    val trackColor by animateColorAsState(
        targetValue = if (!enabled) c.sunken else if (checked) c.accent.color else c.lineStrong,
        animationSpec = abkTween(AbkMotion.Base, AbkMotion.EaseOut),
        label = "abkSwitchTrack",
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked && enabled) c.accent.onColor else c.raised,
        animationSpec = abkTween(AbkMotion.Base, AbkMotion.EaseOut),
        label = "abkSwitchThumbColor",
    )
    Box(Modifier.size(trackWidth, if (small) 24.dp else 28.dp)
        .background(trackColor, AbkShapes.Pill)
        .padding(padding)) {
        Box(Modifier.offset(x = thumbOffset).size(thumbSize).background(thumbColor, CircleShape))
    }
}

/**
 * ABK's slider on top of Composables UI's `Slider`.
 *
 * The label and the current value sit above the track; the library draws the track, the thumb
 * and the drag handling, so only those two texts and the reversed-track colours come from ABK.
 */
@Composable
public fun AbkSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    enabled: Boolean = true,
    valueLabel: String = value.toString(),
    onValueChangeFinished: (() -> Unit)? = null,
) {
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            AbkText(label, Modifier.weight(1f), MaterialTheme.typography.bodyMedium, AbkTheme.colors.inkMuted)
            AbkText(valueLabel, style = MaterialTheme.typography.bodyMedium, color = AbkTheme.colors.inkSoft)
        }
        com.composables.ui.components.Slider(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
            enabled = enabled,
            valueRange = valueRange,
            steps = steps,
            onValueChangeFinished = onValueChangeFinished,
        )
    }
}

/**
 * ABK's segmented control on top of Composables UI's `Tabs`.
 *
 * The library's tab list already provides roving focus, the tab role and the indicator line; ABK
 * only re-skins the row into its pill (selected pill on the raised surface) and keeps the equal
 * heights that a wrapping label needs.
 */
@Composable
public fun AbkSegmented(
    options: List<AbkOption>, selectedId: String?, onSelect: (String) -> Unit,
    modifier: Modifier = Modifier, size: AbkSize = AbkSize.Medium,
) {
    require(options.map { it.id }.distinct().size == options.size) { "Option IDs must be unique" }
    require(options.size in 2..4) { "Use tabs or select for more than four options" }
    val keys = options.map { it.id }
    val active = selectedId ?: keys.first()
    Surface(modifier, shape = AbkShapes.Pill, color = AbkTheme.colors.sunken, border = BorderStroke(1.dp, AbkTheme.colors.line)) {
        // The container takes the tallest label, and every pill stretches to it, so a wrapping
        // option never leaves its neighbours looking short.
        Row(Modifier.padding(4.dp).height(IntrinsicSize.Min)) {
            Tabs(selectedTab = active, onSelectedTabChange = onSelect, orderedTabs = keys) {
                TabList(Modifier.fillMaxWidth()) {
                    options.forEach { option ->
                        val selected = option.id == active
                        // The pill and the label cross-fade into the selected state, the way the
                        // web catalogue's segmented control does over its fast duration.
                        val fill by animateColorAsState(
                            targetValue = if (selected) AbkTheme.colors.raised else androidx.compose.ui.graphics.Color.Transparent,
                            animationSpec = abkTween(AbkMotion.Fast, AbkMotion.EaseOut),
                            label = "abkSegmentedFill",
                        )
                        val label by animateColorAsState(
                            targetValue = if (!option.enabled) AbkTheme.colors.inkFaint
                            else if (selected) AbkTheme.colors.ink else AbkTheme.colors.inkMuted,
                            animationSpec = abkTween(AbkMotion.Fast, AbkMotion.EaseOut),
                            label = "abkSegmentedLabel",
                        )
                        Tab(
                            key = option.id,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            enabled = option.enabled,
                            indication = null,
                            icon = null,
                        ) {
                            Box(Modifier.fillMaxHeight().fillMaxWidth()
                                .background(fill, AbkShapes.Pill)
                                .defaultMinSize(minHeight = 48.dp)
                                .padding(horizontal = 8.dp, vertical = if (size == AbkSize.Small) 6.dp else 10.dp),
                                contentAlignment = Alignment.Center) {
                                Text(
                                    option.label,
                                    style = if (size == AbkSize.Small) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                                    color = label,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The 20dp radio ring. It is drawn rather than borrowed from the library because the option row
 * already owns the single selectable target; the library radio would add a second one.
 */
@Composable
private fun AbkRadioRing(selected: Boolean, enabled: Boolean) {
    val c = AbkTheme.colors
    val ringColor by animateColorAsState(
        targetValue = when {
            !enabled -> c.inkFaint
            selected -> c.accent.color
            else -> c.lineStrong
        },
        animationSpec = abkTween(AbkMotion.Fast, AbkMotion.EaseOut),
        label = "abkRadioRing",
    )
    val dotFade = abkTween<Float>(AbkMotion.Fast, AbkMotion.EaseOut)
    Box(Modifier.size(20.dp).border(2.dp, ringColor, CircleShape), contentAlignment = Alignment.Center) {
        AnimatedContent(
            targetState = selected,
            transitionSpec = { fadeIn(dotFade) togetherWith fadeOut(dotFade) },
            label = "abkRadioDot",
        ) { on ->
            if (on) Box(Modifier.size(10.dp).background(if (enabled) c.accent.color else c.inkFaint, CircleShape))
        }
    }
}

/**
 * The 20dp checkbox mark. The library's `Checkbox` and `TriStateCheckbox` both want the toggle
 * themselves, which would nest inside the row's target, so the box is drawn from the same colours
 * and the row keeps the only toggle.
 */
@Composable
private fun AbkChoiceIndicator(checked: Boolean, indeterminate: Boolean) {
    val c = AbkTheme.colors
    val fill by animateColorAsState(
        targetValue = if (checked) c.accent.color else c.sunken,
        animationSpec = abkTween(AbkMotion.Fast, AbkMotion.EaseOut),
        label = "abkCheckFill",
    )
    Box(
        Modifier.size(20.dp).background(fill, AbkShapes.Small)
            .border(1.dp, if (checked) c.accent.color else c.lineStrong, AbkShapes.Small),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            AbkIcon(
                if (indeterminate) AbkIcons.Dot else AbkIcons.Check, null,
                tint = c.accent.onColor, size = if (indeterminate) 12.dp else 14.dp,
            )
        }
    }
}

@Composable
private fun ChoiceLabel(label: String, description: String?, enabled: Boolean, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        AbkText(label, color = if (enabled) AbkTheme.colors.ink else AbkTheme.colors.inkFaint)
        if (description != null) AbkText(description, style = MaterialTheme.typography.bodySmall, color = AbkTheme.colors.inkMuted)
    }
}
