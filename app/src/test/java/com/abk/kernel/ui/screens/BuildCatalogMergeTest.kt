package com.abk.kernel.ui.screens

import com.abk.kernel.data.model.CustomExternalModule
import com.abk.kernel.data.model.CustomExternalModuleStage
import com.abk.kernel.data.model.ModuleCatalogItem
import com.abk.kernel.data.model.ModuleCatalogItemKind
import com.abk.kernel.data.model.ModuleCatalogRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BuildCatalogMergeTest {
    @Test
    fun savedManualModuleRemainsVisibleAfterSourceRepositoryIsRemoved() {
        val saved = listOf(
            CustomExternalModule(url = "https://example.com/ManualModule", stage = CustomExternalModuleStage.AFTER_PATCH),
            CustomExternalModule(url = "https://example.com/ManualModule", stage = CustomExternalModuleStage.BEFORE_BUILD)
        )

        val merged = mergeBuildPageCatalogModules(emptyList(), saved)

        assertEquals(1, merged.size)
        assertEquals("https://example.com/ManualModule", merged.single().module.repoUrl)
        assertTrue(merged.single().sources.isEmpty())
        assertEquals(
            setOf(CustomExternalModuleStage.AFTER_PATCH, CustomExternalModuleStage.BEFORE_BUILD),
            merged.single().module.supportedStages.toSet()
        )
    }

    @Test
    fun multipleSavedStagesProduceOneSelectionCard() {
        val saved = listOf(
            CustomExternalModule(url = "https://example.com/module", stage = CustomExternalModuleStage.AFTER_PATCH),
            CustomExternalModule(url = "https://example.com/module", stage = CustomExternalModuleStage.BEFORE_BUILD),
            CustomExternalModule(url = "https://example.com/module", stage = CustomExternalModuleStage.AFTER_PATCH)
        )

        val merged = mergeBuildPageCatalogModules(emptyList(), saved)

        assertEquals(1, merged.size)
        assertEquals(2, merged.single().module.supportedStages.size)
    }

    @Test
    fun sameUrlKeepsModuleAndModuleSetAsSeparateSelections() {
        val url = "https://example.com/shared"
        val ordinary = ModuleCatalogItem(name = "Ordinary", repoUrl = url)
        val moduleSet = ModuleCatalogItem(
            name = "Set",
            kind = ModuleCatalogItemKind.MODULE_SET,
            repoUrl = url
        )
        val saved = listOf(
            CustomExternalModule(url = url),
            CustomExternalModule(
                url = "$url/child",
                entryKind = "module_set_child",
                groupRepoUrl = url,
                childId = "child",
                childName = "Child",
                groupName = "Set"
            )
        )

        val merged = mergeBuildPageCatalogModules(
            repositories = listOf(ModuleCatalogRepository(name = "Repo", modules = listOf(ordinary, moduleSet))),
            savedEntries = saved
        )

        assertEquals(2, merged.size)
        assertEquals(setOf(ordinary.selectionKey(), moduleSet.selectionKey()), merged.map { it.module.selectionKey() }.toSet())
    }

    @Test
    fun syntheticOrdinaryItemSupportsEverySavedStage() {
        val saved = listOf(
            CustomExternalModule(url = "https://example.com/orphan", stage = CustomExternalModuleStage.BEFORE_BUILD),
            CustomExternalModule(url = "https://example.com/orphan", stage = CustomExternalModuleStage.AFTER_PATCH)
        )

        val merged = mergeBuildPageCatalogModules(emptyList(), saved)

        assertEquals(
            listOf(CustomExternalModuleStage.BEFORE_BUILD, CustomExternalModuleStage.AFTER_PATCH),
            merged.single().module.recommendedStages
        )
        assertEquals(setOf(CustomExternalModuleStage.AFTER_PATCH, CustomExternalModuleStage.BEFORE_BUILD),
            merged.single().module.supportedStages.toSet())
    }
}
