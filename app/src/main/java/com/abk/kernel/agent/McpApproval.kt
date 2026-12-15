package com.abk.kernel.agent

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import com.abk.kernel.ui.components.AppSectionCard
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.abk.kernel.R
import androidx.compose.ui.window.DialogProperties
import com.abk.kernel.viewmodel.MainUiState
import com.abk.kernel.viewmodel.MainViewModel
import kotlinx.coroutines.delay

internal object McpApproval {
    @Volatile var model: MainViewModel? = null
        private set
    private class Pending(val state: MainUiState, val draft: McpBuild, val session: String, timeout: Int) {
        val deadline = android.os.SystemClock.elapsedRealtime() + timeout * 1000L
        fun valid(vm: MainViewModel): Boolean {
            val now = vm.uiState.value
            return McpSession.settings(vm.getApplication()).allows(McpAccess.SUBMIT) &&
                vm === model && session == McpSession.token.value && !McpSession.busy.value &&
                android.os.SystemClock.elapsedRealtime() < deadline && now.isLoggedIn && now.canSubmitBuild &&
                !now.repositoryLoading && now.health.actionsEnabled != false && now.user == state.user &&
                now.forkRepo?.id == state.forkRepo?.id && now.buildRepositoryLabel == draft.workspace &&
                now.buildOverlay == state.buildOverlay && now.buildConfig == state.buildConfig && now.buildPlans == state.buildPlans
        }
    }

    private var pending by mutableStateOf<Pending?>(null)
    @Volatile var status: Map<String, String> = mapOf("status" to "idle")
        private set

    fun reset() {
        pending = null
        status = mapOf("status" to "idle")
    }

    fun request(vm: MainViewModel, state: MainUiState, draft: McpBuild, session: String): Map<String, String> {
        val item = Pending(state, draft, session, McpSession.settings(vm.getApplication()).timeoutSeconds)
        if (!item.valid(vm)) throw McpFailure("Workspace or session changed")
        if (pending != null) throw McpFailure("Already awaiting approval")
        pending = item
        status = mapOf("status" to "awaiting_phone_approval")
        return status
    }

    @Composable
    fun Host(vm: MainViewModel) {
        DisposableEffect(vm) {
            model = vm
            onDispose {
                if (model === vm) {
                    model = null
                    if (pending != null) {
                        pending = null
                        status = mapOf("status" to "cancelled")
                    }
                }
            }
        }
        val item = pending ?: return
        fun finish(approve: Boolean) {
            if (pending !== item) return
            pending = null
            status = when {
                !item.valid(vm) -> mapOf("status" to "expired")
                !approve -> mapOf("status" to "declined")
                else -> {
                    val before = vm.uiState.value.buildQueue.map { it.id }.toSet()
                    vm.dispatchBuild(item.draft.config)
                    val queued = vm.uiState.value.buildQueue.firstOrNull { it.id !in before }
                    if (queued == null) mapOf("status" to "rejected")
                    else mapOf("status" to "queued", "queueId" to queued.id)
                }
            }
        }
        LaunchedEffect(item) {
            delay((item.deadline - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L))
            finish(false)
        }
        AlertDialog(
            properties = DialogProperties(securePolicy = androidx.compose.ui.window.SecureFlagPolicy.SecureOn),
            onDismissRequest = { finish(false) },
            title = { Text(stringResource(R.string.mcp_approve_title)) },
            text = {
                val draft = item.draft
                Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    AppSectionCard(stringResource(R.string.mcp_workflow), icon = Icons.Default.Build) {
                        ListItem(headlineContent = { Text(draft.workflow.orEmpty()) },
                            supportingContent = { Text(draft.workspace) })
                        draft.planName?.let { ListItem(headlineContent = { Text(it) },
                            leadingContent = { Icon(Icons.Default.Folder, null) }) }
                        if (draft.moduleNames.isNotEmpty()) {
                            ListItem(headlineContent = { Text(draft.moduleNames.joinToString(" · ")) },
                                leadingContent = { Icon(Icons.Default.Extension, null) })
                        }
                    }
                    val inputs = remember(draft) { draft.confirmation() }
                    if (inputs.isNotEmpty()) AppSectionCard(stringResource(R.string.mcp_parameters),
                        icon = Icons.Default.Tune) {
                        inputs.forEach { field ->
                            ListItem(headlineContent = { Text(field.label) }, supportingContent = { Text(field.value) })
                        }
                    }
                }
            },
            confirmButton = { Button(onClick = { finish(true) }) { Text(stringResource(R.string.mcp_approve)) } },
            dismissButton = { TextButton(onClick = { finish(false) }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}
