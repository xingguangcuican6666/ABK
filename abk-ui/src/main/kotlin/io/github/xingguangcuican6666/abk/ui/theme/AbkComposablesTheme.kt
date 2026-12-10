package io.github.xingguangcuican6666.abk.ui.theme

import androidx.compose.foundation.Indication
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.composables.compose.ripple.rememberRippleIndication
import com.composables.ui.theme.ColorScheme
import com.composables.ui.theme.InteractionMode
import com.composables.ui.theme.LocalColorScheme
import com.composables.ui.theme.LocalInteractionMode
import com.composables.ui.theme.alphas
import com.composables.ui.theme.backgroundColor
import com.composables.ui.theme.borderColor
import com.composables.ui.theme.buttonShape
import com.composables.ui.theme.colors
import com.composables.ui.theme.controlColor
import com.composables.ui.theme.destructiveColor
import com.composables.ui.theme.dialogShape
import com.composables.ui.theme.disabledAlpha
import com.composables.ui.theme.fieldColor
import com.composables.ui.theme.fieldShape
import com.composables.ui.theme.indications
import com.composables.ui.theme.inverseIndication
import com.composables.ui.theme.largeShape
import com.composables.ui.theme.mediumShape
import com.composables.ui.theme.menuShape
import com.composables.ui.theme.mutedColor
import com.composables.ui.theme.onBackgroundColor
import com.composables.ui.theme.onControlColor
import com.composables.ui.theme.onDestructiveColor
import com.composables.ui.theme.onFieldColor
import com.composables.ui.theme.onPanelColor
import com.composables.ui.theme.onPrimaryColor
import com.composables.ui.theme.onSecondaryColor
import com.composables.ui.theme.onSelectedControlColor
import com.composables.ui.theme.overlayShadow
import com.composables.ui.theme.panelColor
import com.composables.ui.theme.primaryColor
import com.composables.ui.theme.raisedShadow
import com.composables.ui.theme.ringColor
import com.composables.ui.theme.scrimColor
import com.composables.ui.theme.secondaryColor
import com.composables.ui.theme.selectedControlColor
import com.composables.ui.theme.shadows
import com.composables.ui.theme.shapes
import com.composables.ui.theme.sheetShape
import com.composables.ui.theme.smallShape
import com.composables.ui.theme.switchSelectedTrackColor
import com.composables.ui.theme.switchThumbColor
import com.composables.ui.theme.switchTrackColor
import com.composables.ui.theme.textSelectionColors
import com.composables.ui.theme.thumbColor
import com.composeunstyled.theme.ThemeToken
import com.composeunstyled.theme.ThemeProperty
import com.composeunstyled.theme.buildTheme

/*
 * The bridge between ABK's palette and Composables UI's token system.
 *
 * Composables UI draws every control from named tokens (`colors.primary`, `shapes.field`, the
 * `shadows` pair) resolved through its own theme. ABK owns the colours: the Material-You roles,
 * the fixed-seed fallback and the separate success / warning palettes all live in [AbkColors].
 * This file only *maps* the one to the other, so a control taken from the library never brings
 * the library's own neutral palette (or its 100dp pill buttons) along with it.
 *
 * Two consequences are deliberate:
 *
 * - The mapping runs inside a composable, so it re-runs whenever the palette changes (dark
 *   mode, Monet, a new seed). Nothing here caches a colour across that change.
 * - Composables UI's components mix these tokens with some of their own fixed values — the
 *   selected-navigation halo, the underlined tab, the switch track's hairline border. ABK
 *   therefore does not hand raw library components to screens; it wraps the ones whose fixed
 *   decoration contradicts our design rules in [io.github.xingguangcuican6666.abk.ui.components].
 *   This theme still has to be present, because every wrapper builds on those components.
 */

/** Token values resolved from the current ABK palette; one instance per light/dark pair. */
private data class AbkBridgeValues(
    val background: Color,
    val onBackground: Color,
    val panel: Color,
    val onPanel: Color,
    val muted: Color,
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val onSecondary: Color,
    val control: Color,
    val onControl: Color,
    val selectedControl: Color,
    val onSelectedControl: Color,
    val border: Color,
    val field: Color,
    val onField: Color,
    val destructive: Color,
    val onDestructive: Color,
    val ring: Color,
    val scrim: Color,
    val dark: Boolean,
)

private fun badgeFor(tone: AbkTone, c: AbkColors): Triple<Color, Color, Color> = when (tone) {
    AbkTone.Neutral -> Triple(c.sunken, c.inkSoft, c.line)
    AbkTone.Accent -> Triple(c.accent.container, c.accent.onContainer, c.accent.color)
    AbkTone.Success -> Triple(c.success.container, c.success.onContainer, c.success.color)
    AbkTone.Warning -> Triple(c.warning.container, c.warning.onContainer, c.warning.color)
    AbkTone.Danger -> Triple(c.danger.container, c.danger.onContainer, c.danger.color)
    AbkTone.Info -> Triple(c.info.container, c.info.onContainer, c.info.color)
}

