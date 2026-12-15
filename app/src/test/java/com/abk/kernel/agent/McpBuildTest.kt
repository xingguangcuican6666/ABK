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
        assertFalse(draft.confirmation().contains("do-not-publish"))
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
}
