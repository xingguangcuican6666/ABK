package com.abk.kernel.ui.build

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.abk.kernel.R
import com.abk.kernel.data.model.BUILD_TARGET_ONEPLUS
import com.abk.kernel.data.model.BuildPlan
import com.abk.kernel.data.model.KernelBuildConfig
import com.abk.kernel.ui.common.AbkPage
import com.abk.kernel.ui.common.MutedText
import com.abk.kernel.ui.common.PageSection
import com.abk.kernel.ui.common.formatEpochTimestamp
import com.abk.kernel.viewmodel.BuildPlanImportPreview
import com.abk.kernel.viewmodel.BuildPlanShareScope
import com.abk.kernel.viewmodel.MainUiState
import com.abk.kernel.viewmodel.MainViewModel
import io.github.xingguangcuican6666.abk.ui.components.AbkAlert
import io.github.xingguangcuican6666.abk.ui.components.AbkButton
import io.github.xingguangcuican6666.abk.ui.components.AbkButtonStyle
import io.github.xingguangcuican6666.abk.ui.components.AbkCard
import io.github.xingguangcuican6666.abk.ui.components.AbkDialog
import io.github.xingguangcuican6666.abk.ui.components.AbkCopyGlyph
import io.github.xingguangcuican6666.abk.ui.components.AbkDivider
import io.github.xingguangcuican6666.abk.ui.components.AbkEmptyState
import io.github.xingguangcuican6666.abk.ui.components.AbkHeading
import io.github.xingguangcuican6666.abk.ui.components.AbkIconButton
import io.github.xingguangcuican6666.abk.ui.components.AbkList
import io.github.xingguangcuican6666.abk.ui.components.AbkListItem
import io.github.xingguangcuican6666.abk.ui.components.AbkSegmented
import io.github.xingguangcuican6666.abk.ui.components.AbkSize
import io.github.xingguangcuican6666.abk.ui.components.AbkText
import io.github.xingguangcuican6666.abk.ui.components.AbkTextField
import io.github.xingguangcuican6666.abk.ui.components.AbkOption
import io.github.xingguangcuican6666.abk.ui.icons.AbkIcons
import io.github.xingguangcuican6666.abk.ui.theme.AbkSpacing
import io.github.xingguangcuican6666.abk.ui.theme.AbkTheme
import io.github.xingguangcuican6666.abk.ui.theme.AbkTone

/**
 * 方案库：保存、应用、重命名、删除、分享与导入构建方案。
 *
 * Everything here is a thin call into the view model — the wire format (ABKP2) and its codec
 * tests already own the correctness; this page only collects the name and the scope.
 */
