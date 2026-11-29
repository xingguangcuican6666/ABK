package com.abk.kernel.ui.build

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.abk.kernel.R
import com.abk.kernel.data.model.CustomExternalModule
import com.abk.kernel.data.model.CustomExternalModuleEntryKind
import com.abk.kernel.data.model.CustomExternalModuleStage
import com.abk.kernel.data.model.ExternalModuleMetadata
import com.abk.kernel.data.model.ModuleCatalogItem
import com.abk.kernel.data.model.ModuleCatalogItemKind
import com.abk.kernel.data.model.ModuleCatalogRepository
import com.abk.kernel.data.model.ModuleSetChildMetadata
import com.abk.kernel.logic.addPatchModules
import com.abk.kernel.logic.movedPatchModules
import com.abk.kernel.logic.patchModuleEntries
import com.abk.kernel.logic.patchModuleLabel
import com.abk.kernel.logic.withoutPatchModules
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
import io.github.xingguangcuican6666.abk.ui.components.AbkDivider
import io.github.xingguangcuican6666.abk.ui.components.AbkEmptyState
import io.github.xingguangcuican6666.abk.ui.components.AbkIconButton
import io.github.xingguangcuican6666.abk.ui.components.AbkList
import io.github.xingguangcuican6666.abk.ui.components.AbkListItem
import io.github.xingguangcuican6666.abk.ui.components.AbkSize
import io.github.xingguangcuican6666.abk.ui.components.AbkSpinner
import io.github.xingguangcuican6666.abk.ui.components.AbkText
import io.github.xingguangcuican6666.abk.ui.components.AbkTextField
import io.github.xingguangcuican6666.abk.ui.icons.AbkIcons
import io.github.xingguangcuican6666.abk.ui.theme.AbkSpacing
import io.github.xingguangcuican6666.abk.ui.theme.AbkTheme
import io.github.xingguangcuican6666.abk.ui.theme.AbkTone

