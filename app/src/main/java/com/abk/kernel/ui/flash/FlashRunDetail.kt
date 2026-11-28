package com.abk.kernel.ui.flash

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.abk.kernel.R
import com.abk.kernel.data.model.ArtifactType
import com.abk.kernel.data.model.BuildArtifact
import com.abk.kernel.data.model.BuildParameterSummary
import com.abk.kernel.data.model.DownloadedArtifact
import com.abk.kernel.data.model.WorkflowRun
import com.abk.kernel.logic.FlashAction
import com.abk.kernel.logic.FlashTarget
import com.abk.kernel.logic.flashTargetFor
import com.abk.kernel.logic.workflowRunLabel
import com.abk.kernel.ui.common.AbkPage
import com.abk.kernel.ui.common.MutedText
import com.abk.kernel.ui.common.PageSection
import com.abk.kernel.ui.common.StatusBadge
import com.abk.kernel.ui.common.formatRunTimestamp
import com.abk.kernel.utils.DownloadUtils
import com.abk.kernel.utils.RootUtils
import com.abk.kernel.viewmodel.MainUiState
import com.abk.kernel.viewmodel.MainViewModel
import io.github.xingguangcuican6666.abk.ui.components.AbkAccordion
import io.github.xingguangcuican6666.abk.ui.components.AbkBadge
import io.github.xingguangcuican6666.abk.ui.components.AbkButton
import io.github.xingguangcuican6666.abk.ui.components.AbkButtonStyle
import io.github.xingguangcuican6666.abk.ui.components.AbkCard
import io.github.xingguangcuican6666.abk.ui.components.AbkDialog
import io.github.xingguangcuican6666.abk.ui.components.AbkDivider
import io.github.xingguangcuican6666.abk.ui.components.AbkHeading
import io.github.xingguangcuican6666.abk.ui.components.AbkIconButton
import io.github.xingguangcuican6666.abk.ui.components.AbkKeyValue
import io.github.xingguangcuican6666.abk.ui.components.AbkOption
import io.github.xingguangcuican6666.abk.ui.components.AbkSelect
import io.github.xingguangcuican6666.abk.ui.components.AbkSize
import io.github.xingguangcuican6666.abk.ui.components.AbkText
import io.github.xingguangcuican6666.abk.ui.icons.AbkIcons
import io.github.xingguangcuican6666.abk.ui.theme.AbkTheme
import io.github.xingguangcuican6666.abk.ui.theme.AbkTone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val SLOT_CURRENT = "current"
private const val SLOT_INACTIVE = "inactive"

/**
 * 运行详情：一次工作流的构建参数、远端与本地产物，以及真正执行的刷写。
 *
 * Parameters come from the run's own log (`BUILD_SUMMARY_STEP_NAME`), so the page keeps no
 * bookkeeping of its own: entering it asks the view model once, and the three states —
 * loading, failed, parsed — are rendered straight from the state.
 *
 * Flashing is destructive and never automatic: the target is picked in a dialog, the write
 * happens on the IO dispatcher, the shell output streams into the result card, and a reboot
 * is offered — never taken — after a success.
 */
