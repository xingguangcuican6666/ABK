package com.abk.kernel.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.abk.kernel.data.model.KernelBuildConfig
import com.abk.kernel.ui.components.appFieldColors
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.abk.kernel.data.model.FormNode
import com.abk.kernel.data.model.ReviewItem
import com.abk.kernel.R
import androidx.compose.ui.res.stringResource
import com.abk.kernel.data.model.FormSnapshot
import kotlin.math.roundToInt

internal val LocalOverlayEvent = compositionLocalOf<((FormNode, String?) -> Unit)?> { null }
internal val LocalRouteSummaries = compositionLocalOf<Map<String, String>> { emptyMap() }

@Composable
internal fun OverlayControls(
    nodes: List<FormNode>, form: FormSnapshot, config: KernelBuildConfig, change: (String, String) -> Unit,
    native: @Composable (String) -> Unit
) {
    nodes.forEachIndexed { index, node ->
        if (node.type == "navigation" && node.actions.single().route !in form.routes) return@forEachIndexed
        key(node.id.ifEmpty { "$index-${node.type}-${node.title}" }) {
            val value = form.values[node.id].orEmpty()
            val enabled = node.id !in form.disabled
            val title = node.title + if (node.required) " *" else ""
            val event = LocalOverlayEvent.current
            val set: (String) -> Unit = {
                if (event != null && node.actions.isNotEmpty()) event(node, it) else change(node.id, it)
            }
            when (node.style) {
                "icon_cards" -> {
                    if (title.isNotBlank()) Text(title, style = MaterialTheme.typography.labelLarge)
                    node.options.forEach { option ->
                        WizardIconChoice(option.label, option.description, overlayIcon(option.icon ?: "build"),
                            option.value == value, enabled) { set(option.value) }
                    }
                }
                "choice_panel" -> WizardPanel {
                    if (title.isNotBlank()) Text(title, style = MaterialTheme.typography.labelLarge)
                    node.options.forEach { option ->
                        WizardRootChoice(option.label, option.description, option.value == value,
                            "${node.id}-${option.value}", enabled) { set(option.value) }
                    }
                }
                "chips" -> {
                    if (title.isNotBlank()) Text(title, style = MaterialTheme.typography.labelLarge)
                    val selected = value.split(',').filter(String::isNotBlank).toSet()
                    FlowRow(maxItemsInEachRow = 3, horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        node.options.forEach { option ->
                            val checked = option.value in selected
                            FilterChip(selected = checked, enabled = enabled, onClick = {
                                set((if (checked) selected - option.value else selected + option.value).joinToString(","))
                            }, label = { Text(option.label) })
                        }
                    }
                }
                "preview" -> {
                    val context = LocalContext.current
                    val time = node.bind == "build_time"
                    OutlinedTextField(value = value, enabled = enabled, singleLine = true,
                        onValueChange = { if (it.length <= 4096) set(it) }, colors = appFieldColors(),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                        label = { Text(title) }, modifier = Modifier.fillMaxWidth(),
                        placeholder = if (time) ({ Text(stringResource(R.string.build_time_placeholder)) }) else null)
                    ConfigPreviewText(remember(context, value, config.kernelVersion, config.subLevel, time) {
                        if (time) buildTimePreview(context, value) else buildVersionPreview(context, config)
                    })
                }
                else -> when (node.type) {
                    "module_graph" -> ModuleGraphCard(node, config, form)
                    "navigation" -> WizardDisclosure(title, node.description.ifBlank {
                        LocalRouteSummaries.current[node.actions.single().route].orEmpty()
                    }, open = { event?.invoke(node, null) }, icon = node.icon)
                    "button" -> Button(onClick = { event?.invoke(node, null) }) {
                        node.icon?.let { Icon(overlayIcon(it), null); Spacer(Modifier.width(8.dp)) }
                        Text(title)
                    }
                    "icon" -> Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(overlayIcon(requireNotNull(node.icon)), null, tint = MaterialTheme.colorScheme.primary)
                        if (title.isNotBlank()) Text(title, style = MaterialTheme.typography.titleMedium)
                    }
                    "card" -> WizardPanel {
                        if (title.isNotBlank() || node.icon != null) Row(verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            node.icon?.let { Icon(overlayIcon(it), null, tint = MaterialTheme.colorScheme.primary) }
                            if (title.isNotBlank()) Text(title, style = MaterialTheme.typography.titleMedium)
                        }
                        OverlayControls(node.children, form, config, change, native)
                    }
                    "expandable" -> {
                        val summary = node.children.filter { it.style == "preview" }
                            .mapNotNull { form.values[it.id]?.takeIf(String::isNotBlank) }.joinToString(" · ")
                        WizardDisclosure(title, summary.ifBlank { node.description },
                            icon = node.icon, initiallyExpanded = node.expanded) {
                            OverlayControls(node.children, form, config, change, native)
                        }
                    }
                    "notice" -> if (title.isNotBlank()) Text(title, color = MaterialTheme.colorScheme.primary)
                    "switch" -> SwitchRow(title, value == "true", enabled) { set(it.toString()) }
                    "checkbox" -> Row(Modifier.fillMaxWidth().clickable(enabled = enabled) {
                        set((value != "true").toString())
                    }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(value == "true", null, enabled = enabled)
                        Text(title, Modifier.padding(12.dp))
                    }
                    "text_input", "number_input" -> OutlinedTextField(
                        value = value, enabled = enabled, singleLine = true,
                        onValueChange = { if (it.length <= 4096 && (node.type == "text_input" ||
                            it.isEmpty() || it == "-" || it.toIntOrNull() != null)) set(it) },
                        label = { Text(title) }, modifier = Modifier.fillMaxWidth()
                    )
                    "slider" -> {
                        Text("$title · $value")
                        Slider(value = value.toFloatOrNull() ?: node.min.toFloat(),
                            valueRange = node.min.toFloat()..node.max.toFloat(),
                            onValueChange = { set(it.roundToInt().toString()) }, enabled = enabled)
                    }
                    "select" -> {
                        val labels = node.options.associate { it.value to it.label }
                        if (enabled) DropdownField(title, value, labels.keys.toList(),
                            optionLabel = { labels[it].orEmpty() }, onSelect = set)
                        else Text("$title · ${labels[value].orEmpty()}")
                    }
                    "radio_card", "multi_select" -> {
                        if (title.isNotBlank()) Text(title, style = MaterialTheme.typography.labelLarge)
                        val selected = value.split(',').filter(String::isNotEmpty).toSet()
                        node.options.forEach { option ->
                            val checked = option.value in selected
                            val choose = {
                                set(if (node.type == "radio_card") option.value else
                                    (if (checked) selected - option.value else selected + option.value).joinToString(","))
                            }
                            Surface(onClick = choose, enabled = enabled, shape = MaterialTheme.shapes.medium,
                                color = if (checked) MaterialTheme.colorScheme.secondaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainer) {
                                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (node.type == "radio_card") RadioButton(checked, null, enabled = enabled)
                                    else Checkbox(checked, null, enabled = enabled)
                                    Column(Modifier.padding(start = 12.dp)) {
                                        Text(option.label)
                                        if (option.description.isNotBlank()) Text(option.description,
                                            style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                    "review" -> InputReview(form.review)
                    else -> native(node.type)
                }
            }
            if (node.type !in setOf("expandable","navigation") && node.description.isNotBlank()) Text(node.description,
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun InputReview(items: List<ReviewItem>) {
    val enabled = stringResource(R.string.build_feature_enabled)
    val disabled = stringResource(R.string.build_feature_disabled)
    items.forEach { item ->
        val value = when (item.boolean) {
            true -> enabled
            false -> disabled
            null -> item.value
        }
        val stacked = value.length > 24 || '\n' in value || item.label.length > 22
        val labelStyle = MaterialTheme.typography.bodyMedium
        val muted = MaterialTheme.colorScheme.onSurfaceVariant
        if (stacked) {
            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Text(item.label, style = labelStyle, color = muted)
                Text(value, style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(item.label, Modifier.weight(1f), style = labelStyle, color = muted)
                Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                    textAlign = androidx.compose.ui.text.style.TextAlign.End,
                    color = if (item.boolean == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}
