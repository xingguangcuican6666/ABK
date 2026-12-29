package com.abk.kernel.data.model

data class OverlayAction(
    val kind: String, val condition: String?, val route: String = "",
    val assignments: Map<String, String> = emptyMap()
)

internal fun List<FormNode>.flattenNodes(): List<FormNode> =
    flatMap { listOf(it) + it.children.flattenNodes() }

internal fun Map<String, String>.matchesOverlay(expr: String?): Boolean {
    if (expr == null) return true
    val (key, op, literal) = condition.matchEntire(expr)!!.destructured
    val value = get(key) ?: return false
    return (value == literal.trim().removeSurrounding("'").removeSurrounding("\"")) == (op == "==")
}

internal fun expandTemplate(row: Map<String, Any?>, templates: Map<String, Any?>): Map<String, Any?> {
    val name = row["template"]?.scalar() ?: return row
    val template = templates[name].obj(name)
    if ("parameters" !in template) return template + row
    val params = (template["parameters"] as? List<*>)?.map { it.scalar() }
        ?: error("$name: expected parameters list")
    val args = row["args"]?.obj(name).orEmpty()
    require(params.toSet() == args.keys && params.size == args.size) { "$name: invalid arguments" }
    fun substitute(value: Any?): Any? = when (value) {
        is Map<*, *> -> value.mapValues { substitute(it.value) }
        is List<*> -> value.map { substitute(it) }
        is String -> if (value.startsWith('$') && value.drop(1) in args) args[value.drop(1)].scalar() else value
        else -> value
    }
    val body = if ("components" in template) mapOf("type" to "card", "children" to template["components"])
        else template - "parameters"
    return substitute(body).obj(name) + (row - "args")
}

internal fun parseActions(c: Map<String, Any?>, type: String, page: String, routes: Set<String>,
                          expr: (Any?, String) -> String?): List<OverlayAction> {
    fun field(key: String) = if ('.' in key) key else "$page.$key"
    fun navigate(raw: Any?) = raw.scalar().also { require(it in routes) { "Unknown route: $it" } }
    require("route" !in c || type == "navigation")
    require("on_change" !in c || type in fields)
    require("on_click" !in c || type == "button")
    if (type == "navigation") return listOf(OverlayAction("navigate", null, navigate(c["route"])))
    val actions = c["on_change"] ?: c["on_click"] ?: run {
        require(type != "button")
        return emptyList()
    }
    require(actions is List<*> && actions.size in 1..16)
    return actions.map { item ->
        val action = item.obj(page)
        val kind = (action.keys - "when").single()
        val raw = action[kind]
        val test = expr(action["when"], page)
        when (kind) {
            "set" -> OverlayAction(kind, test, assignments = raw.obj(kind).map { (k, v) ->
                field(k) to if (v is List<*>) v.joinToString(",") { it.scalar() } else v.scalar()
            }.toMap().also { require(it.size in 1..16) })
            "reset" -> OverlayAction(kind, test, assignments = (if (raw is List<*>) raw else listOf(raw))
                .associate { field(it.scalar()) to "" }.also { require(it.size in 1..16) })
            "navigate" -> OverlayAction(kind, test, navigate(raw))
            "back", "validate" -> OverlayAction(kind, test).also { require(raw == true) }
            else -> error("Unsupported action: $kind")
        }
    }
}

internal fun List<FormPage>.checkActions() {
    val all = flatMap { it.nodes.flattenNodes() }
    val index = all.filter { it.id.isNotBlank() }.associateBy { it.id }
    for (action in all.flatMap { it.actions }) for ((key, raw) in action.assignments) {
        val field = requireNotNull(index[key]) { "Unknown field: $key" }
        require(field.bind == null || field.type == "switch" || field.bind in setOf("version","build_time","zram_extra_algos"))
        val value = if (action.kind == "reset") field.initial else raw
        require(value.length <= 4096 && when (field.type) {
            "switch", "checkbox" -> value.toBooleanStrictOrNull() != null
            "number_input", "slider" -> (field.type == "number_input" && value.isBlank()) ||
                value.toIntOrNull()?.let { it in field.min..field.max } == true
            "select", "radio_card" -> value.isEmpty() || field.options.any { it.value == value }
            "multi_select" -> value.isEmpty() || value.split(',').all { v -> field.options.any { it.value == v } }
            else -> true
        }) { "Invalid assignment: $key" }
    }
}

internal data class OverlayEventResult(val config: KernelBuildConfig, val navigation: String? = null,
                                       val error: String? = null)

internal fun OverlayForm.handleEvent(config: KernelBuildConfig, repository: String, branch: String,
    snapshot: FormSnapshot, node: FormNode, value: String?,
    inputs: (KernelBuildConfig) -> Map<String, String>): OverlayEventResult {
    val scope = scope(repository)
    val controls by lazy { (pages + routes.values).flatMap { it.nodes.flattenNodes() }.associateBy { it.id } }
    var next = if (value == null) config else config.updateOverlayField(snapshot, scope, node.id, value)
    for (action in node.actions) {
        val current = evaluate(next, repository, branch, inputs(next))
        if (!current.values.matchesOverlay(action.condition)) continue
        when (action.kind) {
            "navigate" -> if (action.route in current.routes) return OverlayEventResult(next, action.route)
            "back" -> return OverlayEventResult(next, "")
            "validate" -> current.errors.values.firstOrNull()?.let { return OverlayEventResult(next, error = it) }
            "set", "reset" -> {
                for ((id, raw) in action.assignments) {
                    val target = controls.getValue(id)
                    val replacement = if (action.kind == "reset") target.initial else raw
                    // A switch can hide its dependents in the same event.
                    val state = if (id in current.values && id !in current.disabled) current else snapshot
                    next = next.updateOverlayField(state, scope, id, replacement)
                }
            }
        }
    }
    return OverlayEventResult(next)
}

internal fun List<String>.navigateOverlay(destination: String): List<String> {
    if (destination.isEmpty()) return dropLast(1)
    val existing = indexOf(destination)
    return if (existing < 0) this + destination else take(existing + 1)
}