@Composable
fun FlashRunDetail(
    vm: MainViewModel,
    state: MainUiState,
    runId: Long,
    run: WorkflowRun?,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(runId) {
        vm.loadBuildParameterSummary(runId)
        if (state.artifacts.none { it.runId == runId }) vm.loadArtifacts(runId)
    }

    val partitions = remember { runCatching { RootUtils.listBootPatchPartitions() }.getOrDefault(emptyList()) }
    val defaultPartition = remember {
        runCatching { RootUtils.detectDefaultBootPartition() }.getOrDefault("boot")
    }.takeIf { it.isNotBlank() } ?: "boot"
    val supportsInactiveSlot = remember {
        runCatching { RootUtils.supportsAnyKernelInactiveSlot() }.getOrDefault(false)
    }

    var candidate by remember(runId) { mutableStateOf<DownloadedArtifact?>(null) }
    var result by remember(runId) { mutableStateOf<FlashResult?>(null) }
    var showRebootPrompt by remember(runId) { mutableStateOf(false) }

    val remote = state.artifacts.filter { it.runId == runId && !it.expired }
    val local = state.downloadedArtifacts.filter { it.runId == runId }
    val summary = state.buildParameterSummaries[runId]

    AbkPage(
        title = run?.let(::workflowRunLabel) ?: stringResource(R.string.flash_run_detail_title),
        description = run?.let { formatRunTimestamp(it.createdAt) },
        onBack = onBack,
    ) {
        if (!state.rootGranted) {
            AbkBadge(stringResource(R.string.flash_target_need_root), tone = AbkTone.Warning)
        }

        ParameterSection(
            summary = summary,
            loading = runId in state.loadingBuildParameterRunIds,
            error = state.buildParameterErrors[runId],
            onRetry = { vm.loadBuildParameterSummary(runId, force = true) },
        )

        PageSection(title = stringResource(R.string.flash_run_files)) {
            if (remote.isEmpty()) {
                MutedText(stringResource(R.string.flash_run_remote_empty))
            } else {
                AbkCard {
                    remote.forEachIndexed { index, artifact ->
                        if (index > 0) AbkDivider()
                        RemoteArtifactRow(
                            artifact = artifact,
                            downloaded = local.firstOrNull { DownloadUtils.matchesDownloadedArtifact(it, artifact) },
                            progress = state.downloadProgress[artifact.id],
                            onDownload = { vm.downloadArtifact(artifact) },
                        )
                    }
                }
            }
            if (local.isEmpty()) {
                MutedText(stringResource(R.string.flash_run_local_empty))
            } else {
                AbkCard {
                    local.forEachIndexed { index, file ->
                        val artifactProgress = state.activeDownloadTasks.firstOrNull { task ->
                            task.artifactId == file.sourceAssetId
                        }?.progress
                        if (index > 0) AbkDivider()
                        LocalArtifactRow(
                            file = file,
                            rootGranted = state.rootGranted,
                            partitions = partitions,
                            defaultPartition = defaultPartition,
                            supportsInactiveSlot = supportsInactiveSlot,
                            busy = result?.running == true || artifactProgress != null,
                            onFlash = { candidate = it },
                            onShare = { shareArtifact(context, it) },
                        )
                    }
                }
            }
        }

        result?.let { FlashResultCard(it) }
    }

    candidate?.let { chosen ->
        FlashDialog(
            candidate = chosen,
            partitions = partitions,
            defaultPartition = defaultPartition,
            supportsInactiveSlot = supportsInactiveSlot,
            rootGranted = state.rootGranted,
            signingVerificationEnabled = state.artifactSigningVerificationEnabled,
            onDismiss = { candidate = null },
            onConfirm = { flashTarget, slot ->
                candidate = null
                val log = mutableListOf<String>()
                result = FlashResult(running = true)
                scope.launch {
                    val outcome = withContext(Dispatchers.IO) {
                        val line: (String) -> Unit = { text ->
                            synchronized(log) {
                                log += text
                                result = result?.copy(output = log.toList())
                            }
                        }
                        DownloadUtils.precheckFlashSecurity(
                            context = context,
                            artifact = chosen,
                            signingVerificationEnabled = state.artifactSigningVerificationEnabled,
                        )?.message?.let(line)
                        when (flashTarget.action) {
                            FlashAction.Image -> RootUtils.flashImage(chosen.filePath, flashTarget.partition, line)
                            FlashAction.AnyKernel3 -> RootUtils.flashAnyKernel3(
                                context = context,
                                zipPath = chosen.filePath,
                                targetSlot = if (slot == SLOT_INACTIVE) RootUtils.Ak3SlotTarget.INACTIVE
                                else RootUtils.Ak3SlotTarget.CURRENT,
                                onOutput = line,
                            )
                        }
                    }
                    result = FlashResult(running = false, success = outcome.success, output = log.toList())
                    if (outcome.success) showRebootPrompt = true
                }
            },
        )
    }

    if (showRebootPrompt) {
        RebootDialog(
            onDismiss = { showRebootPrompt = false },
            onReboot = {
                showRebootPrompt = false
                scope.launch { withContext(Dispatchers.IO) { RootUtils.reboot() } }
            },
        )
    }
}

