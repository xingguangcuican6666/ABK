package com.abk.kernel.data.model

import java.security.MessageDigest

data class FormOption(val label: String, val value: String, val visible: String?, val description: String = "", val icon: String? = null)
data class FormNode(
    val type: String, val id: String, val title: String, val description: String,
    val initial: String, val options: List<FormOption>, val children: List<FormNode>,
    val visible: String?, val enabled: String?, val required: Boolean, val min: Int, val max: Int, val bind: String? = null,
    val style: String? = null, val icon: String? = null, val expanded: Boolean = false, val actions: List<OverlayAction> = emptyList(),
    val interactive: Boolean = true
)
data class FormInput(val source: String, val separator: String?, val literal: Boolean)
data class FormPage(val stage: BuildStage, val visible: String?, val nodes: List<FormNode>)
data class FormSnapshot(
    val pages: List<FormPage>, val values: Map<String, String>, val disabled: Set<String>,
    val errors: Map<String, String>, val inputs: Map<String, String>, val review: List<ReviewItem>,
    val bindings: Map<String, String> = emptyMap(),
    val automatic: Map<String, ReviewItem> = emptyMap(),
    val routes: Map<String, FormPage> = emptyMap()
)

private val identifier = Regex("[A-Za-z_][A-Za-z0-9_-]{0,63}")
internal val condition = Regex("""\$?([\w.-]+)\s*(==|!=)\s*(.+)""")
internal val fields = setOf("switch", "checkbox", "text_input", "number_input", "slider", "select", "multi_select", "radio_card")
private val native = setOf("target_picker", "kernel_picker", "source_picker", "root_picker", "features",
    "kernel_options", "module_picker", "stamp", "summary", "review")
private val builtins = setOf("build.target", "kernel.android_version", "kernel.kernel_version", "kernel.sub_level",
    "kernel.os_patch_level", "root.variant", "repository.branch")

internal fun Any?.obj(at: String): Map<String, Any?> {
    require(this is Map<*, *> && keys.all { it is String }) { "$at: expected mapping" }
    return entries.associate { it.key as String to it.value }
}
internal fun Any?.scalar(): String {
    require(this is String || this is Number || this is Boolean) { "Expected scalar" }
    return toString()
}
private fun Map<String, Any?>.only(vararg keys: String) {
    require(this.keys.all { it in keys }) { "Unknown fields: ${this.keys - keys.toSet()}" }
}
private fun Map<String, Any?>.flag(name: String, default: Boolean = false): Boolean =
    if (name !in this) default else this[name] as? Boolean ?: error("$name: expected boolean")

data class ReviewItem(val label: String, val value: String, val boolean: Boolean? = null)

internal fun readableKey(key: String) = key.substringAfterLast('.').replace('_', ' ').replace('-', ' ')
    .replaceFirstChar { it.uppercase() }

