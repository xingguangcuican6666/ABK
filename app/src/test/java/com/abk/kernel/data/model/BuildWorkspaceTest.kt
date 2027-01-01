package com.abk.kernel.data.model

import org.junit.Assert.*
import org.junit.Test

class BuildWorkspaceTest {
    private val source = """
        version: 2
        workflow: custom.yml
        workspace:
          roots: [ExampleSU, None]
          root_input: method
          release_repo: owner/releases
          tag_prefix: gki-
          artifact_prefixes: [device-x-]
        steps:
          - id: review
            type: review
    """.trimIndent()

    @Test fun customRulesAndArtifactSignals() {
        val rules = requireNotNull(BuildOverlay.parse(source).form).workspace
        assertEquals(listOf("ExampleSU", "None"), rules.roots)
        assertEquals("method", rules.rootInput)
        assertEquals("owner/releases", rules.releaseRepo)
        assertTrue(rules.kernelArtifact("device-x-stable"))
        assertTrue(rules.kernelArtifact("AnyKernel3-android14.zip"))
        assertFalse(rules.kernelArtifact("device-x-debug.apk"))
        assertFalse(rules.kernelArtifact("abk-apks"))
        assertFalse(WorkspaceRules().kernelArtifact("device-x-stable"))
    }

    @Test fun rejectsInvalidReleaseSource() {
        assertTrue(runCatching { BuildOverlay.parse(source.replace("owner/releases", "../other")) }.isFailure)
    }

    @Test fun commitMessagesDoNotImplyKernelBuilds() {
        val app = WorkflowRun(1L, "Build ABK App", "completed", "failure", "", "", "", 1, 2L,
            "main", "feat(kernel): add features")
        assertFalse(app.isKernelBuild())
        assertFalse(app.copy(name = "Kernel docs").isKernelBuild())
        assertTrue(app.copy(name = "Custom build", declaredKernel = true).isKernelBuild())
    }

    @Test fun runnerDeclarationsAreScopedAndValidated() {
        fun parse(value: String) = BuildOverlay.parse(source.replace("roots:", "runners: $value\n  roots:"))
            .form!!.workspace.runners
        val item = "{title: CI, workflow: custom.yml, variable: CI_RUNNER, enabled_variable: CI_ENABLED}"
        assertEquals(".github/workflows/custom.yml", parse("[$item]")!!.single().workflowPath)
        assertEquals(emptyList<KernelRunnerTarget>(), parse("[]"))
        for (invalid in listOf("[$item, $item]", "[$item]".replace("custom.yml", "../custom.yml"),
                "[$item]".replace("CI_ENABLED", "CI_RUNNER"), "[$item]".replace("CI_RUNNER", "GITHUB_TOKEN"))) {
            assertTrue(runCatching { parse(invalid) }.isFailure)
        }
    }
}