private data class FlashResult(
    val running: Boolean = false,
    val success: Boolean? = null,
    val output: List<String> = emptyList(),
)

/**
 * The run's parameters collapse by default: a flash decision needs the files and the target,
 * the full build configuration only when someone asks for it.
 */
@Composable
private fun ParameterSection(
    summary: BuildParameterSummary?,
    loading: Boolean,
    error: String?,
    onRetry: () -> Unit,
) {
    val context = LocalContext.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    when {
        // A parsed summary is the accordion itself: its header is the section title, so a
        // PageSection heading above it would print the same words twice.
        summary != null -> {
            val rows = if (expanded) parameterRows(summary) else emptyList()
            AbkAccordion(
                title = stringResource(R.string.flash_run_parameters),
                expanded = expanded,
                onExpandedChange = { expanded = it },
                expandedDescription = stringResource(R.string.flash_run_parameters_expanded),
                collapsedDescription = stringResource(R.string.flash_run_parameters_collapsed),
            ) {
                // A restored summary can be missing newer strings; say so instead of showing
                // an open panel with nothing in it.
                if (rows.isEmpty()) MutedText(stringResource(R.string.flash_run_parameters_desc))
                rows.forEach { (label, value) ->
                    AbkKeyValue(label = label, value = value)
                }
                AbkButton(
                    onClick = { shareParameters(context, summary) },
                    style = AbkButtonStyle.Secondary,
                    modifier = Modifier.fillMaxWidth(),
                ) { AbkText(stringResource(R.string.flash_run_share_parameters)) }
            }
        }
        else -> PageSection(title = stringResource(R.string.flash_run_parameters)) {
            when {
                error != null -> {
                    MutedText(stringResource(R.string.flash_run_parameters_failed, error))
                    AbkButton(onClick = onRetry, style = AbkButtonStyle.Soft, size = AbkSize.Small) {
                        AbkText(stringResource(R.string.queue_retry))
                    }
                }
                loading -> MutedText(stringResource(R.string.flash_run_parameters_loading))
                // A manager-only run has no kernel summary step at all; say so instead of
                // hanging on "loading" forever.
                else -> MutedText(stringResource(R.string.flash_run_parameters_unavailable))
            }
        }
    }
}

/**
 * The rows a run's log carries, in the order the build reads them. Blank values are dropped
 * so a feature the workflow did not report never shows up as an empty line.
 */
@Composable
private fun parameterRows(summary: BuildParameterSummary): List<Pair<String, String>> {
    val kernelLine = listOf(summary.androidVersion, summary.kernelVersion, summary.subLevel)
        .filterNot { it.isNullOrBlank() }
        .joinToString(" / ")
    // Resolving the labels has to happen in the composable body itself, not in a local
    // helper: a nested function may not call stringResource.
    val labelled = listOf(
        R.string.status_overview_kernel to kernelLine,
        R.string.build_security_patch_level to summary.osPatchLevel,
        R.string.build_ksu_variant to summary.ksuVariant,
        R.string.build_ksu_branch to summary.ksuBranch,
        R.string.build_patch_modules to summary.patchModules,
        R.string.build_virtualization_support to summary.virtualizationSupport,
        R.string.build_zram_full_algo to summary.zramFullAlgo,
        R.string.build_zram_custom_algo to summary.zramExtraAlgos,
        R.string.build_enable_bbg to summary.bbgEnabled,
        R.string.build_enable_ddk to summary.ddkLsm,
        R.string.build_enable_ntsync to summary.ntsyncEnabled,
        R.string.build_enable_networking to summary.networkingEnabled,
        R.string.build_enable_rekernel to summary.reKernelEnabled,
    )
    val rows = labelled
        .filterNot { (_, value) -> value.isNullOrBlank() }
        .map { (labelRes, value) -> stringResource(labelRes) to value }
        .toMutableList()
    summary.extraRows?.forEach { (key, value) ->
        if (!key.isNullOrBlank() && !value.isNullOrBlank()) rows += key to value
    }
    return rows
}

