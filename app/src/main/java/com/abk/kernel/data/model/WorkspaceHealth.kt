package com.abk.kernel.data.model

import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.SafeConstructor

data class WorkspaceHealth(
    val overlayError: String? = null,
    val upstreamOverlay: Boolean = false,
    val upstreamError: String? = null,
    val ahead: Int = 0,
    val changes: List<String> = emptyList(),
    val registrationError: String? = null,
    val workflowError: String? = null,
    val actionsEnabled: Boolean? = null
)

internal fun dispatchProblem(yaml: String, values: Map<String, String>): String? {
    val options = LoaderOptions().apply {
        isAllowDuplicateKeys = false
        maxAliasesForCollections = 50
        codePointLimit = 1024 * 1024
    }
    val root = Yaml(SafeConstructor(options)).load<Any>(yaml) as? Map<*, *> ?: return "workflow_dispatch"
    // SnakeYAML resolves an unquoted YAML 1.1 'on' key to true.
    val events = root["on"] ?: root[true]
    val event = "workflow_dispatch"
    val manual = when (events) {
        is Map<*, *> -> if (events.containsKey(event)) events[event] else return event
        is List<*> -> if (event in events) null else return event
        event -> null
        else -> return event
    }
    val fields = (manual as? Map<*, *>)?.get("inputs") as? Map<*, *> ?: emptyMap<String, Any>()
    val errors = mutableListOf<String>()
    for (name in values.keys) if (!fields.containsKey(name)) errors += "Unexpected input: $name"
    for ((key, raw) in fields) {
        val spec = raw as? Map<*, *> ?: continue
        val name = key.toString()
        val value = values[name]
        if (value == null && spec.containsKey("default")) continue
        if (value.isNullOrBlank()) {
            if (spec["required"].toString() == "true") errors += "Required input: $name"
            continue
        }
        val valid = when (spec["type"]) {
            "boolean" -> value in listOf("true", "false")
            "number" -> value.toDoubleOrNull()?.isFinite() == true
            "choice" -> (spec["options"] as? List<*>)?.any { it.toString() == value } ?: true
            else -> true
        }
        if (!valid) errors += "$name · ${spec["type"]}"
    }
    return errors.joinToString("\n").ifEmpty { null }
}
