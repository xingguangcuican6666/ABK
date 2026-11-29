package com.abk.kernel.ui.build

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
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
import com.abk.kernel.logic.patchModuleRepoUrl
import com.abk.kernel.logic.withoutPatchModules
import com.abk.kernel.ui.common.AbkPage
import com.abk.kernel.ui.common.MutedText
import com.abk.kernel.ui.common.PageSection
import com.abk.kernel.ui.common.formatEpochTimestamp
import com.abk.kernel.viewmodel.MainUiState
import com.abk.kernel.viewmodel.MainViewModel
import io.github.xingguangcuican6666.abk.ui.components.AbkBadge
import io.github.xingguangcuican6666.abk.ui.components.AbkButton
import io.github.xingguangcuican6666.abk.ui.components.AbkButtonStyle
import io.github.xingguangcuican6666.abk.ui.components.AbkCard
import io.github.xingguangcuican6666.abk.ui.components.AbkCheckbox
import io.github.xingguangcuican6666.abk.ui.components.AbkDialog
import io.github.xingguangcuican6666.abk.ui.components.AbkDivider
import io.github.xingguangcuican6666.abk.ui.components.AbkEmptyState
import io.github.xingguangcuican6666.abk.ui.components.AbkIconButton
import io.github.xingguangcuican6666.abk.ui.components.AbkList
import io.github.xingguangcuican6666.abk.ui.components.AbkListItem
import io.github.xingguangcuican6666.abk.ui.components.AbkSize
import io.github.xingguangcuican6666.abk.ui.components.AbkSpinner
import io.github.xingguangcuican6666.abk.ui.components.AbkSwitch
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
 *
 * 每一行只说它在列表里的身份（名称 + 一句短说明 + 状态），完整元数据（描述、URL、备注）
 * 收在展开的编辑区里：把整段描述摊进每一行，行与行之间就看不出边界了。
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
    var editingPatch by rememberSaveable { mutableStateOf<String?>(null) }
    var editingExternalUrl by rememberSaveable { mutableStateOf<String?>(null) }

    val openedRepository = state.buildModuleRepositories.firstOrNull { it.id == openedRepositoryId }

    // The set picker is the deepest page. It can be opened from the index or from a repository,
    // so it checks the repository id itself instead of returning into whichever branch ran.
    if (openedModuleSetUrl != null) {
        val backToRepository = state.buildModuleRepositories.firstOrNull { it.id == openedRepositoryId }
        ModuleSetSelectionPage(
            vm = vm,
            state = state,
            repositoryUrl = openedModuleSetUrl!!,
            onBack = {
                openedModuleSetUrl = null
                if (backToRepository == null) openedRepositoryId = null
            },
        )
        return
    }

    if (openedRepository != null) {
        RepositoryDetailPage(
            vm = vm,
            repository = openedRepository,
            refreshing = openedRepository.id in state.refreshingBuildModuleRepositoryIds,
            customExternalModules = state.buildConfig.customExternalModules,
            onBack = {
                openedRepositoryId = null
                editingExternalUrl = null
            },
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
        OrderSection(
            currentPatchModules = currentPatchModules,
            nameByRepoUrl = nameByRepoUrl,
            editingEntry = editingPatch,
            onEdit = { entry -> editingPatch = if (editingPatch == entry) null else entry },
            onPatchModulesChange = onPatchModulesChange,
        )
        ExternalModulesSection(
            vm = vm,
            modules = state.buildConfig.customExternalModules,
            nameByRepoUrl = nameByRepoUrl,
            editingUrl = editingExternalUrl,
            onEdit = { url -> editingExternalUrl = if (editingExternalUrl == url) null else url },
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

/**
 * 补丁仓库的顺序。
 *
 * 行号就是应用序号——这是这一页唯一"顺序有意义"的列表。序号单独成列，不写进标题：
 * 写进标题的序号会跟着名字一起读，改序时看不出它只是位置。
 */
@Composable
private fun OrderSection(
    currentPatchModules: String,
    nameByRepoUrl: Map<String, String>,
    editingEntry: String?,
    onEdit: (String) -> Unit,
    onPatchModulesChange: (String) -> Unit,
) {
    var draft by rememberSaveable { mutableStateOf("") }
    val entries = patchModuleEntries(currentPatchModules)

    PageSection(title = stringResource(R.string.build_module_patch_section)) {
        AbkCard {
            if (entries.isEmpty()) {
                MutedText(stringResource(R.string.build_module_patch_empty))
            } else {
                Column(Modifier.fillMaxWidth().animateContentSize()) {
                    AbkList(plain = true) {
                        entries.forEachIndexed { index, entry ->
                            PatchOrderRow(
                                index = index,
                                total = entries.size,
                                entry = entry,
                                label = patchModuleLabel(entry, nameByRepoUrl),
                                pinned = entry != patchModuleRepoUrl(entry),
                                editing = editingEntry == entry,
                                onEdit = { onEdit(entry) },
                                onMoveUp = { onPatchModulesChange(movedPatchModules(currentPatchModules, entry, -1)) },
                                onMoveDown = { onPatchModulesChange(movedPatchModules(currentPatchModules, entry, 1)) },
                                onRemove = {
                                    if (editingEntry == entry) onEdit(entry)
                                    onPatchModulesChange(withoutPatchModules(currentPatchModules, listOf(entry)))
                                },
                            )
                        }
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AbkSpacing.Sm),
            ) {
                AbkTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = stringResource(R.string.build_module_patch_add),
                    placeholder = stringResource(R.string.build_module_repos_url_placeholder),
                    modifier = Modifier.weight(1f),
                )
                AbkButton(
                    onClick = {
                        onPatchModulesChange(addPatchModules(currentPatchModules, listOf(draft)))
                        draft = ""
                    },
                    style = AbkButtonStyle.Primary,
                    size = AbkSize.Small,
                    enabled = draft.isNotBlank(),
                ) { AbkText(stringResource(R.string.build_module_patch_add_action)) }
            }
        }
    }
}

@Composable
private fun PatchOrderRow(
    index: Int,
    total: Int,
    entry: String,
    label: String,
    pinned: Boolean,
    editing: Boolean,
    onEdit: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().animateContentSize()) {
        Row(
            Modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AbkSpacing.Sm),
        ) {
            AbkText(
                "${index + 1}",
                Modifier.width(20.dp),
                style = MaterialTheme.typography.labelMedium,
                color = AbkTheme.colors.inkFaint,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AbkSpacing.Sm),
                ) {
                    AbkText(label, style = MaterialTheme.typography.bodyMedium)
                    if (pinned) {
                        AbkBadge(stringResource(R.string.build_module_state_pinned), tone = AbkTone.Warning, dot = false)
                    }
                }
                // The address is metadata, not the row's identity; keep one line until asked.
                OneLineText(entry, AbkTheme.colors.inkMuted)
            }
            AbkIconButton(
                icon = AbkIcons.Settings,
                contentDescription = stringResource(
                    if (editing) R.string.build_module_row_collapse else R.string.build_module_row_edit,
                    label,
                ),
                onClick = onEdit,
                size = AbkSize.Small,
            )
            AbkIconButton(
                icon = AbkIcons.Trash,
                contentDescription = stringResource(R.string.build_module_repos_remove, label),
                onClick = onRemove,
                size = AbkSize.Small,
            )
        }
        if (editing) {
            Row(
                Modifier.fillMaxWidth().padding(start = 48.dp, end = 20.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(AbkSpacing.Sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AbkButton(
                    onClick = onMoveUp,
                    style = AbkButtonStyle.Soft,
                    size = AbkSize.Small,
                    enabled = index > 0,
                ) { AbkText(stringResource(R.string.build_module_patch_move_up_full)) }
                AbkButton(
                    onClick = onMoveDown,
                    style = AbkButtonStyle.Soft,
                    size = AbkSize.Small,
                    enabled = index < total - 1,
                ) { AbkText(stringResource(R.string.build_module_patch_move_down_full)) }
            }
        }
    }
}

// --- 外部模块与模块集 -----------------------------------------------------------------------

@Composable
private fun ExternalModulesSection(
    vm: MainViewModel,
    modules: List<CustomExternalModule>,
    nameByRepoUrl: Map<String, String>,
    editingUrl: String?,
    onEdit: (String) -> Unit,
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

    val stageLabels = rememberStageLabels()

    PageSection(title = stringResource(R.string.build_module_external_section)) {
        if (plain.isEmpty() && sets.isEmpty()) {
            AbkCard { MutedText(stringResource(R.string.build_module_external_empty)) }
            return@PageSection
        }
        AbkList {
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
                val stageSummary = if (selectedStages.isEmpty()) {
                    stringResource(R.string.build_module_stage_none)
                } else {
                    stageNames(selectedStages, stageLabels)
                }
                ExternalModuleRow(
                    name = nameByRepoUrl[module.url.trim().lowercase()].orEmpty().ifBlank { module.url },
                    meta = stringResource(R.string.build_module_stage_summary, stageSummary),
                    editing = editingUrl == module.url,
                    onEdit = { onEdit(module.url) },
                    onRemove = { selectedStages.forEach { vm.removeCustomExternalModule(module.url, it) } },
                ) {
                    AbkText(
                        module.url,
                        style = MaterialTheme.typography.bodySmall,
                        color = AbkTheme.colors.inkMuted,
                    )
                    CustomExternalModuleStage.options.forEach { stage ->
                        AbkSwitch(
                            checked = stage in selectedStages,
                            onCheckedChange = { checked ->
                                // The last stage stays on: removing the entry is the row's
                                // remove action, and an entry without a stage is not a valid
                                // `custom_external_modules` line.
                                if (checked) {
                                    vm.setCustomExternalModuleStages(module.url, selectedStages + stage)
                                } else if (selectedStages.size > 1) {
                                    vm.setCustomExternalModuleStages(module.url, selectedStages - stage)
                                }
                            },
                            label = stageName(stage, stageLabels),
                            enabled = stage in selectedStages || selectedStages.isNotEmpty(),
                        )
                    }
                }
            }
            sets.forEach { (groupKey, children) ->
                AbkDivider()
                val groupUrl = children.first().groupRepoUrl.trim().ifBlank { groupKey }
                val groupName = children.first().groupName.trim().ifBlank { groupUrl }
                val childCount = children.map { it.childId }.distinct().size
                ExternalModuleRow(
                    name = groupName,
                    badge = stringResource(R.string.build_module_repos_module_set),
                    meta = stringResource(R.string.build_module_set_selected, childCount),
                    editing = editingUrl == groupUrl,
                    onEdit = { onEdit(groupUrl) },
                    onRemove = { vm.removeModuleSetSelection(groupUrl) },
                    onOpen = { onOpenModuleSet(groupUrl) },
                ) {
                    AbkText(
                        groupUrl,
                        style = MaterialTheme.typography.bodySmall,
                        color = AbkTheme.colors.inkMuted,
                    )
                    children
                        .map { it.childName.ifBlank { it.childId } to CustomExternalModuleStage.normalize(it.stage) }
                        .distinct()
                        .groupBy({ it.first }, { it.second })
                        .forEach { (childName, stages) ->
                            AbkText(
                                "$childName · ${stageNames(stages, stageLabels)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = AbkTheme.colors.inkSoft,
                            )
                        }
                }
            }
        }
    }
}

