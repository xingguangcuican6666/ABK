package com.abk.kernel.ui.home

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.abk.kernel.ui.common.formatEpochTimestamp
import com.abk.kernel.R
import com.abk.kernel.data.model.BuildQueueItem
import com.abk.kernel.data.model.BuildQueueItemStatus
import com.abk.kernel.data.model.BuildStatus
import com.abk.kernel.ui.common.AbkPage
import com.abk.kernel.ui.common.MutedText
import com.abk.kernel.ui.common.PageSection
import com.abk.kernel.ui.common.StatusBadge
import com.abk.kernel.ui.common.formatRunTimestamp
import com.abk.kernel.ui.common.tone
import com.abk.kernel.utils.RootUtils
import com.abk.kernel.viewmodel.MainUiState
import com.abk.kernel.viewmodel.MainViewModel
import io.github.xingguangcuican6666.abk.ui.components.AbkAlert
import io.github.xingguangcuican6666.abk.ui.components.AbkButton
import io.github.xingguangcuican6666.abk.ui.components.AbkButtonStyle
import io.github.xingguangcuican6666.abk.ui.components.AbkCard
import io.github.xingguangcuican6666.abk.ui.components.AbkDivider
import io.github.xingguangcuican6666.abk.ui.components.AbkEmptyState
import io.github.xingguangcuican6666.abk.ui.components.AbkFeatureSurface
import io.github.xingguangcuican6666.abk.ui.components.AbkFigure
import io.github.xingguangcuican6666.abk.ui.components.AbkFigureRow
import io.github.xingguangcuican6666.abk.ui.components.AbkHeading
import io.github.xingguangcuican6666.abk.ui.components.AbkIconButton
import io.github.xingguangcuican6666.abk.ui.components.AbkKeyValue
import io.github.xingguangcuican6666.abk.ui.components.AbkLinearProgress
import io.github.xingguangcuican6666.abk.ui.components.AbkList
import io.github.xingguangcuican6666.abk.ui.components.AbkListItem
import io.github.xingguangcuican6666.abk.ui.components.AbkSize
import io.github.xingguangcuican6666.abk.ui.components.AbkSurfaceSecondaryText
import io.github.xingguangcuican6666.abk.ui.components.AbkText
import io.github.xingguangcuican6666.abk.ui.icons.AbkIcon
import io.github.xingguangcuican6666.abk.ui.icons.AbkIcons
import io.github.xingguangcuican6666.abk.ui.theme.AbkSpacing
import io.github.xingguangcuican6666.abk.ui.theme.AbkTheme
import io.github.xingguangcuican6666.abk.ui.theme.AbkTone

private val ListRowInset = 20.dp

/**
 * 概览：设备一行摘要、当前构建进度、派发队列，以及通往构建记录与构建方案的入口。
 *
 * The record list itself lives on the flash page, grouped by workflow; this page answers
 * "what is this device doing right now" and "where do I go next", nothing more.
 */
