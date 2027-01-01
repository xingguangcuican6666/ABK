package com.abk.kernel.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import android.widget.Toast
import com.abk.kernel.R
import com.abk.kernel.data.model.DevicePlugin
import com.abk.kernel.data.model.PluginField
import com.abk.kernel.ui.components.AppDialog
import com.abk.kernel.ui.components.AppListItem
import com.abk.kernel.ui.components.AppSwitchItem
import com.abk.kernel.ui.components.AppTextButton
import com.abk.kernel.utils.PluginSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal class PluginPageState(
    val plugins: List<DevicePlugin>,
    val busy: Boolean,
    val refresh: () -> Unit,
    val edit: (DevicePlugin, String?, Int?) -> Unit
)

@Composable
internal fun rememberPluginPage(nativeManager: Boolean): PluginPageState = key(nativeManager) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var plugins by remember { mutableStateOf(emptyList<DevicePlugin>()) }
    var busy by remember { mutableStateOf(false) }
    fun request(plugin: DevicePlugin? = null, field: String? = null, value: Int? = null) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val (snapshot, ok) = withContext(Dispatchers.IO) {
                    PluginSession.use(context, nativeManager) {
                        if (plugin == null) it.restore() else it.edit(plugin, field, value)
                    }
                }
                plugins = snapshot
                if (!ok) Toast.makeText(context, if (plugin == null) R.string.plugin_restore_failed
                    else R.string.settings_operation_incomplete, Toast.LENGTH_LONG).show()
            } finally {
                busy = false
            }
        }
    }
    LaunchedEffect(Unit) { request() }
    val locale = LocalConfiguration.current.locales[0]
    val displayed = remember(plugins, locale) { plugins.map { it.forDisplay(locale) } }
    PluginPageState(displayed, busy, { request() }) { plugin, field, value -> request(plugin, field, value) }
}

@Composable
internal fun DevicePluginList(plugins: List<DevicePlugin>, open: (String) -> Unit) {
    if (plugins.isEmpty()) return
    SettingsCategory(R.string.settings_plugins) {
        plugins.forEach { plugin ->
            AppListItem(title = plugin.title, subtitle = "${plugin.id} · ${plugin.version}",
                leadingIcon = Icons.Default.Tune, onClick = { open(plugin.id) },
                trailingContent = { Icon(Icons.Default.ChevronRight, null) })
        }
    }
}

@Composable
internal fun PluginPage(plugin: DevicePlugin, state: PluginPageState) {
    var confirmReset by remember(plugin.id) { mutableStateOf(false) }
    val busy = state.busy
    AppListItem(title = "${plugin.id} · ${plugin.version}",
        subtitle = if (plugin.storage == "persistent") stringResource(R.string.plugin_persistent) else null,
        trailingContent = {
            AppTextButton(onClick = state.refresh, enabled = !busy) { Text(stringResource(R.string.refresh)) }
        })
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    plugin.groups.forEach { group ->
        Text(group.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        SettingsPanelCard {
            group.fields.forEach { field ->
                key(plugin.id, field.id) {
                    if (field.restartRequired) {
                        Text(stringResource(R.string.plugin_restart), style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary)
                    }
                    PluginEditor(field, busy) { state.edit(plugin, field.id, it) }
                }
            }
        }
    }
    if (plugin.fields.any { it.initial != null }) {
        AppTextButton(onClick = { confirmReset = true }, enabled = !busy) {
            Text(stringResource(R.string.plugin_reset))
        }
    }
    if (confirmReset) AppDialog(
        onDismissRequest = { confirmReset = false },
        title = { Text(stringResource(R.string.plugin_reset_confirm, plugin.title)) },
        confirmButton = {
            AppTextButton(onClick = {
                confirmReset = false
                state.edit(plugin, null, null)
            }) { Text(stringResource(R.string.plugin_reset)) }
        },
        dismissButton = {
            AppTextButton(onClick = { confirmReset = false }) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@Composable
private fun PluginEditor(field: PluginField, busy: Boolean, change: (Int) -> Unit) {
    val unit = field.unit.takeIf { it.isNotEmpty() }?.let { " $it" }.orEmpty()
    if (field.type == "switch") {
        AppSwitchItem(title = field.title, subtitle = field.description.ifBlank { null },
            checked = field.value == 1, enabled = !busy, onCheckedChange = { change(if (it) 1 else 0) })
        return
    }
    Text(field.title, style = MaterialTheme.typography.bodyLarge)
    if (field.description.isNotEmpty()) Text(field.description, style = MaterialTheme.typography.bodySmall)
    when (field.type) {
        "info" -> Text("${field.value}$unit")
        "select" -> field.options.forEach { (number, label) ->
            AppListItem(title = label, enabled = !busy, selected = number == field.value,
                leadingContent = { RadioButton(number == field.value, onClick = null, enabled = !busy) },
                onClick = { if (number != field.value) change(number) })
        }
        "slider" -> {
            val last = ((field.max.toLong() - field.min) / field.step).toInt()
            var index by remember(field, busy) {
                mutableIntStateOf(((field.value.toLong() - field.min) / field.step).toInt())
            }
            val displayed = (field.min + index.toLong() * field.step).toInt()
            Text("$displayed$unit")
            Slider(index.toFloat(), { index = it.roundToInt() }, enabled = !busy,
                valueRange = 0f..last.toFloat(), steps = last - 1,
                onValueChangeFinished = {
                    val next = (field.min + index.toLong() * field.step).toInt()
                    if (next != field.value) change(next)
                })
        }
        "number" -> {
            var draft by remember(field) { mutableStateOf(field.value.toString()) }
            val valid = draft.toIntOrNull()?.takeIf { field.accepts(it) }
            OutlinedTextField(value = draft, onValueChange = { draft = it.take(12) },
                singleLine = true, enabled = !busy, isError = valid == null,
                supportingText = { Text(stringResource(R.string.plugin_range, field.min, field.max, field.step) + unit) },
                trailingIcon = {
                    AppTextButton(enabled = !busy && valid != null && valid != field.value,
                        onClick = { valid?.let(change); draft = field.value.toString() }) { Text(stringResource(R.string.save)) }
                })
        }
    }
}