@Composable
private fun RemoteArtifactRow(
    artifact: BuildArtifact,
    downloaded: DownloadedArtifact?,
    progress: Int?,
    onDownload: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            AbkText(artifact.name, style = MaterialTheme.typography.bodyMedium)
            MutedText(DownloadUtils.formatSize(artifact.sizeInBytes))
        }
        when {
            progress != null && progress < 100 -> AbkText(stringResource(R.string.flash_download_progress, progress))
            downloaded != null -> StatusBadge(AbkTone.Success, stringResource(R.string.flash_downloaded_label))
            else -> AbkButton(onClick = onDownload, style = AbkButtonStyle.Soft, size = AbkSize.Small) {
                AbkText(stringResource(R.string.flash_download))
            }
        }
    }
}

@Composable
private fun LocalArtifactRow(
    file: DownloadedArtifact,
    rootGranted: Boolean,
    partitions: List<String>,
    defaultPartition: String,
    supportsInactiveSlot: Boolean,
    busy: Boolean,
    onFlash: (DownloadedArtifact) -> Unit,
    onShare: (DownloadedArtifact) -> Unit,
) {
    val flasher = flashTargetFor(file.type, partitions, defaultPartition, supportsInactiveSlot)
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            AbkText(file.name, style = MaterialTheme.typography.bodyMedium)
            MutedText(DownloadUtils.formatSize(file.sizeBytes))
            StatusBadge(
                tone = if (file.verified) AbkTone.Success else AbkTone.Warning,
                label = if (file.verified) stringResource(R.string.status_success)
                else stringResource(R.string.status_pending_check),
            )
        }
        AbkIconButton(
            icon = AbkIcons.Upload,
            contentDescription = stringResource(R.string.flash_share_file),
            onClick = { onShare(file) },
            enabled = !busy,
            size = AbkSize.Small,
        )
        if (flasher != null) {
            AbkButton(
                onClick = { onFlash(file) },
                style = AbkButtonStyle.Primary,
                size = AbkSize.Small,
                enabled = rootGranted && !busy,
            ) { AbkText(stringResource(R.string.flash_confirm)) }
        }
    }
}

@Composable
private fun FlashDialog(
    candidate: DownloadedArtifact,
    partitions: List<String>,
    defaultPartition: String,
    supportsInactiveSlot: Boolean,
    rootGranted: Boolean,
    signingVerificationEnabled: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (FlashTarget, String) -> Unit,
) {
    val context = LocalContext.current
    val baseTarget = remember(candidate.id) {
        flashTargetFor(candidate.type, partitions, defaultPartition, supportsInactiveSlot)
    }
    val prompt = remember(candidate.id, signingVerificationEnabled) {
        DownloadUtils.precheckFlashSecurity(
            context = context,
            artifact = candidate,
            signingVerificationEnabled = signingVerificationEnabled,
        )
    }
    var partition by remember(candidate.id) { mutableStateOf(baseTarget?.partition ?: defaultPartition) }
    var slot by remember(candidate.id) { mutableStateOf(SLOT_CURRENT) }

    val targetLabel = when (baseTarget?.action) {
        FlashAction.Image -> partition
        FlashAction.AnyKernel3 -> stringResource(
            if (slot == SLOT_INACTIVE) R.string.flash_target_slot_inactive else R.string.flash_target_slot_current
        )
        null -> stringResource(R.string.flash_unsupported_flash_target)
    }

    AbkDialog(
        title = stringResource(R.string.flash_target_title),
        onDismissRequest = onDismiss,
        actions = {
            AbkButton(onClick = onDismiss, style = AbkButtonStyle.Ghost) {
                AbkText(stringResource(R.string.cancel))
            }
            AbkButton(
                onClick = { baseTarget?.let { onConfirm(it.copy(partition = partition), slot) } },
                style = AbkButtonStyle.Danger,
                enabled = rootGranted && baseTarget != null,
            ) { AbkText(stringResource(R.string.flash_confirm)) }
        },
    ) {
        MutedText(candidate.name)
        if (prompt != null) {
            AbkBadge(stringResource(R.string.flash_bundle_unverified_requires_confirmation), tone = AbkTone.Warning)
            MutedText(prompt.message)
        }
        when (baseTarget?.action) {
            FlashAction.Image -> AbkSelect(
                options = partitions.ifEmpty { listOf("boot") }.map { AbkOption(it, it) },
                selectedId = partition,
                onSelect = { partition = it },
                label = stringResource(R.string.flash_target_partition),
            )
            FlashAction.AnyKernel3 -> if (supportsInactiveSlot) {
                AbkSelect(
                    options = listOf(
                        AbkOption(SLOT_CURRENT, stringResource(R.string.flash_target_slot_current)),
                        AbkOption(SLOT_INACTIVE, stringResource(R.string.flash_target_slot_inactive)),
                    ),
                    selectedId = slot,
                    onSelect = { slot = it },
                    label = stringResource(R.string.flash_target_slot),
                )
            } else {
                MutedText(stringResource(R.string.flash_target_slot_current))
            }
            null -> MutedText(stringResource(R.string.flash_unsupported_flash_target))
        }
        MutedText(stringResource(R.string.flash_target_confirm_message, candidate.name, targetLabel))
        if (!rootGranted) AbkBadge(stringResource(R.string.flash_target_need_root), tone = AbkTone.Warning)
    }
}

