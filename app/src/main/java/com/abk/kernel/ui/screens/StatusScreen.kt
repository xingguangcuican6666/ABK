package com.abk.kernel.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.abk.kernel.BuildConfig
import com.abk.kernel.R
import com.abk.kernel.data.model.isActive
import com.abk.kernel.data.model.isManagerBuild
import com.abk.kernel.data.model.isKernelBuild
import com.abk.kernel.data.model.WorkflowRun
import com.abk.kernel.ui.blur.BlurScreenScaffold
import com.abk.kernel.ui.components.AbkScreenHorizontalPadding
import com.abk.kernel.ui.components.AppHeroCard
import com.abk.kernel.ui.components.AppIconButton
import com.abk.kernel.ui.components.AppOutlinedButton
import com.abk.kernel.ui.components.AppSectionCard
import com.abk.kernel.ui.components.AppSpinner
import com.abk.kernel.ui.components.AppStatusChip
import com.abk.kernel.ui.components.HomeTopBar
import com.abk.kernel.ui.components.ShimmerLinearProgress
import com.abk.kernel.ui.theme.appPageBackgroundColor
import com.abk.kernel.ui.theme.uiSurfaceColor
import com.abk.kernel.utils.RootUtils
import com.abk.kernel.viewmodel.MainUiState
import com.abk.kernel.viewmodel.MainViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatusScreen(
    vm: MainViewModel,
    outerPadding: PaddingValues = PaddingValues(0.dp),
    runtimeNavigationEnabled: Boolean = false,
    onToggleRuntimeNavigation: () -> Unit = {}
) {
    val state by vm.uiState.collectAsState()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())

    LaunchedEffect(state.buildRepositoryLabel) { vm.loadRecentRuns() }

    BlurScreenScaffold(
        blurConfig = state.blurConfig,
        containerColor = appPageBackgroundColor(uiSurfaceColor(MaterialTheme.colorScheme.surface)),
        topBar = {
            HomeTopBar(
                onSwitch = onToggleRuntimeNavigation,
                switchLabel = stringResource(if (runtimeNavigationEnabled) R.string.nav_status else R.string.nav_home),
                scrollBehavior = scrollBehavior,
                enableBlur = state.blurEnabled
            )
        }
    ) { topBarHeight ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = AbkScreenHorizontalPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Spacer(Modifier.height(topBarHeight))
            val ksuVersion = remember(state.rootGranted) {
                if (state.rootGranted) RootUtils.getKsuVersion() else "N/A"
            }
            val kernelVersion = remember(state.rootGranted) {
                RootUtils.getKernelVersion()
            }

            StatusOverview(state, ksuVersion, onRequestRoot = { vm.requestRoot() })

            val kernelArtifacts = state.artifacts.filter { state.workspaceRules.kernelArtifact(it.name) }
                .map { it.runId }.toSet()
            val kernels = state.recentRuns.filter { it.isKernelBuild() || it.id in kernelArtifacts }
            val active = (state.activeBuildRuns.filter { it.isKernelBuild() || it.isManagerBuild() } +
                kernels).distinctBy { it.id }.filter { it.isActive() }
            val history = kernels.filter { run ->
                run.status == "completed" && active.none { it.id == run.id }
            }.sortedByDescending { it.createdAt }.take(5)

            if (active.isNotEmpty()) {
                AppSectionCard(title = stringResource(R.string.build_queue_title),
                    icon = Icons.Default.RunCircle) {
                    active.forEach { run ->
                        key(run.id) {
                            RunListItem(run, run.id in state.cancellingWorkflowRunIds, state.canSubmitBuild) {
                                vm.cancelWorkflowRun(run.id)
                            }
                            val progress = state.buildProgressByRunId[run.id]
                            if (run.status == "in_progress" && progress != null && progress.totalSteps > 0) {
                                val fraction by animateFloatAsState(
                                    targetValue = (progress.percent / 100f).coerceIn(0f, 1f),
                                    animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                                    label = "run-progress"
                                )
                                ShimmerLinearProgress(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                                Text("${progress.percent}%  ${progress.currentStep}",
                                    style = MaterialTheme.typography.bodySmall, maxLines = 2,
                                    overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            state.user?.let { user ->
                val workspace = state.workspaces.firstOrNull { it.label == state.buildRepositoryLabel }
                val customName = workspace?.let { it.name.takeUnless { name -> name.isBlank() || name == it.label } }
                dev.abk.ui.AbkPanel {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AccountRepositoryRow(
                            avatarUrl = user.avatarUrl,
                            title = customName ?: state.forkRepo?.fullName ?: user.login,
                            repository = (if (customName != null) state.buildRepositoryLabel else state.buildBranch)
                                ?: stringResource(R.string.status_no_fork),
                            modifier = Modifier.weight(1f)
                        )
                        BuildRepositorySwitch(state, vm, showBanner = false)
                    }
                    state.health.overlayError?.let { StatusRow(Icons.Default.Warning, it, true) }
                    if (state.behindBy > 0) {
                        StatusRow(Icons.Default.Warning, stringResource(R.string.status_fork_behind, state.behindBy), true)
                    }
                }
                WorkspaceReadOnlyBanner(state)
            }

            if (history.isNotEmpty()) {
                var expanded by rememberSaveable(state.buildRepositoryLabel) { mutableStateOf(false) }
                AppSectionCard(
                    title = stringResource(R.string.status_recent_runs_title),
                    icon = Icons.Default.History,
                    trailingContent = {
                        if (history.size > 2) AppIconButton(onClick = { expanded = !expanded }) {
                            Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                stringResource(if (expanded) R.string.runtime_details_hide else R.string.runtime_build_details_button))
                        }
                    }
                ) {
                    Column(Modifier.animateContentSize()) {
                        history.take(if (expanded) 5 else 2).forEach { run ->
                            RunListItem(run)
                        }
                    }
                }
            }

            var showDevice by rememberSaveable { mutableStateOf(false) }
            dev.abk.ui.AbkPanel {
                Row(Modifier.fillMaxWidth().clickable { showDevice = !showDevice }.heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Default.Memory, null, tint = MaterialTheme.colorScheme.primary)
                    Text(stringResource(R.string.status_kernel), style = MaterialTheme.typography.titleSmall)
                    Text(kernelVersion.substringBefore('-'), Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Icon(if (showDevice) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                }
                AnimatedVisibility(showDevice) {
                    Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        DeviceInfoRow(Icons.Default.Memory, stringResource(R.string.status_kernel), kernelVersion, false)
                        DeviceInfoRow(Icons.Default.Shield, "KSU", ksuVersion, false)
                    }
                }
            }
            Spacer(Modifier.height(80.dp + outerPadding.calculateBottomPadding()))
        }
    }
}

@Composable
private fun DeviceInfoRow(
    icon: ImageVector,
    label: String,
    value: String,
    isError: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(18.dp)
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AccountRepositoryRow(
    avatarUrl: String,
    title: String,
    repository: String,
    modifier: Modifier
) {
    Row(
        modifier = modifier.padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AsyncImage(
            model = avatarUrl,
            contentDescription = null,
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = repository,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun StatusOverview(state: MainUiState, ksuVersion: String, onRequestRoot: () -> Unit) {
    AppHeroCard(
        title = if (state.rootGranted) stringResource(R.string.status_working) else stringResource(R.string.status_partially_active),
        subtitle = if (state.rootGranted) {
            stringResource(R.string.status_version, BuildConfig.VERSION_NAME)
        } else {
            stringResource(R.string.status_version_build_download, BuildConfig.VERSION_NAME)
        },
        icon = if (state.rootGranted) Icons.Default.CheckCircleOutline else Icons.Default.Info,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        badge = {
            AppStatusChip(
                label = if (state.rootGranted) stringResource(R.string.status_root_authorized) else stringResource(R.string.status_root_unauthorized),
                icon = if (state.rootGranted) Icons.Default.Lock else Icons.Default.LockOpen,
                color = if (state.rootGranted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
            )
            if (state.rootGranted && ksuVersion != "N/A") {
                AppStatusChip(label = "KSU · $ksuVersion", icon = Icons.Default.Shield,
                    color = MaterialTheme.colorScheme.secondary)
            }
        }
    ) {
        dev.abk.ui.AbkContours(
            progress = if (state.activeBuildRuns.isNotEmpty()) 1f else .35f,
            modifier = Modifier.fillMaxWidth().height(44.dp)
        )
        if (!state.rootGranted) {
            AppOutlinedButton(
                onClick = onRequestRoot,
                enabled = !state.isLoading,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (state.isLoading) {
                    AppSpinner(Modifier.size(24.dp))
                } else {
                    Icon(Icons.Default.Lock, null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.grant_root))
                }
            }
        }
    }
}

@Composable
private fun StatusRow(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, isError: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(
            icon, null,
            tint = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun RunListItem(
    run: WorkflowRun,
    cancelling: Boolean = false,
    canCancel: Boolean = false,
    onCancel: () -> Unit = {}
) {
    val context = LocalContext.current
    Row(
        modifier = Modifier.fillMaxWidth().clickable {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(run.htmlUrl))) }
        }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                run.displayTitle ?: run.name ?: "#${run.runNumber}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
            Text(
                "#${run.runNumber}  ·  ${run.createdAt.take(10)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        val (color, label) = when {
            run.status == "completed" && run.conclusion == "success" ->
                MaterialTheme.colorScheme.primary to stringResource(R.string.status_success)
            run.status == "completed" && run.conclusion == "cancelled" ->
                MaterialTheme.colorScheme.outline to stringResource(R.string.status_cancelled_label)
            run.conclusion in setOf("failure", "timed_out", "action_required", "startup_failure") ->
                MaterialTheme.colorScheme.error to stringResource(R.string.status_failure)
            run.status == "in_progress" ->
                MaterialTheme.colorScheme.tertiary to stringResource(R.string.status_in_progress)
            run.isActive() -> MaterialTheme.colorScheme.outline to stringResource(R.string.status_queued)
            else -> MaterialTheme.colorScheme.outline to stringResource(R.string.build_queue_done)
        }
        Badge(containerColor = color.copy(alpha = 0.15f)) {
            Text(label, color = color, style = MaterialTheme.typography.labelSmall)
        }
        if (canCancel && run.isActive()) {
            AppIconButton(onClick = onCancel, enabled = !cancelling) {
                if (cancelling) {
                    AppSpinner(
                        modifier = Modifier.size(18.dp),
                        color = MaterialTheme.colorScheme.error
                    )
                } else {
                    Icon(
                        Icons.Default.Cancel,
                        contentDescription = stringResource(R.string.status_cancel_workflow),
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}
