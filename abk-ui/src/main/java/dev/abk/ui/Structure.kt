package dev.abk.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*

@Composable
fun AbkDivider(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(palette.line))
}

@Composable
fun AbkTopBar(title: String, modifier: Modifier = Modifier, leading: @Composable () -> Unit = {},
              actions: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
        leading()
        AbkText(title, Modifier.weight(1f).padding(horizontal = 12.dp), 19, weight = FontWeight.SemiBold)
        actions()
    }
}

@Composable
fun AbkSegments(items: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    require(selected in items.indices)
    val c = palette
    val index by animateFloatAsState(selected.toFloat(), tween(220))
    BoxWithConstraints(modifier.fillMaxWidth().background(c.line, RoundedCornerShape(14.dp))
        .padding(4.dp).selectableGroup()) {
        val step = maxWidth / items.size
        Box(Modifier.matchParentSize()) {
            Box(Modifier.offset { IntOffset((step.toPx() * index).toInt(), 0) }.width(step)
                .fillMaxHeight().background(c.panel, RoundedCornerShape(10.dp)))
        }
        Row {
            items.forEachIndexed { i, label ->
                Box(Modifier.weight(1f).heightIn(min = 48.dp)
                    .selectable(selected == i, role = Role.Tab) { onSelect(i) }, Alignment.Center) {
                    AbkText(label, size = 14, color = if (selected == i) c.ink else c.muted)
                }
            }
        }
    }
}

@Composable
fun AbkListItem(title: String, detail: String, modifier: Modifier = Modifier,
                onClick: (() -> Unit)? = null, trailing: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            AbkText(title)
            if (detail.isNotEmpty()) AbkText(detail, size = 12, color = palette.muted)
        }
        trailing()
    }
}

@Composable
fun AbkDisclosure(title: String, expanded: Boolean, onChange: (Boolean) -> Unit,
                  modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val angle by animateFloatAsState(if (expanded) 90f else 0f, tween(200))
    Column(modifier) {
        AbkListItem(title, "", Modifier.semantics {
            if (expanded) collapse { onChange(false); true } else expand { onChange(true); true }
        },
            onClick = { onChange(!expanded) }) { AbkText("›", Modifier.rotate(angle), 22, palette.muted) }
        AnimatedVisibility(expanded) { content() }
    }
}

@Composable
fun AbkDropdown(items: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    require(selected in items.indices)
    var open by remember { mutableStateOf(false) }
    val angle by animateFloatAsState(if (open) 180f else 0f, tween(180))
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val width = maxWidth
        Row(Modifier.fillMaxWidth().border(1.dp, if (open) palette.accent else palette.line,
            RoundedCornerShape(12.dp)).clickable(role = Role.Button) { open = !open }.padding(15.dp),
            verticalAlignment = Alignment.CenterVertically) {
            AbkText(items[selected], Modifier.weight(1f))
            AbkText("⌄", Modifier.rotate(angle))
        }
        if (open) Popup(alignment = Alignment.TopStart, onDismissRequest = { open = false },
            properties = PopupProperties(focusable = true)) {
            AbkPanel(Modifier.width(width)) {
                Column(Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState()).selectableGroup()) {
                    items.forEachIndexed { i, item ->
                        AbkRadio(item, i == selected, { open = false; onSelect(i) }, Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

@Composable
fun AbkBottomBar(
    items: List<String>, selected: Int, onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier, rail: Boolean = false, enabled: Boolean = true,
    icon: @Composable (index: Int, active: Boolean) -> Unit
) {
    require(selected in items.indices)
    val item: @Composable (Int, Modifier) -> Unit = { index, size ->
        val active = selected == index
        val offset by animateDpAsState(if (active) (-2).dp else 0.dp, tween(180))
        val tint by animateColorAsState(if (active) palette.accent else palette.muted, tween(180))
        val mark by animateDpAsState(if (active) 16.dp else 0.dp, tween(210))
        Column(size.selectable(active, enabled = enabled, role = Role.Tab) { onSelect(index) }
            .padding(horizontal = 2.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Box(Modifier.offset(y = offset)) { icon(index, active) }
            androidx.compose.foundation.text.BasicText(items[index],
                style = androidx.compose.ui.text.TextStyle(fontSize = 12.sp, color = tint,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Box(Modifier.width(mark).height(2.dp).background(tint, CircleShape))
        }
    }
    if (rail) {
        Column(modifier.selectableGroup().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)) {
            items.indices.forEach { item(it, Modifier.fillMaxWidth()) }
        }
    } else {
        Row(modifier.selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
            items.indices.forEach { item(it, Modifier.weight(1f)) }
        }
    }
}

@Composable
fun AbkSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize(), Alignment.BottomCenter) {
            Box(Modifier.matchParentSize().clickable(
                interactionSource = null, indication = null, onClick = onDismiss))
            var entered by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { entered = true }
            val translation by animateFloatAsState(if (entered) 0f else 1f, tween(240))
            Column(Modifier.fillMaxWidth().offset { IntOffset(0, (translation * 96.dp.toPx()).toInt()) }
                .alpha(1f - translation).background(palette.panel, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .navigationBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp)) {
                Box(Modifier.align(Alignment.CenterHorizontally).width(36.dp).height(4.dp)
                    .background(palette.line, CircleShape))
                Spacer(Modifier.height(14.dp))
                content()
            }
        }
    }
}