@Composable
private fun RebootDialog(onDismiss: () -> Unit, onReboot: () -> Unit) {
    AbkDialog(
        title = stringResource(R.string.flash_target_success),
        onDismissRequest = onDismiss,
        actions = {
            AbkButton(onClick = onDismiss, style = AbkButtonStyle.Ghost) {
                AbkText(stringResource(R.string.cancel))
            }
            AbkButton(onClick = onReboot, style = AbkButtonStyle.Primary) {
                AbkText(stringResource(R.string.flash_target_reboot_now))
            }
        },
    ) {
        AbkText(stringResource(R.string.flash_target_reboot_message))
    }
}

@Composable
private fun FlashResultCard(result: FlashResult) {
    AbkCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            AbkHeading(
                stringResource(
                    when {
                        result.running -> R.string.flash_target_running
                        result.success == true -> R.string.flash_target_success
                        else -> R.string.flash_target_failed
                    }
                ),
                Modifier.weight(1f),
            )
            StatusBadge(
                tone = when {
                    result.running -> AbkTone.Accent
                    result.success == true -> AbkTone.Success
                    else -> AbkTone.Danger
                },
                label = stringResource(
                    when {
                        result.running -> R.string.status_in_progress
                        result.success == true -> R.string.status_success
                        else -> R.string.status_failure
                    }
                ),
            )
        }
        MutedText(stringResource(R.string.flash_target_log))
        Column(
            Modifier.fillMaxWidth().heightIn(max = 200.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            result.output.forEach { line ->
                AbkText(
                    line,
                    style = MaterialTheme.typography.bodySmall,
                    color = AbkTheme.colors.inkSoft,
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                )
            }
        }
    }
}

private fun shareArtifact(context: Context, file: DownloadedArtifact) {
    runCatching {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            java.io.File(file.filePath),
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "*/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, context.getString(R.string.flash_share_file)))
    }
}

private fun shareParameters(context: Context, summary: BuildParameterSummary) {
    runCatching {
        val text = buildString {
            appendLine("#${summary.runNumber} ${summary.runTitle}")
            appendLine("Android ${summary.androidVersion} · Kernel ${summary.kernelVersion}")
            appendLine("KSU ${summary.ksuVariant} (${summary.ksuBranch})")
            if (!summary.patchModules.isNullOrBlank()) appendLine("patch_modules ${summary.patchModules}")
            if (!summary.runHtmlUrl.isNullOrBlank()) appendLine(summary.runHtmlUrl)
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, context.getString(R.string.flash_share_file)))
    }
}
