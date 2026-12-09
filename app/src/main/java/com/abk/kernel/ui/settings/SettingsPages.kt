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
import androidx.lifecycle.viewModelScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.abk.kernel.R
import com.abk.kernel.data.model.GitHubRepo
import com.abk.kernel.ui.common.AbkPage
import com.abk.kernel.ui.common.MutedText
import com.abk.kernel.ui.common.PageSection
import com.abk.kernel.utils.CustomFontStorage
import kotlinx.coroutines.launch
import com.abk.kernel.viewmodel.MainUiState
import com.abk.kernel.viewmodel.MainViewModel
import io.github.xingguangcuican6666.abk.ui.components.AbkButton
import io.github.xingguangcuican6666.abk.ui.components.AbkButtonStyle
import io.github.xingguangcuican6666.abk.ui.components.AbkCard
import io.github.xingguangcuican6666.abk.ui.components.AbkDivider
import io.github.xingguangcuican6666.abk.ui.components.AbkOption
import io.github.xingguangcuican6666.abk.ui.components.AbkSegmented
import io.github.xingguangcuican6666.abk.ui.components.AbkSelect
import io.github.xingguangcuican6666.abk.ui.components.AbkSettingSwitch
import io.github.xingguangcuican6666.abk.ui.components.AbkSize
import io.github.xingguangcuican6666.abk.ui.components.AbkSlider
import io.github.xingguangcuican6666.abk.ui.components.AbkText
import io.github.xingguangcuican6666.abk.ui.components.AbkThemeGlyph
import io.github.xingguangcuican6666.abk.ui.components.AbkTextField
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

    // "Follow system" has no glyph of its own: it shows the theme it currently
    // resolves to, which is the one the app is drawn in.
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    val effectiveDark = when (state.themeMode) {
        "dark" -> true
        "light" -> false
        else -> systemDark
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
                // One full-width action, with the reset as a plain text button under it:
                // two outlined buttons of different lengths read as a ragged edge.
                AbkButton(
                    onClick = { pickFont.launch(CustomFontStorage.pickerMimeTypes) },
                    modifier = Modifier.fillMaxWidth(),
                    style = AbkButtonStyle.Outline,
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
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                        style = AbkButtonStyle.Ghost,
                        size = AbkSize.Small,
                    ) { AbkText(stringResource(R.string.settings_font_remove)) }
                }
            }
        }

        PageSection(title = stringResource(R.string.settings_theme)) {
            AbkCard {
                // The theme choice carries a glyph that turns when the effective theme
                // changes; "system" shows whichever theme it currently resolves to.
                Row(
                    horizontalArrangement = Arrangement.spacedBy(AbkSpacing.Xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AbkThemeGlyph(dark = effectiveDark, size = 18.dp)
                    AbkSegmented(
                        options = listOf(
                            AbkOption("system", stringResource(R.string.settings_theme_system)),
                            AbkOption("light", stringResource(R.string.settings_theme_light)),
                            AbkOption("dark", stringResource(R.string.settings_theme_dark)),
                        ),
                        selectedId = state.themeMode,
                        onSelect = vm::setThemeMode,
                        modifier = Modifier.weight(1f),
                    )
                }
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
                AbkButton(
                    onClick = { pickBackground.launch("image/*") },
                    modifier = Modifier.fillMaxWidth(),
                    style = AbkButtonStyle.Outline,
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
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                        style = AbkButtonStyle.Ghost,
                        size = AbkSize.Small,
                    ) { AbkText(stringResource(R.string.settings_remove_background)) }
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
    val knownRepos = state.selectableBuildRepos()
    var unlisted by remember { mutableStateOf<GitHubRepo?>(null) }
    val scope = vm.viewModelScope

    AbkPage(
        title = stringResource(R.string.settings_category_build),
        description = stringResource(R.string.settings_category_build_desc),
        onBack = onBack,
    ) {
        // Manual first, list second: either one writes the same target, and a person who
        // knows the repository name should not have to wait for the list to load.
        PageSection(title = stringResource(R.string.settings_build_target)) {
            AbkCard {
                var repoDraft by remember(state.buildRepo?.fullName) {
                    mutableStateOf(state.buildRepo?.fullName.orEmpty())
                }
                var branchDraft by remember(state.buildBranch) { mutableStateOf(state.buildBranch) }
                // Manual first, with the pickers underneath: typing and picking write the
                // same pair, and each group is a field plus its optional shortcut list.
                AbkTextField(
                    value = repoDraft,
                    onValueChange = { repoDraft = it },
                    label = stringResource(R.string.settings_build_repo_manual),
                    placeholder = "${state.user?.login ?: "owner"}/repository",
                    hint = stringResource(R.string.settings_build_repo_manual_hint),
                    error = unlisted?.takeIf { it.fullName != state.buildRepo?.fullName }?.let {
                        stringResource(R.string.settings_build_repo_unlisted)
                    },
                    enabled = state.isLoggedIn,
                )
                AbkSelect(
                    options = repoOptions,
                    selectedId = state.buildRepo?.fullName,
                    onSelect = { fullName ->
                        val repo = knownRepos.firstOrNull { it.fullName == fullName }
                        // A repository switch starts from that repository's default branch;
                        // a branch that only exists in the old one would not dispatch.
                        repoDraft = repo?.fullName.orEmpty()
                        branchDraft = repo?.defaultBranch.orEmpty()
                        unlisted = null
                        vm.setBuildTarget(repo, repo?.defaultBranch.orEmpty())
                    },
                    label = stringResource(R.string.settings_build_repo),
                    placeholder = state.forkRepo?.name ?: stringResource(R.string.settings_build_repo_placeholder),
                    enabled = state.isLoggedIn && !state.buildTargetLoading,
                    error = state.buildTargetError ?: state.buildBranchError,
                )
                AbkDivider()
                AbkTextField(
                    value = branchDraft,
                    onValueChange = { branchDraft = it },
                    label = stringResource(R.string.settings_build_branch_manual),
                    placeholder = state.buildRepo?.defaultBranch
                        ?: state.forkRepo?.defaultBranch
                        ?: "main",
                    hint = stringResource(R.string.settings_build_branch_manual_hint),
                    enabled = state.isLoggedIn,
                )
                AbkSelect(
                    options = branchOptions,
                    selectedId = state.buildBranch.ifBlank { state.buildRepo?.defaultBranch.orEmpty() },
                    onSelect = { branch ->
                        branchDraft = branch
                        vm.setBuildTarget(state.buildRepo, branch)
                    },
                    label = stringResource(R.string.settings_build_branch),
                    placeholder = stringResource(R.string.settings_build_branch_placeholder),
                    enabled = state.isLoggedIn && !state.buildBranchLoading,
                )
                AbkDivider()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AbkButton(
                        onClick = {
                            val typed = normalizeRepoInput(repoDraft, state.user?.login).orEmpty()
                            val known = knownRepos.firstOrNull { it.fullName.equals(typed, ignoreCase = true) }
                            // A repository outside every list the account returned may be private or
                            // belong to someone else; ask before persisting a target that reads raw.
                            unlisted = if (typed.isNotBlank() && known == null) {
                                draftRepo(typed, state.user?.login)
                            } else {
                                null
                            }
                            vm.setBuildTarget(known ?: draftRepo(typed, state.user?.login), branchDraft)
                        },
                        modifier = Modifier.weight(1f),
                        style = AbkButtonStyle.Primary,
                        enabled = state.isLoggedIn && (repoDraft.isNotBlank() || branchDraft.isNotBlank()),
                    ) { AbkText(stringResource(R.string.settings_build_target_apply)) }
                    AbkButton(
                        onClick = {
                            repoDraft = ""
                            branchDraft = ""
                            unlisted = null
                            vm.resetBuildTarget()
                        },
                        modifier = Modifier.weight(1f),
                        style = AbkButtonStyle.Ghost,
                        enabled = state.buildRepo != null || state.buildBranch.isNotBlank() ||
                            repoDraft.isNotBlank() || branchDraft.isNotBlank(),
                    ) { AbkText(stringResource(R.string.settings_build_target_reset)) }
                }
                if (state.buildTargetLoading || state.buildBranchLoading) {
                    MutedText(stringResource(R.string.settings_build_target_loading))
                }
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

/**
 * `owner/repo` from what was typed: a paste from any host, `owner/repo`, or a bare name that
 * means one of the account's own repositories. Kept in step with the view model's normalizer.
 */
private fun normalizeRepoInput(raw: String, login: String?): String? {
    val trimmed = raw.trim()
    val byHost = Regex("""^[a-zA-Z][a-zA-Z0-9+.-]*://(?:[^/\s]+)/(.+)$""")
        .matchEntire(trimmed)?.groupValues?.get(1) ?: trimmed
    val segments = byHost.trim('/').removeSuffix(".git").split('/').filter { it.isNotBlank() }
    return when {
        segments.size >= 2 -> segments.take(2).joinToString("/")
        segments.size == 1 && !login.isNullOrBlank() -> "$login/${segments[0]}"
        else -> null
    }
}

/**
 * Turns what was typed into the `GitHubRepo` the view model persists. A name that is not in
 * the fetched list is still passed through: the view model reports it if it cannot be loaded.
 */
private fun draftRepo(raw: String, login: String?): GitHubRepo? {
    val resolved = normalizeRepoInput(raw, login) ?: return null
    return GitHubRepo(
        id = 0L,
        name = resolved.substringAfterLast('/'),
        fullName = resolved,
        fork = false,
        private = false,
        htmlUrl = "https://github.com/$resolved",
    )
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
