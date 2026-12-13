package com.abk.kernel.data.model

import com.abk.kernel.viewmodel.toInputMap
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class BuildOverlayTest {
    private val root = listOf(File(".."), File(".")).first { it.resolve("overlay.yaml").isFile }
    private val template = root.resolve("overlay.yaml").readText()
    private val guide = root.resolve("docs/build-overlay.md").readText().replace("\r\n", "\n")

    @Test fun validateExternalFile() {
        val input = System.getenv("ABK_OVERLAY_FILE") ?: root.resolve("overlay.yaml").absolutePath
        val file = File(input)
        require(file.isAbsolute && file.isFile) { "ABK_OVERLAY_FILE must be an absolute file path: $input" }
        require(file.length() <= 65536) { "overlay.yaml > 64 KiB" }
        BuildOverlay.parse(file.readText())
    }

    @Test fun guideExamplesUseSupportedStagesAndTargets() {
        val examples = Regex("""```yaml\n([\s\S]*?)\n```""").findAll(guide)
            .map { BuildOverlay.parse(it.groupValues[1]) }.toList()
        assertEquals(2, examples.size)
        assertEquals(listOf(BUILD_TARGET_GKI), examples.first().workflows.keys.toList())
        val full = examples.last()
        assertEquals(listOf(BUILD_TARGET_CUSTOM_SOURCE, BUILD_TARGET_GKI, BUILD_TARGET_ONEPLUS),
            full.workflows.keys.toList())
        assertEquals(listOf("target", "root", "version", "features", "extras"),
            full.stagesFor(true).map { it.id })
        assertEquals(listOf("modules", "summary"), full.stages.last().sections)
        assertEquals(BuildOverlay.parse(template).workflows, full.workflows)
    }

    @Test fun guideInputsMatchAppAndWorkflowDeclarations() {
        val tables = Regex("""```text\n([a-z0-9_\s]+)\n```""").findAll(guide)
            .map { it.groupValues[1].trim().split(Regex("\\s+")) }.toList()
        val targets = listOf(BUILD_TARGET_GKI, BUILD_TARGET_CUSTOM_SOURCE, BUILD_TARGET_ONEPLUS)
        assertEquals(targets.size, tables.size)
        val workflows = BuildOverlay.parse(template).workflows
        targets.zip(tables).forEach { (target, documented) ->
            val actual = KernelBuildConfig(buildTarget = target).toInputMap().keys
            assertEquals(target, actual.size, documented.size)
            assertEquals(target, actual, documented.toSet())
            val file = root.resolve(".github/workflows").resolve(workflows.getValue(target))
            val yaml = org.yaml.snakeyaml.Yaml(org.yaml.snakeyaml.constructor.SafeConstructor(
                org.yaml.snakeyaml.LoaderOptions()))
            val workflow = yaml.load<Map<*, *>>(file.readText())
            // SnakeYAML interprets the unquoted YAML 1.1 key "on" as a boolean.
            val triggers = (workflow["on"] ?: workflow[true]) as Map<*, *>
            val dispatch = triggers["workflow_dispatch"] as Map<*, *>
            assertEquals(target, actual, (dispatch["inputs"] as Map<*, *>).keys)
        }
    }

    @Test fun templatePreservesOriginalFlow() {
        val overlay = BuildOverlay.parse(template)
        assertEquals(BuildStage.ids, overlay.stagesFor(false).map { it.id })
        assertEquals(BuildStage.ids.take(4), overlay.stagesFor(true).map { it.id })
        assertEquals("kernel-custom.yml", overlay.workflows[BUILD_TARGET_GKI])
        assertTrue(overlay.stages[1].validateSource)
    }

    @Test fun customLayoutAndActions() {
        val overlay = BuildOverlay.parse("""
            version: 1
            workflows: {oneplus: special.yaml}
            stages:
              - {id: target, title: Choose, next: Continue}
              - {id: root, spacing: 20, hint: Read, validate: source}
              - {id: version, validate: none}
              - {id: features}
              - {id: extras, oneplus: true, sections: [modules, summary]}
        """.trimIndent())
        assertEquals(listOf(0, 2, 1, 3, 4), overlay.stagesFor(true).map { it.index })
        assertEquals("Continue", overlay.stages.first().next)
        assertEquals(20, overlay.stages[1].spacing)
        assertTrue(overlay.stages[1].validateSource)
        assertFalse(overlay.stages[2].validateSource)
        assertEquals(listOf("modules", "summary"), overlay.stages.last().sections)
    }

    @Test fun malformedOrUnsupportedDocumentsAreRejected() {
        listOf("", "{}", "!!java.lang.String foo", "version: 1\n$template",
            template.replace("version: 1", "version: 2"),
            template.replace("id: root", "id: target"),
            template.replace("id: features", "id: unknown"),
            template.replace("kernel-custom.yml", "../other.yml"),
            template.replace("validate: none", "validate: execute"),
            template.replace("spacing: 12", "spacing: -1"),
            template.replace("modules, stamp", "modules, modules"),
            template + "x".repeat(65537)).forEachIndexed { index, yaml ->
            assertTrue("case $index", runCatching { BuildOverlay.parse(yaml) }.isFailure)
        }
    }
}
