package com.abk.kernel.data.model

import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.SafeConstructor

data class BuildStage(
    val id: String,
    val title: String? = null,
    val hint: String? = null,
    val next: String? = null,
    val spacing: Int = 12,
    val validateSource: Boolean = id == "version",
    val onePlus: Boolean = id != "extras",
    val sections: List<String> = emptyList(),
    val flat: Boolean = false,
    val confirm: String? = null,
    val modules: List<String> = defaultModules,
    val icon: String? = null
) {
    val index get() = ids.indexOf(id)
    companion object {
        val defaultModules = listOf(
            "zram", "oplus_lz4kd", "bbg", "ntsync", "networking", "rekernel", "virtualization",
            "oneplus_8e", "oplus_bbr", "oplus_proxy", "oplus_unicode"
        )
        val ids = listOf("target", "version", "root", "features", "extras")
    }
}

data class BuildOverlay(val workflows: Map<String, String>, val stages: List<BuildStage>, val form: OverlayForm? = null) {
    fun workflow(target: String): String? = if (form?.single == true) workflows.values.single() else workflows[target]
    fun stagesFor(onePlus: Boolean) = stages.filter { !onePlus || it.onePlus }

    companion object {
        private val targets = setOf(BUILD_TARGET_GKI, BUILD_TARGET_CUSTOM_SOURCE, BUILD_TARGET_ONEPLUS)
        private val sections = listOf("summary", "kernel_options", "modules", "stamp")
        private val file = Regex("[A-Za-z0-9_][A-Za-z0-9_.-]*\\.ya?ml")

        fun parse(source: String): BuildOverlay {
            require(source.toByteArray().size <= 65536) { "overlay.yaml > 64 KiB" }
            val options = LoaderOptions().apply {
                isAllowDuplicateKeys = false
                maxAliasesForCollections = 0
                nestingDepthLimit = 10
                codePointLimit = 65536
            }
            val root = Yaml(SafeConstructor(options)).load<Any?>(source) as? Map<*, *>
                ?: error("Expected version, workflows, stages")
            require((root["version"] as? Number)?.toInt()?.let { it <= 4 } != false) { "unsupported overlay version" }
            if (root["version"] == 2 || root["version"] == 3 || root["version"] == 4) return OverlayForm.parse(root, source)
            require(root.keys == setOf("version", "workflows", "stages") && root["version"] == 1) {
                "Expected version: 1, workflows, stages"
            }
            val mapping = root["workflows"] as? Map<*, *> ?: error("workflows")
            require(mapping.isNotEmpty()) { "Empty workflows" }
            val workflows = mapping.entries.associate { (target, path) ->
                require(target is String && target in targets && path is String && file.matches(path)) {
                    "Invalid workflow for $target"
                }
                target to path
            }
            val rows = root["stages"] as? List<*> ?: error("stages")
            val stages = rows.mapIndexed { index, raw ->
                val row = raw as? Map<*, *> ?: error("stages[$index]")
                val id = row["id"] as? String ?: error("stages[$index].id")
                val allowed = setOf("id", "title", "hint", "next", "spacing", "validate", "layout", "confirm") +
                    when (id) {
                        "extras" -> setOf("oneplus", "sections")
                        "features" -> setOf("modules")
                        else -> emptySet()
                    }
                require(row.keys.all { it in allowed }) { "Unknown field in $id" }
                fun label(key: String): String? {
                    if (key !in row) return null
                    val text = row[key]
                    require(text is String && text.isNotBlank() && text.length <= 240) { "$id.$key" }
                    return text
                }
                val gap = if ("spacing" in row) row["spacing"] else 12
                require(gap is Int && gap in 0..48) { "$id.spacing" }
                val layout = label("layout") ?: "cards"
                require(layout in listOf("cards", "flat")) { "$id.layout" }
                val validation = label("validate") ?: if (id == "version") "source" else "none"
                require(validation in listOf("source", "none")) { "$id.validate" }
                val include = if ("oneplus" in row) row["oneplus"] else (id != "extras")
                require(include is Boolean) { "$id.oneplus" }
                val parts = if ("sections" in row) row["sections"] else sections
                require(parts is List<*> && parts.isNotEmpty() && parts.all { it in sections } &&
                    parts.distinct().size == parts.size) { "$id.sections" }
                val modules = if ("modules" in row) row["modules"] else BuildStage.defaultModules
                require(modules is List<*> && modules.all { it is String && it in BuildStage.defaultModules } &&
                    modules.distinct().size == modules.size) { "features.modules" }
                BuildStage(id, label("title"), label("hint"), label("next"), gap,
                    validation == "source", include, if (id == "extras") parts.map { it as String } else emptyList(),
                    flat = layout == "flat", confirm = label("confirm"), modules = modules.map { it as String })
            }
            require(stages.map { it.id }.sorted() == BuildStage.ids.sorted() && stages.first().id == "target") {
                "Expected target first and each stage exactly once: ${BuildStage.ids}"
            }
            return BuildOverlay(workflows, stages)
        }
    }
}
