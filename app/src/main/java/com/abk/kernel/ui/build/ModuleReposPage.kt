package com.abk.kernel.ui.build

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import com.abk.kernel.logic.mergedPatchModules
import com.abk.kernel.logic.patchModuleEntries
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
import io.github.xingguangcuican6666.abk.ui.components.AbkChip
import io.github.xingguangcuican6666.abk.ui.components.AbkEmptyState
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
 * 模块仓库：补丁模块的来源仓库。
 *
 * A repository index first — one compact row per repository — and the modules of a repository
 * only after that repository is opened. Listing every module of every repository on one page was
 * unreadable as soon as two repositories were configured.
 */
@Composable
fun ModuleReposPage(
    vm: MainViewModel,
    state: MainUiState,
    currentPatchModules: String,
    onBack: () -> Unit,
    onPatchModulesChange: (String) -> Unit,
) {
    var openedRepositoryId by rememberSaveable { mutableStateOf<String?>(null) }
    val opened = state.buildModuleRepositories.firstOrNull { it.id == openedRepositoryId }

    if (opened != null) {
        // System back closes the repository first, then the page itself.
        BackHandler { openedRepositoryId = null }
        RepositoryDetailPage(
            vm = vm,
            repository = opened,
            refreshing = opened.id in state.refreshingBuildModuleRepositoryIds,
            currentPatchModules = currentPatchModules,
            onBack = { openedRepositoryId = null },
            onPatchModulesChange = onPatchModulesChange,
        )
        return
    }

    val pickedModules = patchModuleEntries(currentPatchModules)

    AbkPage(
        title = stringResource(R.string.build_module_repos_title),
        description = stringResource(R.string.build_module_repos_desc),
        onBack = onBack,
    ) {
        if (pickedModules.isNotEmpty()) {
            PageSection(title = stringResource(R.string.build_module_repos_picked)) {
                AbkCard {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(AbkSpacing.Sm)) {
                        pickedModules.forEach { entry ->
                            AbkChip(
                                label = entry,
                                selected = true,
                                onSelectedChange = { selected ->
                                    if (!selected) {
                                        onPatchModulesChange(
                                            pickedModules.filterNot { it == entry }.joinToString("|")
                                        )
                                    }
                                },
                            )
                        }
                    }
                    MutedText(stringResource(R.string.build_module_repos_picked_hint))
                }
            }
        }

        PageSection(title = stringResource(R.string.build_module_repos_add)) {
            AbkCard {
                var url by rememberSaveable { mutableStateOf("") }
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

        if (state.buildModuleRepositories.isEmpty()) {
            AbkEmptyState(
                title = stringResource(R.string.build_module_repos_empty),
                description = stringResource(R.string.build_module_repos_desc),
                icon = AbkIcons.Modules,
            )
        } else {
            PageSection(title = stringResource(R.string.build_module_repos_repositories)) {
                AbkList {
                    state.buildModuleRepositories.forEach { repository ->
                        RepositoryRow(
                            repository = repository,
                            refreshing = repository.id in state.refreshingBuildModuleRepositoryIds,
                            onOpen = { openedRepositoryId = repository.id },
                            onRefresh = { vm.refreshBuildModuleRepository(repository.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RepositoryRow(
    repository: ModuleCatalogRepository,
    refreshing: Boolean,
    onOpen: () -> Unit,
    onRefresh: () -> Unit,
) {
    AbkListItem(
        title = repository.name.ifBlank { repository.url },
        description = repositorySummary(repository),
        onClick = onOpen,
        trailing = {
            AbkIconButton(
                icon = AbkIcons.Refresh,
                contentDescription = stringResource(R.string.build_module_repos_refresh),
                onClick = onRefresh,
                enabled = !refreshing,
                size = AbkSize.Small,
            )
        },
    )
}

/** "12 个模块 · 3 天前" on the index row, or the error that kept the last refresh from landing. */
@Composable
private fun repositorySummary(repository: ModuleCatalogRepository): String {
    val modules = stringResource(R.string.build_module_repos_module_count, repository.modules.size)
    return listOfNotNull(
        modules,
        formatEpochTimestamp(repository.lastUpdated).takeIf { repository.lastUpdated > 0L },
        repository.error?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.build_module_repos_error, it) },
    ).joinToString(" · ")
}

@Composable
private fun RepositoryDetailPage(
    vm: MainViewModel,
    repository: ModuleCatalogRepository,
    refreshing: Boolean,
    currentPatchModules: String,
    onBack: () -> Unit,
    onPatchModulesChange: (String) -> Unit,
) {
    val pickedModules = patchModuleEntries(currentPatchModules)

    AbkPage(
        title = repository.name.ifBlank { repository.url },
        description = repository.url,
        onBack = onBack,
    ) {
        PageSection(title = stringResource(R.string.build_module_repos_modules)) {
            AbkCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        MutedText(repositorySummary(repository))
                    }
                    AbkIconButton(
                        icon = AbkIcons.Refresh,
                        contentDescription = stringResource(R.string.build_module_repos_refresh),
                        onClick = { vm.refreshBuildModuleRepository(repository.id) },
                        enabled = !refreshing,
                        size = AbkSize.Small,
                    )
                    AbkIconButton(
                        icon = AbkIcons.Trash,
                        contentDescription = stringResource(R.string.build_module_repos_delete),
                        onClick = {
                            vm.deleteBuildModuleRepository(repository.id)
                            onBack()
                        },
                        size = AbkSize.Small,
                    )
                }
                repository.error?.let { error ->
                    AbkText(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = AbkTheme.colors.status(AbkTone.Danger).color,
                    )
                }
            }
        }

        if (repository.modules.isEmpty()) {
            AbkEmptyState(
                title = stringResource(R.string.build_module_repos_no_modules),
                description = stringResource(R.string.build_module_repos_refresh_hint),
                icon = AbkIcons.Modules,
            )
        } else {
            AbkList {
                repository.modules.forEach { module ->
                    ModuleRow(
                        module = module,
                        picked = module.repoUrl in pickedModules,
                        currentPatchModules = currentPatchModules,
                        onPick = { entry -> onPatchModulesChange(mergedPatchModules(currentPatchModules, entry)) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ModuleRow(
    module: ModuleCatalogItem,
    picked: Boolean,
    currentPatchModules: String,
    onPick: (String) -> Unit,
) {
    AbkListItem(
        title = module.name.ifBlank { module.repoUrl },
        description = listOfNotNull(
            module.description.takeIf { it.isNotBlank() },
            module.repoUrl,
        ).joinToString("\n"),
        trailing = {
            AbkButton(
                onClick = { onPick(mergedPatchModules(currentPatchModules, module.repoUrl)) },
                style = AbkButtonStyle.Soft,
                size = AbkSize.Small,
                enabled = !picked,
            ) { AbkText(stringResource(if (picked) R.string.build_module_repos_in_use else R.string.build_module_repos_use)) }
        },
    )
}
