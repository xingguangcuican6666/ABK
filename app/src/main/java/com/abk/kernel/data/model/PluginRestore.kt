package com.abk.kernel.data.model

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.security.MessageDigest

/** Only verified user edits are saved. A boot marker belongs to one field, so an
 * interrupted restore cannot replay already-applied fields on the next refresh. */
internal class PluginRestore(
    private val store: PluginSettingsStore,
    private val kernel: String,
    private val boot: Int,
    private val read: () -> String?,
    private val save: (String?) -> Boolean
) {
    private fun identity(plugin: DevicePlugin): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(
            (kernel + "\u0000" + plugin.descriptor).toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun records() = runCatching {
        read()?.let { JsonParser.parseString(it).asJsonObject }
    }.getOrNull() ?: JsonObject()

    private fun values(records: JsonObject, plugin: DevicePlugin): JsonObject {
        val fingerprint = identity(plugin)
        val row = records.get(plugin.id)?.takeIf { it.isJsonObject }?.asJsonObject
        if (row?.get("identity")?.takeIf { it.isJsonPrimitive }?.asString == fingerprint) {
            row.get("values")?.takeIf { it.isJsonObject }?.let { return it.asJsonObject }
        }
        val fields = JsonObject()
        records.add(plugin.id, JsonObject().apply {
            addProperty("identity", fingerprint)
            add("values", fields)
        })
        return fields
    }

    fun edit(plugin: DevicePlugin, key: String?, value: Int?): Pair<List<DevicePlugin>, Boolean> {
        val result = store.update(plugin.id, key, value, plugin.descriptor)
        if (!result.second || plugin.storage != "persistent") return result
        if (boot < 0 && key != null) return result.first to false
        val records = records()
        if (key == null) {
            records.remove(plugin.id)
        } else {
            values(records, plugin).add(key, JsonObject().apply {
                addProperty("value", value)
                addProperty("boot", boot)
            })
        }
        return result.first to save(if (records.size() == 0) null else records.toString())
    }

    fun restore(expired: () -> Boolean = { false }): Pair<List<DevicePlugin>, Boolean> {
        var snapshot = store.load()
        if (boot < 0 || snapshot.isEmpty()) return snapshot to true
        val records = records()
        var success = true
        var dirty = false
        outer@ for (plugin in snapshot) {
            if (plugin.storage != "persistent" || !records.has(plugin.id)) continue
            val values = values(records, plugin)
            for (field in plugin.fields) {
                val item = values.get(field.id)?.takeIf { it.isJsonObject }?.asJsonObject ?: continue
                val previous = item.get("boot")?.toString()?.toIntOrNull() ?: continue
                val target = item.get("value")?.toString()?.toIntOrNull() ?: continue
                if (previous < 0 || previous >= boot || !field.accepts(target)) continue
                if (expired()) break@outer
                val current = snapshot.singleOrNull { it.id == plugin.id && it.descriptor == plugin.descriptor }
                    ?.fields?.singleOrNull { it.id == field.id } ?: continue
                if (current.value != target) {
                    val (actual, ok) = store.update(plugin.id, field.id, target, plugin.descriptor)
                    snapshot = actual
                    if (!ok) {
                        success = false
                        continue
                    }
                }
                item.addProperty("boot", boot)
                dirty = true
            }
        }
        if (dirty && !save(records.toString())) success = false
        return snapshot to success
    }
}