@Composable
fun BuildPlansPage(
    vm: MainViewModel,
    state: MainUiState,
    onBack: () -> Unit,
    onCopyCode: (String) -> Unit,
) {
    var planName by rememberSaveable { mutableStateOf("") }
    var renaming by rememberSaveable { mutableStateOf<BuildPlan?>(null) }
    var renameText by rememberSaveable { mutableStateOf("") }
    var deleting by rememberSaveable { mutableStateOf<BuildPlan?>(null) }
    var sharePlan by rememberSaveable { mutableStateOf<BuildPlan?>(null) }
    // Whether the plan code in the open dialog has been copied; reset with each open.
    var shareCopied by rememberSaveable { mutableStateOf(false) }
    var importCode by rememberSaveable { mutableStateOf("") }
    var importError by rememberSaveable { mutableStateOf<String?>(null) }
    var preview by rememberSaveable { mutableStateOf<BuildPlanImportPreview?>(null) }

    AbkPage(
        title = stringResource(R.string.build_plan_library),
        description = stringResource(R.string.build_saved_plans_count, state.buildPlans.size),
        onBack = onBack,
    ) {
        PageSection(title = stringResource(R.string.build_save_plan)) {
            AbkCard {
                AbkTextField(
                    value = planName,
                    onValueChange = { planName = it },
                    label = stringResource(R.string.build_plan_name),
                    placeholder = defaultPlanName(state.buildConfig),
                )
                AbkButton(
                    onClick = {
                        vm.saveCurrentBuildPlan(planName)
                        planName = ""
                    },
                    style = AbkButtonStyle.Primary,
                    modifier = Modifier.fillMaxWidth(),
                ) { AbkText(stringResource(R.string.build_save_plan)) }
            }
        }

        PageSection(title = stringResource(R.string.build_plan_library)) {
            if (state.buildPlans.isEmpty()) {
                AbkEmptyState(
                    title = stringResource(R.string.build_no_saved_plans),
                    description = stringResource(R.string.build_plan_tools_desc),
                    icon = AbkIcons.Controls,
                )
            } else {
                AbkList {
                    state.buildPlans.forEachIndexed { index, plan ->
                        if (index > 0) AbkDivider()
                        PlanRow(
                            plan = plan,
                            onApply = { vm.applyBuildPlan(plan) },
                            onRename = {
                                renaming = plan
                                renameText = plan.name
                            },
                            onShare = { sharePlan = plan; shareCopied = false },
                            onDelete = { deleting = plan },
                        )
                    }
                }
            }
        }

        PageSection(title = stringResource(R.string.build_import_plan)) {
            AbkCard {
                MutedText(stringResource(STRING_RES_IMPORT_DESC_FALLBACK))
                AbkTextField(
                    value = importCode,
                    onValueChange = {
                        importCode = it
                        importError = null
                        preview = null
                    },
                    label = stringResource(R.string.build_abkp2_code),
                    placeholder = stringResource(R.string.build_abkp2_placeholder),
                    error = importError,
                    singleLine = false,
                    minLines = 3,
                )
                AbkButton(
                    onClick = {
                        runCatching { vm.parseBuildPlanCode(importCode, state.buildConfig) }
                            .onSuccess {
                                preview = it
                                importError = null
                            }
                            .onFailure { importError = it.message ?: "invalid" }
                    },
                    style = AbkButtonStyle.Secondary,
                    enabled = importCode.isNotBlank(),
                ) { AbkText(stringResource(R.string.build_parse)) }

                preview?.let { parsed ->
                    AbkDivider()
                    AbkText(parsed.plan.name, style = MaterialTheme.typography.titleMedium)
                    MutedText(buildPlanSummary(parsed.plan.config))
                    Row(horizontalArrangement = Arrangement.spacedBy(AbkSpacing.Sm)) {
                        AbkButton(
                            onClick = {
                                vm.importBuildPlanToCurrentConfig(parsed)
                                preview = null
                                importCode = ""
                            },
                            style = AbkButtonStyle.Primary,
                            size = AbkSize.Small,
                        ) { AbkText(stringResource(R.string.build_apply)) }
                        AbkButton(
                            onClick = {
                                vm.importBuildPlanToLibrary(parsed)
                                preview = null
                                importCode = ""
                            },
                            style = AbkButtonStyle.Soft,
                            size = AbkSize.Small,
                        ) { AbkText(stringResource(R.string.build_plans_import_library)) }
                    }
                }
            }
        }
    }

    renaming?.let { plan ->
        AbkDialog(
            title = stringResource(R.string.build_rename_plan),
            onDismissRequest = { renaming = null },
            actions = {
                AbkButton(onClick = { renaming = null }, style = AbkButtonStyle.Ghost) {
                    AbkText(stringResource(R.string.cancel))
                }
                AbkButton(
                    onClick = {
                        vm.renameBuildPlan(plan.id, renameText)
                        renaming = null
                    },
                    style = AbkButtonStyle.Primary,
                    enabled = renameText.isNotBlank(),
                ) { AbkText(stringResource(R.string.build_save)) }
            },
        ) {
            AbkTextField(
                value = renameText,
                onValueChange = { renameText = it },
                label = stringResource(R.string.build_plan_name),
            )
        }
    }

    deleting?.let { plan ->
        AbkDialog(
            title = stringResource(R.string.build_delete_plan),
            onDismissRequest = { deleting = null },
            actions = {
                AbkButton(onClick = { deleting = null }, style = AbkButtonStyle.Ghost) {
                    AbkText(stringResource(R.string.cancel))
                }
                AbkButton(
                    onClick = {
                        vm.deleteBuildPlan(plan.id)
                        deleting = null
                    },
                    style = AbkButtonStyle.Danger,
                ) { AbkText(stringResource(R.string.build_delete_plan)) }
            },
        ) {
            AbkText(stringResource(R.string.build_delete_plan_confirm, plan.name))
        }
    }

    sharePlan?.let { plan ->
        AbkShareScopeDialog(
            plan = plan,
            onDismiss = { sharePlan = null; shareCopied = false },
            copied = shareCopied,
            onShare = { scope ->
                val code = vm.shareBuildPlanCode(plan.config, plan.name, scope)
                onCopyCode(code)
                // The dialog stays open so the glyph can show the copy landed; the
                // snackbar carries the same message for anyone who cannot see it.
                shareCopied = true
            },
        )
    }
}

