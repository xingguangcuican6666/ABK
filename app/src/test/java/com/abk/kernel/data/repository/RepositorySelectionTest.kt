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
