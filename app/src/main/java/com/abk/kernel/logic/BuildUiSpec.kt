package com.abk.kernel.logic

/**
 * The build form a repository publishes at `abk/buildui.yml`.
 *
 * The file names the workflow the app dispatches and, in order, the fields the form asks
 * for. Values go to the workflow exactly as `workflow_dispatch.inputs` expect them: every
 * choice, number, text or boolean becomes a string, a multi-line text keeps its newlines and
 * a boolean becomes `true` / `false`.
 *
 * ```yaml
 * workflow: kernel-custom.yml
 * title: Custom kernel           # optional, shown on the build page
 * description: ...               # optional, one line under the title
 * fields:
 *   - id: android_version
 *     label: Android version
 *     type: select               # text | select | multi | bool
 *     options: [android12, android13]
 *     default: android12
 *     required: true
 *   - id: clean_build
 *     label: Clean build
 *     type: bool
 *     default: true
 * ```
 *
 * The reader is deliberately small: the subset of YAML the file needs (nested maps, lists of
 * maps, inline lists, quoted strings, block scalars) is handled by [MiniYaml], so a malformed
 * file fails with a readable message instead of a half-filled form.
 *
 * One optional key is for the app, not the form: `workflow_id: 123` pins the workflow by id,
 * which lets a repository whose workflow list the account may not read still dispatch.
 * `workflow_id` is never sent as an input.
 */
data class BuildUiSpec(
    val workflow: String,
    val title: String = "",
    val description: String = "",
    val fields: List<BuildUiField> = emptyList(),
)

data class BuildUiField(
    val id: String,
    val label: String,
    val type: BuildUiFieldType,
    val options: List<BuildUiOption> = emptyList(),
    val defaultValue: String = "",
    val description: String = "",
    val required: Boolean = false,
    val isPrimary: Boolean = false,
)

/** A choice value and what the form shows for it; `label` falls back to the value. */
data class BuildUiOption(val value: String, val label: String = value)

enum class BuildUiFieldType(val wire: String) {
    Text("text"),
    Select("select"),
    Multi("multi"),
    Bool("bool"),
    ;

    companion object {
        /**
         * Reads `type`; `text` is the default because it accepts anything. Boolean aliases
         * match the spellings workflow files use for their own inputs.
         */
        fun fromWire(raw: String?): BuildUiFieldType? = when (raw?.trim()?.lowercase()) {
            null, "", "text", "string", "number" -> Text
            "select", "choice" -> Select
            "multi", "multiline", "textarea" -> Multi
            "bool", "boolean", "switch" -> Bool
            else -> null
        }
    }
}

sealed interface BuildUiParseResult {
    data class Ok(val spec: BuildUiSpec) : BuildUiParseResult
    data class Error(val message: String) : BuildUiParseResult
}

/** Field type names the form speaks; kept next to the parser so both sides agree. */
object BuildUiSpecParser {
    private const val MAX_FIELDS = 50

