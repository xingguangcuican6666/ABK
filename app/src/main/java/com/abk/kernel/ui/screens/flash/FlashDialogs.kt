package com.abk.kernel.ui.screens.flash

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.abk.kernel.R
import com.abk.kernel.data.model.BuildParameterSummary
import com.abk.kernel.data.model.PrebuiltGkiRelease
import com.abk.kernel.data.model.isFailedFlashRun
import com.abk.kernel.ui.components.AppCheckbox
import com.abk.kernel.ui.components.AppDialog
import com.abk.kernel.ui.components.AppSpinner
import com.abk.kernel.ui.components.AppTextButton
import com.abk.kernel.ui.components.childPageOverlayEnterTransition
import com.abk.kernel.ui.components.childPageOverlayExitTransition
import com.abk.kernel.ui.components.childPageScrimExitTransition
import com.abk.kernel.ui.components.liveWorkflowShimmerBrush
import com.abk.kernel.ui.components.rememberChildPageBackController
import com.abk.kernel.ui.components.rememberChildPageOverlayTransition
import com.abk.kernel.ui.components.rememberLiveWorkflowShimmerPhase
import com.abk.kernel.ui.theme.uiSurfaceColor
import com.abk.kernel.viewmodel.mergeWorkflowActiveDownloads
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


@Composable
internal fun BuildParameterSummaryDialog(
    group: WorkflowArtifactGroup,
    summary: BuildParameterSummary?,
    loading: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onRetry: () -> Unit
) {
    AppDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Tune, contentDescription = null) },
        title = { Text(stringResource(R.string.flash_parameter_details)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ParameterSection(stringResource(R.string.flash_workflow)) {
                    ParameterRow(stringResource(R.string.flash_number), if (group.runNumber > 0) "#${group.runNumber}" else "#${group.runId}")
                    ParameterRow(stringResource(R.string.flash_title_label), group.runTitle)
                    ParameterRow(
                        stringResource(R.string.flash_artifacts),
                        stringResource(R.string.flash_artifact_counts, group.remote.size, group.local.size)
                    )
                }
                when {
                    summary != null -> {
                        ParameterSummarySections(summary)
                    }
                    loading -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AppSpinner(Modifier.size(24.dp))
                            Text(stringResource(R.string.flash_reading_build_summary))
                        }
                    }
                    error != null -> {
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    else -> {
                        Text(
                            text = stringResource(R.string.flash_no_parameter_details),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = {
            AppTextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        },
        dismissButton = if (error != null && !loading) {
            { AppTextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) } }
        } else {
            null
        }
    )
}

