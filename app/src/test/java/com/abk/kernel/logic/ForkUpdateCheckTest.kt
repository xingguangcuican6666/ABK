package com.abk.kernel.logic

import com.abk.kernel.data.model.CompareDetail
import com.abk.kernel.data.model.CompareFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ForkUpdateCheckTest {

    private fun compare(
        ahead: Int = 0,
        behind: Int = 0,
        files: List<String>? = listOf(".github/workflows/kernel-custom.yml"),
    ) = CompareDetail(
        aheadBy = ahead,
        behindBy = behind,
        totalCommits = behind + ahead,
        files = files?.map { CompareFile(it) },
    )

    @Test
    fun aCurrentForkNeedsNothing() {
        val update = evaluateForkUpdate(compare())
        assertEquals(0, update?.commitsToSync)
        assertFalse(needsForkUpdate(update))
    }

    @Test
    fun upstreamCommitsAreWhatSyncWouldBring() {
        val update = evaluateForkUpdate(compare(behind = 3))
        assertEquals(3, update?.commitsToSync)
        assertTrue(needsForkUpdate(update))
    }

    @Test
    fun onlyTheAppsOwnFilesAreListed() {
        val update = evaluateForkUpdate(
            compare(
                behind = 4,
                files = listOf("README.md", "abk/buildui.yml", "abk/buildui.yml", "docs/x.md"),
            )
        )
        assertEquals(listOf("abk/buildui.yml"), update?.changedPaths)
    }

    @Test
    fun upstreamFilesNobodyListedMeansNoNames() {
        // GitHub omits files on a large compare; the commit count still says there is an update.
        val update = evaluateForkUpdate(compare(behind = 2, files = null))
        assertEquals(2, update?.commitsToSync)
        assertTrue(update!!.changedPaths.isEmpty())
        assertTrue(needsForkUpdate(update))
    }

    @Test
    fun anUnreadableAnswerKeepsTheCallerGuessing() {
        assertNull(evaluateForkUpdate(null))
    }

    @Test
    fun theShippedFilesAreTheOnesTheAppDispatches() {
        assertTrue(FORK_UPDATE_PATHS.contains("abk/buildui.yml"))
        assertTrue(FORK_UPDATE_PATHS.contains(".github/workflows/kernel-custom.yml"))
    }
}
