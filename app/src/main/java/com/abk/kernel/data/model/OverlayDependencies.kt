package com.abk.kernel.data.model

data class OverlayModule(
    val id: String,
    val name: String,
    val input: String,
    val values: List<String>,
    val targets: List<String>,
    val roots: List<String>,
    val depends: List<String>,
    val repository: String
)

internal fun List<OverlayModule>.checkDependencies() {
    val index = associateBy { it.id }
    require(index.size == size) { "module_index: duplicate id" }
    val complete = mutableSetOf<String>()
    val active = linkedSetOf<String>()
    fun visit(id: String) {
        if (id in complete) return
        require(active.add(id)) { "module_index: cycle ${active.joinToString(" → ")} → $id" }
        val module = requireNotNull(index[id]) { "module_index: missing $id" }
        module.depends.forEach(::visit)
        active.remove(id)
        complete.add(id)
    }
    index.keys.forEach(::visit)
}

// Preview only. Never turn implicit modules into persistent user selections or dispatch inputs.
internal fun List<OverlayModule>.automaticDependencies(
    config: KernelBuildConfig, inputs: Map<String, String>, incompatible: (String) -> Unit
): Map<String, List<String>> {
    if (isEmpty()) return emptyMap()
    val index = associateBy { it.id }
    fun repoKey(url: String) = url.trim().trimEnd('/').removeSuffix(".git").lowercase()
    val repositories = config.nyasuModules.map(::repoKey).toSet()
    val selected = filter { module ->
        (module.targets.isEmpty() || config.buildTarget in module.targets) && when (module.input) {
            "always" -> true
            "build.target" -> config.buildTarget in module.values
            "root.variant" -> config.kernelsuVariant in module.values
            "module_picker" -> repoKey(module.repository) in repositories
            else -> inputs[module.input] in module.values
        }
    }
    val known = selected.mapTo(mutableSetOf()) { it.id }
    val result = linkedMapOf<String, MutableList<String>>()
    fun expand(parent: OverlayModule, input: String, path: String) {
        for (id in parent.depends) {
            if (!known.add(id)) continue
            val dep = index.getValue(id)
            val child = "$path → ${dep.name}"
            if ((dep.targets.isNotEmpty() && config.buildTarget !in dep.targets) ||
                (dep.roots.isNotEmpty() && config.kernelsuVariant !in dep.roots)) {
                incompatible(child)
                continue
            }
            result.getOrPut(input) { mutableListOf() }.add(child)
            expand(dep, input, child)
        }
    }
    selected.forEach { expand(it, it.input, it.name) }
    return result
}