/**
 * 模块仓库：补丁仓库的索引，以及外部模块 / 模块集的选用。
 *
 * 三类东西各有各的去处，不能共用一个"选用"：
 * - 补丁仓库写进 `patch_modules`，按选中顺序应用，可上下调序；
 * - 普通外部模块写进 `custom_external_modules`，要选注入阶段；
 * - 模块集本身不写配置，要逐个子模块挑选，子模块才写进 `custom_external_modules`。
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
    var openedModuleSetUrl by rememberSaveable { mutableStateOf<String?>(null) }

    val openedRepository = state.buildModuleRepositories.firstOrNull { it.id == openedRepositoryId }

    if (openedModuleSetUrl != null) {
        // The deepest page; `AbkPage`'s own back handler returns to whichever page opened it
        // (index or a repository). A second handler here would pop two levels at once.
        ModuleSetSelectionPage(
            vm = vm,
            state = state,
            repositoryUrl = openedModuleSetUrl!!,
            onBack = { openedModuleSetUrl = null },
        )
        return
    }

    if (openedRepository != null) {
        RepositoryDetailPage(
            vm = vm,
            repository = openedRepository,
            refreshing = openedRepository.id in state.refreshingBuildModuleRepositoryIds,
            customExternalModules = state.buildConfig.customExternalModules,
            onBack = { openedRepositoryId = null },
            onOpenModuleSet = { url -> openedModuleSetUrl = url },
        )
        return
    }

    val nameByRepoUrl = remember(state.buildModuleRepositories, state.buildConfig.customExternalModules) {
        buildMap {
            state.buildModuleRepositories.forEach { repository ->
                repository.modules.forEach { module ->
                    if (module.repoUrl.isNotBlank()) put(module.repoUrl.trim().lowercase(), module.name)
                }
            }
            state.buildConfig.customExternalModules.forEach { module ->
                if (module.url.isNotBlank() && module.childName.isNotBlank()) {
                    put(module.url.trim().lowercase(), module.childName)
                }
            }
        }
    }

    AbkPage(
        title = stringResource(R.string.build_module_repos_title),
        description = stringResource(R.string.build_module_repos_desc),
        onBack = onBack,
    ) {
        PatchModulesSection(
            currentPatchModules = currentPatchModules,
            nameByRepoUrl = nameByRepoUrl,
            onPatchModulesChange = onPatchModulesChange,
        )
        ExternalModulesSection(
            vm = vm,
            modules = state.buildConfig.customExternalModules,
            nameByRepoUrl = nameByRepoUrl,
            onOpenModuleSet = { url -> openedModuleSetUrl = url },
        )
        RepositoriesSection(
            state = state,
            onOpen = { id -> openedRepositoryId = id },
            onRefresh = { id -> vm.refreshBuildModuleRepository(id) },
            onAdd = { url -> vm.addBuildModuleRepository(url) },
        )
    }
}

// --- 补丁仓库 -------------------------------------------------------------------------------

@Composable
private fun PatchModulesSection(
    currentPatchModules: String,
    nameByRepoUrl: Map<String, String>,
    onPatchModulesChange: (String) -> Unit,
) {
    var draft by rememberSaveable { mutableStateOf("") }
    val entries = patchModuleEntries(currentPatchModules)

    PageSection(title = stringResource(R.string.build_module_patch_section)) {
        AbkCard {
            MutedText(stringResource(R.string.build_module_patch_desc))
            if (entries.isEmpty()) {
                MutedText(stringResource(R.string.build_module_patch_empty))
            } else {
                AbkList(plain = true) {
                    entries.forEachIndexed { index, entry ->
                        if (index > 0) AbkDivider()
                        PatchModuleRow(
                            label = patchModuleLabel(entry, nameByRepoUrl),
                            entry = entry,
                            canMoveUp = index > 0,
                            canMoveDown = index < entries.lastIndex,
                            onMoveUp = { onPatchModulesChange(movedPatchModules(currentPatchModules, entry, -1)) },
                            onMoveDown = { onPatchModulesChange(movedPatchModules(currentPatchModules, entry, 1)) },
                            onRemove = { onPatchModulesChange(withoutPatchModules(currentPatchModules, listOf(entry))) },
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AbkSpacing.Xs)) {
                Column(Modifier.weight(1f)) {
                    AbkTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        label = stringResource(R.string.build_module_patch_add),
                        placeholder = stringResource(R.string.build_module_repos_url_placeholder),
                    )
                }
                AbkIconButton(
                    icon = AbkIcons.Plus,
                    contentDescription = stringResource(R.string.build_module_patch_add_action),
                    onClick = {
                        onPatchModulesChange(addPatchModules(currentPatchModules, listOf(draft)))
                        draft = ""
                    },
                    enabled = draft.isNotBlank(),
                )
            }
        }
    }
}

@Composable
private fun PatchModuleRow(
    label: String,
    entry: String,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp).padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AbkSpacing.Xs),
    ) {
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            AbkText(label, style = MaterialTheme.typography.bodyMedium)
            if (label != entry) MutedText(entry)
        }
        AbkIconButton(
            icon = AbkIcons.ArrowUp,
            contentDescription = stringResource(R.string.build_module_repos_move_up, label),
            onClick = onMoveUp,
            enabled = canMoveUp,
            size = AbkSize.Small,
        )
        AbkIconButton(
            icon = AbkIcons.ArrowDown,
            contentDescription = stringResource(R.string.build_module_repos_move_down, label),
            onClick = onMoveDown,
            enabled = canMoveDown,
            size = AbkSize.Small,
        )
        AbkIconButton(
            icon = AbkIcons.Close,
            contentDescription = stringResource(R.string.build_module_repos_remove, label),
            onClick = onRemove,
            size = AbkSize.Small,
        )
    }
}

// --- 外部模块与模块集 -----------------------------------------------------------------------

@Composable
private fun ExternalModulesSection(
    vm: MainViewModel,
    modules: List<CustomExternalModule>,
    nameByRepoUrl: Map<String, String>,
    onOpenModuleSet: (String) -> Unit,
) {
    val plain = modules.filter {
        CustomExternalModuleEntryKind.normalize(it.entryKind) == CustomExternalModuleEntryKind.MODULE
    }.distinctBy { it.url.trim().lowercase() }
    val sets = modules
        .filter {
            CustomExternalModuleEntryKind.normalize(it.entryKind) == CustomExternalModuleEntryKind.MODULE_SET_CHILD
        }
        .groupBy { it.groupRepoUrl.trim().lowercase() }

    PageSection(title = stringResource(R.string.build_module_external_section)) {
        AbkCard {
            MutedText(stringResource(R.string.build_module_external_desc))
            if (plain.isEmpty() && sets.isEmpty()) {
                MutedText(stringResource(R.string.build_module_external_empty))
            }
            plain.forEachIndexed { index, module ->
                if (index > 0) AbkDivider()
                // The same URL can be configured for both stages; each stage is its own entry and
                // removal is per entry, so the row removes every stage it is showing.
                val selectedStages = modules
                    .filter {
                        CustomExternalModuleEntryKind.normalize(it.entryKind) == CustomExternalModuleEntryKind.MODULE &&
                            it.url.equals(module.url, ignoreCase = true)
                    }
                    .map { CustomExternalModuleStage.normalize(it.stage) }
                    .distinct()
                val moduleName = nameByRepoUrl[module.url.trim().lowercase()].orEmpty().ifBlank { module.url }
                // Resolved here, in composable scope: the join happens outside it.
                val stageNames = selectedStages.map { stageLabel(it) }
                ExternalModuleRow(
                    // Without the stage suffix a module enabled for both stages reads as two
                    // identical rows.
                    name = if (stageNames.size > 1) {
                        "$moduleName · ${stageNames.joinToString(" + ")}"
                    } else {
                        moduleName
                    },
                    url = module.url,
                    stages = CustomExternalModuleStage.options,
                    selectedStages = selectedStages,
                    onStagesChange = { stages -> vm.setCustomExternalModuleStages(module.url, stages) },
                    onRemove = { selectedStages.forEach { vm.removeCustomExternalModule(module.url, it) } },
                    action = null,
                )
            }
            sets.forEach { (groupKey, children) ->
                AbkDivider()
                val groupUrl = children.first().groupRepoUrl.trim().ifBlank { groupKey }
                val groupName = children.first().groupName.trim().ifBlank { groupUrl }
                ExternalModuleRow(
                    name = groupName,
                    url = groupUrl,
                    stages = emptyList(),
                    selectedStages = emptyList(),
                    description = stringResource(R.string.build_module_set_selected, children.map { it.childId }.distinct().size),
                    onStagesChange = {},
                    onRemove = { vm.removeModuleSetSelection(groupUrl) },
                    action = {
                        AbkIconButton(
                            icon = AbkIcons.Forward,
                            contentDescription = stringResource(R.string.build_module_set_choose, groupName),
                            onClick = { onOpenModuleSet(groupUrl) },
                            size = AbkSize.Small,
                        )
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExternalModuleRow(
    name: String,
    url: String,
    stages: List<String>,
    selectedStages: List<String>,
    onStagesChange: (List<String>) -> Unit,
    onRemove: () -> Unit,
    action: (@Composable () -> Unit)?,
    description: String? = null,
) {
    Column(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(AbkSpacing.Xs),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                AbkText(name, style = MaterialTheme.typography.bodyMedium)
                MutedText(description ?: url)
            }
            action?.invoke()
            AbkIconButton(
                icon = AbkIcons.Close,
                contentDescription = stringResource(R.string.build_module_repos_remove, name),
                onClick = onRemove,
                size = AbkSize.Small,
            )
        }
        if (stages.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(AbkSpacing.Sm)) {
                stages.forEach { stage ->
                    val selected = stage in selectedStages
                    AbkChip(
                        label = stageLabel(stage),
                        selected = selected,
                        onSelectedChange = { checked ->
                            onStagesChange(if (checked) selectedStages + stage else selectedStages - stage)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun stageLabel(stage: String): String = when (CustomExternalModuleStage.normalize(stage)) {
    CustomExternalModuleStage.BEFORE_BUILD -> stringResource(R.string.build_module_stage_before_build)
    else -> stringResource(R.string.build_module_stage_after_patch)
}

// --- 仓库列表与详情 -------------------------------------------------------------------------

@Composable
private fun RepositoriesSection(
    state: MainUiState,
    onOpen: (String) -> Unit,
    onRefresh: (String) -> Unit,
    onAdd: (String) -> Unit,
) {
    var url by rememberSaveable { mutableStateOf("") }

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
                    onAdd(url)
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
                        onOpen = { onOpen(repository.id) },
                        onRefresh = { onRefresh(repository.id) },
                    )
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
    customExternalModules: List<CustomExternalModule>,
    onBack: () -> Unit,
    onOpenModuleSet: (String) -> Unit,
) {
    val chosenModules = remember(customExternalModules) {
        customExternalModules
            .filter { CustomExternalModuleEntryKind.normalize(it.entryKind) == CustomExternalModuleEntryKind.MODULE }
            .map { it.url.trim().lowercase() }
            .toSet()
    }
    val chosenSetGroups = remember(customExternalModules) {
        customExternalModules
            .filter { CustomExternalModuleEntryKind.normalize(it.entryKind) == CustomExternalModuleEntryKind.MODULE_SET_CHILD }
            .groupBy { it.groupRepoUrl.trim().lowercase() }
    }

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
                    CatalogModuleRow(
                        module = module,
                        chosen = module.repoUrl.trim().lowercase() in chosenModules,
                        chosenSetChildren = chosenSetGroups[module.repoUrl.trim().lowercase()]?.size ?: 0,
                        onAddModule = { vm.addModuleFromCatalog(module) },
                        onOpenModuleSet = { onOpenModuleSet(module.repoUrl) },
                    )
                }
            }
        }
    }
}

@Composable
private fun CatalogModuleRow(
    module: ModuleCatalogItem,
    chosen: Boolean,
    chosenSetChildren: Int,
    onAddModule: () -> Unit,
    onOpenModuleSet: () -> Unit,
) {
    val isModuleSet = ModuleCatalogItemKind.normalize(module.kind) == ModuleCatalogItemKind.MODULE_SET
    val title = module.name.ifBlank { module.repoUrl }
    AbkListItem(
        title = title,
        description = listOfNotNull(
            module.description.takeIf { it.isNotBlank() }
                ?: if (isModuleSet) stringResource(R.string.build_module_repos_module_set_desc) else null,
            module.repoUrl,
        ).joinToString("\n"),
        onClick = if (isModuleSet) onOpenModuleSet else null,
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AbkSpacing.Xs)) {
                if (isModuleSet) {
                    if (chosenSetChildren > 0) {
                        AbkText(stringResource(R.string.build_module_set_selected, chosenSetChildren), style = MaterialTheme.typography.bodySmall)
                    }
                    AbkIconButton(
                        icon = AbkIcons.Forward,
                        contentDescription = stringResource(R.string.build_module_set_choose, title),
                        onClick = onOpenModuleSet,
                        size = AbkSize.Small,
                    )
                } else {
                    AbkIconButton(
                        icon = if (chosen) AbkIcons.Check else AbkIcons.Plus,
                        contentDescription = stringResource(
                            if (chosen) R.string.build_module_external_added else R.string.build_module_external_add,
                            title,
                        ),
                        onClick = onAddModule,
                        enabled = !chosen,
                        size = AbkSize.Small,
                    )
                }
            }
        },
    )
}

// --- 模块集子模块挑选 -----------------------------------------------------------------------

@Composable
private fun ModuleSetSelectionPage(
    vm: MainViewModel,
    state: MainUiState,
    repositoryUrl: String,
    onBack: () -> Unit,
) {
    var metadata by remember(repositoryUrl) { mutableStateOf<ExternalModuleMetadata?>(null) }
    var loading by remember(repositoryUrl) { mutableStateOf(true) }

    val existingSelections = remember(repositoryUrl, state.buildConfig.customExternalModules) {
        state.buildConfig.customExternalModules
            .filter {
                CustomExternalModuleEntryKind.normalize(it.entryKind) == CustomExternalModuleEntryKind.MODULE_SET_CHILD &&
                    it.groupRepoUrl.equals(repositoryUrl, ignoreCase = true)
            }
            .groupBy { it.childId.trim().lowercase() }
            .mapValues { (_, entries) -> entries.map { CustomExternalModuleStage.normalize(it.stage) } }
    }
    // child id -> stages; a child that is absent is not part of the set selection.
    var selection by remember(repositoryUrl, existingSelections) {
        mutableStateOf(existingSelections.mapValues { (_, stages) -> stages.toSet() })
    }

    LaunchedEffect(repositoryUrl) {
        loading = true
        metadata = vm.checkCustomExternalModuleMetadata(repositoryUrl)
        loading = false
    }

    AbkPage(
        title = metadata?.name?.ifBlank { repositoryUrl } ?: stringResource(R.string.build_module_repos_module_set),
        description = metadata?.description?.ifBlank { repositoryUrl } ?: repositoryUrl,
        onBack = onBack,
    ) {
        val loaded = metadata
        when {
            loading -> AbkCard { Row(verticalAlignment = Alignment.CenterVertically) { AbkSpinner(size = AbkSize.Small) } }
            loaded == null -> PageSection {
                AbkCard {
                    AbkText(
                        text = state.customExternalModuleError
                            ?: stringResource(R.string.build_module_set_load_failed, repositoryUrl),
                        style = MaterialTheme.typography.bodyMedium,
                        color = AbkTheme.colors.status(AbkTone.Danger).color,
                    )
                }
            }
            else -> {
                PageSection(title = stringResource(R.string.build_module_set_children_title)) {
                    AbkCard {
                        MutedText(stringResource(R.string.build_module_set_selected, selection.keys.size))
                    }
                    AbkList {
                        loaded.children.forEach { child ->
                            ModuleSetChildRow(
                                child = child,
                                stages = selection[child.id.trim().lowercase()],
                                onToggle = { include ->
                                    val key = child.id.trim().lowercase()
                                    selection = if (include) {
                                        selection + (key to child.recommendedStages.toSet())
                                    } else {
                                        selection - key
                                    }
                                },
                                onStageToggle = { stage, checked ->
                                    val key = child.id.trim().lowercase()
                                    val current = selection[key] ?: emptySet()
                                    val next = if (checked) current + stage else current - stage
                                    selection = if (next.isEmpty()) selection - key else selection + (key to next)
                                },
                            )
                        }
                    }
                }
                AbkButton(
                    onClick = {
                        vm.replaceModuleSetSelection(
                            repositoryUrl,
                            loaded,
                            loaded.children.mapNotNull { child ->
                                selection[child.id.trim().lowercase()]?.let { stages -> child to stages.toList() }
                            },
                        )
                        onBack()
                    },
                    style = AbkButtonStyle.Primary,
                    enabled = selection.isNotEmpty(),
                ) { AbkText(stringResource(R.string.build_module_set_save)) }
                if (existingSelections.isNotEmpty()) {
                    AbkButton(onClick = {
                        vm.removeModuleSetSelection(repositoryUrl)
                        onBack()
                    }) { AbkText(stringResource(R.string.build_module_set_remove)) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModuleSetChildRow(
    child: ModuleSetChildMetadata,
    stages: Set<String>?,
    onToggle: (Boolean) -> Unit,
    onStageToggle: (String, Boolean) -> Unit,
) {
    val included = stages != null
    Column(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(AbkSpacing.Xs),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                AbkText(child.name.ifBlank { child.repoUrl }, style = MaterialTheme.typography.bodyMedium)
                MutedText(
                    listOfNotNull(
                        child.description.takeIf { it.isNotBlank() },
                        child.repoUrl,
                    ).joinToString("\n")
                )
            }
            AbkIconButton(
                icon = if (included) AbkIcons.Check else AbkIcons.Plus,
                contentDescription = stringResource(
                    if (included) R.string.build_module_set_child_included else R.string.build_module_set_child_include,
                    child.name.ifBlank { child.repoUrl },
                ),
                onClick = { onToggle(!included) },
                size = AbkSize.Small,
            )
        }
        if (included) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(AbkSpacing.Sm)) {
                child.supportedStages.forEach { stage ->
                    AbkChip(
                        label = stageLabel(stage),
                        selected = stage in stages.orEmpty(),
                        onSelectedChange = { checked -> onStageToggle(stage, checked) },
                    )
                }
            }
        }
    }
}
