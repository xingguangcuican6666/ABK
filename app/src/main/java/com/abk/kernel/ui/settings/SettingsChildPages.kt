package com.abk.kernel.ui.settings

import android.content.Intent
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.abk.kernel.BuildConfig
import com.abk.kernel.R
import com.abk.kernel.extensions.AbkExtensionManagerActivity
import com.abk.kernel.ui.common.AbkPage
import com.abk.kernel.ui.common.MutedText
import com.abk.kernel.ui.common.PageSection
import com.abk.kernel.utils.DownloadDirectoryUtils
import com.abk.kernel.viewmodel.MainUiState
import com.abk.kernel.viewmodel.MainViewModel
import io.github.xingguangcuican6666.abk.ui.components.AbkAlert
import io.github.xingguangcuican6666.abk.ui.components.AbkButton
import io.github.xingguangcuican6666.abk.ui.components.AbkButtonStyle
import io.github.xingguangcuican6666.abk.ui.components.AbkCard
import io.github.xingguangcuican6666.abk.ui.components.AbkDialog
import io.github.xingguangcuican6666.abk.ui.components.AbkDivider
import io.github.xingguangcuican6666.abk.ui.components.AbkHeading
import io.github.xingguangcuican6666.abk.ui.components.AbkLinearProgress
import io.github.xingguangcuican6666.abk.ui.components.AbkList
import io.github.xingguangcuican6666.abk.ui.components.AbkListItem
import io.github.xingguangcuican6666.abk.ui.components.AbkText
import io.github.xingguangcuican6666.abk.ui.theme.AbkTone

@Composable
internal fun SettingsStoragePage(vm: MainViewModel, state: MainUiState, onBack: () -> Unit) {
    var showClearFilesDialog by rememberSaveable { mutableStateOf(false) }

    AbkPage(
        title = stringResource(R.string.settings_category_storage),
        description = stringResource(R.string.settings_category_storage_desc),
        onBack = onBack,
    ) {
        PageSection(title = stringResource(R.string.settings_category_storage)) {
            AbkList {
                AbkListItem(
                    title = stringResource(R.string.settings_download_directory),
                    description = state.downloadDirectory.ifBlank { DownloadDirectoryUtils.defaultDirectoryPath() },
                    onClick = { vm.setDownloadDirectory(DownloadDirectoryUtils.defaultDirectoryPath()) },
                )
                AbkDivider()
                AbkListItem(
                    title = stringResource(R.string.settings_clear_artifacts),
                    description = stringResource(R.string.settings_clear_artifacts_files, state.downloadedArtifacts.size),
                    onClick = { if (state.downloadedArtifacts.isNotEmpty()) showClearFilesDialog = true },
                    enabled = state.downloadedArtifacts.isNotEmpty(),
                )
                AbkDivider()
                // Thread count is numeric, not on/off; the item steps between single and multi connection.
                AbkListItem(
                    title = stringResource(R.string.settings_download_threads),
                    description = stringResource(R.string.settings_download_threads_desc, state.downloadThreadCount),
                    onClick = {
                        val next = if (state.downloadThreadCount <= 1) 8 else 1
                        vm.setDownloadThreadCount(next)
                    },
                )
            }
        }
    }

    if (showClearFilesDialog) {
        AbkDialog(
            title = stringResource(R.string.settings_clear_artifacts_title),
            onDismissRequest = { showClearFilesDialog = false },
            actions = {
                AbkButton(onClick = { showClearFilesDialog = false }, style = AbkButtonStyle.Ghost) {
                    AbkText(stringResource(R.string.cancel))
                }
                AbkButton(
                    onClick = {
                        showClearFilesDialog = false
                        vm.clearAllDownloadedArtifacts()
                    },
                    style = AbkButtonStyle.Danger,
                ) { AbkText(stringResource(R.string.settings_clear_artifacts_confirm)) }
            },
        ) {
            AbkText(stringResource(R.string.settings_clear_artifacts_message))
        }
    }
}

