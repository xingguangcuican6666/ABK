package com.abk.kernel.data.model

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class BuildOverlayTest {
    private val template = listOf(File("../overlay.yaml"), File("overlay.yaml")).first { it.isFile }.readText()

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
