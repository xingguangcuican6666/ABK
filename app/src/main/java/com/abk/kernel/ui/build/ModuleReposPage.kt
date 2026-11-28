package com.abk.kernel.ui.build

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.abk.kernel.R
import com.abk.kernel.data.model.ModuleCatalogItem
import com.abk.kernel.data.model.ModuleCatalogRepository
import com.abk.kernel.ui.common.AbkPage
import com.abk.kernel.ui.common.MutedText
import com.abk.kernel.ui.common.PageSection
import com.abk.kernel.ui.common.formatEpochTimestamp
import com.abk.kernel.viewmodel.MainUiState
import com.abk.kernel.viewmodel.MainViewModel
import io.github.xingguangcuican6666.abk.ui.components.AbkButton
import io.github.xingguangcuican6666.abk.ui.components.AbkButtonStyle
import io.github.xingguangcuican6666.abk.ui.components.AbkCard
import io.github.xingguangcuican6666.abk.ui.components.AbkEmptyState
import io.github.xingguangcuican6666.abk.ui.components.AbkHeading
import io.github.xingguangcuican6666.abk.ui.components.AbkIconButton
import io.github.xingguangcuican6666.abk.ui.components.AbkList
import io.github.xingguangcuican6666.abk.ui.components.AbkListItem
import io.github.xingguangcuican6666.abk.ui.components.AbkSize
import io.github.xingguangcuican6666.abk.ui.components.AbkText
import io.github.xingguangcuican6666.abk.ui.components.AbkTextField
import io.github.xingguangcuican6666.abk.ui.icons.AbkIcons
import io.github.xingguangcuican6666.abk.ui.theme.AbkSpacing
import io.github.xingguangcuican6666.abk.ui.theme.AbkTheme
import io.github.xingguangcuican6666.abk.ui.theme.AbkTone

/**
 * 模块仓库：补丁模块的来源仓库，选用某一项后把它的地址写回 `patch_modules`。
 *
 * The page is a child of the wizard's Root step; it replaces the former standalone Modules
 * destination, which only ever displayed the same repository list.
 */
@Composable
fun ModuleReposPage(
    vm: MainViewModel,
    state: MainUiState,
    currentPatchModules: String,
    onBack: () -> Unit,
    onPick: (String) -> Unit,
) {
    var url by rememberSaveable { mutableStateOf("") }

    val addSection = @Composable {
        PageSection(title = stringResource(R.string.build_module_repos_add)) {
            AbkCard {
                AbkTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = stringResource(R.string.build_module_repos_url),
                    placeholder = stringResource(R.string.build_module_repos_url_placeholder),
                )
                AbkButton(
                    onClick = {
                        vm.addBuildModuleRepository(url)
                        url = ""
                    },
                    style = AbkButtonStyle.Primary,
                    enabled = url.isNotBlank(),
                ) { AbkText(stringResource(R.string.build_module_repos_add)) }
            }
        }
    }

    AbkPage(
        title = stringResource(R.string.build_module_repos_title),
        description = stringResource(R.string.build_module_repos_desc),
        onBack = onBack,
    ) {
        addSection()
        if (state.buildModuleRepositories.isEmpty()) {
            AbkEmptyState(
                title = stringResource(R.string.build_module_repos_empty),
                description = stringResource(R.string.build_module_repos_desc),
                icon = AbkIcons.Modules,
            )
        } else {
            state.buildModuleRepositories.forEach { repository ->
                RepositorySection(
                    repository = repository,
                    refreshing = repository.id in state.refreshingBuildModuleRepositoryIds,
                    currentPatchModules = currentPatchModules,
                    onRefresh = { vm.refreshBuildModuleRepository(repository.id) },
                    onDelete = { vm.deleteBuildModuleRepository(repository.id) },
                    onPick = onPick,
                )
            }
        }
    }
}

@Composable
private fun RepositorySection(
    repository: ModuleCatalogRepository,
    refreshing: Boolean,
    currentPatchModules: String,
    onRefresh: () -> Unit,
    onDelete: () -> Unit,
    onPick: (String) -> Unit,
) {
    PageSection(title = repository.name.ifBlank { repository.url }) {
        AbkCard {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    AbkText(repository.url, style = MaterialTheme.typography.bodySmall)
                    MutedText(formatEpochTimestamp(repository.lastUpdated))
                }
                AbkIconButton(
                    icon = AbkIcons.Refresh,
                    contentDescription = stringResource(R.string.build_module_repos_refresh),
                    onClick = onRefresh,
                    enabled = !refreshing,
                    size = AbkSize.Small,
                )
                AbkIconButton(
                    icon = AbkIcons.Trash,
                    contentDescription = stringResource(R.string.build_module_repos_delete),
                    onClick = onDelete,
                    size = AbkSize.Small,
                )
            }
            repository.error?.let { error ->
                AbkText(error, style = MaterialTheme.typography.bodySmall, color = AbkTheme.colors.status(AbkTone.Danger).color)
            }
            if (repository.modules.isNotEmpty()) {
                AbkList(plain = true) {
                    repository.modules.forEach { module ->
                        ModuleRow(
                            module = module,
                            currentPatchModules = currentPatchModules,
                            onPick = onPick,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModuleRow(
    module: ModuleCatalogItem,
    currentPatchModules: String,
    onPick: (String) -> Unit,
) {
    // patch_modules is a newline-separated list; matching on a whole line keeps a previously
    // picked module visibly "selected" instead of re-adding it.
    val picked = currentPatchModules.lineSequence().map(String::trim).any { it == module.repoUrl }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AbkSpacing.Sm),
    ) {
        Column(Modifier.weight(1f)) {
            AbkText(module.name.ifBlank { module.repoUrl }, style = MaterialTheme.typography.bodyMedium)
            if (module.description.isNotBlank()) MutedText(module.description)
            MutedText(module.repoUrl)
        }
        AbkButton(
            onClick = { onPick(module.repoUrl) },
            style = AbkButtonStyle.Soft,
            size = AbkSize.Small,
            enabled = !picked,
        ) {
            AbkText(
                stringResource(
                    if (picked) R.string.build_module_repos_in_use else R.string.build_module_repos_use
                )
            )
        }
    }
}