@Composable
private fun PlanRow(
    plan: BuildPlan,
    onApply: () -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(AbkSpacing.Xs),
    ) {
        AbkListItem(
            title = plan.name,
            description = formatEpochTimestamp(plan.updatedAt),
            onClick = onApply,
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AbkSpacing.Xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AbkButton(onClick = onApply, style = AbkButtonStyle.Soft, size = AbkSize.Small) {
                AbkText(stringResource(R.string.build_apply))
            }
            AbkButton(onClick = onShare, style = AbkButtonStyle.Soft, size = AbkSize.Small) {
                AbkText(stringResource(R.string.build_share_plan))
            }
            AbkIconButton(
                icon = AbkIcons.Edit,
                contentDescription = stringResource(R.string.build_rename_plan),
                onClick = onRename,
                size = AbkSize.Small,
            )
            AbkIconButton(
                icon = AbkIcons.Trash,
                contentDescription = stringResource(R.string.build_delete_plan),
                onClick = onDelete,
                size = AbkSize.Small,
            )
        }
    }
}

@Composable
private fun AbkShareScopeDialog(
    plan: BuildPlan,
    onDismiss: () -> Unit,
    onShare: (BuildPlanShareScope) -> Unit,
    copied: Boolean = false,
) {
    var scope by rememberSaveable { mutableStateOf(BuildPlanShareScope.FULL) }
    AbkDialog(
        title = stringResource(R.string.build_share_plan),
        onDismissRequest = onDismiss,
        actions = {
            AbkButton(onClick = onDismiss, style = AbkButtonStyle.Ghost) {
                AbkText(stringResource(R.string.cancel))
            }
            AbkButton(onClick = { onShare(scope) }, style = AbkButtonStyle.Primary) {
                // The glyph sits a little away from the label without changing the button's
                // size when it swaps from copy to check.
                AbkCopyGlyph(copied = copied, modifier = Modifier.padding(end = 6.dp))
                AbkText(
                    stringResource(if (copied) R.string.build_plan_share_copied else R.string.build_share),
                )
            }
        },
    ) {
        AbkText(plan.name, style = MaterialTheme.typography.titleMedium)
        val options = listOf(
            AbkOption(scopeKey(BuildPlanShareScope.FULL), stringResource(R.string.build_full_plan)),
            AbkOption(scopeKey(BuildPlanShareScope.FEATURES_ONLY), stringResource(R.string.build_features_only)),
        )
        AbkSegmented(
            options = options,
            selectedId = scopeKey(scope),
            onSelect = { id ->
                BuildPlanShareScope.entries.firstOrNull { scopeKey(it) == id }?.let { scope = it }
            },
        )
        MutedText(stringResource(R.string.build_share_plan_desc))
    }
}

/** A name the user can keep or replace; matches the plan's own target so two saves differ. */
@Composable
private fun defaultPlanName(config: KernelBuildConfig): String = when (config.buildTarget) {
    BUILD_TARGET_ONEPLUS -> "OnePlus ${config.onePlusDeviceManifest}"
    else -> "${config.androidVersion} / ${config.kernelVersion} ${config.subLevel}".trim()
}

@Composable
private fun buildPlanSummary(config: KernelBuildConfig): String = when (config.buildTarget) {
    BUILD_TARGET_ONEPLUS -> stringResource(
        R.string.build_oneplus_kernel_line,
        "${config.androidVersion} / ${config.kernelVersion}",
        config.onePlusCpu,
        config.onePlusDeviceManifest,
    )
    else -> stringResource(R.string.build_kernel_line, config.androidVersion, config.kernelVersion, config.subLevel)
}

private const val STRING_RES_IMPORT_DESC_FALLBACK = R.string.build_import_plan_desc

/** Stable option ids: the enum's name is already unique and needs no ordinal. */
private fun scopeKey(scope: BuildPlanShareScope): String = scope.name