/**
 * One chosen module (or module set): name, one line of state, and the row's actions.
 *
 * The trailing slot is a fixed pair — "settings" and "remove" — so rows line up and the two
 * positions are learned once. A module set adds the open action in the middle.
 */
@Composable
private fun ExternalModuleRow(
    name: String,
    meta: String,
    editing: Boolean,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
    onOpen: (() -> Unit)? = null,
    badge: String? = null,
    content: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxWidth().animateContentSize()) {
        Row(
            Modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AbkSpacing.Xs),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AbkSpacing.Sm),
                ) {
                    AbkText(name, style = MaterialTheme.typography.bodyMedium)
                    if (badge != null) AbkBadge(badge, tone = AbkTone.Neutral, dot = false)
                }
                MutedText(meta)
            }
            AbkIconButton(
                icon = AbkIcons.Settings,
                contentDescription = stringResource(
                    if (editing) R.string.build_module_row_collapse else R.string.build_module_row_edit,
                    name,
                ),
                onClick = onEdit,
                size = AbkSize.Small,
            )
            if (onOpen != null) {
                AbkIconButton(
                    icon = AbkIcons.Forward,
                    contentDescription = stringResource(R.string.build_module_set_choose, name),
                    onClick = onOpen,
                    size = AbkSize.Small,
                )
            }
            AbkIconButton(
                icon = AbkIcons.Trash,
                contentDescription = stringResource(R.string.build_module_repos_remove, name),
                onClick = onRemove,
                size = AbkSize.Small,
            )
        }
        if (editing) {
            Column(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(AbkSpacing.Md),
            ) { content() }
        }
    }
}

