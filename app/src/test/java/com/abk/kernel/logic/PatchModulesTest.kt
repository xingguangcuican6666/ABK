package com.abk.kernel.logic

import org.junit.Assert.assertEquals
import org.junit.Test

class PatchModulesTest {

    @Test
    fun joinsPickedRepositoriesWithTheWorkflowSeparator() {
        assertEquals(
            "https://github.com/a/x|https://github.com/b/y",
            mergedPatchModules("https://github.com/a/x", "https://github.com/b/y"),
        )
    }

    @Test
    fun pickingTheSameRepositoryTwiceKeepsOneEntry() {
        assertEquals(
            "https://github.com/a/x",
            mergedPatchModules("https://github.com/a/x", "https://github.com/a/x"),
        )
    }

    @Test
    fun keepsAReferencePinnedToARepository() {
        assertEquals(
            "https://github.com/a/x|https://github.com/b/y@dev",
            mergedPatchModules("https://github.com/a/x", "https://github.com/b/y@dev"),
        )
    }

    @Test
    fun readsAHandWrittenNewlineValueAsSeparateEntries() {
        assertEquals(
            listOf("https://github.com/a/x", "https://github.com/b/y"),
            patchModuleEntries("https://github.com/a/x\nhttps://github.com/b/y\n"),
        )
    }

    @Test
    fun addingToAnEmptyValueDoesNotLeaveALeadingSeparator() {
        assertEquals("https://github.com/a/x", mergedPatchModules("", "https://github.com/a/x"))
    }
}
