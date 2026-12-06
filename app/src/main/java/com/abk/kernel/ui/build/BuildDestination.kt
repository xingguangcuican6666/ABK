package com.abk.kernel.ui.build

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.abk.kernel.R
import com.abk.kernel.data.model.BuildQueueItemStatus
import com.abk.kernel.data.model.BuildStatus
import com.abk.kernel.ui.common.AbkPage
import com.abk.kernel.ui.common.MutedText
import com.abk.kernel.ui.settings.SettingsCategory
import com.abk.kernel.viewmodel.MainUiState
import com.abk.kernel.viewmodel.MainViewModel
import io.github.xingguangcuican6666.abk.ui.components.AbkAlert
import io.github.xingguangcuican6666.abk.ui.components.AbkButton
import io.github.xingguangcuican6666.abk.ui.components.AbkButtonStyle
import io.github.xingguangcuican6666.abk.ui.components.AbkIconButton
import io.github.xingguangcuican6666.abk.ui.components.AbkSize
import io.github.xingguangcuican6666.abk.ui.components.AbkText
import io.github.xingguangcuican6666.abk.ui.icons.AbkIcons
import io.github.xingguangcuican6666.abk.ui.theme.AbkSpacing
import io.github.xingguangcuican6666.abk.ui.theme.AbkTone

/**
 * 构建：表单由所选构建仓库的 `abk/buildui.yml` 决定，没有内置兜底。
 *
 * 读不到或解析失败时页面只显示错误与「重新加载 / 更换仓库」，不退回旧的五步向导。
 */
@Composable
fun BuildDestination(
    vm: MainViewModel,
    state: MainUiState,
    onChildPageVisibleChange: (Boolean) -> Unit,
    openPlansRequest: Boolean = false,
    onOpenPlansRequestConsumed: () -> Unit = {},
    onCopyText: (String, Int) -> Unit = { _, _ -> },
    onOpenSettingsCategory: (String) -> Unit = {},
) {
    val config = state.buildConfig
    val spec = state.buildSpec
    // There is no built-in fallback: without the repository's form the page cannot submit.
    val locationRepo = state.buildRepo ?: state.forkRepo
    val repoLabel = locationRepo?.fullName.orEmpty()
    val branchLabel = state.buildBranch.ifBlank {
        state.buildRepo?.defaultBranch ?: state.forkRepo?.defaultBranch ?: "main"
    }
    var childPage by rememberSaveable { mutableStateOf<BuildChildPage?>(null) }
    var submitting by rememberSaveable { mutableStateOf(false) }
    // The dispatch has no completion callback: stop the spinner once a run starts or an error arrives.
    LaunchedEffect(state.kernelBuildStatus, state.managerBuildStatus, state.error) {
        if (submitting && (
                state.kernelBuildStatus == BuildStatus.IN_PROGRESS ||
                    state.managerBuildStatus == BuildStatus.IN_PROGRESS ||
                    state.error != null
                )
        ) {
            submitting = false
        }
    }
    // With a form, submitting before its answers are merged would send an empty dispatch.
    val specReady = config.dynamicWorkflow == spec?.workflow
    val canBuild = state.isLoggedIn && state.forkRepo != null && !state.buildSpecLoading && specReady &&
        spec != null

    // Read once per visit: the spec follows the repository and branch picked in settings.
    LaunchedEffect(state.buildRepo?.fullName, state.buildBranch) { vm.refreshBuildSpec() }

    LaunchedEffect(openPlansRequest) {
        if (openPlansRequest) {
            childPage = BuildChildPage.Plans
            onOpenPlansRequestConsumed()
        }
    }
    // A system back press leaves a child page first; the page itself has nothing to walk back.
    BackHandler(enabled = childPage != null) { childPage = null }
    LaunchedEffect(childPage) { onChildPageVisibleChange(childPage != null) }

    when (childPage) {
        BuildChildPage.Plans -> {
            BuildPlansPage(
                vm = vm,
                state = state,
                onBack = { childPage = null },
                onCopyCode = { code -> onCopyText(code, R.string.build_plan_share_copied) },
            )
            return
        }
        BuildChildPage.ModuleRepos -> {
            ModuleReposPage(
                vm = vm,
                state = state,
                currentPatchModules = config.patchModules,
                onBack = { childPage = null },
                // The page hands back the whole `|`-separated value already; keep picking
                // more modules and close on back instead of after the first pick.
                onPatchModulesChange = { merged ->
                    vm.updateBuildConfig(config.copy(patchModules = merged))
                },
            )
            return
        }
        null -> Unit
    }

    AbkPage(
        title = stringResource(R.string.build_title),
        eyebrow = spec?.workflow.orEmpty(),
        description = stringResource(R.string.build_spec_hero_desc),
        topBarActions = {
            AbkIconButton(
                icon = AbkIcons.Controls,
                contentDescription = stringResource(R.string.build_plans_open),
                onClick = { childPage = BuildChildPage.Plans },
                size = AbkSize.Small,
            )
        },
    ) {
        // Without an account and a fork there is no repository to read a form from; the form
        // itself only says so once those two exist.
        if (!state.isLoggedIn || state.forkRepo == null) {
            AbkAlert(
                title = stringResource(
                    if (state.isLoggedIn) R.string.build_fork_required_title else R.string.build_login_required_title
                ),
                message = stringResource(
                    if (state.isLoggedIn) R.string.build_fork_required_desc else R.string.build_login_required_desc
                ),
                tone = if (state.isLoggedIn) AbkTone.Warning else AbkTone.Info,
                actions = {
                    AbkButton(
                        onClick = { if (state.isLoggedIn) vm.openBuildOobe() else vm.openLoginOobe() },
                        style = AbkButtonStyle.Primary,
                    ) {
                        AbkText(
                            stringResource(
                                if (state.isLoggedIn) R.string.fork_action else R.string.login_github
                            )
                        )
                    }
                },
            )
        } else {
            BuildFormBody(
                config = config,
                spec = spec,
                loading = state.buildSpecLoading,
                error = state.buildSpecError,
                formEnabled = state.isLoggedIn && state.forkRepo != null && !state.buildSpecLoading,
                isLoadingRepository = state.buildTargetLoading,
                repositoryLabel = repoLabel,
                branchLabel = branchLabel,
                onInputChange = vm::setBuildSpecInput,
                onRetry = { vm.refreshBuildSpec(force = true) },
                onChangeRepository = { onOpenSettingsCategory(SettingsCategory.Build.name) },
            )

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AbkSpacing.Md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // The form has no steps to walk; the button submits everything it holds.
                AbkButton(
                    onClick = {
                        submitting = true
                        vm.dispatchBuild(config)
                    },
                    modifier = Modifier.weight(1f),
                    style = AbkButtonStyle.Primary,
                    size = AbkSize.Large,
                    enabled = canBuild && !submitting,
                    loading = submitting,
                    loadingDescription = stringResource(R.string.build_running),
                ) { AbkText(stringResource(R.string.build_submit)) }
            }

            if (state.buildQueue.isNotEmpty()) {
                MutedText(
                    stringResource(R.string.build_queue_summary, state.buildQueue.size, state.buildQueue.count { it.status == BuildQueueItemStatus.PENDING })
                )
            }
        }
    }
}

/** The build page's own child pages; both are opened from this page and return here. */
private enum class BuildChildPage { Plans, ModuleRepos }
