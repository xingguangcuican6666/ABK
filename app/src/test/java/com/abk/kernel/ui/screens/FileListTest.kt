package com.abk.kernel.ui.screens

import android.app.Application
import androidx.compose.foundation.layout.*
import com.abk.kernel.ui.screens.flash.*
import com.abk.kernel.data.model.PrebuiltGkiRelease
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
class FileListTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private fun snapshot(name: String) {
        compose.waitForIdle()
        val image = compose.runOnIdle { compose.activity.window.decorView.drawToBitmap() }
        val directory = java.io.File("build/reports/ui-preview").apply { mkdirs() }
        directory.resolve("$name.png").outputStream().use {
            image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun releasesOpenAndRefresh() {
        var selected = -1L
        val names = listOf("AnyBase Kernel 全属性矩阵 ReSukiSU #83.1",
            "AnyBase Kernel 全属性矩阵 SukiSU #80.1", "AnyBase Kernel 全属性矩阵 ReSukiSU #75.3")
        val tags = listOf("full-feature-27064565676-a1", "full-feature-26865118034-a1", "full-feature-26822860389-a3")
        compose.setContent {
            AbkTheme(themeMode = "light", dynamicColorEnabled = false) {
                BlurScreenScaffold(MainUiState(blurEnabled = false).blurConfig,
                    containerColor = MaterialTheme.colorScheme.surface,
                    topBar = { AppTopBar(stringResource(R.string.flash_files_title)) }) { top ->
                    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp).padding(top = top + 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        PrebuiltReleaseListHeader(names.size, false) { selected = 0 }
                        names.forEachIndexed { i, name ->
                            val release = PrebuiltGkiRelease(id = i + 1L, name = name, htmlUrl = "",
                                tagName = tags[i],
                                publishedAt = "2026-11-0${4-i}T00:00:00Z")
                            PrebuiltReleaseCard(release) { selected = release.id }
                        }
                    }
                }
            }
        }
        snapshot("files")
        compose.onAllNodesWithText(names.first(), substring = true).assertCountEquals(1)
        compose.onNodeWithText(names.first()).performClick()
        compose.runOnIdle { assertEquals(1L, selected) }
        compose.onNodeWithContentDescription(RuntimeEnvironment.getApplication().getString(R.string.refresh)).performClick()
        compose.runOnIdle { assertEquals(0L, selected) }
    }
}
