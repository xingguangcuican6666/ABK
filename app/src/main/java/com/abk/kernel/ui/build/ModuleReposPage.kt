package com.abk.kernel.ui.build

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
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
import com.abk.kernel.logic.patchModuleEntries
import com.abk.kernel.logic.patchModuleRepoUrl
import com.abk.kernel.ui.common.AbkPage
import com.abk.kernel.ui.common.MutedText
import com.abk.kernel.ui.common.PageGutter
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
import kotlinx.coroutines.launch

/**
 * 模块仓库：中央仓库的模块目录、补丁顺序、外部模块与模块集。
 *
 * 沿用原有模块仓库页的结构：顶栏一个齿轮进"管理仓库"子页，正文先是搜索 + 模块卡片，
 * 然后才是当前配置。卡片上的"加入"点开注入阶段对话框（模块集则是逐个子模块挑），
 * 已加入的模块在下面的"外部模块"里以图标编辑阶段、以垃圾桶移除。
 */
@Composable
fun ModuleReposPage(
    vm: MainViewModel,
    state: MainUiState,
    currentPatchModules: String,
    onBack: () -> Unit,
    onPatchModulesChange: (String) -> Unit,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()

    var showRepositorySettings by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }

    // Catalogue pickers. A module picks its injection stages before it is added; a module set
    // opens the same way and asks for its children instead.
    var pendingModule by remember { mutableStateOf<ModuleCatalogItem?>(null) }
    var pendingStageSelections by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var pendingSetMetadata by remember { mutableStateOf<ExternalModuleMetadata?>(null) }
    var pendingSetChildren by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var pendingSetStages by remember { mutableStateOf<Map<String, List<String>>>(emptyMap()) }
    // A module set opened from the configuration is being edited, not added: its confirm label
    // is Save and its current children start ticked.
    var editingSetUrl by remember { mutableStateOf<String?>(null) }

    // Editing an entry already in the configuration reopens the same dialog rather than a second
    // one: stage edits, module-set child edits and catalogue adds all land in `custom_external_modules`.
    val editingModuleStages = remember(mutableStateOf<CustomExternalModule?>(null))
    var editingGroup by editingModuleStages

    fun toastAdded() {
        Toast.makeText(context, context.getString(R.string.module_repo_added_to_build), Toast.LENGTH_SHORT).show()
    }

    fun closePickers() {
        pendingModule = null
        pendingStageSelections = emptyList()
        pendingSetMetadata = null
        pendingSetChildren = emptyList()
        pendingSetStages = emptyMap()
        editingSetUrl = null
    }

    fun openModuleSet(module: ModuleCatalogItem, preset: Map<String, List<String>>? = null) {
        val setUrl = module.repoUrl
        scope.launch {
            val metadata = vm.checkCustomExternalModuleMetadata(setUrl)
            if (metadata == null) {
                val error = vm.uiState.value.customExternalModuleError
                    ?: context.getString(R.string.build_module_set_load_failed, setUrl)
                Toast.makeText(context, error, Toast.LENGTH_SHORT).show()
                return@launch
            }
            pendingModule = module
            pendingSetMetadata = metadata
            val presetChildren = preset?.keys
            pendingSetChildren = metadata.children
                .map { it.id }
                .filter { presetChildren == null || it in presetChildren }
            pendingSetStages = metadata.children.associate { child ->
                child.id to (preset?.get(child.id) ?: child.defaultStages())
            }
        }
    }

    val mergedModules = remember(state.buildModuleRepositories) { mergeBuildCatalogModules(state.buildModuleRepositories) }
    val filteredModules = remember(mergedModules, searchQuery) {
        val query = searchQuery.trim()
        if (query.isBlank()) mergedModules else mergedModules.filter { it.matchesQuery(query) }
    }
    val catalogueByUrl = remember(mergedModules) {
        mergedModules.associateBy { it.module.repoUrl.trim().lowercase() }
    }
    val moduleNameByUrl = remember(mergedModules) {
        mergedModules.associate { it.module.repoUrl.trim().lowercase() to it.module.name.ifBlank { it.module.repoUrl } }
    }
    val chosenStagesByUrl = remember(state.buildConfig.customExternalModules) {
        state.buildConfig.customExternalModules
            .filter { CustomExternalModuleEntryKind.normalize(it.entryKind) == CustomExternalModuleEntryKind.MODULE }
            .groupBy { it.url.trim().lowercase() }
            .mapValues { (_, entries) -> entries.map { CustomExternalModuleStage.normalize(it.stage) }.toSet() }
    }
    val chosenSetSizeByUrl = remember(state.buildConfig.customExternalModules) {
        state.buildConfig.customExternalModules
            .filter { CustomExternalModuleEntryKind.normalize(it.entryKind) == CustomExternalModuleEntryKind.MODULE_SET_CHILD }
            .groupBy { it.groupRepoUrl.trim().lowercase() }
            .mapValues { (_, entries) -> entries.map { it.childId }.distinct().size }
    }
    val initialRefreshing = state.refreshingBuildModuleRepositoryIds.isNotEmpty() ||
        state.validatingCustomExternalModule

    // --- 加入目录模块：先选阶段 ---------------------------------------------------------------
    pendingModule?.let { module ->
        val metadata = pendingSetMetadata
        if (metadata != null) {
            ModuleSetPickerDialog(
                title = if (editingSetUrl != null) {
                    stringResource(R.string.build_edit_module_set)
                } else {
                    stringResource(R.string.module_repo_select_stage)
                },
                name = module.name.ifBlank { metadata.name }.ifBlank { module.repoUrl },
                description = module.description.ifBlank { metadata.description },
                metadata = metadata,
                selectedChildren = pendingSetChildren,
                stageSelections = pendingSetStages,
                confirmLabel = if (editingSetUrl != null) {
                    stringResource(R.string.build_save)
                } else {
                    stringResource(R.string.module_repo_add_selected)
                },
                onToggleChild = { childId, included ->
                    pendingSetChildren = if (included) {
                        (pendingSetChildren + childId).distinct()
                    } else {
                        pendingSetChildren - childId
                    }
                },
                onToggleStage = { childId, stage, on ->
                    val current = pendingSetStages[childId].orEmpty()
                    val next = if (on) (current + stage).distinct() else current - stage
                    pendingSetStages = if (next.isEmpty()) pendingSetStages - childId else pendingSetStages + (childId to next)
                },
                onConfirm = {
                    val selections = metadata.children
                        .filter { it.id in pendingSetChildren }
                        .map { child -> child to pendingSetStages[child.id].orEmpty() }
                        .filter { (_, stages) -> stages.isNotEmpty() }
                    vm.replaceModuleSetSelection(module.repoUrl, metadata, selections)
                    val edited = editingSetUrl != null
                    closePickers()
                    if (!edited) toastAdded()
                },
                onDismiss = ::closePickers,
            )
        } else {
            val supported = module.supportedStages.map { CustomExternalModuleStage.normalize(it) }.distinct()
            val recommended = module.recommendedStages
                .map { CustomExternalModuleStage.normalize(it) }
                .filter { it in supported }
                .toSet()
            val alreadyAdded = chosenStagesByUrl[module.repoUrl.trim().lowercase()].orEmpty()
            StageChecklistDialog(
                title = stringResource(R.string.module_repo_select_stage),
                name = module.name.ifBlank { module.repoUrl },
                detail = listOfNotNull(
                    module.version.takeIf { it.isNotBlank() }?.let { stringResource(R.string.module_repo_version, it) },
                    module.description.takeIf { it.isNotBlank() },
                ).joinToString("\n"),
                stages = supported,
                selected = pendingStageSelections.filter { it in supported && it !in alreadyAdded },
                recommended = recommended,
                added = alreadyAdded,
                confirmLabel = stringResource(R.string.module_repo_add_selected),
                onToggle = { stage, on ->
                    pendingStageSelections = if (on) {
                        (pendingStageSelections + stage).distinct()
                    } else {
                        pendingStageSelections - stage
                    }
                },
                onConfirm = {
                    pendingStageSelections
                        .filter { it in supported && it !in alreadyAdded }
                        .forEach { stage -> vm.addModuleFromCatalog(module, stage) }
                    closePickers()
                    toastAdded()
                },
                onAllStages = {
                    supported
                        .filterNot { it in alreadyAdded }
                        .forEach { stage -> vm.addModuleFromCatalog(module, stage) }
                    closePickers()
                    toastAdded()
                },
                onDismiss = ::closePickers,
            )
        }
    }

    // --- 编辑已加入的模块 / 模块集 --------------------------------------------------------------
    editingGroup?.let { group ->
        if (CustomExternalModuleEntryKind.normalize(group.entryKind) == CustomExternalModuleEntryKind.MODULE_SET_CHILD) {
            val groupUrl = group.groupRepoUrl.trim().ifBlank { group.url }
            val preset = state.buildConfig.customExternalModules
                .filter {
                    CustomExternalModuleEntryKind.normalize(it.entryKind) == CustomExternalModuleEntryKind.MODULE_SET_CHILD &&
                        it.groupRepoUrl.equals(groupUrl, ignoreCase = true)
                }
                .groupBy { it.childId }
                .mapValues { (_, entries) -> entries.map { CustomExternalModuleStage.normalize(it.stage) }.distinct() }
            val catalogue = catalogueByUrl[groupUrl.lowercase()]?.module
            LaunchedEffect(groupUrl) {
                editingGroup = null
                editingSetUrl = groupUrl
                openModuleSet(
                    catalogue ?: ModuleCatalogItem(
                        repoUrl = groupUrl,
                        kind = ModuleCatalogItemKind.MODULE_SET,
                        name = group.groupName,
                    ),
                    preset,
                )
            }
        } else {
            val stages = state.buildConfig.customExternalModules
                .filter {
                    CustomExternalModuleEntryKind.normalize(it.entryKind) == CustomExternalModuleEntryKind.MODULE &&
                        it.url.equals(group.url, ignoreCase = true)
                }
                .map { CustomExternalModuleStage.normalize(it.stage) }
                .distinct()
            var selected by remember(group.url) { mutableStateOf(stages) }
            StageChecklistDialog(
                title = stringResource(R.string.build_edit_injection_stage),
                name = moduleNameByUrl[group.url.trim().lowercase()].orEmpty().ifBlank { group.url },
                detail = group.url,
                stages = CustomExternalModuleStage.options,
                selected = selected,
                recommended = emptySet(),
                added = emptySet(),
                confirmLabel = if (selected.isEmpty()) {
                    stringResource(R.string.build_remove_module)
                } else {
                    stringResource(R.string.build_save)
                },
                onToggle = { stage, on ->
                    selected = if (on) (selected + stage).distinct() else selected - stage
                },
                onConfirm = {
                    vm.setCustomExternalModuleStages(group.url, selected)
                    editingGroup = null
                },
                onAllStages = {
                    selected = CustomExternalModuleStage.options
                },
                onDismiss = { editingGroup = null },
            )
        }
    }

    if (showRepositorySettings) {
        RepositorySettingsPage(
            state = state,
            onBack = { showRepositorySettings = false },
            onAdd = { url -> vm.addBuildModuleRepository(url) },
            onRefreshAll = { vm.refreshAllBuildModuleRepositories() },
            onRefresh = { id -> vm.refreshBuildModuleRepository(id) },
            onDelete = { id -> vm.deleteBuildModuleRepository(id) },
        )
        return
    }

    AbkPage(
        title = stringResource(R.string.build_module_repos_title),
        description = stringResource(R.string.build_module_repos_desc),
        onBack = onBack,
        topBarActions = {
            AbkIconButton(
                icon = AbkIcons.Settings,
                contentDescription = stringResource(R.string.build_module_repos_manage),
                onClick = { showRepositorySettings = true },
                size = AbkSize.Small,
            )
        },
    ) {
        PageSection {
            AbkTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = stringResource(R.string.build_module_repos_search),
            )
            when {
                state.buildModuleRepositories.isEmpty() -> AbkEmptyState(
                    modifier = Modifier.fillMaxWidth(),
                    title = stringResource(R.string.build_module_repos_empty_title),
                    description = stringResource(R.string.build_module_repos_empty),
                    icon = AbkIcons.Modules,
                    actions = {
                        AbkButton(
                            onClick = { showRepositorySettings = true },
                            style = AbkButtonStyle.Soft,
                            size = AbkSize.Small,
                        ) { AbkText(stringResource(R.string.build_module_repos_manage)) }
                    },
                )
                initialRefreshing && mergedModules.isEmpty() -> AbkCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AbkSpacing.Sm),
                    ) {
                        AbkSpinner(size = AbkSize.Small)
                        MutedText(stringResource(R.string.module_repo_building_list))
                    }
                }
                filteredModules.isEmpty() -> AbkEmptyState(
                    modifier = Modifier.fillMaxWidth(),
                    title = stringResource(R.string.module_repo_no_matching),
                    description = if (mergedModules.isEmpty()) {
                        stringResource(R.string.module_repo_refresh_hint)
                    } else {
                        stringResource(R.string.build_module_repos_search_empty)
                    },
                    icon = AbkIcons.Search,
                )
                else -> PageSection {
                    MutedText(stringResource(R.string.build_module_repos_modules, mergedModules.size))
                    AbkList {
                        filteredModules.forEachIndexed { index, merged ->
                            if (index > 0) AbkDivider()
                            CatalogModuleRow(
                                merged = merged,
                                chosenStages = chosenStagesByUrl[merged.module.repoUrl.trim().lowercase()].orEmpty(),
                                chosenSetSize = chosenSetSizeByUrl[merged.module.repoUrl.trim().lowercase()] ?: 0,
                                onAdd = {
                                    pendingModule = merged.module
                                    pendingStageSelections = merged.module.recommendedStages
                                        .map { CustomExternalModuleStage.normalize(it) }
                                        .filter { it in merged.module.supportedStages.map { s -> CustomExternalModuleStage.normalize(s) } }
                                        .ifEmpty { listOf(CustomExternalModuleStage.normalize(merged.module.defaultStage)) }
                                },
                                onOpenModuleSet = { openModuleSet(merged.module) },
                                onOpenRepository = {
                                    val url = merged.module.homepage.ifBlank { merged.module.repoUrl }
                                    runCatching { uriHandler.openUri(url) }.onFailure {
                                        Toast.makeText(context, context.getString(R.string.module_repo_open_failed), Toast.LENGTH_SHORT).show()
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }

        PatchOrderSection(
            currentPatchModules = currentPatchModules,
            moduleNameByUrl = moduleNameByUrl,
            onPatchModulesChange = onPatchModulesChange,
        )

        ChosenModulesSection(
            modules = state.buildConfig.customExternalModules,
            moduleNameByUrl = moduleNameByUrl,
            onEditModule = { editingGroup = it },
            onEditModuleSet = { editingGroup = it },
            onRemoveModule = { url, stages ->
                stages.forEach { stage -> vm.removeCustomExternalModule(url, stage) }
            },
            onRemoveModuleSet = { groupUrl -> vm.removeModuleSetSelection(groupUrl) },
        )
    }
}

// --- 目录模块 -------------------------------------------------------------------------------

private data class MergedCatalogModule(val module: ModuleCatalogItem, val sources: List<String>)

private data class EditedModuleGroup(
    val url: String,
    val entryKind: String,
    val groupRepoUrl: String = "",
    val groupName: String = "",
)

private fun mergeBuildCatalogModules(repositories: List<ModuleCatalogRepository>): List<MergedCatalogModule> =
    repositories
        .flatMap { repository ->
            repository.modules.map { module -> repository.name.ifBlank { repository.url } to module }
        }
        .groupBy { (_, module) -> module.repoUrl.trim().lowercase() }
        .values
        .map { entries -> MergedCatalogModule(entries.first().second, entries.map { it.first }.distinct()) }
        .sortedBy { it.module.name.ifBlank { it.module.repoUrl }.lowercase() }

private fun MergedCatalogModule.matchesQuery(query: String): Boolean =
    listOf(
        module.name,
        module.version,
        module.description,
        module.repoUrl,
        module.author,
        module.homepage,
        sources.joinToString(" "),
    ).any { it.contains(query, ignoreCase = true) }

/** `https://github.com/owner/repo(.git)` → `repo`, the short label a card shows for its source. */
internal fun String.repoName(): String =
    trim().trimEnd('/').removeSuffix(".git").substringAfterLast('/').ifBlank { this }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CatalogModuleRow(
    merged: MergedCatalogModule,
    chosenStages: Set<String>,
    chosenSetSize: Int,
    onAdd: () -> Unit,
    onOpenModuleSet: () -> Unit,
    onOpenRepository: () -> Unit,
) {
    val module = merged.module
    val isModuleSet = ModuleCatalogItemKind.normalize(module.kind) == ModuleCatalogItemKind.MODULE_SET
    val supported = module.supportedStages.map { CustomExternalModuleStage.normalize(it) }.distinct()
    val allAdded = supported.isNotEmpty() && supported.all { it in chosenStages }
    val meta = listOfNotNull(
        module.version.takeIf { it.isNotBlank() }?.let { "v$it" },
        module.author.takeIf { it.isNotBlank() },
    ).joinToString(" · ")

    Column(
        Modifier.fillMaxWidth().padding(horizontal = PageGutter, vertical = AbkSpacing.Md),
        verticalArrangement = Arrangement.spacedBy(AbkSpacing.Sm),
    ) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(AbkSpacing.Sm)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    module.name.ifBlank { module.repoUrl.repoName() },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (meta.isNotBlank()) {
                    AbkText(meta, style = MaterialTheme.typography.bodySmall, color = AbkTheme.colors.inkMuted)
                }
            }
            if (merged.sources.size > 1) {
                AbkBadge(stringResource(R.string.module_repo_source_count, merged.sources.size), tone = AbkTone.Neutral, dot = false)
            }
        }
        if (module.description.isNotBlank()) {
            Text(
                module.description,
                style = MaterialTheme.typography.bodySmall,
                color = AbkTheme.colors.inkMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(AbkSpacing.Xs),
            verticalArrangement = Arrangement.spacedBy(AbkSpacing.Xs),
        ) {
            ModuleTag(module.repoUrl.repoName())
            supported.take(2).forEach { stage -> ModuleTag(stageText(stage), secondary = true) }
            if (allAdded) ModuleTag(stringResource(R.string.module_repo_joined), secondary = true)
            if (isModuleSet && chosenSetSize > 0) {
                ModuleTag(stringResource(R.string.build_module_set_selected, chosenSetSize), secondary = true)
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AbkSpacing.Xs, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AbkIconButton(
                icon = AbkIcons.Info,
                contentDescription = stringResource(R.string.module_repo_open_repo),
                onClick = onOpenRepository,
                size = AbkSize.Small,
            )
            if (isModuleSet) {
                AbkIconButton(
                    icon = AbkIcons.Forward,
                    contentDescription = stringResource(R.string.module_repo_add_to_build),
                    onClick = onOpenModuleSet,
                    size = AbkSize.Small,
                )
            } else {
                AbkIconButton(
                    icon = if (allAdded) AbkIcons.Check else AbkIcons.Plus,
                    contentDescription = if (allAdded) {
                        stringResource(R.string.module_repo_joined)
                    } else {
                        stringResource(R.string.module_repo_add_to_build)
                    },
                    onClick = onAdd,
                    enabled = !allAdded,
                    size = AbkSize.Small,
                )
            }
        }
    }
}

/** One non-interactive tag inside a card, so its 48dp target does not apply. */
@Composable
private fun ModuleTag(label: String, secondary: Boolean = false) {
    val tone = if (secondary) AbkTone.Neutral else AbkTone.Accent
    val colors = AbkTheme.colors.status(tone)
    AbkText(
        label,
        Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        style = MaterialTheme.typography.labelSmall,
        color = if (secondary) AbkTheme.colors.inkMuted else colors.color,
    )
}

// --- 阶段对话框 -----------------------------------------------------------------------------

/**
 * The stage checklist shared by "add from catalogue" and "edit an added module".
 *
 * [added] stages are shown checked and disabled: they are already in the configuration, and the
 * row below is where they get removed. [onAllStages] is omitted for edits, where it would mean
 * the same thing as ticking every box.
 */
@Composable
private fun StageChecklistDialog(
    title: String,
    name: String,
    detail: String,
    stages: List<String>,
    selected: List<String>,
    recommended: Set<String>,
    added: Set<String>,
    confirmLabel: String,
    onToggle: (String, Boolean) -> Unit,
    onConfirm: () -> Unit,
    onAllStages: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val pickable = stages.filterNot { it in added }
    AbkDialog(
        title = title,
        onDismissRequest = onDismiss,
        actions = {
            if (onAllStages != null) {
                AbkButton(
                    onClick = onAllStages,
                    style = AbkButtonStyle.Ghost,
                    size = AbkSize.Small,
                    enabled = pickable.isNotEmpty(),
                ) { AbkText(stringResource(R.string.module_repo_all_stages)) }
            }
            AbkButton(onClick = onDismiss, size = AbkSize.Small) { AbkText(stringResource(R.string.cancel)) }
            AbkButton(
                onClick = onConfirm,
                style = AbkButtonStyle.Primary,
                size = AbkSize.Small,
                enabled = onAllStages == null || pickable.any { it in selected },
            ) { AbkText(confirmLabel) }
        },
    ) {
        AbkText(name, style = MaterialTheme.typography.titleMedium, color = AbkTheme.colors.ink)
        if (detail.isNotBlank()) {
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = AbkTheme.colors.inkMuted,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
        stages.forEach { stage ->
            val already = stage in added
            AbkCheckbox(
                state = if (already || stage in selected) ToggleableState.On else ToggleableState.Off,
                onClick = { onToggle(stage, stage !in selected) },
                label = buildString {
                    append(stageText(stage))
                    if (stage in recommended) append(stringResource(R.string.module_repo_recommended))
                    if (already) append(stringResource(R.string.module_repo_added_suffix))
                },
                enabled = !already,
            )
        }
    }
}

@Composable
private fun ModuleSetPickerDialog(
    title: String,
    name: String,
    description: String,
    metadata: ExternalModuleMetadata,
    selectedChildren: List<String>,
    stageSelections: Map<String, List<String>>,
    confirmLabel: String,
    onToggleChild: (String, Boolean) -> Unit,
    onToggleStage: (String, String, Boolean) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AbkDialog(
        title = title,
        onDismissRequest = onDismiss,
        actions = {
            AbkButton(onClick = onDismiss, size = AbkSize.Small) { AbkText(stringResource(R.string.cancel)) }
            AbkButton(
                onClick = onConfirm,
                style = AbkButtonStyle.Primary,
                size = AbkSize.Small,
                enabled = selectedChildren.any { childId -> stageSelections[childId].orEmpty().isNotEmpty() },
            ) { AbkText(confirmLabel) }
        },
    ) {
        AbkText(name, style = MaterialTheme.typography.titleMedium, color = AbkTheme.colors.ink)
        if (description.isNotBlank()) {
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = AbkTheme.colors.inkMuted,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        metadata.children.forEach { child ->
            val included = child.id in selectedChildren
            val stages = stageSelections[child.id].orEmpty()
            Column(verticalArrangement = Arrangement.spacedBy(AbkSpacing.Xs)) {
                AbkCheckbox(
                    state = if (included) ToggleableState.On else ToggleableState.Off,
                    onClick = { onToggleChild(child.id, !included) },
                    label = child.name.ifBlank { child.repoUrl.repoName() },
                    description = child.description.takeIf { it.isNotBlank() },
                )
                if (included) {
                    child.supportedStages.forEach { stage ->
                        val normalized = CustomExternalModuleStage.normalize(stage)
                        AbkSwitch(
                            checked = normalized in stages,
                            onCheckedChange = { on -> onToggleStage(child.id, normalized, on) },
                            label = stageText(normalized),
                            enabled = normalized in stages || stages.isNotEmpty(),
                            size = AbkSize.Small,
                        )
                    }
                }
            }
        }
    }
}

private fun ModuleSetChildMetadata.defaultStages(): List<String> {
    val supported = supportedStages.map { CustomExternalModuleStage.normalize(it) }
    return recommendedStages
        .map { CustomExternalModuleStage.normalize(it) }
        .filter { it in supported }
        .ifEmpty { listOf(CustomExternalModuleStage.normalize(defaultStage)) }
}

// --- 补丁顺序 -------------------------------------------------------------------------------

/**
 * `patch_modules` 的顺序：这一页唯一"顺序有意义"的列表，序号单独成列，箭头移动一位。
 */
@Composable
private fun PatchOrderSection(
    currentPatchModules: String,
    moduleNameByUrl: Map<String, String>,
    onPatchModulesChange: (String) -> Unit,
) {
    val entries = patchModuleEntries(currentPatchModules)
    PageSection(title = stringResource(R.string.build_module_patch_section)) {
        if (entries.isEmpty()) {
            AbkCard { MutedText(stringResource(R.string.build_module_patch_empty)) }
        } else {
            AbkList {
                entries.forEachIndexed { index, entry ->
                    if (index > 0) AbkDivider()
                    val name = moduleNameByUrl[patchModuleRepoUrl(entry).lowercase()].orEmpty().ifBlank { entry }
                    AbkListItem(
                        title = name,
                        description = entry,
                        leading = {
                            AbkText(
                                "${index + 1}",
                                style = MaterialTheme.typography.labelMedium,
                                color = AbkTheme.colors.inkFaint,
                            )
                        },
                        trailing = {
                            AbkIconButton(
                                icon = AbkIcons.ArrowUp,
                                contentDescription = stringResource(R.string.build_module_repos_move_up, name),
                                onClick = { onPatchModulesChange(moveEntry(currentPatchModules, index, -1)) },
                                enabled = index > 0,
                                size = AbkSize.Small,
                            )
                            AbkIconButton(
                                icon = AbkIcons.ArrowDown,
                                contentDescription = stringResource(R.string.build_module_repos_move_down, name),
                                onClick = { onPatchModulesChange(moveEntry(currentPatchModules, index, 1)) },
                                enabled = index < entries.lastIndex,
                                size = AbkSize.Small,
                            )
                            AbkIconButton(
                                icon = AbkIcons.Trash,
                                contentDescription = stringResource(R.string.build_module_repos_remove, name),
                                onClick = { onPatchModulesChange(removeEntry(currentPatchModules, index)) },
                                size = AbkSize.Small,
                            )
                        },
                    )
                }
            }
        }
    }
}

private fun moveEntry(current: String, index: Int, delta: Int): String {
    val entries = patchModuleEntries(current).toMutableList()
    val to = (index + delta).coerceIn(0, entries.lastIndex)
    if (to == index) return current
    val entry = entries.removeAt(index)
    entries.add(to, entry)
    return entries.joinToString("|")
}

private fun removeEntry(current: String, index: Int): String =
    patchModuleEntries(current).filterIndexed { i, _ -> i != index }.joinToString("|")

// --- 已加入的外部模块 -----------------------------------------------------------------------

@Composable
private fun ChosenModulesSection(
    modules: List<CustomExternalModule>,
    moduleNameByUrl: Map<String, String>,
    onEditModule: (EditedModuleGroup) -> Unit,
    onEditModuleSet: (EditedModuleGroup) -> Unit,
    onRemoveModule: (String, List<String>) -> Unit,
    onRemoveModuleSet: (String) -> Unit,
) {
    val plain = modules
        .filter { CustomExternalModuleEntryKind.normalize(it.entryKind) == CustomExternalModuleEntryKind.MODULE }
        .groupBy { it.url.trim().lowercase() }
    val sets = modules
        .filter { CustomExternalModuleEntryKind.normalize(it.entryKind) == CustomExternalModuleEntryKind.MODULE_SET_CHILD }
        .groupBy { it.groupRepoUrl.trim().lowercase() }
    val stageLabels = rememberStageLabels()

    PageSection(title = stringResource(R.string.build_module_external_section)) {
        if (plain.isEmpty() && sets.isEmpty()) {
            AbkCard { MutedText(stringResource(R.string.build_module_external_empty)) }
            return@PageSection
        }
        AbkList {
            var first = true
            plain.forEach { (key, entries) ->
                if (!first) AbkDivider()
                first = false
                val url = entries.first().url
                val stages = entries.map { CustomExternalModuleStage.normalize(it.stage) }.distinct()
                val name = entries.first().childName.ifBlank {
                    moduleNameByUrl[key].orEmpty().ifBlank { url.repoName() }
                }
                AbkListItem(
                    title = name,
                    description = listOfNotNull(
                        stageNames(stages, stageLabels),
                        entries.first().childName.takeIf { it.isNotBlank() }?.let {
                            stringResource(R.string.build_source_list, url.repoName())
                        },
                    ).joinToString(" · "),
                    leading = { AbkBadge(stringResource(R.string.build_module_repos_module), tone = AbkTone.Accent, dot = false) },
                    trailing = {
                        AbkIconButton(
                            icon = AbkIcons.Edit,
                            contentDescription = stringResource(R.string.build_module_row_edit, name),
                            onClick = {
                                onEditModule(EditedModuleGroup(url = url, entryKind = CustomExternalModuleEntryKind.MODULE))
                            },
                            size = AbkSize.Small,
                        )
                        AbkIconButton(
                            icon = AbkIcons.Trash,
                            contentDescription = stringResource(R.string.build_module_repos_remove, name),
                            onClick = { onRemoveModule(url, stages) },
                            size = AbkSize.Small,
                        )
                    },
                )
            }
            sets.forEach { (groupKey, children) ->
                if (!first) AbkDivider()
                first = false
                val groupUrl = children.first().groupRepoUrl.trim().ifBlank { groupKey }
                val groupName = children.first().groupName.trim()
                    .ifBlank { moduleNameByUrl[groupKey].orEmpty() }
                    .ifBlank { groupUrl.repoName() }
                AbkListItem(
                    title = groupName,
                    description = stringResource(
                        R.string.build_module_set_selected,
                        children.map { it.childId }.distinct().size,
                    ),
                    leading = { AbkBadge(stringResource(R.string.build_module_repos_module_set), tone = AbkTone.Neutral, dot = false) },
                    trailing = {
                        AbkIconButton(
                            icon = AbkIcons.Edit,
                            contentDescription = stringResource(R.string.build_module_row_edit, groupName),
                            onClick = {
                                onEditModuleSet(
                                    EditedModuleGroup(
                                        url = groupUrl,
                                        entryKind = CustomExternalModuleEntryKind.MODULE_SET_CHILD,
                                        groupRepoUrl = groupUrl,
                                        groupName = groupName,
                                    ),
                                )
                            },
                            size = AbkSize.Small,
                        )
                        AbkIconButton(
                            icon = AbkIcons.Trash,
                            contentDescription = stringResource(R.string.build_module_repos_remove, groupName),
                            onClick = { onRemoveModuleSet(groupUrl) },
                            size = AbkSize.Small,
                        )
                    },
                )
            }
        }
    }
}

// --- 管理仓库子页 ---------------------------------------------------------------------------

@Composable
private fun RepositorySettingsPage(
    state: MainUiState,
    onBack: () -> Unit,
    onAdd: (String) -> Unit,
    onRefreshAll: () -> Unit,
    onRefresh: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    var url by rememberSaveable { mutableStateOf("") }

    AbkPage(
        title = stringResource(R.string.build_module_repos_manage),
        description = stringResource(R.string.module_repo_delete_keep_modules),
        onBack = onBack,
    ) {
        PageSection(title = stringResource(R.string.build_module_repos_repositories)) {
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
                        },
                        style = AbkButtonStyle.Primary,
                        size = AbkSize.Small,
                        enabled = url.isNotBlank(),
                    ) { AbkText(stringResource(R.string.add)) }
                    AbkButton(
                        onClick = onRefreshAll,
                        style = AbkButtonStyle.Outline,
                        size = AbkSize.Small,
                        enabled = state.buildModuleRepositories.isNotEmpty(),
                    ) { AbkText(stringResource(R.string.refresh_all)) }
                }
            }
        }
        if (state.buildModuleRepositories.isEmpty()) {
            AbkEmptyState(
                modifier = Modifier.fillMaxWidth(),
                title = stringResource(R.string.build_module_repos_empty_title),
                description = stringResource(R.string.build_module_repos_empty),
                icon = AbkIcons.Modules,
            )
        } else {
            PageSection {
                AbkList {
                    state.buildModuleRepositories.forEachIndexed { index, repository ->
                        if (index > 0) AbkDivider()
                        RepositoryRow(
                            repository = repository,
                            refreshing = repository.id in state.refreshingBuildModuleRepositoryIds,
                            onRefresh = { onRefresh(repository.id) },
                            onDelete = { onDelete(repository.id) },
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
    onRefresh: () -> Unit,
    onDelete: () -> Unit,
) {
    val name = repository.name.ifBlank { repository.url }
    var confirmingDelete by rememberSaveable(repository.id) { mutableStateOf(false) }
    AbkListItem(
        title = name,
        description = repositorySummary(repository),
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
            AbkIconButton(
                icon = AbkIcons.Trash,
                contentDescription = stringResource(R.string.build_module_repos_delete),
                onClick = { confirmingDelete = true },
                size = AbkSize.Small,
            )
        },
    )
    if (confirmingDelete) {
        AbkDialog(
            title = stringResource(R.string.build_module_repos_delete),
            onDismissRequest = { confirmingDelete = false },
            actions = {
                AbkButton(onClick = { confirmingDelete = false }, size = AbkSize.Small) {
                    AbkText(stringResource(R.string.cancel))
                }
                AbkButton(
                    onClick = {
                        confirmingDelete = false
                        onDelete()
                    },
                    style = AbkButtonStyle.Danger,
                    size = AbkSize.Small,
                ) { AbkText(stringResource(R.string.delete)) }
            },
        ) {
            AbkText(stringResource(R.string.build_module_repos_delete_confirm, name))
        }
    }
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

// --- 共用小件 -------------------------------------------------------------------------------

/**
 * Stage labels are resolved once, in composable scope, and passed down as a map: rows build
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

/** Stage label for a composable context that has no label map (card tags, dialog checkboxes). */
@Composable
private fun stageText(stage: String): String =
    when (CustomExternalModuleStage.normalize(stage)) {
        CustomExternalModuleStage.BEFORE_BUILD -> stringResource(R.string.build_module_stage_before_build)
        else -> stringResource(R.string.build_module_stage_after_patch)
    }
