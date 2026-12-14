package com.abk.kernel.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.animation.animateContentSize
import com.abk.kernel.ui.components.rememberSectionMotion
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abk.kernel.R
import com.abk.kernel.data.model.BuildWorkspace
import com.abk.kernel.data.repository.Result
import com.abk.kernel.ui.components.AppButton
import com.abk.kernel.ui.components.AppDialog
import com.abk.kernel.ui.components.AppIconButton
import com.abk.kernel.ui.components.AppTextButton
import com.abk.kernel.viewmodel.MainUiState
import com.abk.kernel.viewmodel.MainViewModel

@Composable
internal fun WorkspaceReadOnlyBanner(state: MainUiState) {
    if (state.forkRepo == null || state.canSubmitBuild || state.repositoryLoading) return
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        color = colors.tertiaryContainer, contentColor = colors.onTertiaryContainer) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Default.Warning, null, Modifier.size(22.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.workspace_readonly), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.repository_read_only), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
internal fun WorkspaceRow(
    workspace: BuildWorkspace, active: Boolean, onSelect: () -> Unit,
    onEdit: (() -> Unit)? = null, onForget: (() -> Unit)? = null, compact: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    val custom = workspace.name.takeUnless { it == workspace.label || it.isBlank() }
    Surface(onClick = onSelect, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        color = if (compact) androidx.compose.ui.graphics.Color.Transparent else if (active) colors.secondaryContainer else colors.surfaceContainerHigh,
        contentColor = if (active && !compact) colors.onSecondaryContainer else colors.onSurface) {
        Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (compact) {
                Icon(if (active) Icons.Default.CheckCircle else Icons.Default.FolderOpen,
                    if (active) stringResource(R.string.workspace_active) else null,
                    Modifier.size(21.dp), tint = if (active) colors.primary else colors.onSurfaceVariant)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(custom ?: workspace.repository, style = MaterialTheme.typography.titleSmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (custom == null) workspace.branch else "${workspace.repository} · ${workspace.branch}",
                        color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            } else Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (active) {
                        Icon(Icons.Default.CheckCircle, stringResource(R.string.workspace_active),
                            Modifier.size(18.dp), tint = colors.primary)
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(custom ?: workspace.repository, style = MaterialTheme.typography.titleSmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (custom != null) Text(workspace.repository, style = MaterialTheme.typography.bodySmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CallSplit, null, Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(workspace.branch, style = MaterialTheme.typography.bodySmall,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            if (onEdit == null) {
                Icon(Icons.Default.ChevronRight, null, Modifier.padding(8.dp))
            } else {
                var menu by remember { mutableStateOf(false) }
                Box {
                    AppIconButton(onClick = { menu = true }) {
                        Icon(Icons.Default.MoreVert, stringResource(R.string.workspace_actions))
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (compact && active) DropdownMenuItem(
                            text = { Text(stringResource(R.string.workspace_details)) },
                            onClick = { menu = false; onSelect() })
                        DropdownMenuItem(text = { Text(stringResource(R.string.settings_edit)) },
                            onClick = { menu = false; onEdit() })
                        if (onForget != null) DropdownMenuItem(text = { Text(stringResource(R.string.workspace_forget)) },
                            onClick = { menu = false; onForget() })
                    }
                }
            }
        }
    }
}

@Composable
internal fun BuildRepositorySwitch(state: MainUiState, vm: MainViewModel, showBanner: Boolean = true) {
    var open by rememberSaveable(state.user?.login) { mutableStateOf(false) }
    var details by rememberSaveable(state.buildRepositoryLabel) { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var input by rememberSaveable { mutableStateOf("") }
    var branch by rememberSaveable { mutableStateOf("") }
    val current = state.buildRepositoryLabel
    val saved = state.workspaces.sortedByDescending { it.label == current }
    val active = saved.firstOrNull { it.label == current }
    val unsaved = state.forkRepo?.takeIf { active == null }?.let {
        BuildWorkspace("", it.fullName, state.buildBranch.orEmpty())
    }
    val hasList = saved.isNotEmpty() || unsaved != null

    fun edit(workspace: BuildWorkspace?) {
        name = workspace?.takeUnless { it.name == it.label }?.name.orEmpty()
        input = workspace?.repository.orEmpty()
        branch = workspace?.branch.orEmpty()
        adding = workspace == null || input.isBlank()
        editing = true
    }
    fun back() {
        when {
            editing && hasList -> editing = false
            details -> details = false
            else -> open = false
        }
    }

    AppTextButton(onClick = {
        editing = false
        details = false
        if (!hasList) {
            edit(BuildWorkspace("", state.attemptedRepository.orEmpty(), state.attemptedBranch.orEmpty()))
        }
        open = true
    }, enabled = !state.repositoryLoading) {
        Icon(Icons.Default.FolderOpen, null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.workspace_title))
        Icon(Icons.Default.ArrowDropDown, null)
    }
    if (open) {
        val depth = when {
            editing -> 2
            details -> 1
            else -> 0
        }
        AppDialog(
            onDismissRequest = ::back,
            title = {
                Text(stringResource(when {
                    editing && adding -> R.string.oobe_workspace_new
                    editing -> R.string.settings_edit
                    details -> R.string.workspace_details
                    else -> R.string.workspace_title
                }))
            },
            text = {
                val preview = com.abk.kernel.ui.components.rememberBackPreview(
                    enabled = depth > 0 && hasList, predictive = state.predictiveBackEnabled, onBack = ::back
                )
                val motion = rememberSectionMotion(depth, depth > 0)
                Box(Modifier.fillMaxWidth().then(preview).animateContentSize()) {
                    key(depth) {
                        Column(Modifier.fillMaxWidth().then(motion).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(if (editing) 12.dp else 2.dp)) {
                            when {
                                editing -> WorkspaceFields(name, input, branch, { name = it },
                                    { input = it; branch = "" }, { branch = it }, vm::buildBranches)
                                details -> WorkspaceHealthDetails(state, vm)
                                else -> {
                                    (active ?: unsaved)?.let { workspace ->
                                        WorkspaceRow(workspace, true, { details = true },
                                            onEdit = { edit(workspace) },
                                            onForget = active?.let { { vm.forgetWorkspace(it) } }, compact = true)
                                        if (saved.any { it.label != current }) HorizontalDivider()
                                    }
                                    saved.filterNot { it.label == current }.forEach { workspace ->
                                        key(workspace.label) {
                                            WorkspaceRow(workspace, false, onSelect = {
                                                open = false
                                                vm.selectBuildRepository(workspace.repository, workspace.branch)
                                            }, onEdit = { edit(workspace) },
                                                onForget = { vm.forgetWorkspace(workspace) }, compact = true)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            dismissButton = {
                AppTextButton(onClick = ::back) {
                    Text(stringResource(if (depth > 0 && hasList) R.string.back else R.string.cancel))
                }
            },
            confirmButton = {
                when {
                    editing -> AppButton(onClick = {
                        open = false
                        vm.saveWorkspace(input.trim(), branch.trim(), name)
                    }, enabled = input.isNotBlank() && !state.repositoryLoading) {
                        Text(stringResource(R.string.workspace_save))
                    }
                    details -> AppTextButton(onClick = { edit(active ?: unsaved) }) {
                        Text(stringResource(R.string.settings_edit))
                    }
                    else -> AppTextButton(onClick = { edit(null) }) {
                        Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                        Text(stringResource(R.string.oobe_workspace_new))
                    }
                }
            }
        )
    }
    if (showBanner) WorkspaceNotice(state) {
        editing = false
        details = true
        open = true
    }
    state.repositoryError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    if (showBanner) WorkspaceReadOnlyBanner(state)
}

@Composable
internal fun WorkspaceFields(
    name: String, input: String, branch: String,
    onName: (String) -> Unit, onInput: (String) -> Unit, onBranch: (String) -> Unit,
    listBranches: suspend (String) -> Result<List<String>>
) {
    var expanded by remember(input) { mutableStateOf(false) }
    var branches by remember(input) { mutableStateOf<List<String>?>(null) }
    var error by remember(input) { mutableStateOf<String?>(null) }
    LaunchedEffect(expanded, input) {
        if (expanded && branches == null) {
            error = null
            when (val result = listBranches(input.trim())) {
                is Result.Success -> branches = result.data
                is Result.Error -> {
                    error = result.message
                    expanded = false
                }
                Result.Loading -> Unit
            }
        }
    }
    OutlinedTextField(value = input, onValueChange = { onInput(it) },
        label = { Text(stringResource(R.string.repository_input)) },
        placeholder = { Text("owner/repository") },
        singleLine = true, modifier = Modifier.fillMaxWidth())
    Box {
        OutlinedTextField(
            value = branch, onValueChange = { onBranch(it) },
            label = { Text(stringResource(R.string.repository_branch)) },
            supportingText = { Text(stringResource(R.string.repository_help)) },
            placeholder = { Text(stringResource(R.string.repository_default_branch)) },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
            trailingIcon = {
                AppIconButton(onClick = { expanded = true }, enabled = input.isNotBlank()) {
                    Icon(Icons.Default.ArrowDropDown, stringResource(R.string.repository_branch))
                }
            }
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false },
            modifier = Modifier.heightIn(max = 280.dp)) {
            if (branches == null) {
                DropdownMenuItem(text = { Text(stringResource(R.string.loading)) }, onClick = {}, enabled = false)
            } else {
                DropdownMenuItem(text = { Text(stringResource(R.string.repository_default_branch)) },
                    onClick = { onBranch(""); expanded = false })
                branches.orEmpty().forEach { ref ->
                    DropdownMenuItem(text = { Text(ref) }, onClick = { onBranch(ref); expanded = false })
                }
            }
        }
    }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    OutlinedTextField(value = name, onValueChange = { onName(it.take(64)) },
        label = { Text(stringResource(R.string.workspace_name)) },
        singleLine = true, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun WorkspaceNotice(state: MainUiState, onDetails: () -> Unit) {
    if (state.forkRepo == null || state.repositoryLoading) return
    val health = state.health
    val problem = health.overlayError ?: health.workflowError ?: health.registrationError
        ?: if (health.actionsEnabled == false) stringResource(R.string.ws_disabled) else null
    if (problem == null && state.behindBy == 0) return
    val colors = MaterialTheme.colorScheme
    val accent = if (problem == null) colors.primary else colors.error
    val title = when {
        health.overlayError != null -> R.string.ws_overlay_attention
        problem != null -> R.string.ws_workflow_attention
        else -> R.string.ws_check
    }
    Surface(onClick = onDetails, modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLowest,
        border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = .22f))) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(shape = androidx.compose.foundation.shape.CircleShape, color = accent.copy(alpha = .1f)) {
                Icon(if (problem == null) Icons.Default.Sync else Icons.Default.ErrorOutline,
                    null, Modifier.padding(8.dp).size(20.dp), tint = accent)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
                Text(if (health.upstreamOverlay) stringResource(R.string.ws_available)
                    else problem?.substringBefore('\n') ?: stringResource(R.string.sync_behind_commits, state.behindBy),
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Default.ChevronRight, stringResource(R.string.workspace_details),
                Modifier.size(20.dp), tint = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun WorkspaceHealthDetails(state: MainUiState, vm: MainViewModel) {
    val repo = state.forkRepo ?: return
    val health = state.health
    val issue = health.overlayError ?: health.workflowError ?: health.registrationError
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    val base = "https://github.com/${repo.fullName}"
    var confirm by remember(state.buildRepositoryLabel) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.large, color = colors.primaryContainer) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Default.FolderOpen, null, Modifier.size(28.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(repo.fullName, style = MaterialTheme.typography.titleMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CallSplit, null, Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(state.buildBranch.orEmpty(), style = MaterialTheme.typography.bodySmall)
                }
                if (!state.canSubmitBuild) Text(stringResource(R.string.workspace_readonly),
                    style = MaterialTheme.typography.labelMedium)
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLowest) {
        Column {
            WorkspaceStatusRow("Overlay", state.buildOverlay?.let { stringResource(R.string.ws_ok) }
                ?: stringResource(R.string.settings_unknown), state.buildOverlay != null,
                Icons.Default.Refresh, stringResource(R.string.repository_reload)) { vm.checkFork(false) }
            HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = colors.outlineVariant)
            WorkspaceStatusRow("GitHub Actions", stringResource(when (health.actionsEnabled) {
                true -> R.string.runtime_enabled
                false -> R.string.runtime_disabled
                null -> R.string.settings_unknown
            }), health.actionsEnabled, Icons.Default.OpenInNew, "GitHub Actions") {
                uri.openUri("$base/actions")
            }
            issue?.let {
                Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Warning, null, Modifier.size(18.dp), tint = colors.error)
                    Text(it, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(if (repo.parent != null) R.string.settings_upstream_repository else R.string.ws_check),
            Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = colors.primary)
        AppIconButton(onClick = vm::checkWorkspaceUpdates) {
            Icon(Icons.Default.Sync, stringResource(R.string.ws_check), tint = colors.primary)
        }
    }
    if (repo.parent != null || health.overlayError != null) Surface(Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLowest) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (health.upstreamOverlay) Text(stringResource(R.string.ws_available))
            if (health.overlayError != null && repo.parent == null) {
                AppTextButton(onClick = {
                    uri.openUri("https://github.com/${com.abk.kernel.BuildConfig.SOURCE_REPO_OWNER}/${com.abk.kernel.BuildConfig.SOURCE_REPO_NAME}/blob/${com.abk.kernel.BuildConfig.SOURCE_REPO_DEFAULT_BRANCH}/docs/build-overlay-v4.md")
                }) { Text("Overlay SDK") }
            }
            if (state.behindBy > 0) {
                Text(stringResource(R.string.sync_behind_commits, state.behindBy))
                if (health.ahead > 0) Text(stringResource(R.string.ws_diverged, health.ahead))
                if (health.changes.isNotEmpty()) Text(health.changes.take(4).joinToString("\n"),
                    style = MaterialTheme.typography.bodySmall)
            }
            val parent = repo.parent
            if (parent != null) {
                if (health.upstreamError != null) Text(stringResource(R.string.ws_unknown) + " · " + health.upstreamError)
                Surface(onClick = {
                    val ref = android.net.Uri.encode(state.buildBranch)
                    uri.openUri(if (health.upstreamError != null) "https://github.com/${parent.fullName}"
                        else "$base/compare/$ref...${parent.ownerLogin}:$ref")
                }, color = androidx.compose.ui.graphics.Color.Transparent) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Default.CallSplit, null, Modifier.size(20.dp), tint = colors.primary)
                        Column(Modifier.weight(1f)) {
                            Text(parent.fullName, style = MaterialTheme.typography.titleSmall)
                            Text(stringResource(R.string.ws_changes), style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant)
                        }
                        Icon(Icons.Default.OpenInNew, null, Modifier.size(18.dp))
                    }
                }
                if (state.behindBy > 0 && state.canSubmitBuild && health.upstreamError == null) {
                    AppButton(onClick = { confirm = true }, enabled = !state.repositoryLoading && !state.buildQueueProcessing) {
                        Text(stringResource(R.string.sync_action))
                    }
                }
            }
        }
    }
    if (confirm) AppDialog(onDismissRequest = { confirm = false },
        title = { Text(stringResource(R.string.sync_title)) },
        text = { Text(stringResource(R.string.ws_sync_confirm, state.buildRepositoryLabel.orEmpty())) },
        confirmButton = { AppButton(onClick = { confirm = false; vm.syncFork() }) { Text(stringResource(R.string.sync_action)) } },
        dismissButton = { AppTextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } })
}

@Composable
private fun WorkspaceStatusRow(
    title: String, status: String, healthy: Boolean?,
    action: androidx.compose.ui.graphics.vector.ImageVector, actionLabel: String, onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val (icon, tint) = when (healthy) {
            true -> Icons.Default.CheckCircle to colors.primary
            false -> Icons.Default.Warning to colors.error
            null -> Icons.Default.Info to colors.onSurfaceVariant
        }
        Icon(icon, null, Modifier.size(20.dp), tint = tint)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(status, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        AppIconButton(onClick = onClick) {
            Icon(action, actionLabel, Modifier.size(20.dp), tint = colors.primary)
        }
    }
}
