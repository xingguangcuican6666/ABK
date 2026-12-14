package com.abk.kernel.ui.screens

import com.abk.kernel.data.model.*
import org.junit.Assert.*
import org.junit.Test

class ModuleGraphTest {
    private val source = """
        version: 4
        workflow: build.yml
        module_index:
          - {id: base, kind: kernel, input: always}
          - {id: a, input: always, depends: [shared]}
          - {id: b, repository: https://example.org/b, depends: [shared]}
          - {id: shared, depends: [leaf]}
          - {id: leaf}
        steps:
          - id: graph
            components:
              - {type: module_graph, layout: tree, direction: vertical, interactive: false}
    """.trimIndent()

    @Test fun sharedDependenciesHaveOneNodeAndMultipleIncomingEdges() {
        val form = BuildOverlay.parse(source).form!!
        assertFalse(form.pages.single().nodes.single().interactive)
        val config = KernelBuildConfig(nyasuModules = listOf("https://example.org/b.git", "https://example.org/extra"))
        val graph = GraphContext(form.modules, emptyList(), "repo").graph(config, emptyMap())
        assertEquals(6, graph.points.size)
        assertEquals(setOf("a", "b"), graph.edges.filter { it.child == "shared" }.map { it.parent }.toSet())
        assertEquals(3, graph.points.getValue("leaf").level)
        assertEquals(3, graph.edges.count { !it.dependency })
        assertTrue(graph.edges.filterNot { it.dependency }.all { it.parent == "base" })
        assertTrue(graph.edges.all { graph.points.getValue(it.parent).level < graph.points.getValue(it.child).level })
    }

    @Test fun unsupportedLayoutsAndLegacyGraphsFailAtParseTime() {
        for (invalid in listOf(source.replace("vertical", "diagonal"), source.replace("version: 4", "version: 3"),
            source.replace("interactive: false", "interactive: enabled"))) {
            assertTrue(runCatching { BuildOverlay.parse(invalid) }.isFailure)
        }
    }
}
