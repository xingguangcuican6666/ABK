package com.abk.kernel.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

class WorkspaceOriginTest {
    private val upstream = GitHubRepo(1, "ABK", "owner/ABK", false, false, "")
    private val fork = upstream.copy(id = 2, fullName = "user/custom", fork = true, parent = upstream)

    @Test fun classifyRepositoryAndForkChanges() {
        val source = "Owner/abk"
        assertEquals(WorkspaceOrigin.UPSTREAM, upstream.workspaceOrigin(source))
        assertEquals(WorkspaceOrigin.THIRD_PARTY, fork.copy(fork = false).workspaceOrigin(source))
        assertEquals(WorkspaceOrigin.THIRD_PARTY, fork.copy(parent = fork).workspaceOrigin(source))
        assertEquals(WorkspaceOrigin.UNVERIFIED, fork.workspaceOrigin(source))
        assertEquals(WorkspaceOrigin.UNVERIFIED, fork.copy(parent = null).workspaceOrigin(source))
        assertEquals(WorkspaceOrigin.UNCHANGED_FORK, fork.workspaceOrigin(source, CompareResult("identical", 0, 0, 0)))
        assertEquals(WorkspaceOrigin.UNCHANGED_FORK, fork.workspaceOrigin(source, CompareResult("behind", 0, 2, 0)))
        assertEquals(WorkspaceOrigin.MODIFIED_FORK, fork.workspaceOrigin(source, CompareResult("ahead", 1, 0, 1)))
        assertEquals(WorkspaceOrigin.MODIFIED_FORK, fork.workspaceOrigin(source, CompareResult("diverged", 1, 2, 1)))
    }
}
