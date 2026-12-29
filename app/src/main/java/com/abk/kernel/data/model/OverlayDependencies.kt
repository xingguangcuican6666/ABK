package com.abk.kernel.data.model

data class OverlayModule(
    val id: String,
    val name: String,
    val input: String,
    val values: List<String>,
    val targets: List<String>,
    val roots: List<String>,
    val depends: List<String>,
    val repository: String,
    val kind: String = "",
    val version: String = "",
    val kernels: List<String> = emptyList()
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
    val selected = selectedModules(config, inputs)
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

internal fun List<OverlayModule>.selectedModules(
    config: KernelBuildConfig, inputs: Map<String, String>
): List<OverlayModule> {
    val repositories = config.nyasuModules.map { it.moduleRepoKey() }.toSet()
    return filter { module ->
        (module.targets.isEmpty() || config.buildTarget in module.targets) && when (module.input) {
            "always" -> true
            "build.target" -> config.buildTarget in module.values
            "root.variant" -> config.kernelsuVariant in module.values
            "module_picker" -> module.repository.moduleRepoKey() in repositories
            else -> inputs[module.input] in module.values
        }
    }
}

internal fun String.moduleRepoKey() = substringBefore("#children=").trim().trimEnd('/').lowercase().removeSuffix(".git")

internal data class ModuleRow(val module: OverlayModule, val depth: Int, val rootRepo: String)

internal fun List<OverlayModule>.moduleTree(selected: List<OverlayModule>): List<ModuleRow> {
    val index = associateBy { it.id }
    val children = selected.flatMap { it.depends }.toSet()
    val seen = mutableSetOf<String>()
    val rows = mutableListOf<ModuleRow>()
    fun visit(module: OverlayModule, depth: Int, rootRepo: String) {
        rows.add(ModuleRow(module, depth, rootRepo))
        if (seen.add(module.id)) module.depends.forEach { visit(index.getValue(it), depth + 1, rootRepo) }
    }
    selected.filter { it.id !in children }.forEach { visit(it, 0, it.repository.moduleRepoKey()) }
    return rows
}
