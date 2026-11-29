package com.abk.kernel.ui.flash

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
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
import com.abk.kernel.data.model.ArtifactCategory
import com.abk.kernel.data.model.PrebuiltGkiRelease
import com.abk.kernel.data.model.WorkflowRun
import com.abk.kernel.logic.WorkflowArtifactGroup
import com.abk.kernel.logic.buildWorkflowGroups
import com.abk.kernel.logic.isActiveFlashRun
import com.abk.kernel.logic.limitWorkflowGroupsForDisplay
import com.abk.kernel.logic.shouldAppearInWorkflowList
import com.abk.kernel.ui.common.AbkPage
import com.abk.kernel.ui.common.MutedText
import com.abk.kernel.ui.common.PageSection
import com.abk.kernel.ui.common.StatusBadge
import com.abk.kernel.ui.common.formatRunTimestamp
import com.abk.kernel.utils.DownloadUtils
import com.abk.kernel.viewmodel.MainUiState
import com.abk.kernel.viewmodel.MainViewModel
import com.abk.kernel.viewmodel.PrebuiltGkiAssetTarget
import com.abk.kernel.viewmodel.groupPrebuiltGkiAssets
import com.abk.kernel.viewmodel.prebuiltGkiAssetVariant
import io.github.xingguangcuican6666.abk.ui.components.AbkBadge
import io.github.xingguangcuican6666.abk.ui.components.AbkCard
import io.github.xingguangcuican6666.abk.ui.components.AbkDivider
import io.github.xingguangcuican6666.abk.ui.components.AbkEmptyState
import io.github.xingguangcuican6666.abk.ui.components.AbkHeading
import io.github.xingguangcuican6666.abk.ui.components.AbkIconButton
import io.github.xingguangcuican6666.abk.ui.components.AbkLinearProgress
import io.github.xingguangcuican6666.abk.ui.components.AbkList
import io.github.xingguangcuican6666.abk.ui.components.AbkListItem
import io.github.xingguangcuican6666.abk.ui.components.AbkSize
import io.github.xingguangcuican6666.abk.ui.components.AbkTabItem
import io.github.xingguangcuican6666.abk.ui.components.AbkTabs
import io.github.xingguangcuican6666.abk.ui.components.AbkText
import io.github.xingguangcuican6666.abk.ui.icons.AbkIcon
import io.github.xingguangcuican6666.abk.ui.icons.AbkIcons
import io.github.xingguangcuican6666.abk.ui.theme.AbkSpacing
import io.github.xingguangcuican6666.abk.ui.theme.AbkTheme
import io.github.xingguangcuican6666.abk.ui.theme.AbkTone

private const val TAB_RUNS = "runs"
private const val TAB_PREBUILT = "prebuilt"

/** How many on-screen runs a manual refresh re-queries; older groups reload when opened. */
private const val MAX_REFRESHED_GROUPS = 8

/**
 * 刷写：按工作流归组的构建产物，以及预编译 GKI 下载。
 *
 * A run opens its own detail page ([FlashRunDetail]); the flat "downloaded files" list is
 * gone because a file only means something in the run that produced it.
 */
