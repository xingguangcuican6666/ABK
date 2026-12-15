package com.abk.kernel.agent

import com.abk.kernel.data.model.*
import com.abk.kernel.viewmodel.MainUiState
import com.abk.kernel.viewmodel.toInputMap
import com.google.gson.JsonObject
import java.util.Locale

private val numeric = setOf("number_input", "slider")

private fun FormSnapshot.visibleNodes() = (pages + routes.values).flatMap { it.nodes.flattenNodes() }

private fun FormSnapshot.summary(config: KernelBuildConfig) = buildMap {
    for (node in visibleNodes()) {
        if (node.type in fields && (node.choices().isNotEmpty() || node.type in numeric))
            valuesForSummary(node, this@summary.values)?.let { put(node.id, it) }
        when (node.type) {
            "gki_versions" -> {
                put("gki:kernel", config.kernelVersion)
                put("gki:subLevel", config.subLevel)
                put("gki:patch", config.osPatchLevel)
            }
            "device_picker" -> put("oneplus:manifest", config.onePlusDeviceManifest)
        }
    }
}

private fun valuesForSummary(node: FormNode, values: Map<String, String>): String? =
    values[node.id]?.takeIf { node.type !in numeric || it.toIntOrNull() != null }

private fun FormSnapshot.controls() = visibleNodes()
    .filter { it.type in fields }

private fun FormNode.choices(): List<String> = when (type) {
    "switch", "checkbox" -> listOf("true", "false")
    "select", "radio_card", "multi_select" -> options.map { it.value }
    else -> emptyList()
}

private fun FormSnapshot.pickers(config: KernelBuildConfig): Map<String, List<String>> {
    val types = visibleNodes().filter { it.interactive }.map { it.type }
    return when {
        "gki_versions" in types && config.buildTarget == BUILD_TARGET_GKI -> mapOf(
            "gki:kernel" to KernelSupport.kernelVersions(),
            "gki:subLevel" to KernelSupport.subLevelOptions(config.androidVersion, config.kernelVersion),
            "gki:patch" to KernelSupport.patchLevelOptions(config.androidVersion, config.kernelVersion, config.subLevel)
        )
        "device_picker" in types && config.buildTarget == BUILD_TARGET_ONEPLUS ->
            mapOf("oneplus:manifest" to KernelSupport.onePlusDeviceManifestOptions)
        else -> emptyMap()
    }
}

internal class McpBuild(state: MainUiState, args: JsonObject) {
    val workspace = state.buildRepositoryLabel ?: throw McpFailure("Select a workspace in ABK")
    private val branch = state.buildBranch.orEmpty()
    private val overlay = state.buildOverlay ?: throw McpFailure("Reload the workspace Overlay in ABK")
    private val form = overlay.form?.localized(Locale.getDefault())
    private val scope = form?.scope(workspace)
    private val plan = args.get("planId")?.let { id ->
        state.buildPlans.find { it.id == id.asString } ?: throw McpFailure("Unknown planId")
    }
    private val base = plan?.config ?: state.buildConfig
    private fun evaluate(c: KernelBuildConfig) = form?.evaluate(c, workspace, branch, c.toInputMap())

