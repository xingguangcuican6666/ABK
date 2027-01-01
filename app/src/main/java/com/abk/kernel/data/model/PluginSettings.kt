package com.abk.kernel.data.model

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.util.Locale

internal data class DevicePlugin(
    val id: String, val title: String, val version: String,
    val groups: List<PluginGroup>, val storage: String, val descriptor: String
) {
    val fields get() = groups.flatMap { it.fields }

    // Keep the original descriptor for persistence and write verification.
    fun forDisplay(locale: Locale): DevicePlugin {
        val translations = JsonParser.parseString(descriptor).asJsonObject.get("i18n")
            ?.takeIf { it.isJsonObject }?.asJsonObject
        val locales = listOf("${locale.language}-${locale.country}", locale.language)
        fun label(original: String): String = locales.firstNotNullOfOrNull { tag ->
            val labels = translations?.get(tag)?.takeIf { it.isJsonObject }?.asJsonObject
            labels?.get(original)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }
                ?.asString?.takeIf { it.isNotBlank() && it.length <= 512 && it.none(Char::isISOControl) }
        } ?: original
        val visible = mutableMapOf<String, Int>()
        return copy(title = label(title), groups = groups.mapNotNull { group ->
            val items = group.fields.mapNotNull field@{ item ->
                val condition = item.visibleWhen
                if (condition != null && visible[condition.first] != condition.second) return@field null
                visible[item.id] = item.value
                item.copy(title = label(item.title), description = label(item.description),
                    unit = label(item.unit), options = item.options.mapValues { label(it.value) })
            }
            if (items.isEmpty()) null else PluginGroup(label(group.title), items)
        })
    }
}

internal data class PluginGroup(val title: String, val fields: List<PluginField>)

internal data class PluginField(
    val id: String, val title: String, val description: String, val unit: String,
    val type: String, val value: Int, val initial: Int?,
    val min: Int, val max: Int, val step: Int, val options: Map<Int, String>,
    val visibleWhen: Pair<String, Int>?, val restartRequired: Boolean
) {
    fun accepts(number: Int): Boolean = when (type) {
        "switch" -> number in 0..1
        "select" -> number in options
        "slider", "number" -> number in min..max && (number.toLong() - min) % step == 0L
        else -> false
    }
}

private val identifier = Regex("[A-Za-z0-9_.-]{1,48}")
private fun JsonElement.intValue() = asJsonPrimitive.also { require(it.isNumber) }.asString.toInt()
private fun JsonObject.label(key: String) = getAsJsonPrimitive(key).also { require(it.isString) }
    .asString.also { require(it.isNotBlank() && it.length <= 512 && it.none(Char::isISOControl)) }
private fun JsonObject.id() = label("id").also { require(identifier.matches(it)) }
private fun JsonObject.rows(key: String, limit: Int) =
    getAsJsonArray(key).also { require(it.size() in 1..limit) }.map { it.asJsonObject }

private fun JsonObject.field(value: Int): PluginField {
    val type = label("type")
    val ranged = type == "slider" || type == "number"
    val low = if (ranged) get("min").intValue() else 0
    val high = if (ranged) get("max").intValue() else 1
    val step = if (ranged) get("step").intValue() else 1
    val span = high.toLong() - low
    require(span > 0 && step > 0 && span % step == 0L && (type != "slider" || span / step <= 1000))
    val options = if (type == "select") {
        val rows = rows("options", 32)
        rows.associate { it.get("value").intValue() to it.label("label") }.also { require(it.size == rows.size) }
    } else emptyMap()
    val initial = when (type) {
        "info" -> null
        "switch" -> if (getAsJsonPrimitive("default").also { require(it.isBoolean) }.asBoolean) 1 else 0
        "number", "slider", "select" -> get("default").intValue()
        else -> error("Unsupported setting")
    }
    val condition = get("visibleWhen")?.asJsonObject?.let { it.id() to it.get("equals").intValue() }
    val restart = get("restartRequired")?.asJsonPrimitive?.also { require(it.isBoolean) }?.asBoolean ?: false
    require(!restart || initial != null)
    return PluginField(id(), label("title"), if (has("description")) label("description") else "",
        if (has("unit")) label("unit") else "", type, value, initial, low, high, step, options, condition, restart).also {
        require(initial == null || (it.accepts(initial) && it.accepts(value)))
    }
}

private fun parseDevicePlugin(row: JsonObject): DevicePlugin {
    val spec = row.getAsJsonObject("spec")
    require(spec.get("schema").intValue() == 1)
    val values = row.getAsJsonArray("values")
    require(values.size() in 1..32)
    val keys = mutableMapOf<String, PluginField>()
    var index = 0
    val groups = spec.rows("groups", 12).map { group ->
        PluginGroup(group.label("title"), group.rows("items", 32).map { item ->
            item.field(values[index++].intValue()).also { field ->
                field.visibleWhen?.let { (id, value) ->
                    val parent = requireNotNull(keys[id])
                    require(parent.type in setOf("switch", "select") && parent.accepts(value))
                }
                require(keys.put(field.id, field) == null)
            }
        })
    }
    require(index == values.size())
    val storage = if (spec.has("storage")) spec.label("storage") else "runtime"
    require(storage in setOf("runtime", "plugin", "persistent"))
    return DevicePlugin(spec.id(), spec.label("title"), spec.label("version"), groups, storage, spec.toString())
}

internal fun devicePlugins(raw: String?): List<DevicePlugin> {
    if (raw == null || raw.length > 1024 * 1024) return emptyList()
    val rows = runCatching {
        val root = JsonParser.parseString(raw)
        if (root.isJsonArray) root.asJsonArray else root.asJsonObject.getAsJsonArray("abk_plugins")
    }.getOrNull() ?: return emptyList()
    if (rows.size() > 32) return emptyList()
    return rows.mapNotNull { runCatching { parseDevicePlugin(it.asJsonObject) }.getOrNull() }
        .groupBy { it.id }.values.mapNotNull { it.singleOrNull() }
}

/** Only addresses declared by the running kernel are writable. Null key resets the plugin. */
internal class PluginSettingsStore(private val read: () -> String?, private val write: (String) -> Boolean) {
    fun load() = devicePlugins(read())

    fun update(id: String, key: String?, value: Int?, descriptor: String? = null): Pair<List<DevicePlugin>, Boolean> {
        val current = load()
        val plugin = current.singleOrNull { it.id == id } ?: return current to false
        if (descriptor != null && plugin.descriptor != descriptor) return current to false
        val fields = plugin.fields
        val expected = if (key == null && value == null) {
            fields.mapNotNull { field -> field.initial?.let { field.id to it } }.toMap()
        } else {
            if (key == null || value == null || fields.none { it.id == key && it.accepts(value) })
                return current to false
            mapOf(key to value)
        }
        if (expected.isEmpty()) return current to false
        val accepted = write(if (key == null) "plugin $id" else "plugin $id $key $value")
        val actual = load()
        val result = actual.singleOrNull { it.id == id && it.descriptor == plugin.descriptor }?.fields.orEmpty().associate { it.id to it.value }
        return actual to (accepted && expected.all { (k, v) -> result[k] == v })
    }
}