@Composable
fun StatusDestination(
    vm: MainViewModel,
    state: MainUiState,
    onChildPageVisibleChange: (Boolean) -> Unit,
    onOpenFlashRuns: () -> Unit,
    onOpenFlashRun: (Long) -> Unit,
    onOpenBuildPlans: () -> Unit,
) {
    LaunchedEffect(Unit) {
        onChildPageVisibleChange(false)
        vm.loadRecentRuns(showRefreshIndicator = false, lightweight = true)
    }

    val kernelVersion = remember { RootUtils.getKernelVersion() }

    AbkPage(
        title = stringResource(R.string.status_title),
        // The overview changes from visit to visit; the eyebrow says which state this visit is in.
        eyebrow = stringResource(
            if (state.rootGranted) R.string.status_overview_eyebrow
            else R.string.status_overview_eyebrow_unrooted
        ),
        heroActions = {
            StatusBadge(
                tone = if (state.rootGranted) AbkTone.Success else AbkTone.Warning,
                label = stringResource(
                    if (state.rootGranted) R.string.status_root_authorized
                    else R.string.status_root_unauthorized
                ),
            )
        },
        topBarActions = {
            AbkIconButton(
                icon = AbkIcons.Refresh,
                contentDescription = stringResource(R.string.refresh),
                onClick = { vm.loadRecentRuns(showRefreshIndicator = true, lightweight = false) },
                enabled = !state.isRefreshingRecentRuns,
                size = AbkSize.Small,
            )
        },
    ) {
        if (!state.rootGranted) {
            AbkAlert(
                title = stringResource(R.string.root_check_title),
                message = stringResource(R.string.root_check_desc),
                tone = AbkTone.Warning,
                actions = {
                    AbkButton(
                        onClick = { vm.requestRoot() },
                        style = AbkButtonStyle.Primary,
                        enabled = !state.isLoading,
                        loading = state.isLoading,
                    ) { AbkText(stringResource(R.string.grant_root)) }
                },
            )
        }

        // The page's one emphasised surface: what the device is doing right now.
        BuildProgressCard(state, vm)

        OverviewSummary(
            state = state,
            kernelVersion = kernelVersion,
        )

        QueueCard(
            state = state,
            onOpenRun = onOpenFlashRun,
            onRemove = vm::removeBuildQueueItem,
            onRetry = vm::retryBuildQueueItem,
            onClearFinished = vm::clearCompletedBuildQueueItems,
        )

        PageSection(title = stringResource(R.string.status_overview_summary)) {
            AbkList {
                AbkListItem(
                    title = stringResource(R.string.status_overview_entry_runs),
                    description = if (state.recentRuns.isEmpty()) {
                        stringResource(R.string.status_overview_entry_runs_desc)
                    } else {
                        stringResource(R.string.status_entry_desc, state.recentRuns.size)
                    },
                    leading = { AbkIconFor(AbkIcons.Build) },
                    onClick = onOpenFlashRuns,
                )
                AbkDivider(Modifier.padding(horizontal = ListRowInset))
                AbkListItem(
                    title = stringResource(R.string.status_overview_entry_plans),
                    description = if (state.buildPlans.isEmpty()) {
                        stringResource(R.string.status_overview_entry_plans_desc)
                    } else {
                        stringResource(R.string.status_entry_plans_desc, state.buildPlans.size)
                    },
                    leading = { AbkIconFor(AbkIcons.Controls) },
                    onClick = onOpenBuildPlans,
                )
            }
        }
    }
}

/** Device, Root and kernel on one card: the facts that never change between builds. */
@Composable
private fun OverviewSummary(state: MainUiState, kernelVersion: String) {
    val device = remember {
        listOf(Build.MANUFACTURER, Build.MODEL)
            .map(String::trim)
            .filter(String::isNotBlank)
            .distinctBy(String::lowercase)
            .joinToString(" ")
    }
    AbkCard {
        AbkHeading(stringResource(R.string.status_overview_summary))
        AbkKeyValue(stringResource(R.string.status_overview_device), device.ifBlank { "-" })
        AbkKeyValue(
            label = stringResource(R.string.status_overview_root),
            value = stringResource(
                if (state.rootGranted) R.string.status_root_authorized else R.string.status_root_unauthorized
            ),
        )
        AbkKeyValue(stringResource(R.string.status_overview_kernel), kernelVersion)
        AbkKeyValue(
            label = stringResource(R.string.status_overview_fork),
            value = state.forkRepo?.name ?: stringResource(R.string.status_no_fork),
        )
        // Only worth a line when builds actually go somewhere other than the fork.
        state.buildRepo?.takeIf { repo ->
            state.forkRepo?.fullName == null || repo.fullName != state.forkRepo.fullName ||
                state.buildBranch.isNotBlank() && state.buildBranch != repo.defaultBranch
        }?.let { repo ->
            AbkKeyValue(
                label = stringResource(R.string.status_overview_build_target),
                value = repo.fullName + " · " + state.buildBranch.ifBlank { repo.defaultBranch },
            )
        }
        if (state.forkRepo != null) {
            val update = state.forkUpdate
            if (update != null && update.commitsToSync > 0) {
                // Still builds either way; the badge only marks an available update.
                StatusBadge(AbkTone.Info, stringResource(R.string.status_fork_behind, update.commitsToSync))
            } else {
                StatusBadge(AbkTone.Success, stringResource(R.string.status_synced))
            }
        }
        if (state.isDownloading) {
            StatusBadge(AbkTone.Info, stringResource(R.string.status_overview_downloading, state.downloadProgress.size))
        }
    }
}