/** The theme composable every screen inside [AbkTheme] is wrapped in. */
internal val AbkComposablesBridge = buildTheme {
    val c = AbkTheme.colors
    // `background` is the page surface; on a user wallpaper the shell paints the translucent
    // tint instead, and panels stay opaque so text keeps its contrast over the image.
    val values = AbkBridgeValues(
        background = c.background,
        onBackground = c.ink,
        panel = c.raised,
        onPanel = c.ink,
        muted = c.inkMuted,
        // Selection is ABK's ink-on-paper role, not the Material primary: a selected tab or a
        // checked control must never borrow the accent that also means "link" elsewhere.
        primary = c.ink,
        onPrimary = c.raised,
        primaryContainer = c.accent.container,
        onPrimaryContainer = c.accent.onContainer,
        secondary = c.sunken,
        onSecondary = c.ink,
        control = c.sunken,
        onControl = c.inkMuted,
        selectedControl = c.accent.container,
        onSelectedControl = c.accent.onContainer,
        border = c.line,
        field = c.input,
        onField = c.ink,
        destructive = c.danger.color,
        onDestructive = c.danger.onColor,
        ring = c.accent.color,
        scrim = c.scrim,
        dark = c.material.surface.luminanceIsDark(),
    )

    properties[colors] = mapOf(
        backgroundColor to values.background,
        onBackgroundColor to values.onBackground,
        panelColor to values.panel,
        onPanelColor to values.onPanel,
        mutedColor to values.muted,
        primaryColor to values.primary,
        onPrimaryColor to values.onPrimary,
        secondaryColor to values.secondary,
        onSecondaryColor to values.onSecondary,
        controlColor to values.control,
        onControlColor to values.onControl,
        thumbColor to values.panel,
        switchTrackColor to values.control,
        // A checked switch reads as "selected", the same truth a selected tab tells; it is
        // not a primary action and must not read like one.
        switchSelectedTrackColor to values.primary,
        switchThumbColor to values.panel,
        selectedControlColor to Color.Transparent,
        onSelectedControlColor to values.onSelectedControl,
        destructiveColor to values.destructive,
        onDestructiveColor to values.onDestructive,
        borderColor to values.border,
        fieldColor to values.field,
        onFieldColor to values.onField,
        scrimColor to values.scrim,
        ringColor to values.ring,
    )

    // ABK's own corner language: 12dp fields and cards, 18dp dialogs and sheets. Composables
    // UI's 100dp pill buttons are replaced by our token shape — a control is a rounded
    // rectangle here, never a capsule.
    properties[shapes] = mapOf(
        smallShape to AbkShapes.Small,
        mediumShape to AbkShapes.Medium,
        largeShape to AbkShapes.Large,
        buttonShape to AbkShapes.Medium,
        dialogShape to AbkShapes.Large,
        sheetShape to RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
        menuShape to AbkShapes.Medium,
        fieldShape to AbkShapes.Medium,
    )

    // ABK surfaces are flat: separation comes from the hairline and the sunken fill, never
    // from a drop shadow. The library asks for a shadow on its dialogs and menu panels; a
    // fully transparent one keeps the token type intact without drawing anything.
    val noShadow = Shadow(
        radius = 0.dp,
        color = Color.Transparent,
        offset = DpOffset(0.dp, 0.dp),
        alpha = 0f,
    )
    properties[shadows] = mapOf(
        raisedShadow to noShadow,
        overlayShadow to noShadow,
    )

    properties[alphas] = mapOf(disabledAlpha to 0.38f)

    properties[textSelectionColors] = mapOf(
        com.composables.ui.theme.defaultTextSelectionColors to TextSelectionColors(
            handleColor = c.accent.color,
            backgroundColor = c.accent.color.copy(alpha = 0.3f),
        ),
    )

    // The two indication tokens the library reads by name are typed `Indication`, while the
    // ripple factory returns a node factory; the cast is the bridge between the two.
    val ripple = rememberRippleIndication(c.ink.copy(alpha = 0.08f)) as Indication
    val inverseRipple = rememberRippleIndication(c.raised.copy(alpha = 0.12f)) as Indication
    this.defaultIndication = ripple
    properties[indications] = mapOf(
        com.composables.ui.theme.defaultIndication to ripple,
        inverseIndication to inverseRipple,
    )

    defaultTextStyle = TextStyle(
        fontFamily = AbkFonts.Hand,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Normal,
    )
    defaultContentColor = c.ink

    extend { content ->
        CompositionLocalProvider(
            // The phone in hand is a touch target first: every library control takes its
            // finger-sized height (48dp buttons, 24dp switch track) instead of its pointer one.
            LocalInteractionMode provides InteractionMode.Touch,
            LocalColorScheme provides if (values.dark) ColorScheme.Dark else ColorScheme.Light,
        ) { content() }
    }
}

/** Convenience for hosts that resolve tokens by hand; mirrors [AbkTheme.colors]. */
@Composable
@ReadOnlyComposable
internal fun abkBridgeColors(): AbkColors = AbkTheme.colors

/** True when a surface colour is closer to black than to white. */
internal fun Color.luminanceIsDark(): Boolean = (0.2126f * red + 0.7152f * green + 0.0722f * blue) < 0.5f

/** A hairline that stays visible on any surface the tone drawing sits on. */
internal fun lineOn(surface: Color): Color =
    if (surface.luminanceIsDark()) Color.White.copy(alpha = 0.18f) else Color.Black.copy(alpha = 0.12f)

/**
 * The tone triplet used by status chips and the tone surfaces that echo them. Kept beside the
 * theme so a chip and the card it sits on always come from the same mapping.
 */
@Composable
@ReadOnlyComposable
internal fun abkToneColors(tone: AbkTone): Triple<Color, Color, Color> =
    badgeFor(tone, AbkTheme.colors)
