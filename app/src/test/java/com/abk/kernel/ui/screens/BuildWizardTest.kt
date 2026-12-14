package com.abk.kernel.ui.screens

import android.app.Application
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import com.abk.kernel.data.model.*
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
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
import com.abk.kernel.viewmodel.toInputMap
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
class BuildWizardTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private fun snapshot(name: String) {
        compose.waitForIdle()
        val image = compose.runOnIdle { compose.activity.window.decorView.drawToBitmap() }
        val directory = java.io.File("build/reports/ui-preview").apply { mkdirs() }
        directory.resolve("$name.png").outputStream().use {
            image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private var reviews = 0
    private fun render(modules: List<String> = emptyList(), valid: () -> Boolean = { true }) {
        compose.setContent {
            var target by remember { mutableStateOf(BUILD_TARGET_GKI) }
            var config by remember {
                mutableStateOf(KernelSupport.normalize(KernelBuildConfig(nyasuModules = modules)))
            }
            val update: (KernelBuildConfig) -> Unit = { config = KernelSupport.normalize(it) }
            AbkTheme(themeMode = "light", dynamicColorEnabled = false) {
                BlurScreenScaffold(MainUiState(blurEnabled = false).blurConfig,
                    containerColor = MaterialTheme.colorScheme.surface,
                    topBar = { AppTopBar(stringResource(R.string.build_title)) }) { top ->
                    BuildWizard(Modifier.fillMaxSize().padding(top = top),
                        BuildStage.ids.map { BuildStage(it) }.filter { target != BUILD_TARGET_ONEPLUS || it.onePlus },
                        true, false, { if (valid()) null else "invalid" }, { reviews++ }) { step ->
                        if (step == 0) {
                            BuildTargetSelector(target) { target = it }
                            BuildPlanToolsCard(0, 0, 0, false, buildPlanSummary(KernelBuildConfig(buildTarget = target)),
                                {}, {}, {}, {}, {}, {})
                        } else if (target == BUILD_TARGET_GKI) {
                            when (step) {
                                1 -> WizardPanel { GkiVersionFields(config, null, update) }
                                2 -> WizardRoot(config, update)
                                3 -> WizardFeatures(config, update)
                                4 -> {
                                    WizardSummary(config)
                                    WizardDisclosure(stringResource(R.string.build_kernel_options_title),
                                        stringResource(R.string.build_kernel_options_summary, 0, 0, 0, 0), {})
                                    ExternalModuleRepositoryEditor(
                                        config = config,
                                        update = update,
                                        catalogRepositories = emptyList(),
                                        refreshingRepositoryIds = emptySet(),
                                        onAddRepository = {},
                                        onRefreshRepository = {},
                                        onRefreshAll = {},
                                        onDeleteRepository = {},
                                        onLoadModuleSetChildren = { com.abk.kernel.data.repository.Result.Error("not available") }
                                    )
                                    Text(config.nyasuModules.joinToString("|"), Modifier.testTag("build-module-repositories-value"))
                                    WizardStamp(config, update)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun click(id: Int) {
        compose.onNodeWithText(RuntimeEnvironment.getApplication().getString(id)).performClick()
        compose.waitForIdle()
    }

    private fun label(id: Int) =
        compose.onNodeWithText(RuntimeEnvironment.getApplication().getString(id))

    @Test fun gkiStepsAndOptionalFields() {
        render(uniqueModuleUrls(listOf(" https://github.com/example/one ", "",
            "https://github.com/example/two", "https://github.com/example/one/")))
        click(R.string.wizard_next)
        snapshot("wizard-version")
        click(R.string.wizard_next)
        snapshot("wizard-root")
        label(R.string.build_ksu_none).assertIsDisplayed()
        compose.onNodeWithTag("build-root-choice-none").assertIsSelected()
        compose.onNodeWithTag("build-root-choice-nyasu").assertIsNotSelected()
        click(R.string.build_ksu_nyasu)
        compose.onNodeWithTag("build-root-choice-nyasu").assertIsSelected()
        compose.onNodeWithTag("build-root-choice-none").assertIsNotSelected()
        label(R.string.build_nyasu_root_scheme_desc).assertIsDisplayed()
        label(R.string.build_ksu_branch).assertDoesNotExist()
        compose.onNodeWithText(KSU_VARIANT_OFFICIAL).assertDoesNotExist()
        compose.onNodeWithText(KSU_VARIANT_SUKISU).assertDoesNotExist()
        compose.onNodeWithText(KSU_VARIANT_BAKASU).assertDoesNotExist()

        click(R.string.wizard_next)
        snapshot("wizard-features")
        label(R.string.build_enable_zram).assertExists()
        label(R.string.wizard_more).assertDoesNotExist()
        label(R.string.build_enable_ddk).assertDoesNotExist()
        label(R.string.build_enable_ntsync).assertExists()
        label(R.string.build_enable_networking).assertExists()
        label(R.string.build_enable_rekernel).assertExists()
        compose.onNodeWithText("Droidspaces", substring = true).assertExists()
        label(R.string.build_zram_options).assertDoesNotExist()
        label(R.string.build_zram_full_algo).assertDoesNotExist()

        click(R.string.wizard_next)
        snapshot("wizard-extras")
        compose.onNodeWithText("5 / 5").assertExists()
        label(R.string.build_kernel_options_title).assertExists()
        label(R.string.build_external_modules_title).assertIsDisplayed()
        compose.onNodeWithText("one").assertExists()
        compose.onNodeWithTag("build-module-repositories-value").assertTextEquals(
            "https://github.com/example/one|https://github.com/example/two"
        )
        click(R.string.wizard_stamp)
        repeat(3) { click(R.string.wizard_back) }
        compose.onNodeWithText("2 / 5").assertExists()
        click(R.string.wizard_next)
        click(R.string.build_ksu_none)
        compose.onNodeWithTag("build-root-choice-none").assertIsSelected()
        repeat(2) { click(R.string.wizard_next) }
        label(R.string.build_external_modules_title).assertIsDisplayed()
        compose.onNodeWithTag("build-module-repositories-value").assertTextEquals(
            "https://github.com/example/one|https://github.com/example/two"
        )
        repeat(2) { click(R.string.wizard_back) }
        compose.onNodeWithText("3 / 5").assertExists()
        compose.onNodeWithTag("build-root-choice-none").assertIsSelected()
        click(R.string.build_ksu_nyasu)
        repeat(2) { click(R.string.wizard_next) }
        label(R.string.build_external_modules_title).assertIsDisplayed()
        compose.onNodeWithTag("build-module-repositories-value").assertTextEquals(
            "https://github.com/example/one|https://github.com/example/two"
        )
    }

    @Test fun moduleSetSelectionKeepsOtherRepositories() {
        val other = "https://github.com/example/other"
        val child = "https://github.com/example/child"
        val catalog = BuildModuleCatalogRepository(name = "Example", modules = listOf(
            BuildModuleCatalogItem(name = "Collection", repoUrl = "https://github.com/example/set",
                kind = BUILD_MODULE_CATALOG_KIND_MODULE_SET,
                children = listOf(BuildModuleCatalogChild(name = "Child", repoUrl = child))),
            BuildModuleCatalogItem(name = "Other", repoUrl = other, description = "Example module")
        ))
        var selection by mutableStateOf(listOf(other))
        compose.setContent {
            AbkTheme(themeMode = "light", dynamicColorEnabled = false) {
                BuildModuleCatalogPicker(PaddingValues(), selection, listOf(catalog), emptySet(),
                    { selection = it }, {}, {}, {}, {}, { error("Embedded children must be used") })
            }
        }
        snapshot("external-modules")
        compose.onNodeWithText("Collection").performClick()
        click(R.string.build_external_modules_select_all)
        assertEquals(listOf(other, child), selection)
        click(R.string.build_external_modules_deselect_all)
        assertEquals(listOf(other), selection)
    }

    @Test fun onePlusRootStepAlsoOffersNoneAndNyaSU() {
        compose.setContent {
            AbkTheme(themeMode = "light", dynamicColorEnabled = false) {
                var config by remember {
                    mutableStateOf(KernelSupport.normalize(KernelBuildConfig(buildTarget = BUILD_TARGET_ONEPLUS)))
                }
                WizardRoot(config, { config = KernelSupport.normalize(it) }, KernelSupport.onePlusKsuVariantOptions())
            }
        }

        label(R.string.build_ksu_none).assertIsDisplayed()
        label(R.string.build_ksu_nyasu).assertIsDisplayed()
        compose.onNodeWithTag("build-root-choice-none").assertIsSelected()
        compose.onNodeWithTag("build-root-choice-nyasu").assertIsNotSelected()
        click(R.string.build_ksu_nyasu)
        compose.onNodeWithTag("build-root-choice-nyasu").assertIsSelected()
        compose.onNodeWithTag("build-root-choice-official").assertIsNotSelected()
        compose.onNodeWithTag("build-root-choice-sukisu").assertIsNotSelected()
        compose.onNodeWithTag("build-root-choice-bakasu").assertIsNotSelected()
        label(R.string.build_oneplus_ksu_branch_desc).assertDoesNotExist()
        label(R.string.build_oneplus_no_root_scheme_desc).assertIsDisplayed()
    }

    @Test fun selectVersionFromSheet() {
        render()
        click(R.string.wizard_next)
        click(R.string.build_android_version)
        compose.onNodeWithText("14").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("14").assertExists()
        compose.onNodeWithText(KernelSupport.kernelForAndroid("android14")).assertExists()
    }

    @Test fun targetAndReview() {
        render()
        snapshot("wizard")
        click(R.string.build_target_oneplus)
        click(R.string.wizard_next)
        click(R.string.wizard_back)
        compose.onNodeWithText("1 / 4").assertExists()
        repeat(3) { click(R.string.wizard_next) }
        assertEquals(0, reviews)
        click(R.string.wizard_review)
        assertEquals(1, reviews)
    }

    @Test fun overlayUsesStageIdentityAfterReordering() {
        val stages = listOf(BuildStage("target", next = "Choose"), BuildStage("root", title = "Root first"),
            BuildStage("version"), BuildStage("features"), BuildStage("extras"))
        compose.setContent {
            AbkTheme(themeMode = "light", dynamicColorEnabled = false) {
                BuildWizard(Modifier.fillMaxSize(), stages, true, false, { null }, { reviews++ }) {
                    Text("Stage $it")
                }
            }
        }
        compose.onNodeWithText("Choose").performClick()
        compose.onNodeWithText("Root first").assertIsDisplayed()
        compose.onNodeWithText("Stage 2").assertExists()
        click(R.string.wizard_next)
        compose.onNodeWithText("Stage 1").assertExists()
        click(R.string.wizard_back)
        compose.onNodeWithText("Stage 2").assertExists()
    }

    @Test fun invalidSourceBlocksAdvance() {
        var valid = false
        render { valid }
        click(R.string.build_target_custom_source)
        repeat(3) { click(R.string.wizard_next) }
        compose.onNodeWithText("2 / 5").assertExists()
        valid = true
        repeat(3) { click(R.string.wizard_next) }
        compose.onNodeWithText("5 / 5").assertExists()
        click(R.string.wizard_review)
        assertEquals(1, reviews)
    }

    @Test fun v4NavigationAndButtonUseTheSameForm() {
        val doc = java.io.File("../docs/build-overlay-v4.md").readText().substringAfter("```yaml").substringBefore("```")
        val definition = BuildOverlay.parse(doc).form!!.localized(java.util.Locale.CHINA)
        var config by mutableStateOf(KernelBuildConfig())
        var stack by mutableStateOf(emptyList<String>())
        compose.setContent {
            AbkTheme(themeMode = "light", dynamicColorEnabled = false) {
                val state = definition.evaluate(config, "repo", "dev", emptyMap())
                val page = stack.lastOrNull()?.let { state.routes.getValue(it) } ?: state.pages.single()
                val handle: (FormNode, String?) -> Unit = { node, value ->
                    val result = definition.handleEvent(config, "repo", "dev", state, node, value) { emptyMap() }
                    config = result.config
                    result.navigation?.let { stack = stack.navigateOverlay(it) }
                }
                CompositionLocalProvider(LocalOverlayEvent provides handle) {
                    Column {
                        OverlayControls(page.nodes, state, config, { id, value ->
                            config = config.updateOverlayField(state, definition.scope("repo"), id, value)
                        }) {}
                    }
                }
            }
        }
        compose.onNodeWithText("高级设置").assertDoesNotExist()
        compose.onNodeWithText("自定义配置").performClick()
        compose.onNodeWithText("高级设置").performClick()
        compose.onNodeWithText("完成").performClick()
        compose.onNodeWithText("调试模式").performClick()
        compose.onNodeWithText("debug").assertExists()
        compose.onNodeWithText("完成").performClick()
        compose.onNodeWithText("高级设置").assertExists()
    }

    @Test fun nestedGraphKeepsModulesMountedDuringBackAndCancel() {
        var stack by mutableStateOf(listOf("modules"))
        var mounts = 0
        compose.setContent {
            AbkTheme(themeMode = "light", dynamicColorEnabled = false) {
                val controller = rememberBuildChildBack(stack, true, {}) { stack = stack.navigateOverlay("") }
                Box {
                    BuildChildLayers(stack, true, controller) { page ->
                        if (page == "modules") DisposableEffect(Unit) {
                            mounts++
                            onDispose { }
                        }
                        Text(page)
                    }
                }
            }
        }
        compose.runOnIdle { stack = stack.navigateOverlay(":graph:modules") }
        compose.onNodeWithText("modules").assertExists()
        compose.onNodeWithText(":graph:modules").assertExists()
        val dispatcher = compose.activity.onBackPressedDispatcher
        compose.runOnIdle {
            dispatcher.dispatchOnBackStarted(androidx.activity.BackEventCompat(0f, 300f, 0f, 0))
            dispatcher.dispatchOnBackProgressed(androidx.activity.BackEventCompat(85f, 300f, .35f, 0))
        }
        compose.runOnIdle { dispatcher.dispatchOnBackCancelled() }
        compose.runOnIdle { assertEquals(2, stack.size) }
        compose.runOnIdle { dispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithText(":graph:modules").assertDoesNotExist()
        compose.onNodeWithText("modules").assertExists()
        compose.runOnIdle { assertEquals(1, mounts) }
    }

    @Test fun moduleBackRestoresBottomBar() = checkModuleBack(false)
    @Test fun predictiveModuleBackRestoresBottomBar() = checkModuleBack(true)

    private fun checkModuleBack(predictive: Boolean) {
        var stack by mutableStateOf(emptyList<String>())
        var hidden by mutableStateOf(false)
        var wizardBacks = 0
        compose.setContent {
            AbkTheme(themeMode = "light", dynamicColorEnabled = false) {
                val child = rememberBuildChildBack(stack, predictive, { hidden = it }) {
                    stack = stack.navigateOverlay("")
                }
                androidx.activity.compose.BackHandler(stack.isEmpty()) { wizardBacks++ }
                Column {
                    if (!hidden) Text("bottom bar")
                    if (stack.isNotEmpty()) {
                        androidx.compose.material3.Button(onClick = child::requestDismiss) { Text("return") }
                    }
                }
            }
        }
        fun systemBack() {
            compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
            compose.waitForIdle()
        }
        repeat(2) {
            compose.runOnIdle { stack = listOf("modules") }
            compose.onNodeWithText("bottom bar").assertDoesNotExist()
            compose.runOnIdle { stack = stack.navigateOverlay(":graph:modules") }
            compose.onNodeWithText("return").performClick()
            compose.waitForIdle()
            compose.runOnIdle { assertEquals(listOf("modules"), stack) }
            compose.onNodeWithText("bottom bar").assertDoesNotExist()
            if (it == 0) systemBack() else compose.onNodeWithText("return").performClick()
            compose.onNodeWithText("bottom bar").assertExists()
            compose.runOnIdle { assertEquals(emptyList<String>(), stack) }
        }
        systemBack()
        compose.runOnIdle { assertEquals(1, wizardBacks) }
    }

    @Test fun moduleGraphShowsSharedEdgesAndOpensDetails() {
        val definition = BuildOverlay.parse(java.io.File("../overlay-v4.yaml").readText()).form!!.localized(java.util.Locale.CHINA)
        val config = KernelBuildConfig(kernelsuVariant = "BakaSU", useZram = true, useNtsync = true)
        val form = definition.evaluate(config, "repo", "dev", config.toInputMap())
        val context = GraphContext(definition.modules, emptyList(), "example/repo")
        val graph = context.graph(config, form.inputs)
        assertEquals(0, graph.points.getValue("abk_kernel_gki").level)
        assertEquals(2, graph.points.getValue("abk_control").level)
        assertEquals(listOf("abk_root_bakasu"), graph.edges.filter { it.child == "abk_control" && it.dependency }.map { it.parent })
        val node = form.routes.getValue("modules").nodes.first { it.type == "module_graph" }
        compose.setContent {
            AbkTheme(themeMode = "light", dynamicColorEnabled = false) {
                var expanded by remember { mutableStateOf("") }
                val expand: (String) -> Unit = { expanded = it }
                CompositionLocalProvider(LocalGraphContext provides context, LocalExpandGraph provides expand) {
                    Column(Modifier.fillMaxSize().padding(12.dp)) {
                        if (expanded.isBlank()) OverlayControls(listOf(node), form, config, { _, _ -> }) {}
                        else {
                            Text(expanded)
                            ModuleGraphView(config, form, true, 0, fullscreen = true)
                        }
                    }
                }
            }
        }
        snapshot("module-graph")
        compose.onNodeWithContentDescription("放大依赖关系图").performClick()
        compose.onNodeWithContentDescription("放大依赖关系图").assertDoesNotExist()
        compose.onNodeWithText("依赖关系图").assertExists()
        snapshot("module-graph-expanded")
        compose.onNodeWithText("ABK Control").performClick()
        compose.onNodeWithText("由以下模块引入 · BakaSU").assertExists()
    }

    @Test fun moduleTreeShowsRootAndControlTogether() {
        val form = requireNotNull(BuildOverlay.parse(java.io.File("../overlay-v3.yaml").readText()).form)
        val config = KernelBuildConfig(kernelsuVariant = "BakaSU")
        val inputs = form.evaluate(config, "repo", "dev", config.toInputMap()).inputs
        val rows = form.modules.moduleTree(form.modules.selectedModules(config, inputs))
        compose.setContent {
            AbkTheme(themeMode = "light", dynamicColorEnabled = false) {
                Column { rows.forEach { ModuleTreeItem(it) } }
            }
        }
        compose.onNodeWithText("BakaSU").assertExists()
        compose.onNodeWithText("ABK Control").assertExists()
        compose.onNodeWithText("SukiSU").assertDoesNotExist()
    }

    @Test fun v3StyledControlsKeepBindingsAndPreviews() {
        val yaml = java.io.File("../overlay-v3.yaml").readText()
        val form = requireNotNull(BuildOverlay.parse(yaml).form).localized(java.util.Locale.CHINA)
        val page = mutableStateOf("target")
        val config = mutableStateOf(KernelSupport.normalize(KernelBuildConfig(useZram = true)))
        compose.setContent {
            AbkTheme(themeMode = "light", dynamicColorEnabled = false) {
                val current = config.value
                val state = form.evaluate(current, "repo", "dev", current.toInputMap())
                key(page.value) {
                    androidx.compose.material3.Surface(Modifier.fillMaxSize()) {
                        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            OverlayControls(state.pages.single { it.stage.id == page.value }.nodes, state, current,
                                { id, value -> config.value = KernelSupport.normalize(
                                    current.updateOverlayField(state, form.scope("repo"), id, value)) }) {}
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("适用于通用内核设备").assertExists()
        snapshot("overlay-target")
        compose.runOnIdle { page.value = "root" }
        compose.onNodeWithText("BakaSU").performClick()
        compose.onNodeWithText("BakaSU → ABK Control").assertDoesNotExist()
        compose.runOnIdle { assertEquals("BakaSU", config.value.kernelsuVariant) }
        snapshot("overlay-root")
        compose.runOnIdle { page.value = "features" }
        compose.onNodeWithText("lz4").performClick()
        compose.runOnIdle { assertEquals("lz4", config.value.zramExtraAlgos) }
        snapshot("overlay-features")
        compose.runOnIdle { page.value = "extras" }
        compose.onNodeWithText("版本与时间").performClick()
        compose.onAllNodesWithText("配置预览").assertCountEquals(2)
        snapshot("overlay-preview")
    }

    @Test fun overlayIconRegistryAndDisclosure() {
        overlayIconNames.forEach { overlayIcon(it) }
        val yaml = """
            version: 3
            workflow: demo.yml
            steps:
              - id: demo
                icon: terminal
                components:
                  - type: expandable
                    title: Options
                    icon: settings
                    expanded: true
                    children:
                      - {type: icon, icon: memory, title: CPU}
        """.trimIndent()
        val block = BuildOverlay.parse(yaml).form!!.pages.single().nodes.single()
        assertEquals(true, block.expanded)
        assertEquals("memory", block.children.single().icon)
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            BuildOverlay.parse(yaml.replace("memory", "missing_icon"))
        }
    }
}
