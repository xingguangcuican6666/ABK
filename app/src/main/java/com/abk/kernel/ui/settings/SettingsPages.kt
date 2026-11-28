package com.abk.kernel.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.abk.kernel.R
import com.abk.kernel.ui.common.AbkPage
import com.abk.kernel.ui.common.MutedText
import com.abk.kernel.ui.common.PageSection
import com.abk.kernel.viewmodel.MainUiState
import com.abk.kernel.viewmodel.MainViewModel
import io.github.xingguangcuican6666.abk.ui.components.AbkButton
import io.github.xingguangcuican6666.abk.ui.components.AbkButtonStyle
import io.github.xingguangcuican6666.abk.ui.components.AbkCard
import io.github.xingguangcuican6666.abk.ui.components.AbkDivider
import io.github.xingguangcuican6666.abk.ui.components.AbkHeading
import io.github.xingguangcuican6666.abk.ui.components.AbkOption
import io.github.xingguangcuican6666.abk.ui.components.AbkSegmented
import io.github.xingguangcuican6666.abk.ui.components.AbkSettingSwitch
import io.github.xingguangcuican6666.abk.ui.components.AbkSize
import io.github.xingguangcuican6666.abk.ui.components.AbkSlider
import io.github.xingguangcuican6666.abk.ui.components.AbkText
import io.github.xingguangcuican6666.abk.ui.theme.AbkSpacing

@Composable
internal fun SettingsAppearancePage(vm: MainViewModel, state: MainUiState, onBack: () -> Unit) {
    // Slider drags are noisy: show the live value and persist on release.
    var alphaDraft by remember(state.uiSurfaceAlpha) { mutableStateOf(state.uiSurfaceAlpha) }
    val pickBackground = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            vm.setBackgroundImageUri(uri.toString())
            vm.setBackgroundImageEnabled(true)
        }
    }

    AbkPage(
        title = stringResource(R.string.settings_category_appearance),
        description = stringResource(R.string.settings_category_appearance_desc),
        onBack = onBack,
    ) {
        PageSection(title = stringResource(R.string.settings_theme)) {
            AbkCard {
                AbkHeading(stringResource(R.string.settings_theme))
                AbkSegmented(
                    options = listOf(
                        AbkOption("system", stringResource(R.string.settings_theme_system)),
                        AbkOption("light", stringResource(R.string.settings_theme_light)),
                        AbkOption("dark", stringResource(R.string.settings_theme_dark)),
                    ),
                    selectedId = state.themeMode,
                    onSelect = vm::setThemeMode,
                )
                AbkDivider()
                AbkSettingSwitch(
                    title = stringResource(R.string.settings_monet),
                    description = stringResource(R.string.settings_monet_desc),
                    checked = state.dynamicColorEnabled,
                    onCheckedChange = { vm.setDynamicColorEnabled(it) },
                )
            }
        }

        PageSection(title = stringResource(R.string.settings_custom_background)) {
            AbkCard {
                AbkSettingSwitch(
                    title = stringResource(R.string.settings_custom_background),
                    description = stringResource(R.string.settings_custom_background_desc),
                    checked = state.backgroundImageEnabled && !state.customBackgroundUri.isNullOrBlank(),
                    onCheckedChange = { enabled ->
                        if (enabled && state.customBackgroundUri.isNullOrBlank()) {
                            pickBackground.launch("image/*")
                        } else {
                            vm.setBackgroundImageEnabled(enabled)
                        }
                    },
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AbkSpacing.Sm)) {
                    AbkButton(
                        onClick = { pickBackground.launch("image/*") },
                        style = AbkButtonStyle.Secondary,
                        size = AbkSize.Small,
                    ) {
                        AbkText(
                            stringResource(
                                if (state.customBackgroundUri.isNullOrBlank()) R.string.settings_choose_background
                                else R.string.settings_change_background
                            )
                        )
                    }
                    if (!state.customBackgroundUri.isNullOrBlank()) {
                        AbkButton(
                            onClick = {
                                vm.setBackgroundImageUri(null)
                                vm.setBackgroundImageEnabled(false)
                            },
                            style = AbkButtonStyle.Ghost,
                            size = AbkSize.Small,
                        ) { AbkText(stringResource(R.string.settings_remove_background)) }
                    }
                }
                AbkSlider(
                    value = alphaDraft,
                    onValueChange = { alphaDraft = it },
                    label = stringResource(R.string.settings_ui_opacity),
                    valueRange = 0.3f..1f,
                    valueLabel = "${(alphaDraft * 100).toInt()}%",
                    onValueChangeFinished = { vm.setUiSurfaceAlpha(alphaDraft) },
                )
                MutedText(stringResource(R.string.settings_ui_opacity_desc))
            }
        }
    }
}

@Composable
internal fun SettingsBuildPage(vm: MainViewModel, state: MainUiState, onBack: () -> Unit) {
    AbkPage(
        title = stringResource(R.string.settings_category_build),
        description = stringResource(R.string.settings_category_build_desc),
        onBack = onBack,
    ) {
        PageSection(title = stringResource(R.string.settings_build)) {
            AbkCard {
                AbkSettingSwitch(
                    title = stringResource(R.string.settings_auto_download),
                    description = stringResource(R.string.settings_auto_download_desc),
                    checked = state.autoDownload,
                    onCheckedChange = vm::setAutoDownload,
                )
                AbkDivider()
                AbkSettingSwitch(
                    title = stringResource(R.string.settings_prebuilt_gki),
                    description = stringResource(R.string.settings_prebuilt_gki_desc),
                    checked = state.prebuiltGkiEnabled,
                    onCheckedChange = vm::setPrebuiltGkiEnabled,
                )
                AbkDivider()
                AbkSettingSwitch(
                    title = stringResource(R.string.settings_predictive_back),
                    description = stringResource(R.string.settings_predictive_back_desc),
                    checked = state.predictiveBackEnabled,
                    onCheckedChange = vm::setPredictiveBackEnabled,
                )
            }
        }
    }
}

@Composable
internal fun SettingsNotificationsPage(vm: MainViewModel, state: MainUiState, onBack: () -> Unit) {
    AbkPage(
        title = stringResource(R.string.settings_category_notifications),
        description = stringResource(R.string.settings_category_notifications_desc),
        onBack = onBack,
    ) {
        PageSection(title = stringResource(R.string.settings_notification)) {
            AbkCard {
                AbkSettingSwitch(
                    title = stringResource(R.string.settings_notify_build),
                    description = stringResource(R.string.settings_notify_build_desc),
                    checked = state.notifyBuild,
                    onCheckedChange = vm::setNotifyBuild,
                )
            }
        }
    }
}