@Composable
fun FlashDestination(
    vm: MainViewModel,
    state: MainUiState,
    onChildPageVisibleChange: (Boolean) -> Unit,
    tabRequest: String? = null,
    onTabRequestConsumed: () -> Unit = {},
    openRunRequest: Long? = null,
    onOpenRunRequestConsumed: () -> Unit = {},
) {
    LaunchedEffect(Unit) {
        onChildPageVisibleChange(false)
        vm.loadPrebuiltGkiReleases()
    }
    var tab by rememberSaveable { mutableStateOf(TAB_RUNS) }
    var expandedReleaseId by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedRunId by rememberSaveable { mutableStateOf<Long?>(null) }

    // "构建记录" on the overview lands on the workflow tab even when the page was last left on
    // prebuilt GKI; the request is one-shot, so a later visit keeps the tab the user picked.
    LaunchedEffect(tabRequest) {
        if (tabRequest != null) {
            tab = tabRequest
            onTabRequestConsumed()
        }
    }

    LaunchedEffect(openRunRequest) {
        if (openRunRequest != null) {
            tab = TAB_RUNS
            selectedRunId = openRunRequest
            onOpenRunRequestConsumed()
        }
    }
    LaunchedEffect(selectedRunId) { onChildPageVisibleChange(selectedRunId != null) }

    val run = selectedRunId?.let { id -> state.recentRuns.firstOrNull { it.id == id } }

    if (selectedRunId != null) {
        FlashRunDetail(
            vm = vm,
            state = state,
            runId = selectedRunId!!,
            run = run,
            onBack = { selectedRunId = null },
        )
        return
    }

    // A local file whose run has dropped out of the recent list still needs a readable title;
    // the blank title that used to sit here rendered as an untitled row.
    val unlinkedTitle = stringResource(R.string.flash_unlinked_workflow)
    val groups = remember(state.artifacts, state.downloadedArtifacts, state.recentRuns, unlinkedTitle) {
        val runsById = state.recentRuns.associateBy { it.id }
        val all = buildWorkflowGroups(
            remoteArtifacts = state.artifacts,
            downloadedArtifacts = state.downloadedArtifacts,
            unlinkedWorkflowTitle = unlinkedTitle,
            runs = runsById,
        )
        limitWorkflowGroupsForDisplay(
            all.filter { it.shouldAppearInWorkflowList(runsById[it.runId]) },
            runsById,
        )
    }

    AbkPage(
        title = stringResource(R.string.flash_title),
        description = stringResource(
            if (state.rootGranted) R.string.flash_artifact_center_desc else R.string.flash_file_center_desc
        ),
        topBarActions = {
            AbkIconButton(
                icon = AbkIcons.Refresh,
                contentDescription = stringResource(R.string.refresh),
                onClick = {
                    if (tab == TAB_RUNS) {
                        vm.loadRecentRuns(showRefreshIndicator = true, lightweight = false)
                        // Each visible run keeps its own artifact job, so refreshing walks the
                        // ones on screen instead of guessing a single run.
                        groups.take(MAX_REFRESHED_GROUPS).forEach { vm.loadArtifacts(it.runId, force = true) }
                    } else {
                        vm.loadPrebuiltGkiReleases(force = true)
                    }
                },
                enabled = !state.isRefreshingRecentRuns && !state.isLoadingPrebuiltGkiReleases,
                size = AbkSize.Small,
            )
        },
    ) {
        // The tab bar is the switcher, so the list it shows sits tight under it.
        PageSection {
            AbkTabs(
                items = listOf(
                    AbkTabItem(TAB_RUNS, stringResource(R.string.flash_tab_runs), groups.size),
                    AbkTabItem(TAB_PREBUILT, stringResource(R.string.flash_prebuilt_gki), state.prebuiltGkiReleases.size),
                ),
                selectedId = tab,
                onSelect = { tab = it },
            )

            when (tab) {
                TAB_PREBUILT -> PrebuiltSection(
                    state = state,
                    expandedReleaseId = expandedReleaseId,
                    onToggleRelease = { id, release ->
                        expandedReleaseId = if (expandedReleaseId == id) null else id
                        if (expandedReleaseId == id) vm.loadPrebuiltGkiAssets(release)
                    },
                    onDownload = { vm.downloadPrebuiltGki(it) },
                )
                else -> RunsSection(
                    groups = groups,
                    runs = state.recentRuns.associateBy { it.id },
                    onOpenRun = { selectedRunId = it },
                )
            }
        }

        if (state.activeDownloadTasks.isNotEmpty()) {
            AbkCard {
                AbkHeading(stringResource(R.string.flash_download_tasks_title))
                MutedText(stringResource(R.string.flash_download_tasks_desc))
                state.activeDownloadTasks.forEach { task ->
                    Column(verticalArrangement = Arrangement.spacedBy(AbkSpacing.Xs)) {
                        AbkText(task.name, style = MaterialTheme.typography.bodyMedium)
                        AbkLinearProgress(
                            progress = task.progress / 100f,
                            tone = AbkTone.Accent,
                            label = stringResource(R.string.flash_download_progress, task.progress),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RunsSection(
    groups: List<WorkflowArtifactGroup>,
    runs: Map<Long, WorkflowRun>,
    onOpenRun: (Long) -> Unit,
) {
    if (groups.isEmpty()) {
        AbkEmptyState(
            title = stringResource(R.string.flash_runs_empty_title),
            description = stringResource(R.string.flash_runs_empty_desc),
            icon = AbkIcons.Build,
        )
        return
    }
    MutedText(stringResource(R.string.flash_runs_desc))
    AbkList {
        groups.forEachIndexed { index, group ->
            if (index > 0) AbkDivider()
            WorkflowRunRow(group = group, run = runs[group.runId], onOpen = { onOpenRun(group.runId) })
        }
    }
}

@Composable
fun WorkflowRunRow(group: WorkflowArtifactGroup, run: WorkflowRun?, onOpen: () -> Unit) {
    // The workflow's own name ("Android 内核构建…") says what the row is; the commit title
    // stored as runTitle says where it came from, and is only a fallback.
    val workflowName = run?.name?.takeIf { it.isNotBlank() } ?: group.runTitle
    AbkListItem(
        title = if (group.runNumber > 0) "#${group.runNumber} · $workflowName" else workflowName,
        description = formatRunTimestamp(group.runCreatedAt),
        leading = {
            AbkIcon(
                imageVector = AbkIcons.Dot,
                contentDescription = null,
                tint = AbkTheme.colors.status(if (run?.isActiveFlashRun() == true) AbkTone.Accent else AbkTone.Success).color,
            )
        },
        trailing = {
            Row(horizontalArrangement = Arrangement.spacedBy(AbkSpacing.Xs), verticalAlignment = Alignment.CenterVertically) {
                group.categories.forEach { category ->
                    AbkBadge(categoryLabel(category), tone = AbkTone.Neutral, dot = false)
                }
                if (run?.isActiveFlashRun() == true) {
                    StatusBadge(AbkTone.Accent, stringResource(R.string.flash_run_active))
                } else {
                    AbkBadge(
                        text = "${group.local.size}/${group.remote.size}",
                        tone = AbkTone.Neutral,
                        dot = false,
                    )
                }
            }
        },
        onClick = onOpen,
    )
}

@Composable
private fun categoryLabel(category: ArtifactCategory): String = when (category) {
    ArtifactCategory.KERNEL -> stringResource(R.string.flash_category_kernel)
    ArtifactCategory.MANAGER -> stringResource(R.string.flash_category_manager)
    ArtifactCategory.MODULE -> stringResource(R.string.flash_category_module)
}

@Composable
private fun PrebuiltSection(
    state: MainUiState,
    expandedReleaseId: Long?,
    onToggleRelease: (Long, PrebuiltGkiRelease) -> Unit,
    onDownload: (com.abk.kernel.data.model.PrebuiltGkiAsset) -> Unit,
) {
    if (!state.prebuiltGkiEnabled) {
        AbkEmptyState(
            title = stringResource(R.string.flash_prebuilt_disabled_title),
            description = stringResource(R.string.flash_prebuilt_disabled_desc),
            icon = AbkIcons.Download,
        )
        return
    }
    if (state.prebuiltGkiReleases.isEmpty()) {
        AbkEmptyState(
            title = stringResource(R.string.flash_empty_prebuilt_title),
            description = stringResource(R.string.flash_empty_prebuilt_desc),
            icon = AbkIcons.Download,
        )
        return
    }
    MutedText(stringResource(R.string.flash_prebuilt_desc_bundle))
    Column(verticalArrangement = Arrangement.spacedBy(AbkSpacing.Md)) {
        state.prebuiltGkiReleases.forEach { release ->
            val expanded = expandedReleaseId == release.id
            AbkCard(onClick = { onToggleRelease(release.id, release) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AbkSpacing.Xs)) {
                        AbkText(release.name.ifBlank { release.tagName }, style = MaterialTheme.typography.titleMedium)
                        MutedText(release.publishedAt)
                        if (release.ksuVariant.isNotBlank()) {
                            MutedText(stringResource(R.string.flash_prebuilt_ksu_variant, release.ksuVariant))
                        }
                    }
                    StatusBadge(AbkTone.Neutral, stringResource(R.string.flash_asset_count, release.assetCount))
                }
                if (expanded) {
                    val assets = state.prebuiltGkiAssetsByReleaseId[release.id]
                    val loading = release.id in state.loadingPrebuiltGkiAssetReleaseIds
                    when {
                        loading -> MutedText(stringResource(R.string.flash_loading_prebuilt, release.tagName))
                        assets.isNullOrEmpty() -> MutedText(stringResource(R.string.flash_no_matching_assets))
                        else -> PrebuiltTargetList(
                            targets = remember(assets) { groupPrebuiltGkiAssets(assets) },
                            downloadProgress = state.downloadProgress,
                            onDownload = onDownload,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 一个矩阵 Release 有三四百个 asset，每个目标四种形态；平铺出来既读不完也选不准。
 * 这里按目标合成一行：推荐下载排在最前（按设备推荐编译配置打分），其余形态收在下面。
 */
@Composable
private fun PrebuiltTargetList(
    targets: List<PrebuiltGkiAssetTarget>,
    downloadProgress: Map<Long, Int>,
    onDownload: (com.abk.kernel.data.model.PrebuiltGkiAsset) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(AbkSpacing.Sm)) {
        MutedText(stringResource(R.string.flash_prebuilt_targets, targets.size))
        AbkList(plain = true) {
            targets.forEachIndexed { index, target ->
                if (index > 0) AbkDivider()
                PrebuiltTargetRow(
                    target = target,
                    downloadProgress = downloadProgress,
                    onDownload = onDownload,
                )
            }
        }
    }
}

@Composable
private fun PrebuiltTargetRow(
    target: PrebuiltGkiAssetTarget,
    downloadProgress: Map<Long, Int>,
    onDownload: (com.abk.kernel.data.model.PrebuiltGkiAsset) -> Unit,
) {
    // AnyKernel3 first: it is the only form that is safe to flash on a device whose exact
    // partition layout is unknown; the raw images stay available for the boot-partition case.
    val primary = target.assets.firstOrNull() ?: return
    val rest = target.assets.drop(1)
    // Targets are the unit the user picks between: one gap inside a target, a wider one between
    // targets, so four boot forms never read as one block.
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(AbkSpacing.Md),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AbkSpacing.Xs)) {
                    AbkText(
                        if (target.android.isNotBlank()) target.key else primary.name.whiteoutBundleSuffix(),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    // A word, not a colour: the recommendation has to read as one in the list.
                    AbkBadge(stringResource(R.string.flash_prebuilt_recommended), tone = AbkTone.Success, dot = false)
                }
                MutedText(
                    stringResource(
                        R.string.flash_prebuilt_recommended_meta,
                        prebuiltGkiAssetVariant(primary.name).ifBlank { primary.name.whiteoutBundleSuffix() },
                        DownloadUtils.formatSize(primary.sizeBytes),
                    )
                )
            }
            val progress = downloadProgress[primary.id]
            if (progress != null && progress < 100) {
                AbkText(stringResource(R.string.flash_download_progress, progress))
            } else {
                AbkIconButton(
                    icon = AbkIcons.Download,
                    contentDescription = stringResource(R.string.flash_prebuilt_download_recommended),
                    onClick = { onDownload(primary) },
                    size = AbkSize.Small,
                )
            }
        }
        if (rest.isNotEmpty()) {
            MutedText(stringResource(R.string.flash_prebuilt_other_variants))
        }
        rest.forEach { asset ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AbkSpacing.Sm)) {
                AbkText(
                    asset.name.whiteoutBundleSuffix(),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                )
                val progress = downloadProgress[asset.id]
                if (progress != null && progress < 100) {
                    AbkText(stringResource(R.string.flash_download_progress, progress))
                } else {
                    AbkIconButton(
                        icon = AbkIcons.Download,
                        contentDescription = stringResource(R.string.flash_download),
                        onClick = { onDownload(asset) },
                        size = AbkSize.Small,
                    )
                }
            }
        }
    }
}

/** 文件名去掉签名外壳的 `.bundle.zip`，列表里留给人看的是真正的目标名。 */
internal fun String.whiteoutBundleSuffix(): String =
    if (endsWith(".bundle.zip", ignoreCase = true)) dropLast(".bundle.zip".length) else this
