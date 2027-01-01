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

    @Test fun workspaceOverridesFollowBranchesAndIgnoreStaleWrites() = runBlocking {
        val prefs = PreferencesRepository(RuntimeEnvironment.getApplication())
        prefs.clearAuth()
        prefs.saveUsername("Me")
        prefs.setNotifyBuild(true)
        prefs.setAutoDownload(true)
        prefs.setPrebuiltGkiEnabled(null, true)
        prefs.selectBuildRepository("me/project", 42, false, "dev")
        val dev = "me:42:dev"
        prefs.setBuildOverride(dev, true, false)
        prefs.setBuildOverride(dev, false, false)
        prefs.setPrebuiltGkiEnabled(dev, false)
        prefs.selectBuildRepository("me/project", 42, false, "main")
        prefs.setPrebuiltGkiEnabled(dev, false)
        prefs.setBuildOverride(dev, true, false)
        assertTrue(prefs.notifyBuild.first())
        assertTrue(prefs.autoDownload.first())
        assertTrue(prefs.prebuiltGkiEnabled.first())
        prefs.selectBuildRepository("me/project", 42, false, "dev")
        assertFalse(prefs.notifyBuild.first())
        assertFalse(prefs.autoDownload.first())
        assertFalse(prefs.prebuiltGkiEnabled.first())
        prefs.setBuildOverride(dev, true, null)
        assertTrue(prefs.notifyBuild.first())
        prefs.clearAuth()
        assertTrue(prefs.autoDownload.first())
    }
}