@Composable
internal fun SettingsAccountPage(vm: MainViewModel, state: MainUiState, onBack: () -> Unit) {
    var showLogoutDialog by rememberSaveable { mutableStateOf(false) }

    AbkPage(
        title = stringResource(R.string.settings_category_account),
        description = stringResource(R.string.settings_category_account_desc),
        onBack = onBack,
    ) {
        // Full width, whatever the content: the card is the page's only subject here.
        AbkCard(Modifier.fillMaxWidth()) {
            AbkHeading(stringResource(R.string.settings_account))
            val user = state.user
            when {
                state.isLoggedIn && user != null -> {
                    MutedText(stringResource(R.string.settings_connected_github, user.login))
                    state.forkRepo?.let { repo ->
                        MutedText(stringResource(R.string.settings_fork_repo) + " · " + repo.name)
                    }
                    AbkButton(
                        onClick = { showLogoutDialog = true },
                        style = AbkButtonStyle.Outline,
                    ) { AbkText(stringResource(R.string.logout)) }
                }
                else -> {
                    MutedText(stringResource(R.string.settings_not_logged_in))
                    MutedText(stringResource(R.string.settings_login_hint))
                    AbkButton(
                        onClick = { vm.openLoginOobe() },
                        style = AbkButtonStyle.Primary,
                    ) { AbkText(stringResource(R.string.login_github)) }
                }
            }
        }
    }

    if (showLogoutDialog) {
        AbkDialog(
            title = stringResource(R.string.settings_logout_title),
            onDismissRequest = { showLogoutDialog = false },
            actions = {
                AbkButton(onClick = { showLogoutDialog = false }, style = AbkButtonStyle.Ghost) {
                    AbkText(stringResource(R.string.cancel))
                }
                AbkButton(
                    onClick = {
                        showLogoutDialog = false
                        vm.logout()
                    },
                    style = AbkButtonStyle.Danger,
                ) { AbkText(stringResource(R.string.logout)) }
            },
        ) {
            AbkText(stringResource(R.string.settings_logout_message))
        }
    }
}

@Composable
internal fun SettingsAboutPage(vm: MainViewModel, state: MainUiState, onBack: () -> Unit) {
    val context = LocalContext.current

    AbkPage(
        title = stringResource(R.string.settings_category_about),
        description = stringResource(R.string.settings_category_about_desc),
        onBack = onBack,
    ) {
        PageSection(title = stringResource(R.string.settings_about)) {
            AbkList {
                AbkListItem(
                    title = stringResource(R.string.settings_extensions_manage),
                    description = stringResource(R.string.settings_extensions_manage_desc),
                    onClick = { context.startActivity(Intent(context, AbkExtensionManagerActivity::class.java)) },
                )
                AbkDivider()
                AbkListItem(
                    title = stringResource(R.string.settings_app_update),
                    description = state.appUpdateInfo?.remote?.versionName?.takeIf { it.isNotBlank() }
                        ?.let { stringResource(R.string.settings_app_update_result_short, it) }
                        ?: stringResource(R.string.settings_group_app_update_desc),
                    onClick = { vm.checkAppUpdate() },
                    enabled = !state.appUpdateChecking,
                )
                AbkDivider()
                AbkListItem(
                    title = stringResource(R.string.settings_source_repo),
                    description = BuildConfig.VERSION_NAME,
                )
            }
        }

        if (state.appUpdateChecking) {
            AbkLinearProgress(progress = null, label = stringResource(R.string.settings_app_update_checking))
        }
        state.appUpdateDownloadProgress.takeIf { state.appUpdateDownloading }?.let { progress ->
            AbkCard {
                MutedText(stringResource(R.string.settings_app_update_downloading_progress, progress))
                AbkLinearProgress(progress = progress / 100f, label = stringResource(R.string.settings_app_update))
                AbkButton(onClick = { vm.downloadAndInstallAppUpdate() }, style = AbkButtonStyle.Primary) {
                    AbkText(stringResource(R.string.settings_download_install_update))
                }
            }
        }
        state.appUpdateInfo?.let { info ->
            AbkAlert(
                title = stringResource(R.string.settings_app_update_available),
                message = stringResource(R.string.settings_app_update_result_short, info.remote.versionName),
                tone = AbkTone.Info,
            )
        }
        state.appUpdateError?.let { error ->
            AbkAlert(
                title = stringResource(R.string.settings_app_update_error),
                message = error,
                tone = AbkTone.Danger,
            )
        }

        MutedText("${stringResource(R.string.settings_about_title)} · ${BuildConfig.VERSION_NAME}")
    }
}