/** One line of secondary text that ends in an ellipsis instead of wrapping into the next row. */
@Composable
private fun OneLineText(text: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.fillMaxWidth(),
        color = color,
        style = MaterialTheme.typography.bodySmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/**
 * Stage labels are resolved once, in composable scope, and passed down as a map: the rows build
 * their summary strings inside `joinToString`/`groupBy` lambdas, which cannot call a composable.
 */
@Composable
private fun rememberStageLabels(): Map<String, String> = mapOf(
    CustomExternalModuleStage.AFTER_PATCH to stringResource(R.string.build_module_stage_after_patch),
    CustomExternalModuleStage.BEFORE_BUILD to stringResource(R.string.build_module_stage_before_build),
)

private fun stageName(stage: String, labels: Map<String, String>): String =
    labels[CustomExternalModuleStage.normalize(stage)] ?: labels[CustomExternalModuleStage.AFTER_PATCH].orEmpty()

private fun stageNames(stages: Collection<String>, labels: Map<String, String>): String =
    stages.distinct().sorted().joinToString(" · ") { stageName(it, labels) }

// --- 仓库列表与详情 -------------------------------------------------------------------------

@Composable
private fun RepositoriesSection(
    state: MainUiState,
    onOpen: (String) -> Unit,
    onRefresh: (String) -> Unit,
    onAdd: (String) -> Unit,
) {
    var url by rememberSaveable { mutableStateOf("") }
    var adding by rememberSaveable { mutableStateOf(false) }

    PageSection(title = stringResource(R.string.build_module_repos_repositories)) {
        if (state.buildModuleRepositories.isEmpty()) {
            AbkCard { MutedText(stringResource(R.string.build_module_repos_empty)) }
        } else {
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
        // Adding is an occasional action: it opens a card when asked for, instead of a text
        // field that takes a third of the page for the rest of the visit.
        if (adding) {
            AbkCard {
                AbkTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = stringResource(R.string.build_module_repos_url),
                    placeholder = stringResource(R.string.build_module_repos_url_placeholder),
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(AbkSpacing.Sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AbkButton(
                        onClick = {
                            onAdd(url)
                            url = ""
                            adding = false
                        },
                        style = AbkButtonStyle.Primary,
                        size = AbkSize.Small,
                        enabled = url.isNotBlank(),
                    ) { AbkText(stringResource(R.string.build_module_repos_add)) }
                    AbkButton(
                        onClick = { adding = false },
                        style = AbkButtonStyle.Ghost,
                        size = AbkSize.Small,
                    ) { AbkText(stringResource(R.string.cancel)) }
                }
            }
        } else {
            AbkButton(
                onClick = { adding = true },
                style = AbkButtonStyle.Soft,
                size = AbkSize.Small,
            ) { AbkText(stringResource(R.string.build_module_repos_add)) }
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
            if (refreshing) {
                AbkSpinner(size = AbkSize.Small)
            } else {
                AbkIconButton(
                    icon = AbkIcons.Refresh,
                    contentDescription = stringResource(R.string.build_module_repos_refresh),
                    onClick = onRefresh,
                    size = AbkSize.Small,
                )
            }
        },
    )
}

/** "12 个模块 · 11-29 17:52", or the failed refresh as a word rather than a raw exception. */
@Composable
private fun repositorySummary(repository: ModuleCatalogRepository): String {
    val modules = stringResource(R.string.build_module_repos_module_count, repository.modules.size)
    return listOfNotNull(
        modules,
        formatEpochTimestamp(repository.lastUpdated).takeIf { repository.lastUpdated > 0L },
        if (repository.error.isNullOrBlank()) null else stringResource(R.string.build_module_repos_error_short),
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
    var confirmingDelete by rememberSaveable { mutableStateOf(false) }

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
        description = repositorySummary(repository),
        onBack = onBack,
        topBarActions = {
            if (refreshing) {
                AbkSpinner(size = AbkSize.Small)
            } else {
                AbkIconButton(
                    icon = AbkIcons.Refresh,
                    contentDescription = stringResource(R.string.build_module_repos_refresh),
                    onClick = { vm.refreshBuildModuleRepository(repository.id) },
                    size = AbkSize.Small,
                )
            }
            AbkIconButton(
                icon = AbkIcons.Trash,
                contentDescription = stringResource(R.string.build_module_repos_delete),
                onClick = { confirmingDelete = true },
                size = AbkSize.Small,
            )
        },
    ) {
        if (!repository.error.isNullOrBlank()) {
            AbkCard {
                AbkText(
                    stringResource(R.string.build_module_repos_error, repository.error),
                    style = MaterialTheme.typography.bodyMedium,
                    color = AbkTheme.colors.status(AbkTone.Danger).color,
                )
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

    if (confirmingDelete) {
        AbkDialog(
            title = stringResource(R.string.build_module_repos_delete),
            onDismissRequest = { confirmingDelete = false },
            actions = {
                AbkButton(onClick = { confirmingDelete = false }) { AbkText(stringResource(R.string.cancel)) }
                AbkButton(
                    onClick = {
                        confirmingDelete = false
                        vm.deleteBuildModuleRepository(repository.id)
                        onBack()
                    },
                    style = AbkButtonStyle.Danger,
                ) { AbkText(stringResource(R.string.delete)) }
            },
        ) {
            AbkText(stringResource(R.string.build_module_repos_delete_confirm, repository.name.ifBlank { repository.url }))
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
    var open by rememberSaveable { mutableStateOf(false) }
    val isModuleSet = ModuleCatalogItemKind.normalize(module.kind) == ModuleCatalogItemKind.MODULE_SET
    val title = module.name.ifBlank { module.repoUrl }
    val description = module.description.takeIf { it.isNotBlank() } ?: if (isModuleSet) {
        stringResource(R.string.build_module_repos_module_set_desc)
    } else {
        stringResource(R.string.build_module_row_tap_for_details)
    }

    Column(Modifier.fillMaxWidth().animateContentSize()) {
        Row(
            Modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp)
                .clickable(role = Role.Button) { open = !open }
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AbkSpacing.Sm),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AbkSpacing.Sm),
                ) {
                    AbkText(title, style = MaterialTheme.typography.titleSmall)
                    if (isModuleSet) {
                        AbkBadge(stringResource(R.string.build_module_repos_module_set), tone = AbkTone.Neutral, dot = false)
                    }
                }
                if (open) {
                    AbkText(description, style = MaterialTheme.typography.bodyMedium, color = AbkTheme.colors.inkMuted)
                } else {
                    OneLineText(description, AbkTheme.colors.inkMuted)
                }
                if (open) {
                    MutedText(module.repoUrl)
                }
            }
            when {
                isModuleSet -> {
                    if (chosenSetChildren > 0) {
                        AbkBadge(
                            stringResource(R.string.build_module_set_selected, chosenSetChildren),
                            tone = AbkTone.Accent,
                            dot = false,
                        )
                    }
                    AbkIconButton(
                        icon = AbkIcons.Forward,
                        contentDescription = stringResource(R.string.build_module_set_choose, title),
                        onClick = onOpenModuleSet,
                        size = AbkSize.Small,
                    )
                }
                chosen -> AbkIconButton(
                    icon = AbkIcons.Check,
                    contentDescription = stringResource(R.string.build_module_external_added, title),
                    onClick = {},
                    enabled = false,
                    size = AbkSize.Small,
                )
                else -> AbkIconButton(
                    icon = AbkIcons.Plus,
                    contentDescription = stringResource(R.string.build_module_external_add, title),
                    onClick = onAddModule,
                    size = AbkSize.Small,
                )
            }
        }
    }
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
    var expandedChild by rememberSaveable(repositoryUrl) { mutableStateOf<String?>(null) }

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
        // The set's own description can be several sentences; the page headline is not the place
        // for it. The children list is what the user came for.
        description = metadata?.children?.let { children ->
            stringResource(R.string.build_module_set_children_count, children.size)
        },
        onBack = onBack,
    ) {
        val loaded = metadata
        when {
            loading -> AbkCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AbkSpacing.Sm),
                ) {
                    AbkSpinner(size = AbkSize.Small)
                    MutedText(stringResource(R.string.build_module_set_loading))
                }
            }
            loaded == null -> AbkCard {
                AbkText(
                    text = state.customExternalModuleError
                        ?: stringResource(R.string.build_module_set_load_failed, repositoryUrl),
                    style = MaterialTheme.typography.bodyMedium,
                    color = AbkTheme.colors.status(AbkTone.Danger).color,
                )
            }
            loaded.children.isEmpty() -> AbkEmptyState(
                title = stringResource(R.string.build_module_repos_no_modules),
                description = stringResource(R.string.build_module_set_no_children),
                icon = AbkIcons.Modules,
            )
            else -> {
                val stageLabels = rememberStageLabels()
                PageSection(title = stringResource(R.string.build_module_set_children_title)) {
                    MutedText(stringResource(R.string.build_module_set_selected, selection.size))
                    AbkList {
                        loaded.children.forEach { child ->
                            ModuleSetChildRow(
                                child = child,
                                stageLabels = stageLabels,
                                stages = selection[child.id.trim().lowercase()],
                                expanded = expandedChild == child.id,
                                onExpand = { expandedChild = if (expandedChild == child.id) null else child.id },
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
                    AbkButton(
                        onClick = {
                            vm.removeModuleSetSelection(repositoryUrl)
                            onBack()
                        },
                        style = AbkButtonStyle.Ghost,
                    ) { AbkText(stringResource(R.string.build_module_set_remove)) }
                }
            }
        }
    }
}

@Composable
private fun ModuleSetChildRow(
    child: ModuleSetChildMetadata,
    stageLabels: Map<String, String>,
    stages: Set<String>?,
    expanded: Boolean,
    onExpand: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onStageToggle: (String, Boolean) -> Unit,
) {
    val included = stages != null
    val name = child.name.ifBlank { child.repoUrl }
    Column(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp)
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .animateContentSize(),
        verticalArrangement = Arrangement.spacedBy(AbkSpacing.Xs),
    ) {
        AbkCheckbox(
            state = if (included) ToggleableState.On else ToggleableState.Off,
            onClick = { onToggle(!included) },
            label = name,
            description = if (included) stageNames(stages.orEmpty(), stageLabels) else null,
        )
        child.description.takeIf { it.isNotBlank() }?.let { description ->
            if (expanded) {
                AbkText(
                    description,
                    Modifier.padding(start = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = AbkTheme.colors.inkMuted,
                )
            } else {
                OneLineText(description, AbkTheme.colors.inkMuted, Modifier.padding(start = 4.dp))
            }
        }
        // Stage toggles and the address belong to one child; each state is one switch instead of
        // a wrap of pills that reads like part of the description.
        if (expanded && included) {
            child.repoUrl.takeIf { it.isNotBlank() }?.let { url ->
                AbkText(url, Modifier.padding(start = 4.dp), style = MaterialTheme.typography.bodySmall, color = AbkTheme.colors.inkFaint)
            }
            child.supportedStages.forEach { stage ->
                AbkSwitch(
                    checked = stage in stages.orEmpty(),
                    onCheckedChange = { checked -> onStageToggle(stage, checked) },
                    label = stageName(stage, stageLabels),
                    enabled = stage in stages.orEmpty() || stages.orEmpty().isNotEmpty(),
                )
            }
        }
        AbkText(
            stringResource(if (expanded) R.string.build_module_row_collapse_short else R.string.build_module_row_details),
            Modifier.defaultMinSize(minHeight = 48.dp)
                .padding(start = 4.dp)
                .clickable(role = Role.Button, onClick = onExpand),
            style = MaterialTheme.typography.labelMedium,
            color = AbkTheme.colors.accent.color,
        )
    }
}
