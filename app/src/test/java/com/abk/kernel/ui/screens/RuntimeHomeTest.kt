package com.abk.kernel.ui.screens

import android.app.Application
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.*
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.view.drawToBitmap
import com.abk.kernel.R
import com.abk.kernel.data.model.AbkRuntimeBuildInfo
import com.abk.kernel.data.model.AbkRuntimeManagerInfo
import com.abk.kernel.data.model.AbkRuntimeModule
import com.abk.kernel.data.model.AbkRuntimeStatus
import com.abk.kernel.ui.blur.BlurScreenScaffold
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
class RuntimeHomeTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val status = AbkRuntimeStatus(
        schema = 6,
        abkVersion = "1.2.7",
        abkCommit = "a929c9f",
        workMode = "built-in",
        manager = AbkRuntimeManagerInfo(
            displayName = "ABK Control",
            variant = "ABK Control",
            backend = "kernel",
            version = "v4.2.0-rc1",
            active = true,
            capabilities = listOf("build", "module", "root auth", "logs", "Tracepoint Syscall Redirect")
        ),
        runtimeBackend = AbkRuntimeManagerInfo(
            displayName = "BakaSU",
            variant = "BakaSU",
            backend = "kernel",
            version = "v4.2.0-rc1",
            active = true,
            capabilities = listOf("module", "root auth")
        ),
        build = AbkRuntimeBuildInfo(
            androidVersion = "android14",
            kernelVersion = "6.1",
            subLevel = "118",
            osPatchLevel = "2026-03",
            revision = "a929c9f",
            kernelsuVariant = "SukiSU",
            kernelsuBranch = "stable",
            version = "test-build",
            buildTime = "2026-12-12 10:00:00 UTC",
            virtualizationSupport = "off",
            zramExtraAlgos = "lz4,zstd",
            features = mapOf("susfs" to true, "kpm" to true, "bbg" to true, "zram" to true)
        ),
        modules = List(27) { index -> AbkRuntimeModule(id = "module-$index", name = "Module $index") }
    )

    private fun home(state: MainUiState = sampleState(), onAction: (String) -> Unit = {}) {
        compose.setContent {
            AbkTheme(themeMode = "light", dynamicColorEnabled = false) {
                BlurScreenScaffold(
                    blurConfig = state.blurConfig,
                    containerColor = MaterialTheme.colorScheme.surface,
                    topBar = {}
                ) { topBarHeight ->
                    RuntimeHomeContent(
                        state = state,
                        modifier = Modifier.fillMaxSize(),
                        topBarHeight = topBarHeight,
                        refreshing = false,
                        systemKernelVersion = "6.1.118",
                        onRefresh = { onAction("refresh") },
                        onOpenManagerPatch = { onAction("manager") },
                        onOpenInstalledModules = { onAction("installed") },
                        onOpenModuleRepository = { onAction("repository") },
                        onOpenRootAuth = { onAction("root") },
                        onOpenSettings = { onAction("settings") }
                    )
                }
            }
        }
    }

    private fun sampleState() = MainUiState(
        blurEnabled = false,
        rootGranted = true,
        hasNativeManagerPermission = true,
        abkRuntimeStatus = status
    )

    private fun label(id: Int) = compose.onNodeWithText(RuntimeEnvironment.getApplication().getString(id))

    private fun snapshot(name: String) {
        compose.waitForIdle()
        val bitmap = compose.runOnIdle { compose.activity.window.decorView.drawToBitmap() }
        val directory = java.io.File("build/reports/ui-preview").apply { mkdirs() }
        directory.resolve("$name.png").outputStream().use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun dashboardKeepsActionsVisibleAndDefersTechnicalDetails() {
        home()
        snapshot("runtime-header")

        label(R.string.runtime_shortcuts_title).assertIsDisplayed()
        label(R.string.nav_installed_modules).assertIsDisplayed()
        label(R.string.nav_modules).assertIsDisplayed()
        label(R.string.runtime_manager_details_button).performScrollTo().assertIsDisplayed()
        label(R.string.runtime_build_details_button).performScrollTo().assertIsDisplayed()
        label(R.string.runtime_build_time).assertDoesNotExist()
        snapshot("runtime-home")

        label(R.string.runtime_manager_details_button).performScrollTo().performClick()
        label(R.string.runtime_source).performScrollTo().assertIsDisplayed()
        label(R.string.runtime_build_details_button).performScrollTo().performClick()
        label(R.string.runtime_build_time).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun shortcutsOpenTheCorrectDestinations() {
        val actions = mutableListOf<String>()
        home { actions.add(it) }
        label(R.string.nav_installed_modules).performClick()
        label(R.string.nav_modules).performClick()
        label(R.string.nav_root_auth).performClick()
        label(R.string.nav_settings).performClick()
        compose.runOnIdle {
            assertEquals(listOf("installed", "repository", "root", "settings"), actions)
        }
    }

    @Test
    fun shortcutsOnlyShowDestinationsAvailableInNavigation() {
        home(MainUiState(blurEnabled = false, abkRuntimeStatus = status))
        label(R.string.nav_installed_modules).assertDoesNotExist()
        label(R.string.nav_root_auth).assertDoesNotExist()
        label(R.string.nav_modules).assertIsDisplayed()
        label(R.string.nav_settings).assertIsDisplayed()
    }
}
