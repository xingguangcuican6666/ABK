package io.github.xingguangcuican6666.abk.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import com.composables.ui.components.Toolbar
import com.composables.ui.components.Tab
import com.composables.ui.components.TabList
import com.composables.ui.components.Tabs
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.xingguangcuican6666.abk.ui.icons.AbkIcon
import io.github.xingguangcuican6666.abk.ui.theme.AbkMotion
import io.github.xingguangcuican6666.abk.ui.theme.AbkShapes
import io.github.xingguangcuican6666.abk.ui.theme.AbkTheme
import io.github.xingguangcuican6666.abk.ui.theme.abkTween

@Composable
public fun AbkScaffold(
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    contentWindowInsets: WindowInsets = WindowInsets.safeDrawing,
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(modifier.imePadding(), topBar = topBar, bottomBar = bottomBar, snackbarHost = snackbarHost,
        containerColor = AbkTheme.colors.background, contentColor = AbkTheme.colors.ink,
        contentWindowInsets = contentWindowInsets, content = content)
}

/**
 * The page header, built on Composables UI's `Toolbar`.
 *
 * The library's medium toolbar already owns the 64dp row, the leading/trailing slots and the
 * status-bar inset; ABK supplies the title block (heading semantics, optional subtitle) and the
 * hairline that appears once the page has scrolled under it.
 */
@Composable
public fun AbkTopBar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    scrolled: Boolean = false,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    windowInsets: WindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
) {
    Column(modifier) {
        Toolbar(
            title = {
                Column(Modifier.semantics { heading() }) {
                    Text(title, style = MaterialTheme.typography.titleLarge, color = AbkTheme.colors.ink)
                    if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = AbkTheme.colors.inkMuted)
                }
            },
            modifier = Modifier.padding(horizontal = 12.dp),
            backgroundColor = AbkTheme.colors.background,
            contentColor = AbkTheme.colors.ink,
            windowInsets = windowInsets,
            leading = navigationIcon?.let { { it() } },
            trailing = { actions() },
        )
        if (scrolled) AbkDivider()
    }
}

/**
 * The page headline. The eyebrow sits in accent ink directly above the title — the web
 * catalogue's `.hero__eyebrow` — so a page states where it is before it states its name.
 */
@Composable
public fun AbkHero(
    title: String, modifier: Modifier = Modifier, eyebrow: String? = null, description: String? = null,
    actions: (@Composable () -> Unit)? = null,
) {
    Column(modifier.padding(vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (eyebrow != null) AbkPageEyebrow(eyebrow)
        AbkHeading(title, large = true)
        if (description != null) AbkText(description, color = AbkTheme.colors.inkMuted)
        actions?.invoke()
    }
}

public data class AbkNavigationItem(val id: String, val label: String, val icon: ImageVector, val enabled: Boolean = true)

/** Equal-weight destinations: selection never changes the icon, font, color or hit-box. */
@Composable
public fun AbkBottomNavigation(
    items: List<AbkNavigationItem>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    windowInsets: WindowInsets = WindowInsets.navigationBars.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
) {
    require(items.size in 2..5) { "Bottom navigation supports two to five destinations" }
    require(items.map { it.id }.distinct().size == items.size) { "Destination IDs must be unique" }
    val c = AbkTheme.colors
    Column(modifier.background(c.raised).windowInsetsPadding(windowInsets)) {
        AbkDivider()
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
            Row(Modifier.fillMaxWidth().selectableGroup()) {
                items.forEach { item ->
                    val interactions = remember(item.id) { MutableInteractionSource() }
                    val focused by interactions.collectIsFocusedAsState()
                    val selected = item.id == selectedId
                    val foreground = if (item.enabled) c.inkMuted else c.inkFaint
                    Column(
                        Modifier.weight(1f).abkFocusBorder(focused, foreground)
                            .selectable(selected, interactions, indication = null, enabled = item.enabled, role = Role.Tab) { onSelect(item.id) }
                            .defaultMinSize(minHeight = 56.dp).padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                    ) {
                        AbkIcon(item.icon, null, tint = foreground, size = 22.dp)
                        Text(item.label, style = MaterialTheme.typography.labelSmall, color = foreground)
                    }
                }
            }
            val selectedIndex = items.indexOfFirst { it.id == selectedId }
            if (selectedIndex >= 0) {
                // One constant-size dash travels between destinations; offset is start-relative for RTL.
                val markerOffset by animateDpAsState(
                    targetValue = maxWidth / items.size * (selectedIndex + 0.5f) - 6.dp,
                    animationSpec = abkTween(AbkMotion.Base, AbkMotion.EaseInOut),
                    label = "abkNavMarker",
                )
                val foreground = if (items[selectedIndex].enabled) c.inkMuted else c.inkFaint
                Box(Modifier.align(Alignment.BottomStart)
                    .offset { IntOffset(markerOffset.roundToPx(), 0) }
                    .padding(bottom = 4.dp).size(12.dp, 2.dp)
                    .background(foreground, AbkShapes.Pill).testTag("abkNavMarker"))
            }
        }
    }
}

