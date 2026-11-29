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

    @Test
    fun addsSeveralEntriesInOneStep() {
        assertEquals(
            "https://github.com/a/x|https://github.com/b/y|https://github.com/c/z",
            addPatchModules("https://github.com/a/x", listOf("https://github.com/b/y", "https://github.com/c/z")),
        )
        assertEquals("https://github.com/a/x", addPatchModules("https://github.com/a/x", emptyList()))
    }

    @Test
    fun removesEveryEntryOfAModuleSetAtOnce() {
        val current = "https://github.com/a/x|https://github.com/b/y@dev|https://github.com/c/z"
        assertEquals(
            "https://github.com/a/x",
            withoutPatchModules(current, listOf("https://github.com/b/y@dev", "https://github.com/c/z")),
        )
    }

    @Test
    fun movesOneEntryAgainstItsNeighbour() {
        val current = "https://github.com/a/x|https://github.com/b/y|https://github.com/c/z"
        assertEquals(
            "https://github.com/b/y|https://github.com/a/x|https://github.com/c/z",
            movedPatchModules(current, "https://github.com/a/x", 1),
        )
        assertEquals(
            "https://github.com/a/x|https://github.com/c/z|https://github.com/b/y",
            movedPatchModules(current, "https://github.com/b/y", 1),
        )
        // Already at the edge: the order stays as it was instead of wrapping around.
        assertEquals(current, movedPatchModules(current, "https://github.com/a/x", -1))
        assertEquals(current, movedPatchModules(current, "https://github.com/c/z", 1))
    }

    @Test
    fun namesAnEntryFromItsRepositoryInsteadOfItsRawAddress() {
        val names = mapOf("https://github.com/b/y" to "Module Y")
        assertEquals("Module Y", patchModuleLabel("https://github.com/b/y@dev", names))
        assertEquals("https://github.com/a/x", patchModuleLabel("https://github.com/a/x", names))
    }
}
