package com.abk.kernel.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.abk.ui.AbkCheckbox
import dev.abk.ui.AbkSpinner

private val ActionShape = RoundedCornerShape(13.dp)
private val ActionPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)

// Keep RowScope slots for buttons containing icons, live task status and translated text.
@Composable
internal fun AppButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ActionShape,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    contentPadding: PaddingValues = ActionPadding,
    border: BorderStroke? = null,
    content: @Composable RowScope.() -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .965f else 1f, tween(if (pressed) 80 else 180))
    val fill = if (enabled) colors.containerColor else colors.disabledContainerColor
    val ink = when {
        !enabled -> colors.disabledContentColor
        fill == MaterialTheme.colorScheme.error -> MaterialTheme.colorScheme.onError
        else -> colors.contentColor
    }
    Row(modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).scale(scale).clip(shape)
        .background(fill).then(if (border != null) Modifier.border(border, shape) else Modifier)
        .clickable(source, null, enabled, role = Role.Button, onClick = onClick)
        .padding(contentPadding), horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically) {
        val row = this
        CompositionLocalProvider(LocalContentColor provides ink) {
            ProvideTextStyle(MaterialTheme.typography.labelLarge) { row.content() }
        }
    }
}

@Composable
internal fun AppOutlinedButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.outlinedButtonColors(),
    contentPadding: PaddingValues = ActionPadding, content: @Composable RowScope.() -> Unit
) = AppButton(onClick, modifier, enabled, colors = colors, contentPadding = contentPadding,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), content = content)

@Composable
internal fun AppTonalButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    shape: Shape = ActionShape, contentPadding: PaddingValues = ActionPadding,
    content: @Composable RowScope.() -> Unit
) = AppButton(onClick, modifier, enabled, shape, ButtonDefaults.filledTonalButtonColors(
    containerColor = MaterialTheme.colorScheme.primary.copy(alpha = .12f),
    contentColor = MaterialTheme.colorScheme.primary), contentPadding, content = content)

@Composable
internal fun AppTextButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.textButtonColors(),
    contentPadding: PaddingValues = PaddingValues(10.dp), content: @Composable RowScope.() -> Unit
) = AppButton(onClick, modifier, enabled, colors = colors, contentPadding = contentPadding, content = content)

@Composable
internal fun AppIconButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
                           content: @Composable () -> Unit) {
    AppButton(onClick, modifier.size(48.dp), enabled, CircleShape,
        ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current),
        PaddingValues(0.dp)) {
        if (LocalBarAction.current) {
            Box(Modifier.size(38.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = .065f),
                CircleShape), contentAlignment = Alignment.Center) { content() }
        } else content()
    }
}

@Composable
internal fun AppSpinner(modifier: Modifier = Modifier, color: Color = LocalContentColor.current,
                        strokeWidth: Dp = 2.dp) = AbkSpinner(modifier, color, strokeWidth)

@Composable
internal fun AppCheckbox(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, enabled: Boolean = true) {
    if (onCheckedChange == null) {
        // The entire row owns the click and semantics.
        Checkbox(checked, null, enabled = enabled)
    } else {
        AbkCheckbox("", checked, onCheckedChange, Modifier.widthIn(min = 48.dp).padding(start = 13.dp), enabled)
    }
}

@Composable
internal fun AppDialog(
    onDismissRequest: () -> Unit, confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null, icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null, text: (@Composable () -> Unit)? = null
) {
    val c = MaterialTheme.colorScheme
    AlertDialog(onDismissRequest = onDismissRequest, confirmButton = confirmButton,
        dismissButton = dismissButton, icon = icon, title = title, text = text,
        shape = MaterialTheme.shapes.extraLarge, containerColor = c.surfaceContainer,
        tonalElevation = 0.dp, iconContentColor = c.primary, titleContentColor = c.onSurface,
        textContentColor = c.onSurfaceVariant)
}

// Keep the platform text editor, including password transformations, IME actions,
// composition ranges and exposed menu anchors, with the same stroke as our panels.
@Composable
internal fun appFieldColors(): TextFieldColors {
    val c = MaterialTheme.colorScheme
    return OutlinedTextFieldDefaults.colors(
        focusedBorderColor = c.primary, unfocusedBorderColor = c.onSurface.copy(alpha = .18f),
        focusedContainerColor = c.primary.copy(alpha = .035f),
        unfocusedContainerColor = c.onSurface.copy(alpha = .025f),
        cursorColor = c.primary, unfocusedLabelColor = c.onSurfaceVariant
    )
}

@Composable
internal fun AppFilterChip(
    selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit, enabled: Boolean = true
) {
    val c = MaterialTheme.colorScheme
    val color by androidx.compose.animation.animateColorAsState(
        if (selected) c.primary else c.onSurfaceVariant, tween(160), label = "filter-color")
    val scale by animateFloatAsState(if (selected) 1f else .96f,
        androidx.compose.animation.core.spring(dampingRatio = .6f, stiffness = 650f))
    Box(Modifier.heightIn(min = 48.dp).toggleable(value = selected, enabled = enabled,
        role = Role.Checkbox, onValueChange = { onClick() }), Alignment.Center) {
        Box(Modifier.scale(scale).background(color.copy(alpha = .1f), CircleShape)
            .border(1.dp, color.copy(alpha = if (selected) .5f else .15f), CircleShape)
            .padding(horizontal = 14.dp, vertical = 7.dp)) {
            CompositionLocalProvider(LocalContentColor provides if (enabled) color else color.copy(alpha = .4f)) {
                ProvideTextStyle(MaterialTheme.typography.labelLarge, label)
            }
        }
    }
}
