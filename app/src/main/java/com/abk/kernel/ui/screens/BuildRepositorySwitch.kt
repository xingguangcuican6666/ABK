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
    onEdit: (() -> Unit)? = null, onForget: (() -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    val custom = workspace.name.takeUnless { it == workspace.label || it.isBlank() }
    Surface(onClick = onSelect, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        color = if (active) colors.secondaryContainer else colors.surfaceContainerHigh,
        contentColor = if (active) colors.onSecondaryContainer else colors.onSurface) {
        Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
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
    var adding by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var input by rememberSaveable { mutableStateOf("") }
    var branch by rememberSaveable { mutableStateOf("") }
    val current = state.buildRepositoryLabel
    val saved = state.workspaces.sortedByDescending { it.label == current }
    val active = saved.firstOrNull { it.label == current }
    val unsaved = state.forkRepo?.takeIf { active == null && state.buildOverlay != null }?.let {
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
        if (editing && hasList) editing = false else open = false
    }

    AppTextButton(onClick = {
        editing = false
        if (!hasList || state.repositoryError != null) {
            edit(BuildWorkspace("", state.attemptedRepository.orEmpty(), state.attemptedBranch.orEmpty()))
        }
        open = true
    }, enabled = !state.repositoryLoading) {
        Icon(Icons.Default.FolderOpen, null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.workspace_title))
        Icon(Icons.Default.ArrowDropDown, null)
    }
    if (open) AppDialog(
        onDismissRequest = ::back,
        title = { Text(stringResource(if (!editing) R.string.workspace_title
            else if (adding) R.string.oobe_workspace_new else R.string.workspace_details)) },
        text = {
            val preview = com.abk.kernel.ui.components.rememberBackPreview(
                enabled = editing && hasList, predictive = state.predictiveBackEnabled, onBack = ::back
            )
            val sectionMotion = rememberSectionMotion(editing, editing)
            Box(Modifier.fillMaxWidth().then(preview).animateContentSize()) {
                key(editing) {
                    Column(Modifier.fillMaxWidth().then(sectionMotion).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (editing) {
                            WorkspaceFields(name, input, branch, { name = it }, { input = it; branch = "" },
                                { branch = it }, vm::buildBranches)
                        } else {
                            unsaved?.let { WorkspaceRow(it, true, { edit(it) }, onEdit = { edit(it) }) }
                            saved.forEach { workspace ->
                                key(workspace.label) {
                                    WorkspaceRow(workspace, workspace.label == current, onSelect = {
                                        open = false
                                        if (workspace.label != current || state.repositoryError != null)
                                            vm.selectBuildRepository(workspace.repository, workspace.branch)
                                    }, onEdit = { edit(workspace) }, onForget = { vm.forgetWorkspace(workspace) })
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (editing) {
                AppButton(onClick = { open = false; vm.saveWorkspace(input.trim(), branch.trim(), name) },
                    enabled = input.isNotBlank() && !state.repositoryLoading) {
                    Text(stringResource(R.string.workspace_save))
                }
            } else {
                AppButton(onClick = { edit(null) }) {
                    Icon(Icons.Default.Add, null)
                    Text(stringResource(R.string.add))
                }
            }
        },
        dismissButton = {
            AppTextButton(onClick = ::back) {
                Text(stringResource(if (editing && hasList) R.string.back else R.string.cancel))
            }
        }
    )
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
