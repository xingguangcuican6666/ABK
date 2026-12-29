package com.abk.kernel.ui.screens

import android.app.Application
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import com.abk.kernel.ui.components.AppHeroCard
import com.abk.kernel.ui.components.AppIconButton
import com.abk.kernel.ui.components.AppTopBar
import com.abk.kernel.ui.components.ArtifactTopBar
import com.abk.kernel.ui.blur.BlurScreenScaffold
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.abk.kernel.AbkTab
import com.abk.kernel.AppNavigation
import com.abk.kernel.ui.components.HomeTopBar
import androidx.compose.ui.res.stringResource
import androidx.core.view.drawToBitmap
import com.abk.kernel.viewmodel.AuthOobeCoordinator
import com.abk.kernel.viewmodel.MainUiState
import com.abk.kernel.data.repository.GitHubRepository
import com.abk.kernel.data.repository.PreferencesRepository
import kotlinx.coroutines.test.runTest
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.abk.kernel.R
import com.abk.kernel.ui.theme.AbkTheme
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
class OnboardingUiTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private fun label(id: Int) = compose.onNodeWithText(RuntimeEnvironment.getApplication().getString(id))

    private fun snapshot(name: String): android.graphics.Bitmap {
        compose.waitForIdle()
        val bitmap = compose.runOnIdle { compose.activity.window.decorView.drawToBitmap() }
        val directory = java.io.File("build/reports/ui-preview").apply { mkdirs() }
        directory.resolve("$name.png").outputStream().use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        return bitmap
    }

    @Config(qualifiers = "en-rUS-w840dp-h600dp")
    @Test fun tabletRailRespectsHiddenChildPage() {
        val tabs = listOf(AbkTab.RuntimeHome, AbkTab.Modules, AbkTab.Settings)
        var selected = AbkTab.RuntimeHome
        compose.setContent {
            AbkTheme(themeMode = "light", dynamicColorEnabled = false) {
                AppNavigation(tabs, AbkTab.RuntimeHome, false, true, false, { selected = it },
                    Modifier.width(80.dp).fillMaxHeight())
            }
        }
        label(R.string.nav_home).assertIsSelected()
        label(R.string.nav_settings).assertIsNotEnabled().performClick()
        compose.runOnIdle { assertEquals(AbkTab.RuntimeHome, selected) }
    }

    @Test fun firstLaunchAndCompletedInstallRouteDifferently() = runTest {
        var state = MainUiState(termsAccepted = true, oobeCompleted = true)
        val coordinator = AuthOobeCoordinator(
            scope = this, github = GitHubRepository(),
            prefs = PreferencesRepository(RuntimeEnvironment.getApplication()),
            readState = { state }, updateState = { state = it(state) },
            fetchUser = { null }, onGitHubSessionRefreshed = {},
            text = { _, _ -> "" }
        )
        coordinator.maybeShowInitialOobe()
        assertEquals(false, state.showOobe)
        state = state.copy(oobeCompleted = false)
        coordinator.maybeShowInitialOobe()
        assertEquals(true, state.showOobe)
        coordinator.continueOobeToLogin()
        assertEquals(com.abk.kernel.viewmodel.AuthStep.LOGIN, state.authStep)
        state = state.copy(isLoggedIn = true, user = com.abk.kernel.data.model.GitHubUser("user", 1, "User", "", ""))
        coordinator.openBuildOobe()
        assertEquals(com.abk.kernel.viewmodel.AuthStep.WORKSPACE, state.authStep)
        assertEquals(true, state.showOobe)
        state = state.copy(showOobe = false)
        coordinator.maybeShowInitialOobe()
        assertEquals(false, state.showOobe)
    }

    @Test fun introOffersLoginAndSkip() {
        var result = ""
        compose.setContent {
            AbkTheme(themeMode = "dark", dynamicColorEnabled = false) {
                OobeIntroScreen(false, false, { result = "login" }, { result = "skip" })
            }
        }
        label(R.string.oobe_title).assertIsDisplayed()
        snapshot("intro")
        label(R.string.oobe_build_title).performClick()
        label(R.string.oobe_build_detail).assertIsDisplayed()
        label(R.string.login_github).performScrollTo().performClick()
        compose.runOnIdle { assertEquals("login", result) }
        label(R.string.oobe_skip_for_now).performScrollTo().performClick()
        compose.runOnIdle { assertEquals("skip", result) }
    }

    @Config(qualifiers = "en-rUS-w320dp-h580dp")
    @Test fun returningAccountCanContinueAndSkipIsGuarded() {
        compose.setContent {
            AbkTheme(themeMode = "light", dynamicColorEnabled = false) {
                OobeIntroScreen(true, true, {}, {})
            }
        }
        snapshot("return")
        label(R.string.oobe_continue_setup).performScrollTo().assertIsDisplayed().assertIsNotEnabled()
        label(R.string.oobe_skip_for_now).assertIsNotEnabled()
    }

    @Test fun loginRequiresExplicitConfirmation() {
        var calls = 0
        compose.setContent {
            AbkTheme(themeMode = "light", dynamicColorEnabled = false) {
                LoginScreen(isLoading = false, userCode = null, verificationUri = null,
                    isPolling = false, error = null, onLogin = { calls++ }, onSkip = {},
                    skipInFlight = false, onClearError = {})
            }
        }
        label(R.string.login_github).performScrollTo().performClick()
        label(R.string.cancel).performClick()
        snapshot("login")
        compose.runOnIdle { assertEquals(0, calls) }
        label(R.string.login_github).performScrollTo().performClick()
        label(R.string.confirm).performClick()
        compose.runOnIdle { assertEquals(1, calls) }
    }

    @Test fun firstProjectOnlyShowsFieldsAfterCustomSelection() {
        compose.setContent {
            AbkTheme(themeMode = "dark", dynamicColorEnabled = false) {
                WorkspaceSetupScreen(MainUiState(), false, {}, { _, _, _ -> }, { _, _ -> },
                    { com.abk.kernel.data.repository.Result.Success(emptyList()) }, {}, {})
            }
        }
        label(R.string.project_first).assertIsDisplayed()
        label(R.string.project_quick).assertIsDisplayed()
        label(R.string.repository_input).assertDoesNotExist()
        label(R.string.project_custom).performScrollTo().performClick()
        label(R.string.repository_input).performScrollTo().assertIsDisplayed()
        label(R.string.back).performScrollTo().performClick()
        label(R.string.repository_input).assertDoesNotExist()
    }

    @Test fun workspaceSetupOffersSavedWorkspaceAndOptionalFork() {
        var result = ""
        compose.setContent {
            AbkTheme(themeMode = "dark", dynamicColorEnabled = false) {
                WorkspaceSetupScreen(
                    state = MainUiState(workspaces = listOf(
                        com.abk.kernel.data.model.BuildWorkspace("Daily", "example/kernel", "dev")
                    )), skipping = false, onSkip = { result = "skip" },
                    onSave = { _, _, _ -> }, onSelect = { repo, branch -> result = "$repo@$branch" },
                    listBranches = { com.abk.kernel.data.repository.Result.Success(emptyList()) },
                    onFork = { result = "fork" }, onClearError = {}
                )
            }
        }
        snapshot("workspace")
        compose.onNode(hasText("Daily") and hasClickAction()).performScrollTo().performClick()
        compose.runOnIdle { assertEquals("example/kernel@dev", result) }
        label(R.string.project_quick).performScrollTo().performClick()
        compose.runOnIdle { assertEquals("fork", result) }
        label(R.string.oobe_skip_for_now).performScrollTo().performClick()
        compose.runOnIdle { assertEquals("skip", result) }
    }

    @OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
    @Test fun compactNavigationAndStatus() {
        val tabs = listOf(AbkTab.Status, AbkTab.Build, AbkTab.Modules, AbkTab.Flash, AbkTab.Settings)
        var selected = AbkTab.Status
        compose.setContent {
            AbkTheme(themeMode = "dark", dynamicColorEnabled = false) {
                val c = MaterialTheme.colorScheme
                Column(Modifier.fillMaxSize().background(c.surface)) {
                    HomeTopBar({}, stringResource(R.string.nav_home))
                    Column(Modifier.weight(1f).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        StatusOverview(MainUiState(), "N/A") {}
                    }
                    AppNavigation(tabs, AbkTab.Status, false, false, true, { selected = it },
                        Modifier.fillMaxWidth().padding(12.dp).background(c.surfaceContainer, MaterialTheme.shapes.large))
                }
            }
        }
        snapshot("overview")
        label(R.string.nav_status).assertIsSelected()
        label(R.string.nav_files).performClick()
        compose.runOnIdle { assertEquals(AbkTab.Flash, selected) }
    }

    @Config(qualifiers = "en-rUS-w320dp-h640dp")
    @OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
    @Test fun narrowHomeKeepsActionsWhenCollapsed() {
        var refreshes = 0
        var switches = 0
        val state = androidx.compose.material3.TopAppBarState(-14f, 0f, 0f)
        compose.setContent {
            AbkTheme(themeMode = "light", dynamicColorEnabled = false) {
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
                    HomeTopBar({ switches++ }, stringResource(R.string.nav_status),
                        androidx.compose.material3.TopAppBarDefaults.exitUntilCollapsedScrollBehavior(state),
                        onRefresh = { refreshes++ })
                    Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        StatusOverview(MainUiState(), "N/A") {}
                    }
                }
            }
        }
        snapshot("home-compact")
        compose.onNodeWithText("ABK").assertIsDisplayed()
        compose.runOnIdle { state.heightOffset = state.heightOffsetLimit }
        val app = RuntimeEnvironment.getApplication()
        compose.onNodeWithContentDescription(app.getString(R.string.runtime_refresh)).performClick()
        compose.onNodeWithContentDescription(app.getString(R.string.nav_status)).performClick()
        compose.runOnIdle { assertEquals(1, refreshes); assertEquals(1, switches) }
    }

    @OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
    @Test fun buildBarSharesPageBackground() {
        val state = androidx.compose.material3.TopAppBarState(-14f, 0f, 0f)
        compose.setContent {
            AbkTheme(themeMode = "light", dynamicColorEnabled = false) {
                val behavior = androidx.compose.material3.TopAppBarDefaults.exitUntilCollapsedScrollBehavior(state)
                BlurScreenScaffold(MainUiState(blurEnabled = false).blurConfig,
                    containerColor = MaterialTheme.colorScheme.surface, topBar = {
                        AppTopBar(stringResource(R.string.build_title), scrollBehavior = behavior)
                    }) { height ->
                    Column(Modifier.padding(horizontal = 20.dp).padding(top = height + 16.dp)) {
                        AppHeroCard(stringResource(R.string.build_login_required_title),
                            stringResource(R.string.build_login_required_desc), Icons.Default.Code)
                    }
                }
            }
        }
        label(R.string.build_title).assertIsDisplayed()
        val image = snapshot("build-header")
        val edge = image.width - 4
        assertEquals(image.getPixel(edge, image.height / 3), image.getPixel(edge, 35))
        val expanded = label(R.string.build_login_required_title).fetchSemanticsNode().boundsInRoot.top
        compose.runOnIdle { state.heightOffset = state.heightOffsetLimit }
        val collapsed = label(R.string.build_login_required_title).fetchSemanticsNode().boundsInRoot.top
        assertEquals(-state.heightOffsetLimit, expanded - collapsed, 1f)
    }

    @Config(qualifiers = "zh-rCN-w320dp-h600dp")
    @Test fun detailBarKeepsBackAndActions() {
        val clicks = mutableListOf<String>()
        compose.setContent {
            AbkTheme(themeMode = "dark", dynamicColorEnabled = false) {
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).padding(horizontal = 20.dp)) {
                    ArtifactTopBar("Android 16 · Linux 6.12", "arm64 · GKI", { clicks.add("back") }) {
                        AppIconButton({ clicks.add("filter") }) { Icon(Icons.Default.Tune, "filter") }
                        AppIconButton({ clicks.add("refresh") }) { Icon(Icons.Default.Refresh, "refresh") }
                    }
                }
            }
        }
        snapshot("detail-header")
        val back = RuntimeEnvironment.getApplication().getString(R.string.flash_back)
        for (label in listOf("filter", "refresh", back)) {
            compose.onNodeWithContentDescription(label).assertIsDisplayed().performClick()
        }
        compose.runOnIdle { assertEquals(listOf("filter", "refresh", "back"), clicks) }
    }
}
