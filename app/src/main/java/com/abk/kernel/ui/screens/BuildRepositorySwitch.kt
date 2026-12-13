package com.abk.kernel.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.ui.unit.dp
import com.abk.kernel.data.repository.Result
import com.abk.kernel.ui.components.AppIconButton
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.abk.kernel.R
import com.abk.kernel.ui.components.AppButton
import com.abk.kernel.ui.components.AppDialog
import com.abk.kernel.ui.components.AppTextButton
import com.abk.kernel.viewmodel.MainUiState

@Composable
internal fun BuildRepositorySwitch(
    state: MainUiState,
    select: (String, String) -> Unit,
    listBranches: suspend (String) -> Result<List<String>>
) {
    var open by rememberSaveable { mutableStateOf(false) }
    var input by rememberSaveable(state.user?.login) { mutableStateOf("") }
    var branch by rememberSaveable(state.user?.login) { mutableStateOf("") }
    AppTextButton(onClick = {
        input = state.attemptedRepository ?: state.forkRepo?.fullName.orEmpty()
        branch = if (state.attemptedRepository != null) state.attemptedBranch.orEmpty() else state.branchOverride.orEmpty()
        open = true
    }, enabled = !state.repositoryLoading) {
        Text(stringResource(R.string.repository_switch))
    }
    if (open) AppDialog(
        onDismissRequest = { open = false },
        title = { Text(stringResource(R.string.repository_switch)) },
        text = {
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
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.repository_help))
                OutlinedTextField(value = input, onValueChange = { input = it; branch = "" },
                    label = { Text(stringResource(R.string.repository_input)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                Box {
                    OutlinedTextField(
                        value = branch, onValueChange = { branch = it },
                        label = { Text(stringResource(R.string.repository_branch)) },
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
                                onClick = { branch = ""; expanded = false })
                            branches.orEmpty().forEach { name ->
                                DropdownMenuItem(text = { Text(name) }, onClick = { branch = name; expanded = false })
                            }
                        }
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            AppButton(onClick = { open = false; select(input.trim(), branch.trim()) },
                enabled = input.isNotBlank() && !state.repositoryLoading) {
                Text(stringResource(R.string.confirm))
            }
        },
        dismissButton = {
            AppTextButton(onClick = { open = false }) { Text(stringResource(R.string.cancel)) }
        }
    )
    state.repositoryError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    if (state.forkRepo != null && !state.canSubmitBuild) {
        Text(stringResource(R.string.repository_read_only), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
