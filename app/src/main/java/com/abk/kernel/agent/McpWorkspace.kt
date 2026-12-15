package com.abk.kernel.agent

import com.abk.kernel.data.repository.Result
import com.abk.kernel.viewmodel.MainUiState
import com.abk.kernel.viewmodel.MainViewModel
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun <T> Result<T>.checked(): T = when (this) {
    is Result.Success -> data
    is Result.Error -> throw McpFailure(when (code) {
        422 -> "Workflow inputs do not match the workspace. Reload Overlay and check workflow_dispatch."
        404 -> "Not found or inaccessible. Check branch and Actions permissions."
        else -> "GitHub request failed ($code)"
    })
    Result.Loading -> throw McpFailure("Still loading")
}

internal fun MainUiState.mcpCatalog(name: String): Any? = when (name) {
    "abk_workspaces" -> mapOf("active" to buildRepositoryLabel, "saved" to workspaces.map { it.label },
        "loggedIn" to isLoggedIn, "canSubmit" to canSubmitBuild, "behindBy" to behindBy,
        "origin" to workspaceOrigin.name, "actionsEnabled" to health.actionsEnabled,
        "loading" to repositoryLoading, "overlayLoaded" to (buildOverlay != null),
        "workflows" to buildOverlay?.workflows)
    "abk_plans" -> buildPlans.map { mapOf("id" to it.id, "name" to it.name, "config" to it.config.summary()) }
    "abk_queue" -> buildQueue.map { mapOf("id" to it.id, "name" to it.name, "status" to it.status.name,
        "runId" to it.runId, "runNumber" to it.runNumber) }
    "abk_downloads" -> downloadedArtifacts.map { mapOf("name" to it.name, "size" to it.sizeBytes,
        "runId" to it.runId, "verified" to it.verified) }
    "abk_build_modules" -> mapOf(
        "builtins" to buildOverlay?.form?.modules.orEmpty().map {
            mapOf("id" to it.id, "name" to it.name, "depends" to it.depends, "targets" to it.targets,
                "kernels" to it.kernels, "roots" to it.roots)
        },
        "repositories" to buildModuleRepositories.map { repo -> mapOf("name" to repo.name,
            "modules" to repo.modules.map { module -> mapOf("name" to module.name, "version" to module.version,
                "children" to module.children.map { it.name }) }) })
    "abk_module_catalog" -> runtimeModuleRepositories.map { repo -> mapOf("name" to repo.name,
        "modules" to repo.modules.map { mapOf("id" to it.id, "name" to it.name, "version" to it.version) }) }
    else -> null
}

internal suspend fun MainViewModel.mcpCall(name: String, args: JsonObject, session: String): Any {
    val state = uiState.value
    if (name == "abk_workspaces") return checkNotNull(state.mcpCatalog(name))
    if (state.repositoryLoading) throw McpFailure("Workspace is loading")
    state.mcpCatalog(name)?.let { return it }
    val repo = state.forkRepo ?: throw McpFailure("Select a workspace")
    val branch = state.buildBranch ?: throw McpFailure("Select a branch")
    val owner = repo.ownerLogin
    val result = when (name) {
        "abk_build_preview" -> McpBuild(state, args).preview()
        "abk_build_check", "abk_request_build" -> {
            val draft = McpBuild(state, args)
            draft.validate()
            if (!state.isLoggedIn || !state.canSubmitBuild || state.health.actionsEnabled == false)
                throw McpFailure("Sign in, check write access and enable Actions")
            val file = checkNotNull(draft.workflow)
            if (github.getWorkflow(owner, repo.name, file).checked().state != "active")
                throw McpFailure("Workflow disabled")
            github.preflight(repo, branch, file, draft.inputs).checked()
            if (name == "abk_build_check") mapOf("valid" to true, "preview" to draft.preview())
            else withContext(Dispatchers.Main) {
                if (args.get("workspace").asString != draft.workspace) throw McpFailure("Workspace changed")
                McpApproval.request(this@mcpCall, state, draft, session)
            }
        }
        "abk_runs" -> github.listRecentRuns(owner, repo.name, branch = branch).checked()
            .filter { it.headBranch == branch }.map {
                mapOf("runId" to it.id, "number" to it.runNumber, "name" to it.name, "status" to it.status,
                    "conclusion" to it.conclusion, "created" to it.createdAt, "url" to it.htmlUrl)
            }
        "abk_jobs", "abk_artifacts" -> {
            val id = args.get("runId").asLong
            if (github.getWorkflowRun(owner, repo.name, id).checked().headBranch != branch)
                throw McpFailure("Run belongs to another branch")
            if (name == "abk_jobs") github.listRunJobs(owner, repo.name, id).checked().map { job ->
                mapOf("name" to job.name, "status" to job.status, "conclusion" to job.conclusion,
                    "failedSteps" to job.steps.orEmpty().filter { it.conclusion == "failure" }.map { it.name })
            } else github.listArtifacts(owner, repo.name, id).checked().map {
                mapOf("id" to it.id, "name" to it.name, "bytes" to it.sizeInBytes, "expired" to it.expired)
            }
        }
        "abk_releases" -> github.listReleases(owner, repo.name, 10).checked().map {
            mapOf("name" to it.name, "tag" to it.tagName, "url" to it.htmlUrl, "published" to it.publishedAt)
        }
        else -> throw McpFailure("Unknown tool")
    }
    if (state.buildRepositoryLabel != uiState.value.buildRepositoryLabel || session != McpSession.token.value)
        throw McpFailure("Session or workspace changed")
    return result
}