    fun parse(yaml: String): BuildUiParseResult {
        val root = try {
            MiniYaml.parse(yaml)
        } catch (e: MiniYamlException) {
            return BuildUiParseResult.Error(e.message ?: "Invalid YAML")
        } as? Map<*, *> ?: return BuildUiParseResult.Error("The file is not a YAML map")

        val workflow = MiniYaml.text(root["workflow"]).trim()
        if (workflow.isBlank()) return BuildUiParseResult.Error("`workflow` is missing")
        if (workflow.contains('/') || workflow.contains("..")) {
            return BuildUiParseResult.Error("`workflow` must be a file name such as kernel-custom.yml")
        }

        val rawFields = root["fields"]
        val fieldNodes = when (rawFields) {
            null -> emptyList<Any?>()
            is List<*> -> rawFields
            else -> return BuildUiParseResult.Error("`fields` must be a list")
        }
        if (fieldNodes.size > MAX_FIELDS) {
            return BuildUiParseResult.Error("At most $MAX_FIELDS fields are supported")
        }

        val fields = mutableListOf<BuildUiField>()
        fieldNodes.forEachIndexed { index, node ->
            val map = node as? Map<*, *>
                ?: return BuildUiParseResult.Error("fields[$index] is not a map")
            val id = MiniYaml.text(map["id"]).trim()
            if (id.isBlank()) return BuildUiParseResult.Error("fields[$index].id is missing")
            if (fields.any { it.id == id }) return BuildUiParseResult.Error("`$id` is declared twice")
            val type = BuildUiFieldType.fromWire(MiniYaml.text(map["type"]))
                ?: return BuildUiParseResult.Error(
                    "fields[$index].type `${
                        MiniYaml.text(map["type"])
                    }` is not one of text, select, multi, bool"
                )
            val options = when (val raw = map["options"]) {
                null -> emptyList()
                is List<*> -> raw.map { optionNode ->
                    when (optionNode) {
                        is Map<*, *> -> {
                            val value = MiniYaml.text(optionNode["value"] ?: optionNode["id"]).trim()
                            BuildUiOption(value, MiniYaml.text(optionNode["label"]).ifBlank { value })
                        }
                        else -> {
                            val value = MiniYaml.text(optionNode)
                            BuildUiOption(value)
                        }
                    }
                }
                else -> return BuildUiParseResult.Error("fields[$index].options must be a list")
            }
            if (type == BuildUiFieldType.Select && options.isEmpty()) {
                return BuildUiParseResult.Error("fields[$index] is a select without options")
            }
            val defaultValue = MiniYaml.text(map["default"]).trim()
            fields += BuildUiField(
                id = id,
                label = MiniYaml.text(map["label"]).ifBlank { id },
                type = type,
                options = options,
                defaultValue = defaultValue.ifBlank {
                    when (type) {
                        BuildUiFieldType.Select -> options.firstOrNull()?.value.orEmpty()
                        BuildUiFieldType.Bool -> "false"
                        else -> ""
                    }
                },
                description = MiniYaml.text(map["description"]).trim(),
                required = MiniYaml.flag(map["required"]),
                isPrimary = MiniYaml.flag(map["primary"]),
            )
        }
        return BuildUiParseResult.Ok(
            BuildUiSpec(
                workflow = workflow,
                title = MiniYaml.text(root["title"]).trim(),
                description = MiniYaml.text(root["description"]).trim(),
                fields = fields,
            )
        )
    }
}

/**
 * The form's current answers: one string per field id, exactly what dispatch sends.
 *
 * Values keep the shape the workflow expects. Booleans are `true` / `false`; a multi-line
 * field keeps the newlines somebody typed. Nothing is trimmed silently, because a value with
 * surrounding spaces is the workflow author's to fix, not the form's.
 */
class BuildUiAnswers(
    private val answers: MutableMap<String, String> = linkedMapOf(),
) {
    fun valueOf(id: String): String = answers[id].orEmpty()

    fun with(id: String, value: String): BuildUiAnswers {
        answers[id] = value
        return this
    }

    /** Only the field ids the spec still declares, in the spec's order. */
    fun inputsOf(spec: BuildUiSpec): Map<String, String> = buildMap {
        spec.fields.forEach { field ->
            put(field.id, answers[field.id] ?: field.defaultValue)
        }
    }

    /**
     * Hands as many previous answers back as still fit: a saved plan or a queue item built
     * against another spec keeps the ids both specs know and fills the rest with defaults.
     */
    fun reusing(spec: BuildUiSpec, previous: Map<String, String>): BuildUiAnswers {
        previous.forEach { (id, value) -> answers[id] = value }
        spec.fields.forEach { field ->
            if (field.type == BuildUiFieldType.Select) {
                // A remembered choice that no longer exists falls back to the form's default.
                val allowed = field.options.map { it.value }
                if (answers[field.id].isNullOrEmpty() || answers[field.id] !in allowed) {
                    answers[field.id] = field.defaultValue
                }
            }
        }
        return this
    }

    /** The ids the spec requires that are still blank; dispatch is refused while any remain. */
    fun missingRequired(spec: BuildUiSpec): List<BuildUiField> = spec.fields.filter { field ->
        field.required && valueOf(field.id).isBlank()
    }

    fun copy(): BuildUiAnswers = BuildUiAnswers(LinkedHashMap(answers))
}

/**
 * A YAML reader for the shape `buildui.yml` takes: block maps, block sequences of maps or
 * scalars, inline `[a, b]` / `{k: v}` collections, quoted and plain scalars, `|` and `>` block
 * scalars, and `#` comments. Anchors, aliases and multi-document streams are refused by name so
 * an author is told why the file did not load instead of getting a half-filled form.
 */
internal object MiniYaml {
    fun text(node: Any?): String = when (node) {
        null -> ""
        is String -> node
        is Boolean -> node.toString()
        is Number -> formatNumber(node)
        is List<*> -> node.joinToString(", ") { text(it) }
        is Map<*, *> -> text(node["value"] ?: node["id"] ?: node["label"])
        else -> node.toString()
    }

    /** YAML's true spellings; anything else that is present and not `false` still counts. */
    fun flag(node: Any?): Boolean = when (node) {
        null -> false
        is Boolean -> node
        is String -> node.trim().lowercase() !in setOf("", "false", "no", "off", "0")
        else -> true
    }

    fun parse(source: String): Any? = Parser(source).parseDocument()

    private fun formatNumber(node: Number): String {
        val double = node.toDouble()
        return if (double % 1.0 == 0.0 && double >= Long.MIN_VALUE && double <= Long.MAX_VALUE) {
            node.toLong().toString()
        } else {
            node.toString()
        }
    }

    private class Line(val indent: Int, val text: String, val number: Int)

    private class Parser(source: String) {
        private val lines: List<Line> = source.lines().mapIndexedNotNull { index, raw ->
            if (raw.contains('\t') && raw.isNotBlank()) {
                throw MiniYamlException("Line ${index + 1}: tabs cannot indent YAML; use spaces")
            }
            val stripped = stripComment(raw)
            if (stripped.isBlank()) null
            else Line(stripped.indexOfFirst { it != ' ' }, stripped.trim(), index + 1)
        }

        fun parseDocument(): Any? {
            if (lines.isEmpty()) return null
            if (lines[0].text == "---" || lines[0].text.startsWith("--- ")) {
                throw MiniYamlException("Multi-document YAML is not supported")
            }
            val (node, next) = parseBlock(0, lines[0].indent)
            if (next < lines.size) fail(lines[next], "Unexpected line")
            return node
        }

        private fun parseBlock(from: Int, indent: Int): Pair<Any?, Int> {
            if (from >= lines.size) return null to from
            val line = lines[from]
            return if (isSequenceItem(line.text)) parseSequence(from, indent) else parseMap(from, indent)
        }

        private fun parseMap(from: Int, indent: Int): Pair<Map<String, Any?>, Int> {
            val result = linkedMapOf<String, Any?>()
            var i = from
            while (i < lines.size) {
                val line = lines[i]
                if (line.indent < indent) break
                if (line.indent > indent || isSequenceItem(line.text)) fail(line, "Unexpected indentation")
                val (key, rest) = splitKey(line)
                if (rest.startsWith("|") || rest.startsWith(">")) {
                    val (block, next) = readBlockScalar(i + 1, indent, rest.first())
                    result[key] = block
                    i = next
                } else if (rest.isNotEmpty()) {
                    result[key] = parseScalar(rest, line)
                    i += 1
                } else if (i + 1 < lines.size && lines[i + 1].indent > indent) {
                    val (child, next) = parseBlock(i + 1, lines[i + 1].indent)
                    result[key] = child
                    i = next
                } else if (i + 1 < lines.size && lines[i + 1].indent == indent && isSequenceItem(lines[i + 1].text)) {
                    // `key:` followed by `- item` at the same indent (YAML allows both).
                    val (child, next) = parseSequence(i + 1, indent)
                    result[key] = child
                    i = next
                } else {
                    result[key] = null
                    i += 1
                }
            }
            return result to i
        }

        private fun parseSequence(from: Int, indent: Int): Pair<List<Any?>, Int> {
            val result = mutableListOf<Any?>()
            var i = from
            while (i < lines.size) {
                val line = lines[i]
                if (line.indent < indent) break
                if (line.indent > indent) fail(line, "Unexpected indentation")
                if (!isSequenceItem(line.text)) break
                val rest = line.text.removePrefix("-").trim()
                when {
                    rest.isEmpty() -> {
                        if (i + 1 < lines.size && lines[i + 1].indent > indent) {
                            val (child, next) = parseBlock(i + 1, lines[i + 1].indent)
                            result += child
                            i = next
                        } else {
                            result += null
                            i += 1
                        }
                    }
                    // `- key: value` opens a map whose remaining keys line up under the first.
                    isMapEntry(rest) -> {
                        val virtual = Line(indent + 2, rest, line.number)
                        val (head, afterHead) = parseMapEntry(virtual, indent + 2)
                        val map = linkedMapOf<String, Any?>()
                        map[head.first] = head.second
                        i = afterHead
                        if (i < lines.size && lines[i].indent == indent + 2 && !isSequenceItem(lines[i].text)) {
                            val (more, next) = parseMap(i, indent + 2)
                            map.putAll(more)
                            i = next
                        }
                        result += map
                    }
                    else -> {
                        result += parseScalar(rest, line)
                        i += 1
                    }
                }
            }
            return result to i
        }

        /** One `key: value` whose value may open a block on the lines after [entry]. */
        private fun parseMapEntry(entry: Line, indent: Int): Pair<Pair<String, Any?>, Int> {
            val (key, rest) = splitKey(entry)
            return when {
                rest.startsWith("|") || rest.startsWith(">") -> {
                    val (block, next) = readBlockScalar(entryIndex(entry), indent, rest.first())
                    (key to block) to next
                }
                rest.isNotEmpty() -> (key to parseScalar(rest, entry)) to entryIndex(entry) + 1
                else -> {
                    val next = entryIndex(entry) + 1
                    if (next < lines.size && lines[next].indent > indent) {
                        val (child, after) = parseBlock(next, lines[next].indent)
                        (key to child) to after
                    } else {
                        (key to null) to next
                    }
                }
            }
        }

        private fun entryIndex(entry: Line): Int = lines.indexOfFirst { it.number == entry.number }

        private fun readBlockScalar(from: Int, parentIndent: Int, style: Char): Pair<String, Int> {
            val collected = mutableListOf<String>()
            var i = from
            while (i < lines.size) {
                val line = lines[i]
                if (line.indent <= parentIndent) break
                collected += line.text
                i += 1
            }
            return if (style == '>') {
                collected.joinToString(" ") to i
            } else {
                collected.joinToString("\n") to i
            }
        }

        private fun parseScalar(raw: String, line: Line): Any? {
            val value = raw.trim()
            if (value.isEmpty()) return null
            if (value.startsWith("&") || value.startsWith("*")) {
                fail(line, "YAML anchors and aliases are not supported")
            }
            if (value.startsWith("!")) fail(line, "YAML tags are not supported")
            if (value.startsWith("[")) {
                return parseInline(collectInline(value, line)).map { parseScalar(it, line) }
            }
            if (value.startsWith("{")) {
                return parseInline(collectInline(value, line)).associate { entry ->
                    val colon = entry.indexOf(':')
                    if (colon <= 0) fail(line, "Expected `key: value` in { }")
                    entry.substring(0, colon).trim().trim('"', '\'') to
                        parseScalar(entry.substring(colon + 1), line)
                }
            }
            if (value.length >= 2 && value.first() == '"' && value.last() == '"') {
                return value.substring(1, value.length - 1)
                    .replace("\\\"", "\"").replace("\\n", "\n").replace("\\\\", "\\")
            }
            if (value.length >= 2 && value.first() == '\'' && value.last() == '\'') {
                return value.substring(1, value.length - 1).replace("''", "'")
            }
            return when (value.lowercase()) {
                "true", "yes", "on" -> true
                "false", "no" -> false
                "null", "~" -> null
                else -> value
            }
        }

        /** Strips the outer brackets of an inline collection; unbalanced input is an error. */
        private fun collectInline(value: String, line: Line): String {
            val open = value.first()
            val close = if (open == '[') ']' else '}'
            if (!value.endsWith(close)) fail(line, "Unclosed `$open` on one line")
            return value.substring(1, value.length - 1)
        }

        private fun parseInline(body: String): List<String> = splitTopLevel(body)

        private fun splitKey(line: Line): Pair<String, String> {
            val idx = keyColon(line.text)
            if (idx <= 0) fail(line, "Expected `key: value`")
            return line.text.substring(0, idx).trim().trim('"', '\'') to line.text.substring(idx + 1).trim()
        }

        private fun fail(line: Line, message: String): Nothing = throw MiniYamlException("Line ${line.number}: $message")
    }

    private fun isSequenceItem(text: String): Boolean = text == "-" || text.startsWith("- ")

    /** `key: v` or `key:`; a scalar like `https://x` is not a map entry. */
    private fun isMapEntry(text: String): Boolean = keyColon(text) > 0

    /** The first `:` that ends a key — outside quotes and followed by a space or the end. */
    private fun keyColon(text: String): Int {
        var quote: Char? = null
        for (index in text.indices) {
            val ch = text[index]
            if (quote != null) {
                if (ch == quote) quote = null
                continue
            }
            if (ch == '"' || ch == '\'') {
                quote = ch
                continue
            }
            if (ch == ':' && (index + 1 >= text.length || text[index + 1] == ' ')) return index
        }
        return -1
    }

    /** `#` outside quotes starts a comment; `#` inside a word is kept. */
    private fun stripComment(raw: String): String {
        var quote: Char? = null
        for (index in raw.indices) {
            val ch = raw[index]
            if (quote != null) {
                if (ch == quote) quote = null
                continue
            }
            if (ch == '"' || ch == '\'') {
                quote = ch
                continue
            }
            if (ch == '#' && (index == 0 || raw[index - 1].isWhitespace())) return raw.substring(0, index)
        }
        return raw
    }

    private fun splitTopLevel(body: String): List<String> {
        val parts = mutableListOf<String>()
        val current = StringBuilder()
        var depth = 0
        var quote: Char? = null
        body.forEach { ch ->
            when {
                quote != null && ch == quote -> { quote = null; current.append(ch) }
                quote != null -> current.append(ch)
                ch == '"' || ch == '\'' -> { quote = ch; current.append(ch) }
                ch == '[' || ch == '{' -> { depth += 1; current.append(ch) }
                ch == ']' || ch == '}' -> { depth -= 1; current.append(ch) }
                ch == ',' && depth == 0 -> { parts += current.toString().trim(); current.clear() }
                else -> current.append(ch)
            }
        }
        if (current.isNotBlank()) parts += current.toString().trim()
        return parts
    }
}

class MiniYamlException(message: String) : Exception(message)
