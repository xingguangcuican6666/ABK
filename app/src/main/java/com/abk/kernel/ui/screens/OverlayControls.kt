package com.abk.kernel.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.abk.kernel.data.model.FormNode
import com.abk.kernel.data.model.ReviewItem
import com.abk.kernel.R
import androidx.compose.ui.res.stringResource
import com.abk.kernel.data.model.FormSnapshot
import kotlin.math.roundToInt

@Composable
internal fun OverlayControls(
    nodes: List<FormNode>, form: FormSnapshot, change: (String, String) -> Unit,
    native: @Composable (String) -> Unit
) {
    nodes.forEach { node ->
        key(node) {
            val value = form.values[node.id].orEmpty()
            val enabled = node.id !in form.disabled
            val title = node.title + if (node.required) " *" else ""
            val set: (String) -> Unit = { change(node.id, it) }
            when (node.type) {
                "card", "expandable" -> WizardPanel {
                    var open by rememberSaveable(node.title) { mutableStateOf(node.type == "card") }
                    if (node.type == "expandable") {
                        TextButton(onClick = { open = !open }, modifier = Modifier.fillMaxWidth()) {
                            Text(title, Modifier.weight(1f))
                            Text(if (open) "−" else "+")
                        }
                    } else if (title.isNotBlank()) Text(title, style = MaterialTheme.typography.titleMedium)
                    if (node.type == "card") {
                        OverlayControls(node.children, form, change, native)
                    } else {
                        androidx.compose.animation.AnimatedVisibility(visible = open) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OverlayControls(node.children, form, change, native)
                            }
                        }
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
            if (node.description.isNotBlank()) Text(node.description,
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