data class OverlayForm(
    val revision: String, val pages: List<FormPage>, val mappings: Map<String, FormInput>,
    val inherit: Boolean, val single: Boolean,
    val translations: Map<String, Map<String, String>>,
    val workspace: WorkspaceRules,
    val strings: Map<String, String> = emptyMap(),
    val schema: Int = 2,
    val modules: List<OverlayModule> = emptyList(),
    val routes: Map<String, FormPage> = emptyMap()
) {
    fun localized(locale: java.util.Locale): OverlayForm {
        val labels = translations.mapValues { (_, variants) ->
            variants[locale.toLanguageTag().lowercase()] ?: variants[locale.language.lowercase()]
                ?: variants["default"] ?: variants["en"] ?: variants.values.first()
        }
        fun text(value: String) = if (value.startsWith("@")) labels[value.drop(1)] ?: value else value
        fun render(node: FormNode): FormNode = node.copy(
            title = text(node.title), description = text(node.description),
            options = node.options.map { it.copy(label = text(it.label), description = text(it.description)) },
            children = node.children.map(::render)
        )
        fun localPage(page: FormPage): FormPage {
            val stage = page.stage
            return page.copy(stage = stage.copy(title = stage.title?.let(::text), hint = stage.hint?.let(::text),
                next = stage.next?.let(::text), confirm = stage.confirm?.let(::text)), nodes = page.nodes.map(::render))
        }
        return copy(strings = labels, modules = modules.map { it.copy(name = text(it.name)) },
            pages = pages.map(::localPage), routes = routes.mapValues { localPage(it.value) })
    }

    fun scope(repository: String) = "$repository@$revision"

    fun evaluate(config: KernelBuildConfig, repository: String, branch: String,
                 base: Map<String, String>): FormSnapshot {
        val saved = config.overlayValues.takeIf { config.overlayScope == scope(repository) }.orEmpty()
        val values = linkedMapOf("build.target" to config.buildTarget, "root.variant" to config.kernelsuVariant,
            "kernel.android_version" to config.androidVersion, "kernel.kernel_version" to config.kernelVersion,
            "kernel.sub_level" to config.subLevel, "kernel.os_patch_level" to config.osPatchLevel,
            "repository.branch" to branch)
        base.forEach { (k, v) -> if (k != "kpm_password") values["inputs.$k"] = v }
        val errors = linkedMapOf<String, String>()
        val disabled = mutableSetOf<String>()
        val bindings = mutableMapOf<String, String>()
        fun matches(expr: String?) = values.matchesOverlay(expr)
        fun resolve(nodes: List<FormNode>, page: String): List<FormNode> = nodes.mapNotNull { node ->
            if (!matches(node.visible)) return@mapNotNull null
            val options = when (node.bind) {
                "zram_extra_algos" -> KernelSupport.zramAlgorithms(config.kernelVersion).map { FormOption(it, it, null) }
                "virtualization_support" -> KernelSupport.virtualizationSupportOptions(config.kernelVersion).map {
                    FormOption(strings["value.${node.bind}.$it"] ?: it, it, null)
                }
                else -> node.options.filter { matches(it.visible) }
            }
            if (node.type in fields) {
                val active = matches(node.enabled) && config.supportsBinding(node.bind)
                if (!active) disabled.add(node.id)
                val raw = node.bind?.let { key ->
                    bindings[node.id] = key
                    values[key] ?: base[key] ?: node.initial
                } ?: (if (active) saved[node.id] ?: node.initial else node.initial)
                val choices = options.map { it.value }
                val value = when (node.type) {
                    "multi_select" -> choices.filter { it in raw.split(',') }.joinToString(",")
                    "select", "radio_card" -> raw.takeIf { it in choices } ?: node.initial.takeIf { it in choices }.orEmpty()
                    "switch", "checkbox" -> (raw == "true").toString()
                    else -> raw
                }
                if (node.bind != null && raw != value && node.type in setOf("radio_card", "select"))
                    errors.putIfAbsent(page, node.title.ifBlank { node.id })
                values[node.id] = value
                if (active && node.required && value.isBlank()) errors.putIfAbsent(page, "${node.title} · ${strings["error.required"] ?: "必填"}")
                if (node.type in setOf("number_input", "slider") && value.isNotEmpty() &&
                    value.toIntOrNull()?.let { it in node.min..node.max } != true)
                    errors.putIfAbsent(page, "${node.title} · ${node.min}–${node.max}")
            }
            node.copy(options = options, children = resolve(node.children, page))
        }
        val shown = pages.mapNotNull { page ->
            if (!matches(page.visible) || (!page.stage.onePlus && config.buildTarget == BUILD_TARGET_ONEPLUS)) null
            else page.copy(nodes = resolve(page.nodes, page.stage.id))
        }
        val reachable = linkedMapOf<String, FormPage>()
        fun follow(nodes: List<FormNode>, owner: String) {
            if (routes.isEmpty()) return
            for (action in nodes.flattenNodes().flatMap { it.actions }) {
                if (action.kind != "navigate" || action.route in reachable || !matches(action.condition)) continue
                val destination = routes.getValue(action.route)
                if (!matches(destination.visible)) continue
                val resolved = destination.copy(nodes = resolve(destination.nodes, owner))
                reachable[action.route] = resolved
                follow(resolved.nodes, owner)
            }
        }
        shown.forEach { follow(it.nodes, it.stage.id) }
        val inputs = linkedMapOf<String, String>()
        if (inherit) inputs.putAll(base)
        mappings.forEach { (key, mapping) ->
            val value = if (mapping.literal) mapping.source else values[mapping.source]
            if (value == null) inputs.remove(key)
            else inputs[key] = mapping.separator?.let { value.split(',').joinToString(it) } ?: value
        }
        if (inputs.size > 25 || inputs.values.sumOf { it.toByteArray().size } > 65535)
            errors[shown.first().stage.id] = "Workflow inputs exceed 25 fields or 65535 bytes"
        val controls = mutableMapOf<String, FormNode>()
        fun collect(node: FormNode) {
            if (node.id.isNotEmpty()) controls[node.id] = node
            node.children.forEach(::collect)
        }
        (shown + reachable.values).forEach { it.nodes.forEach(::collect) }
        val review = inputs.mapNotNull { (key, raw) ->
            if (raw.isBlank()) return@mapNotNull null
            val rule = mappings[key]?.takeUnless { it.literal }
            val control = rule?.let { controls[it.source] }
            val label = strings["input.$key"] ?: control?.title?.takeIf { it.isNotBlank() } ?: readableKey(key)
            val display = when {
                key == "kpm_password" -> "••••••"
                raw.startsWith("{") && strings.keys.any { it.startsWith("input.$key.") } ->
                    runCatching {
                        com.google.gson.JsonParser.parseString(raw).asJsonObject.entrySet().mapNotNull { (part, entry) ->
                            val text = entry.asString
                            if (text.isBlank()) null else (strings["input.$key.$part"] ?: readableKey(part)) + " · " + text
                        }.joinToString("\n")
                    }.getOrNull()
                control?.type == "multi_select" -> {
                    val selected = values[control.id].orEmpty().split(',')
                    control.options.filter { it.value in selected }.joinToString(" · ") { it.label }
                }
                else -> strings["value.$key.$raw"] ?: control?.options?.find { it.value == raw }?.label
            }
            if (display == "") return@mapNotNull null
            val boolean = if (display == null && (control == null || control.type in setOf("switch","checkbox")))
                raw.toBooleanStrictOrNull() else null
            ReviewItem(label, display ?: raw, boolean)
        }
        val automatic = modules.automaticDependencies(config, inputs) { path ->
            val label = strings["modules.incompatible"] ?: "Incompatible dependency"
            errors.putIfAbsent(shown.last().stage.id, "$label · $path")
        }.mapValues { (_, paths) ->
            ReviewItem(strings["modules.automatic"] ?: "Automatic dependencies", paths.joinToString("\n"))
        }
        return FormSnapshot(shown, values, disabled, errors, inputs, review + automatic.values, bindings, automatic, reachable)
    }

    companion object {
        fun parse(root: Map<*, *>, source: String): BuildOverlay {
            val doc = root.obj("overlay")
            val v4 = doc["version"] == 4
            val routes = if (v4) doc["pages"]?.obj("pages").orEmpty() else emptyMap()
            require(routes.size <= 24 && (v4 || "pages" !in doc))
            doc.only("pages", "version", "workflow", "workflows", "templates", "steps", "dispatch", "i18n", "workspace", "module_index")
            val rules = doc["workspace"]?.obj("workspace").orEmpty()
            rules.only("roots", "root_input", "prebuilt", "release_repo", "tag_prefix", "artifact_prefixes", "runners")
            val runners = rules["runners"]?.let { raw ->
                val items = raw as? List<*> ?: error("workspace.runners")
                require(items.size <= 12)
                val variables = mutableSetOf<String>()
                items.map { item ->
                    val fields = item.obj("runner")
                    fields.only("title", "workflow", "variable", "enabled_variable")
                    val title = fields.getValue("title").scalar().trim()
                    require(title.length in 1..80 && title.none { it.isISOControl() })
                    KernelRunnerTarget(
                        fields.getValue("variable").scalar(),
                        fields.getValue("enabled_variable").scalar(),
                        ".github/workflows/" + fields.getValue("workflow").scalar(),
                        title
                    ).also {
                        require(variables.add(it.runnerVariable) && variables.add(it.switchVariable))
                    }
                }
            }
            fun tokens(key: String): List<String> {
                if (key !in rules) return emptyList()
                val list = rules[key] as? List<*> ?: error(key)
                return list.map { it.scalar().trim().also { text -> require(text.isNotEmpty()) } }.distinct()
            }
            val workspace = WorkspaceRules(tokens("roots"), rules["root_input"]?.scalar()?.also {
                require(identifier.matches(it))
            }, rules.flag("prebuilt", true), rules["release_repo"]?.scalar()?.also {
                require(Regex("[A-Za-z0-9_-]+/[A-Za-z0-9_][A-Za-z0-9_.-]*").matches(it))
            }, rules["tag_prefix"]?.scalar()?.also { require(it.isNotBlank()) }, tokens("artifact_prefixes"), runners)
            val translations = doc["i18n"]?.obj("i18n").orEmpty().mapValues { (key, entry) ->
                entry.obj(key).mapKeys { it.key.lowercase() }.mapValues { it.value.scalar() }
                    .also { require(it.isNotEmpty()) { "Missing translation: $key" } }
            }
            val dispatch = doc["dispatch"]?.obj("dispatch").orEmpty()
            dispatch.only("workflow", "ref", "inputs", "inherit")
            require(dispatch["ref"] == null || dispatch["ref"] == "\$repository.branch")
            val file = doc["workflow"] ?: dispatch["workflow"]
            require(listOfNotNull(doc["workflow"], dispatch["workflow"], doc["workflows"]).size == 1)
            val workflows = (if (file != null) mapOf(BUILD_TARGET_GKI to file)
                else doc["workflows"].obj("workflows")).mapValues { (target, name) ->
                require(target in setOf(BUILD_TARGET_GKI, BUILD_TARGET_CUSTOM_SOURCE, BUILD_TARGET_ONEPLUS))
                require(name is String && Regex("""[A-Za-z0-9_][A-Za-z0-9_.-]*\.ya?ml""").matches(name))
                name
            }
            require(workflows.isNotEmpty())
            val templates = doc["templates"]?.obj("templates").orEmpty()
            val ids = mutableSetOf<String>()
            val types = mutableMapOf<String, String>()
            val v3 = v4 || doc["version"] == 3
            val modules = if ("module_index" !in doc) emptyList() else {
                val rows = doc["module_index"]
                require(v3 && rows is List<*> && rows.size <= 128) { "module_index" }
                rows.map { item ->
                    val row = item.obj("module_index")
                    val metadata = if (v4) arrayOf("kind", "version", "kernels") else emptyArray()
                    row.only("id", "name", "input", "values", "targets", "roots", "depends", "repository", *metadata)
                    fun list(key: String): List<String> {
                        if (key !in row) return emptyList()
                        val entries = row[key]
                        require(entries is List<*>) { "module_index.$key" }
                        return entries.map { it.scalar() }
                    }
                    val id = row["id"].scalar()
                    require(id.matches(Regex("[A-Za-z0-9_.-]+")))
                    val repo = row["repository"]?.scalar().orEmpty()
                    val input = row["input"]?.scalar() ?: if (repo.isNotEmpty()) "module_picker" else ""
                    require((input == "module_picker") == repo.isNotEmpty())
                    OverlayModule(id, row["name"]?.scalar() ?: id, input,
                        list("values").ifEmpty { listOf("true") }, list("targets"), list("roots"), list("depends"), repo,
                        row["kind"]?.scalar().orEmpty(), row["version"]?.scalar().orEmpty(), list("kernels"))
                }.also { it.checkDependencies() }
            }
            fun iconName(value: Any?, where: String) = value?.scalar()?.also {
                require(it in overlayIconNames) { "$where.icon: unknown icon $it" }
            }
            var count = 0
            fun ref(key: String, page: String): String {
                val qualified = if ('.' in key) key else "$page.$key"
                require(qualified in builtins || qualified in types ||
                    (qualified.startsWith("inputs.") && qualified != "inputs.kpm_password" &&
                        identifier.matches(qualified.substringAfter('.')))) { "Unknown or forward reference: $key" }
                return qualified
            }
            fun expression(raw: Any?, page: String): String? {
                if (raw == null) return null
                val (key, op, value) = condition.matchEntire(raw.scalar())?.destructured
                    ?: error("Expected field == value or field != value")
                return "${ref(key, page)} $op $value"
            }
            fun nodes(raw: Any?, page: String, depth: Int): List<FormNode> {
                require(depth <= 6 && raw is List<*> && raw.isNotEmpty()) { "$page.components" }
                return raw.map { item ->
                    require(++count <= 160)
                    val row = item.obj(page)
                    val c = if (v4) expandTemplate(row, templates) else row["template"]?.let { templates[it.scalar()].obj("template") }.orEmpty() + row
                    require(v4 || c.keys.none { it in setOf("route","on_click","on_change","subtitle") })
                    val graph = v4 && c["type"] == "module_graph"
                    require(graph || c.keys.none { it in setOf("layout", "direction", "interactive") })
                    require(c["layout"] in listOf(null, "tree") && c["direction"] in listOf(null, "vertical"))
                    c.only("layout","direction","interactive","route","on_click","on_change","subtitle","type","template","id","title","description","default","options","children",
                        "visible_if","enabled_if","required","min","max","bind","style","icon","expanded")
                    val type = c["type"].scalar()
                    val bind = c["bind"]?.scalar()
                    val style = c["style"]?.scalar()
                    val icon = iconName(c["icon"], "$page.$type")
                    require(style == null || v3 && when (type) {
                        "radio_card" -> style in setOf("icon_cards", "choice_panel")
                        "multi_select" -> style == "chips"
                        "text_input" -> style == "preview" && bind in setOf("version", "build_time")
                        else -> false
                    }) { "$page.$type: invalid style $style" }
                    require(icon == null || v3 && type in setOf("icon", "expandable", "card") || v4 && type in setOf("navigation","button"))
                    require(type != "icon" || icon != null) { "$page.icon: missing icon" }
                    require("expanded" !in c || v3 && type == "expandable")
                    require(bind == null || (v3 && overlayBindings[bind] == type)) { "Invalid binding: $bind" }
                    require(!v3 || type !in setOf("features", "root_picker", "stamp", "target_picker", "kernel_picker", "source_picker")) { "Use bound fields in v3" }
                    require(graph || (v4 && type in setOf("navigation","button","module_tree","module_inactive")) || type in fields || (v3 && type in setOf("icon", "plan_tools", "source_editor", "device_picker", "gki_versions")) || type in native || type in setOf("card","expandable","notice")) { "Unknown component: $type" }
                    val id = if (type in fields) "$page." + c["id"].scalar().also { require(identifier.matches(it)) } else ""
                    val title = c["title"]?.scalar() ?: readableKey(id)
                    if (type in setOf("navigation", "button")) require(title.isNotBlank()) { "$type.title" }
                    val visible = expression(c["visible_if"], page)
                    val enabled = expression(c["enabled_if"], page)
                    require(enabled == null || type in fields)
                    val options = (c["options"] as? List<*>).orEmpty().map { entry ->
                        if (entry is Map<*, *>) {
                            val o = entry.obj("option")
                            o.only("label","value","visible_if","description","icon")
                            require("icon" !in o || style == "icon_cards")
                            FormOption(o["label"].scalar(), o["value"].scalar(), expression(o["visible_if"], page), o["description"]?.scalar().orEmpty(),
                                iconName(o["icon"], "$id.options"))
                        } else FormOption(entry.scalar(), entry.scalar(), null)
                    }
                    val choices = options.map { it.value }
                    require(choices.distinct() == choices && choices.all { it.isNotBlank() && ',' !in it })
                    require((type in setOf("select","radio_card","multi_select")) == (options.isNotEmpty() || bind in setOf("virtualization_support", "zram_extra_algos"))) { "$id.options" }
                    val min = c["min"]?.scalar()?.toInt() ?: 0
                    val max = c["max"]?.scalar()?.toInt() ?: 100
                    require(min < max && (type != "slider" || max.toLong() - min <= 10000))
                    val initial = when (val v = c["default"]) {
                        null -> when (type) {
                            "switch","checkbox" -> "false"
                            "slider" -> min.toString()
                            else -> ""
                        }
                        is List<*> -> v.joinToString(",") { it.scalar() }
                        else -> v.scalar()
                    }
                    if (type in setOf("switch","checkbox")) require(initial in setOf("true","false"))
                    if (type == "slider") require(initial.toInt() in min..max && min >= -1000000 && max <= 1000000)
                    if (type == "number_input" && initial.isNotEmpty()) require(initial.toInt() in min..max)
                    if (choices.isNotEmpty() && initial.isNotBlank())
                        require(if (type == "multi_select") initial.split(',').all { it in choices } else initial in choices)
                    if (id.isNotEmpty()) require(id !in builtins && types.put(id, type) == null) { "Duplicate or reserved: $id" }
                    val children = if (type in setOf("card","expandable")) nodes(c["children"], page, depth + 1)
                        else emptyList()
                    FormNode(type,id,title,(c["subtitle"] ?: c["description"])?.scalar().orEmpty(),initial,options,children,
                        visible,enabled,c.flag("required"),min,max,bind,style,icon,c.flag("expanded"),
                        if (v4) parseActions(c, type, page, routes.keys, ::expression) else emptyList(), c.flag("interactive", true))
                }
            }
            val steps = doc["steps"]
            require(steps is List<*> && steps.size in 1..32)
            val pages = steps.mapIndexed { i, item ->
                val row = item.obj("step")
                row.only("id","title","icon","hint","next","confirm","visible_if","components","type","spacing","oneplus","validate","layout","modules")
                val id = row["id"].scalar()
                require(id != "inputs" && identifier.matches(id) && ids.add(id)) { "Invalid or duplicate step: $id" }
                val visible = expression(row["visible_if"], id)
                val onePlus = row.flag("oneplus", true)
                require(i != 0 || (visible == null && onePlus)) { "First step must always be visible" }
                val gap = row["spacing"]?.scalar()?.toInt() ?: 12
                require(gap in 0..48 && row["validate"] in listOf(null,"none","source"))
                require(row["layout"] in listOf(null,"flat","cards"))
                val modules = (row["modules"] as? List<*>)?.map { it.scalar() } ?: BuildStage.defaultModules
                require(modules.distinct() == modules && modules.all { it in BuildStage.defaultModules })
                val icon = iconName(row["icon"], id)
                require(v3 || icon in listOf(null, "memory", "shield", "tune", "build", "check", "settings", "extension"))
                val stage = BuildStage(id, row["title"]?.scalar() ?: id.takeUnless { it in BuildStage.ids },
                    row["hint"]?.scalar(), row["next"]?.scalar(), gap, row["validate"] == "source",
                    onePlus, flat = row["layout"] == "flat", confirm = row["confirm"]?.scalar(), modules = modules, icon = icon)
                require(("components" in row) != ("type" in row)) { "$id: expected components or type" }
                val components = row["components"] ?: listOf(mapOf("type" to row["type"]))
                FormPage(stage, visible, nodes(components, id, 1))
            }
            val destinations = routes.mapValues { (id, raw) ->
                require(identifier.matches(id) && id != "inputs" && ids.add(id)) { "Duplicate or invalid route: $id" }
                val row = raw.obj(id)
                row.only("title", "icon", "components", "visible_if", "spacing")
                val spacing = row["spacing"]?.scalar()?.toInt() ?: 12
                require(spacing in 0..48)
                val stage = BuildStage(id, row["title"].scalar(), icon = iconName(row["icon"], id), spacing = spacing)
                FormPage(stage, expression(row["visible_if"], id), nodes(row["components"], id, 1)).also {
                    require(it.nodes.singleOrNull()?.type == "kernel_options" || it.nodes.flattenNodes().none { n -> n.type == "kernel_options" })
                    require(it.nodes.flattenNodes().none { n -> n.type in setOf("plan_tools","device_picker","source_editor","gki_versions") })
                }
            }
            if (v4) (pages + destinations.values).checkActions()
            if (workflows.size > 1) {
                require(pages.first().nodes.any { it.visible == null && (it.type == "target_picker" ||
                        (it.bind == "build.target" && it.enabled == null &&
                            it.options.all { option -> option.visible == null } &&
                            it.options.map { option -> option.value }.toSet() == workflows.keys)) }) {
                    "Multiple workflows require a target_picker on the first page"
                }
            }
            val inputs = dispatch["inputs"]?.obj("inputs").orEmpty().mapValues { (key, spec) ->
                require(identifier.matches(key))
                val rule = if (spec is Map<*, *>) spec.obj(key) else emptyMap()
                rule.only("from","transform","separator")
                val value = if (spec is Map<*, *>) rule["from"].scalar() else spec.scalar()
                require(rule["transform"] in listOf(null,"join"))
                val join = if (rule["transform"] == "join") rule["separator"]?.scalar() ?: "," else null
                val literal = !value.startsWith('$')
                val name = if (literal) value else ref(value.drop(1), "")
                require(join == null || types[name] == "multi_select")
                require(spec !is Map<*, *> || !literal) { "$key.from must reference a field" }
                FormInput(name, join, literal)
            }
            val hash = MessageDigest.getInstance("SHA-256").digest(source.toByteArray()).joinToString("") { "%02x".format(it) }
            return BuildOverlay(workflows, pages.map { it.stage }, OverlayForm(hash, pages, inputs, dispatch.flag("inherit"), file != null, translations, workspace, schema = if (v4) 4 else if (v3) 3 else 2, modules = modules, routes = destinations))
        }
    }
}
