package com.abk.kernel.agent

import com.abk.kernel.data.model.*
import com.abk.kernel.viewmodel.MainUiState
import com.google.gson.Gson
import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class McpBuildTest {
    private val state = MainUiState(
        forkRepo = GitHubRepo(1, "demo", "user/demo", false, false, "", "test"),
        buildOverlay = BuildOverlay.parse(File("../overlay-v4.yaml").readText()),
        buildConfig = KernelBuildConfig(kpmPassword = "do-not-publish")
    )
    private fun draft(changes: String) = McpBuild(state, JsonParser.parseString("""{"changes":[$changes]}""").asJsonObject)

    @Test fun evaluatesLiveOverlayWithoutMutatingTheApp() {
        val draft = draft("""{"id":"root.provider","value":"BakaSU"},{"id":"features.use_zram","value":"true"}""")
        draft.validate()
        assertEquals("user/demo@test", draft.workspace)
        assertEquals("BakaSU", draft.inputs["kernelsu_variant"])
        assertTrue(draft.config.useZram)
        assertFalse(state.buildConfig.useZram)
        val preview = Gson().toJson(draft.preview())
        assertTrue(preview.contains("abk_control"))
        assertTrue(preview.contains("zram_full_algo"))
        assertFalse(preview.contains("do-not-publish"))
        assertFalse(draft.confirmation().any { it.value.contains("do-not-publish") })
    }

    @Test fun pickersFollowTargetAndKernel() {
        val gki = draft("""{"id":"gki:kernel","value":"6.1"},{"id":"gki:subLevel","value":"118"}""")
        assertEquals("android14", gki.config.androidVersion)
        assertEquals("118", gki.config.subLevel)
        val phone = draft("""{"id":"target.platform","value":"oneplus"}""")
        assertTrue(Gson().toJson(phone.preview()).contains("oneplus:manifest"))
        assertFalse(Gson().toJson(phone.preview()).contains("gki:kernel"))
    }

    @Test fun rejectsHiddenUnknownAndUnadvertisedValues() {
        for (change in listOf("""{"id":"features.zram_full_algo","value":"true"}""",
            """{"id":"root.provider","value":"unknown"}""", """{"id":"secret","value":"true"}""")) {
            assertThrows(McpFailure::class.java) { draft(change) }
        }
    }

    @Test fun customWorkspaceReplacesNativeControlsAndRejectsStaleOverlay() {
        val source = $$"""
            version: 4
            workflow: package.yml
            steps:
              - id: package
                components:
                  - {type: switch, id: advanced}
                  - {type: navigation, route: tuning, title: Tune, visible_if: "advanced == true"}
            pages:
              tuning:
                title: Tuning
                components:
                  - {type: slider, id: workers, min: 1, max: 8, default: 2}
            dispatch:
              inputs:
                parallelism: $tuning.workers
        """.trimIndent()
        val custom = state.copy(branchOverride = "package", buildOverlay = BuildOverlay.parse(source))
        val args = JsonParser.parseString("{}").asJsonObject
        val initial = McpBuild(custom, args).preview()
        val json = Gson().toJson(initial)
        assertFalse(json.contains("gki:"))
        assertFalse(json.contains("root.provider"))
        assertFalse(json.contains("tuning.workers"))
        assertEquals(emptyMap<String, String>(), initial["pickers"])
        args.addProperty("workspace", initial["workspace"].toString())
        args.addProperty("overlayScope", initial["overlayScope"].toString())
        args.add("changes", JsonParser.parseString("""[{"id":"package.advanced","value":"true"},{"id":"tuning.workers","value":"6"}]"""))
        val edited = McpBuild(custom, args)
        assertEquals("package.yml", edited.workflow)
        assertEquals(mapOf("parallelism" to "6"), edited.inputs)
        assertTrue(Gson().toJson(edited.preview()).contains("tuning.workers"))
        assertThrows(McpFailure::class.java) { McpBuild(state, args) }
        val changed = custom.copy(buildOverlay = BuildOverlay.parse(source.replace("max: 8", "max: 9")))
        assertThrows(McpFailure::class.java) { McpBuild(changed, args) }
        args.getAsJsonArray("changes")[1].asJsonObject.addProperty("value", "10")
        assertThrows(McpFailure::class.java) { McpBuild(custom, args) }
    }
}
