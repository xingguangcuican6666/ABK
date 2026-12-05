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
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.abk.kernel.R
import com.abk.kernel.data.model.GitHubRepo
import com.abk.kernel.ui.common.AbkPage
import com.abk.kernel.ui.common.MutedText
import com.abk.kernel.ui.common.PageSection
import com.abk.kernel.utils.CustomFontStorage
import com.abk.kernel.viewmodel.MainUiState
import com.abk.kernel.viewmodel.MainViewModel
import io.github.xingguangcuican6666.abk.ui.components.AbkButton
import io.github.xingguangcuican6666.abk.ui.components.AbkButtonStyle
import io.github.xingguangcuican6666.abk.ui.components.AbkCard
import io.github.xingguangcuican6666.abk.ui.components.AbkDivider
import io.github.xingguangcuican6666.abk.ui.components.AbkHeading
import io.github.xingguangcuican6666.abk.ui.components.AbkOption
import io.github.xingguangcuican6666.abk.ui.components.AbkSegmented
import io.github.xingguangcuican6666.abk.ui.components.AbkSelect
import io.github.xingguangcuican6666.abk.ui.components.AbkSettingSwitch
import io.github.xingguangcuican6666.abk.ui.components.AbkSize
import io.github.xingguangcuican6666.abk.ui.components.AbkSlider
import io.github.xingguangcuican6666.abk.ui.components.AbkText
import io.github.xingguangcuican6666.abk.ui.theme.AbkSpacing
import io.github.xingguangcuican6666.abk.ui.theme.AbkTheme
import io.github.xingguangcuican6666.abk.ui.theme.AbkTone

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
    // A font pick is copied into app-private storage by the view model before it is used,
    // so a cold document provider after a reboot cannot leave the UI faceless.
    val pickFont = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let(vm::setCustomFont)
    }

    AbkPage(
        title = stringResource(R.string.settings_category_appearance),
        description = stringResource(R.string.settings_category_appearance_desc),
        onBack = onBack,
    ) {
        PageSection(title = stringResource(R.string.settings_font)) {
            AbkCard {
                // One face for the whole app, so the switch is a three-way choice rather
                // than a mix: built-in, the device's own, or a file the user picked.
                AbkSegmented(
                    options = listOf(
                        AbkOption("hand", stringResource(R.string.settings_font_builtin)),
                        AbkOption("system", stringResource(R.string.settings_font_system)),
                        AbkOption("custom", stringResource(R.string.settings_font_custom)),
                    ),
                    selectedId = state.uiFontMode,
                    // "custom" without any file yet is the picker, not a mode switch:
                    // selecting it either re-uses the last pick or opens the file browser.
                    onSelect = { mode ->
                        if (mode == "custom" && state.uiCustomFontName == null) {
                            pickFont.launch(CustomFontStorage.pickerMimeTypes)
                        } else {
                            vm.setUiFontMode(mode)
                        }
                    },
                )
                AbkText(
                    text = when {
                        state.uiCustomFontMissing -> stringResource(R.string.settings_font_custom_missing)
                        state.uiFontMode == "custom" && state.uiCustomFontName != null ->
                            stringResource(R.string.settings_font_custom_active, state.uiCustomFontName)
                        state.uiFontMode == "system" -> stringResource(R.string.settings_font_system_active)
                        else -> stringResource(R.string.settings_font_builtin_active)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (state.uiCustomFontMissing) {
                        AbkTheme.colors.status(AbkTone.Warning).color
                    } else {
                        AbkTheme.colors.inkMuted
                    },
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AbkSpacing.Sm)) {
                    AbkButton(
                        onClick = { pickFont.launch(CustomFontStorage.pickerMimeTypes) },
                        style = AbkButtonStyle.Secondary,
                        size = AbkSize.Small,
                    ) {
                        AbkText(
                            stringResource(
                                if (state.uiCustomFontName == null) R.string.settings_font_choose
                                else R.string.settings_font_change
                            )
                        )
                    }
                    if (state.uiFontMode == "custom") {
                        AbkButton(
                            onClick = { vm.setUiFontMode("hand") },
                            style = AbkButtonStyle.Ghost,
                            size = AbkSize.Small,
                        ) { AbkText(stringResource(R.string.settings_font_remove)) }
                    }
                }
            }
        }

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
    // The repository list costs an API page; fetch it once per visit to this page.
    LaunchedEffect(Unit) {
        if (state.buildRepoOptions.isEmpty()) vm.refreshBuildTargetOptions()
        if (state.buildBranchOptions.isEmpty()) vm.refreshBuildBranchOptions()
    }
    val repoOptions = buildRepoOptions(state)
    val branchOptions = buildBranchOptions(state)

    AbkPage(
        title = stringResource(R.string.settings_category_build),
        description = stringResource(R.string.settings_category_build_desc),
        onBack = onBack,
    ) {
        PageSection(title = stringResource(R.string.settings_build_target)) {
            AbkCard {
                val targetError = state.buildTargetError ?: state.buildBranchError
                AbkSelect(
                    options = repoOptions,
                    selectedId = state.buildRepo?.fullName,
                    onSelect = { fullName ->
                        val repo = state.selectableBuildRepos().firstOrNull { it.fullName == fullName }
                        // A repository switch starts from that repository's default branch;
                        // a branch that only exists in the old one would not dispatch.
                        vm.setBuildTarget(repo, repo?.defaultBranch.orEmpty())
                    },
                    label = stringResource(R.string.settings_build_repo),
                    placeholder = state.forkRepo?.name ?: stringResource(R.string.settings_build_repo_placeholder),
                    enabled = state.isLoggedIn && !state.buildTargetLoading,
                    hint = stringResource(R.string.settings_build_repo_hint),
                    error = targetError,
                )
                AbkDivider()
                AbkSelect(
                    options = branchOptions,
                    selectedId = state.buildBranch.ifBlank { state.buildRepo?.defaultBranch.orEmpty() },
                    onSelect = { branch -> vm.setBuildTarget(state.buildRepo, branch) },
                    label = stringResource(R.string.settings_build_branch),
                    placeholder = stringResource(R.string.settings_build_branch_placeholder),
                    enabled = state.isLoggedIn && !state.buildBranchLoading,
                    hint = stringResource(R.string.settings_build_branch_hint),
                )
                if (state.buildTargetLoading || state.buildBranchLoading) {
                    MutedText(stringResource(R.string.settings_build_target_loading))
                }
                AbkButton(
                    onClick = { vm.resetBuildTarget() },
                    style = AbkButtonStyle.Ghost,
                    size = AbkSize.Small,
                    enabled = state.buildRepo != null || state.buildBranch.isNotBlank(),
                ) { AbkText(stringResource(R.string.settings_build_target_reset)) }
            }
        }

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

/** Fork first (the default), then the account's repositories, then any saved target. */
private fun MainUiState.selectableBuildRepos(): List<GitHubRepo> = buildList {
    forkRepo?.let { add(it) }
    buildRepoOptions.forEach { repo -> if (none { it.fullName == repo.fullName }) add(repo) }
    buildRepo?.takeIf { picked -> none { it.fullName == picked.fullName } }?.let { add(it) }
}

/** The repository picker's options; the fork is tagged because its bare name is the default. */
@Composable
private fun buildRepoOptions(state: MainUiState): List<AbkOption> {
    val fork = state.forkRepo
    val repos = state.selectableBuildRepos()
    val forkTag = stringResource(R.string.settings_build_repo_fork_tag)
    return repos.map { repo ->
        AbkOption(
            id = repo.fullName,
            label = if (repo.fullName == fork?.fullName) "${repo.name} · $forkTag" else repo.fullName,
        )
    }
}

/** The branches of the target repository; the default branch is always offered first. */
@Composable
private fun buildBranchOptions(state: MainUiState): List<AbkOption> {
    val default = state.buildRepo?.defaultBranch ?: state.forkRepo?.defaultBranch.orEmpty()
    val names = buildList {
        if (default.isNotBlank()) add(default)
        state.buildBranchOptions.forEach { if (it !in this) add(it) }
    }
    return names.map { AbkOption(id = it, label = it) }
}
