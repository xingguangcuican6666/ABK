package com.abk.kernel.data.model

import com.abk.kernel.viewmodel.toInputMap
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class OverlayV4Test {
    @Test fun officialRoutesPreserveInputs() {
        val form = BuildOverlay.parse(File("../overlay-v4.yaml").readText()).form!!.localized(java.util.Locale.CHINA)
        assertEquals(4, form.schema)
        for (target in listOf("gki", "custom_source", "oneplus")) {
            val c = KernelSupport.normalize(KernelBuildConfig(buildTarget = target))
            val snapshot = form.evaluate(c, "repo", "dev", c.toInputMap())
            assertEquals(c.toInputMap(), snapshot.inputs)
            assertEquals("构建模块", snapshot.routes.getValue("modules").stage.title)
            assertEquals(listOf("module_graph", "module_picker", "module_inactive"),
                snapshot.routes.getValue("modules").nodes.map { it.type })
            assertEquals(target != "oneplus", "options" in snapshot.routes)
            assertTrue(snapshot.errors.toString(), snapshot.errors.isEmpty())
        }
    }

    private val example = $$"""
        version: 4
        workflow: demo.yml
        templates:
          toggle:
            parameters: [key, label]
            components:
              - {type: switch, id: "$key", title: "$label"}
        steps:
          - id: main
            components:
              - {template: toggle, args: {key: visible, label: Show}}
              - {type: navigation, route: advanced, title: Advanced, visible_if: "visible == true"}
        pages:
          advanced:
            title: Advanced
            components:
              - type: switch
                id: enabled
                on_change:
                  - when: "enabled == true"
                    set: {note: hello}
              - {type: text_input, id: note, required: true}
              - type: button
                title: Done
                on_click: [{validate: true}, {navigate: details}]
          details:
            title: Details
            components:
              - type: button
                title: Reset
                on_click: [{reset: advanced.note}, {back: true}]
        dispatch:
          inputs:
            note: $advanced.note
    """.trimIndent()

    @Test fun eventsValidateAndDispatchOnlyReachablePages() {
        val form = BuildOverlay.parse(example).form!!
        var config = KernelBuildConfig()
        fun snapshot() = form.evaluate(config, "repo", "dev", emptyMap())
        fun fire(node: FormNode, value: String? = null): OverlayEventResult =
            form.handleEvent(config, "repo", "dev", snapshot(), node, value) { emptyMap() }
                .also { config = it.config }
        fun toggle() = snapshot().pages.single().nodes.first().children.single()
        assertTrue(snapshot().routes.isEmpty())
        assertFalse("note" in snapshot().inputs)
        fire(toggle(), "true")
        assertEquals("advanced", fire(snapshot().pages.single().nodes.last()).navigation)
        val nodes = snapshot().routes.getValue("advanced").nodes
        assertNotNull(fire(nodes.last()).error)
        fire(nodes.first(), "true")
        assertEquals("hello", snapshot().inputs["note"])
        assertEquals("details", fire(nodes.last()).navigation)
        assertEquals("", fire(snapshot().routes.getValue("details").nodes.single()).navigation)
        assertEquals("", snapshot().inputs["note"])
        fire(toggle(), "false")
        assertTrue(snapshot().errors.isEmpty())
    }

    @Test fun stackReusesAncestorsAndBackPopsOneLevel() {
        val stack = emptyList<String>().navigateOverlay("a").navigateOverlay("b").navigateOverlay("c")
        assertEquals(listOf("a", "b"), stack.navigateOverlay(""))
        assertEquals(listOf("a"), stack.navigateOverlay("a"))
        assertEquals(stack, stack.navigateOverlay("c"))
    }

    @Test fun documentedExampleAndConditionalNavigation() {
        val doc = File("../docs/build-overlay-v4.md").readText().substringAfter("```yaml").substringBefore("```")
        val form = BuildOverlay.parse(doc).form!!
        val config = KernelBuildConfig(overlayScope = form.scope("repo"), overlayValues = mapOf("setup.custom" to "true"))
        val snapshot = form.evaluate(config, "repo", "dev", emptyMap())
        val debug = snapshot.routes.getValue("advanced").nodes.first()
        val result = form.handleEvent(config, "repo", "dev", snapshot, debug, "true") { emptyMap() }
        assertEquals("debug", form.evaluate(result.config, "repo", "dev", emptyMap()).inputs["profile"])
        val conditional = BuildOverlay.parse(example.replace("{navigate: details}",
            "{when: 'enabled == true', navigate: details}")).form!!
        val visible = config.copy(overlayScope = conditional.scope("repo"), overlayValues = mapOf("main.visible" to "true"))
        assertEquals(setOf("advanced"), conditional.evaluate(visible, "repo", "dev", emptyMap()).routes.keys)
    }

    @Test fun untrustedActionsFailClosed() {
        for (bad in listOf("route: missing", "route: https://example.org"))
            assertTrue(runCatching { BuildOverlay.parse(example.replace("route: advanced", bad)) }.isFailure)
        for (bad in listOf("shell: ls", "set: {inputs.kpm_password: secret}", "set: {enabled: bogus}"))
            assertTrue(runCatching { BuildOverlay.parse(example.replace("set: {note: hello}", bad)) }.isFailure)
    }
}