@Composable
private fun AbkIconFor(icon: androidx.compose.ui.graphics.vector.ImageVector) {
    AbkIcon(imageVector = icon, contentDescription = null, tint = AbkTheme.colors.inkMuted)
}

/**
 * The sequential dispatch queue: which configurations are waiting, which is being sent,
 * and which ended without reaching a run. The card's footer clears finished rows.
 */
@Composable
private fun QueueCard(
    state: MainUiState,
    onOpenRun: (Long) -> Unit,
    onRemove: (String) -> Unit,
    onRetry: (String) -> Unit,
    onClearFinished: () -> Unit,
) {
    val queue = state.buildQueue
    val finished = queue.count { it.status.isFinished() }
    PageSection(title = stringResource(R.string.queue_title)) {
        MutedText(stringResource(R.string.queue_desc))
        if (queue.isEmpty()) {
            AbkEmptyState(
                title = stringResource(R.string.queue_empty_title),
                description = stringResource(R.string.queue_empty_desc),
                icon = AbkIcons.Pending,
            )
            return@PageSection
        }
        AbkCard(
            header = {
                // The queue's own state always owns this line, so the header does not jump in
                // and out as dispatching starts and stops.
                AbkText(
                    stringResource(
                        if (state.buildQueueProcessing) R.string.status_overview_queue_summary
                        else R.string.status_overview_queue_idle
                    ),
                    color = if (state.buildQueueProcessing) AbkTheme.colors.accent.color else AbkTheme.colors.inkMuted,
                    style = MaterialTheme.typography.labelMedium,
                )
            },
            // "Clear finished" belongs under the rows it acts on, not on a header row of its
            // own — a single small button alone at the top read as a stray artifact.
            footer = if (finished > 0) {
                {
                    Column(Modifier.weight(1f)) {
                        MutedText(stringResource(R.string.queue_clear_finished_summary, finished))
                    }
                    AbkButton(
                        onClick = onClearFinished,
                        style = AbkButtonStyle.Ghost,
                        size = AbkSize.Small,
                    ) { AbkText(stringResource(R.string.queue_clear_finished)) }
                }
            } else null,
        ) {
            queue.forEachIndexed { index, item ->
                if (index > 0) AbkDivider()
                QueueRow(
                    item = item,
                    onOpenRun = onOpenRun,
                    onRemove = onRemove,
                    onRetry = onRetry,
                )
            }
        }
    }
}

@Composable
private fun QueueRow(
    item: BuildQueueItem,
    onOpenRun: (Long) -> Unit,
    onRemove: (String) -> Unit,
    onRetry: (String) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AbkSpacing.Sm), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            AbkText(item.name.ifBlank { item.id }, style = MaterialTheme.typography.bodyMedium)
            MutedText(
                if (item.runNumber > 0) stringResource(R.string.status_view_details, item.runNumber)
                else formatEpochTimestamp(item.createdAt)
            )
            item.error?.takeIf { item.status == BuildQueueItemStatus.FAILED }?.let { error ->
                AbkText(error, style = MaterialTheme.typography.bodySmall, color = AbkTheme.colors.status(AbkTone.Danger).color)
            }
        }
        StatusBadge(queueTone(item.status), queueLabel(item.status))
        when {
            item.status.isFinished() && item.runId > 0L -> AbkIconButton(
                icon = AbkIcons.Forward,
                contentDescription = stringResource(R.string.queue_open),
                onClick = { onOpenRun(item.runId) },
                size = AbkSize.Small,
            )
            item.status == BuildQueueItemStatus.FAILED -> AbkIconButton(
                icon = AbkIcons.Refresh,
                contentDescription = stringResource(R.string.queue_retry),
                onClick = { onRetry(item.id) },
                size = AbkSize.Small,
            )
            item.status == BuildQueueItemStatus.PENDING -> AbkIconButton(
                icon = AbkIcons.Trash,
                contentDescription = stringResource(R.string.queue_remove),
                onClick = { onRemove(item.id) },
                size = AbkSize.Small,
            )
        }
    }
}

private fun BuildQueueItemStatus.isFinished(): Boolean =
    this == BuildQueueItemStatus.DONE || this == BuildQueueItemStatus.FAILED || this == BuildQueueItemStatus.CANCELLED

