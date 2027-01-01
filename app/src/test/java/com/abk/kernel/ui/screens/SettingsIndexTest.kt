package com.abk.kernel.ui.screens

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import com.abk.kernel.data.model.devicePlugins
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
class SettingsIndexTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private fun label(id: Int) = compose.onNodeWithText(RuntimeEnvironment.getApplication().getString(id))

    private fun render(state: MainUiState, dark: Boolean, action: (String) -> Unit) {
        compose.setContent {
            AbkTheme(themeMode = if (dark) "dark" else "light", dynamicColorEnabled = false) {
                BlurScreenScaffold(state.blurConfig, containerColor = MaterialTheme.colorScheme.surface,
                    topBar = { AppTopBar(stringResource(R.string.settings_title)) }) { top ->
                    SettingsIndex(state, Modifier.fillMaxSize(), top, 0.dp, false,
                        onOpenPanel = { action(it.name) },
                        onLogin = { action("login") }, onLogout = { action("logout") },
                        onTheme = { action("theme") }, onLanguage = { action("language") },
                        onNotify = { action("notify:$it") },
                        onAbout = { action("about") }, onLicenses = { action("licenses") },
                        onExport = { action("export") }
                    ) { Text("manager content") }
                }
            }
        }
    }

    private fun snapshot(name: String) {
        compose.waitForIdle()
        val image = compose.runOnIdle { compose.activity.window.decorView.drawToBitmap() }
        val directory = java.io.File("build/reports/ui-preview").apply { mkdirs() }
        directory.resolve("$name.png").outputStream().use {
            image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun groupedEntriesRouteToDistinctDestinations() {
        val actions = mutableListOf<String>()
        render(MainUiState(blurEnabled = false, notifyBuild = true), false) { actions.add(it) }
        snapshot("settings")
        label(R.string.settings_download_threads).assertDoesNotExist()
        label(R.string.settings_not_logged_in).performClick()
        label(R.string.settings_color_appearance).performClick()
        label(R.string.settings_language).performClick()
        label(R.string.mcp_title).performScrollTo().assertHasClickAction()
        label(R.string.mcp_copy).assertDoesNotExist()
        label(R.string.settings_notify_build).performScrollTo().assertIsOn().performClick()
        for (panel in SettingsPanel.entries) label(panel.title).performScrollTo().performClick()
        label(R.string.settings_about).performScrollTo().performClick()
        label(R.string.settings_open_source_licenses).performScrollTo().performClick()
        label(R.string.settings_export_diagnostics).performScrollTo().performClick()
        snapshot("settings-support")
        compose.runOnIdle {
            assertEquals(listOf("login", "theme", "language", "notify:false", "Mcp", "Build", "Downloads",
                "Security", "Updates", "about", "licenses", "export"), actions)
        }
    }

    @Config(qualifiers = "en-rUS-w320dp-h640dp")
    @Test fun managerControlsExpandAndCollapse() {
        render(MainUiState(blurEnabled = false, managerSettingsTitle = "Manager",
            managerSettingsError = "Offline"), true) {}
        compose.onNodeWithText("manager content").assertDoesNotExist()
        compose.onNodeWithText("Manager").performScrollTo().performClick()
        compose.onNodeWithText("manager content").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Manager").performClick()
        compose.onNodeWithText("manager content").assertDoesNotExist()
    }

    private fun renderMcp(token: String?) {
        compose.setContent {
            AbkTheme(themeMode = "light", dynamicColorEnabled = false) {
                BlurScreenScaffold(MainUiState(blurEnabled = false).blurConfig,
                    containerColor = MaterialTheme.colorScheme.surface,
                    topBar = { AppTopBar(stringResource(R.string.mcp_title)) }) { height ->
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp).padding(top = height + 10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        McpPreferences(token)
                    }
                }
            }
        }
    }

    @Config(qualifiers = "zh-rCN-w320dp-h640dp")
    @Test fun mcpOffHidesConnectionActions() {
        renderMcp(null)
        label(R.string.mcp_enable).assertIsOff()
        label(R.string.mcp_address).assertDoesNotExist()
        label(R.string.mcp_copy).assertDoesNotExist()
        label(R.string.mcp_submit).performScrollTo().assertIsDisplayed()
        snapshot("settings-mcp-off")
    }

    @Test fun mcpConnectionShowsCopyFeedbackAndResets() {
        renderMcp("sample-token")
        label(R.string.mcp_enable).assertIsOn()
        label(R.string.mcp_address).assertIsDisplayed()
        label(R.string.mcp_copy).performClick()
        label(R.string.mcp_copied).assertIsDisplayed()
        snapshot("settings-mcp")
        compose.mainClock.advanceTimeBy(2500)
        label(R.string.mcp_copy).assertIsDisplayed()
    }

    @Test fun mcpAccessChangesAreSavedAndWorkspaceRevokesSubmission() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences("mcp_access", 0)
        val session = com.abk.kernel.agent.McpSession
        val original = session.settings(context)
        try {
            renderMcp(null)
            label(R.string.mcp_external).performClick()
            label(R.string.mcp_external).assertIsOn()
            label(R.string.mcp_https).assertIsOn().performClick()
            label(R.string.mcp_http_warning).assertIsDisplayed()
            snapshot("settings-mcp-http")
            compose.onNodeWithText(context.getString(R.string.mcp_seconds, 30)).performClick()
            label(R.string.mcp_read).performClick()
            label(R.string.mcp_workspace).performScrollTo().performClick()
            label(R.string.mcp_submit).performScrollTo().assertIsOff().assertIsNotEnabled()
            snapshot("settings-mcp-access")
            val saved = com.abk.kernel.agent.McpPolicy.load(prefs)
            assertEquals(true, saved.allInterfaces)
            assertEquals(false, saved.https)
            assertEquals(30, saved.timeoutSeconds)
            assertEquals(false, saved.allows(com.abk.kernel.agent.McpAccess.SUBMIT))
            label(R.string.mcp_workspace).performScrollTo().performClick()
            label(R.string.mcp_submit).performScrollTo().assertIsOff().assertIsEnabled()
            label(R.string.mcp_submit).performClick()
            label(R.string.mcp_submit).assertIsOn()
        } finally {
            compose.runOnIdle { session.update(context, original) }
        }
    }

    @Test fun pluginPageUsesCompiledIdAndKeepsDisabledSwitchVisible() {
        val plugins = devicePlugins("""[{"spec":{"id":"example","title":"Demo","version":"2","schema":1,
            "groups":[{"id":"log","title":"Messages","items":[
            {"id":"enabled","type":"switch","title":"Log changes","default":false}]}]},"values":[0]}]""")
        var action: Triple<String, String?, Int?>? = null
        compose.setContent {
            AbkTheme(themeMode = "light", dynamicColorEnabled = false) {
                val selected = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
                val plugin = plugins.singleOrNull { it.id == selected.value }
                if (plugin == null) DevicePluginList(plugins) { selected.value = it }
                else Column(Modifier.verticalScroll(rememberScrollState())) {
                    PluginPage(plugin, PluginPageState(plugins, false, {}) { item, field, value ->
                        action = Triple(item.id, field, value)
                    })
                }
            }
        }
        label(R.string.settings_plugins).assertIsDisplayed()
        compose.onNodeWithText("example · 2").performClick()
        compose.onNodeWithText("Log changes").assertIsOff().performClick()
        compose.runOnIdle { assertEquals(Triple("example", "enabled", 1), action) }
    }
}
