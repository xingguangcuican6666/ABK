package com.abk.kernel.data.repository

import android.app.Application
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class RepositorySelectionTest {
    @Test fun branchOverrideAndQueueSurviveRestart() = runBlocking {
        val prefs = PreferencesRepository(RuntimeEnvironment.getApplication())
        prefs.clearAuth()
        prefs.saveBuildQueueJson(1, "legacy-main")
        val branch = "codex/abk-ui-build-flow"
        assertNull(prefs.selectBuildRepository("me/project", 1, false, branch, "main"))
        prefs.saveBuildQueueJson(1, "branch-queue", branch)
        val restored = PreferencesRepository(RuntimeEnvironment.getApplication())
        assertEquals(branch, restored.buildBranch.first())
        assertEquals("legacy-main", restored.selectBuildRepository("me/project", 1, false, null, "main"))
        assertNull(restored.buildBranch.first())
        assertEquals("branch-queue", restored.selectBuildRepository("me/project", 1, false, branch, "main"))
        restored.clearAuth()
        assertNull(restored.buildBranch.first())
    }

    @Test fun queuesRemainWithTheirRepositories() = runBlocking {
        val prefs = PreferencesRepository(RuntimeEnvironment.getApplication())
        prefs.clearAuth()
        assertNull(prefs.selectBuildRepository("owner/one", 1, false))
        prefs.saveBuildQueueJson(1, "queue-one")
        assertNull(prefs.selectBuildRepository("owner/two", 2, false))
        prefs.saveBuildQueueJson(2, "queue-two")
        assertEquals("owner/two", PreferencesRepository(RuntimeEnvironment.getApplication()).forkRepoName.first())
        assertEquals("queue-one", prefs.selectBuildRepository("owner/one", 1, false))
        assertEquals("queue-two", prefs.selectBuildRepository("owner/two", 2, false))
        prefs.clearAuth()
        assertNull(prefs.forkRepoName.first())
        assertNull(prefs.selectBuildRepository("owner/one", 1, false))
    }
}
