package io.github.xingguangcuican6666.abk.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import io.github.xingguangcuican6666.abk.ui.theme.AbkShapes
import io.github.xingguangcuican6666.abk.ui.theme.AbkTheme
import io.github.xingguangcuican6666.abk.ui.theme.AbkTone

/**
 * Emphasis vocabulary, taken from the web catalogue's own words.
 *
 * The catalogue gives every page the same three emphasis devices, and only these three:
 * an accent eyebrow above a headline, one feature surface per page carrying the page's live
 * state, and figures set larger than body copy. A page that uses all three reads as one
 * design; a page that highlights each of its modules instead does not.
 */

/** Accent ink with the catalogue's wider tracking — `.eyebrow`, `.hero__eyebrow`. */
@Composable
private fun AccentEyebrow(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    AbkText(text, modifier, style.copy(letterSpacing = 0.08.em), AbkTheme.colors.accent.color)
}

/** The accent line above a page headline: where the page is, in one phrase. */
@Composable
public fun AbkPageEyebrow(text: String, modifier: Modifier = Modifier) {
    AccentEyebrow(text, MaterialTheme.typography.labelLarge, modifier)
}

/**
 * The one surface on a page that is allowed to look different: the state of the feature the
 * page is about, not a claim that a section is important. Same tone-container treatment as
 * [AbkAlert], so a state card and a problem alert read as one family.
 */
@Composable
public fun AbkFeatureSurface(
    modifier: Modifier = Modifier,
    tone: AbkTone = AbkTone.Accent,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = AbkTheme.colors.status(tone)
    Surface(
        modifier,
        shape = AbkShapes.Large,
        color = c.container,
        contentColor = c.onContainer,
        border = BorderStroke(1.dp, c.color.copy(alpha = 0.3f)),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

/** One labelled figure inside [AbkFigureRow]. */
public data class AbkFigure(val label: String, val value: String)

/** A row of labelled figures (`.stat`): label above, number below, separated by hairlines. */
@Composable
public fun AbkFigureRow(figures: List<AbkFigure>, modifier: Modifier = Modifier) {
    val foreground = LocalContentColor.current
    // The divider is the surface's own ink, not the page's hairline: inside a tone container the
    // neutral line colour disappears, and the separator has to stay visible on any tone.
    val divider = foreground.copy(alpha = 0.2f)
    val valueStyle = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum")
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        figures.forEachIndexed { index, figure ->
            if (index > 0) {
                Box(Modifier.width(1.dp).fillMaxHeight().background(divider))
            }
            Column(
                Modifier.weight(1f).then(if (index > 0) Modifier.padding(start = 16.dp) else Modifier),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    figure.label,
                    style = MaterialTheme.typography.bodySmall,
                    color = foreground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    figure.value,
                    style = valueStyle,
                    color = foreground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** A section head: accent eyebrow, title, and an optional line of description (`.section__head`). */
@Composable
public fun AbkSectionHead(
    title: String,
    modifier: Modifier = Modifier,
    eyebrow: String? = null,
    description: String? = null,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (eyebrow != null) AccentEyebrow(eyebrow, MaterialTheme.typography.labelMedium)
        AbkText(title, Modifier.semantics { heading() }, MaterialTheme.typography.titleLarge)
        if (description != null) {
            AbkText(description, style = MaterialTheme.typography.bodyMedium, color = AbkTheme.colors.inkMuted)
        }
    }
}

/** Secondary copy on a tone surface, dimmed from the surface's own foreground. */
@Composable
public fun AbkSurfaceSecondaryText(text: String, modifier: Modifier = Modifier) {
    AbkText(text, modifier, MaterialTheme.typography.bodyMedium, LocalContentColor.current.copy(alpha = 0.8f))
}