@Composable
private fun queueLabel(status: BuildQueueItemStatus): String = when (status) {
    BuildQueueItemStatus.PENDING -> stringResource(R.string.status_queued)
    BuildQueueItemStatus.DISPATCHING, BuildQueueItemStatus.RUNNING -> stringResource(R.string.status_in_progress)
    BuildQueueItemStatus.DONE -> stringResource(R.string.status_success)
    BuildQueueItemStatus.FAILED -> stringResource(R.string.status_failure)
    BuildQueueItemStatus.CANCELLED -> stringResource(R.string.status_cancelled_label)
}

private fun queueTone(status: BuildQueueItemStatus): AbkTone = when (status) {
    BuildQueueItemStatus.PENDING, BuildQueueItemStatus.CANCELLED -> AbkTone.Neutral
    BuildQueueItemStatus.DISPATCHING, BuildQueueItemStatus.RUNNING -> AbkTone.Accent
    BuildQueueItemStatus.DONE -> AbkTone.Success
    BuildQueueItemStatus.FAILED -> AbkTone.Danger
}

/**
 * The page's one emphasised surface: the figures of the current build (or the last one) set
 * larger than the quiet summary beneath them.
 */
@Composable
private fun BuildProgressCard(state: MainUiState, vm: MainViewModel) {
    val status = state.kernelBuildStatus
    val run = state.kernelCurrentRun
    val progress = state.kernelBuildProgress
    val live = status == BuildStatus.IN_PROGRESS || status == BuildStatus.QUEUED
    // A finished run is a record, not a live state: only an active build takes the accent tone.
    AbkFeatureSurface(tone = if (live) AbkTone.Accent else AbkTone.Neutral) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            AbkHeading(
                stringResource(if (live) R.string.status_build_live else R.string.status_build),
                Modifier.weight(1f),
            )
            StatusBadge(status.tone(), buildStatusLabel(status))
        }
        when {
            live -> {
                AbkFigureRow(
                    figures = listOf(
                        AbkFigure(stringResource(R.string.status_build_progress_label), "${progress.percent}%"),
                        AbkFigure(
                            stringResource(R.string.status_build_steps_label),
                            "${progress.completedSteps}/${progress.totalSteps}",
                        ),
                    ),
                )
                AbkLinearProgress(
                    progress = if (progress.percent > 0) progress.percent / 100f else null,
                    tone = AbkTone.Accent,
                    label = stringResource(R.string.build_progress_title),
                )
                val step = progress.currentStep
                AbkSurfaceSecondaryText(
                    if (step.isNullOrBlank()) {
                        stringResource(R.string.status_steps_complete, progress.completedSteps, progress.totalSteps)
                    } else {
                        step
                    },
                )
                if (run != null) {
                    AbkButton(
                        onClick = { vm.cancelWorkflowRun(run.id) },
                        style = AbkButtonStyle.Outline,
                        enabled = run.id !in state.cancellingWorkflowRunIds,
                    ) {
                        AbkText(stringResource(R.string.status_cancel))
                    }
                }
            }
            run == null -> MutedText(stringResource(R.string.status_no_running_build))
            else -> {
                AbkText(
                    text = if (status == BuildStatus.SUCCESS) {
                        stringResource(R.string.status_recent_build_success)
                    } else {
                        stringResource(R.string.status_recent_build_failed)
                    },
                    color = AbkTheme.colors.status(status.tone()).color,
                )
                MutedText(
                    stringResource(R.string.status_view_details, run.runNumber) + " · " +
                        formatRunTimestamp(run.createdAt)
                )
            }
        }
        if (state.managerBuildStatus == BuildStatus.IN_PROGRESS) {
            MutedText(stringResource(R.string.status_manager_progress_sync))
            AbkLinearProgress(
                progress = state.managerBuildProgress.percent / 100f,
                tone = AbkTone.Info,
                label = stringResource(R.string.status_manager_build),
            )
        }
    }
}

@Composable
private fun buildStatusLabel(status: BuildStatus): String = when (status) {
    BuildStatus.IDLE -> stringResource(R.string.status_idle)
    BuildStatus.QUEUED -> stringResource(R.string.status_queued)
    BuildStatus.IN_PROGRESS -> stringResource(R.string.status_in_progress)
    BuildStatus.SUCCESS -> stringResource(R.string.status_success)
    BuildStatus.FAILURE -> stringResource(R.string.status_failure)
    BuildStatus.CANCELLED -> stringResource(R.string.status_cancelled_label)
}