    val config: KernelBuildConfig
    init {
        if (args.get("workspace")?.asString?.let { it != workspace } == true ||
            args.get("overlayScope")?.asString?.let { it != scope } == true)
            throw McpFailure("Workspace or Overlay changed. Refresh abk_build_preview")
        var next = KernelSupport.normalize(base.copy(
            buildTarget = overlay.workflows.keys.singleOrNull()?.takeIf { form != null } ?: base.buildTarget,
            overlayScope = scope, overlayValues = base.overlayValues.takeIf { scope != null && scope == base.overlayScope }
        ))
        for (entry in args.getAsJsonArray("changes") ?: com.google.gson.JsonArray()) {
            val id = entry.asJsonObject.get("id").asString
            val value = entry.asJsonObject.get("value").asString
            val snapshot = evaluate(next) ?: throw McpFailure("Overlay does not support field updates")
            val picker = snapshot.pickers(next)[id]
            if (picker != null) {
                if (value !in picker) throw McpFailure("Unsupported kernel or device selection")
                next = KernelSupport.normalize(when (id) {
                    "gki:kernel" -> next.copy(kernelVersion = value, androidVersion = KernelSupport.androidForKernel(value))
                    "gki:subLevel" -> next.copy(subLevel = value)
                    "gki:patch" -> next.copy(osPatchLevel = value)
                    "oneplus:manifest" -> next.copy(onePlusDeviceManifest = value)
                    else -> throw McpFailure("Unknown picker")
                })
                continue
            }
            val node = snapshot.controls().firstOrNull { it.id == id && it.interactive && id !in snapshot.disabled }
                ?: throw McpFailure("Hidden, disabled or unknown field")
            val choices = node.choices()
            val selected = if (node.type == "multi_select") value.split(',').filter { it.isNotEmpty() } else listOf(value)
            if (node.type in numeric) {
                if (value.toIntOrNull()?.let { it in node.min..node.max } != true)
                    throw McpFailure("Expected integer in ${node.min}..${node.max}")
            } else if (choices.isEmpty() || selected.any { it !in choices } || selected.distinct().size != selected.size)
                throw McpFailure("Expected an advertised field choice")
            val event = form!!.handleEvent(next, workspace, branch, snapshot, node, value) { it.toInputMap() }
            if (event.error != null) throw McpFailure("Overlay event validation failed")
            next = KernelSupport.normalize(event.config)
        }
        config = next
    }

    val workflow = overlay.workflow(config.buildTarget)
    private val snapshot = evaluate(config)
    val inputs = snapshot?.inputs ?: config.toInputMap()
    private val modules = form?.modules.orEmpty()
    private val tree = modules.moduleTree(modules.selectedModules(config, inputs))
    private val issues = buildList {
        if (workflow == null) add("Missing workflow")
        addAll(snapshot?.errors?.keys.orEmpty().map { "Invalid stage: $it" })
        if (KernelSupport.validateCustomSource(config) != null) add("Invalid source configuration")
        if (config.buildTarget == BUILD_TARGET_CUSTOM_SOURCE && config.sourceAccessMode == SOURCE_ACCESS_GITHUB_PRIVATE)
            add("Use the app for private source credentials")
    }

    fun validate() {
        if (issues.isNotEmpty()) throw McpFailure(issues.joinToString())
    }

    private val summary = snapshot?.summary(config).orEmpty()

    fun preview() = mapOf(
        "workspace" to workspace, "workflow" to workflow, "config" to summary,
        "overlayScope" to scope, "schema" to form?.schema,
        "pages" to snapshot?.let { view ->
            (view.pages + view.routes.values).map { page ->
                mapOf("id" to page.stage.id, "title" to page.stage.title,
                    "route" to (page.stage.id in view.routes),
                    "controls" to page.nodes.flattenNodes().map { it.id.ifEmpty { it.type } })
            }
        },
        "pickers" to snapshot?.pickers(config),
        "issues" to issues, "inputNames" to inputs.keys,
        "modules" to tree.map { mapOf("id" to it.module.id, "depth" to it.depth) },
        "fields" to snapshot?.controls()?.map { node ->
            val choices = node.choices()
            mapOf("id" to node.id, "label" to node.title, "type" to node.type,
                "editable" to ((choices.isNotEmpty() || node.type in numeric) && node.interactive && node.id !in snapshot.disabled),
                "choices" to choices, "value" to summary[node.id],
                "labels" to node.options.associate { it.value to it.label },
                "range" to if (node.type in numeric) listOf(node.min, node.max) else null)
        }
    )

    // Render locally only. Never serialize raw workflow inputs or the config to MCP.
    val planName get() = plan?.name
    val moduleNames get() = tree.map { it.module.name }

    fun confirmation(): List<ReviewItem> {
        val sensitive = Regex("token|password|secret|key|pat$|auth", RegexOption.IGNORE_CASE)
        return inputs.map { (key, value) ->
            val label = form?.strings?.get("input.$key") ?: readableKey(key)
            ReviewItem(label, if (sensitive.containsMatchIn(key)) "••••" else value.ifBlank { "—" })
        }
    }
}