@Composable
internal fun PrebuiltParameterSummaryDialog(
    release: PrebuiltGkiRelease,
    summary: BuildParameterSummary?,
    onDismiss: () -> Unit
) {
    AppDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Tune, contentDescription = null) },
        title = { Text(stringResource(R.string.flash_parameter_details)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ParameterSection("Release") {
                    ParameterRow(stringResource(R.string.flash_name), release.name)
                    ParameterRow("Tag", release.tagName)
                    ParameterRow(
                        stringResource(R.string.flash_published_at),
                        releaseDateLabel(release.publishedAt, stringResource(R.string.flash_unknown_date))
                    )
                    ParameterRow(
                        stringResource(R.string.flash_assets),
                        if (release.assetCount > 0) {
                            stringResource(R.string.flash_asset_count, release.assetCount)
                        } else {
                            stringResource(R.string.flash_unknown)
                        }
                    )
                }
                if (summary != null) {
                    ParameterSummarySections(summary)
                } else {
                    Text(
                        text = stringResource(R.string.flash_release_no_matrix),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            AppTextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        }
    )
}

@Composable
internal fun ParameterSummarySections(summary: BuildParameterSummary) {
    ParameterSection(stringResource(R.string.flash_version_params)) {
        ParameterRow(stringResource(R.string.build_android_version), summary.androidVersion)
        ParameterRow(stringResource(R.string.build_kernel_version), summary.kernelVersion)
        ParameterRow(stringResource(R.string.build_sub_level), summary.subLevel)
        ParameterRow(stringResource(R.string.runtime_patch_level), summary.osPatchLevel)
        ParameterRow(stringResource(R.string.flash_build_time), summary.buildTime)
    }
    ParameterSection("KernelSU") {
        ParameterRow(stringResource(R.string.flash_ksu_variant), summary.ksuVariant)
        ParameterRow(stringResource(R.string.flash_ksu_branch), summary.ksuBranch)
        ParameterRow(stringResource(R.string.flash_susfs_status), summary.susfsEnabled)
    }
    ParameterSection(stringResource(R.string.flash_patches_features)) {
        ParameterRow(stringResource(R.string.flash_zram), summary.zramEnabled)
        ParameterRow(stringResource(R.string.flash_zram_full_algo), summary.zramFullAlgo)
        ParameterRow(stringResource(R.string.flash_zram_extra_algos), summary.zramExtraAlgos)
        ParameterRow(stringResource(R.string.flash_bbg_patch), summary.bbgEnabled)
        ParameterRow("DDK LSM", summary.ddkLsm)
        ParameterRow(stringResource(R.string.flash_ntsync_patch), summary.ntsyncEnabled)
        ParameterRow(stringResource(R.string.runtime_feature_networking), summary.networkingEnabled)
        ParameterRow(stringResource(R.string.flash_kpm_feature), summary.kpmEnabled)
        ParameterRow(stringResource(R.string.flash_kpm_password), summary.kpmPassword)
        ParameterRow("Re-Kernel", summary.reKernelEnabled)
        ParameterRow(stringResource(R.string.runtime_virtualization), summary.virtualizationSupport)
        ParameterRow(stringResource(R.string.flash_custom_injection), summary.customInjection)
        ParameterRow("Stock Config", summary.stockConfig)
    }
    val extraRows = summary.extraRows.orEmpty()
    if (extraRows.isNotEmpty()) {
        ParameterSection(stringResource(R.string.flash_extra_info)) {
            extraRows.forEach { (label, value) ->
                ParameterRow(label, value)
            }
        }
    }
}

@Composable
internal fun ParameterSection(
    title: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary
        )
        content()
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
internal fun ParameterRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(96.dp)
        )
        Text(
            text = parameterDisplayValue(
                value = value,
                unknown = stringResource(R.string.flash_unknown),
                enabled = stringResource(R.string.build_feature_enabled),
                disabled = stringResource(R.string.build_virtualization_off),
                none = stringResource(R.string.flash_value_none),
                defaultValue = stringResource(R.string.flash_value_default),
                set = stringResource(R.string.flash_value_set)
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}

internal fun parameterDisplayValue(
    value: String,
    unknown: String,
    enabled: String,
    disabled: String,
    none: String,
    defaultValue: String,
    set: String
): String {
    val trimmed = value.trim()
    return when (trimmed.lowercase()) {
        "" -> unknown
        "true" -> enabled
        "false" -> disabled
        "none" -> none
        "default" -> defaultValue
        "set" -> set
        else -> trimmed
    }
}

internal fun parsePrebuiltGkiParameterSummary(release: PrebuiltGkiRelease): BuildParameterSummary? {
    val values = linkedMapOf<String, String>()
    val extraRows = linkedMapOf<String, String>()
    parseReleaseBodyParameterRows(release.body).forEach { (label, rawValue) ->
        val value = rawValue.trim()
        val key = normalizeReleaseParameterLabel(label)
        if (key != null) {
            values[key] = sanitizeReleaseParameterValue(key, value)
        } else if (isReleaseExtraParameterLabel(label)) {
            extraRows[label.trim()] = value.ifBlank { "none" }
        }
    }
    if (values.isEmpty() && extraRows.isEmpty()) return null

    val inferredVersion = inferPrebuiltVersionFields(release)
    return BuildParameterSummary(
        runId = -release.id,
        runNumber = 0,
        runTitle = release.name,
        runCreatedAt = release.publishedAt,
        runHtmlUrl = release.htmlUrl,
        androidVersion = values["androidVersion"].orEmpty().ifBlank { inferredVersion.androidVersion },
        kernelVersion = values["kernelVersion"].orEmpty().ifBlank { inferredVersion.kernelVersion },
        subLevel = values["subLevel"].orEmpty().ifBlank { inferredVersion.subLevel },
        osPatchLevel = values["osPatchLevel"].orEmpty(),
        ksuVariant = values["ksuVariant"].orEmpty(),
        ksuBranch = values["ksuBranch"].orEmpty(),
        buildTime = values["buildTime"].orEmpty(),
        susfsEnabled = values["susfsEnabled"].orEmpty(),
        zramEnabled = values["zramEnabled"].orEmpty(),
        zramFullAlgo = values["zramFullAlgo"].orEmpty(),
        zramExtraAlgos = values["zramExtraAlgos"].orEmpty(),
        bbgEnabled = values["bbgEnabled"].orEmpty(),
        ddkLsm = values["ddkLsm"].orEmpty(),
        ntsyncEnabled = values["ntsyncEnabled"].orEmpty(),
        networkingEnabled = values["networkingEnabled"].orEmpty(),
        kpmEnabled = values["kpmEnabled"].orEmpty(),
        kpmPassword = values["kpmPassword"].orEmpty(),
        reKernelEnabled = values["reKernelEnabled"].orEmpty(),
        virtualizationSupport = values["virtualizationSupport"].orEmpty(),
        customInjection = values["customInjection"].orEmpty(),
        stockConfig = values["stockConfig"].orEmpty(),
        source = "release_body",
        extraRows = extraRows
    )
}

internal fun parseReleaseBodyParameterRows(body: String): List<Pair<String, String>> {
    if (body.isBlank()) return emptyList()
    return body.lineSequence()
        .mapNotNull(::parseReleaseBodyParameterRow)
        .filterNot { (label, value) ->
            val normalized = label.replace(Regex("\\s+"), "")
            normalized == "项目" && value.replace(Regex("\\s+"), "") == "内容"
        }
        .toList()
}

internal fun parseReleaseBodyParameterRow(line: String): Pair<String, String>? {
    val trimmed = line.trim()
    if (trimmed.isBlank()) return null
    if (trimmed.startsWith("|")) {
        val cells = trimmed.trim('|')
            .split('|')
            .map { it.trim() }
            .filter { it.isNotBlank() }
        if (cells.size >= 2 && !cells[0].all { it == '-' || it == ':' }) {
            return cells[0] to cells.drop(1).joinToString(" | ")
        }
    }
    val separated = trimmed.split(Regex("\\t+| {2,}"), limit = 2)
    if (separated.size == 2) return separated[0].trim() to separated[1].trim()
    val colonIndex = listOf(trimmed.indexOf(':'), trimmed.indexOf('：'))
        .filter { it >= 0 }
        .minOrNull()
    if (colonIndex != null) {
        return trimmed.substring(0, colonIndex).trim() to trimmed.substring(colonIndex + 1).trim()
    }
    return RELEASE_PARAMETER_LABELS.firstOrNull { trimmed.startsWith(it) }?.let { label ->
        label to trimmed.removePrefix(label).trim().trimStart(':', '：').trim()
    }
}

internal fun normalizeReleaseParameterLabel(label: String): String? {
    val compact = label.replace(Regex("\\s+"), "").lowercase()
    return when {
        compact.contains("android版本") -> "androidVersion"
        compact.contains("内核版本") -> "kernelVersion"
        compact.contains("子版本号") -> "subLevel"
        compact.contains("补丁级别") -> "osPatchLevel"
        compact.contains("ksu变体") -> "ksuVariant"
        compact.contains("ksu分支") -> "ksuBranch"
        compact.contains("构建时间") -> "buildTime"
        compact.contains("susfs状态") -> "susfsEnabled"
        compact.contains("zram增强") -> "zramEnabled"
        compact.contains("zram完整算法") -> "zramFullAlgo"
        compact.contains("zram额外算法") -> "zramExtraAlgos"
        compact.contains("bbg补丁") -> "bbgEnabled"
        compact.contains("ddklsm") -> "ddkLsm"
        compact.contains("ntsync补丁") -> "ntsyncEnabled"
        compact.contains("网络增强") || compact.contains("networking增强") || compact.contains("networing增强") -> "networkingEnabled"
        compact.contains("kpm功能") -> "kpmEnabled"
        compact.contains("kpm密码") -> "kpmPassword"
        compact.contains("re-kernel") || compact.contains("rekernel") -> "reKernelEnabled"
        compact.contains("虚拟化支持") -> "virtualizationSupport"
        compact == "自定义注入" -> "customInjection"
        compact.contains("stockconfig") -> "stockConfig"
        else -> null
    }
}

internal fun sanitizeReleaseParameterValue(key: String, value: String): String {
    if (key != "kpmPassword") return value.ifBlank { "none" }
    val normalized = value.trim().lowercase()
    return when {
        normalized.isBlank() -> "default"
        normalized in setOf("默认", "default", "无", "none", "not set") -> "default"
        else -> "set"
    }
}

internal fun isReleaseExtraParameterLabel(label: String): Boolean {
    val compact = label.replace(Regex("\\s+"), "").lowercase()
    return RELEASE_EXTRA_PARAMETER_LABELS.any { compact == it }
}

internal fun inferPrebuiltVersionFields(release: PrebuiltGkiRelease): PrebuiltVersionFields {
    val source = "${release.name}\n${release.tagName}\n${release.body}"
    val androidKernel = Regex("android\\s*(\\d+)\\s*/\\s*(\\d+\\.\\d+)(?:\\.(\\d+))?", RegexOption.IGNORE_CASE)
        .find(source)
    if (androidKernel != null) {
        return PrebuiltVersionFields(
            androidVersion = "android${androidKernel.groupValues[1]}",
            kernelVersion = androidKernel.groupValues[2],
            subLevel = androidKernel.groupValues.getOrNull(3).orEmpty()
        )
    }
    val android = Regex("android\\s*(\\d+)", RegexOption.IGNORE_CASE)
        .find(source)
        ?.groupValues
        ?.getOrNull(1)
        ?.let { "android$it" }
        .orEmpty()
    return PrebuiltVersionFields(androidVersion = android)
}

internal data class PrebuiltVersionFields(
    val androidVersion: String = "",
    val kernelVersion: String = "",
    val subLevel: String = ""
)

internal val RELEASE_PARAMETER_LABELS = listOf(
    "自定义注入参数列表",
    "网络增强 (IPSet + BBR)",
    "Release asset 数",
    "5.10 修订版本",
    "自定义版本名",
    "一加 8E 支持",
    "Android 版本",
    "Stock Config",
    "ZRAM 完整算法",
    "ZRAM 额外算法",
    "NTsync 补丁",
    "虚拟化支持",
    "自定义注入",
    "内核版本",
    "子版本号",
    "补丁级别",
    "KSU 变体",
    "KSU 分支",
    "构建时间",
    "SUSFS 状态",
    "ZRAM 增强",
    "BBG 补丁",
    "DDK LSM",
    "网络增强",
    "KPM 功能",
    "KPM 密码",
    "Re-Kernel",
    "Artifact 数",
    "源 commit",
    "源 run"
).sortedByDescending { it.length }

internal val RELEASE_EXTRA_PARAMETER_LABELS = setOf(
    "源run",
    "源commit",
    "artifact数",
    "releaseasset数",
    "自定义版本名",
    "5.10修订版本",
    "一加8e支持",
    "自定义注入参数列表"
)

@Composable
internal fun DismissFailedRunDialog(
    hasDownloadedFiles: Boolean,
    onConfirm: (deleteFiles: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var deleteFiles by remember(hasDownloadedFiles) { mutableStateOf(hasDownloadedFiles) }
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    AppDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Close, contentDescription = null) },
        title = { Text(stringResource(R.string.flash_dismiss_failed_title)) },
        text = {
            Column {
                Text(stringResource(R.string.flash_dismiss_failed_message))
                Spacer(Modifier.height(12.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (hasDownloadedFiles) {
                                Modifier.clickable { deleteFiles = !deleteFiles }
                            } else {
                                Modifier
                            }
                        )
                        .padding(vertical = 4.dp)
                ) {
                    AppCheckbox(
                        checked = deleteFiles,
                        onCheckedChange = { if (hasDownloadedFiles) deleteFiles = it },
                        enabled = hasDownloadedFiles,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(R.string.flash_dismiss_delete_files),
                        color = if (hasDownloadedFiles) LocalContentColor.current else muted,
                    )
                }
            }
        },
        confirmButton = {
            AppTextButton(onClick = { onConfirm(deleteFiles) }) {
                Text(stringResource(R.string.flash_dismiss_confirm))
            }
        },
        dismissButton = {
            AppTextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        }
    )
}
