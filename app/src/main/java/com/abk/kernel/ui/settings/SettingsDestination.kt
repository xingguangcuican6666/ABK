package com.abk.kernel.ui.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.abk.kernel.R
import com.abk.kernel.ui.common.AbkPage
import com.abk.kernel.ui.common.MutedText
import com.abk.kernel.ui.common.PageSection
import com.abk.kernel.ui.common.StatusBadge
import com.abk.kernel.viewmodel.MainUiState
import com.abk.kernel.viewmodel.MainViewModel
import io.github.xingguangcuican6666.abk.ui.components.AbkCard
import io.github.xingguangcuican6666.abk.ui.components.AbkDivider
import io.github.xingguangcuican6666.abk.ui.components.AbkHeading
import io.github.xingguangcuican6666.abk.ui.components.AbkList
import io.github.xingguangcuican6666.abk.ui.components.AbkListItem
import io.github.xingguangcuican6666.abk.ui.icons.AbkIcon
import io.github.xingguangcuican6666.abk.ui.icons.AbkIcons
import io.github.xingguangcuican6666.abk.ui.theme.AbkTheme
import io.github.xingguangcuican6666.abk.ui.theme.AbkTone

/** The settings categories; each one is a child page that owns its own dialogs and pickers. */
internal enum class SettingsCategory(
    val titleRes: Int,
    val descriptionRes: Int,
    val icon: ImageVector,
) {
    Appearance(R.string.settings_category_appearance, R.string.settings_category_appearance_desc, AbkIcons.Sun),
    Build(R.string.settings_category_build, R.string.settings_category_build_desc, AbkIcons.Controls),
    Notifications(R.string.settings_category_notifications, R.string.settings_category_notifications_desc, AbkIcons.Info),
    Storage(R.string.settings_category_storage, R.string.settings_category_storage_desc, AbkIcons.Download),
    Account(R.string.settings_category_account, R.string.settings_category_account_desc, AbkIcons.Home),
    About(R.string.settings_category_about, R.string.settings_category_about_desc, AbkIcons.InfoMark),
}

/**
 * 设置：只放账户摘要与分类入口，每类设置进入各自的子页。
 *
 * The landing page answers "who is signed in" and "where do I change this"; it hosts no
 * control itself, so it stays short however many settings the app grows.
 */
@Composable
fun SettingsDestination(
    vm: MainViewModel,
    state: MainUiState,
    onChildPageVisibleChange: (Boolean) -> Unit,
    openCategoryRequest: String? = null,
    onOpenCategoryRequestConsumed: () -> Unit = {},
) {
    var category by remember { mutableStateOf<SettingsCategory?>(null) }
    LaunchedEffect(category) { onChildPageVisibleChange(category != null) }
    // Another page asked for one category by name; open it and hand the request back so a
    // later visit lands on the category list.
    LaunchedEffect(openCategoryRequest) {
        val requested = openCategoryRequest ?: return@LaunchedEffect
        SettingsCategory.entries.firstOrNull { it.name == requested }?.let { category = it }
        onOpenCategoryRequestConsumed()
    }

    when (category) {
        SettingsCategory.Appearance -> SettingsAppearancePage(vm = vm, state = state, onBack = { category = null })
        SettingsCategory.Build -> SettingsBuildPage(vm = vm, state = state, onBack = { category = null })
        SettingsCategory.Notifications -> SettingsNotificationsPage(vm = vm, state = state, onBack = { category = null })
        SettingsCategory.Storage -> SettingsStoragePage(vm = vm, state = state, onBack = { category = null })
        SettingsCategory.Account -> SettingsAccountPage(vm = vm, state = state, onBack = { category = null })
        SettingsCategory.About -> SettingsAboutPage(vm = vm, state = state, onBack = { category = null })
        null -> Unit
    }
    if (category != null) return

    AbkPage(
        title = stringResource(R.string.settings_title),
        description = stringResource(R.string.settings_center_subtitle),
    ) {
        // A summary line, not a wide card: the account itself lives in its own subpage.
        AbkCard(Modifier.fillMaxWidth()) {
            AbkHeading(stringResource(R.string.settings_account))
            if (state.isLoggedIn && state.user != null) {
                MutedText(stringResource(R.string.settings_connected_github, state.user.login))
                StatusBadge(AbkTone.Success, state.user.login)
            } else {
                MutedText(stringResource(R.string.settings_not_logged_in))
            }
            state.forkRepo?.let { repo ->
                MutedText(stringResource(R.string.settings_fork_repo) + " · " + repo.name)
            }
        }

        PageSection(title = stringResource(R.string.settings_preferences_title)) {
            MutedText(stringResource(R.string.settings_categories_desc))
            AbkList {
                SettingsCategory.entries.forEachIndexed { index, item ->
                    if (index > 0) AbkDivider()
                    AbkListItem(
                        title = stringResource(item.titleRes),
                        description = stringResource(item.descriptionRes),
                        leading = { CategoryIcon(item.icon) },
                        onClick = { category = item },
                    )
                }
            }
        }
    }
}

@Composable
internal fun CategoryIcon(icon: ImageVector) {
    AbkIcon(imageVector = icon, contentDescription = null, tint = AbkTheme.colors.inkMuted)
}
