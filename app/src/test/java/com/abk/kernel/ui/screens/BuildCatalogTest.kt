package com.abk.kernel.ui.screens

import android.app.Application
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import com.abk.kernel.data.model.*
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.view.drawToBitmap
import com.abk.kernel.R
import com.abk.kernel.ui.blur.BlurScreenScaffold
import com.abk.kernel.ui.components.AppTopBar
import com.abk.kernel.ui.theme.AbkTheme
import com.abk.kernel.viewmodel.MainUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "zh-rCN-w360dp-h740dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BuildCatalogTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private fun snapshot(name: String) {
        compose.waitForIdle()
        val image = compose.runOnIdle { compose.activity.window.decorView.drawToBitmap() }
        val directory = java.io.File("build/reports/ui-preview").apply { mkdirs() }
        directory.resolve("$name.png").outputStream().use {
            image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun stagesAndSetChildrenCountOnce() {
        val group = CustomExternalModule(url = "child", groupRepoUrl = "Repo", childId = "a",
            entryKind = CustomExternalModuleEntryKind.MODULE_SET_CHILD)
        val saved = catalogSelections(listOf(group,
            group.copy(stage = CustomExternalModuleStage.BEFORE_BUILD),
            group.copy(childId = "b", url = "child2"),
            CustomExternalModule("REPO"), CustomExternalModule("repo", "before_build")))
        val module = ModuleCatalogItem(repoUrl = "repo")
        assertEquals(2, saved.size)
        assertEquals(2, saved.getValue(module.selectionKey()).size)
        val children = saved.getValue(module.copy(kind = ModuleCatalogItemKind.MODULE_SET).selectionKey())
        assertEquals(3, children.size)
        assertEquals(listOf("a", "b"), children.map { it.childId }.distinct())
        assertEquals(CustomExternalModuleStage.options.toSet(),
            children.filter { it.childId == "a" }.map { it.stage }.toSet())
    }

    @Test fun selectedCardShowsReadableStagesAndKeepsEditSeparateFromRepositoryLink() {
        var edits = 0
        var repositoryOpens = 0
        val module = ModuleCatalogItem(name = "Build Notes", repoUrl = "notes",
            supportedStages = CustomExternalModuleStage.options)
        val saved = listOf(
            CustomExternalModule("notes", CustomExternalModuleStage.AFTER_PATCH),
            CustomExternalModule("notes", CustomExternalModuleStage.BEFORE_BUILD)
        )
        compose.setContent {
            AbkTheme(themeMode = "light", dynamicColorEnabled = false) {
                CatalogChoice(module, listOf("ABK"), saved,
                    onChoose = { edits++ }, onOpen = { repositoryOpens++ })
            }
        }

        compose.onNodeWithText(module.name).assertIsSelected()
        compose.onNodeWithContentDescription("已加入").assertExists()
        compose.onNodeWithText("已选阶段 · 应用补丁后 / 编译前").assertExists()
        compose.onNodeWithText(CustomExternalModuleStage.AFTER_PATCH, substring = true).assertDoesNotExist()
        compose.onNodeWithText(CustomExternalModuleStage.BEFORE_BUILD, substring = true).assertDoesNotExist()
        compose.onNodeWithText(module.name).performClick()
        compose.runOnIdle {
            assertEquals(1, edits)
            assertEquals(0, repositoryOpens)
        }

        compose.onNodeWithContentDescription(RuntimeEnvironment.getApplication().getString(R.string.module_repo_open_repo))
            .performClick()
        compose.runOnIdle {
            assertEquals(1, edits)
            assertEquals(1, repositoryOpens)
        }
    }

    @Test fun buildPlanSummaryCountsModulesInsteadOfInjectionStagesAndHonorsDisabledState() {
        val child = CustomExternalModule(url = "child", groupRepoUrl = "set", childId = "a",
            entryKind = CustomExternalModuleEntryKind.MODULE_SET_CHILD)
        val config = KernelBuildConfig(customExternalModules = listOf(
            CustomExternalModule("plain", CustomExternalModuleStage.AFTER_PATCH),
            CustomExternalModule("plain", CustomExternalModuleStage.BEFORE_BUILD),
            child, child.copy(stage = CustomExternalModuleStage.BEFORE_BUILD),
            child.copy(url = "child2", childId = "b")
        ))
        val enabled = mutableStateOf(true)
        compose.setContent {
            AbkTheme(themeMode = "light", dynamicColorEnabled = false) {
                Text(buildPlanSummary(config.copy(useCustomExternalModules = enabled.value)))
            }
        }

        compose.onNodeWithText("外部模块 2", substring = true).assertExists()
        compose.runOnIdle { enabled.value = false }
        compose.onNodeWithText("外部模块 0", substring = true).assertExists()
    }

    @Test fun selectFilterAndReturn() {
        var returned = false
        val notes = ModuleCatalogItem(name = "Build Notes", repoUrl = "notes", author = "Studio", version = "1.2",
            description = "整理构建版本与变更记录。", supportedStages = CustomExternalModuleStage.options)
        val items = listOf(notes, ModuleCatalogItem(name = "Config Report", repoUrl = "report", version = "2.0",
            description = "生成当前配置摘要，方便比较不同构建。"),
            ModuleCatalogItem(name = "Local Version", repoUrl = "version", version = "1.0",
            description = "为构建版本添加自定义标记。"))
        compose.setContent {
            var selected by remember { mutableStateOf(false) }
            var only by remember { mutableStateOf(false) }
            AbkTheme(themeMode = "light", dynamicColorEnabled = false) {
                BlurScreenScaffold(MainUiState(blurEnabled = false).blurConfig,
                    containerColor = MaterialTheme.colorScheme.surface,
                    topBar = { AppTopBar(stringResource(R.string.catalog_title)) }) { top ->
                    Column(Modifier.fillMaxSize().padding(top = top + 10.dp)) {
                        Column(Modifier.weight(1f).padding(horizontal = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            CatalogFilters("", {}, if (selected) 1 else 0, only) { only = it }
                            items.forEach { module ->
                                val saved = if (module == notes && selected) listOf(CustomExternalModule("notes")) else emptyList()
                                if (!only || saved.isNotEmpty()) CatalogChoice(module, listOf("ABK"), saved, { selected = true }, {})
                            }
                        }
                        CatalogReturnButton { returned = true }
                    }
                }
            }
        }
        compose.onNodeWithText(notes.name).performClick()
        snapshot("build-catalog")
        compose.onNodeWithText("已选 1").performClick()
        compose.onNodeWithText("Config Report").assertDoesNotExist()
        compose.onNodeWithText("Build Notes").assertExists()
        compose.onNodeWithText("返回构建").performClick()
        compose.runOnIdle { assertEquals(true, returned) }
    }
}
