package com.abk.kernel.data.repository
import com.abk.kernel.tr
import com.abk.kernel.R

import com.abk.kernel.BuildConfig
import com.abk.kernel.data.api.GitHubApiService
import com.abk.kernel.data.api.GitHubAuthService
import com.abk.kernel.data.api.NetworkClient
import com.abk.kernel.data.model.*
import com.abk.kernel.utils.ForkSigningManager
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

open class GitHubRepository(
    private val authService: GitHubAuthService = NetworkClient.createAuthService(),
    private var apiService: GitHubApiService = NetworkClient.createApiService()
) {
    private val clientId = BuildConfig.GITHUB_CLIENT_ID
    private var currentToken: String? = null
    private val publicHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    // Keep conditional requests scoped to one authenticated client. Never reuse stale
    // content on HTTP errors, especially after access to a private repository changes.
    private data class FileKey(val owner: String, val repo: String, val ref: String, val path: String)
    private data class CachedFile(val tag: String, val bytes: ByteArray)
    private val workspaceFiles = java.util.Collections.synchronizedMap(
        object : LinkedHashMap<FileKey, CachedFile>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<FileKey, CachedFile>?) = size > 12
        }
    )

    fun invalidateWorkspaceFiles() = workspaceFiles.clear()

    private suspend fun workspaceFile(owner: String, repo: String, path: String, ref: String): retrofit2.Response<ResponseBody> {
        val client = apiService
        val key = FileKey(owner, repo, ref, path)
        val cached = workspaceFiles.get(key)
        val response = client.getFileRaw(owner, repo, path, ref, etag = cached?.tag)
        if (response.code() == 304 && cached != null) {
            response.errorBody()?.close()
            return retrofit2.Response.success(cached.bytes.toResponseBody())
        }
        val body = response.body() ?: return response
        val tag = response.headers()["ETag"] ?: return response
        val limit = if (path.startsWith(".github/")) 1048576L else 65536L
        if (body.source().request(limit + 1)) return response
        val bytes = body.use { it.bytes() }
        if (client === apiService) workspaceFiles.put(key, CachedFile(tag, bytes))
        return retrofit2.Response.success(bytes.toResponseBody())
    }

    fun updateToken(token: String?) {
        currentToken = token
        apiService = NetworkClient.createApiService(token)
        invalidateWorkspaceFiles()
    }

    // ── Auth ──────────────────────────────────────────────────────────────

    open suspend fun requestDeviceCode(): Result<DeviceCodeResponse> = runCatching {
        val resp = authService.requestDeviceCode(clientId)
        if (resp.isSuccessful && resp.body() != null) {
            Result.Success(resp.body()!!)
        } else {
            Result.Error("Device code request failed: ${resp.code()}", resp.code())
        }
    }.getOrElse { Result.Error(it.message ?: "Unknown error") }

    open suspend fun pollToken(deviceCode: String): Result<AccessTokenResponse> = runCatching {
        val resp = authService.pollAccessToken(clientId, deviceCode)
        if (resp.isSuccessful && resp.body() != null) {
            Result.Success(resp.body()!!)
        } else {
            Result.Error("Token poll failed: ${resp.code()}", resp.code())
        }
    }.getOrElse { Result.Error(it.message ?: "Unknown error") }

    // ── Runtime Module Catalog ────────────────────────────────────────────

    suspend fun fetchBuildModuleCatalog(repositoryUrl: String): Result<BuildModuleCatalogFetchResult> =
        withContext(Dispatchers.IO) {
            val candidates = buildModuleCatalogCandidates(repositoryUrl)
            if (candidates.isEmpty()) {
                return@withContext Result.Error(tr(R.string.gh_repo_link_unsupported))
            }

            var lastError = ""
            for (indexUrl in candidates) {
                val request = Request.Builder()
                    .url(indexUrl)
                    .header("Accept", "application/json,text/plain,*/*")
                    .build()
                val response = runCatching { publicHttpClient.newCall(request).execute() }
                    .getOrElse {
                        lastError = it.message ?: tr(R.string.gh_network_request_failed)
                        null
                    } ?: continue

                response.use { resp ->
                    if (!resp.isSuccessful) {
                        lastError = "HTTP ${resp.code}"
                        return@use
                    }

                    val body = resp.body?.string().orEmpty()
                    val catalog = runCatching { parseBuildModuleCatalogDocument(body, repositoryUrl) }
                        .getOrElse {
                            lastError = tr(R.string.gh_json_parse_failed, it.message ?: tr(R.string.gh_format_error))
                            return@use
                        }
                    return@withContext Result.Success(
                        BuildModuleCatalogFetchResult(
                            name = catalog.name,
                            indexUrl = indexUrl,
                            modules = catalog.modules,
                            skippedCount = catalog.skippedCount
                        )
                    )
                }
            }
            Result.Error(tr(R.string.gh_build_catalog_json_unreadable, lastError))
        }

    suspend fun fetchBuildModuleSetChildren(repositoryUrl: String): Result<List<BuildModuleCatalogChild>> =
        withContext(Dispatchers.IO) {
            val candidates = externalModuleConfCandidates(repositoryUrl)
            if (candidates.isEmpty()) {
                return@withContext Result.Error(tr(R.string.gh_repo_link_unsupported))
            }
            var lastError = ""
            for (confUrl in candidates) {
                val request = Request.Builder()
                    .url(confUrl)
                    .header("Accept", "text/plain,*/*")
                    .build()
                val response = runCatching { publicHttpClient.newCall(request).execute() }
                    .getOrElse {
                        lastError = it.message ?: tr(R.string.gh_network_request_failed)
                        null
                    } ?: continue
                response.use { resp ->
                    if (!resp.isSuccessful) {
                        lastError = "HTTP ${resp.code}"
                        return@use
                    }
                    val body = resp.body?.string().orEmpty()
                    return@withContext runCatching { parseBuildModuleSetChildren(body) }
                        .fold(
                            onSuccess = { children ->
                                if (children.isEmpty()) {
                                    Result.Error(tr(R.string.build_external_modules_no_set_children))
                                } else {
                                    Result.Success(children)
                                }
                            },
                            onFailure = {
                                Result.Error(tr(R.string.gh_json_parse_failed, it.message ?: tr(R.string.gh_format_error)))
                            }
                        )
                }
            }
            Result.Error(tr(R.string.gh_catalog_json_unreadable, lastError))
        }

    suspend fun fetchRuntimeModuleCatalog(repositoryUrl: String): Result<RuntimeModuleCatalogFetchResult> =
        withContext(Dispatchers.IO) {
            val candidates = runtimeModuleCatalogCandidates(repositoryUrl)
            if (candidates.isEmpty()) {
                return@withContext Result.Error(tr(R.string.gh_repo_link_unsupported))
            }

            var lastError = ""
            for (indexUrl in candidates) {
                val request = Request.Builder()
                    .url(indexUrl)
                    .header("Accept", "application/json,text/plain,*/*")
                    .build()
                val response = runCatching { publicHttpClient.newCall(request).execute() }
                    .getOrElse {
                        lastError = it.message ?: tr(R.string.gh_network_request_failed)
                        null
                    } ?: continue

                response.use { resp ->
                    if (!resp.isSuccessful) {
                        lastError = "HTTP ${resp.code}"
                        return@use
                    }

                    val body = resp.body?.string().orEmpty()
                    val catalog = runCatching { parseRuntimeModuleCatalogDocument(body, repositoryUrl) }
                        .getOrElse {
                            lastError = tr(R.string.gh_json_parse_failed, it.message ?: tr(R.string.gh_format_error))
                            return@use
                        }

                    return@withContext Result.Success(
                        RuntimeModuleCatalogFetchResult(
                            name = catalog.name,
                            indexUrl = indexUrl,
                            modules = catalog.modules,
                            skippedCount = catalog.skippedCount
                        )
                    )
                }
            }

            Result.Error(tr(R.string.gh_catalog_json_unreadable, lastError))
        }

    suspend fun fetchAppUpdateMetadata(
        metadataUrl: String = BuildConfig.APP_UPDATE_METADATA_URL
    ): Result<AppUpdateMetadata> = withContext(Dispatchers.IO) {
        val url = metadataUrl.trim()
        if (url.isBlank()) {
            return@withContext Result.Error("App update metadata URL is empty")
        }

        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json,text/plain,*/*")
            .build()

        val response = runCatching { publicHttpClient.newCall(request).execute() }
            .getOrElse { return@withContext Result.Error(it.message ?: tr(R.string.gh_network_request_failed)) }

        response.use { resp ->
            if (!resp.isSuccessful) {
                return@withContext Result.Error("HTTP ${resp.code}")
            }

            val body = resp.body?.string().orEmpty()
            return@withContext runCatching { parseAppUpdateMetadata(body) }
                .fold(
                    onSuccess = { Result.Success(it) },
                    onFailure = { Result.Error(it.message ?: tr(R.string.gh_format_error)) }
                )
        }
    }

    // ── User ──────────────────────────────────────────────────────────────

    suspend fun getAuthenticatedUser(): Result<GitHubUser> {
        val api = apiService
        return runCatching {
            val resp = api.getAuthenticatedUser()
            if (resp.isSuccessful && resp.body() != null) Result.Success(resp.body()!!)
            else Result.Error("Failed to get user: ${resp.code()}", resp.code())
        }.getOrElse { Result.Error(it.message ?: "Unknown error") }
    }

    // ── Fork ──────────────────────────────────────────────────────────────

    open suspend fun readKernelRunnerSettings(
        owner: String,
        repo: String,
        ref: String? = null,
        targets: List<KernelRunnerTarget> = KernelRunnerTarget.entries
    ): Result<KernelRunnerSettings> = KernelRunnerSettingsStore(apiService).read(owner, repo, ref, targets)

    open suspend fun saveKernelRunnerSettings(
        owner: String,
        repo: String,
        target: KernelRunnerTarget,
        labels: String,
        enabled: Boolean,
        ref: String? = null
    ): Result<KernelRunnerConfig> =
        KernelRunnerSettingsStore(apiService).save(owner, repo, target, labels, enabled, ref)

    suspend fun resolveBuildRepository(login: String, input: String): Result<GitHubRepo> {
        val path = input.trim().trimEnd('/').removeSuffix(".git")
            .replaceFirst(Regex("^(?:https?://)?github[.]com/", RegexOption.IGNORE_CASE), "")
        val owner = if ('/' in path) path.substringBefore('/') else login
        val repo = path.substringAfter('/')
        if (!Regex("[a-zA-Z0-9-]{1,39}").matches(owner) ||
            !Regex("[a-zA-Z0-9_.-]{1,100}").matches(repo) || repo in listOf(".", "..")) {
            return Result.Error("GitHub · owner/repository")
        }
        return try {
            val response = apiService.getRepo(owner, repo)
            val data = response.body()
            // GitHub follows repository renames and transfers. Use the canonical API identity.
            when {
                data == null -> Result.Error("$owner/$repo · HTTP ${response.code()}", response.code())
                data.fullName.isNullOrBlank() || data.name.isNullOrBlank() ||
                    !data.fullName.endsWith("/${data.name}", true) || data.ownerLogin.isBlank() ||
                    data.id <= 0 || data.defaultBranch.isNullOrBlank() -> Result.Error("GitHub · $owner/$repo")
                else -> Result.Success(data)
            }
        } catch (e: java.io.IOException) {
            Result.Error(e.message ?: "GitHub")
        }
    }

    suspend fun buildBranches(owner: String, input: String): Result<List<String>> {
        val repo = when (val result = resolveBuildRepository(owner, input)) {
            is Result.Success -> result.data
            is Result.Error -> return result
            Result.Loading -> return Result.Loading
        }
        return try {
            val names = linkedSetOf(repo.defaultBranch)
            var page = 1
            do {
                val response = apiService.listBranches(repo.ownerLogin, repo.name, page++)
                val branches = response.body() ?: return Result.Error("${repo.fullName} · HTTP ${response.code()}")
                val added = names.addAll(branches.map { it.name })
            } while (branches.size == 100 && added)
            Result.Success(names.toList())
        } catch (e: java.io.IOException) {
            Result.Error(e.message ?: "GitHub")
        }
    }

    suspend fun buildOverlay(
        repo: GitHubRepo,
        branch: String = repo.defaultBranch
    ): Result<BuildOverlay> = withContext(Dispatchers.IO) {
        val owner = repo.ownerLogin
        val path = "${repo.fullName}@$branch/overlay.yaml"
        try {
            if (branch != repo.defaultBranch) {
                val response = apiService.getBranch(owner, repo.name, branch)
                if (response.body()?.name != branch) {
                    return@withContext Result.Error("${repo.fullName}@$branch · HTTP ${response.code()}", response.code())
                }
            }
            val response = workspaceFile(owner, repo.name, "overlay.yaml", branch)
            val body = response.body() ?: return@withContext Result.Error("$path · HTTP ${response.code()}", response.code())
            body.use {
                require(!it.source().request(65537L)) { "64 KiB" }
                val entry = it.string()
                val headers = entry.lineSequence().take(3).map { it.trim() }.toList()
                if (headers.any { it.startsWith("# abk-overlay-v") &&
                        it.substringAfter("-v").takeWhile(Char::isDigit).toIntOrNull()?.let { v -> v > 4 } == true })
                    return@withContext Result.Error("$path · unsupported overlay version", 426)
                val extension = when {
                    "# abk-overlay-v4: overlay-v4.yaml" in headers -> 4
                    "# abk-overlay-v3-deps: overlay-v3.yaml" in headers -> 3
                    "# abk-overlay-v3-ui: overlay-v3.yaml" in headers -> 3
                    "# abk-overlay-v3: overlay-v3.yaml" in headers -> 3
                    "# abk-overlay-v2: overlay-v2.yaml" in headers -> 2
                    else -> null
                }
                val overlayPath = "overlay-v$extension.yaml"
                val yaml = if (extension != null) {
                    val next = workspaceFile(owner, repo.name, overlayPath, branch)
                    val file = next.body() ?: return@withContext Result.Error(
                        "$path → $overlayPath · HTTP ${next.code()}", next.code())
                    file.use { content ->
                        require(!content.source().request(65537L)) { "$overlayPath > 64 KiB" }
                        content.string()
                    }
                } else entry
                try {
                    val parsed = BuildOverlay.parse(yaml)
                    require(extension == null || parsed.form?.schema == extension) { "$overlayPath requires version $extension" }
                    Result.Success(parsed)
                } catch (e: LinkageError) {
                    // Initializer failures and subsequent NoClassDefFoundError bypass catch (Exception).
                    Result.Error("$path · ${e.javaClass.simpleName}: ${(e.cause ?: e).message.orEmpty().take(240)}")
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.Error("$path · ${e.message?.take(240) ?: "Invalid YAML"}",
                if (e is java.io.IOException) 503 else -1)
        }
    }

    open suspend fun getUserFork(sourceOwner: String, sourceRepo: String, username: String): Result<GitHubRepo?> {
        val api = apiService
        return runCatching {
            val resp = api.getRepo(username, sourceRepo)
            val repo = resp.body()
            val expectedParent = "$sourceOwner/$sourceRepo"
            when {
                resp.isSuccessful && repo?.fork == true &&
                    (repo.parent == null || repo.parent.fullName == expectedParent) -> Result.Success(repo)
                resp.isSuccessful -> Result.Success(null)
                resp.code() == 404 -> Result.Success(null)
                else -> Result.Error("Failed to check fork: ${resp.code()}", resp.code())
            }
        }.getOrElse { Result.Error(it.message ?: "Unknown error") }
    }

    open suspend fun forkRepo(owner: String, repo: String): Result<GitHubRepo> {
        val api = apiService
        return runCatching {
            val resp = api.forkRepo(owner, repo)
            if (resp.isSuccessful && resp.body() != null) Result.Success(resp.body()!!)
            else Result.Error("Fork failed: ${resp.code()}", resp.code())
        }.getOrElse { Result.Error(it.message ?: "Unknown error") }
    }

    suspend fun getRepositorySecretPublicKey(owner: String, repo: String): Result<GitHubSecretPublicKey> {
        val api = apiService
        return runCatching {
            val resp = api.getRepositorySecretPublicKey(owner, repo)
            if (resp.isSuccessful && resp.body() != null) Result.Success(resp.body()!!)
            else Result.Error("Get repo secret public key failed: ${resp.code()}", resp.code())
        }.getOrElse { Result.Error(it.message ?: "Unknown error") }
    }

    suspend fun listRepositorySecrets(owner: String, repo: String): Result<List<GitHubRepositorySecret>> {
        val api = apiService
        return runCatching {
            val resp = api.listRepositorySecrets(owner, repo)
            if (resp.isSuccessful) {
                Result.Success(resp.body()?.secrets.orEmpty())
            } else {
                Result.Error("List repo secrets failed: ${resp.code()}", resp.code())
            }
        }.getOrElse { Result.Error(it.message ?: "Unknown error") }
    }

    suspend fun createOrUpdateRepositorySecret(
        owner: String,
        repo: String,
        secretName: String,
        secretValue: String
    ): Result<Unit> {
        val publicKey = when (val result = getRepositorySecretPublicKey(owner, repo)) {
            is Result.Success -> result.data
            is Result.Error -> return result
            Result.Loading -> return Result.Error("Repository secret public key is still loading")
        }
        val encryptedValue = ForkSigningManager.encryptSecretForGitHub(secretValue, publicKey)
        val api = apiService
        return runCatching {
            val resp = api.createOrUpdateRepositorySecret(
                owner,
                repo,
                secretName,
                CreateOrUpdateRepositorySecretRequest(
                    encryptedValue = encryptedValue,
                    keyId = publicKey.keyId
                )
            )
            if (resp.isSuccessful) Result.Success(Unit)
            else Result.Error("Update repo secret failed: ${resp.code()}", resp.code())
        }.getOrElse { Result.Error(it.message ?: "Unknown error") }
    }

    suspend fun deleteRepositorySecret(
        owner: String,
        repo: String,
        secretName: String,
    ): Result<Unit> {
        val api = apiService
        return runCatching {
            val resp = api.deleteRepositorySecret(owner, repo, secretName)
            when {
                resp.isSuccessful || resp.code() == 404 -> Result.Success(Unit)
                else -> Result.Error("Delete repo secret failed: ${resp.code()}", resp.code())
            }
        }.getOrElse { Result.Error(it.message ?: "Unknown error") }
    }

    open suspend fun checkBehind(
        sourceOwner: String,
        sourceRepo: String,
        baseBranch: String,
        headOwner: String,
        headBranch: String
    ): Result<CompareResult> {
        val api = apiService
        return runCatching {
            val resp = api.compareCommits(
                sourceOwner,
                sourceRepo,
                "$baseBranch...$headOwner:$headBranch"
            )
            if (resp.isSuccessful && resp.body() != null) Result.Success(resp.body()!!)
            else Result.Error("Compare failed: ${resp.code()}", resp.code())
        }.getOrElse { Result.Error(it.message ?: "Unknown error") }
    }

    suspend fun syncFork(username: String, repo: String, branch: String): Result<SyncForkResponse> {
        val api = apiService
        return runCatching {
            val resp = api.syncFork(username, repo, SyncForkRequest(branch))
            if (resp.isSuccessful && resp.body() != null) Result.Success(resp.body()!!)
            else githubFailure(resp)
        }.getOrElse { Result.Error(it.message ?: "Unknown error") }
    }

    // ── Workflows ─────────────────────────────────────────────────────────

    suspend fun getWorkflow(owner: String, repo: String, workflowFile: String): Result<Workflow> {
        return runCatching {
            val response = apiService.workflowByFile(owner, repo, workflowFile.substringAfterLast('/'))
            response.body()?.let { Result.Success(it) } ?: githubFailure(response)
        }.getOrElse {
            if (it is kotlinx.coroutines.CancellationException) throw it
            Result.Error(it.message ?: workflowFile)
        }
    }

    private fun githubFailure(response: retrofit2.Response<*>): Result.Error {
        val detail = response.errorBody()?.use { body ->
            runCatching {
                val json = JsonParser.parseString(body.string()).asJsonObject
                listOfNotNull(json.get("message")?.asString, json.get("errors")?.toString())
                    .joinToString("\n").take(600)
            }.getOrNull()
        }
        return Result.Error("HTTP ${response.code()} · ${detail.orEmpty()}", response.code())
    }

    suspend fun actionsEnabled(repo: GitHubRepo): Boolean? = try {
        apiService.actionsPolicy(repo.ownerLogin, repo.name).body()?.enabled
    } catch (_: java.io.IOException) { null }

    suspend fun preflight(repo: GitHubRepo, ref: String, file: String, inputs: Map<String, String>): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val path = ".github/workflows/" + file.substringAfterLast('/')
                val response = workspaceFile(repo.ownerLogin, repo.name, path, ref)
                val body = response.body() ?: return@withContext githubFailure(response)
                val issue = body.use {
                    require(!it.source().request(1048577L)) { "$file > 1 MiB" }
                    dispatchProblem(it.string(), inputs)
                }
                if (issue == null) Result.Success(Unit) else Result.Error("$file · $issue", 422)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.Error("$file · ${e.message?.take(200)}")
            }
        }

    suspend fun getWorkflowId(owner: String, repo: String, workflowFile: String): Result<Long> {
        return when (val result = getWorkflow(owner, repo, workflowFile)) {
            is Result.Success -> Result.Success(result.data.id)
            is Result.Error -> result
            Result.Loading -> Result.Loading
        }
    }

    suspend fun dispatchWorkflow(
        owner: String,
        repo: String,
        workflowId: Long,
        inputs: Map<String, String>,
        ref: String = "main"
    ): Result<Unit> {
        val api = apiService
        return runCatching {
            val resp = api.dispatchWorkflow(owner, repo, workflowId.toString(), WorkflowDispatchRequest(ref, inputs))
            if (resp.isSuccessful) Result.Success(Unit)
            else githubFailure(resp)
        }.getOrElse { Result.Error(it.message ?: "Unknown error") }
    }

    suspend fun enableWorkflow(owner: String, repo: String, workflowId: Long): Result<Unit> {
        val api = apiService
        return runCatching {
            val resp = api.enableWorkflow(owner, repo, workflowId.toString())
            if (resp.isSuccessful) Result.Success(Unit)
            else githubFailure(resp)
        }.getOrElse { Result.Error(it.message ?: "Unknown error") }
    }

    suspend fun listRecentRuns(
        owner: String,
        repo: String,
        perPage: Int = 10,
        workflowId: Long? = null,
        branch: String? = null
    ): Result<List<WorkflowRun>> {
        val api = apiService
        return runCatching<Result<List<WorkflowRun>>> {
            val resp = api.listWorkflowRuns(
                owner,
                repo,
                workflowId = workflowId?.toString(),
                branch = branch,
                perPage = perPage
            )
            if (resp.isSuccessful) {
                val runs: List<WorkflowRun> = resp.body()?.workflowRuns.orEmpty()
                Result.Success(runs)
            } else {
                Result.Error("List runs failed: ${resp.code()}", resp.code())
            }
        }.getOrElse { Result.Error(it.message ?: "Unknown error") }
    }

    suspend fun getWorkflowRun(owner: String, repo: String, runId: Long): Result<WorkflowRun> {
        val api = apiService
        return runCatching {
            val resp = api.getWorkflowRun(owner, repo, runId)
            if (resp.isSuccessful && resp.body() != null) Result.Success(resp.body()!!)
            else Result.Error("Get run failed: ${resp.code()}", resp.code())
        }.getOrElse { Result.Error(it.message ?: "Unknown error") }
    }

    suspend fun deleteWorkflowRun(owner: String, repo: String, runId: Long): Result<Unit> {
        val api = apiService
        return runCatching {
            val resp = api.deleteWorkflowRun(owner, repo, runId)
            when {
                resp.isSuccessful || resp.code() == 404 -> Result.Success(Unit)
                else -> Result.Error("Delete run failed: ${resp.code()}", resp.code())
            }
        }.getOrElse { Result.Error(it.message ?: "Unknown error") }
    }

    suspend fun cancelWorkflowRun(owner: String, repo: String, runId: Long): Result<Unit> {
        val api = apiService
        return runCatching {
            val resp = api.cancelWorkflowRun(owner, repo, runId)
            when {
                resp.isSuccessful || resp.code() == 409 -> Result.Success(Unit)
                else -> Result.Error("Cancel run failed: ${resp.code()}", resp.code())
            }
        }.getOrElse { Result.Error(it.message ?: "Unknown error") }
    }

    suspend fun listRunJobs(owner: String, repo: String, runId: Long): Result<List<WorkflowJob>> {
        val api = apiService
        return runCatching<Result<List<WorkflowJob>>> {
            val resp = api.listRunJobs(owner, repo, runId)
            if (resp.isSuccessful) {
                val jobs: List<WorkflowJob> = resp.body()?.jobs.orEmpty()
                Result.Success(jobs)
            } else {
                Result.Error("List jobs failed: ${resp.code()}", resp.code())
            }
        }.getOrElse { Result.Error(it.message ?: "Unknown error") }
    }

    suspend fun downloadJobLogs(owner: String, repo: String, jobId: Long): Result<String> {
        val api = apiService
        return runCatching<Result<String>> {
            val resp = api.downloadJobLogs(owner, repo, jobId)
            if (resp.isSuccessful) {
                val logs = resp.body()?.use { it.string() }.orEmpty()
                Result.Success(logs)
            } else {
                Result.Error("Download job logs failed: ${resp.code()}", resp.code())
            }
        }.getOrElse { Result.Error(it.toDownloadLogMessage("Download job logs failed")) }
    }

    suspend fun downloadRunLogs(owner: String, repo: String, runId: Long): Result<String> {
        val api = apiService
        return runCatching<Result<String>> {
            val resp = api.downloadRunLogs(owner, repo, runId)
            if (resp.isSuccessful) {
                val logs = resp.body()?.use { it.readZipText() }.orEmpty()
                Result.Success(logs)
            } else {
                Result.Error("Download run logs failed: ${resp.code()}", resp.code())
            }
        }.getOrElse { Result.Error(it.toDownloadLogMessage("Download run logs failed")) }
    }

    suspend fun listArtifacts(owner: String, repo: String, runId: Long): Result<List<Artifact>> {
        val api = apiService
        return runCatching<Result<List<Artifact>>> {
            val resp = api.listArtifacts(owner, repo, runId)
            if (resp.isSuccessful) {
                val artifacts: List<Artifact> = resp.body()?.artifacts.orEmpty()
                Result.Success(artifacts)
            } else {
                Result.Error("List artifacts failed: ${resp.code()}", resp.code())
            }
        }.getOrElse { Result.Error(it.message ?: "Unknown error") }
    }

    suspend fun listReleases(owner: String, repo: String, perPage: Int = 100): Result<List<GitHubReleaseSummary>> {
        val api = apiService
        return runCatching<Result<List<GitHubReleaseSummary>>> {
            val collected = mutableListOf<GitHubReleaseSummary>()
            var page = 1
            while (true) {
                val resp = api.listReleases(owner, repo, perPage = perPage, page = page)
                if (!resp.isSuccessful) {
                    return@runCatching Result.Error("List releases failed: ${resp.code()}", resp.code())
                }
                val releases = resp.body().orEmpty()
                collected += releases
                if (releases.size < perPage) break
                page += 1
            }
            Result.Success(collected)
        }.getOrElse { Result.Error(it.message ?: "Unknown error") }
    }

    suspend fun getReleaseByTag(owner: String, repo: String, tag: String): Result<GitHubRelease?> {
        val api = apiService
        return runCatching<Result<GitHubRelease?>> {
            val resp = api.getReleaseByTag(owner, repo, tag)
            when {
                resp.isSuccessful -> Result.Success(resp.body())
                resp.code() == 404 -> Result.Success(null)
                else -> Result.Error("Get release failed: ${resp.code()}", resp.code())
            }
        }.getOrElse { Result.Error(it.message ?: "Unknown error") }
    }

    suspend fun listReleaseAssets(
        owner: String,
        repo: String,
        releaseId: Long,
        perPage: Int = 100
    ): Result<List<ReleaseAsset>> {
        val api = apiService
        return runCatching<Result<List<ReleaseAsset>>> {
            val collected = mutableListOf<ReleaseAsset>()
            var page = 1
            while (true) {
                val resp = api.listReleaseAssets(owner, repo, releaseId, perPage = perPage, page = page)
                if (!resp.isSuccessful) {
                    return@runCatching Result.Error("List release assets failed: ${resp.code()}", resp.code())
                }
                val assets = resp.body().orEmpty()
                collected += assets
                if (assets.size < perPage) break
                page += 1
            }
            Result.Success(collected)
        }.getOrElse { Result.Error(it.message ?: "Unknown error") }
    }

    suspend fun createRelease(owner: String, repo: String, request: CreateReleaseRequest): Result<GitHubRelease> {
        val api = apiService
        return runCatching {
            val resp = api.createRelease(owner, repo, request)
            if (resp.isSuccessful && resp.body() != null) Result.Success(resp.body()!!)
            else Result.Error("Create release failed: ${resp.code()}", resp.code())
        }.getOrElse { Result.Error(it.message ?: "Unknown error") }
    }

    suspend fun updateRelease(owner: String, repo: String, releaseId: Long, request: CreateReleaseRequest): Result<GitHubRelease> {
        val api = apiService
        return runCatching {
            val resp = api.updateRelease(owner, repo, releaseId, request)
            if (resp.isSuccessful && resp.body() != null) Result.Success(resp.body()!!)
            else Result.Error("Update release failed: ${resp.code()}", resp.code())
        }.getOrElse { Result.Error(it.message ?: "Unknown error") }
    }

    suspend fun deleteReleaseAsset(owner: String, repo: String, assetId: Long): Result<Unit> {
        val api = apiService
        return runCatching {
            val resp = api.deleteReleaseAsset(owner, repo, assetId)
            when {
                resp.isSuccessful || resp.code() == 404 -> Result.Success(Unit)
                else -> Result.Error("Delete release asset failed: ${resp.code()}", resp.code())
            }
        }.getOrElse { Result.Error(it.message ?: "Unknown error") }
    }

    suspend fun uploadReleaseAsset(
        uploadUrlTemplate: String,
        fileName: String,
        contentType: String,
        content: ByteArray
    ): Result<ReleaseAsset> = withContext(Dispatchers.IO) {
        val uploadUrl = uploadUrlTemplate.substringBefore('{')
        val encodedName = java.net.URLEncoder.encode(fileName, "UTF-8")
        val request = Request.Builder()
            .url("$uploadUrl?name=$encodedName")
            .header("Accept", "application/vnd.github+json")
            .apply {
                currentToken?.takeIf { it.isNotBlank() }?.let { header("Authorization", "Bearer $it") }
            }
            .post(content.toRequestBody(contentType.toMediaType()))
            .build()
        val response = runCatching { publicHttpClient.newCall(request).execute() }
            .getOrElse { return@withContext Result.Error(it.message ?: "Unknown error") }
        response.use { resp ->
            if (!resp.isSuccessful) {
                return@withContext Result.Error("Upload release asset failed: ${resp.code}", resp.code)
            }
            val body = resp.body?.string().orEmpty()
            val json = runCatching { JsonParser.parseString(body).asJsonObject }.getOrNull()
                ?: return@withContext Result.Error("Upload release asset returned invalid JSON")
            Result.Success(
                ReleaseAsset(
                    id = json.get("id")?.asLong ?: 0L,
                    name = json.get("name")?.asString ?: fileName,
                    size = json.get("size")?.asLong ?: content.size.toLong(),
                    contentType = json.get("content_type")?.asString,
                    browserDownloadUrl = json.get("browser_download_url")?.asString.orEmpty()
                )
            )
        }
    }

    suspend fun downloadReleaseAssetText(owner: String, repo: String, releaseId: Long, assetName: String): Result<String> {
        return when (val assets = listReleaseAssets(owner, repo, releaseId)) {
            is Result.Success -> {
                val asset = assets.data.firstOrNull { it.name == assetName }
                    ?: return Result.Error("Release asset $assetName not found")
                val api = apiService
                runCatching {
                    val resp = api.downloadReleaseAssetById(owner, repo, asset.id)
                    if (resp.isSuccessful) {
                        Result.Success(resp.body()?.string().orEmpty())
                    } else {
                        Result.Error("Download release asset failed: ${resp.code()}", resp.code())
                    }
                }.getOrElse { Result.Error(it.message ?: "Unknown error") }
            }
            is Result.Error -> assets
            Result.Loading -> Result.Loading
        }
    }

    private fun ResponseBody.readZipText(): String {
        val output = StringBuilder()
        ZipInputStream(byteStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (!entry.isDirectory) {
                    output.appendLine("===== ${entry.name} =====")
                    val buffer = ByteArray(DEFAULT_LOG_BUFFER_SIZE)
                    while (true) {
                        val read = zip.read(buffer)
                        if (read <= 0) break
                        output.append(String(buffer, 0, read, Charsets.UTF_8))
                    }
                    output.appendLine()
                }
                zip.closeEntry()
            }
        }
        return output.toString()
    }

    private fun Throwable.toDownloadLogMessage(prefix: String): String {
        val type = this::class.java.simpleName.ifBlank { "Exception" }
        val detail = message?.takeIf { it.isNotBlank() }?.let { " - $it" }.orEmpty()
        return "$prefix: $type$detail"
    }

    internal fun runtimeModuleCatalogCandidates(repositoryUrl: String): List<String> {
        val clean = repositoryUrl.trim().trimEnd('/')
        if (clean.isBlank()) return emptyList()
        if (clean.endsWith(".json", ignoreCase = true)) return listOf(clean)
        return emptyList()
    }

    internal fun buildModuleCatalogCandidates(repositoryUrl: String): List<String> {
        val clean = repositoryUrl.trim().trimEnd('/')
        if (clean.isBlank()) return emptyList()
        if (clean.endsWith(".json", ignoreCase = true)) return listOf(clean)
        if (clean.startsWith("https://raw.githubusercontent.com/")) {
            return listOf("$clean/$BUILD_MODULE_CATALOG_INDEX_FILE")
        }
        parseGithubRepository(clean)?.let { github ->
            val branches = github.branch?.let(::listOf) ?: listOf("main", "master")
            return branches.map { branch ->
                "https://raw.githubusercontent.com/${github.owner}/${github.repo}/$branch/$BUILD_MODULE_CATALOG_INDEX_FILE"
            }
        }
        return emptyList()
    }

    internal fun externalModuleConfCandidates(repositoryUrl: String): List<String> {
        val clean = repositoryUrl.trim().trimEnd('/')
        if (clean.isBlank()) return emptyList()
        if (clean.endsWith("/module.conf", ignoreCase = true)) return listOf(clean)
        if (clean.startsWith("https://raw.githubusercontent.com/")) return listOf("$clean/module.conf")
        parseGithubRepository(clean)?.let { github ->
            val branches = github.branch?.let(::listOf) ?: listOf("main", "master")
            return branches.map { branch ->
                "https://raw.githubusercontent.com/${github.owner}/${github.repo}/$branch/module.conf"
            }
        }
        return emptyList()
    }

    internal fun parseGithubRepository(url: String): GithubRepositoryParts? {
        val cleaned = url.trim().trimEnd('/')
        val path = when {
            cleaned.startsWith("git@github.com:") -> cleaned.removePrefix("git@github.com:")
            cleaned.startsWith("https://github.com/") -> cleaned.removePrefix("https://github.com/")
            cleaned.startsWith("http://github.com/") -> cleaned.removePrefix("http://github.com/")
            cleaned.startsWith("github.com/") -> cleaned.removePrefix("github.com/")
            else -> return null
        }
        val parts = path.split('/').filter { it.isNotBlank() }
        if (parts.size < 2) return null
        val owner = parts[0]
        val repo = parts[1].removeSuffix(".git")
        if (owner.isBlank() || repo.isBlank()) return null
        val branch = if (parts.size >= 4 && parts[2] == "tree") {
            parts.drop(3).joinToString("/")
        } else {
            null
        }
        return GithubRepositoryParts(owner, repo, branch)
    }

    /**
     * 从 LOS 源码仓库根 Makefile 解析内核版本（VERSION.PATCHLEVEL.SUBLEVEL）。
     * 仅支持 github.com 源码；非 github 或解析失败返回 Result.Error，UI 据此提示手动填写。
     */
    suspend fun fetchSourceMakefileVersion(
        sourceUrl: String,
        ref: String
    ): Result<DetectedKernelVersion> = withContext(Dispatchers.IO) {
        val parts = parseGithubRepository(sourceUrl)
            ?: return@withContext Result.Error("NON_GITHUB")
        val resolvedRef = ref.trim().ifBlank { parts.branch.orEmpty() }
        if (resolvedRef.isBlank()) {
            return@withContext Result.Error("源码 ref 为空")
        }
        val api = apiService
        val response = runCatching {
            api.getFileRaw(parts.owner, parts.repo, "Makefile", resolvedRef)
        }.getOrElse { return@withContext Result.Error(it.message ?: "网络请求失败") }
        if (!response.isSuccessful) {
            return@withContext Result.Error("HTTP ${response.code()}", response.code())
        }
        val body = response.body()?.string().orEmpty()
        parseMakefileKernelVersion(body)
            ?.let { Result.Success(it) }
            ?: Result.Error("无法从 Makefile 解析内核版本")
    }

    internal fun parseMakefileKernelVersion(makefile: String): DetectedKernelVersion? {
        // 只取内核根 Makefile 头部的 VERSION/PATCHLEVEL/SUBLEVEL 数字赋值；忽略 EXTRAVERSION 与注释。
        val fields = mutableMapOf<String, Int>()
        val pattern = Regex("""^\s*(VERSION|PATCHLEVEL|SUBLEVEL)\s*=\s*(\d+)\s*$""")
        for (line in makefile.lineSequence().take(40)) {
            val match = pattern.find(line) ?: continue
            fields[match.groupValues[1]] = match.groupValues[2].toInt()
            if (fields.size == 3) break
        }
        val major = fields["VERSION"] ?: return null
        val patchlevel = fields["PATCHLEVEL"] ?: return null
        val sublevel = fields["SUBLEVEL"] ?: return null
        return DetectedKernelVersion(major, patchlevel, sublevel)
    }

    internal fun parseRuntimeModuleCatalogDocument(
        body: String,
        repositoryUrl: String
    ): ParsedRuntimeModuleCatalogDocument {
        val root = JsonParser.parseString(body)
        val document = root.asJsonObjectOrNull() ?: error(tr(R.string.gh_root_must_be_object))
        val rawModules = document.arrayOrEmpty("modules")
        val modules = rawModules.mapNotNull { element ->
            element.asJsonObjectOrNull()?.let(::sanitizeRuntimeCatalogItem)
        }.distinctBy { item ->
            item.id.trim().lowercase().ifBlank { item.name.trim().lowercase() }
        }
        return ParsedRuntimeModuleCatalogDocument(
            name = document.stringOrEmpty("name").ifBlank { repositoryUrl.toCatalogFallbackName() },
            modules = modules,
            skippedCount = (rawModules.size() - modules.size).coerceAtLeast(0)
        )
    }

    internal fun parseBuildModuleCatalogDocument(
        body: String,
        repositoryUrl: String
    ): ParsedBuildModuleCatalogDocument {
        val root = JsonParser.parseString(body)
        val document = root.asJsonObjectOrNull() ?: error(tr(R.string.gh_root_must_be_object))
        val rawModules = document.arrayOrEmpty("modules")
        val modules = rawModules.mapNotNull { element ->
            val raw = element.asJsonObjectOrNull() ?: return@mapNotNull null
            val repoUrl = raw.stringOrEmpty("repoUrl").ifBlank { raw.stringOrEmpty("repo_url") }
            if (repoUrl.isBlank()) return@mapNotNull null
            BuildModuleCatalogItem(
                name = raw.stringOrEmpty("name").ifBlank { repoUrl.toCatalogFallbackName() },
                version = raw.stringOrEmpty("version"),
                description = raw.stringOrEmpty("description"),
                repoUrl = repoUrl,
                author = raw.stringOrEmpty("author"),
                homepage = raw.stringOrEmpty("homepage"),
                kind = normalizeBuildModuleCatalogKind(
                    raw.stringOrEmpty("kind").ifBlank { raw.stringOrEmpty("type") }
                ),
                moduleSetId = raw.stringOrEmpty("moduleSetId").ifBlank { raw.stringOrEmpty("module_set_id") },
                children = raw.arrayOrEmpty("children").mapNotNull { childElement ->
                    val child = childElement.asJsonObjectOrNull() ?: return@mapNotNull null
                    val childUrl = child.stringOrEmpty("repoUrl").ifBlank { child.stringOrEmpty("repo_url") }
                    if (childUrl.isBlank()) return@mapNotNull null
                    BuildModuleCatalogChild(
                        id = child.stringOrEmpty("id"),
                        name = child.stringOrEmpty("name").ifBlank { childUrl.toCatalogFallbackName() },
                        description = child.stringOrEmpty("description"),
                        repoUrl = childUrl
                    )
                }
            )
        }.distinctBy { it.repoUrl.trim().lowercase() }
        return ParsedBuildModuleCatalogDocument(
            name = document.stringOrEmpty("name").ifBlank { repositoryUrl.toCatalogFallbackName() },
            modules = modules,
            skippedCount = (rawModules.size() - modules.size).coerceAtLeast(0)
        )
    }

    internal fun parseBuildModuleSetChildren(body: String): List<BuildModuleCatalogChild> {
        val values = parseModuleConfValues(body)
        return values["ABK_MODULE_SET_ITEMS"].orEmpty()
            .lineSequence()
            .map(String::trim)
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .mapNotNull { line ->
                val parts = line.split('|')
                if (parts.size < 4) return@mapNotNull null
                val id = parts[0].trim()
                val name = parts[1].trim()
                val description = parts[2].trim()
                val repoUrl = parts[3].trim()
                if (id.isBlank() || name.isBlank() || repoUrl.isBlank()) return@mapNotNull null
                BuildModuleCatalogChild(id = id, name = name, description = description, repoUrl = repoUrl)
            }
            .distinctBy { it.id.lowercase() }
            .toList()
    }

    private fun parseModuleConfValues(body: String): Map<String, String> {
        val values = linkedMapOf<String, String>()
        val lines = body.lines()
        var index = 0
        while (index < lines.size) {
            val clean = lines[index].substringBefore('#').trim()
            if (clean.isBlank() || '=' !in clean) {
                index++
                continue
            }
            val key = clean.substringBefore('=').trim()
            var value = clean.substringAfter('=').trim()
            if ((value == "'" || value == "\"") && index + 1 < lines.size) {
                val quote = value
                val collected = mutableListOf<String>()
                index++
                while (index < lines.size && lines[index].trim() != quote) {
                    collected += lines[index]
                    index++
                }
                value = collected.joinToString("\n")
            } else if (value.length >= 2 && value.first() == value.last() && value.first() in setOf('\'', '"')) {
                value = value.substring(1, value.length - 1)
            }
            if (key.isNotBlank()) values[key] = value
            index++
        }
        return values
    }

    internal fun parseAppUpdateMetadata(body: String): AppUpdateMetadata {
        val root = JsonParser.parseString(body)
        val document = root.asJsonObjectOrNull() ?: error(tr(R.string.gh_root_must_be_object))
        return AppUpdateMetadata(
            stable = parseAppUpdateChannelEntries(document.objectOrNull("stable")),
            unstable = parseAppUpdateChannelEntries(document.objectOrNull("unstable"))
        )
    }

    private fun parseAppUpdateChannelEntries(raw: JsonObject?): AppUpdateChannelEntries =
        AppUpdateChannelEntries(
            normal = raw?.objectOrNull("normal")?.let(::sanitizeAppUpdateEntry),
            dev = raw?.objectOrNull("dev")?.let(::sanitizeAppUpdateEntry)
        )

    private fun sanitizeAppUpdateEntry(raw: JsonObject): AppUpdateEntry? {
        val versionCode = raw.longOrZero("versionCode")
            .takeIf { it > 0L }
            ?: raw.longOrZero("version_code").takeIf { it > 0L }
            ?: return null
        val versionName = raw.stringOrEmpty("versionName")
            .ifBlank { raw.stringOrEmpty("version_name") }
            .ifBlank { versionCode.toString() }
        return AppUpdateEntry(
            versionName = versionName,
            versionCode = versionCode,
            downloadUrl = raw.stringOrEmpty("downloadUrl").ifBlank { raw.stringOrEmpty("download_url") },
            publishedAt = raw.stringOrEmpty("publishedAt").ifBlank { raw.stringOrEmpty("published_at") },
            buildTimestampEpochMillis = raw.longOrZero("buildTimestampEpochMillis")
                .takeIf { it > 0L }
                ?: raw.longOrZero("build_timestamp_epoch_millis"),
            sourceWorkflow = raw.stringOrEmpty("sourceWorkflow").ifBlank { raw.stringOrEmpty("source_workflow") },
            commitSha = raw.stringOrEmpty("commitSha").ifBlank { raw.stringOrEmpty("commit_sha") },
            runId = raw.longOrZero("runId").takeIf { it > 0L } ?: raw.longOrZero("run_id")
        )
    }

    private fun sanitizeRuntimeCatalogItem(raw: JsonObject): RuntimeModuleCatalogItem? {
        val versions = raw.arrayOrEmpty("versions")
        val latestVersion = versions.firstOrNull()?.asJsonObjectOrNull()
        val zipUrl = latestVersion?.stringOrEmpty("zipUrl").orEmpty()
        val name = raw.stringOrEmpty("name")
        if (name.isBlank() || zipUrl.isBlank()) return null
        return RuntimeModuleCatalogItem(
            id = raw.stringOrEmpty("id").ifBlank { name.lowercase().replace(' ', '_') },
            name = name,
            version = latestVersion?.stringOrEmpty("version").orEmpty().ifBlank { raw.stringOrEmpty("version") },
            versionCode = latestVersion?.longOrZero("versionCode").takeIf { it != null && it > 0L }
                ?: raw.longOrZero("versionCode"),
            author = raw.stringOrEmpty("author"),
            description = raw.stringOrEmpty("description"),
            zipUrl = zipUrl,
            changelog = latestVersion?.stringOrEmpty("changelog").orEmpty(),
            support = raw.stringOrEmpty("support"),
            donate = raw.stringOrEmpty("donate"),
            website = raw.stringOrEmpty("website"),
            cover = raw.stringOrEmpty("cover"),
            icon = raw.stringOrEmpty("icon"),
            verified = raw.booleanOrFalse("verified"),
            minApi = raw.intOrNull("minApi"),
            maxApi = raw.intOrNull("maxApi")
        )
    }

    private fun JsonElement.asJsonObjectOrNull(): JsonObject? =
        takeIf { it.isJsonObject }?.asJsonObject

    private fun JsonObject.objectOrNull(name: String): JsonObject? =
        get(name)?.asJsonObjectOrNull()

    private fun JsonObject.stringOrEmpty(name: String): String =
        get(name)
            ?.takeIf { !it.isJsonNull && it.isJsonPrimitive }
            ?.asString
            ?.trim()
            .orEmpty()

    private fun JsonObject.intOrNull(name: String): Int? =
        get(name)
            ?.takeIf { !it.isJsonNull && it.isJsonPrimitive }
            ?.asInt

    private fun JsonObject.longOrZero(name: String): Long =
        get(name)
            ?.takeIf { !it.isJsonNull && it.isJsonPrimitive }
            ?.asLong
            ?: 0L

    private fun JsonObject.booleanOrFalse(name: String): Boolean =
        get(name)
            ?.takeIf { !it.isJsonNull && it.isJsonPrimitive }
            ?.asBoolean
            ?: false

    private fun JsonObject.arrayOrEmpty(name: String): JsonArray =
        get(name)?.takeIf { !it.isJsonNull && it.isJsonArray }?.asJsonArray ?: JsonArray()

    private fun String.toCatalogFallbackName(): String = trim()
        .trimEnd('/')
        .substringAfterLast('/')
        .removeSuffix(".git")
        .ifBlank { tr(R.string.gh_catalog_fallback_name) }

    private companion object {
        const val DEFAULT_LOG_BUFFER_SIZE = 8 * 1024
        const val BUILD_MODULE_CATALOG_INDEX_FILE = "abk-modules.json"
    }
}

internal data class GithubRepositoryParts(
    val owner: String,
    val repo: String,
    val branch: String?
)

data class DetectedKernelVersion(
    val major: Int,
    val patchlevel: Int,
    val sublevel: Int
) {
    fun toVersionString(): String = "$major.$patchlevel.$sublevel"
}

internal data class ParsedRuntimeModuleCatalogDocument(
    val name: String,
    val modules: List<RuntimeModuleCatalogItem>,
    val skippedCount: Int
)

internal data class ParsedBuildModuleCatalogDocument(
    val name: String,
    val modules: List<BuildModuleCatalogItem>,
    val skippedCount: Int
)
