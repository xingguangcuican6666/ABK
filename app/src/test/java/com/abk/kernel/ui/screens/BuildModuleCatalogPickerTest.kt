package com.abk.kernel.ui.screens

import com.abk.kernel.data.model.BuildModuleCatalogChild
import org.junit.Assert.assertEquals
import org.junit.Test

class BuildModuleCatalogPickerTest {
    @Test
    fun groupsModuleSetChildrenByRepositoryUrl() {
        val groups = groupModuleSetChildrenByRepository(
            listOf(
                BuildModuleCatalogChild(
                    id = "patch-a",
                    name = "Patch A",
                    repoUrl = "https://github.com/example/shared"
                ),
                BuildModuleCatalogChild(
                    id = "patch-b",
                    name = "Patch B",
                    repoUrl = " HTTPS://github.com/example/shared "
                ),
                BuildModuleCatalogChild(
                    id = "patch-c",
                    name = "Patch C",
                    repoUrl = "https://github.com/example/other"
                )
            )
        )

        assertEquals(2, groups.size)
        assertEquals(listOf("patch-a", "patch-b"), groups.first().map { it.id })
        assertEquals(listOf("patch-c"), groups.last().map { it.id })
    }
}