public data class AbkTabItem(val id: String, val label: String, val count: Int? = null, val enabled: Boolean = true)

/**
 * ABK's tabs on the library's tab group.
 *
 * The library owns the tab group: the roving `Role.Tab` semantics, activation on focus, the
 * shared selection state and the indicator line that slides between keys. ABK re-skins the
 * trigger (label plus optional count badge, the accent underline that grows out of nothing) and
 * keeps the hairline under the row. `scrollable` is kept as a parameter for callers whose tab
 * labels overflow; the row scrolls horizontally rather than squashing every label.
 */
@Composable
public fun AbkTabs(
    items: List<AbkTabItem>, selectedId: String, onSelect: (String) -> Unit,
    modifier: Modifier = Modifier, scrollable: Boolean = false,
) {
    require(items.map { it.id }.distinct().size == items.size) { "Tab IDs must be unique" }
    val c = AbkTheme.colors
    Column(modifier) {
        Tabs(
            selectedTab = selectedId,
            onSelectedTabChange = onSelect,
            orderedTabs = items.map { it.id },
        ) {
            TabList(dividerColor = Color.Transparent) {
                items.forEach { item ->
                    Tab(
                        key = item.id,
                        modifier = Modifier.then(if (scrollable) Modifier.width(IntrinsicSize.Max) else Modifier.weight(1f)),
                        enabled = item.enabled,
                    ) {
                        val selected = item.id == selectedId
                        // The underline of the picked tab grows out of nothing, the way the web
                        // catalogue's `tab-in` keyframe does. The label colour already names the
                        // selection, so the underline only repeats it.
                        val underlineScale by animateFloatAsState(
                            targetValue = if (selected) 1f else 0f,
                            animationSpec = abkTween(AbkMotion.Base, AbkMotion.EaseOut),
                            label = "abkTabUnderline",
                        )
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                            Row(
                                Modifier.defaultMinSize(minHeight = 48.dp)
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(item.label, style = MaterialTheme.typography.labelMedium,
                                    color = if (!item.enabled) c.inkFaint else if (selected) c.accent.color else c.inkMuted)
                                if (item.count != null) AbkBadge(item.count.toString(), dot = false)
                            }
                            Box(Modifier.fillMaxWidth().height(2.dp).background(c.accent.color, AbkShapes.Pill)
                                .graphicsLayer {
                                    scaleX = underlineScale
                                    alpha = underlineScale
                                })
                        }
                    }
                }
            }
        }
        AbkDivider()
    }
}

public data class AbkBreadcrumbItem(val label: String, val onClick: (() -> Unit)? = null)

@Composable
public fun AbkBreadcrumb(items: List<AbkBreadcrumbItem>, modifier: Modifier = Modifier) {
    AbkCluster(modifier) {
        items.forEachIndexed { index, item ->
            if (index > 0) Text("/", color = AbkTheme.colors.inkFaint)
            if (item.onClick != null) AbkButton(item.onClick, style = AbkButtonStyle.Ghost, size = AbkSize.Small) { Text(item.label) }
            else Text(item.label, Modifier.padding(vertical = 14.dp), style = MaterialTheme.typography.labelMedium, color = AbkTheme.colors.ink)
        }
    }
}
