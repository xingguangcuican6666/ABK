package com.abk.kernel.ui.screens

import androidx.compose.foundation.layout.Column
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
internal fun BuildRepositorySwitch(state: MainUiState, select: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    var input by rememberSaveable(state.user?.login) { mutableStateOf("") }
    AppTextButton(onClick = {
        input = state.forkRepo?.name.orEmpty()
        open = true
    }, enabled = !state.repositoryLoading) {
        Text(stringResource(R.string.repository_switch))
    }
    if (open) AppDialog(
        onDismissRequest = { open = false },
        title = { Text(stringResource(R.string.repository_switch)) },
        text = {
            Column {
                Text(stringResource(R.string.repository_help))
                OutlinedTextField(value = input, onValueChange = { input = it },
                    label = { Text(stringResource(R.string.repository_input)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            AppButton(onClick = { open = false; select(input.trim()) },
                enabled = input.isNotBlank() && !state.repositoryLoading) {
                Text(stringResource(R.string.confirm))
            }
        },
        dismissButton = {
            AppTextButton(onClick = { open = false }) { Text(stringResource(R.string.cancel)) }
        }
    )
    state.repositoryError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}
