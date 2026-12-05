package com.abk.kernel.viewmodel

import android.app.Application
import androidx.annotation.VisibleForTesting
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import com.abk.kernel.utils.LocaleHelper
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.viewModelScope
import com.abk.kernel.BuildConfig
import com.abk.kernel.R
import com.abk.kernel.data.model.*
import com.abk.kernel.data.repository.GitHubRepository
import com.abk.kernel.data.repository.PreferencesRepository
import com.abk.kernel.data.repository.Result
import com.abk.kernel.logic.BuildUiAnswers
import com.abk.kernel.logic.BuildUiParseResult
import com.abk.kernel.logic.BuildUiSpec
import com.abk.kernel.logic.BuildUiSpecParser
import com.abk.kernel.logic.ForkUpdate
import com.abk.kernel.logic.evaluateForkUpdate
import com.abk.kernel.logic.needsForkUpdate
import com.abk.kernel.utils.BackgroundImageStorage
import com.abk.kernel.utils.BuildMonitorService
import com.abk.kernel.utils.BuildProgressUtils
import com.abk.kernel.utils.CustomFontStorage
import com.abk.kernel.utils.buildDisplaySnapshot
import com.abk.kernel.utils.computeKindBuildProgress
import com.abk.kernel.utils.DownloadDirectoryUtils
import com.abk.kernel.utils.ForkSigningImportError
import com.abk.kernel.utils.ForkSigningImportException
import com.abk.kernel.utils.ForkSigningMaterial
import com.abk.kernel.utils.ForkSigningManager
import com.abk.kernel.utils.ForkSigningPublicKeyResolver
import com.abk.kernel.utils.ForkSigningPublicKeyValue
import com.abk.kernel.utils.DownloadUtils
import com.abk.kernel.utils.FailureLogExtractor
import com.abk.kernel.utils.INVALID_FORK_SIGNING_PUBLIC_KEY_MESSAGE
import com.abk.kernel.utils.NotificationUtils
import com.abk.kernel.utils.WorkflowStepI18n
import com.abk.kernel.utils.BUNDLED_SUSFS_VERSION
import com.abk.kernel.utils.RootUtils
import com.abk.kernel.utils.defaultSusfsConfig
import com.abk.kernel.utils.normalizeSusfsConfig
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

// ── UI State ─────────────────────────────────────────────────────────────────

enum class AuthStep { INTRO, LOGIN, FORK_CHECK }

enum class WorkflowStepI18nRefreshReason {
    SYNC_GATE,
    LANGUAGE,
}

enum class ManagerAccessState {
    UNKNOWN,
    NATIVE_MANAGER,
    ROOT_ONLY,
    NO_ROOT,
    NATIVE_KERNEL_NO_MANAGER
}

data class WorkflowEnablementPrompt(
    val message: String,
    val actionUrl: String
)

enum class BuildPlanShareScope { FULL, FEATURES_ONLY }

data class BuildPlanImportPreview(
    val plan: BuildPlan,
    val scope: BuildPlanShareScope
)

data class CustomKernelOptionsImportResult(
    val options: List<CustomKernelOption>,
    val importedCount: Int,
    val skippedCount: Int,
    val duplicateCount: Int
)

data class CustomKernelOptionSummary(
    val total: Int,
    val enabled: Int,
    val disabled: Int,
    val ignored: Int
)

data class MainUiState(
    val authStep: AuthStep = AuthStep.INTRO,
    val rootGranted: Boolean = false,
    val isLoggedIn: Boolean = false,
    val user: GitHubUser? = null,
    val forkRepo: GitHubRepo? = null,
    /** The account's repository builds are dispatched into, once the user did not keep the fork. */
    val buildRepo: GitHubRepo? = null,
    /** Repositories the account may dispatch into, filled by [refreshBuildTargetOptions]. */
    val buildRepoOptions: List<GitHubRepo> = emptyList(),
    /** Branch builds are dispatched from; the repository's default until the user picks another. */
    val buildBranch: String = "",
    val buildBranchOptions: List<String> = emptyList(),
    val buildBranchLoading: Boolean = false,
    val buildBranchError: String? = null,
    val buildTargetLoading: Boolean = false,
    val buildTargetError: String? = null,
    /** The form `abk/buildui.yml` in the target repository draws; null when it has none. */
    val buildSpec: BuildUiSpec? = null,
    val buildSpecLoading: Boolean = false,
    /** Why there is no form: the file is missing or does not parse, or the repository cannot be read. */
    val buildSpecError: String? = null,
    /** The repository and ref [buildSpec] was read from, to skip a needless re-read. */
    internal val buildSpecSource: Pair<String, String>? = null,
    /** Upstream commits the fork lacks; see [ForkUpdate]. */
    val forkUpdate: ForkUpdate? = null,
    val behindBy: Int = 0,
    val showSyncPrompt: Boolean = false,
    val showOobe: Boolean = false,
    val showPreferencesResetNotice: Boolean = false,
    val oobeCompleted: Boolean = false,
    val isLoading: Boolean = false,
    val error: String? = null,
    val snackbarMessage: String? = null,
    val snackbarLongDuration: Boolean = false,
    // Device-flow OAuth
    val deviceCode: String? = null,
    val userCode: String? = null,
    val verificationUri: String? = null,
    val isPollingToken: Boolean = false,
    // Build
    val buildStatus: BuildStatus = BuildStatus.IDLE,
    val currentRun: WorkflowRun? = null,
    val recentRuns: List<WorkflowRun> = emptyList(),
    val isRefreshingRecentRuns: Boolean = false,
    val buildProgress: BuildProgress = BuildProgress(),
    val activeBuildRuns: List<WorkflowRun> = emptyList(),
    // Kernel-only mirrors of buildStatus/currentRun/activeBuildRuns. Used by the
    // Status screen "Last build" tile so it reflects only kernel-build activity
    // (filtering out manager builds such as KSU Manager / SukiSU Manager).
    val kernelBuildStatus: BuildStatus = BuildStatus.IDLE,
    val kernelCurrentRun: WorkflowRun? = null,
    val kernelActiveBuildRuns: List<WorkflowRun> = emptyList(),
    val kernelBuildProgress: BuildProgress = BuildProgress(),
    // Manager-only build mirror, symmetric to the kernel one above. Lets the
    // Status screen surface a Manager-App build (Build ABK App / KSU Manager)
    // independently of any kernel work.
    val managerBuildStatus: BuildStatus = BuildStatus.IDLE,
    val managerCurrentRun: WorkflowRun? = null,
    val managerActiveBuildRuns: List<WorkflowRun> = emptyList(),
    val managerBuildProgress: BuildProgress = BuildProgress(),
    val buildProgressByRunId: Map<Long, BuildProgress> = emptyMap(),
    val buildConfig: KernelBuildConfig = KernelBuildConfig(),
    val buildPlans: List<BuildPlan> = emptyList(),
    val buildQueue: List<BuildQueueItem> = emptyList(),
    val buildQueueProcessing: Boolean = false,
    val cancellingWorkflowRunIds: Set<Long> = emptySet(),
    val runtimeModuleRepositories: List<RuntimeModuleRepository> = emptyList(),
    val buildModuleRepositories: List<ModuleCatalogRepository> = emptyList(),
    val refreshingRuntimeModuleRepositoryIds: Set<String> = emptySet(),
    val refreshingBuildModuleRepositoryIds: Set<String> = emptySet(),
    val validatingCustomExternalModule: Boolean = false,
    val customExternalModuleError: String? = null,
    val recommendedBuildConfig: KernelBuildConfig? = null,
    val workflowEnablementPrompt: WorkflowEnablementPrompt? = null,
    val buildParameterSummaries: Map<Long, BuildParameterSummary> = emptyMap(),
    val loadingBuildParameterRunIds: Set<Long> = emptySet(),
    val buildParameterErrors: Map<Long, String> = emptyMap(),
    val dismissedFailedRunIds: Set<Long> = emptySet(),
    val sessionGhostFailedRuns: Map<Long, WorkflowRun> = emptyMap(),
    val workflowJobsByRunId: Map<Long, List<com.abk.kernel.data.model.WorkflowJob>> = emptyMap(),
    val workflowJobsLoading: Set<Long> = emptySet(),
    val workflowJobsErrors: Map<Long, String> = emptyMap(),
    val failedRunLogExcerpts: Map<Long, String> = emptyMap(),
    val failedRunLogLoading: Set<Long> = emptySet(),
    // Download
    val downloadedArtifacts: List<DownloadedArtifact> = emptyList(),
    val artifacts: List<BuildArtifact> = emptyList(),
    val prebuiltGkiReleases: List<PrebuiltGkiRelease> = emptyList(),
    val isLoadingPrebuiltGkiReleases: Boolean = false,
    val prebuiltGkiAssetsByReleaseId: Map<Long, List<PrebuiltGkiAsset>> = emptyMap(),
    val loadingPrebuiltGkiAssetReleaseIds: Set<Long> = emptySet(),
    val downloadProgress: Map<Long, Int> = emptyMap(),
    val activeDownloadTasks: List<ActiveDownloadTask> = emptyList(),
    val pendingAutoDownloadRunId: Long = -1L,
    val deletingWorkflowRunId: Long? = null,
    // Settings
    val termsLoaded: Boolean = false,
    val termsAccepted: Boolean = false,
    val autoDownload: Boolean = true,
    val notifyBuild: Boolean = true,
    val workflowForegroundRefreshEnabled: Boolean = PreferencesRepository.DEFAULT_WORKFLOW_FOREGROUND_REFRESH_ENABLED,
    val workflowForegroundRefreshIntervalSec: Int = PreferencesRepository.DEFAULT_WORKFLOW_FOREGROUND_REFRESH_INTERVAL_SEC,
    val themeMode: String = "dark",
    val dynamicColorEnabled: Boolean = true,
    val customThemeColorArgb: Int? = null,
    val customAccentColorArgb: Int? = null,
    val customBackgroundUri: String? = null,
    val backgroundImageEnabled: Boolean = false,
    val uiSurfaceAlpha: Float = 1f,
    /** "hand" (built-in), "system" or "custom"; see [PreferencesRepository.normalizeUiFontMode]. */
    val uiFontMode: String = PreferencesRepository.UI_FONT_MODE_HAND,
    /** Display name of the picked custom font; null while none was ever picked. */
    val uiCustomFontName: String? = null,
    /** The picked font file has gone missing since it was chosen. */
    val uiCustomFontMissing: Boolean = false,
    val blurEnabled: Boolean = true,
    val blurBackgroundExpEnabled: Boolean = false,
    val downloadDirectory: String = DownloadDirectoryUtils.defaultDirectoryPath(),
    val downloadMirrorBaseUrl: String = "",
    val downloadThreadCount: Int = PreferencesRepository.DEFAULT_DOWNLOAD_THREAD_COUNT,
    val prebuiltGkiEnabled: Boolean = true,
    val artifactSigningVerificationEnabled: Boolean = true,
    val artifactSigningConfigured: Boolean = false,
    val artifactSigningOperationInFlight: Boolean = false,
    val customSourceSecretConfigured: Boolean = false,
    val customSourceSecretOperationInFlight: Boolean = false,
    val kernelRunnerSettings: KernelRunnerSettingsUiState = KernelRunnerSettingsUiState(),
    val customSourceDetecting: Boolean = false,
    val customSourceDetectError: String? = null,
    val appUpdateStability: String = APP_UPDATE_STABILITY_STABLE,
    val appUpdateLine: String = APP_UPDATE_LINE_NORMAL,
    val appUpdateChecking: Boolean = false,
    val appUpdateDownloading: Boolean = false,
    val appUpdateDownloadProgress: Int = 0,
    val appUpdateInfo: AppUpdateCheckResult? = null,
    val appUpdateError: String? = null,
    val appUpdatePendingInstallPath: String? = null,
    val predictiveBackEnabled: Boolean = true,
    val runtimeNavigationEnabled: Boolean = false,
    val webViewDebugEnabled: Boolean = false,
    val managerAccessState: ManagerAccessState = ManagerAccessState.UNKNOWN,
    val managerAccessError: String? = null,
    val hasNativeManagerPermission: Boolean = false,
    val abkRuntimeStatus: AbkRuntimeStatus? = null,
    val abkRuntimeLoading: Boolean = false,
    val abkRuntimeError: String? = null,
    val abkRuntimeModuleActionId: String? = null,
    val abkRuntimeModuleActionTitle: String? = null,
    val abkRuntimeModuleActionOutput: List<String> = emptyList(),
    val managerSettingsBackend: String? = null,
    val managerSettingsTitle: String = "",
    val managerSettingsItems: List<ManagerSettingItem> = emptyList(),
    val managerSettingsLoading: Boolean = false,
    val managerSettingsError: String? = null,
    val managerSettingActionId: String? = null,
    val kernelTcpCongestionControl: KernelTcpCongestionControlState? = null,
    val kernelCapabilitiesLoading: Boolean = false,
    val kernelCapabilitiesError: String? = null,
    val kernelCapabilityActionId: String? = null,
    val susfsRuntimeStatus: SusfsRuntimeStatus? = null,
    val susfsConfig: SusfsConfig = defaultSusfsConfig(),
    val susfsLoading: Boolean = false,
    val susfsSaving: Boolean = false,
    val susfsError: String? = null,
    val susfsLastApplyOutput: List<String> = emptyList(),
    val managerToolsLoading: Boolean = false,
    val managerToolsError: String? = null,
    val managerToolActionId: String? = null,
    val selinuxEnforcing: Boolean = true,
    val selinuxModeText: String = "",
    val umountPaths: List<String> = emptyList(),
    val appProfileTemplates: List<AppProfileTemplateItem> = emptyList(),
    val appProfileTemplatesLoading: Boolean = false,
    val appProfileTemplatesError: String? = null,
    val selectedAppProfileTemplateId: String? = null,
    val selectedAppProfileTemplateContent: String = "",
    val appProfileTemplateSaving: Boolean = false,
    val rootGrantApps: List<RootGrantApp> = emptyList(),
    val rootGrantRuntimeBackend: String? = null,
    val rootGrantLoading: Boolean = false,
    val rootGrantError: String? = null,
    val rootGrantDetailApp: RootGrantApp? = null,
    val rootGrantDetailLoading: Boolean = false,
    val rootGrantDetailWarning: String? = null,
    val rootGrantRecoveryNotice: RootGrantRecoveryNotice? = null,
    val rootGrantSavingPackage: String? = null
) {
    val isDownloading: Boolean
        get() = activeDownloadTasks.isNotEmpty() || downloadProgress.isNotEmpty()
}

class MainViewModel @JvmOverloads constructor(
    application: Application,
    github: GitHubRepository = GitHubRepository(),
    private val registerStatusBroadcast: Boolean = true,
) : AndroidViewModel(application) {
    private val forkSigningInitMutex = Mutex()

    private val prefs = PreferencesRepository(application)
    val github: GitHubRepository = github
    private val forkSigningPublicKeyResolver = ForkSigningPublicKeyResolver(
        assetName = FORK_ARTIFACT_SIGNING_PUBLIC_KEY_ASSET_NAME,
        downloadReleaseAssetText = this.github::downloadReleaseAssetText
    )
    private val gson = Gson()
    private val ksuModuleListType = object : TypeToken<List<Map<String, Any?>>>() {}.type
    private var hasSavedBuildConfig = false
    private val monitoredRunIds = mutableSetOf<Long>()
    private val preparedMirrorArtifacts = mutableMapOf<Long, Set<String>>()
    private val artifactDownloadJobs = mutableMapOf<Long, Job>()
    private val ghostPersistMutex = Mutex()
    private var appUpdateDownloadJob: Job? = null
    private val cancelledArtifactDownloadKeys = java.util.concurrent.ConcurrentHashMap.newKeySet<Long>()
    private var hasCheckedWorkflowEnablementThisLaunch = false
    private var hasRefreshedGitHubSessionThisLaunch = false
    private var appMainUiEnteredAtMs: Long = 0L
    private var forkI18nGateOpenedAtMs: Long = 0L
    private var forkSyncGeneration: Int = 0
    private var workflowStepI18nJob: Job? = null
    private var workflowStepI18nLanguageJob: Job? = null
    private var lastScheduledWorkflowStepLang: String? = null
    private var lastScheduledWorkflowStepSyncGeneration: Int = -1
    private val workflowStepI18nSnackbarShown = mutableSetOf<String>()
    private var buildQueueJob: Job? = null
    private var recentRunsRefreshJob: Job? = null
    private var recentRunsRefreshGeneration = 0
    private var recentRunsRefreshIncludesCompletedArtifacts = false
    private val lateFailedArtifactWatchJobs = mutableMapOf<Long, Job>()
    private var foregroundWorkflowRefreshJob: Job? = null
    private var foregroundWorkflowRefreshIntervalSec =
        PreferencesRepository.DEFAULT_WORKFLOW_FOREGROUND_REFRESH_INTERVAL_SEC
    private var appInForeground = false

    private lateinit var workflowBurstController: WorkflowStatusBurstController
    private lateinit var workflowArtifacts: WorkflowArtifactCoordinator
    private lateinit var authOobe: AuthOobeCoordinator
    private lateinit var runtime: RuntimeCoordinator

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()
    private var kernelRunnerAuthIdentity: Pair<String?, String?>? = null
    private val kernelRunnerSettingsCoordinator = KernelRunnerSettingsCoordinator(
        scope = viewModelScope,
        github = github,
        readContext = { kernelRunnerContext() },
        readState = { _uiState.value.kernelRunnerSettings },
        updateState = { settings -> _uiState.update { it.copy(kernelRunnerSettings = settings) } },
        unexpectedError = { text(R.string.settings_kernel_runner_request_failed) }
    )

    private val _uiSurfaceAlphaPreview = MutableStateFlow(1f)
    val uiSurfaceAlphaPreview: StateFlow<Float> = _uiSurfaceAlphaPreview.asStateFlow()
    private var uiSurfaceAlphaPreviewDirty = false

    private fun text(@StringRes resId: Int, vararg args: Any): String =
        LocaleHelper.str(resId, *args)

    @StringRes
    private fun importSigningErrorMessage(reason: ForkSigningImportError): Int = when (reason) {
        ForkSigningImportError.EMPTY_PUBLIC_KEY -> R.string.settings_security_import_public_key_required
        ForkSigningImportError.EMPTY_PRIVATE_KEY -> R.string.settings_security_import_private_key_required
        ForkSigningImportError.INVALID_PUBLIC_KEY -> R.string.settings_security_import_invalid_public_key
        ForkSigningImportError.INVALID_PRIVATE_KEY -> R.string.settings_security_import_invalid_private_key
        ForkSigningImportError.KEY_MISMATCH -> R.string.settings_security_import_key_pair_mismatch
    }

    private fun managerAccessErrorMessage(
        access: RootUtils.ManagerAccessInfo,
        rootGranted: Boolean
    ): String {
        access.diagnostic?.takeIf { it.isNotBlank() }?.let { return it }
        return when (access.kind) {
            RootUtils.ManagerAccessKind.NATIVE_MANAGER -> ""
            RootUtils.ManagerAccessKind.NO_ROOT -> text(R.string.vm_external_manager_no_root)
            RootUtils.ManagerAccessKind.ROOT_ONLY -> text(R.string.vm_external_root_no_native_permission)
            RootUtils.ManagerAccessKind.NATIVE_KERNEL_NO_MANAGER ->
                text(R.string.vm_native_kernel_no_manager)
        }
    }

    private val statusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val status = intent?.getStringExtra(BuildMonitorService.EXTRA_STATUS) ?: return
            val runJson = intent.getStringExtra(BuildMonitorService.EXTRA_RUN) ?: return
            try {
                val run = com.google.gson.Gson().fromJson(runJson, WorkflowRun::class.java)
                val progress = intent.getStringExtra(BuildMonitorService.EXTRA_PROGRESS)?.let {
                    runCatching { gson.fromJson(it, BuildProgress::class.java) }.getOrNull()
                } ?: _uiState.value.buildProgress
                val bs = when (status) {
                    "queued", "waiting", "requested", "pending" -> BuildStatus.QUEUED
                    "in_progress" -> BuildStatus.IN_PROGRESS
                    "completed" -> when (run.conclusion) {
                        "success" -> BuildStatus.SUCCESS
                        "cancelled" -> BuildStatus.CANCELLED
                        else -> BuildStatus.FAILURE
                    }
                    else -> BuildStatus.IDLE
                }
                updateWithGhostPersist {
                    val cancelling = run.id in it.cancellingWorkflowRunIds
                    if (cancelling && status != "completed") {
                        it.copy(recentRuns = it.recentRuns.replaceRun(run))
                    } else {
                        it.withBuildRunDisplay(
                            run = run,
                            status = bs,
                            progress = progress,
                            cancellingWorkflowRunIds = if (status == "completed") {
                                it.cancellingWorkflowRunIds - run.id
                            } else {
                                it.cancellingWorkflowRunIds
                            }
                        )
                    }
                }
                syncBuildQueueWithRun(run, bs)
                if (bs == BuildStatus.IN_PROGRESS) {
                    maybeLoadArtifactsWhileRunning(run.id)
                }
                if (bs == BuildStatus.SUCCESS) {
                    loadArtifacts(run.id, autoDownload = true, retryWhenEmpty = true, force = true)
                }
                if (bs == BuildStatus.FAILURE) {
                    viewModelScope.launch {
                        if (prefs.pendingAutoDownloadRunId.first() == run.id) {
                            prefs.clearPendingAutoDownloadRunId()
                        }
                    }
                    watchLateArtifactsForFailedRun(run.id)
                }
                if (bs !in ACTIVE_BUILD_STATUSES) {
                    monitoredRunIds.remove(run.id)
                    processBuildQueue()
                }
            } catch (_: Exception) {}
        }
    }

    init {
        workflowBurstController = WorkflowStatusBurstController(
            scope = viewModelScope,
            github = github,
            onRunPolled = { run ->
                updateWithGhostPersist { state ->
                    var next = state.copy(recentRuns = state.recentRuns.replaceRun(run))
                    val trackDisplay = state.activeBuildRuns.any { it.id == run.id } ||
                        (run.isFailedFlashRun() && run.id !in state.dismissedFailedRunIds)
                    if (trackDisplay) {
                        next = next.withBuildRunDisplay(
                            run = run,
                            status = run.toBuildStatus(),
                            progress = state.buildProgressByRunId[run.id]
                                ?: BuildProgressUtils.defaultFor(run),
                        )
                    }
                    next
                }
                syncBuildQueueWithRun(run, run.toBuildStatus())
            },
        )
        workflowArtifacts = WorkflowArtifactCoordinator(
            scope = viewModelScope,
            github = github,
            prefs = prefs,
            gson = gson,
            readState = { _uiState.value },
            updateState = { transform -> _uiState.update(transform) },
            repoSlug = { state -> buildRepoTarget(state) },
            workflowRunTitle = { runId -> text(R.string.vm_workflow_run_title, runId) },
            toBuildArtifact = { artifact, runId, title -> artifact.toBuildArtifact(runId, title) },
            burstMaybeStart = { runId, run ->
                val state = _uiState.value
                val owner = state.user?.login ?: return@WorkflowArtifactCoordinator
                val repoName = buildRepoTarget(state)?.second ?: return@WorkflowArtifactCoordinator
                workflowBurstController.maybeStart(
                    runId,
                    owner,
                    repoName,
                    run,
                    remoteArtifactsForRun(runId),
                )
            },
            maybeAutoDownload = { runId, artifacts, requestedByMonitor ->
                maybeAutoDownloadRun(runId, artifacts, requestedByMonitor)
            },
        )
        authOobe = AuthOobeCoordinator(
            scope = viewModelScope,
            github = github,
            prefs = prefs,
            readState = { _uiState.value },
            updateState = { transform -> _uiState.update(transform) },
            fetchUser = { reportError -> fetchAuthenticatedUserAndStore(reportError) },
            requestForkCheck = { close -> checkFork(showSyncPrompt = true, closeOobeWhenReady = close) },
            onGitHubSessionRefreshed = { hasRefreshedGitHubSessionThisLaunch = true },
            text = { resId, args -> text(resId, *args) },
        )
        runtime = RuntimeCoordinator(
            scope = viewModelScope,
            app = getApplication(),
            github = github,
            prefs = prefs,
            gson = gson,
            ksuModuleListType = ksuModuleListType,
            readState = { _uiState.value },
            updateState = { transform -> _uiState.update(transform) },
            resolveManagerAccess = { rootGranted -> resolveManagerAccess(rootGranted) },
            managerAccessErrorMessage = { access, rootGranted ->
                managerAccessErrorMessage(access, rootGranted)
            },
            str = { resId, args -> text(resId, *args) },
        )
        observePreferences()
        viewModelScope.launch {
            uiState.map { kernelRunnerContext(it) }.distinctUntilChanged().collect {
                kernelRunnerSettingsCoordinator.contextChanged()
            }
        }
        migrateBackgroundUriToInternalStorage()
        observeForegroundWorkflowRefresh()
        if (registerStatusBroadcast) {
            registerStatusReceiver()
        }
    }

    /**
     * One-time migration: older installs persisted the picker's `content://` URI. Copy it
     * into app-private storage so cold starts decode a local file instead of a cold content
     * provider (slow wallpaper / black flash after the app is killed and reopened). Runs
     * only while the stored URI is not already a local file.
     */
    private fun migrateBackgroundUriToInternalStorage() {
        viewModelScope.launch {
            val uriString = prefs.customBackgroundUri.first() ?: return@launch
            if (!BackgroundImageStorage.needsCopy(uriString)) return@launch
            val fileUri = withContext(Dispatchers.IO) {
                BackgroundImageStorage.copyToInternalStorage(getApplication(), Uri.parse(uriString))
            } ?: return@launch
            // Only swap if the user has not picked a different background meanwhile.
            if (prefs.customBackgroundUri.first() == uriString) {
                prefs.setBackgroundImageUri(fileUri.toString())
            }
        }
    }

    private fun observePreferences() {
        viewModelScope.launch {
            combine(
                prefs.accessToken,
                prefs.username,
                prefs.avatarUrl,
                prefs.autoDownload,
                prefs.notifyBuild
            ) { token, name, avatar, autoDl, notify ->
                Quintuple(token, name, avatar, autoDl, notify)
            }.collect { (token, name, avatar, autoDl, notify) ->
                val identity = token to name
                if (kernelRunnerAuthIdentity != identity) {
                    kernelRunnerAuthIdentity = identity
                    kernelRunnerSettingsCoordinator.contextChanged(force = true)
                }
                if (!token.isNullOrBlank()) {
                    github.updateToken(token)
                    _uiState.update {
                        it.copy(
                            isLoggedIn = true,
                            autoDownload = autoDl,
                            notifyBuild = notify
                        )
                    }
                    if (!name.isNullOrBlank()) {
                        _uiState.update { state ->
                            state.copy(
                                user = state.user?.copy(login = name, avatarUrl = avatar ?: "")
                                    ?: GitHubUser(name, 0, name, avatar ?: "", "")
                            )
                        }
                    }
                    if (!_uiState.value.isPollingToken && !hasRefreshedGitHubSessionThisLaunch) {
                        hasRefreshedGitHubSessionThisLaunch = true
                        viewModelScope.launch {
                            refreshGitHubSessionOnLaunch(name.isNullOrBlank())
                        }
                    }
                } else {
                    github.updateToken(null)
                    hasCheckedWorkflowEnablementThisLaunch = false
                    hasRefreshedGitHubSessionThisLaunch = false
                    _uiState.update {
                        it.copy(
                            isLoggedIn = false,
                            user = null,
                            forkRepo = null,
                            behindBy = 0,
                            showSyncPrompt = false,
                            autoDownload = autoDl,
                            notifyBuild = notify
                        )
                    }
                }
            }
        }
        viewModelScope.launch {
            prefs.termsAcceptedVersion.collect { version ->
                _uiState.update {
                    it.copy(
                        termsLoaded = true,
                        termsAccepted = version >= PreferencesRepository.CURRENT_TERMS_VERSION
                    )
                }
            }
        }
        viewModelScope.launch {
            prefs.oobeCompleted.collect { completed ->
                _uiState.update { state -> state.copy(oobeCompleted = completed) }
            }
        }
        viewModelScope.launch {
            prefs.preferencesResetNoticePending.collect { pending ->
                _uiState.update { state -> state.copy(showPreferencesResetNotice = pending) }
            }
        }
        viewModelScope.launch {
            combine(
                prefs.themeMode,
                prefs.dynamicColorEnabled,
                prefs.customThemeColorArgb,
                prefs.customAccentColorArgb
            ) { mode, dynamicColorEnabled, themeColor, accentColor ->
                ThemePreferences(mode, dynamicColorEnabled, themeColor, accentColor)
            }.collect { themePrefs ->
                _uiState.update {
                    it.copy(
                        themeMode = themePrefs.themeMode,
                        dynamicColorEnabled = themePrefs.dynamicColorEnabled,
                        customThemeColorArgb = themePrefs.customThemeColorArgb,
                        customAccentColorArgb = themePrefs.customAccentColorArgb
                    )
                }
            }
        }
        viewModelScope.launch {
            prefs.downloadDirectory.collect { path ->
                _uiState.update { it.copy(downloadDirectory = path) }
            }
        }
        viewModelScope.launch {
            prefs.downloadMirrorBaseUrl.collect { url ->
                _uiState.update { it.copy(downloadMirrorBaseUrl = url) }
            }
        }
        viewModelScope.launch {
            prefs.downloadThreadCount.collect { count ->
                _uiState.update { it.copy(downloadThreadCount = count) }
            }
        }
        viewModelScope.launch {
            combine(
                prefs.customBackgroundUri,
                prefs.backgroundImageEnabled,
                prefs.uiSurfaceAlpha
            ) { uri, enabled, alpha ->
                BackgroundPreferences(uri, enabled, alpha)
            }.collect { backgroundPrefs ->
                if (!uiSurfaceAlphaPreviewDirty) {
                    // No drag in progress: keep the preview and the persisted value in
                    // sync (this also restores the preview after an interrupted drag via
                    // syncUiSurfaceAlphaPreview()).
                    _uiSurfaceAlphaPreview.value = backgroundPrefs.alpha
                    _uiState.update {
                        it.copy(
                            customBackgroundUri = backgroundPrefs.uri,
                            backgroundImageEnabled = backgroundPrefs.enabled,
                            uiSurfaceAlpha = backgroundPrefs.alpha,
                        )
                    }
                } else {
                    // Drag in progress: a late DataStore emission from an earlier commit
                    // must not yank the slider thumb back or override the live preview,
                    // but background URI/enabled still need to keep up.
                    _uiState.update {
                        it.copy(
                            customBackgroundUri = backgroundPrefs.uri,
                            backgroundImageEnabled = backgroundPrefs.enabled,
                        )
                    }
                }
            }
        }
        viewModelScope.launch {
            combine(
                prefs.uiFontMode,
                prefs.uiCustomFontPath,
                prefs.uiCustomFontName,
            ) { mode, path, name -> FontPreferences(mode, path, name) }.collect { fontPrefs ->
                // Resolved here, not in the theme: a file that vanished (cleared storage,
                // an update that dropped it) falls back to the built-in face and says so,
                // instead of the whole UI rendering without a typeface.
                val path = CustomFontStorage.resolveFontPath(fontPrefs.customFontPath)
                val customSelected = fontPrefs.mode == PreferencesRepository.UI_FONT_MODE_CUSTOM
                _uiState.update {
                    it.copy(
                        uiFontMode = if (customSelected && path == null) {
                            PreferencesRepository.UI_FONT_MODE_HAND
                        } else {
                            fontPrefs.mode
                        },
                        uiCustomFontName = fontPrefs.customFontName,
                        uiCustomFontMissing = customSelected && path == null,
                    )
                }
            }
        }
        viewModelScope.launch {
            combine(prefs.buildRepoFullName, prefs.buildRepoBranch) { fullName, branch ->
                fullName?.trim().orEmpty() to branch?.trim().orEmpty()
            }.distinctUntilChanged().collect { (fullName, branch) ->
                applyBuildRepoTarget(fullName, branch)
            }
        }
        viewModelScope.launch {
            prefs.blurEnabled.collect { enabled ->
                _uiState.update { it.copy(blurEnabled = enabled) }
            }
        }
        viewModelScope.launch {
            prefs.blurBackgroundExpEnabled.collect { enabled ->
                _uiState.update { it.copy(blurBackgroundExpEnabled = enabled) }
            }
        }
        viewModelScope.launch {
            prefs.prebuiltGkiEnabled.collect { enabled ->
                _uiState.update {
                    if (enabled) {
                        it.copy(prebuiltGkiEnabled = true)
                    } else {
                        it.copy(
                            prebuiltGkiEnabled = false,
                            prebuiltGkiReleases = emptyList(),
                            isLoadingPrebuiltGkiReleases = false,
                            prebuiltGkiAssetsByReleaseId = emptyMap(),
                            loadingPrebuiltGkiAssetReleaseIds = emptySet()
                        )
                    }
                }
            }
        }
        viewModelScope.launch {
            combine(
                prefs.artifactSigningVerificationEnabled,
                prefs.forkArtifactSigningPublicKey,
                prefs.forkArtifactSigningSecretName,
                prefs.forkArtifactSigningReleaseTag
            ) { enabled, publicKey, secretName, releaseTag ->
                SecuritySigningPreferences(
                    enabled = enabled,
                    configured = !publicKey.isNullOrBlank() && !secretName.isNullOrBlank() && !releaseTag.isNullOrBlank()
                )
            }.collect { securityPrefs ->
                _uiState.update {
                    it.copy(
                        artifactSigningVerificationEnabled = securityPrefs.enabled,
                        artifactSigningConfigured = securityPrefs.configured
                    )
                }
            }
        }
        viewModelScope.launch {
            combine(
                prefs.appUpdateStability,
                prefs.appUpdateLine
            ) { stability, line ->
                stability to line
            }.collect { (stability, line) ->
                _uiState.update { state ->
                    val resetResult = state.appUpdateStability != stability || state.appUpdateLine != line
                    state.copy(
                        appUpdateStability = stability,
                        appUpdateLine = line,
                        appUpdateInfo = if (resetResult) null else state.appUpdateInfo,
                        appUpdateError = if (resetResult) null else state.appUpdateError
                    )
                }
            }
        }
        viewModelScope.launch {
            prefs.predictiveBackEnabled.collect { enabled ->
                _uiState.update { it.copy(predictiveBackEnabled = enabled) }
            }
        }
        viewModelScope.launch {
            combine(
                prefs.workflowForegroundRefreshEnabled,
                prefs.workflowForegroundRefreshIntervalSec
            ) { enabled, intervalSec ->
                enabled to intervalSec
            }.collect { (enabled, intervalSec) ->
                foregroundWorkflowRefreshIntervalSec = intervalSec
                _uiState.update {
                    it.copy(
                        workflowForegroundRefreshEnabled = enabled,
                        workflowForegroundRefreshIntervalSec = intervalSec
                    )
                }
                updateForegroundWorkflowRefreshScheduler()
            }
        }
        viewModelScope.launch {
            prefs.buildConfigJson.collect { json ->
                if (!json.isNullOrBlank()) {
                    runCatching { gson.fromJson(json, KernelBuildConfig::class.java) }
                        .getOrNull()
                        ?.let { config ->
                            hasSavedBuildConfig = true
                            _uiState.update { it.copy(buildConfig = config) }
                        }
                }
            }
        }
        viewModelScope.launch {
            prefs.buildPlansJson.collect { json ->
                _uiState.update { it.copy(buildPlans = parseBuildPlans(json)) }
            }
        }
        viewModelScope.launch {
            prefs.buildQueueJson.collect { json ->
                _uiState.update { it.copy(buildQueue = parseBuildQueue(json)) }
                processBuildQueue()
            }
        }
        viewModelScope.launch {
            prefs.runtimeModuleRepositoriesJson.collect { json ->
                runtime.onRuntimeRepositoriesJsonChanged(json)
            }
        }
        viewModelScope.launch {
            prefs.buildModuleRepositoriesJson.collect { json ->
                val repositories = parseBuildModuleRepositories(json)
                _uiState.update { it.copy(buildModuleRepositories = repositories) }
                refreshStaleBuildModuleRepositories(repositories)
            }
        }
        viewModelScope.launch {
            prefs.downloadedArtifactsJson.collect { json ->
                val restored = parseDownloadedArtifacts(json)
                    .distinctBy { it.filePath }
                    .filter { File(it.filePath).exists() }
                _uiState.update { it.copy(downloadedArtifacts = restored) }
            }
        }
        viewModelScope.launch {
            combine(
                prefs.ghostFailedRunsJson,
                prefs.dismissedGhostRunIdsJson,
            ) { ghostsJson, dismissedJson ->
                parseGhostFailedRuns(ghostsJson) to parseDismissedGhostRunIds(dismissedJson)
            }.collect { (restoredGhosts, restoredDismissed) ->
                _uiState.update { state ->
                    val allDismissed = restoredDismissed + state.dismissedFailedRunIds
                    val merged = restoredGhosts + state.sessionGhostFailedRuns
                    state.copy(
                        dismissedFailedRunIds = allDismissed,
                        sessionGhostFailedRuns = merged.filterKeys { it !in allDismissed },
                    )
                }
            }
        }
        viewModelScope.launch {
            prefs.remoteArtifactsJson.collect { json ->
                if (json.isNullOrBlank()) {
                    _uiState.update { it.copy(artifacts = emptyList()) }
                } else {
                    val restored = parseBuildArtifacts(json)
                        .distinctBy { it.id }
                        .sortedForDisplay()
                    _uiState.update { it.copy(artifacts = mergeRemoteArtifacts(it.artifacts, restored)) }
                }
            }
        }
        viewModelScope.launch {
            prefs.buildParameterSummariesJson.collect { json ->
                val restored = parseBuildParameterSummaries(json).associateBy { it.runId }
                _uiState.update { it.copy(buildParameterSummaries = restored) }
            }
        }
        viewModelScope.launch {
            prefs.pendingAutoDownloadRunId.collect { runId ->
                _uiState.update { it.copy(pendingAutoDownloadRunId = runId) }
            }
        }
        viewModelScope.launch {
            prefs.runtimeNavigationEnabled.collect { enabled ->
                _uiState.update { it.copy(runtimeNavigationEnabled = enabled) }
            }
        }
        viewModelScope.launch {
            prefs.webViewDebugEnabled.collect { enabled ->
                _uiState.update { it.copy(webViewDebugEnabled = enabled) }
            }
        }
    }

    private fun registerStatusReceiver() {
        val filter = IntentFilter(BuildMonitorService.BROADCAST_STATUS)
        ContextCompat.registerReceiver(
            getApplication(),
            statusReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    // ── Root ──────────────────────────────────────────────────────────────

    fun checkRoot() {
        viewModelScope.launch {
            val granted = RootUtils.isRootAvailable()
            val recommended = detectRecommendedBuildConfig()
            val initialConfig = applyInitialBuildConfigIfNeeded(recommended)
            _uiState.update {
                it.copy(
                    rootGranted = granted,
                    recommendedBuildConfig = recommended,
                    buildConfig = initialConfig ?: it.buildConfig
                )
            }
            runtime.handlePendingRootGrantProfileRecovery()
        }
    }

    fun requestRoot() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val granted = RootUtils.requestRoot()
            val recommended = detectRecommendedBuildConfig()
            val initialConfig = applyInitialBuildConfigIfNeeded(recommended)
            _uiState.update {
                it.copy(
                    rootGranted = granted,
                    isLoading = false,
                    recommendedBuildConfig = recommended,
                    buildConfig = initialConfig ?: it.buildConfig
                )
            }
            runtime.handlePendingRootGrantProfileRecovery()
        }
    }

    fun setRuntimeNavigationEnabled(enabled: Boolean) = runtime.setRuntimeNavigationEnabled(enabled)

    fun setWebViewDebugEnabled(enabled: Boolean) {
        _uiState.update { it.copy(webViewDebugEnabled = enabled) }
        viewModelScope.launch { prefs.setWebViewDebugEnabled(enabled) }
    }

    fun refreshAbkRuntimeStatus() = runtime.refreshAbkRuntimeStatus()

    fun refreshRootGrantApps(force: Boolean = false) = runtime.refreshRootGrantApps(force)

    fun setRootGrantAllowed(packageName: String, allowed: Boolean) =
        runtime.setRootGrantAllowed(packageName, allowed)

    fun openRootGrantProfile(packageName: String) = runtime.openRootGrantProfile(packageName)

    fun clearRootGrantDetail() = runtime.clearRootGrantDetail()

    fun saveRootGrantProfile(profile: RootGrantProfile) = runtime.saveRootGrantProfile(profile)

    fun dismissRootGrantRecoveryNotice() = runtime.dismissRootGrantRecoveryNotice()

    fun setAbkRuntimeModuleEnabled(moduleId: String, enabled: Boolean) =
        runtime.setAbkRuntimeModuleEnabled(moduleId, enabled)

    fun setAbkRuntimeModulePendingUninstall(moduleId: String, pending: Boolean) =
        runtime.setAbkRuntimeModulePendingUninstall(moduleId, pending)

    fun runRuntimeModuleAction(moduleId: String) = runtime.runRuntimeModuleAction(moduleId)

    fun dismissRuntimeModuleActionOutput() = runtime.dismissRuntimeModuleActionOutput()

    fun addRuntimeModuleRepository(url: String) = runtime.addRuntimeModuleRepository(url)

    fun deleteRuntimeModuleRepository(id: String) = runtime.deleteRuntimeModuleRepository(id)

    fun refreshRuntimeModuleRepository(id: String) = runtime.refreshRuntimeModuleRepository(id)

    fun refreshAllRuntimeModuleRepositories() = runtime.refreshAllRuntimeModuleRepositories()

    private suspend fun applyInitialBuildConfigIfNeeded(recommended: KernelBuildConfig?): KernelBuildConfig? {
        if (recommended == null || hasSavedBuildConfig) return null
        val savedJson = prefs.buildConfigJson.first()
        if (!savedJson.isNullOrBlank()) {
            hasSavedBuildConfig = true
            return null
        }
        val normalized = KernelSupport.normalize(recommended)
        hasSavedBuildConfig = true
        prefs.saveBuildConfigJson(gson.toJson(normalized))
        return normalized
    }

    fun maybeShowInitialOobe() = authOobe.maybeShowInitialOobe()

    fun openBuildOobe() = authOobe.openBuildOobe()

    fun openLoginOobe() = authOobe.openLoginOobe()

    fun continueOobeToLogin() = authOobe.continueOobeToLogin()

    fun skipOobe() = authOobe.skipOobe()

    // ── GitHub Auth (Device Flow) ─────────────────────────────────────────

    fun startDeviceFlow() = authOobe.startDeviceFlow()

    private suspend fun fetchAuthenticatedUserAndStore(reportError: Boolean = true): GitHubUser? {
        when (val r = github.getAuthenticatedUser()) {
            is Result.Success -> {
                val user = r.data
                prefs.saveUsername(user.login)
                prefs.saveAvatarUrl(user.avatarUrl)
                _uiState.update { it.copy(user = user, isLoggedIn = true) }
                return user
            }
            is Result.Error -> if (reportError) {
                _uiState.update { it.copy(error = r.message) }
            }
            Result.Loading -> {}
        }
        return null
    }

    private suspend fun refreshGitHubSessionOnLaunch(fetchUser: Boolean) {
        val user = if (fetchUser || _uiState.value.user == null) {
            fetchAuthenticatedUserAndStore(reportError = false)
        } else {
            _uiState.value.user
        } ?: return
        _uiState.update { it.copy(isLoggedIn = true, user = user) }
        checkFork(showSyncPrompt = true, closeOobeWhenReady = false)
    }

    fun logout() {
        kernelRunnerSettingsCoordinator.contextChanged(force = true)
        viewModelScope.launch {
            prefs.clearAuth()
            github.updateToken(null)
            hasCheckedWorkflowEnablementThisLaunch = false
            hasRefreshedGitHubSessionThisLaunch = false
            _uiState.update {
                MainUiState(
                    rootGranted = it.rootGranted,
                    authStep = AuthStep.INTRO,
                    termsLoaded = it.termsLoaded,
                    termsAccepted = it.termsAccepted,
                    oobeCompleted = it.oobeCompleted,
                    autoDownload = it.autoDownload,
                    notifyBuild = it.notifyBuild,
                    themeMode = it.themeMode,
                    dynamicColorEnabled = it.dynamicColorEnabled,
                    customThemeColorArgb = it.customThemeColorArgb,
                    customAccentColorArgb = it.customAccentColorArgb,
                    customBackgroundUri = it.customBackgroundUri,
                    backgroundImageEnabled = it.backgroundImageEnabled,
                    uiSurfaceAlpha = it.uiSurfaceAlpha,
                    uiFontMode = it.uiFontMode,
                    uiCustomFontName = it.uiCustomFontName,
                    uiCustomFontMissing = it.uiCustomFontMissing,
                    blurEnabled = it.blurEnabled,
                    blurBackgroundExpEnabled = it.blurBackgroundExpEnabled,
                    downloadDirectory = it.downloadDirectory,
                    downloadMirrorBaseUrl = it.downloadMirrorBaseUrl,
                    prebuiltGkiEnabled = it.prebuiltGkiEnabled,
                    artifactSigningVerificationEnabled = it.artifactSigningVerificationEnabled,
                    artifactSigningConfigured = it.artifactSigningConfigured,
                    artifactSigningOperationInFlight = it.artifactSigningOperationInFlight,
                    predictiveBackEnabled = it.predictiveBackEnabled,
                    runtimeNavigationEnabled = it.runtimeNavigationEnabled,
                    webViewDebugEnabled = it.webViewDebugEnabled,
                    runtimeModuleRepositories = it.runtimeModuleRepositories,
                    buildModuleRepositories = it.buildModuleRepositories,
                    // The picked repository/branch is per-account; the pref is cleared too.
                    buildRepo = null,
                    buildBranch = ""
                )
            }
        }
    }

    // ── Build Repository & Branch ─────────────────────────────────────────

    /**
     * Where builds are dispatched. The fork stays the default; a repository and branch the
     * user picked explicitly win. Reading this at every call site keeps a launch or a
     * setting change from leaving the rest of the app on the fork.
     */
    internal fun buildRepoTarget(state: MainUiState = _uiState.value): Pair<String, String>? {
        val repo = state.buildRepo ?: state.forkRepo ?: return null
        val name = repo.name.takeIf { it.isNotBlank() } ?: return null
        // An organisation's repository belongs to that organisation, not to the account.
        val owner = repo.fullName.substringBefore('/', "").takeIf { it.isNotBlank() }
            ?: repo.owner?.login?.takeIf { it.isNotBlank() }
            ?: state.user?.login
            ?: return null
        val branch = state.buildBranch.takeIf { it.isNotBlank() } ?: repo.defaultBranch.ifBlank { "main" }
        return owner to name
    }

    private fun normalizeRepoFullName(raw: String, login: String?): String {
        // GitHub can export a repository under any host, so take the last two path segments of
        // whatever was pasted rather than matching one domain.
        val trimmed = raw.trim()
        val byHost = Regex("""^[a-zA-Z][a-zA-Z0-9+.-]*://(?:[^/\s]+)/(.+)$""")
            .matchEntire(trimmed)?.groupValues?.get(1) ?: trimmed
        val value = byHost.trim('/').removeSuffix(".git")
        val segments = value.split('/').filter { it.isNotBlank() }
        return when {
            segments.size >= 2 -> segments.take(2).joinToString("/")
            segments.size == 1 && !login.isNullOrBlank() -> "$login/${segments[0]}"
            else -> ""
        }
    }

    /** `owner/repo` a build goes to; the fork when no repository was picked. */
    internal fun buildRepoSlug(state: MainUiState = _uiState.value): String? =
        buildRepoTarget(state)?.let { (owner, name) -> owner + "/" + name }

    /** Branch a build goes to; the repository's default when none was picked. */
    internal fun buildBranchRef(state: MainUiState = _uiState.value): String? {
        val repo = state.buildRepo ?: state.forkRepo ?: return null
        return state.buildBranch.takeIf { it.isNotBlank() } ?: repo.defaultBranch.ifBlank { "main" }
    }

    /** Re-reads the saved preference against the session. Runs on launch, login and each change. */
    private fun applyBuildRepoTarget(fullName: String, branch: String) {
        viewModelScope.launch {
            val owner = _uiState.value.user?.login
            if (owner.isNullOrBlank() || fullName.isBlank()) {
                // No repository picked: the fork itself, possibly on a chosen branch.
                _uiState.update { it.copy(buildRepo = null, buildBranch = branch) }
                if (branch.isNotBlank()) refreshBuildBranchOptions()
                if (_uiState.value.isLoggedIn) loadRecentRuns()
                refreshBuildSpec()
                return@launch
            }
            // Metadata first: a stored preference holds `owner/repo`, and the account may
            // not be the owner (a collaborator's fork, an organisation's mirror).
            val resp = withContext(Dispatchers.IO) {
                github.getRepo(fullName.substringBefore('/'), fullName.substringAfter('/'))
            }
            when (resp) {
                is Result.Success -> {
                    _uiState.update {
                        it.copy(
                            buildRepo = resp.data,
                            buildBranch = branch,
                            buildTargetError = null
                        )
                    }
                    refreshBuildBranchOptions()
                    // Runs and artifacts belong to the picked repository now.
                    if (_uiState.value.isLoggedIn) loadRecentRuns()
                    refreshBuildSpec()
                }
                is Result.Error -> {
                    val repoName = fullName.substringAfter('/', fullName)
                    val message = text(R.string.settings_build_repo_unreachable, fullName, resp.message)
                    // Keep the raw target so the settings page can still show what was picked
                    // and offer a way back to the fork; builds refuse to dispatch meanwhile.
                    _uiState.update {
                        it.copy(
                            buildRepo = GitHubRepo(
                                id = 0L,
                                name = repoName,
                                fullName = fullName,
                                fork = false,
                                private = false,
                                htmlUrl = "https://github.com/$fullName",
                                defaultBranch = it.forkRepo?.defaultBranch ?: "main"
                            ),
                            buildBranch = branch,
                            buildTargetError = message,
                            // A repository that cannot be read certainly has no form to read.
                            buildSpec = null,
                            buildSpecSource = null,
                            buildSpecError = message
                        )
                    }
                    applyBuildSpecToConfig(null)
                }
                Result.Loading -> Unit
            }
        }
    }

    // ── Repository-provided build form (abk/buildui.yml) ──────────────────

    /** Path of the file a repository publishes to draw the build form. */
    internal companion object {
        const val BUILD_UI_SPEC_PATH = "abk/buildui.yml"
    }

    /**
     * Reads the target repository's `abk/buildui.yml` and turns it into [MainUiState.buildSpec].
     *
     * The read is per repository and branch; the same pair is not fetched twice unless [force]
     * asks. There is no built-in fallback: a repository without the file, or with one that does
     * not parse, gets no form and the page says so, so the repository's author sees the problem
     * where the form would have been. The shipped repository carries its own copy, so a fork
     * that has not changed the file gets the official form.
     */
    fun refreshBuildSpec(force: Boolean = false) {
        val state = _uiState.value
        val (owner, repo) = buildRepoTarget(state) ?: run {
            // Logged out, or no fork yet: no repository means no form, which the page says.
            _uiState.update { it.copy(buildSpec = null, buildSpecError = null, buildSpecSource = null) }
            applyBuildSpecToConfig(null)
            return
        }
        val ref = buildBranchRef(state) ?: "main"
        // The same repository and branch already answered for; nothing changed since.
        if (!force && !state.buildSpecLoading && state.buildSpecSource == (owner to ref)) return
        _uiState.update { it.copy(buildSpecLoading = true, buildSpecSource = owner to ref) }
        viewModelScope.launch {
            try {
                when (val result = withContext(Dispatchers.IO) {
                    github.getFileText(owner, repo, BUILD_UI_SPEC_PATH, ref)
                }) {
                    is Result.Success -> when (val parsed = BuildUiSpecParser.parse(result.data)) {
                        is BuildUiParseResult.Ok -> _uiState.update {
                            it.copy(buildSpec = parsed.spec, buildSpecError = null, buildSpecLoading = false)
                        }
                        is BuildUiParseResult.Error -> _uiState.update {
                            it.copy(buildSpec = null, buildSpecError = parsed.message, buildSpecLoading = false)
                        }
                    }
                    is Result.Error -> _uiState.update {
                        it.copy(
                            buildSpec = null,
                            buildSpecError = if (result.code == 404) {
                                text(R.string.build_spec_missing_error, "$owner/$repo", BUILD_UI_SPEC_PATH)
                            } else {
                                text(R.string.build_spec_load_failed, result.message)
                            },
                            buildSpecLoading = false
                        )
                    }
                    Result.Loading -> _uiState.update { it.copy(buildSpecLoading = false) }
                }
            } finally {
                _uiState.update { it.copy(buildSpecLoading = false) }
            }
            applyBuildSpecToConfig(_uiState.value.buildSpec)
        }
    }

    /**
     * Brings the current config in line with the spec: a repository with a form starts from
     * it, and ids both sides know (a plan, a queue item built before this repository was
     * picked) are carried over.
     */
    private fun applyBuildSpecToConfig(spec: BuildUiSpec?) {
        val state = _uiState.value
        val current = state.buildConfig
        val next = if (spec == null) {
            current.copy(dynamicForm = false, dynamicWorkflow = "", customInputs = emptyMap())
        } else if (current.dynamicForm && current.dynamicWorkflow == spec.workflow) {
            current
        } else {
            current.copy(
                dynamicForm = true,
                dynamicWorkflow = spec.workflow,
                customInputs = BuildUiAnswers().reusing(spec, current.customInputs).inputsOf(spec),
            )
        }
        if (next != current) updateBuildConfig(next)
    }

    /** One form answer; typing is cheap, so it only touches the config and the saved copy. */
    fun setBuildSpecInput(fieldId: String, value: String) {
        val config = _uiState.value.buildConfig
        if (!config.dynamicForm) return
        updateBuildConfig(config.copy(customInputs = config.customInputs + (fieldId to value)))
    }

    /**
     * Every repository the account can reach, so the settings page can offer a repository
     * picker. Whether a repository carries an ABK workflow is checked when it is chosen:
     * probing every repo's Actions up front would spend the whole rate limit per refresh.
     */
    fun refreshBuildTargetOptions() {
        if (_uiState.value.buildTargetLoading) return
        viewModelScope.launch {
            _uiState.update { it.copy(buildTargetLoading = true, buildTargetError = null) }
            try {
                val repos = when (val result = github.listUserRepos()) {
                    is Result.Success -> result.data
                    is Result.Error -> {
                        _uiState.update { it.copy(buildTargetError = result.message) }
                        return@launch
                    }
                    Result.Loading -> return@launch
                }
                _uiState.update { it.copy(buildRepoOptions = repos) }
            } finally {
                _uiState.update { it.copy(buildTargetLoading = false) }
            }
        }
    }

    fun refreshBuildBranchOptions() {
        val (owner, name) = buildRepoTarget() ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(buildBranchLoading = true, buildBranchError = null) }
            try {
                when (val result = github.listBranches(owner, name)) {
                    is Result.Success -> {
                        val names = result.data.map { it.name }.distinct().sorted()
                        _uiState.update {
                            // A saved branch that no longer exists falls back to the default.
                            it.copy(
                                buildBranchOptions = names,
                                buildBranch = names.firstOrNull { b -> b == it.buildBranch }
                                    ?: _uiState.value.buildRepo?.defaultBranch?.takeIf { d -> d in names }
                                    ?: names.firstOrNull().orEmpty()
                            )
                        }
                    }
                    is Result.Error -> _uiState.update { it.copy(buildBranchError = result.message) }
                    Result.Loading -> Unit
                }
            } finally {
                _uiState.update { it.copy(buildBranchLoading = false) }
            }
        }
    }

    /**
     * Persists the repository/branch pair; the preference collector applies it.
     *
     * Accepts what a person typed: `owner/repo`, a bare `repo` under the signed-in account,
     * or a pasted `https://github.com/owner/repo(.git)`. Anything that does not look like a
     * repository is saved as-is so the next load can report it, rather than silently
     * falling back to the fork.
     */
    fun setBuildTarget(repo: GitHubRepo?, branch: String?) {
        val fullName = normalizeRepoFullName(repo?.fullName.orEmpty(), _uiState.value.user?.login)
        val branchName = branch?.trim().orEmpty()
        viewModelScope.launch {
            _uiState.update { it.copy(buildTargetError = null) }
            prefs.saveBuildRepoTarget(fullName, branchName)
        }
    }

    /** Back to dispatching into the ABK fork's default branch. */
    fun resetBuildTarget() = setBuildTarget(null, null)

    // ── Fork Management ───────────────────────────────────────────────────

    private fun kernelRunnerContext(state: MainUiState = _uiState.value): KernelRunnerSettingsContext? {
        if (!state.isLoggedIn) return null
        val owner = state.user?.login ?: return null
        val fork = state.forkRepo ?: return null
        // Never write repository variables to upstream or a previous account's fork.
        if (!fork.fork || !fork.fullName.equals("$owner/${fork.name}", ignoreCase = true) ||
            fork.fullName.equals("${BuildConfig.SOURCE_REPO_OWNER}/${BuildConfig.SOURCE_REPO_NAME}", ignoreCase = true)
        ) return null
        return KernelRunnerSettingsContext(owner, fork.name, fork.defaultBranch, fork.id)
    }

    fun refreshKernelRunnerSettings() = kernelRunnerSettingsCoordinator.refresh()

    fun saveKernelRunnerSettings(target: KernelRunnerTarget, labels: String, enabled: Boolean) =
        kernelRunnerSettingsCoordinator.save(target, labels, enabled)

    @VisibleForTesting
    internal fun setTestUser(user: GitHubUser) {
        _uiState.update { it.copy(user = user, isLoggedIn = true) }
    }

    fun markMainUiEntered() {
        if (appMainUiEnteredAtMs == 0L) {
            appMainUiEnteredAtMs = SystemClock.elapsedRealtime()
        }
    }

    fun onUiLanguageChanged() {
        scheduleWorkflowStepI18nRefresh(WorkflowStepI18nRefreshReason.LANGUAGE)
    }

    private fun isForkI18nGateOpen(): Boolean {
        val state = _uiState.value
        return state.termsAccepted &&
            !state.showOobe &&
            !state.showSyncPrompt &&
            state.behindBy <= 0 &&
            (!state.isLoggedIn || state.forkRepo != null)
    }

    private fun maybeOpenForkI18nGate() {
        if (!isForkI18nGateOpen()) return
        if (forkI18nGateOpenedAtMs == 0L) {
            forkI18nGateOpenedAtMs = SystemClock.elapsedRealtime()
        }
        scheduleWorkflowStepI18nRefresh(WorkflowStepI18nRefreshReason.SYNC_GATE)
    }

    private fun buildWorkflowStepI18nFetchContext(): WorkflowStepI18n.FetchContext {
        val state = _uiState.value
        val fork = state.forkRepo
        return WorkflowStepI18n.FetchContext(
            forkOwner = state.user?.login,
            forkName = fork?.name,
            forkDefaultBranch = fork?.defaultBranch,
            upstreamDefaultBranch = fork?.parent?.defaultBranch ?: BuildConfig.SOURCE_REPO_DEFAULT_BRANCH,
        )
    }

    private fun scheduleWorkflowStepI18nRefresh(reason: WorkflowStepI18nRefreshReason) {
        val lang = LocaleHelper.currentUiLanguage()
        if (lang == LocaleHelper.LANG_ZH || !isForkI18nGateOpen()) return

        workflowStepI18nJob?.cancel()
        workflowStepI18nLanguageJob?.cancel()

        when (reason) {
            WorkflowStepI18nRefreshReason.LANGUAGE -> {
                workflowStepI18nLanguageJob = viewModelScope.launch {
                    delay(500)
                    runWorkflowStepI18nRefreshIfNeeded(lang)
                }
            }
            WorkflowStepI18nRefreshReason.SYNC_GATE -> {
                workflowStepI18nJob = viewModelScope.launch {
                    val fetchAt = maxOf(appMainUiEnteredAtMs, forkI18nGateOpenedAtMs) + 10_000L
                    val waitMs = fetchAt - SystemClock.elapsedRealtime()
                    if (waitMs > 0) delay(waitMs)
                    runWorkflowStepI18nRefreshIfNeeded(lang)
                }
            }
        }
    }

    private suspend fun runWorkflowStepI18nRefreshIfNeeded(lang: String) {
        if (!isForkI18nGateOpen()) return
        val generation = forkSyncGeneration
        if (lang == lastScheduledWorkflowStepLang &&
            generation == lastScheduledWorkflowStepSyncGeneration
        ) {
            return
        }
        lastScheduledWorkflowStepLang = lang
        lastScheduledWorkflowStepSyncGeneration = generation
        runWorkflowStepI18nRefresh(lang)
    }

    private suspend fun runWorkflowStepI18nRefresh(lang: String) {
        when (val result = WorkflowStepI18n.refresh(buildWorkflowStepI18nFetchContext(), lang)) {
            WorkflowStepI18n.RefreshResult.Updated ->
                workflowStepI18nSnackbarShown.remove(lang)
            else -> if (result.notifyStaleSnackbar()) {
                showWorkflowStepLabelsSnackbarOnce(lang)
            }
        }
    }

    private fun showWorkflowStepLabelsSnackbarOnce(lang: String) {
        if (!workflowStepI18nSnackbarShown.add(lang)) return
        showSnackbar(text(R.string.workflow_step_i18n_stale), longDuration = false)
    }

    fun checkFork(showSyncPrompt: Boolean = true, closeOobeWhenReady: Boolean = false) {
        val username = _uiState.value.user?.login ?: return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    error = null,
                    authStep = if (it.showOobe) AuthStep.FORK_CHECK else it.authStep
                )
            }
            val forkResult = github.getUserFork(
                BuildConfig.SOURCE_REPO_OWNER, BuildConfig.SOURCE_REPO_NAME, username
            )
            when (forkResult) {
                is Result.Success -> {
                    if (forkResult.data == null) {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                forkRepo = null,
                                behindBy = 0,
                                forkUpdate = null,
                                showSyncPrompt = false
                            )
                        }
                    } else {
                        val fork = forkResult.data
                        val upstreamBranch = fork.parent?.defaultBranch ?: fork.defaultBranch
                        prefs.saveForkRepoName(fork.name)
                        val compareResult = github.compareUpstream(
                            BuildConfig.SOURCE_REPO_OWNER,
                            BuildConfig.SOURCE_REPO_NAME,
                            upstreamBranch,
                            username,
                            fork.defaultBranch
                        )
                        // A compare that failed keeps the previous verdict instead of claiming current.
                        val update = when (compareResult) {
                            is Result.Success -> evaluateForkUpdate(compareResult.data)
                            else -> _uiState.value.forkUpdate
                        }
                        val behind = update?.commitsToSync ?: 0
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                forkRepo = fork,
                                forkUpdate = update,
                                behindBy = behind,
                                showSyncPrompt = showSyncPrompt && needsForkUpdate(update)
                            )
                        }
                        ensureForkArtifactSigningReady(username, fork)
                        onForkContextReady()
                        authOobe.completeIfRequested(closeOobeWhenReady)
                        // The form comes from the fork, so a new fork is where it is first read.
                        refreshBuildSpec()
                        if (behind <= 0) {
                            maybeOpenForkI18nGate()
                        }
                    }
                }
                is Result.Error -> _uiState.update { it.copy(isLoading = false, error = forkResult.message) }
                else -> {}
            }
        }
    }

    fun forkRepo() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            when (val r = github.forkRepo(BuildConfig.SOURCE_REPO_OWNER, BuildConfig.SOURCE_REPO_NAME)) {
                is Result.Success -> {
                    prefs.saveForkRepoName(r.data.name)
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            forkRepo = r.data,
                            behindBy = 0,
                            forkUpdate = null,
                            showSyncPrompt = false
                        )
                    }
                    ensureForkArtifactSigningReady(readStateUserLogin() ?: return@launch, r.data)
                    onForkContextReady()
                    authOobe.completeIfRequested(closeOobeWhenReady = true)
                    maybeOpenForkI18nGate()
                }
                is Result.Error -> _uiState.update { it.copy(isLoading = false, error = r.message) }
                else -> {}
            }
        }
    }

    fun syncFork() {
        val state = _uiState.value
        val username = state.user?.login ?: return
        val fork = state.forkRepo ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, showSyncPrompt = false) }
            when (val r = github.syncFork(username, fork.name, fork.defaultBranch)) {
                is Result.Success -> {
                    _uiState.update { it.copy(isLoading = false, behindBy = 0, forkUpdate = ForkUpdate()) }
                    forkSyncGeneration++
                    forkI18nGateOpenedAtMs = SystemClock.elapsedRealtime()
                    onForkContextReady()
                    scheduleWorkflowStepI18nRefresh(WorkflowStepI18nRefreshReason.SYNC_GATE)
                }
                is Result.Error -> _uiState.update { it.copy(isLoading = false, error = r.message) }
                else -> {}
            }
        }
    }

    fun dismissSyncPrompt() {
        _uiState.update { it.copy(showSyncPrompt = false) }
    }

    private fun onForkContextReady() {
        // The saved target may have been written before this account's session existed.
        viewModelScope.launch {
            val fullName = prefs.buildRepoFullName.first().orEmpty()
            val branch = prefs.buildRepoBranch.first().orEmpty()
            if (fullName.isNotBlank()) applyBuildRepoTarget(fullName, branch) else loadRecentRuns()
        }
        ensureBuildWorkflowEnabled()
        processBuildQueue()
    }

    private fun readStateUserLogin(): String? = _uiState.value.user?.login

    private fun setArtifactSigningOperationInFlight(inFlight: Boolean) {
        _uiState.update { it.copy(artifactSigningOperationInFlight = inFlight) }
    }

    private fun requireForkSigningContext(): Pair<String, GitHubRepo>? {
        val state = _uiState.value
        val owner = state.user?.login
        val fork = state.forkRepo
        return if (owner != null && fork != null) {
            owner to fork
        } else {
            null
        }
    }

    private suspend fun getOrCreateForkArtifactSigningRelease(
        owner: String,
        fork: GitHubRepo,
        releaseTag: String,
    ): Result<GitHubRelease> {
        val remoteRelease = when (val release = github.getReleaseByTag(owner, fork.name, releaseTag)) {
            is Result.Success -> release.data
            is Result.Error -> return Result.Error("Fork signing init failed: ${release.message}")
            Result.Loading -> return Result.Loading
        }
        return when {
            remoteRelease != null -> Result.Success(remoteRelease)
            else -> when (val created = github.createRelease(
                owner,
                fork.name,
                CreateReleaseRequest(
                    tagName = releaseTag,
                    targetCommitish = fork.defaultBranch,
                    name = "ABK Artifact Signing Key",
                    body = "ABK fork-scoped artifact signing public key.",
                    prerelease = true
                )
            )) {
                is Result.Success -> Result.Success(created.data)
                is Result.Error -> Result.Error("Fork signing release init failed: ${created.message}")
                Result.Loading -> Result.Loading
            }
        }
    }

    private data class ForkArtifactSigningStateSnapshot(
        val publicKeyBase64: String?,
        val secretName: String?,
        val releaseTag: String?,
    )

    private suspend fun readForkArtifactSigningStateSnapshot(): ForkArtifactSigningStateSnapshot =
        ForkArtifactSigningStateSnapshot(
            publicKeyBase64 = prefs.forkArtifactSigningPublicKey.first(),
            secretName = prefs.forkArtifactSigningSecretName.first(),
            releaseTag = prefs.forkArtifactSigningReleaseTag.first()
        )

    private suspend fun restoreForkArtifactSigningState(snapshot: ForkArtifactSigningStateSnapshot) {
        if (
            snapshot.publicKeyBase64 != null &&
            snapshot.secretName != null &&
            snapshot.releaseTag != null
        ) {
            prefs.saveForkArtifactSigningState(
                snapshot.publicKeyBase64,
                snapshot.secretName,
                snapshot.releaseTag
            )
            return
        }
        prefs.clearForkArtifactSigningState()
        snapshot.publicKeyBase64?.let { prefs.saveForkArtifactSigningPublicKey(it) }
        snapshot.secretName?.let { prefs.saveForkArtifactSigningSecretName(it) }
        snapshot.releaseTag?.let { prefs.saveForkArtifactSigningReleaseTag(it) }
    }

    private suspend fun resolveForkArtifactSigningPublicKeyPem(
        owner: String,
        fork: GitHubRepo,
        release: GitHubRelease,
    ): String? {
        forkSigningPublicKeyResolver.parse(prefs.forkArtifactSigningPublicKey.first())
            ?.let { return it.pem }
        return when (val resolved = forkSigningPublicKeyResolver.download(owner, fork.name, release.id)) {
            is Result.Success -> resolved.data.pem
            else -> null
        }
    }

    private suspend fun replaceForkArtifactSigningPublicKeyAsset(
        owner: String,
        fork: GitHubRepo,
        release: GitHubRelease,
        publicKeyPem: String?,
    ): Result<Unit> {
        val releaseAssets = when (val assets = github.listReleaseAssets(owner, fork.name, release.id)) {
            is Result.Success -> assets.data
            is Result.Error -> return Result.Error("Fork signing asset query failed: ${assets.message}")
            Result.Loading -> return Result.Loading
        }
        releaseAssets.filter { it.name == FORK_ARTIFACT_SIGNING_PUBLIC_KEY_ASSET_NAME }.forEach { asset ->
            when (val deleted = github.deleteReleaseAsset(owner, fork.name, asset.id)) {
                is Result.Success -> Unit
                is Result.Error -> return Result.Error("Fork signing public key delete failed: ${deleted.message}")
                Result.Loading -> return Result.Loading
            }
        }
        val normalizedPem = publicKeyPem?.trim().orEmpty()
        if (normalizedPem.isBlank()) {
            return Result.Success(Unit)
        }
        return when (val uploaded = github.uploadReleaseAsset(
            uploadUrlTemplate = release.uploadUrl ?: "",
            fileName = FORK_ARTIFACT_SIGNING_PUBLIC_KEY_ASSET_NAME,
            contentType = "application/x-pem-file",
            content = normalizedPem.toByteArray(StandardCharsets.UTF_8)
        )) {
            is Result.Success -> Result.Success(Unit)
            is Result.Error -> Result.Error("Fork signing public key publish failed: ${uploaded.message}")
            Result.Loading -> Result.Loading
        }
    }

    private suspend fun publishForkArtifactSigningMaterial(
        owner: String,
        fork: GitHubRepo,
        material: ForkSigningMaterial,
        secretName: String = FORK_ARTIFACT_SIGNING_SECRET_NAME,
        releaseTag: String = FORK_ARTIFACT_SIGNING_RELEASE_TAG,
    ): Result<Unit> {
        val release = when (val result = getOrCreateForkArtifactSigningRelease(owner, fork, releaseTag)) {
            is Result.Success -> result.data
            is Result.Error -> return result
            Result.Loading -> return Result.Loading
        }
        val previousState = readForkArtifactSigningStateSnapshot()
        val previousPublicKeyPem = resolveForkArtifactSigningPublicKeyPem(owner, fork, release)

        when (val replaced = replaceForkArtifactSigningPublicKeyAsset(owner, fork, release, material.publicKeyPem)) {
            is Result.Success -> Unit
            is Result.Error -> {
                val rollbackErrors = mutableListOf<String>()
                when (val rollbackAsset = replaceForkArtifactSigningPublicKeyAsset(owner, fork, release, previousPublicKeyPem)) {
                    is Result.Success -> Unit
                    is Result.Error -> rollbackErrors += rollbackAsset.message
                    Result.Loading -> rollbackErrors += "Rollback asset restore is still loading"
                }
                val suffix = rollbackErrors.takeIf { it.isNotEmpty() }?.joinToString("; ", prefix = " Rollback: ") ?: ""
                return Result.Error("${replaced.message}$suffix")
            }
            Result.Loading -> return Result.Loading
        }

        val saveError = try {
            prefs.saveForkArtifactSigningState(material.publicKeyBase64, secretName, releaseTag)
            null
        } catch (error: Throwable) {
            error
        }
        if (saveError != null) {
            val rollbackErrors = mutableListOf<String>()
            when (val rollbackAsset = replaceForkArtifactSigningPublicKeyAsset(owner, fork, release, previousPublicKeyPem)) {
                is Result.Success -> Unit
                is Result.Error -> rollbackErrors += rollbackAsset.message
                Result.Loading -> rollbackErrors += "Rollback asset restore is still loading"
            }
            try {
                restoreForkArtifactSigningState(previousState)
            } catch (error: Throwable) {
                rollbackErrors += "Fork signing local state restore failed: ${error.message ?: "Unknown error"}"
            }
            val suffix = rollbackErrors.takeIf { it.isNotEmpty() }?.joinToString("; ", prefix = " Rollback: ") ?: ""
            return Result.Error("Fork signing local state save failed: ${saveError.message ?: "Unknown error"}$suffix")
        }

        return when (val secret = github.createOrUpdateRepositorySecret(owner, fork.name, secretName, material.privateKeyBase64)) {
            is Result.Success -> Result.Success(Unit)
            is Result.Error -> {
                val rollbackErrors = mutableListOf<String>()
                when (val rollbackAsset = replaceForkArtifactSigningPublicKeyAsset(owner, fork, release, previousPublicKeyPem)) {
                    is Result.Success -> Unit
                    is Result.Error -> rollbackErrors += rollbackAsset.message
                    Result.Loading -> rollbackErrors += "Rollback asset restore is still loading"
                }
                try {
                    restoreForkArtifactSigningState(previousState)
                } catch (error: Throwable) {
                    rollbackErrors += "Fork signing local state restore failed: ${error.message ?: "Unknown error"}"
                }
                val suffix = rollbackErrors.takeIf { it.isNotEmpty() }?.joinToString("; ", prefix = " Rollback: ") ?: ""
                Result.Error("Fork signing secret init failed: ${secret.message}$suffix")
            }
            Result.Loading -> Result.Loading
        }
    }

    private suspend fun regenerateForkArtifactSigningMaterial(
        owner: String,
        fork: GitHubRepo,
        secretName: String = FORK_ARTIFACT_SIGNING_SECRET_NAME,
        releaseTag: String = FORK_ARTIFACT_SIGNING_RELEASE_TAG,
    ): Result<Unit> {
        val material = ForkSigningManager.generateSigningMaterial()
        return publishForkArtifactSigningMaterial(owner, fork, material, secretName, releaseTag)
    }

    private suspend fun deleteForkArtifactSigningMaterial(
        owner: String,
        fork: GitHubRepo,
        secretName: String,
        releaseTag: String,
    ): Result<Unit> {
        when (val release = github.getReleaseByTag(owner, fork.name, releaseTag)) {
            is Result.Success -> {
                release.data?.let { foundRelease ->
                    when (val assets = github.listReleaseAssets(owner, fork.name, foundRelease.id)) {
                        is Result.Success -> {
                            assets.data.filter { it.name == FORK_ARTIFACT_SIGNING_PUBLIC_KEY_ASSET_NAME }.forEach { asset ->
                                when (val deleted = github.deleteReleaseAsset(owner, fork.name, asset.id)) {
                                    is Result.Success -> Unit
                                    is Result.Error -> return Result.Error("Fork signing public key delete failed: ${deleted.message}")
                                    Result.Loading -> return Result.Loading
                                }
                            }
                        }
                        is Result.Error -> return Result.Error("Fork signing asset query failed: ${assets.message}")
                        Result.Loading -> return Result.Loading
                    }
                }
            }
            is Result.Error -> return Result.Error("Fork signing release query failed: ${release.message}")
            Result.Loading -> return Result.Loading
        }
        return when (val deleted = github.deleteRepositorySecret(owner, fork.name, secretName)) {
            is Result.Success -> Result.Success(Unit)
            is Result.Error -> Result.Error("Fork signing secret delete failed: ${deleted.message}")
            Result.Loading -> Result.Loading
        }
    }

    private suspend fun refreshForkArtifactSigningPublicKeyForDownload(
        owner: String,
        fork: GitHubRepo,
    ): Result<String> = forkSigningInitMutex.withLock {
        val secretName = FORK_ARTIFACT_SIGNING_SECRET_NAME
        val releaseTag = FORK_ARTIFACT_SIGNING_RELEASE_TAG
        val release = when (val result = github.getReleaseByTag(owner, fork.name, releaseTag)) {
            is Result.Success -> result.data
                ?: return@withLock Result.Error("Fork signing release is missing")
            is Result.Error -> return@withLock Result.Error(
                "Fork signing release query failed: ${result.message}"
            )
            Result.Loading -> return@withLock Result.Loading
        }
        suspend fun readRemotePublicKey(): Result<ForkSigningPublicKeyValue> =
            forkSigningPublicKeyResolver.download(owner, fork.name, release.id)
        val firstPublicKey = when (val result = readRemotePublicKey()) {
            is Result.Success -> result.data
            is Result.Error -> return@withLock Result.Error(result.message, result.code)
            Result.Loading -> return@withLock Result.Loading
        }
        val secretExists = when (val result = github.listRepositorySecrets(owner, fork.name)) {
            is Result.Success -> result.data.any { it.name == secretName }
            is Result.Error -> return@withLock Result.Error(
                "Fork signing secret query failed: ${result.message}"
            )
            Result.Loading -> return@withLock Result.Loading
        }
        if (!secretExists) {
            return@withLock Result.Error("Fork signing Secret is missing")
        }
        val secondPublicKey = when (val result = readRemotePublicKey()) {
            is Result.Success -> result.data
            is Result.Error -> return@withLock Result.Error(result.message, result.code)
            Result.Loading -> return@withLock Result.Loading
        }
        if (firstPublicKey.base64 != secondPublicKey.base64) {
            return@withLock Result.Error(
                "Fork signing public key changed during refresh"
            )
        }
        prefs.saveForkArtifactSigningState(firstPublicKey.base64, secretName, releaseTag)
        Result.Success(firstPublicKey.pem)
    }

    private suspend fun ensureForkArtifactSigningReady(owner: String, fork: GitHubRepo) {
        forkSigningInitMutex.withLock {
            if (!prefs.artifactSigningVerificationEnabled.first()) return
            val secretName = FORK_ARTIFACT_SIGNING_SECRET_NAME
            val releaseTag = FORK_ARTIFACT_SIGNING_RELEASE_TAG

            val remoteRelease = when (val release = github.getReleaseByTag(owner, fork.name, releaseTag)) {
                is Result.Success -> release.data
                is Result.Error -> {
                    showSnackbar("Fork signing init failed: ${release.message}", longDuration = true)
                    return
                }
                Result.Loading -> return
            }

            val release = when {
                remoteRelease != null -> remoteRelease
                else -> when (val created = github.createRelease(
                    owner,
                    fork.name,
                    CreateReleaseRequest(
                        tagName = releaseTag,
                        targetCommitish = fork.defaultBranch,
                        name = "ABK Artifact Signing Key",
                        body = "ABK fork-scoped artifact signing public key.",
                        prerelease = true
                    )
                )) {
                    is Result.Success -> created.data
                    is Result.Error -> {
                        showSnackbar("Fork signing release init failed: ${created.message}", longDuration = true)
                        return
                    }
                    Result.Loading -> return
                }
            }

            val releaseAssets = when (val assets = github.listReleaseAssets(owner, fork.name, release.id)) {
                is Result.Success -> assets.data
                is Result.Error -> {
                    showSnackbar("Fork signing asset query failed: ${assets.message}", longDuration = true)
                    return
                }
                Result.Loading -> return
            }
            val secretExists = when (val secrets = github.listRepositorySecrets(owner, fork.name)) {
                is Result.Success -> secrets.data.any { it.name == secretName }
                is Result.Error -> {
                    showSnackbar("Fork signing secret query failed: ${secrets.message}", longDuration = true)
                    return
                }
                Result.Loading -> return
            }
            val existingPublicKeyAsset = releaseAssets.firstOrNull { it.name == FORK_ARTIFACT_SIGNING_PUBLIC_KEY_ASSET_NAME }
            if (secretExists && existingPublicKeyAsset != null) {
                when (val resolved = forkSigningPublicKeyResolver.download(owner, fork.name, release.id)) {
                    is Result.Success -> {
                        prefs.saveForkArtifactSigningState(
                            resolved.data.base64,
                            secretName,
                            releaseTag
                        )
                        return
                    }
                    is Result.Error -> {
                        val message = if (resolved.message == INVALID_FORK_SIGNING_PUBLIC_KEY_MESSAGE) {
                            "Fork signing public key is invalid"
                        } else {
                            "Fork signing public key refresh failed: ${resolved.message}"
                        }
                        showSnackbar(message, longDuration = true)
                        return
                    }
                    Result.Loading -> return
                }
            }
            if (secretExists || existingPublicKeyAsset != null) {
                showSnackbar(
                    "Fork signing material is incomplete; retry after key management finishes",
                    longDuration = true
                )
                return
            }

            when (val regenerated = regenerateForkArtifactSigningMaterial(owner, fork, secretName, releaseTag)) {
                is Result.Success -> Unit
                is Result.Error -> showSnackbar(regenerated.message, longDuration = true)
                Result.Loading -> {}
            }
        }
    }

    suspend fun importArtifactSigningKeys(
        publicKeyPem: String,
        privateKeyPem: String,
    ): Result<Unit> {
        val context = requireForkSigningContext()
        if (context == null) {
            return Result.Error(text(R.string.settings_security_requires_fork))
        }
        if (!prefs.artifactSigningVerificationEnabled.first()) {
            return Result.Error(text(R.string.settings_security_import_requires_enabled))
        }
        if (_uiState.value.artifactSigningOperationInFlight) {
            return Result.Error(text(R.string.settings_security_operation_running))
        }
        val (owner, fork) = context
        setArtifactSigningOperationInFlight(true)
        return try {
            forkSigningInitMutex.withLock {
                val material = try {
                    ForkSigningManager.importSigningMaterial(publicKeyPem, privateKeyPem)
                } catch (error: ForkSigningImportException) {
                    return@withLock Result.Error(text(importSigningErrorMessage(error.reason)))
                }
                when (val published = publishForkArtifactSigningMaterial(owner, fork, material)) {
                    is Result.Success -> {
                        showSnackbar(text(R.string.settings_security_import_done))
                        Result.Success(Unit)
                    }
                    is Result.Error -> Result.Error(published.message)
                    Result.Loading -> Result.Loading
                }
            }
        } finally {
            setArtifactSigningOperationInFlight(false)
        }
    }

    fun disableArtifactSigningVerification() {
        val context = requireForkSigningContext()
        if (context == null) {
            showSnackbar(text(R.string.settings_security_requires_fork), longDuration = true)
            return
        }
        if (_uiState.value.artifactSigningOperationInFlight) return
        val (owner, fork) = context
        viewModelScope.launch {
            setArtifactSigningOperationInFlight(true)
            try {
                forkSigningInitMutex.withLock {
                    val secretName = prefs.forkArtifactSigningSecretName.first() ?: FORK_ARTIFACT_SIGNING_SECRET_NAME
                    val releaseTag = prefs.forkArtifactSigningReleaseTag.first() ?: FORK_ARTIFACT_SIGNING_RELEASE_TAG
                    when (val result = deleteForkArtifactSigningMaterial(owner, fork, secretName, releaseTag)) {
                        is Result.Success -> {
                            prefs.clearForkArtifactSigningState()
                            prefs.setArtifactSigningVerificationEnabled(false)
                            showSnackbar(text(R.string.settings_security_signing_disabled))
                        }
                        is Result.Error -> showSnackbar(result.message, longDuration = true)
                        Result.Loading -> Unit
                    }
                }
            } finally {
                setArtifactSigningOperationInFlight(false)
            }
        }
    }

    fun enableArtifactSigningVerification() {
        val context = requireForkSigningContext()
        if (context == null) {
            showSnackbar(text(R.string.settings_security_requires_fork), longDuration = true)
            return
        }
        if (_uiState.value.artifactSigningOperationInFlight) return
        val (owner, fork) = context
        viewModelScope.launch {
            setArtifactSigningOperationInFlight(true)
            try {
                forkSigningInitMutex.withLock {
                    when (val result = regenerateForkArtifactSigningMaterial(owner, fork)) {
                        is Result.Success -> {
                            prefs.setArtifactSigningVerificationEnabled(true)
                            showSnackbar(text(R.string.settings_security_signing_enabled))
                        }
                        is Result.Error -> showSnackbar(result.message, longDuration = true)
                        Result.Loading -> Unit
                    }
                }
            } finally {
                setArtifactSigningOperationInFlight(false)
            }
        }
    }

    fun resetArtifactSigningKeys() {
        val context = requireForkSigningContext()
        if (context == null) {
            showSnackbar(text(R.string.settings_security_requires_fork), longDuration = true)
            return
        }
        if (_uiState.value.artifactSigningOperationInFlight) return
        val (owner, fork) = context
        viewModelScope.launch {
            setArtifactSigningOperationInFlight(true)
            try {
                forkSigningInitMutex.withLock {
                    when (val result = regenerateForkArtifactSigningMaterial(owner, fork)) {
                        is Result.Success -> showSnackbar(text(R.string.settings_security_keys_reset_done))
                        is Result.Error -> showSnackbar(result.message, longDuration = true)
                        Result.Loading -> Unit
                    }
                }
            } finally {
                setArtifactSigningOperationInFlight(false)
            }
        }
    }

    private fun ensureBuildWorkflowEnabled() {
        if (hasCheckedWorkflowEnablementThisLaunch) return
        val state = _uiState.value
        val owner = state.user?.login ?: return
        val repo = state.forkRepo ?: return
        hasCheckedWorkflowEnablementThisLaunch = true
        viewModelScope.launch {
            ensureBuildWorkflowEnabled(owner, repo.name, KERNEL_WORKFLOW_FILE, reportError = false)
        }
    }

    private suspend fun ensureBuildWorkflowEnabled(
        owner: String,
        repoName: String,
        workflowFile: String,
        reportError: Boolean,
        workflowId: Long? = null,
    ): Long? {
        val actionUrl = workflowActionsUrl(owner, repoName, workflowFile)
        // A workflow id is enough for dispatch, even when the account may not list workflows:
        // reading `abk/buildui.yml` is a contents permission, listing workflows is not.
        val known = workflowId?.takeIf { it > 0L }?.let { id -> Workflow(id = id, name = workflowFile, path = workflowFile, state = "active") }
        return when (val workflow = if (known != null) Result.Success(known) else github.getWorkflow(owner, repoName, workflowFile)) {
            is Result.Success -> {
                if (workflow.data.state != "active") {
                    when (val enabled = github.enableWorkflow(owner, repoName, workflow.data.id)) {
                        is Result.Success -> {
                            delay(1000)
                            when (val refreshed = github.getWorkflow(owner, repoName, workflowFile)) {
                                is Result.Success -> {
                                    if (refreshed.data.state == "active") {
                                        return refreshed.data.id
                                    }
                                    if (reportError) {
                                        showWorkflowEnablementPrompt(
                                            text(R.string.vm_workflow_still_disabled, refreshed.data.state),
                                            actionUrl
                                        )
                                    }
                                    return null
                                }
                                is Result.Error -> {
                                    if (reportError) {
                                        showWorkflowEnablementPrompt(refreshed.message, actionUrl)
                                    }
                                    return null
                                }
                                Result.Loading -> return null
                            }
                        }
                        is Result.Error -> {
                            if (reportError) {
                                showWorkflowEnablementPrompt(enabled.message, actionUrl)
                            }
                            return null
                        }
                        Result.Loading -> {}
                    }
                }
                workflow.data.id
            }
            is Result.Error -> {
                if (reportError) {
                    showWorkflowEnablementPrompt(workflow.message, actionUrl)
                }
                null
            }
            Result.Loading -> null
        }
    }

    private fun showWorkflowEnablementPrompt(reason: String, actionUrl: String) {
        _uiState.update {
            it.copy(
                isLoading = false,
                error = null,
                workflowEnablementPrompt = WorkflowEnablementPrompt(
                    message = reason,
                    actionUrl = actionUrl
                )
            )
        }
    }

    fun dismissWorkflowEnablementPrompt() {
        _uiState.update { it.copy(workflowEnablementPrompt = null) }
    }

    // ── Build ─────────────────────────────────────────────────────────────

    fun dispatchBuild(
        config: KernelBuildConfig,
        customSourcePat: String = "",
        useDeviceFlowToken: Boolean = false,
    ) {
        val state = _uiState.value
        if (!state.isLoggedIn || state.user == null || state.forkRepo == null) {
            _uiState.update { it.copy(error = text(R.string.vm_build_login_required)) }
            return
        }
        val normalized = KernelSupport.normalize(config)
        // Without the repository's form there is nothing to dispatch: no workflow, no answers.
        if (!normalized.dynamicForm || normalized.dynamicWorkflow.isBlank()) {
            _uiState.update { it.copy(error = text(R.string.build_spec_dispatch_required)) }
            return
        }
        KernelSupport.validateCustomSource(normalized)?.let { validationError ->
            _uiState.update { it.copy(error = validationError) }
            return
        }
        if (normalized.buildTarget != BUILD_TARGET_CUSTOM_SOURCE ||
            normalized.sourceAccessMode != SOURCE_ACCESS_GITHUB_PRIVATE
        ) {
            enqueueBuild(normalized)
            return
        }

        viewModelScope.launch {
            val owner = state.user.login
            val fork = state.forkRepo
            _uiState.update { it.copy(customSourceSecretOperationInFlight = true, error = null) }
            try {
                val supplied = when {
                    customSourcePat.isNotBlank() -> customSourcePat.trim()
                    useDeviceFlowToken -> prefs.accessToken.first().orEmpty()
                    else -> ""
                }
                if (supplied.isNotBlank()) {
                    when (val result = github.createOrUpdateRepositorySecret(
                        owner,
                        fork.name,
                        FORK_CUSTOM_SOURCE_SECRET_NAME,
                        supplied,
                    )) {
                        is Result.Success -> _uiState.update { it.copy(customSourceSecretConfigured = true) }
                        is Result.Error -> {
                            _uiState.update { it.copy(error = result.message) }
                            return@launch
                        }
                        Result.Loading -> return@launch
                    }
                } else if (!refreshCustomSourceSecretStatusInternal(owner, fork.name)) {
                    _uiState.update { it.copy(error = text(R.string.build_source_private_credential_required)) }
                    return@launch
                }
                enqueueBuild(normalized)
            } finally {
                _uiState.update { it.copy(customSourceSecretOperationInFlight = false) }
            }
        }
    }

    fun refreshCustomSourceSecretStatus() {
        val state = _uiState.value
        // The pair the build will dispatch with: a private source needs its token where it runs.
        val (owner, repo) = buildRepoTarget(state) ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(customSourceSecretOperationInFlight = true) }
            try {
                refreshCustomSourceSecretStatusInternal(owner, repo)
            } finally {
                _uiState.update { it.copy(customSourceSecretOperationInFlight = false) }
            }
        }
    }

    private suspend fun refreshCustomSourceSecretStatusInternal(owner: String, repo: String): Boolean {
        return when (val result = github.listRepositorySecrets(owner, repo)) {
            is Result.Success -> result.data.any { it.name == FORK_CUSTOM_SOURCE_SECRET_NAME }.also { configured ->
                _uiState.update { it.copy(customSourceSecretConfigured = configured) }
            }
            is Result.Error -> {
                _uiState.update { it.copy(error = result.message) }
                false
            }
            Result.Loading -> false
        }
    }

    fun deleteCustomSourceSecret() {
        val state = _uiState.value
        val (owner, repo) = buildRepoTarget(state) ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(customSourceSecretOperationInFlight = true, error = null) }
            try {
                when (val result = github.deleteRepositorySecret(owner, repo, FORK_CUSTOM_SOURCE_SECRET_NAME)) {
                    is Result.Success -> _uiState.update { it.copy(customSourceSecretConfigured = false) }
                    is Result.Error -> _uiState.update { it.copy(error = result.message) }
                    Result.Loading -> Unit
                }
            } finally {
                _uiState.update { it.copy(customSourceSecretOperationInFlight = false) }
            }
        }
    }

    fun updateCustomSourceSecret(secretValue: String = "", useDeviceFlowToken: Boolean = false) {
        val state = _uiState.value
        val (owner, repo) = buildRepoTarget(state) ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(customSourceSecretOperationInFlight = true, error = null) }
            try {
                val value = if (useDeviceFlowToken) prefs.accessToken.first().orEmpty() else secretValue.trim()
                if (value.isBlank()) {
                    _uiState.update { it.copy(error = text(R.string.build_source_private_credential_required)) }
                    return@launch
                }
                when (val result = github.createOrUpdateRepositorySecret(
                    owner,
                    repo,
                    FORK_CUSTOM_SOURCE_SECRET_NAME,
                    value,
                )) {
                    is Result.Success -> _uiState.update { it.copy(customSourceSecretConfigured = true) }
                    is Result.Error -> _uiState.update { it.copy(error = result.message) }
                    Result.Loading -> Unit
                }
            } finally {
                _uiState.update { it.copy(customSourceSecretOperationInFlight = false) }
            }
        }
    }

    /**
     * 从 LOS 源码仓库根 Makefile 推断内核版本，成功后预填内核版本 override 与安全补丁月份。
     * 失败不阻断（用户仍可手填），仅在 customSourceDetectError 记录原因。
     */
    fun detectCustomSourceVersion() {
        val config = _uiState.value.buildConfig
        if (config.buildTarget != BUILD_TARGET_CUSTOM_SOURCE) return
        if (config.sourceUrl.isBlank() || config.sourceRef.isBlank()) return
        if (_uiState.value.customSourceDetecting) return
        viewModelScope.launch {
            _uiState.update { it.copy(customSourceDetecting = true, customSourceDetectError = null) }
            try {
                when (val result = github.fetchSourceMakefileVersion(config.sourceUrl, config.sourceRef)) {
                    is Result.Success -> {
                        val detected = result.data
                        // 用检测到的完整版本推断一个默认安全补丁月份供用户参考/编辑。
                        val recommended = KernelSupport.recommendedFromKernel(detected.toVersionString())
                        val current = _uiState.value.buildConfig
                        updateBuildConfig(
                            current.copy(
                                sourceKernelVersionOverride = detected.toVersionString(),
                                osPatchLevel = recommended.osPatchLevel
                            )
                        )
                    }
                    is Result.Error -> {
                        val message = if (result.message == "NON_GITHUB") {
                            text(R.string.build_source_detect_non_github)
                        } else {
                            text(R.string.build_source_detect_failed)
                        }
                        _uiState.update { it.copy(customSourceDetectError = message) }
                    }
                    Result.Loading -> Unit
                }
            } finally {
                _uiState.update { it.copy(customSourceDetecting = false) }
            }
        }
    }

    private fun enqueueBuild(config: KernelBuildConfig) {
        val state = _uiState.value
        val buildConfig = KernelSupport.normalize(config)
        val now = System.currentTimeMillis()
        val item = BuildQueueItem(
            id = UUID.randomUUID().toString(),
            name = suggestedBuildPlanName(buildConfig),
            config = buildConfig,
            // Captured now: switching the target while the item waits must not move it.
            workflowFile = workflowFileFor(buildConfig),
            createdAt = now,
            status = BuildQueueItemStatus.PENDING
        )
        saveBuildQueue(state.buildQueue + item)
        _uiState.update { it.copy(error = null) }
        processBuildQueue()
    }

    private fun processBuildQueue() {
        val snapshot = _uiState.value
        if (!snapshot.isLoggedIn || snapshot.user == null || snapshot.forkRepo == null) return
        if (snapshot.buildQueueProcessing || buildQueueJob?.isActive == true) return
        val next = snapshot.buildQueue.firstOrNull { it.status == BuildQueueItemStatus.PENDING } ?: return
        val username = snapshot.user?.login ?: return
        val target = buildRepoTarget(snapshot) ?: return
        val repoName = target.second
        val ref = buildBranchRef(snapshot) ?: "main"
        val workflowFile = next.workflowFile.ifBlank { workflowFileFor(next.config) }
        if (workflowFile.isBlank()) {
            // Queued before its repository published a form: nothing names a workflow to run.
            // The item would block the queue forever, so it fails with the reason instead.
            markBuildQueueItemFailed(next.id, text(R.string.build_spec_dispatch_required))
            processBuildQueue()
            return
        }

        buildQueueJob = viewModelScope.launch {
            try {
                _uiState.update { it.copy(buildQueueProcessing = true, isLoading = true, error = null) }
                val dynamicWorkflowId = next.config.dynamicWorkflowId()
                val wfId = ensureBuildWorkflowEnabled(
                    username,
                    repoName,
                    workflowFile,
                    reportError = true,
                    workflowId = dynamicWorkflowId,
                )
                if (wfId == null) {
                    markBuildQueueItemFailed(next.id, text(R.string.build_workflow_required))
                    return@launch
                }

                updateBuildQueueItem(next.id) {
                    it.copy(
                        status = BuildQueueItemStatus.DISPATCHING,
                        workflowId = wfId,
                        error = null
                    )
                }
                _uiState.update {
                    it.copy(
                        buildStatus = BuildStatus.QUEUED,
                        buildProgress = BuildProgress(percent = 0, currentStep = text(R.string.build_queue_dispatching)),
                        kernelBuildStatus = BuildStatus.QUEUED,
                        kernelBuildProgress = BuildProgress(
                            percent = 0,
                            currentStep = text(R.string.build_queue_dispatching)
                        )
                    )
                }
                val previousRunId = when (val prior = github.listRecentRuns(username, repoName, 1, wfId)) {
                    is Result.Success -> prior.data.firstOrNull()?.id
                    else -> null
                }
                // `workflow_id` is the app's hint for dispatch only; the workflow never sees it.
                val inputs = next.config.dispatchInputs().let { map ->
                    if (dynamicWorkflowId != null) map - WORKFLOW_ID_FIELD else map
                }
                when (val r = github.dispatchWorkflow(username, repoName, wfId, inputs, ref)) {
                    is Result.Success -> {
                        _uiState.update {
                            it.copy(
                                buildStatus = BuildStatus.QUEUED,
                                buildProgress = BuildProgress(percent = 0, currentStep = text(R.string.build_queued)),
                                kernelBuildStatus = BuildStatus.QUEUED,
                                kernelBuildProgress = BuildProgress(
                                    percent = 0,
                                    currentStep = text(R.string.build_queued)
                                )
                            )
                        }
                        delay(5000)
                        findAndMonitorLatestRun(username, repoName, wfId, previousRunId, next.id)
                    }
                    is Result.Error -> {
                        markBuildQueueItemFailed(next.id, r.message)
                        if (r.code == 403 || r.code == 404) {
                            showWorkflowEnablementPrompt(
                                text(R.string.vm_workflow_dispatch_failed, r.message),
                                workflowActionsUrl(username, repoName, workflowFile)
                            )
                        } else {
                            _uiState.update {
                                it.copy(
                                    error = r.message,
                                    buildStatus = BuildStatus.FAILURE,
                                    kernelBuildStatus = BuildStatus.FAILURE,
                                    kernelBuildProgress = BuildProgress()
                                )
                            }
                        }
                    }
                    Result.Loading -> {
                        markBuildQueueItemFailed(next.id, text(R.string.vm_build_dispatch_no_result))
                        _uiState.update {
                            it.copy(
                                buildStatus = BuildStatus.FAILURE,
                                kernelBuildStatus = BuildStatus.FAILURE,
                                kernelBuildProgress = BuildProgress()
                            )
                        }
                    }
                }
            } finally {
                _uiState.update { it.copy(buildQueueProcessing = false, isLoading = false) }
                buildQueueJob = null
                processBuildQueue()
            }
        }
    }

    private suspend fun findAndMonitorLatestRun(
        owner: String,
        repo: String,
        workflowId: Long,
        previousRunId: Long?,
        queueItemId: String? = null
    ) {
        repeat(6) { attempt ->
            when (val r = github.listRecentRuns(owner, repo, 5, workflowId)) {
                is Result.Success -> {
                    val run = r.data.firstOrNull {
                        previousRunId == null || it.id > previousRunId
                    }
                    if (run != null) {
                        prefs.saveLastRunId(run.id)
                        if (_uiState.value.autoDownload) {
                            prefs.savePendingAutoDownloadRunId(run.id)
                        } else {
                            prefs.clearPendingAutoDownloadRunId()
                        }
                        queueItemId?.let { id ->
                            updateBuildQueueItem(id) {
                                it.copy(
                                    status = BuildQueueItemStatus.RUNNING,
                                    workflowId = workflowId,
                                    runId = run.id,
                                    runNumber = run.runNumber,
                                    error = null
                                )
                            }
                        }
                        updateWithGhostPersist {
                            it.withBuildRunDisplay(
                                run = run,
                                status = BuildStatus.QUEUED,
                                progress = BuildProgress(
                                    percent = 0,
                                    currentStep = text(R.string.build_queued),
                                    completedSteps = 0,
                                    totalSteps = 1
                                )
                            )
                        }
                        monitoredRunIds += run.id
                        BuildMonitorService.startMonitoring(getApplication(), owner, repo, run.id)
                        return
                    }
                }
                else -> {}
            }
            if (attempt < 5) delay(5_000)
        }
        _uiState.update {
            it.copy(
                error = text(R.string.vm_build_run_not_found),
                buildStatus = BuildStatus.FAILURE,
                kernelBuildStatus = BuildStatus.FAILURE,
                kernelBuildProgress = BuildProgress()
            )
        }
        queueItemId?.let { markBuildQueueItemFailed(it, text(R.string.vm_build_run_not_found_short)) }
    }

    fun loadRecentRuns(
        showRefreshIndicator: Boolean = true,
        lightweight: Boolean = false,
        includeCompletedArtifacts: Boolean = false,
    ) {
        val state = _uiState.value
        val username = state.user?.login ?: return
        val repoName = buildRepoTarget(state)?.second ?: return
        val userInitiatedFull = showRefreshIndicator && !lightweight
        val shouldIncludeCompleted = shouldIncludeCompletedArtifacts(
            lightweight = lightweight,
            includeCompletedArtifacts = includeCompletedArtifacts,
        )
        if (recentRunsRefreshJob?.isActive == true) {
            if (!userInitiatedFull &&
                (!shouldIncludeCompleted || recentRunsRefreshIncludesCompletedArtifacts)
            ) return
            recentRunsRefreshJob?.cancel()
        }
        val generation = ++recentRunsRefreshGeneration
        recentRunsRefreshIncludesCompletedArtifacts = shouldIncludeCompleted
        recentRunsRefreshJob = viewModelScope.launch {
            _uiState.update { it.copy(isRefreshingRecentRuns = true) }
            try {
                when (val r = github.listRecentRuns(username, repoName, perPage = RECENT_WORKFLOW_RUNS_PAGE_SIZE)) {
                    is Result.Success -> {
                        _uiState.update { it.copy(recentRuns = r.data) }
                        r.data.forEach { run ->
                            syncBuildQueueWithRun(run, run.toBuildStatus())
                            val state = _uiState.value
                            val trackDisplay = state.activeBuildRuns.any { it.id == run.id } ||
                                (run.isFailedFlashRun() && run.id !in state.dismissedFailedRunIds &&
                                    (run.id in state.sessionGhostFailedRuns ||
                                        state.buildQueue.any { it.runId == run.id }))
                            if (trackDisplay) {
                                updateWithGhostPersist {
                                    it.withBuildRunDisplay(
                                        run = run,
                                        status = run.toBuildStatus(),
                                        progress = it.buildProgressByRunId[run.id] ?: BuildProgressUtils.defaultFor(run)
                                    )
                                }
                            }
                        }
                        if (!lightweight) {
                            autoMonitorRunningCustomBuild(username, repoName, r.data)
                        }
                        syncActivePureManagerRunsFromRecent(username, repoName, r.data)
                        refreshArtifactsForRuns(
                            username,
                            repoName,
                            r.data,
                            includeCompleted = shouldIncludeCompleted,
                            includeCompletedPureManagers = lightweight,
                        )
                    }
                    else -> {}
                }
            } finally {
                if (generation == recentRunsRefreshGeneration) {
                    _uiState.update { it.copy(isRefreshingRecentRuns = false) }
                    recentRunsRefreshJob = null
                    recentRunsRefreshIncludesCompletedArtifacts = false
                }
            }
        }
    }

    private fun observeForegroundWorkflowRefresh() {
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                appInForeground = true
                updateForegroundWorkflowRefreshScheduler()
            }

            override fun onStop(owner: LifecycleOwner) {
                appInForeground = false
                stopForegroundWorkflowRefresh()
                // Backgrounding (Home / recents) mid-drag never fires the slider's
                // onValueChangeFinished, so drop the un-persisted preview and restore the
                // persisted alpha instead of leaving the whole app on a stale value.
                syncUiSurfaceAlphaPreview()
            }
        })
        viewModelScope.launch {
            _uiState
                .map { it.isLoggedIn && it.forkRepo != null }
                .distinctUntilChanged()
                .collect { updateForegroundWorkflowRefreshScheduler() }
        }
    }

    private fun updateForegroundWorkflowRefreshScheduler() {
        val state = _uiState.value
        val shouldRun = appInForeground &&
            state.workflowForegroundRefreshEnabled &&
            state.isLoggedIn &&
            state.forkRepo != null
        if (!shouldRun) {
            stopForegroundWorkflowRefresh()
            return
        }
        startForegroundWorkflowRefresh(state.workflowForegroundRefreshIntervalSec)
    }

    private fun startForegroundWorkflowRefresh(intervalSec: Int) {
        val intervalMs = intervalSec * 1000L
        val existing = foregroundWorkflowRefreshJob
        if (existing?.isActive == true && foregroundWorkflowRefreshIntervalSec == intervalSec) return
        foregroundWorkflowRefreshIntervalSec = intervalSec
        stopForegroundWorkflowRefresh()
        foregroundWorkflowRefreshJob = viewModelScope.launch {
            loadRecentRuns(showRefreshIndicator = false, lightweight = true)
            while (currentCoroutineContext().isActive) {
                delay(intervalMs)
                if (!appInForeground || !_uiState.value.workflowForegroundRefreshEnabled) break
                val current = _uiState.value
                if (!current.isLoggedIn || current.forkRepo == null) continue
                loadRecentRuns(showRefreshIndicator = false, lightweight = true)
            }
        }
    }

    private fun stopForegroundWorkflowRefresh() {
        foregroundWorkflowRefreshJob?.cancel()
        foregroundWorkflowRefreshJob = null
    }

    private suspend fun autoMonitorRunningCustomBuild(
        owner: String,
        repoName: String,
        recentRuns: List<WorkflowRun>
    ) {
        buildWorkflowFiles.forEach { workflowFile ->
            val workflowId = when (val wf = github.getWorkflowId(owner, repoName, workflowFile)) {
                is Result.Success -> wf.data
                else -> return@forEach
            }
            val workflowRuns = recentRuns.filter { it.workflowId == workflowId }.ifEmpty {
                when (val customRuns = github.listRecentRuns(owner, repoName, perPage = 10, workflowId = workflowId)) {
                    is Result.Success -> customRuns.data
                    else -> emptyList()
                }
            }
            workflowRuns
                .filter { it.isActive() }
                .forEach { run ->
                    if (run.id !in monitoredRunIds || _uiState.value.activeBuildRuns.none { it.id == run.id }) {
                        monitorExistingBuildRun(owner, repoName, run)
                    }
                }
        }
    }

    private suspend fun syncActivePureManagerRunsFromRecent(
        owner: String,
        repoName: String,
        recentRuns: List<WorkflowRun>,
    ) {
        recentRuns
            .filter { it.isActive() && it.isPureManagerBuild() }
            .forEach { run ->
                val needsAdopt = run.id !in monitoredRunIds ||
                    _uiState.value.activeBuildRuns.none { it.id == run.id }
                if (needsAdopt) {
                    monitorExistingBuildRun(owner, repoName, run)
                } else {
                    updateWithGhostPersist {
                        it.withBuildRunDisplay(
                            run = run,
                            status = run.toBuildStatus(),
                            progress = it.buildProgressByRunId[run.id]
                                ?: BuildProgressUtils.defaultFor(run),
                        )
                    }
                }
            }
    }

    private suspend fun monitorExistingBuildRun(owner: String, repoName: String, run: WorkflowRun) {
        monitoredRunIds += run.id
        prefs.saveLastRunId(run.id)
        if (_uiState.value.autoDownload) {
            prefs.savePendingAutoDownloadRunId(run.id)
        }
        attachRunToActiveQueueItem(run)
        updateWithGhostPersist {
            it.withBuildRunDisplay(
                run = run,
                status = run.toBuildStatus(),
                progress = BuildProgress(
                    percent = if (run.status == "in_progress") 5 else 0,
                    currentStep = if (run.status == "in_progress") {
                        text(R.string.vm_workflow_adopted_running)
                    } else {
                        text(R.string.vm_workflow_waiting_runner)
                    },
                    completedSteps = 0,
                    totalSteps = 1
                )
            )
        }
        BuildMonitorService.startMonitoring(getApplication(), owner, repoName, run.id)
    }

    fun removeBuildQueueItem(itemId: String) {
        val cleanId = itemId.trim()
        if (cleanId.isBlank()) return
        val item = _uiState.value.buildQueue.firstOrNull { it.id == cleanId } ?: return
        if (item.status in setOf(BuildQueueItemStatus.DISPATCHING, BuildQueueItemStatus.RUNNING) && item.runId > 0L) {
            cancelWorkflowRun(item.runId)
            return
        }
        saveBuildQueue(_uiState.value.buildQueue.filterNot { it.id == cleanId })
    }

    fun retryBuildQueueItem(itemId: String) {
        val cleanId = itemId.trim()
        if (cleanId.isBlank()) return
        updateBuildQueueItem(cleanId) {
            it.copy(status = BuildQueueItemStatus.PENDING, runId = 0L, runNumber = 0, error = null)
        }
        processBuildQueue()
    }

    fun clearCompletedBuildQueueItems() {
        saveBuildQueue(
            _uiState.value.buildQueue.filter {
                it.status !in setOf(
                    BuildQueueItemStatus.DONE,
                    BuildQueueItemStatus.FAILED,
                    BuildQueueItemStatus.CANCELLED
                )
            }
        )
    }

    fun cancelWorkflowRun(runId: Long) {
        if (runId <= 0L || runId in _uiState.value.cancellingWorkflowRunIds) return
        val state = _uiState.value
        val owner = state.user?.login ?: return
        val repoName = buildRepoTarget(state)?.second ?: return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    cancellingWorkflowRunIds = it.cancellingWorkflowRunIds + runId,
                    error = null,
                    snackbarMessage = null
                )
            }
            when (
                val result = cancelWorkflowRunWithRetry(
                    owner = owner,
                    repoName = repoName,
                    runId = runId,
                    onRetrying = { attempt, maxAttempts, reason ->
                        showSnackbar(
                            message = text(
                                R.string.vm_workflow_cancel_retrying,
                                reason,
                                attempt,
                                maxAttempts
                            ),
                            longDuration = false
                        )
                    }
                )
            ) {
                is Result.Success -> {
                    syncBuildQueueWithRunId(runId, BuildQueueItemStatus.CANCELLED)
                    _uiState.update {
                        val affectsDisplay = it.currentRun?.id == runId || it.activeBuildRuns.any { run -> run.id == runId }
                        it.withoutActiveBuildRun(
                            runId = runId,
                            fallbackStatus = if (affectsDisplay) BuildStatus.CANCELLED else it.buildStatus,
                            fallbackProgress = if (affectsDisplay) {
                                it.buildProgress.copy(currentStep = text(R.string.vm_workflow_cancel_requested))
                            } else {
                                it.buildProgress
                            },
                            fallbackRun = it.currentRun
                        )
                    }
                    loadRecentRuns()
                    processBuildQueue()
                    // Keep cancellingWorkflowRunIds[runId] until the status
                    // receiver sees "completed" — GitHub takes a few seconds
                    // to actually wind the workflow down after accepting the
                    // cancel request, and the spinner should keep turning
                    // throughout that window.
                    pollCancellationCompletion(owner, repoName, runId)
                }
                is Result.Error -> {
                    _uiState.update { it.copy(cancellingWorkflowRunIds = it.cancellingWorkflowRunIds - runId) }
                    showSnackbar(
                        message = text(R.string.vm_workflow_cancel_failed, result.message),
                        longDuration = true
                    )
                }
                Result.Loading -> {
                    _uiState.update { it.copy(cancellingWorkflowRunIds = it.cancellingWorkflowRunIds - runId) }
                }
            }
        }
    }

    /**
     * Wraps [GitHubRepository.cancelWorkflowRun] in a retry loop with a
     * per-attempt timeout. GitHub occasionally drops the cancel POST or
     * responds slowly (saw "request hangs, user re-taps, eventually
     * completes" in the field) — auto-retrying keeps the UX honest without
     * making the user mash the button. 404/409 are treated as success
     * (already cancelled / never existed). Auth errors abort immediately so
     * we don't loop on a broken token.
     */
    private suspend fun cancelWorkflowRunWithRetry(
        owner: String,
        repoName: String,
        runId: Long,
        maxAttempts: Int = 4,
        perAttemptTimeoutMs: Long = 10_000L,
        backoffMs: Long = 2_500L,
        onRetrying: suspend (attempt: Int, maxAttempts: Int, reason: String) -> Unit = { _, _, _ -> }
    ): Result<Unit> {
        var lastError: Result.Error? = null
        repeat(maxAttempts) { attempt ->
            val result: Result<Unit>? = try {
                withTimeout(perAttemptTimeoutMs) {
                    github.cancelWorkflowRun(owner, repoName, runId)
                }
            } catch (_: TimeoutCancellationException) {
                null
            }
            when (result) {
                is Result.Success -> return result
                is Result.Error -> {
                    lastError = result
                    when (result.code) {
                        // Already cancelled / already gone — treat as done.
                        404, 409 -> return Result.Success(Unit)
                        // Auth / forbidden — retrying won't help, surface now.
                        401, 403 -> return result
                    }
                }
                Result.Loading, null -> Unit
            }
            if (attempt < maxAttempts - 1) {
                onRetrying(attempt + 1, maxAttempts, describeCancelAttemptFailure(result))
                val retryDelayMs = when ((result as? Result.Error)?.code) {
                    408, in 500..599 -> backoffMs * 2
                    else -> backoffMs
                }
                delay(retryDelayMs)
            }
        }
        return lastError ?: Result.Error(text(R.string.vm_workflow_cancel_timeout), code = 0)
    }

    private fun describeCancelAttemptFailure(result: Result<Unit>?): String = when (result) {
        is Result.Error -> when {
            result.code > 0 -> "HTTP ${result.code}"
            !result.message.isNullOrBlank() -> result.message
            else -> text(R.string.vm_workflow_cancel_attempt_failed)
        }
        else -> text(R.string.vm_workflow_cancel_attempt_timeout)
    }

    // Polls the cancelled run every few seconds for ~2 minutes so the cancel
    // spinner clears as soon as GitHub flips the status to "completed",
    // without waiting for the background BuildMonitorService's slower tick.
    private suspend fun pollCancellationCompletion(
        owner: String,
        repoName: String,
        runId: Long
    ) {
        delay(CANCEL_COMPLETION_POLL_INITIAL_DELAY_MS)
        var lastPollError: String? = null
        repeat(CANCEL_COMPLETION_POLL_MAX_ATTEMPTS) {
            if (runId !in _uiState.value.cancellingWorkflowRunIds) return
            when (val r = github.getWorkflowRun(owner, repoName, runId)) {
                is Result.Success -> {
                    val run = r.data
                    if (run.status == "completed") {
                        monitoredRunIds.remove(runId)
                        _uiState.update { state ->
                            state.copy(
                                cancellingWorkflowRunIds = state.cancellingWorkflowRunIds - runId,
                                recentRuns = state.recentRuns.replaceRun(run)
                            )
                        }
                        processBuildQueue()
                        return
                    }
                }
                is Result.Error -> lastPollError = r.message
                Result.Loading -> Unit
            }
            delay(CANCEL_COMPLETION_POLL_INTERVAL_MS)
        }
        _uiState.update { state ->
            state.copy(cancellingWorkflowRunIds = state.cancellingWorkflowRunIds - runId)
        }
        val timeoutMessage = lastPollError?.let { pollError ->
            "${text(R.string.vm_workflow_cancel_confirm_timeout)} ($pollError)"
        } ?: text(R.string.vm_workflow_cancel_confirm_timeout)
        showSnackbar(message = timeoutMessage, longDuration = true)
    }

    fun refreshWorkflowArtifacts(
        runId: Long,
        autoDownload: Boolean = false,
        retryWhenEmpty: Boolean = false,
        force: Boolean = false,
    ) {
        loadArtifacts(
            runId = runId,
            autoDownload = autoDownload,
            retryWhenEmpty = retryWhenEmpty,
            force = force,
        )
    }

    fun watchLateArtifactsForFailedRun(runId: Long) {
        if (runId <= 0L) return
        lateFailedArtifactWatchJobs[runId]?.cancel()
        val job = viewModelScope.launch {
            repeat(LATE_FAILED_ARTIFACT_POLL_ATTEMPTS) { attempt ->
                if (runId in _uiState.value.dismissedFailedRunIds) return@launch
                loadArtifacts(
                    runId = runId,
                    autoDownload = false,
                    retryWhenEmpty = true,
                    force = attempt > 0,
                )
                if (attempt < LATE_FAILED_ARTIFACT_POLL_ATTEMPTS - 1) {
                    delay(LATE_FAILED_ARTIFACT_POLL_INTERVAL_MS)
                }
            }
        }
        lateFailedArtifactWatchJobs[runId] = job
        job.invokeOnCompletion {
            if (lateFailedArtifactWatchJobs[runId] === job) {
                lateFailedArtifactWatchJobs.remove(runId)
            }
        }
    }

    fun isWorkflowStatusBurstActive(runId: Long): Boolean =
        workflowBurstController.isBurstActive(runId)

    private fun remoteArtifactsForRun(runId: Long): List<BuildArtifact> =
        _uiState.value.artifacts.filter {
            it.runId == runId &&
                !it.expired &&
                DownloadUtils.classifyCategory(DownloadUtils.classifyArtifact(it.name)) != null
        }

    private fun maybeLoadArtifactsWhileRunning(runId: Long) {
        workflowArtifacts.maybeLoadWhileRunning(runId)
    }

    fun loadArtifacts(
        runId: Long,
        autoDownload: Boolean = false,
        retryWhenEmpty: Boolean = autoDownload,
        force: Boolean = false,
    ) {
        workflowArtifacts.loadArtifacts(
            runId = runId,
            autoDownload = autoDownload,
            retryWhenEmpty = retryWhenEmpty,
            force = force,
        )
    }

    fun downloadArtifact(
        artifact: BuildArtifact
    ) {
        startArtifactDownload(artifact, automatic = false)
    }

    fun loadPrebuiltGkiReleases(force: Boolean = false) {
        val state = _uiState.value
        if (!state.prebuiltGkiEnabled) return
        if (state.isLoadingPrebuiltGkiReleases || (!force && state.prebuiltGkiReleases.isNotEmpty())) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingPrebuiltGkiReleases = true, error = null) }
            val result = github.listReleases(BuildConfig.SOURCE_REPO_OWNER, BuildConfig.SOURCE_REPO_NAME)
            if (!_uiState.value.prebuiltGkiEnabled) {
                _uiState.update { it.copy(isLoadingPrebuiltGkiReleases = false) }
                return@launch
            }
            when (result) {
                is Result.Success -> {
                    val releases = result.data
                        .filter(::isPrebuiltGkiReleaseCandidate)
                        .map(::prebuiltGkiReleaseFromGitHub)
                        .distinctBy { it.id }
                        .sortedWith(prebuiltGkiReleaseComparator())
                    val releaseIds = releases.map { it.id }.toSet()
                    _uiState.update {
                        it.copy(
                            prebuiltGkiReleases = releases,
                            isLoadingPrebuiltGkiReleases = false,
                            prebuiltGkiAssetsByReleaseId = it.prebuiltGkiAssetsByReleaseId
                                .filterKeys { id -> id in releaseIds }
                        )
                    }
                }
                is Result.Error -> _uiState.update {
                    it.copy(
                        isLoadingPrebuiltGkiReleases = false,
                        error = text(R.string.vm_prebuilt_gki_release_failed, result.message)
                    )
                }
                else -> _uiState.update { it.copy(isLoadingPrebuiltGkiReleases = false) }
            }
        }
    }

    fun loadPrebuiltGkiAssets(release: PrebuiltGkiRelease, force: Boolean = false) {
        val state = _uiState.value
        if (!state.prebuiltGkiEnabled) return
        if (release.id in state.loadingPrebuiltGkiAssetReleaseIds) return
        if (!force && state.prebuiltGkiAssetsByReleaseId.containsKey(release.id)) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    error = null,
                    loadingPrebuiltGkiAssetReleaseIds = it.loadingPrebuiltGkiAssetReleaseIds + release.id
                )
            }
            val result = if (release.apiId > 0L) {
                github.listReleaseAssets(BuildConfig.SOURCE_REPO_OWNER, BuildConfig.SOURCE_REPO_NAME, release.apiId)
            } else {
                when (val fallback = github.getReleaseByTag(
                    BuildConfig.SOURCE_REPO_OWNER,
                    BuildConfig.SOURCE_REPO_NAME,
                    release.tagName
                )) {
                    is Result.Success -> {
                        val fetched = fallback.data
                        if (fetched != null && fetched.id > 0L) {
                            github.listReleaseAssets(BuildConfig.SOURCE_REPO_OWNER, BuildConfig.SOURCE_REPO_NAME, fetched.id)
                        } else {
                            Result.Success(fetched?.assets.orEmpty())
                        }
                    }
                    is Result.Error -> fallback
                    Result.Loading -> Result.Loading
                }
            }
            if (!_uiState.value.prebuiltGkiEnabled) {
                _uiState.update {
                    it.copy(loadingPrebuiltGkiAssetReleaseIds = it.loadingPrebuiltGkiAssetReleaseIds - release.id)
                }
                return@launch
            }
            when (result) {
                is Result.Success -> {
                    val assets = prebuiltGkiAssetsFromReleaseAssets(release, result.data)
                        .filter(::isPrebuiltGkiCandidate)
                        .distinctBy { it.id }
                        .sortedWith(prebuiltGkiComparator(_uiState.value.recommendedBuildConfig))
                    _uiState.update {
                        it.copy(
                            prebuiltGkiAssetsByReleaseId = it.prebuiltGkiAssetsByReleaseId + (release.id to assets),
                            loadingPrebuiltGkiAssetReleaseIds = it.loadingPrebuiltGkiAssetReleaseIds - release.id
                        )
                    }
                }
                is Result.Error -> _uiState.update {
                    it.copy(
                        loadingPrebuiltGkiAssetReleaseIds = it.loadingPrebuiltGkiAssetReleaseIds - release.id,
                        error = text(R.string.vm_prebuilt_gki_assets_failed, release.name, result.message)
                    )
                }
                Result.Loading -> _uiState.update {
                    it.copy(loadingPrebuiltGkiAssetReleaseIds = it.loadingPrebuiltGkiAssetReleaseIds - release.id)
                }
            }
        }
    }

    fun downloadPrebuiltGki(asset: PrebuiltGkiAsset) {
        val key = DownloadUtils.prebuiltProgressKey(asset.id)
        if (key in artifactDownloadJobs) return
        artifactDownloadJobs[key] = viewModelScope.launch {
            try {
                downloadPrebuiltGkiNow(asset, key)
            } finally {
                artifactDownloadJobs.remove(key)
            }
        }
    }

    fun deleteDownloadedArtifact(filePath: String) {
        viewModelScope.launch {
            val current = _uiState.value.downloadedArtifacts
            val target = current.firstOrNull { it.filePath == filePath } ?: return@launch
            deleteDownloadedFile(target)
            val updated = current
                .filterNot { it.filePath == filePath }
                .sortedDownloadedForDisplay()
            _uiState.update { it.copy(downloadedArtifacts = updated) }
            prefs.saveDownloadedArtifactsJson(gson.toJson(updated))
        }
    }

    fun clearAllDownloadedArtifacts() {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.value.activeDownloadTasks
                .toList()
                .forEach { cancelDownload(it.key) }
            val toDelete = _uiState.value.downloadedArtifacts.toList()
            toDelete.forEach(::deleteDownloadedFile)
            _uiState.update { it.copy(downloadedArtifacts = emptyList()) }
            prefs.saveDownloadedArtifactsJson("[]")
        }
    }

    fun cancelDownload(taskKey: Long) {
        cancelledArtifactDownloadKeys.add(taskKey)
        artifactDownloadJobs.remove(taskKey)?.cancel()
        NotificationUtils.cancelDownloadNotification(getApplication())
        clearWorkflowDownloadTaskUi(taskKey)
    }

    fun cancelAutoDownloads(runId: Long) {
        viewModelScope.launch {
            if (_uiState.value.pendingAutoDownloadRunId == runId) {
                prefs.clearPendingAutoDownloadRunId()
            }
            _uiState.value.activeDownloadTasks
                .filter { it.runId == runId && it.automatic }
                .forEach { task -> cancelDownload(task.key) }
        }
    }

    fun deleteWorkflowArtifacts(runId: Long, deleteRemoteRun: Boolean) {
        val shouldDeleteRemoteRun = deleteRemoteRun
        viewModelScope.launch {
            _uiState.update { it.copy(deletingWorkflowRunId = runId, error = null) }
            try {
                ghostPersistMutex.withLock {
                    _uiState.update { state ->
                        state.copy(
                            dismissedFailedRunIds = state.dismissedFailedRunIds + runId,
                            sessionGhostFailedRuns = state.sessionGhostFailedRuns - runId,
                        )
                    }
                    persistGhostState()
                }
                if (shouldDeleteRemoteRun) {
                    val owner = _uiState.value.user?.login
                    val repoName = buildRepoTarget()?.second
                    if (owner.isNullOrBlank() || repoName.isNullOrBlank()) {
                        _uiState.update { it.copy(error = text(R.string.vm_remote_workflow_delete_missing_repo)) }
                        return@launch
                    }
                    when (val result = github.deleteWorkflowRun(owner, repoName, runId)) {
                        is Result.Error -> {
                            _uiState.update { it.copy(error = text(R.string.vm_remote_workflow_delete_failed, result.message)) }
                            return@launch
                        }
                        else -> {}
                    }
                }

                val updatedDownloads = removeDownloadedArtifactsForRun(runId)
                val removedRemoteIds = _uiState.value.artifacts
                    .filter { it.runId == runId }
                    .map { it.id }
                    .toSet()
                removedRemoteIds.forEach { artifactId ->
                    cancelDownload(artifactId)
                }
                val updatedRemote = _uiState.value.artifacts
                    .filterNot { it.runId == runId }
                    .sortedForDisplay()
                val updatedParameterSummaries = _uiState.value.buildParameterSummaries - runId

                _uiState.update { state ->
                    state.copy(
                        downloadedArtifacts = updatedDownloads,
                        artifacts = updatedRemote,
                        buildParameterSummaries = updatedParameterSummaries,
                        loadingBuildParameterRunIds = state.loadingBuildParameterRunIds - runId,
                        buildParameterErrors = state.buildParameterErrors - runId,
                        activeDownloadTasks = state.activeDownloadTasks.filterNot { it.runId == runId },
                        downloadProgress = state.downloadProgress.filterKeys { it !in removedRemoteIds },
                        recentRuns = state.recentRuns.filterNot { it.id == runId },
                        currentRun = state.currentRun?.takeUnless { it.id == runId }
                    ).withoutActiveBuildRun(
                        runId = runId,
                        fallbackStatus = if (state.currentRun?.id == runId) BuildStatus.IDLE else state.buildStatus,
                        fallbackProgress = state.buildProgress,
                        fallbackRun = state.currentRun?.takeUnless { it.id == runId }
                    ).withDownloadState()
                }
                if (_uiState.value.pendingAutoDownloadRunId == runId) {
                    prefs.clearPendingAutoDownloadRunId()
                }
                prefs.saveRemoteArtifactsJson(gson.toJson(updatedRemote))
                prefs.saveBuildParameterSummariesJson(gson.toJson(updatedParameterSummaries.values.sortedByDescending { it.runNumber }))
            } finally {
                _uiState.update {
                    if (it.deletingWorkflowRunId == runId) it.copy(deletingWorkflowRunId = null) else it
                }
            }
        }
    }

    private fun updateWithGhostPersist(transform: (MainUiState) -> MainUiState) {
        val before = _uiState.value.sessionGhostFailedRuns
        _uiState.update(transform)
        val after = _uiState.value.sessionGhostFailedRuns
        if (after != before) {
            scheduleGhostPersist()
            (after.keys - before.keys).forEach(::watchLateArtifactsForFailedRun)
        }
    }

    private fun scheduleGhostPersist() {
        viewModelScope.launch(Dispatchers.IO) {
            ghostPersistMutex.withLock {
                persistGhostState()
            }
        }
    }

    private suspend fun persistGhostState() {
        val state = _uiState.value
        prefs.saveGhostStateJson(
            ghostsJson = gson.toJson(state.sessionGhostFailedRuns.values.toList()),
            dismissedIdsJson = gson.toJson(state.dismissedFailedRunIds.toList()),
        )
    }

    private suspend fun removeDownloadedArtifactsForRun(runId: Long): List<DownloadedArtifact> {
        val current = _uiState.value.downloadedArtifacts
        current.filter { it.runId == runId }.forEach(::deleteDownloadedFile)
        val updated = current.filterNot { it.runId == runId }.sortedDownloadedForDisplay()
        _uiState.update { it.copy(downloadedArtifacts = updated) }
        prefs.saveDownloadedArtifactsJson(gson.toJson(updated))
        return updated
    }

    fun dismissFailedWorkflow(runId: Long, deleteFiles: Boolean) {
        if (runId <= 0L) return
        lateFailedArtifactWatchJobs.remove(runId)?.cancel()
        _uiState.update { state ->
            state.copy(
                dismissedFailedRunIds = state.dismissedFailedRunIds + runId,
                sessionGhostFailedRuns = state.sessionGhostFailedRuns - runId,
            )
        }
        runBlocking(Dispatchers.IO) {
            ghostPersistMutex.withLock {
                persistGhostState()
            }
        }
        if (deleteFiles) {
            viewModelScope.launch(Dispatchers.IO) {
                if (_uiState.value.pendingAutoDownloadRunId == runId) {
                    prefs.clearPendingAutoDownloadRunId()
                }
                _uiState.value.activeDownloadTasks
                    .filter { it.runId == runId }
                    .forEach { cancelDownload(it.key) }
                removeDownloadedArtifactsForRun(runId)
            }
        }
    }

    fun loadWorkflowJobs(runId: Long, force: Boolean = false) {
        if (runId <= 0L) return
        val current = _uiState.value
        if (!force && current.workflowJobsByRunId.containsKey(runId)) return
        if (runId in current.workflowJobsLoading) return
        val username = current.user?.login ?: return
        val repoName = buildRepoTarget(current)?.second ?: return
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update {
                it.copy(
                    workflowJobsLoading = it.workflowJobsLoading + runId,
                    workflowJobsErrors = it.workflowJobsErrors - runId,
                )
            }
            when (val result = github.listRunJobs(username, repoName, runId)) {
                is Result.Success -> {
                    _uiState.update {
                        it.copy(workflowJobsByRunId = it.workflowJobsByRunId + (runId to result.data))
                    }
                }
                is Result.Error -> {
                    _uiState.update {
                        it.copy(workflowJobsErrors = it.workflowJobsErrors + (runId to result.message))
                    }
                }
                Result.Loading -> Unit
            }
            _uiState.update { it.copy(workflowJobsLoading = it.workflowJobsLoading - runId) }
        }
    }

    fun loadFailedRunLogExcerpt(runId: Long, force: Boolean = false) {
        if (runId <= 0L) return
        val current = _uiState.value
        if (!force && current.failedRunLogExcerpts.containsKey(runId)) return
        if (runId in current.failedRunLogLoading) return
        val username = current.user?.login ?: return
        val repoName = buildRepoTarget(current)?.second ?: return
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(failedRunLogLoading = it.failedRunLogLoading + runId) }
            val jobs = current.workflowJobsByRunId[runId]
                ?: when (val jobsResult = github.listRunJobs(username, repoName, runId)) {
                    is Result.Success -> jobsResult.data
                    else -> emptyList()
                }
            val failedJob = jobs.firstOrNull { it.conclusion == "failure" }
                ?: jobs.firstOrNull { job ->
                    job.steps.orEmpty().any { step -> step.conclusion == "failure" }
                }
            var excerpt = ""
            if (failedJob != null) {
                when (val logsResult = github.downloadJobLogs(username, repoName, failedJob.id)) {
                    is Result.Success -> excerpt = FailureLogExtractor.extract(logsResult.data)
                    else -> Unit
                }
            }
            if (excerpt.isBlank()) {
                when (val runLogsResult = github.downloadRunLogs(username, repoName, runId)) {
                    is Result.Success -> excerpt = FailureLogExtractor.extract(runLogsResult.data)
                    else -> Unit
                }
            }
            if (excerpt.isNotBlank()) {
                _uiState.update {
                    it.copy(failedRunLogExcerpts = it.failedRunLogExcerpts + (runId to excerpt))
                }
            }
            _uiState.update { it.copy(failedRunLogLoading = it.failedRunLogLoading - runId) }
        }
    }

    private fun startArtifactDownload(artifact: BuildArtifact, automatic: Boolean) {
        cancelledArtifactDownloadKeys.remove(artifact.id)
        if (automatic && artifact.id in artifactDownloadJobs) return
        artifactDownloadJobs[artifact.id]?.cancel()
        artifactDownloadJobs[artifact.id] = viewModelScope.launch {
            try {
                downloadArtifactNow(artifact, automatic)
            } finally {
                artifactDownloadJobs.remove(artifact.id)
                finishWorkflowDownloadTask(artifact.id)
            }
        }
    }

    private suspend fun downloadPrebuiltGkiNow(asset: PrebuiltGkiAsset, progressKey: Long) {
        if (!_uiState.value.prebuiltGkiEnabled) return
        val token = prefs.accessToken.first()
        val downloadDirectory = prefs.downloadDirectory.first()
        _uiState.update {
            it.withDownloadState(
                error = null,
                downloadProgress = it.downloadProgress + (progressKey to 0)
            )
        }
        NotificationUtils.notifyDownloadProgress(getApplication(), 0, asset.name)
        try {
            val results = DownloadUtils.downloadDirectAsset(
                getApplication(),
                token,
                asset.browserDownloadUrl,
                asset.name,
                asset.sizeBytes,
                PREBUILT_GKI_RUN_ID,
                text(R.string.vm_prebuilt_gki_label),
                sourceAssetId = asset.id,
                downloadDirectory,
                bundleWithNotices = true,
                downloadThreadCount = _uiState.value.downloadThreadCount
            ) { pct ->
                NotificationUtils.notifyDownloadProgress(getApplication(), pct, asset.name)
                _uiState.update { s ->
                    s.withDownloadState(downloadProgress = s.downloadProgress + (progressKey to pct))
                }
            }
            if (!_uiState.value.prebuiltGkiEnabled) {
                _uiState.update {
                    it.withDownloadState(downloadProgress = it.downloadProgress - progressKey)
                }
                return
            }
            if (results.artifacts.isNotEmpty()) {
                NotificationUtils.notifyDownloadDone(getApplication(), asset.name)
                val updated = (_uiState.value.downloadedArtifacts + results.artifacts)
                    .distinctBy { it.filePath }
                    .sortedDownloadedForDisplay()
                _uiState.update { s ->
                    s.withDownloadState(
                        error = null,
                        downloadedArtifacts = updated,
                        downloadProgress = s.downloadProgress - progressKey
                    )
                }
                prefs.saveDownloadedArtifactsJson(gson.toJson(updated))
            } else {
                finishArtifactDownloadWithError(
                    progressKey,
                    results.errorMessage ?: text(R.string.vm_prebuilt_gki_download_failed, asset.name)
                )
            }
        } catch (cancel: CancellationException) {
            NotificationUtils.cancelDownloadNotification(getApplication())
            _uiState.update {
                it.withDownloadState(downloadProgress = it.downloadProgress - progressKey)
            }
            throw cancel
        }
    }

    private suspend fun downloadArtifactNow(artifact: BuildArtifact, automatic: Boolean) {
        ensureArtifactDownloadActive(artifact.id)
        val token = prefs.accessToken.first()
        val downloadDirectory = prefs.downloadDirectory.first()
        if (token.isNullOrBlank()) {
            _uiState.update {
                it.withDownloadState(error = text(R.string.vm_artifact_download_login_required))
            }
            return
        }
        startWorkflowDownloadTask(artifact, automatic)
        NotificationUtils.notifyDownloadProgress(getApplication(), 0, artifact.name)
        try {
            ensureArtifactDownloadActive(artifact.id)
            val mirrorBaseUrl = prefs.downloadMirrorBaseUrl.first()
            val mirrorEnabled = mirrorBaseUrl.isNotBlank()
            val downloadUrl = if (mirrorEnabled) {
                monitorMirrorAndResolveDownloadUrl(artifact, mirrorBaseUrl) ?: run {
                    finishArtifactDownloadWithError(artifact.id, text(R.string.vm_mirror_prepare_failed, artifact.name))
                    return
                }
            } else {
                null
            }
            ensureArtifactDownloadActive(artifact.id)
            val results = DownloadUtils.downloadArtifact(
                getApplication(),
                if (downloadUrl == null) token else null,
                artifact.toArtifact(),
                artifact.toWorkflowRun(),
                downloadUrl,
                downloadDirectory,
                bundleWithNotices = true,
                downloadThreadCount = _uiState.value.downloadThreadCount,
                resolveSigningPublicKeyPem = {
                    val state = _uiState.value
                    val fork = state.forkRepo
                        ?: error("Fork signing context is unavailable")
                    val owner = fork.owner?.login
                        ?: state.user?.login
                        ?: fork.fullName.substringBefore('/').takeIf { it.isNotBlank() }
                        ?: error("Fork signing context is unavailable")
                    when (val refreshed = refreshForkArtifactSigningPublicKeyForDownload(owner, fork)) {
                        is Result.Success -> refreshed.data
                        is Result.Error -> error(refreshed.message)
                        Result.Loading -> error("Fork signing public key refresh did not complete")
                    }
                }
            ) { pct ->
                val displayProgress = if (mirrorEnabled) {
                    (50 + pct / 2).coerceIn(50, 100)
                } else {
                    pct
                }
                NotificationUtils.notifyDownloadProgress(getApplication(), displayProgress, artifact.name)
                updateWorkflowDownloadProgress(artifact.id, displayProgress)
            }
            if (results.artifacts.isNotEmpty()) {
                NotificationUtils.notifyDownloadDone(getApplication(), artifact.name)
                val updated = (_uiState.value.downloadedArtifacts + results.artifacts)
                    .distinctBy { it.filePath }
                    .sortedDownloadedForDisplay()
                _uiState.update { s ->
                    s.withDownloadState(
                        error = null,
                        downloadedArtifacts = updated
                    )
                }
                prefs.saveDownloadedArtifactsJson(gson.toJson(updated))
            } else {
                finishArtifactDownloadWithError(
                    artifact.id,
                    results.errorMessage ?: text(R.string.vm_artifact_download_failed, artifact.name)
                )
            }
        } catch (cancel: CancellationException) {
            NotificationUtils.cancelDownloadNotification(getApplication())
            finishWorkflowDownloadTask(artifact.id)
            throw cancel
        }
    }

    private fun finishArtifactDownloadWithError(artifactId: Long, message: String) {
        _uiState.update {
            it.withDownloadState(error = it.error ?: message)
        }
        finishWorkflowDownloadTask(artifactId)
    }

    private fun startWorkflowDownloadTask(artifact: BuildArtifact, automatic: Boolean) {
        val task = artifact.toActiveDownloadTask(automatic = automatic)
        _uiState.update { state ->
            state.withDownloadState(
                error = null,
                activeDownloadTasks = (state.activeDownloadTasks.filterNot { it.key == task.key } + task)
                    .sortedDownloadTasks(),
                downloadProgress = state.downloadProgress + (task.key to task.progress)
            )
        }
    }

    private fun updateWorkflowDownloadProgress(taskKey: Long, progress: Int) {
        if (taskKey in cancelledArtifactDownloadKeys || taskKey !in artifactDownloadJobs) return
        val clamped = progress.coerceIn(0, 100)
        _uiState.update { state ->
            val existing = state.activeDownloadTasks.any { it.key == taskKey }
            val tasks = if (existing) {
                state.activeDownloadTasks.map { task ->
                    if (task.key == taskKey) task.copy(progress = clamped) else task
                }
            } else {
                val artifact = state.artifacts.firstOrNull { it.id == taskKey }
                if (artifact != null) {
                    state.activeDownloadTasks + artifact.toActiveDownloadTask(automatic = false)
                        .copy(progress = clamped)
                } else {
                    state.activeDownloadTasks
                }
            }
            state.withDownloadState(
                activeDownloadTasks = tasks.sortedDownloadTasks(),
                downloadProgress = state.downloadProgress + (taskKey to clamped)
            )
        }
    }

    private fun finishWorkflowDownloadTask(taskKey: Long) {
        clearWorkflowDownloadTaskUi(taskKey)
        cancelledArtifactDownloadKeys.remove(taskKey)
    }

    private fun clearWorkflowDownloadTaskUi(taskKey: Long) {
        _uiState.update { state ->
            state.withDownloadState(
                activeDownloadTasks = state.activeDownloadTasks.filterNot { it.key == taskKey },
                downloadProgress = state.downloadProgress - taskKey
            )
        }
    }

    private fun isArtifactDownloadCancelled(taskKey: Long): Boolean =
        taskKey in cancelledArtifactDownloadKeys

    private suspend fun ensureArtifactDownloadActive(taskKey: Long) {
        currentCoroutineContext().ensureActive()
        if (isArtifactDownloadCancelled(taskKey)) {
            throw CancellationException("Artifact download cancelled")
        }
    }

    private fun deleteDownloadedFile(artifact: DownloadedArtifact) {
        runCatching {
            val file = File(artifact.filePath)
            if (file.exists()) file.delete()
            val sidecarDir = file.parentFile?.let { File(it, "${file.name}.deps") }
            if (sidecarDir?.exists() == true) {
                sidecarDir.deleteRecursively()
            }
            val parent = file.parentFile
            if (parent?.listFiles()?.isEmpty() == true) {
                parent.delete()
            }
        }
    }

    private suspend fun monitorMirrorAndResolveDownloadUrl(
        artifact: BuildArtifact,
        mirrorBaseUrl: String
    ): String? {
        ensureArtifactDownloadActive(artifact.id)
        val state = _uiState.value
        val username = state.user?.login ?: return null
        val repoName = buildRepoTarget(state)?.second ?: return null
        val ref = buildBranchRef(state) ?: "main"
        val cached = preparedMirrorArtifacts[artifact.runId]?.contains(artifact.name) == true
        if (cached) {
            markMirrorProgress(artifact.id, 50)
            return normalizeMirrorBaseUrl(mirrorBaseUrl) + releaseAssetUrl(username, repoName, artifact.runId, artifact.name)
        }
        val existingAssetUrl = findMirrorReleaseAssetUrl(username, repoName, artifact.runId, artifact.name)
        if (existingAssetUrl != null) {
            markMirrorProgress(artifact.id, 50)
            preparedMirrorArtifacts[artifact.runId] = (preparedMirrorArtifacts[artifact.runId].orEmpty() + artifact.name).toSet()
            return normalizeMirrorBaseUrl(mirrorBaseUrl) + existingAssetUrl
        }
        val targetNames = mirrorTargetArtifactNames(artifact)
        if (targetNames.isEmpty()) {
            _uiState.update { it.copy(error = text(R.string.vm_mirror_no_artifacts, artifact.name)) }
            return null
        }

        markMirrorProgress(artifact.id, 1)
        val workflowId = when (val wf = github.getWorkflowId(username, repoName, MIRROR_WORKFLOW_FILE)) {
            is Result.Success -> wf.data
            is Result.Error -> {
                _uiState.update { it.copy(error = text(R.string.vm_mirror_workflow_missing, wf.message)) }
                return null
            }
            else -> return null
        }
        github.enableWorkflow(username, repoName, workflowId)
        val previousRunId = when (val prior = github.listRecentRuns(username, repoName, 1, workflowId)) {
            is Result.Success -> prior.data.firstOrNull()?.id
            else -> null
        }
        val inputs = mapOf(
            "source_run_id" to artifact.runId.toString(),
            "artifact_names" to targetNames.joinToString("\n")
        )
        when (val dispatch = github.dispatchWorkflow(username, repoName, workflowId, inputs, ref)) {
            is Result.Error -> {
                _uiState.update { it.copy(error = text(R.string.vm_mirror_workflow_dispatch_failed, dispatch.message)) }
                return null
            }
            else -> {}
        }
        ensureArtifactDownloadActive(artifact.id)
        delay(5_000)
        val run = findMirrorWorkflowRun(username, repoName, workflowId, previousRunId, artifact.id) ?: run {
            _uiState.update { it.copy(error = text(R.string.vm_mirror_run_not_found)) }
            return null
        }
        val completed = waitForMirrorWorkflow(username, repoName, run.id, artifact.id) ?: return null
        if (completed.conclusion != "success") {
            _uiState.update { it.copy(error = text(R.string.vm_mirror_workflow_failed, completed.conclusion ?: "unknown")) }
            return null
        }
        markMirrorProgress(artifact.id, 50)
        val releaseAssetUrl = findMirrorReleaseAssetUrlWithRetry(username, repoName, artifact.runId, artifact.name) ?: run {
            _uiState.update { it.copy(error = text(R.string.vm_mirror_release_asset_missing, artifact.name)) }
            return null
        }
        preparedMirrorArtifacts[artifact.runId] = (preparedMirrorArtifacts[artifact.runId].orEmpty() + targetNames).toSet()
        return normalizeMirrorBaseUrl(mirrorBaseUrl) + releaseAssetUrl
    }

    private fun mirrorTargetArtifactNames(artifact: BuildArtifact): List<String> {
        val sameRunTargets = _uiState.value.artifacts
            .filter { it.runId == artifact.runId && !it.expired && DownloadUtils.shouldAutoDownload(it) }
            .map { it.name }
        return (sameRunTargets + artifact.name).distinct()
    }

    private suspend fun findMirrorWorkflowRun(
        owner: String,
        repoName: String,
        workflowId: Long,
        previousRunId: Long?,
        artifactId: Long,
    ): WorkflowRun? {
        repeat(6) { attempt ->
            ensureArtifactDownloadActive(artifactId)
            when (val runs = github.listRecentRuns(owner, repoName, 5, workflowId)) {
                is Result.Success -> {
                    val run = runs.data.firstOrNull { previousRunId == null || it.id > previousRunId }
                    if (run != null) return run
                }
                else -> {}
            }
            if (attempt < 5) {
                ensureArtifactDownloadActive(artifactId)
                delay(5_000)
            }
        }
        return null
    }

    private suspend fun waitForMirrorWorkflow(
        owner: String,
        repoName: String,
        runId: Long,
        artifactId: Long
    ): WorkflowRun? {
        repeat(MIRROR_WORKFLOW_MAX_POLLS) { attempt ->
            ensureArtifactDownloadActive(artifactId)
            when (val run = github.getWorkflowRun(owner, repoName, runId)) {
                is Result.Success -> {
                    val data = run.data
                    if (data.status == "completed") {
                        markMirrorProgress(artifactId, 50)
                        return data
                    }
                    val progress = when (val jobs = github.listRunJobs(owner, repoName, runId)) {
                        is Result.Success -> {
                            val stepProgress = BuildProgressUtils.from(data, jobs.data).percent
                            (stepProgress / 2).coerceIn(
                                if (data.status in setOf("queued", "waiting", "requested", "pending")) 0 else 1,
                                49
                            )
                        }
                        else -> if (data.status in setOf("queued", "waiting", "requested", "pending")) 0 else 1
                    }
                    markMirrorProgress(artifactId, progress)
                }
                is Result.Error -> {
                    _uiState.update { it.copy(error = text(R.string.vm_mirror_workflow_query_failed, run.message)) }
                    return null
                }
                else -> {}
            }
            if (attempt < MIRROR_WORKFLOW_MAX_POLLS - 1) {
                ensureArtifactDownloadActive(artifactId)
                delay(15_000)
            }
        }
        _uiState.update { it.copy(error = text(R.string.vm_mirror_workflow_timeout)) }
        return null
    }

    private fun markMirrorProgress(artifactId: Long, progress: Int) {
        updateWorkflowDownloadProgress(artifactId, progress)
    }

    private suspend fun findMirrorReleaseAssetUrl(
        owner: String,
        repoName: String,
        runId: Long,
        artifactName: String
    ): String? {
        val tag = mirrorReleaseTag(runId)
        return when (val release = github.getReleaseByTag(owner, repoName, tag)) {
            is Result.Success -> release.data?.assets
                ?.firstOrNull { it.name == "$artifactName.zip" }
                ?.browserDownloadUrl
            is Result.Error -> {
                _uiState.update { it.copy(error = text(R.string.vm_mirror_release_query_failed, release.message)) }
                null
            }
            else -> null
        }
    }

    private suspend fun findMirrorReleaseAssetUrlWithRetry(
        owner: String,
        repoName: String,
        runId: Long,
        artifactName: String
    ): String? {
        repeat(MIRROR_RELEASE_ASSET_MAX_POLLS) { attempt ->
            val url = findMirrorReleaseAssetUrl(owner, repoName, runId, artifactName)
            if (url != null) return url
            if (attempt < MIRROR_RELEASE_ASSET_MAX_POLLS - 1) delay(5_000)
        }
        return null
    }

    private suspend fun refreshArtifactsForRuns(
        owner: String,
        repoName: String,
        runs: List<WorkflowRun>,
        includeCompleted: Boolean = true,
        includeCompletedPureManagers: Boolean = false,
    ) {
        workflowArtifacts.refreshForRuns(
            owner = owner,
            repoName = repoName,
            runs = runs,
            includeCompleted = includeCompleted,
            includeCompletedPureManagers = includeCompletedPureManagers,
        )
    }

    private suspend fun maybeAutoDownloadRun(
        runId: Long,
        artifacts: List<BuildArtifact>,
        requestedByMonitor: Boolean
    ) {
        if (!requestedByMonitor || !_uiState.value.autoDownload) return
        if (prefs.pendingAutoDownloadRunId.first() != runId) return
        val run = _uiState.value.recentRuns.find { it.id == runId }
            ?: _uiState.value.sessionGhostFailedRuns[runId]
        if (run?.isFailedFlashRun() == true) return
        if (artifacts.isEmpty()) return

        val targets = artifacts
            .filter { !it.expired && DownloadUtils.shouldAutoDownload(it) }
            .filterNot { candidate ->
                _uiState.value.downloadedArtifacts.any { DownloadUtils.matchesDownloadedArtifact(it, candidate) }
            }

        if (targets.isEmpty()) {
            prefs.clearPendingAutoDownloadRunId()
            return
        }
        prefs.clearPendingAutoDownloadRunId()
        targets.forEach { startArtifactDownload(it, automatic = true) }
    }

    // ── Settings ──────────────────────────────────────────────────────────

    fun setAutoDownload(v: Boolean) = viewModelScope.launch {
        prefs.setAutoDownload(v)
        if (!v) prefs.clearPendingAutoDownloadRunId()
    }
    fun setNotifyBuild(v: Boolean) = viewModelScope.launch { prefs.setNotifyBuild(v) }
    fun setWorkflowForegroundRefreshEnabled(v: Boolean) = viewModelScope.launch {
        prefs.setWorkflowForegroundRefreshEnabled(v)
    }
    fun setWorkflowForegroundRefreshIntervalSec(seconds: Int) = viewModelScope.launch {
        prefs.setWorkflowForegroundRefreshIntervalSec(seconds)
    }
    fun setThemeMode(mode: String) = viewModelScope.launch { prefs.setThemeMode(mode) }
    fun setDynamicColorEnabled(
        v: Boolean,
        snapshotThemeColorArgb: Int? = null,
        snapshotAccentColorArgb: Int? = null
    ) = viewModelScope.launch {
        prefs.setDynamicColorEnabled(v, snapshotThemeColorArgb, snapshotAccentColorArgb)
    }
    fun setCustomThemeColors(themeColorArgb: Int, accentColorArgb: Int) = viewModelScope.launch {
        prefs.setCustomThemeColors(themeColorArgb, accentColorArgb)
    }
    /**
     * Persists the picked background. `content://` picker URIs are first copied into
     * app-private storage ([BackgroundImageStorage]) so cold starts decode a local file
     * instead of a (possibly cold) content provider — otherwise the wallpaper can arrive
     * late / the screen stays black after the app is killed and reopened. Runs in the
     * view model scope so an early navigation away from the settings screen cannot cancel
     * the copy. Falls back to the original URI when the copy fails.
     */
    fun setBackgroundImageUri(uri: String?) = viewModelScope.launch {
        val storedUri = if (uri != null && BackgroundImageStorage.needsCopy(uri)) {
            withContext(Dispatchers.IO) {
                BackgroundImageStorage.copyToInternalStorage(getApplication(), Uri.parse(uri))
            }?.toString() ?: uri
        } else {
            uri
        }
        prefs.setBackgroundImageUri(storedUri)
    }
    fun setBackgroundImageEnabled(v: Boolean) = viewModelScope.launch { prefs.setBackgroundImageEnabled(v) }
    /**
     * Switches the UI typeface between the built-in face and the device's own. The change is
     * persisted immediately; the theme recomposes from the preference flow.
     */
    fun setUiFontMode(mode: String) = viewModelScope.launch {
        prefs.setUiFont(
            mode = mode,
            // Re-selecting "custom" keeps the last picked file: the picker is only needed
            // for a new file, so a user can compare it against the other two faces freely.
            customFontName = if (mode == PreferencesRepository.UI_FONT_MODE_CUSTOM) {
                _uiState.value.uiCustomFontName
            } else null,
        )
    }

    /**
     * Copies [uri] into app-private storage and makes it the UI typeface. The theme reads
     * it on the next emission; on a failed or non-font pick nothing changes and the caller
     * is told.
     */
    fun setCustomFont(uri: Uri) = viewModelScope.launch {
        val stored = withContext(Dispatchers.IO) {
            CustomFontStorage.copyToInternalStorage(getApplication(), uri)
        }
        if (stored == null) {
            showSnackbar(text(R.string.settings_custom_font_invalid))
            return@launch
        }
        prefs.setUiFont(
            mode = PreferencesRepository.UI_FONT_MODE_CUSTOM,
            customFontPath = stored.path,
            customFontName = CustomFontStorage.displayName(uri),
        )
    }

    fun setUiSurfaceAlpha(alpha: Float) {
        val normalized = alpha.coerceIn(0f, 1f)
        uiSurfaceAlphaPreviewDirty = false
        _uiSurfaceAlphaPreview.value = normalized
        viewModelScope.launch { prefs.setUiSurfaceAlpha(normalized) }
    }

    /**
     * In-memory preview while the slider is being dragged. Persisted on drag end via
     * [setUiSurfaceAlpha]; no DataStore write happens per drag tick.
     */
    fun setUiSurfaceAlphaPreview(alpha: Float) {
        uiSurfaceAlphaPreviewDirty = true
        _uiSurfaceAlphaPreview.value = alpha.coerceIn(0f, 1f)
    }

    /**
     * Resets the drag-preview state so the in-memory alpha re-syncs from the persisted
     * value. Called when the settings page is disposed or the app is backgrounded: an
     * interrupted drag never fires Slider.onValueChangeFinished, which would otherwise
     * leave the preview stuck on an un-persisted value for the rest of the session.
     */
    fun syncUiSurfaceAlphaPreview() {
        uiSurfaceAlphaPreviewDirty = false
        viewModelScope.launch {
            val persisted = prefs.uiSurfaceAlpha.first()
            // Re-check: a new drag may have started while the read was in flight.
            if (!uiSurfaceAlphaPreviewDirty) {
                _uiSurfaceAlphaPreview.value = persisted
            }
        }
    }
    fun setBlurEnabled(v: Boolean) = viewModelScope.launch {
        prefs.setBlurEnabled(v)
    }
    fun setBlurBackgroundExpEnabled(v: Boolean) = viewModelScope.launch {
        prefs.setBlurBackgroundExpEnabled(v)
    }
    fun acceptTerms() = viewModelScope.launch { prefs.acceptCurrentTerms() }
    suspend fun loadFlashFilterJson(): String? = prefs.flashFilterJson.first()
    fun saveFlashFilterJson(json: String) = viewModelScope.launch { prefs.saveFlashFilterJson(json) }
    fun setDownloadDirectory(path: String) = viewModelScope.launch {
        prefs.setDownloadDirectory(path)
    }
    fun setDownloadMirrorBaseUrl(url: String) = viewModelScope.launch {
        prefs.setDownloadMirrorBaseUrl(url)
    }
    fun setDownloadThreadCount(value: Int) = viewModelScope.launch {
        prefs.setDownloadThreadCount(value)
    }
    fun setPredictiveBackEnabled(v: Boolean) = viewModelScope.launch { prefs.setPredictiveBackEnabled(v) }
    fun setPrebuiltGkiEnabled(v: Boolean) = viewModelScope.launch {
        if (!v) {
            artifactDownloadJobs.keys.filter { it < 0L }.forEach { key ->
                artifactDownloadJobs[key]?.cancel()
                artifactDownloadJobs.remove(key)
            }
        }
        _uiState.update {
            if (v) it.copy(prebuiltGkiEnabled = true) else it.copy(
                prebuiltGkiEnabled = false,
                prebuiltGkiReleases = emptyList(),
                isLoadingPrebuiltGkiReleases = false,
                prebuiltGkiAssetsByReleaseId = emptyMap(),
                loadingPrebuiltGkiAssetReleaseIds = emptySet(),
                downloadProgress = it.downloadProgress.filterKeys { key -> key >= 0L }
            ).withDownloadState()
        }
        prefs.setPrebuiltGkiEnabled(v)
    }
    fun setAppUpdateStability(value: String) = viewModelScope.launch {
        prefs.setAppUpdateStability(value)
    }
    fun setAppUpdateLine(value: String) = viewModelScope.launch {
        prefs.setAppUpdateLine(value)
    }

    fun checkAppUpdate() {
        if (_uiState.value.appUpdateChecking) return
        viewModelScope.launch {
            val stability = normalizeAppUpdateStability(_uiState.value.appUpdateStability)
            val line = normalizeAppUpdateLine(_uiState.value.appUpdateLine)
            _uiState.update {
                it.copy(
                    appUpdateChecking = true,
                    appUpdateError = null
                )
            }

            when (val result = github.fetchAppUpdateMetadata()) {
                is Result.Success -> {
                    val remote = result.data.entryFor(stability, line)
                    if (remote == null) {
                        val message = text(R.string.vm_app_update_channel_missing)
                        _uiState.update {
                            it.copy(
                                appUpdateChecking = false,
                                appUpdateInfo = null,
                                appUpdateError = message
                            )
                        }
                        showSnackbar(message, longDuration = true)
                        return@launch
                    }

                    val info = AppUpdateCheckResult(
                        stability = stability,
                        line = line,
                        currentVersionName = BuildConfig.APP_VERSION_NAME,
                        currentVersionCode = BuildConfig.APP_VERSION_CODE,
                        currentBuildTimestampEpochMillis = BuildConfig.APP_BUILD_TIMESTAMP_EPOCH_MILLIS,
                        remote = remote,
                        hasUpdate = shouldOfferAppUpdate(
                            remote = remote,
                            currentVersionCode = BuildConfig.APP_VERSION_CODE,
                            currentBuildTimestampEpochMillis = BuildConfig.APP_BUILD_TIMESTAMP_EPOCH_MILLIS
                        )
                    )
                    _uiState.update {
                        it.copy(
                            appUpdateChecking = false,
                            appUpdateInfo = info,
                            appUpdateError = null
                        )
                    }
                    showSnackbar(
                        if (info.hasUpdate) {
                            text(R.string.vm_app_update_available, remote.versionName)
                        } else {
                            text(R.string.vm_app_update_latest)
                        }
                    )
                }
                is Result.Error -> {
                    val message = text(R.string.vm_app_update_check_failed, result.message)
                    _uiState.update {
                        it.copy(
                            appUpdateChecking = false,
                            appUpdateInfo = null,
                            appUpdateError = message
                        )
                    }
                    showSnackbar(message, longDuration = true)
                }
                Result.Loading -> Unit
            }
        }
    }

    fun downloadAndInstallAppUpdate() {
        if (appUpdateDownloadJob != null || _uiState.value.appUpdateDownloading) return
        val info = _uiState.value.appUpdateInfo?.takeIf { it.hasUpdate } ?: return
        val downloadUrl = info.remote.downloadUrl.trim()
        if (downloadUrl.isBlank()) {
            val message = text(R.string.vm_app_update_download_url_missing)
            _uiState.update { it.copy(appUpdateError = message) }
            showSnackbar(message, longDuration = true)
            return
        }
        appUpdateDownloadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    appUpdateDownloading = true,
                    appUpdateDownloadProgress = 0,
                    appUpdateError = null,
                    appUpdatePendingInstallPath = null
                )
            }
            try {
                val token = prefs.accessToken.first()
                val result = DownloadUtils.downloadAppUpdatePackage(
                    getApplication(),
                    token = token,
                    url = downloadUrl,
                    preferredLine = info.line,
                    downloadThreadCount = _uiState.value.downloadThreadCount
                ) { progress ->
                    _uiState.update { state ->
                        state.copy(appUpdateDownloading = true, appUpdateDownloadProgress = progress)
                    }
                }
                if (result.apkFile != null) {
                    _uiState.update {
                        it.copy(
                            appUpdateDownloading = false,
                            appUpdateDownloadProgress = 100,
                            appUpdatePendingInstallPath = result.apkFile.absolutePath,
                            appUpdateError = null
                        )
                    }
                    showSnackbar(text(R.string.vm_app_update_download_ready, result.apkFile.name))
                } else {
                    val message = text(
                        R.string.vm_app_update_download_failed,
                        result.errorMessage ?: text(R.string.download_unknown_error)
                    )
                    _uiState.update {
                        it.copy(
                            appUpdateDownloading = false,
                            appUpdateDownloadProgress = 0,
                            appUpdatePendingInstallPath = null,
                            appUpdateError = message
                        )
                    }
                    showSnackbar(message, longDuration = true)
                }
            } finally {
                appUpdateDownloadJob = null
            }
        }
    }

    fun consumeAppUpdatePendingInstallPath() {
        _uiState.update { it.copy(appUpdatePendingInstallPath = null) }
    }

    fun refreshSusfsState(force: Boolean = false) {
        if (!force && _uiState.value.susfsLoading) return
        viewModelScope.launch {
            val rootGranted = _uiState.value.rootGranted
            _uiState.update { it.copy(susfsLoading = true, susfsError = null) }
            if (!rootGranted) {
                _uiState.update {
                    it.copy(
                        susfsRuntimeStatus = null,
                        susfsConfig = defaultSusfsConfig(),
                        susfsLoading = false,
                        susfsError = null,
                        susfsLastApplyOutput = emptyList(),
                    )
                }
                return@launch
            }
            val loaded = runCatching {
                withContext(Dispatchers.IO) {
                    RootUtils.readSusfsRuntimeStatus() to normalizeSusfsConfig(RootUtils.readSusfsConfig())
                }
            }.getOrElse { error ->
                null to defaultSusfsConfig().also {
                    _uiState.update {
                        it.copy(
                            susfsLoading = false,
                            susfsError = error.message ?: text(R.string.susfs_load_failed),
                        )
                    }
                }
            }
            val status = loaded.first
            if (status == null) return@launch
            _uiState.update {
                it.copy(
                    susfsRuntimeStatus = status,
                    susfsConfig = loaded.second,
                    susfsLoading = false,
                    susfsError = when {
                        status.available -> null
                        status.diagnostics.isNotEmpty() -> status.diagnostics.joinToString("\n")
                        else -> text(R.string.susfs_unavailable)
                    },
                )
            }
        }
    }

    fun applySusfsConfig(config: SusfsConfig) {
        if (_uiState.value.susfsSaving) return
        viewModelScope.launch {
            _uiState.update { it.copy(susfsSaving = true, susfsError = null, susfsLastApplyOutput = emptyList()) }
            val result = withContext(Dispatchers.IO) {
                RootUtils.applySusfsConfig(normalizeSusfsConfig(config))
            }
            _uiState.update {
                it.copy(
                    susfsSaving = false,
                    susfsLastApplyOutput = result.output,
                    susfsError = if (result.success) null else {
                        result.output.lastOrNull { line -> line.isNotBlank() } ?: text(R.string.susfs_apply_failed)
                    },
                )
            }
            refreshSusfsState(force = true)
        }
    }

    fun resetSusfsConfig() {
        if (_uiState.value.susfsSaving) return
        viewModelScope.launch {
            _uiState.update { it.copy(susfsSaving = true, susfsError = null, susfsLastApplyOutput = emptyList()) }
            val result = withContext(Dispatchers.IO) {
                RootUtils.resetSusfsConfig()
            }
            _uiState.update {
                it.copy(
                    susfsSaving = false,
                    susfsLastApplyOutput = result.output,
                    susfsError = if (result.success) null else {
                        result.output.lastOrNull { line -> line.isNotBlank() } ?: text(R.string.susfs_reset_failed)
                    },
                )
            }
            refreshSusfsState(force = true)
        }
    }

    fun refreshManagerSettings(force: Boolean = false) {
        if (!force && _uiState.value.managerSettingsLoading) return
        viewModelScope.launch {
            val rootGranted = _uiState.value.rootGranted
            _uiState.update { it.copy(managerSettingsLoading = true, managerSettingsError = null) }
            val access = withContext(Dispatchers.IO) { resolveManagerAccess(rootGranted) }
            if (access.kind == RootUtils.ManagerAccessKind.NO_ROOT) {
                _uiState.update {
                    it.copy(
                        managerAccessState = access.toUiState(),
                        managerAccessError = managerAccessErrorMessage(access, rootGranted),
                        hasNativeManagerPermission = false,
                        managerSettingsBackend = null,
                        managerSettingsTitle = "",
                        managerSettingsItems = emptyList(),
                        managerSettingsLoading = false,
                        managerSettingsError = null,
                        managerSettingActionId = null
                    )
                }
                return@launch
            }
            val loaded = runCatching {
                withContext(Dispatchers.IO) {
                    loadManagerSettings(access = access, rootGranted = rootGranted)
                }
            }.getOrElse { error ->
                ManagerSettingsLoad(
                    error = error.message?.takeIf { it.isNotBlank() } ?: text(R.string.settings_manager_load_failed)
                )
            }
            val accessError = managerAccessErrorMessage(access, rootGranted)
            _uiState.update {
                it.copy(
                    managerAccessState = access.toUiState(),
                    managerAccessError = if (access.hasNativeManagerPermission || loaded.items.isNotEmpty()) null else accessError,
                    hasNativeManagerPermission = access.hasNativeManagerPermission,
                    managerSettingsBackend = loaded.backend?.trim()?.ifBlank { null },
                    managerSettingsTitle = loaded.title.trim(),
                    managerSettingsItems = sanitizeManagerSettingItems(loaded.items),
                    managerSettingsLoading = false,
                    managerSettingsError = loaded.error ?: if (!access.hasNativeManagerPermission && loaded.items.isEmpty()) accessError else null,
                    managerSettingActionId = null
                )
            }
        }
    }

    fun setManagerSettingChecked(settingId: String, checked: Boolean) {
        if (_uiState.value.managerSettingActionId != null) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(managerSettingActionId = settingId, managerSettingsError = null)
            }
            val rootGranted = _uiState.value.rootGranted
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val access = resolveManagerAccess(rootGranted)
                    if (!access.hasNativeManagerPermission) {
                        return@withContext RootUtils.ShellResult(false, listOf(managerAccessErrorMessage(access, rootGranted)))
                    }
                    when (settingId) {
                        MANAGER_SETTING_KERNEL_UMOUNT -> RootUtils.setKsuFeatureEnabled("kernel_umount", checked)
                        MANAGER_SETTING_SULOG -> RootUtils.setKsuFeatureEnabled("sulog", checked)
                        MANAGER_SETTING_ADB_ROOT -> RootUtils.setKsuFeatureEnabled("adb_root", checked)
                        MANAGER_SETTING_SELINUX_HIDE -> RootUtils.setKsuFeatureEnabled("selinux_hide", checked)
                        MANAGER_SETTING_WEBVIEW_DEBUG -> {
                            prefs.setWebViewDebugEnabled(checked)
                            RootUtils.ShellResult(true, emptyList())
                        }
                        MANAGER_SETTING_DEFAULT_UMOUNT -> {
                            val ok = RootUtils.setDefaultUmountModules(checked)
                            RootUtils.ShellResult(ok, if (ok) emptyList() else listOf(text(R.string.vm_save_failed)))
                        }
                        else -> RootUtils.ShellResult(false, listOf(text(R.string.vm_unsupported_setting)))
                    }
                }
            }.getOrElse { error ->
                RootUtils.ShellResult(false, listOf(error.message ?: text(R.string.vm_operation_failed)))
            }
            if (result.success) {
                refreshManagerSettings(force = true)
            } else {
                _uiState.update {
                    it.copy(
                        managerSettingActionId = null,
                        managerSettingsError = result.output.lastOrNull()?.takeIf { line -> line.isNotBlank() }
                            ?: text(R.string.settings_operation_incomplete)
                    )
                }
            }
        }
    }

    fun setManagerSettingMode(settingId: String, selectedIndex: Int) {
        if (_uiState.value.managerSettingActionId != null) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(managerSettingActionId = settingId, managerSettingsError = null)
            }
            val rootGranted = _uiState.value.rootGranted
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val access = resolveManagerAccess(rootGranted)
                    if (!access.hasNativeManagerPermission) {
                        return@withContext RootUtils.ShellResult(false, listOf(managerAccessErrorMessage(access, rootGranted)))
                    }
                    when (settingId) {
                        MANAGER_SETTING_SU_COMPAT -> RootUtils.setSuCompatMode(selectedIndex.coerceIn(0, 2))
                        else -> RootUtils.ShellResult(false, listOf(text(R.string.vm_unsupported_setting)))
                    }
                }
            }.getOrElse { error ->
                RootUtils.ShellResult(false, listOf(error.message ?: text(R.string.vm_operation_failed)))
            }
            if (result.success) {
                refreshManagerSettings(force = true)
            } else {
                _uiState.update {
                    it.copy(
                        managerSettingActionId = null,
                        managerSettingsError = result.output.lastOrNull()?.takeIf { line -> line.isNotBlank() }
                            ?: text(R.string.settings_operation_incomplete)
                    )
                }
            }
        }
    }

    fun refreshKernelCapabilities(force: Boolean = false) {
        if (!force && _uiState.value.kernelCapabilitiesLoading) return
        viewModelScope.launch {
            val rootGranted = _uiState.value.rootGranted
            _uiState.update { it.copy(kernelCapabilitiesLoading = true, kernelCapabilitiesError = null) }
            val access = withContext(Dispatchers.IO) { resolveManagerAccess(rootGranted) }
            if (access.kind == RootUtils.ManagerAccessKind.NO_ROOT) {
                val message = managerAccessErrorMessage(access, rootGranted)
                _uiState.update {
                    it.copy(
                        managerAccessState = access.toUiState(),
                        managerAccessError = message,
                        hasNativeManagerPermission = false,
                        kernelTcpCongestionControl = null,
                        kernelCapabilitiesLoading = false,
                        kernelCapabilitiesError = message,
                        kernelCapabilityActionId = null
                    )
                }
                return@launch
            }
            val tcp = withContext(Dispatchers.IO) { RootUtils.readTcpCongestionControl() }
            _uiState.update {
                it.copy(
                    managerAccessState = access.toUiState(),
                    managerAccessError = null,
                    hasNativeManagerPermission = access.hasNativeManagerPermission,
                    kernelTcpCongestionControl = tcp,
                    kernelCapabilitiesLoading = false,
                    kernelCapabilitiesError = if (tcp?.available == true) {
                        null
                    } else {
                        text(R.string.settings_kernel_capabilities_unavailable)
                    },
                    kernelCapabilityActionId = null
                )
            }
        }
    }

    fun setTcpCongestionControlAlgorithm(algorithm: String) {
        val clean = algorithm.trim()
        if (clean.isBlank() || _uiState.value.kernelCapabilityActionId != null) return
        viewModelScope.launch {
            val actionId = "$KERNEL_CAPABILITY_TCP_CONGESTION:$clean"
            _uiState.update {
                it.copy(kernelCapabilityActionId = actionId, kernelCapabilitiesError = null)
            }
            val rootGranted = _uiState.value.rootGranted
            val result = withContext(Dispatchers.IO) {
                val access = resolveManagerAccess(rootGranted)
                if (access.kind == RootUtils.ManagerAccessKind.NO_ROOT) {
                    RootUtils.ShellResult(false, listOf(managerAccessErrorMessage(access, rootGranted)))
                } else {
                    RootUtils.setTcpCongestionControl(clean)
                }
            }
            if (result.success) {
                refreshKernelCapabilities(force = true)
            } else {
                _uiState.update {
                    it.copy(
                        kernelCapabilityActionId = null,
                        kernelCapabilitiesError = result.output.lastOrNull()?.takeIf { line -> line.isNotBlank() }
                            ?: text(R.string.settings_tcp_congestion_change_failed)
                    )
                }
            }
        }
    }

    fun refreshManagerTools(force: Boolean = false) {
        if (!force && _uiState.value.managerToolsLoading) return
        viewModelScope.launch {
            val rootGranted = _uiState.value.rootGranted
            _uiState.update { it.copy(managerToolsLoading = true, managerToolsError = null) }
            val access = withContext(Dispatchers.IO) { resolveManagerAccess(rootGranted) }
            if (!access.hasNativeManagerPermission) {
                _uiState.update {
                    it.copy(
                        managerAccessState = access.toUiState(),
                        managerAccessError = managerAccessErrorMessage(access, rootGranted),
                        hasNativeManagerPermission = false,
                        managerToolsLoading = false,
                        managerToolsError = managerAccessErrorMessage(access, rootGranted),
                        managerToolActionId = null
                    )
                }
                return@launch
            }
            val modeResult = withContext(Dispatchers.IO) { RootUtils.readSelinuxMode() }
            val pathsResult = withContext(Dispatchers.IO) { RootUtils.listUmountPaths() }
            val mode = modeResult.output.lastOrNull { it.isNotBlank() }?.trim().orEmpty()
            _uiState.update {
                it.copy(
                    managerAccessState = access.toUiState(),
                    managerAccessError = null,
                    hasNativeManagerPermission = true,
                    managerToolsLoading = false,
                    selinuxModeText = mode.ifBlank { text(R.string.settings_unknown) },
                    selinuxEnforcing = mode.equals("Enforcing", ignoreCase = true),
                    umountPaths = if (pathsResult.success) {
                        pathsResult.output.map { line -> line.trim() }.filter { line -> line.isNotBlank() }
                    } else {
                        emptyList()
                    },
                    managerToolsError = when {
                        modeResult.success -> null
                        else -> modeResult.output.lastOrNull() ?: text(R.string.vm_tool_status_read_failed)
                    },
                    managerToolActionId = null
                )
            }
        }
    }

    fun setSelinuxEnforcing(enforcing: Boolean) {
        if (_uiState.value.managerToolActionId != null) return
        viewModelScope.launch {
            _uiState.update { it.copy(managerToolActionId = MANAGER_TOOL_SELINUX_MODE, managerToolsError = null) }
            val rootGranted = _uiState.value.rootGranted
            val result = withContext(Dispatchers.IO) {
                val access = resolveManagerAccess(rootGranted)
                if (!access.hasNativeManagerPermission) {
                    RootUtils.ShellResult(false, listOf(managerAccessErrorMessage(access, rootGranted)))
                } else {
                    RootUtils.setSelinuxEnforcing(enforcing)
                }
            }
            if (result.success) {
                refreshManagerTools(force = true)
            } else {
                _uiState.update {
                    it.copy(
                        managerToolActionId = null,
                        managerToolsError = result.output.lastOrNull()?.takeIf { line -> line.isNotBlank() }
                            ?: text(R.string.vm_selinux_toggle_failed)
                    )
                }
            }
        }
    }

    fun backupRootGrantAllowlist(uri: Uri) {
        if (_uiState.value.managerToolActionId != null) return
        viewModelScope.launch {
            _uiState.update { it.copy(managerToolActionId = MANAGER_TOOL_BACKUP_ALLOWLIST, managerToolsError = null) }
            val rootGranted = _uiState.value.rootGranted
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val access = resolveManagerAccess(rootGranted)
                    if (!access.hasNativeManagerPermission) {
                        error(managerAccessErrorMessage(access, rootGranted))
                    }
                    val profiles = RootUtils.listRootGrantApps(getApplication())
                        .filter { app -> app.profile.allowSu || !app.profile.rootUseDefault }
                        .map { app -> app.profile }
                    getApplication<Application>().contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(gson.toJson(profiles).toByteArray(StandardCharsets.UTF_8))
                    } ?: error(text(R.string.vm_export_open_failed))
                    RootUtils.ShellResult(true, listOf(text(R.string.vm_allowlist_exported, profiles.size)))
                }.getOrElse { error ->
                    RootUtils.ShellResult(false, listOf(error.message ?: text(R.string.vm_export_failed)))
                }
            }
            _uiState.update {
                it.copy(
                    managerToolActionId = null,
                    managerToolsError = if (result.success) null else result.output.lastOrNull() ?: text(R.string.vm_export_failed)
                )
            }
        }
    }

    fun restoreRootGrantAllowlist(uri: Uri) {
        if (_uiState.value.managerToolActionId != null) return
        viewModelScope.launch {
            _uiState.update { it.copy(managerToolActionId = MANAGER_TOOL_RESTORE_ALLOWLIST, managerToolsError = null) }
            val rootGranted = _uiState.value.rootGranted
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val access = resolveManagerAccess(rootGranted)
                    if (!access.hasNativeManagerPermission) {
                        error(managerAccessErrorMessage(access, rootGranted))
                    }
                    val json = getApplication<Application>().contentResolver.openInputStream(uri)?.use { stream ->
                        stream.readBytes().toString(StandardCharsets.UTF_8)
                    } ?: error(text(R.string.vm_backup_read_failed))
                    val type = object : TypeToken<List<RootGrantProfile>>() {}.type
                    val profiles: List<RootGrantProfile> = gson.fromJson(json, type) ?: emptyList()
                    var restored = 0
                    profiles.forEach { profile ->
                        if (profile.name.isNotBlank() && RootUtils.setRootGrantProfile(profile)) restored++
                    }
                    if (restored == profiles.size) {
                        RootUtils.ShellResult(true, listOf(text(R.string.vm_allowlist_restored, restored)))
                    } else {
                        RootUtils.ShellResult(false, listOf(text(R.string.vm_allowlist_restored_partial, restored, profiles.size)))
                    }
                }.getOrElse { error ->
                    RootUtils.ShellResult(false, listOf(error.message ?: text(R.string.vm_restore_failed)))
                }
            }
            _uiState.update {
                it.copy(
                    managerToolActionId = null,
                    managerToolsError = if (result.success) null else result.output.lastOrNull() ?: text(R.string.vm_restore_failed)
                )
            }
            if (result.success) refreshRootGrantApps(force = true)
        }
    }

    fun refreshAppProfileTemplates() {
        if (_uiState.value.appProfileTemplatesLoading) return
        viewModelScope.launch {
            val rootGranted = _uiState.value.rootGranted
            _uiState.update { it.copy(appProfileTemplatesLoading = true, appProfileTemplatesError = null) }
            val access = withContext(Dispatchers.IO) { resolveManagerAccess(rootGranted) }
            if (!access.hasNativeManagerPermission) {
                _uiState.update {
                    it.copy(
                        managerAccessState = access.toUiState(),
                        managerAccessError = managerAccessErrorMessage(access, rootGranted),
                        hasNativeManagerPermission = false,
                        appProfileTemplates = emptyList(),
                        selectedAppProfileTemplateId = null,
                        selectedAppProfileTemplateContent = "",
                        appProfileTemplatesLoading = false,
                        appProfileTemplatesError = managerAccessErrorMessage(access, rootGranted)
                    )
                }
                return@launch
            }
            val result = withContext(Dispatchers.IO) {
                RootUtils.listAppProfileTemplates()
            }
            _uiState.update {
                if (result.success) {
                    it.copy(
                        managerAccessState = access.toUiState(),
                        managerAccessError = null,
                        hasNativeManagerPermission = true,
                        appProfileTemplates = result.output
                            .map { id -> id.trim() }
                            .filter { id -> id.isNotBlank() }
                            .distinct()
                            .sorted()
                            .map { id -> AppProfileTemplateItem(id = id) },
                        appProfileTemplatesLoading = false,
                        appProfileTemplatesError = null
                    )
                } else {
                    it.copy(
                        managerAccessState = access.toUiState(),
                        managerAccessError = null,
                        hasNativeManagerPermission = true,
                        appProfileTemplatesLoading = false,
                        appProfileTemplatesError = result.output.lastOrNull() ?: text(R.string.settings_manager_load_failed)
                    )
                }
            }
        }
    }

    fun selectAppProfileTemplate(id: String?) {
        val cleanId = id?.trim().orEmpty()
        if (cleanId.isBlank()) {
            _uiState.update {
                it.copy(
                    selectedAppProfileTemplateId = null,
                    selectedAppProfileTemplateContent = "",
                    appProfileTemplatesError = null
                )
            }
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    selectedAppProfileTemplateId = cleanId,
                    selectedAppProfileTemplateContent = "",
                    appProfileTemplatesError = null
                )
            }
            val rootGranted = _uiState.value.rootGranted
            val result = withContext(Dispatchers.IO) {
                val access = resolveManagerAccess(rootGranted)
                if (!access.hasNativeManagerPermission) {
                    RootUtils.ShellResult(false, listOf(managerAccessErrorMessage(access, rootGranted)))
                } else {
                    RootUtils.readAppProfileTemplate(cleanId)
                }
            }
            _uiState.update {
                if (result.success) {
                    it.copy(
                        selectedAppProfileTemplateContent = result.output.joinToString("\n"),
                        appProfileTemplatesError = null
                    )
                } else {
                    it.copy(appProfileTemplatesError = result.output.lastOrNull() ?: text(R.string.vm_template_read_failed))
                }
            }
        }
    }

    fun saveAppProfileTemplate(id: String, content: String) {
        val cleanId = id.trim()
        if (cleanId.isBlank()) {
            _uiState.update { it.copy(appProfileTemplatesError = text(R.string.vm_template_name_empty)) }
            return
        }
        if (_uiState.value.appProfileTemplateSaving) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(appProfileTemplateSaving = true, appProfileTemplatesError = null)
            }
            val rootGranted = _uiState.value.rootGranted
            val result = withContext(Dispatchers.IO) {
                val access = resolveManagerAccess(rootGranted)
                if (!access.hasNativeManagerPermission) {
                    RootUtils.ShellResult(false, listOf(managerAccessErrorMessage(access, rootGranted)))
                } else {
                    RootUtils.writeAppProfileTemplate(cleanId, content)
                }
            }
            _uiState.update {
                it.copy(
                    appProfileTemplateSaving = false,
                    selectedAppProfileTemplateId = if (result.success) cleanId else it.selectedAppProfileTemplateId,
                    selectedAppProfileTemplateContent = if (result.success) content else it.selectedAppProfileTemplateContent,
                    appProfileTemplatesError = if (result.success) null else result.output.lastOrNull() ?: text(R.string.vm_template_save_failed)
                )
            }
            if (result.success) refreshAppProfileTemplates()
        }
    }

    fun deleteAppProfileTemplate(id: String) {
        val cleanId = id.trim()
        if (cleanId.isBlank() || _uiState.value.appProfileTemplateSaving) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(appProfileTemplateSaving = true, appProfileTemplatesError = null)
            }
            val rootGranted = _uiState.value.rootGranted
            val result = withContext(Dispatchers.IO) {
                val access = resolveManagerAccess(rootGranted)
                if (!access.hasNativeManagerPermission) {
                    RootUtils.ShellResult(false, listOf(managerAccessErrorMessage(access, rootGranted)))
                } else {
                    RootUtils.deleteAppProfileTemplate(cleanId)
                }
            }
            _uiState.update {
                it.copy(
                    appProfileTemplateSaving = false,
                    selectedAppProfileTemplateId = if (result.success) null else it.selectedAppProfileTemplateId,
                    selectedAppProfileTemplateContent = if (result.success) "" else it.selectedAppProfileTemplateContent,
                    appProfileTemplatesError = if (result.success) null else result.output.lastOrNull() ?: text(R.string.vm_template_delete_failed)
                )
            }
            if (result.success) refreshAppProfileTemplates()
        }
    }

    private fun loadManagerSettings(
        access: RootUtils.ManagerAccessInfo,
        rootGranted: Boolean
    ): ManagerSettingsLoad =
        runCatching {
            val kernelCapabilitiesItem = if (rootGranted || access.hasNativeManagerPermission) {
                buildKernelCapabilitiesManagerSetting()
            } else {
                null
            }
            val susfsItem = if (rootGranted) {
                buildSusfsManagerSetting(RootUtils.readSusfsRuntimeStatus())
            } else {
                null
            }

            if (!access.hasNativeManagerPermission || !RootUtils.isNativeManagerActive()) {
                val items = listOfNotNull(kernelCapabilitiesItem, susfsItem)
                if (items.isEmpty()) {
                    ManagerSettingsLoad()
                } else {
                    val manager = access.runtime?.normalizedForManagerSettings()
                    ManagerSettingsLoad(
                        backend = manager?.backend?.takeIf { it.isNotBlank() } ?: "kernel",
                        title = manager?.let { managerSettingsTitle(it) } ?: text(R.string.settings_kernel_capabilities),
                        items = items
                    )
                }
            } else {
                val snapshot = RootUtils.readManagerRuntimeSnapshot()
                val manager = snapshot.manager.normalizedForManagerSettings()
                val base = if (!manager.active) {
                    ManagerSettingsLoad()
                } else {
                    when {
                    manager.isBakaSu() -> ManagerSettingsLoad(
                        backend = "bakasu",
                        title = "BakaSU",
                        items = buildBakaSuSettings()
                    )
                    manager.isSukiSu() -> ManagerSettingsLoad(
                        backend = "sukisu",
                        title = "SukiSU",
                        items = buildSukiSuSettings()
                    )
                    manager.isOfficialKernelSu() -> ManagerSettingsLoad(
                        backend = "kernelsu",
                        title = "KernelSU",
                        items = buildOfficialKernelSuSettings()
                    )
                    else -> ManagerSettingsLoad(
                        backend = manager.backend.takeIf { it.isNotBlank() },
                        title = managerSettingsTitle(manager),
                        error = buildUnknownManagerSettingsError(manager)
                    )
                }
                }
                base.copy(
                    items = mergeManagerNavigationItems(
                        baseItems = base.items,
                        kernelCapabilitiesItem = kernelCapabilitiesItem,
                        susfsItem = susfsItem
                    )
                )
            }
        }.getOrElse { error ->
            ManagerSettingsLoad(
                error = error.message?.takeIf { it.isNotBlank() } ?: text(R.string.settings_manager_load_failed)
            )
        }

    private fun buildKernelCapabilitiesManagerSetting(): ManagerSettingItem? {
        val tcp = RootUtils.readTcpCongestionControl()
            ?.takeIf { RootUtils.hasManageableTcpCongestionControl(it) }
            ?: return null
        val current = tcp.currentAlgorithm.ifBlank { text(R.string.settings_unknown) }
        return ManagerSettingItem(
            id = MANAGER_SETTING_KERNEL_CAPABILITIES,
            title = text(R.string.settings_kernel_capabilities),
            subtitle = text(R.string.settings_kernel_capabilities_summary, current, tcp.availableAlgorithms.size),
            kind = ManagerSettingKind.NAVIGATION
        )
    }

    private fun mergeManagerNavigationItems(
        baseItems: List<ManagerSettingItem>,
        kernelCapabilitiesItem: ManagerSettingItem?,
        susfsItem: ManagerSettingItem?
    ): List<ManagerSettingItem> {
        val extraItems = listOfNotNull(kernelCapabilitiesItem, susfsItem)
        if (extraItems.isEmpty()) return baseItems
        val insertIndex = baseItems.indexOfFirst { it.kind != ManagerSettingKind.NAVIGATION }
            .takeIf { it >= 0 }
            ?: baseItems.size
        return baseItems.take(insertIndex) + extraItems + baseItems.drop(insertIndex)
    }

    private fun buildSusfsManagerSetting(status: SusfsRuntimeStatus): ManagerSettingItem? {
        if (!status.available) return null
        val subtitle = text(
            R.string.settings_susfs_control_summary,
            status.kernelVersion.ifBlank { text(R.string.settings_unknown) },
            status.bundledBinaryVersion.ifBlank { BUNDLED_SUSFS_VERSION }
        )
        return ManagerSettingItem(
            id = MANAGER_SETTING_SUSFS,
            title = text(R.string.settings_susfs_control),
            subtitle = subtitle,
            kind = ManagerSettingKind.NAVIGATION
        )
    }

    private fun buildBakaSuSettings(): List<ManagerSettingItem> {
        val suCompat = RootUtils.readKsuFeature("su_compat")
        val kernelUmount = RootUtils.readKsuFeature("kernel_umount")
        val kpmAvailable = RootUtils.isKpmAvailable()
        val sulog = RootUtils.readKsuFeature("sulog")
        val adbRoot = RootUtils.readKsuFeature("adb_root")
        val selinuxHide = RootUtils.readKsuFeature("selinux_hide")
        val nativeProfileAvailable = RootUtils.isNativeManagerActive()
        val suCurrentEnabled = suCompat.value != 0L
        val suCompatMode = when {
            suCompat.configValue == 0L -> 2
            !suCurrentEnabled -> 1
            else -> 0
        }
        return buildList {
            add(
                ManagerSettingItem(
                    id = MANAGER_SETTING_APP_PROFILE_TEMPLATES,
                    title = text(R.string.settings_app_profile_templates),
                    subtitle = text(R.string.settings_app_profile_templates_desc),
                    kind = ManagerSettingKind.NAVIGATION
                )
            )
            add(
                ManagerSettingItem(
                    id = MANAGER_SETTING_SU_COMPAT,
                    title = text(R.string.vm_setting_su_compat_title),
                    subtitle = featureSubtitle(suCompat, text(R.string.vm_setting_su_compat_desc), "BakaSU"),
                    kind = ManagerSettingKind.MODE,
                    selectedIndex = suCompatMode,
                    options = managerSuCompatOptions(),
                    enabled = suCompat.support == RootUtils.KsuFeatureSupport.SUPPORTED,
                    status = suCompat.toManagerSettingStatus()
                )
            )
            add(
                ManagerSettingItem(
                    id = MANAGER_SETTING_KERNEL_UMOUNT,
                    title = text(R.string.vm_setting_kernel_umount_title),
                    subtitle = featureSubtitle(kernelUmount, text(R.string.vm_setting_kernel_umount_desc), "BakaSU"),
                    checked = kernelUmount.value != 0L,
                    enabled = kernelUmount.support == RootUtils.KsuFeatureSupport.SUPPORTED,
                    status = kernelUmount.toManagerSettingStatus()
                )
            )
            if (kpmAvailable) {
                add(
                    ManagerSettingItem(
                        id = MANAGER_SETTING_KPM,
                        title = "KPM",
                        subtitle = text(R.string.vm_setting_kpm_desc),
                        kind = ManagerSettingKind.NAVIGATION
                    )
                )
            }
            if (selinuxHide.support == RootUtils.KsuFeatureSupport.SUPPORTED) {
                add(
                    ManagerSettingItem(
                        id = MANAGER_SETTING_SELINUX_HIDE,
                        title = text(R.string.vm_setting_selinux_hide_title),
                        subtitle = featureSubtitle(selinuxHide, text(R.string.vm_setting_selinux_hide_desc), "BakaSU"),
                        checked = selinuxHide.value != 0L,
                        enabled = true,
                        status = selinuxHide.toManagerSettingStatus()
                    )
                )
            }
            if (Build.VERSION.SDK_INT > Build.VERSION_CODES.Q) {
                add(
                    ManagerSettingItem(
                        id = MANAGER_SETTING_ADB_ROOT,
                        title = "ADB Root",
                        subtitle = featureSubtitle(adbRoot, text(R.string.vm_setting_adb_root_desc), "BakaSU"),
                        checked = (adbRoot.configValue ?: adbRoot.value ?: 0L) != 0L,
                        enabled = adbRoot.support == RootUtils.KsuFeatureSupport.SUPPORTED,
                        status = adbRoot.toManagerSettingStatus()
                    )
                )
            }
            add(
                ManagerSettingItem(
                    id = MANAGER_SETTING_SULOG,
                    title = text(R.string.vm_setting_sulog_title),
                    subtitle = featureSubtitle(sulog, text(R.string.vm_setting_sulog_desc), "BakaSU"),
                    checked = sulog.value != 0L,
                    enabled = sulog.support == RootUtils.KsuFeatureSupport.SUPPORTED,
                    status = sulog.toManagerSettingStatus()
                )
            )
            add(
                ManagerSettingItem(
                    id = MANAGER_SETTING_DEFAULT_UMOUNT,
                    title = text(R.string.vm_setting_default_umount_title),
                    subtitle = if (nativeProfileAvailable) {
                        text(R.string.vm_setting_default_umount_desc)
                    } else {
                        text(R.string.vm_setting_native_manager_required)
                    },
                    checked = nativeProfileAvailable && RootUtils.isDefaultUmountModules(),
                    enabled = nativeProfileAvailable
                )
            )
        }
    }

    private fun buildOfficialKernelSuSettings(): List<ManagerSettingItem> =
        buildKernelSuFamilySettings(
            backendTitle = "KernelSU",
            includeTools = false,
            includeKpm = true,
            includeSelinuxHide = true,
            includeSulog = true,
            includeAdbRoot = true,
            includeWebViewDebug = false,
            kernelUmountTitle = text(R.string.vm_setting_kernel_umount_kernel_title),
            suLogTitle = "SU Log"
        )

    private fun buildSukiSuSettings(): List<ManagerSettingItem> =
        buildKernelSuFamilySettings(
            backendTitle = "SukiSU",
            includeTools = true,
            includeKpm = true,
            includeSelinuxHide = true,
            includeSulog = false,
            includeAdbRoot = false,
            includeWebViewDebug = true,
            kernelUmountTitle = text(R.string.vm_setting_kernel_umount_title),
            suLogTitle = "SU Log"
        )

    private fun buildKernelSuFamilySettings(
        backendTitle: String,
        includeTools: Boolean,
        includeKpm: Boolean,
        includeSelinuxHide: Boolean,
        includeSulog: Boolean,
        includeAdbRoot: Boolean,
        includeWebViewDebug: Boolean,
        kernelUmountTitle: String,
        suLogTitle: String
    ): List<ManagerSettingItem> {
        val suCompat = RootUtils.readKsuFeature("su_compat")
        val kernelUmount = RootUtils.readKsuFeature("kernel_umount")
        val kpmAvailable = includeKpm && RootUtils.isKpmAvailable()
        val sulog = RootUtils.readKsuFeature("sulog")
        val adbRoot = RootUtils.readKsuFeature("adb_root")
        val selinuxHide = RootUtils.readKsuFeature("selinux_hide")
        val nativeProfileAvailable = RootUtils.isNativeManagerActive()
        val suCurrentEnabled = suCompat.value != 0L
        val suCompatMode = when {
            suCompat.configValue == 0L -> 2
            !suCurrentEnabled -> 1
            else -> 0
        }
        return buildList {
            add(
                ManagerSettingItem(
                    id = MANAGER_SETTING_APP_PROFILE_TEMPLATES,
                    title = text(R.string.settings_app_profile_templates),
                    subtitle = text(R.string.settings_app_profile_templates_full_desc),
                    kind = ManagerSettingKind.NAVIGATION
                )
            )
            if (includeTools) {
                add(
                    ManagerSettingItem(
                        id = MANAGER_SETTING_TOOLS,
                        title = text(R.string.settings_tools),
                        subtitle = text(R.string.settings_tools_desc),
                        kind = ManagerSettingKind.NAVIGATION
                    )
                )
            }
            if (kpmAvailable) {
                add(
                    ManagerSettingItem(
                        id = MANAGER_SETTING_KPM,
                        title = "KPM",
                        subtitle = text(R.string.vm_setting_kpm_desc),
                        kind = ManagerSettingKind.NAVIGATION
                    )
                )
            }
            add(
                ManagerSettingItem(
                    id = MANAGER_SETTING_SU_COMPAT,
                    title = text(R.string.vm_setting_su_compat_title),
                    subtitle = featureSubtitle(suCompat, text(R.string.vm_setting_su_compat_desc), backendTitle),
                    kind = ManagerSettingKind.MODE,
                    selectedIndex = suCompatMode,
                    options = managerSuCompatOptions(),
                    enabled = suCompat.support == RootUtils.KsuFeatureSupport.SUPPORTED,
                    status = suCompat.toManagerSettingStatus()
                )
            )
            add(
                ManagerSettingItem(
                    id = MANAGER_SETTING_KERNEL_UMOUNT,
                    title = kernelUmountTitle,
                    subtitle = featureSubtitle(kernelUmount, text(R.string.vm_setting_kernel_umount_desc), backendTitle),
                    checked = kernelUmount.value != 0L,
                    enabled = kernelUmount.support == RootUtils.KsuFeatureSupport.SUPPORTED,
                    status = kernelUmount.toManagerSettingStatus()
                )
            )
            if (includeSelinuxHide && selinuxHide.support == RootUtils.KsuFeatureSupport.SUPPORTED) {
                add(
                    ManagerSettingItem(
                        id = MANAGER_SETTING_SELINUX_HIDE,
                        title = text(R.string.vm_setting_selinux_hide_title),
                        subtitle = featureSubtitle(selinuxHide, text(R.string.vm_setting_selinux_hide_desc), backendTitle),
                        checked = selinuxHide.value != 0L,
                        enabled = true,
                        status = selinuxHide.toManagerSettingStatus()
                    )
                )
            }
            if (includeSulog) {
                add(
                    ManagerSettingItem(
                        id = MANAGER_SETTING_SULOG,
                        title = suLogTitle,
                        subtitle = featureSubtitle(sulog, text(R.string.vm_setting_sulog_desc), backendTitle),
                        checked = sulog.value != 0L,
                        enabled = sulog.support == RootUtils.KsuFeatureSupport.SUPPORTED,
                        status = sulog.toManagerSettingStatus()
                    )
                )
            }
            if (includeAdbRoot && Build.VERSION.SDK_INT > Build.VERSION_CODES.Q) {
                add(
                    ManagerSettingItem(
                        id = MANAGER_SETTING_ADB_ROOT,
                        title = "ADB Root",
                        subtitle = featureSubtitle(adbRoot, text(R.string.vm_setting_adb_root_desc), backendTitle),
                        checked = (adbRoot.configValue ?: adbRoot.value ?: 0L) != 0L,
                        enabled = adbRoot.support == RootUtils.KsuFeatureSupport.SUPPORTED,
                        status = adbRoot.toManagerSettingStatus()
                    )
                )
            }
            add(
                ManagerSettingItem(
                    id = MANAGER_SETTING_DEFAULT_UMOUNT,
                    title = text(R.string.vm_setting_default_umount_title),
                    subtitle = if (nativeProfileAvailable) {
                        text(R.string.vm_setting_default_umount_desc_quoted)
                    } else {
                        text(R.string.vm_setting_native_manager_required)
                    },
                    checked = nativeProfileAvailable && RootUtils.isDefaultUmountModules(),
                    enabled = nativeProfileAvailable
                )
            )
            if (includeWebViewDebug) {
                add(
                    ManagerSettingItem(
                        id = MANAGER_SETTING_WEBVIEW_DEBUG,
                        title = text(R.string.vm_setting_webview_debug_title),
                        subtitle = text(R.string.vm_setting_webview_debug_desc),
                        checked = _uiState.value.webViewDebugEnabled
                    )
                )
            }
        }
    }

    private fun RootUtils.ManagerRuntimeProbe.isBakaSu(): Boolean =
        runtimeKsuFamily() == KSU_VARIANT_BAKASU

    private fun RootUtils.ManagerRuntimeProbe.isSukiSu(): Boolean =
        runtimeKsuFamily() == KSU_VARIANT_SUKISU

    /**
     * Classifies the probe against the shared runtime family detector. Checks the
     * structured [variant] first (control status / ksud inference, already canonical),
     * then falls back to a combined scan of every string the probe carries. The retired
     * `ReSukiSU` spelling contains `sukisu`, so a bare substring test would route BakaSU
     * and legacy ReSukiSU kernels into the SukiSU settings group.
     */
    private fun RootUtils.ManagerRuntimeProbe.runtimeKsuFamily(): String? {
        KernelSupport.inferRuntimeKsuFamily(variant)?.let { return it }
        return KernelSupport.inferRuntimeKsuFamily(
            listOf(displayName, version).joinToString(" ")
        )
    }

    private fun RootUtils.ManagerRuntimeProbe.isOfficialKernelSu(): Boolean {
        val text = listOf(displayName, variant, version).joinToString(" ").lowercase()
        return "kernelsu" in text ||
            "official" in text ||
            (backend == "native" && "native_manager" in capabilities) ||
            (backend == "ksud" && capabilities.any { it == "features" || it == "module_control" || it == "modules" })
    }

    private fun RootUtils.ManagerRuntimeProbe.normalizedForManagerSettings(): RootUtils.ManagerRuntimeProbe =
        copy(
            displayName = displayName.trim(),
            variant = variant.trim(),
            backend = backend.trim().lowercase(),
            version = version.trim(),
            workMode = workMode.trim(),
            capabilities = capabilities.map { it.trim() }.filter { it.isNotBlank() }.distinct(),
            diagnostics = diagnostics.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        )

    private fun managerSuCompatOptions(): List<String> = listOf(
        text(R.string.vm_setting_option_default),
        text(R.string.vm_setting_option_temp_off),
        text(R.string.vm_setting_option_perm_off)
    )

    private fun sanitizeManagerSettingItems(items: List<ManagerSettingItem>): List<ManagerSettingItem> =
        items.map { item ->
            val options = item.options
                .map { it.trim() }
                .filter { it.isNotBlank() }
            when (item.kind) {
                ManagerSettingKind.MODE -> {
                    val hasOptions = options.isNotEmpty()
                    item.copy(
                        title = item.title.ifBlank { text(R.string.vm_setting_unnamed) },
                        subtitle = item.subtitle.trim(),
                        options = options,
                        selectedIndex = if (hasOptions) {
                            item.selectedIndex.coerceIn(0, options.lastIndex)
                        } else {
                            0
                        },
                        enabled = item.enabled && hasOptions
                    )
                }
                else -> item.copy(
                    title = item.title.ifBlank { text(R.string.vm_setting_unnamed) },
                    subtitle = item.subtitle.trim(),
                    options = options
                )
            }
        }

    private fun managerSettingsTitle(manager: RootUtils.ManagerRuntimeProbe): String =
        manager.displayName
            .ifBlank { manager.variant }
            .ifBlank { text(R.string.settings_manager_settings) }

    private fun buildUnknownManagerSettingsError(manager: RootUtils.ManagerRuntimeProbe): String {
        val detail = manager.diagnostics.firstOrNull { it.isNotBlank() }
        val base = text(R.string.vm_unknown_manager_settings_error)
        return if (detail == null) base else "$base $detail"
    }

    private fun featureSubtitle(feature: RootUtils.KsuFeatureState, normal: String, backendTitle: String): String =
        when (feature.support) {
            RootUtils.KsuFeatureSupport.UNSUPPORTED -> text(R.string.vm_feature_unsupported, backendTitle)
            RootUtils.KsuFeatureSupport.MANAGED -> text(R.string.vm_feature_managed)
            RootUtils.KsuFeatureSupport.SUPPORTED -> normal
        }

    private fun RootUtils.KsuFeatureState.toManagerSettingStatus(): ManagerSettingStatus =
        when (support) {
            RootUtils.KsuFeatureSupport.SUPPORTED -> ManagerSettingStatus.SUPPORTED
            RootUtils.KsuFeatureSupport.UNSUPPORTED -> ManagerSettingStatus.UNSUPPORTED
            RootUtils.KsuFeatureSupport.MANAGED -> ManagerSettingStatus.MANAGED
        }

    fun updateBuildConfig(config: KernelBuildConfig) {
        val normalized = KernelSupport.normalize(config)
        hasSavedBuildConfig = true
        _uiState.update { it.copy(buildConfig = normalized) }
        viewModelScope.launch { prefs.saveBuildConfigJson(gson.toJson(normalized)) }
    }

    fun suggestedBuildPlanName(config: KernelBuildConfig = _uiState.value.buildConfig): String =
        defaultBuildPlanName(KernelSupport.normalize(config))

    fun saveCurrentBuildPlan(name: String) {
        val normalized = KernelSupport.normalize(_uiState.value.buildConfig)
        val now = System.currentTimeMillis()
        val plan = BuildPlan(
            id = UUID.randomUUID().toString(),
            name = sanitizeBuildPlanName(name, normalized),
            config = normalized,
            dynamicWorkflow = normalized.dynamicWorkflow,
            createdAt = now,
            updatedAt = now
        )
        saveBuildPlans((_uiState.value.buildPlans + plan).sortedByDescending { it.updatedAt })
    }

    fun applyBuildPlan(plan: BuildPlan) {
        // A plan saved against a repository form keeps that form, unless the current
        // repository publishes one too — then its fields win and only shared ids carry over.
        val spec = _uiState.value.buildSpec
        if (spec == null || plan.dynamicWorkflow == spec.workflow) {
            updateBuildConfig(plan.config.copy(dynamicWorkflow = plan.dynamicWorkflow))
        } else {
            updateBuildConfig(
                plan.config.copy(
                    dynamicForm = true,
                    dynamicWorkflow = spec.workflow,
                    customInputs = BuildUiAnswers().reusing(spec, plan.config.customInputs).inputsOf(spec),
                )
            )
        }
    }

    fun deleteBuildPlan(id: String) {
        saveBuildPlans(_uiState.value.buildPlans.filterNot { it.id == id })
    }

    fun renameBuildPlan(id: String, name: String) {
        val now = System.currentTimeMillis()
        val renamed = _uiState.value.buildPlans.map { plan ->
            if (plan.id == id) {
                plan.copy(
                    name = sanitizeBuildPlanName(name, plan.config),
                    updatedAt = now
                )
            } else {
                plan
            }
        }
        saveBuildPlans(renamed.sortedByDescending { it.updatedAt })
    }

    fun shareBuildPlanCode(
        config: KernelBuildConfig,
        name: String,
        scope: BuildPlanShareScope
    ): String {
        val normalized = KernelSupport.normalize(config)
        val encodedPayload = encodeBuildPlanPayload(
            config = normalized,
            name = sanitizeBuildPlanName(name, normalized),
            scope = scope,
            messages = buildPlanCodecMessages()
        )
        val payload = Base64.getUrlEncoder().withoutPadding().encodeToString(compressPlanPayload(encodedPayload))
        return "$BUILD_PLAN_CODE_PREFIX$payload"
    }

    fun parseBuildPlanCode(
        code: String,
        baseConfig: KernelBuildConfig = _uiState.value.buildConfig
    ): BuildPlanImportPreview {
        val compact = code.trim().replace(Regex("\\s+"), "")
        require(!compact.startsWith(BUILD_PLAN_LEGACY_CODE_PREFIX)) {
            text(R.string.vm_plan_legacy_too_long)
        }
        require(compact.startsWith(BUILD_PLAN_CODE_PREFIX)) { text(R.string.vm_plan_bad_format) }
        val payload = compact.removePrefix(BUILD_PLAN_CODE_PREFIX)
        require(payload.isNotBlank()) { text(R.string.vm_plan_empty) }
        val decoded = decodeBuildPlanPayload(
            bytes = Base64.getUrlDecoder().decode(padBase64Url(payload)),
            baseConfig = KernelSupport.normalize(baseConfig),
            messages = buildPlanCodecMessages()
        )
        val now = System.currentTimeMillis()
        return BuildPlanImportPreview(
            plan = BuildPlan(
                id = UUID.randomUUID().toString(),
                name = sanitizeBuildPlanName(decoded.name, decoded.config),
                config = decoded.config,
                createdAt = now,
                updatedAt = now
            ),
            scope = decoded.scope
        )
    }

    fun importBuildPlanToLibrary(preview: BuildPlanImportPreview) {
        val now = System.currentTimeMillis()
        val normalized = KernelSupport.normalize(preview.plan.config)
        val stored = preview.plan.copy(
            id = UUID.randomUUID().toString(),
            name = sanitizeBuildPlanName(preview.plan.name, normalized),
            config = normalized,
            createdAt = now,
            updatedAt = now
        )
        saveBuildPlans((_uiState.value.buildPlans + stored).sortedByDescending { it.updatedAt })
    }

    fun importBuildPlanToCurrentConfig(preview: BuildPlanImportPreview) {
        updateBuildConfig(preview.plan.config)
    }

    fun upsertCustomKernelOption(option: CustomKernelOption, editingIndex: Int? = null) {
        val currentConfig = KernelSupport.normalize(_uiState.value.buildConfig)
        if (currentConfig.buildTarget == BUILD_TARGET_ONEPLUS) return
        val symbol = KernelSupport.normalizeCustomKernelSymbol(option.symbol)
        require(symbol.isNotBlank()) { text(R.string.build_kernel_option_symbol_invalid) }
        val normalizedOption = CustomKernelOption(
            symbol = symbol,
            mode = CustomKernelOptionMode.normalize(option.mode),
            rawValue = option.rawValue.trim(),
            source = option.source.trim()
        )
        require(
            normalizedOption.mode != CustomKernelOptionMode.RAW || normalizedOption.rawValue.isNotBlank()
        ) { text(R.string.build_kernel_option_raw_required) }

        val updated = currentConfig.customKernelOptions.toMutableList().apply {
            if (editingIndex != null && editingIndex in indices) {
                removeAt(editingIndex)
            }
        }
        val merged = mergeCustomKernelOptions(updated, listOf(normalizedOption))
        updateBuildConfig(currentConfig.copy(customKernelOptions = merged))
    }

    fun removeCustomKernelOption(index: Int) {
        val currentConfig = KernelSupport.normalize(_uiState.value.buildConfig)
        if (index !in currentConfig.customKernelOptions.indices) return
        val updated = currentConfig.customKernelOptions.toMutableList().apply { removeAt(index) }
        updateBuildConfig(currentConfig.copy(customKernelOptions = updated))
    }

    fun removeCustomKernelOptions(indices: Collection<Int>) {
        val currentConfig = KernelSupport.normalize(_uiState.value.buildConfig)
        if (currentConfig.buildTarget == BUILD_TARGET_ONEPLUS) return
        val updated = removeCustomKernelOptionsAtIndices(currentConfig.customKernelOptions, indices)
        if (updated == currentConfig.customKernelOptions) return
        updateBuildConfig(currentConfig.copy(customKernelOptions = updated))
    }

    fun clearCustomKernelOptions() {
        val currentConfig = KernelSupport.normalize(_uiState.value.buildConfig)
        if (currentConfig.buildTarget == BUILD_TARGET_ONEPLUS || currentConfig.customKernelOptions.isEmpty()) return
        updateBuildConfig(currentConfig.copy(customKernelOptions = emptyList()))
    }

    fun importCustomKernelOptions(text: String): CustomKernelOptionsImportResult {
        val currentConfig = KernelSupport.normalize(_uiState.value.buildConfig)
        val imported = parseCustomKernelOptionsText(text)
        val merged = mergeCustomKernelOptions(currentConfig.customKernelOptions, imported.options)
        updateBuildConfig(currentConfig.copy(customKernelOptions = merged))
        return imported
    }

    fun loadCustomKernelOptionsFromUri(uri: Uri): String {
        return getApplication<Application>().contentResolver.openInputStream(uri)?.use { input ->
            input.bufferedReader(StandardCharsets.UTF_8).readText()
        } ?: error(text(R.string.build_kernel_option_import_read_failed))
    }

    fun addBuildModuleRepository(url: String) {
        val cleanUrl = normalizeModuleCatalogUrl(url)
        if (cleanUrl.isBlank()) {
            _uiState.update { it.copy(error = text(R.string.vm_module_repo_url_empty)) }
            return
        }

        val current = _uiState.value.buildModuleRepositories
        val existing = current.firstOrNull { it.url.equals(cleanUrl, ignoreCase = true) }
        if (existing != null) {
            refreshBuildModuleRepository(existing.id)
            return
        }

        val repository = ModuleCatalogRepository(
            id = UUID.randomUUID().toString(),
            url = cleanUrl,
            name = cleanUrl.moduleCatalogFallbackName(localizedBuildModuleRepoTitle())
        )
        saveBuildModuleRepositories(current + repository)
        refreshBuildModuleRepository(repository.id)
    }

    fun deleteBuildModuleRepository(id: String) {
        saveBuildModuleRepositories(_uiState.value.buildModuleRepositories.filterNot { it.id == id })
    }

    fun refreshBuildModuleRepository(id: String) {
        val repository = _uiState.value.buildModuleRepositories.firstOrNull { it.id == id } ?: return
        viewModelScope.launch {
            _uiState.update {
                it.copy(refreshingBuildModuleRepositoryIds = it.refreshingBuildModuleRepositoryIds + id)
            }
            when (val result = github.fetchBuildModuleCatalog(repository.url)) {
                is Result.Success -> {
                    val data = result.data
                    val updated = repository.copy(
                        indexJsonUrl = data.indexUrl,
                        name = data.name,
                        modules = data.modules,
                        lastUpdated = System.currentTimeMillis(),
                        error = null,
                        skippedCount = data.skippedCount
                    )
                    saveBuildModuleRepositories(
                        _uiState.value.buildModuleRepositories.map {
                            if (it.id == id) updated else it
                        }
                    )
                }
                is Result.Error -> {
                    val updated = repository.copy(error = result.message)
                    saveBuildModuleRepositories(
                        _uiState.value.buildModuleRepositories.map {
                            if (it.id == id) updated else it
                        }
                    )
                }
                Result.Loading -> Unit
            }
            _uiState.update {
                it.copy(refreshingBuildModuleRepositoryIds = it.refreshingBuildModuleRepositoryIds - id)
            }
        }
    }

    fun refreshAllBuildModuleRepositories() {
        _uiState.value.buildModuleRepositories.forEach { repository ->
            refreshBuildModuleRepository(repository.id)
        }
    }

    fun addModuleFromCatalog(module: ModuleCatalogItem, stage: String = module.defaultStage) {
        val cleanUrl = module.repoUrl.trim()
        if (cleanUrl.isBlank()) return
        val normalizedStage = CustomExternalModuleStage.normalize(stage)
        val currentConfig = KernelSupport.normalize(_uiState.value.buildConfig)
        val exists = currentConfig.customExternalModules.any {
            it.url.equals(cleanUrl, ignoreCase = true) &&
                CustomExternalModuleEntryKind.normalize(it.entryKind) == CustomExternalModuleEntryKind.MODULE &&
                CustomExternalModuleStage.normalize(it.stage) == normalizedStage
        }
        val modules = if (exists) {
            currentConfig.customExternalModules
        } else {
            currentConfig.customExternalModules + CustomExternalModule(
                url = cleanUrl,
                stage = normalizedStage,
                entryKind = CustomExternalModuleEntryKind.MODULE
            )
        }
        updateBuildConfig(
            currentConfig.copy(
                useCustomExternalModules = true,
                customExternalModules = modules
            )
        )
    }

    fun removeCustomExternalModule(url: String, stage: String) {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) return
        val normalizedStage = CustomExternalModuleStage.normalize(stage)
        val currentConfig = KernelSupport.normalize(_uiState.value.buildConfig)
        updateBuildConfig(
            currentConfig.copy(
                customExternalModules = currentConfig.customExternalModules.filterNot {
                    it.url.equals(cleanUrl, ignoreCase = true) &&
                        CustomExternalModuleEntryKind.normalize(it.entryKind) == CustomExternalModuleEntryKind.MODULE &&
                        CustomExternalModuleStage.normalize(it.stage) == normalizedStage
                }
            )
        )
    }

    fun setCustomExternalModuleStages(url: String, stages: List<String>) {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) return
        val normalizedStages = stages
            .map { CustomExternalModuleStage.normalize(it) }
            .filter { it in CustomExternalModuleStage.options }
            .distinct()
        val currentConfig = KernelSupport.normalize(_uiState.value.buildConfig)
        val remainingModules = currentConfig.customExternalModules.filterNot {
            it.url.equals(cleanUrl, ignoreCase = true) &&
                CustomExternalModuleEntryKind.normalize(it.entryKind) == CustomExternalModuleEntryKind.MODULE
        }
        val updatedModules = remainingModules + normalizedStages.map { stage ->
            CustomExternalModule(
                url = cleanUrl,
                stage = stage,
                entryKind = CustomExternalModuleEntryKind.MODULE
            )
        }
        updateBuildConfig(
            currentConfig.copy(
                customExternalModules = updatedModules
            )
        )
    }

    suspend fun checkCustomExternalModuleMetadata(url: String): ExternalModuleMetadata? {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) {
            _uiState.update { it.copy(customExternalModuleError = text(R.string.vm_module_repo_url_empty)) }
            return null
        }
        _uiState.update { it.copy(validatingCustomExternalModule = true, customExternalModuleError = null) }
        return try {
            when (val result = github.fetchExternalModuleMetadata(cleanUrl)) {
                is Result.Success -> result.data
                is Result.Error -> {
                    _uiState.update { it.copy(customExternalModuleError = result.message) }
                    null
                }
                Result.Loading -> null
            }
        } finally {
            _uiState.update { it.copy(validatingCustomExternalModule = false) }
        }
    }

    fun addCustomExternalModulesFromUrl(url: String, stages: List<String>): Boolean {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) {
            _uiState.update { it.copy(customExternalModuleError = text(R.string.vm_module_repo_url_empty)) }
            return false
        }
        val normalizedStages = stages
            .map { CustomExternalModuleStage.normalize(it) }
            .distinct()
            .ifEmpty { listOf(CustomExternalModuleStage.AFTER_PATCH) }
        val currentConfig = KernelSupport.normalize(_uiState.value.buildConfig)
        val existing = currentConfig.customExternalModules.map {
            Triple(
                it.url.trim().lowercase(),
                CustomExternalModuleEntryKind.normalize(it.entryKind),
                CustomExternalModuleStage.normalize(it.stage)
            )
        }.toSet()
        val modules = currentConfig.customExternalModules + normalizedStages
            .filterNot { stage ->
                Triple(cleanUrl.lowercase(), CustomExternalModuleEntryKind.MODULE, stage) in existing
            }
            .map { stage ->
                CustomExternalModule(
                    url = cleanUrl,
                    stage = stage,
                    entryKind = CustomExternalModuleEntryKind.MODULE
                )
            }
        updateBuildConfig(
            currentConfig.copy(
                useCustomExternalModules = true,
                customExternalModules = modules
            )
        )
        _uiState.update { it.copy(customExternalModuleError = null) }
        return true
    }

    private fun refreshStaleBuildModuleRepositories(repositories: List<ModuleCatalogRepository>) {
        repositories
            .filter { it.lastUpdated <= 0L && it.error == null }
            .forEach { repository -> refreshBuildModuleRepository(repository.id) }
    }

    suspend fun addCustomExternalModuleFromUrl(url: String, stage: String): Boolean {
        val metadata = checkCustomExternalModuleMetadata(url) ?: return false
        val normalizedStage = CustomExternalModuleStage.normalize(stage)
        return if (normalizedStage in metadata.supportedStages) {
            addCustomExternalModulesFromUrl(url, listOf(normalizedStage))
        } else {
            _uiState.update { it.copy(customExternalModuleError = text(R.string.vm_module_stage_unsupported, normalizedStage)) }
            false
        }
    }

    fun replaceModuleSetSelection(
        groupRepoUrl: String,
        metadata: ExternalModuleMetadata,
        selections: List<Pair<ModuleSetChildMetadata, List<String>>>
    ): Boolean {
        val cleanGroupRepo = groupRepoUrl.trim()
        if (cleanGroupRepo.isBlank() || metadata.kind != ModuleCatalogItemKind.MODULE_SET) return false
        val normalizedSelections = selections.flatMap { (child, stages) ->
            val childRepo = child.repoUrl.trim()
            val childId = child.id.trim()
            if (childRepo.isBlank() || childId.isBlank()) {
                emptyList()
            } else {
                stages
                    .map { CustomExternalModuleStage.normalize(it) }
                    .distinct()
                    .filter { stage -> stage in child.supportedStages }
                    .map { normalizedStage ->
                    CustomExternalModule(
                        url = childRepo,
                        stage = normalizedStage,
                        entryKind = CustomExternalModuleEntryKind.MODULE_SET_CHILD,
                        groupRepoUrl = cleanGroupRepo,
                        childId = childId,
                        childName = child.name.trim(),
                        groupId = metadata.moduleSetId.trim().ifBlank { cleanGroupRepo.moduleCatalogFallbackName("module-set") },
                        groupName = metadata.name.trim(),
                        groupRole = child.groupRole.trim(),
                        groupDescription = metadata.description.trim()
                    )
                }
            }
        }.distinctBy {
            listOf(
                it.url.lowercase(),
                it.childId.lowercase(),
                CustomExternalModuleStage.normalize(it.stage),
                it.groupRepoUrl.lowercase()
            )
        }
        val currentConfig = KernelSupport.normalize(_uiState.value.buildConfig)
        val remainingModules = currentConfig.customExternalModules.filterNot {
            CustomExternalModuleEntryKind.normalize(it.entryKind) == CustomExternalModuleEntryKind.MODULE_SET_CHILD &&
                (
                    it.groupRepoUrl.equals(cleanGroupRepo, ignoreCase = true) ||
                        (it.groupRepoUrl.isBlank() && it.url.equals(cleanGroupRepo, ignoreCase = true))
                    )
        }
        updateBuildConfig(
            currentConfig.copy(
                useCustomExternalModules = remainingModules.isNotEmpty() || normalizedSelections.isNotEmpty(),
                customExternalModules = remainingModules + normalizedSelections
            )
        )
        _uiState.update { it.copy(customExternalModuleError = null) }
        return true
    }

    fun removeModuleSetSelection(groupRepoUrl: String) {
        val cleanGroupRepo = groupRepoUrl.trim()
        if (cleanGroupRepo.isBlank()) return
        val currentConfig = KernelSupport.normalize(_uiState.value.buildConfig)
        val remainingModules = currentConfig.customExternalModules.filterNot {
            CustomExternalModuleEntryKind.normalize(it.entryKind) == CustomExternalModuleEntryKind.MODULE_SET_CHILD &&
                (
                    it.groupRepoUrl.equals(cleanGroupRepo, ignoreCase = true) ||
                        (it.groupRepoUrl.isBlank() && it.url.equals(cleanGroupRepo, ignoreCase = true))
                    )
        }
        updateBuildConfig(
            currentConfig.copy(
                useCustomExternalModules = remainingModules.isNotEmpty(),
                customExternalModules = remainingModules
            )
        )
        _uiState.update { it.copy(customExternalModuleError = null) }
    }

    private fun saveBuildPlans(plans: List<BuildPlan>) {
        val sanitized = plans
            .mapNotNull(::sanitizeBuildPlan)
            .distinctBy { it.id }
            .sortedByDescending { it.updatedAt }
        _uiState.update { it.copy(buildPlans = sanitized) }
        viewModelScope.launch { prefs.saveBuildPlansJson(gson.toJson(sanitized)) }
    }

    private fun saveBuildQueue(items: List<BuildQueueItem>) {
        val sanitized = items
            .map(::sanitizeBuildQueueItem)
            .distinctBy { it.id }
        _uiState.update { it.copy(buildQueue = sanitized) }
        viewModelScope.launch { prefs.saveBuildQueueJson(gson.toJson(sanitized)) }
    }

    private fun updateBuildQueueItem(
        itemId: String,
        transform: (BuildQueueItem) -> BuildQueueItem
    ) {
        val updated = _uiState.value.buildQueue.map { item ->
            if (item.id == itemId) sanitizeBuildQueueItem(transform(item)) else item
        }
        saveBuildQueue(updated)
    }

    private fun markBuildQueueItemFailed(itemId: String, message: String) {
        updateBuildQueueItem(itemId) {
            it.copy(status = BuildQueueItemStatus.FAILED, error = message)
        }
    }

    private fun attachRunToActiveQueueItem(run: WorkflowRun) {
        val target = findBuildQueueItemForRun(_uiState.value.buildQueue, run) ?: return
        updateBuildQueueItem(target.id) {
            it.copy(
                status = BuildQueueItemStatus.RUNNING,
                workflowId = run.workflowId.takeIf { id -> id > 0L } ?: it.workflowId,
                runId = run.id,
                runNumber = run.runNumber,
                error = null
            )
        }
    }

    private fun syncBuildQueueWithRun(run: WorkflowRun, status: BuildStatus) {
        val itemStatus = when (status) {
            BuildStatus.SUCCESS -> BuildQueueItemStatus.DONE
            BuildStatus.FAILURE -> BuildQueueItemStatus.FAILED
            BuildStatus.CANCELLED -> BuildQueueItemStatus.CANCELLED
            BuildStatus.QUEUED,
            BuildStatus.IN_PROGRESS -> BuildQueueItemStatus.RUNNING
            BuildStatus.IDLE -> return
        }
        val error = when (itemStatus) {
            BuildQueueItemStatus.FAILED -> text(R.string.vm_workflow_finished, run.conclusion ?: run.status)
            else -> null
        }
        val current = _uiState.value.buildQueue
        if (current.none { it.runId == run.id }) return
        saveBuildQueue(
            current.map { item ->
                if (item.runId == run.id) {
                    item.copy(
                        status = itemStatus,
                        runNumber = run.runNumber,
                        error = error
                    )
                } else {
                    item
                }
            }
        )
    }

    private fun syncBuildQueueWithRunId(runId: Long, status: BuildQueueItemStatus) {
        if (runId <= 0L) return
        val current = _uiState.value.buildQueue
        if (current.none { it.runId == runId }) return
        saveBuildQueue(
            current.map { item ->
                if (item.runId == runId) item.copy(status = status) else item
            }
        )
    }

    private fun saveBuildModuleRepositories(repositories: List<ModuleCatalogRepository>) {
        val sanitized = sanitizeBuildModuleRepositories(repositories)
        _uiState.update { it.copy(buildModuleRepositories = sanitized) }
        viewModelScope.launch { prefs.saveBuildModuleRepositoriesJson(gson.toJson(sanitized)) }
    }

    fun loadBuildParameterSummary(runId: Long, force: Boolean = false) {
        if (runId <= 0L) return
        val current = _uiState.value
        if (!force && current.buildParameterSummaries.containsKey(runId)) return
        if (runId in current.loadingBuildParameterRunIds) return
        val username = current.user?.login ?: return
        val repoName = buildRepoTarget(current)?.second ?: return
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update {
                it.copy(
                    loadingBuildParameterRunIds = it.loadingBuildParameterRunIds + runId,
                    buildParameterErrors = it.buildParameterErrors - runId
                )
            }
            val run = findRunForParameterSummary(username, repoName, runId)
            var firstFailure: String? = null
            val summaryJob = when (val jobsResult = github.listRunJobs(username, repoName, runId)) {
                is Result.Success -> jobsResult.data.firstOrNull { job ->
                    job.steps.orEmpty().any { step -> step.name == BUILD_SUMMARY_STEP_NAME }
                }.also {
                    if (it == null) firstFailure = text(R.string.vm_summary_step_missing, BUILD_SUMMARY_STEP_NAME)
                }
                is Result.Error -> {
                    firstFailure = jobsResult.message
                    null
                }
                Result.Loading -> null
            }

            if (summaryJob != null) {
                when (val logsResult = github.downloadJobLogs(username, repoName, summaryJob.id)) {
                    is Result.Success -> {
                        val summary = parseBuildParameterSummaryLocalized(logsResult.data, runId, run)
                        if (summary != null) {
                        saveBuildParameterSummary(runId, summary)
                        return@launch
                    }
                    firstFailure = text(R.string.vm_job_summary_missing)
                }
                    is Result.Error -> firstFailure = logsResult.message
                    Result.Loading -> Unit
                }
            }

            when (val runLogsResult = github.downloadRunLogs(username, repoName, runId)) {
                is Result.Success -> {
                    val summary = parseBuildParameterSummaryLocalized(runLogsResult.data, runId, run)
                    if (summary != null) {
                        saveBuildParameterSummary(runId, summary)
                        return@launch
                    }
                    val prefix = firstFailure?.let { "$it；" }.orEmpty()
                    setBuildParameterLoadError(runId, prefix + text(R.string.vm_workflow_summary_missing))
                }
                is Result.Error -> {
                    val prefix = firstFailure?.let { text(R.string.vm_job_log_read_failed, it) }.orEmpty()
                    setBuildParameterLoadError(runId, prefix + text(R.string.vm_workflow_log_read_failed, runLogsResult.message))
                }
                Result.Loading -> setBuildParameterLoadError(runId, text(R.string.vm_logs_not_ready))
            }
        }
    }

    private suspend fun saveBuildParameterSummary(runId: Long, summary: BuildParameterSummary) {
        val updated = _uiState.value.buildParameterSummaries + (runId to summary)
        _uiState.update {
            it.copy(
                buildParameterSummaries = updated,
                loadingBuildParameterRunIds = it.loadingBuildParameterRunIds - runId,
                buildParameterErrors = it.buildParameterErrors - runId
            )
        }
        withContext(Dispatchers.IO) {
            prefs.saveBuildParameterSummariesJson(
                gson.toJson(updated.values.sortedByDescending { it.runNumber })
            )
        }
    }

    private fun parseDownloadedArtifacts(json: String?): List<DownloadedArtifact> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching<List<DownloadedArtifact>> {
            val type = object : TypeToken<List<DownloadedArtifact>>() {}.type
            gson.fromJson<List<DownloadedArtifact>>(json, type).orEmpty()
        }.getOrDefault(emptyList())
    }

    private fun parseGhostFailedRuns(json: String?): Map<Long, WorkflowRun> {
        if (json.isNullOrBlank()) return emptyMap()
        return runCatching {
            val type = object : TypeToken<List<WorkflowRun>>() {}.type
            gson.fromJson<List<WorkflowRun>>(json, type).orEmpty()
                .filter { it.isFailedFlashRun() }
                .associateBy { it.id }
        }.getOrDefault(emptyMap())
    }

    private fun parseDismissedGhostRunIds(json: String?): Set<Long> {
        if (json.isNullOrBlank()) return emptySet()
        return runCatching {
            val type = object : TypeToken<List<Long>>() {}.type
            gson.fromJson<List<Long>>(json, type).orEmpty()
                .filter { it > 0L }
                .toSet()
        }.getOrDefault(emptySet())
    }

    private fun parseBuildPlans(json: String?): List<BuildPlan> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching<List<BuildPlan>> {
            val type = object : TypeToken<List<BuildPlan>>() {}.type
            gson.fromJson<List<BuildPlan>>(json, type).orEmpty()
                .mapNotNull(::sanitizeBuildPlan)
                .distinctBy { it.id }
                .sortedByDescending { it.updatedAt }
        }.getOrDefault(emptyList())
    }

    private fun sanitizeBuildPlan(plan: BuildPlan): BuildPlan? = runCatching {
        val normalized = KernelSupport.normalize(plan.config)
        val now = System.currentTimeMillis()
        val createdAt = plan.createdAt.takeIf { it > 0L } ?: now
        plan.copy(
            id = plan.id.ifBlank { UUID.randomUUID().toString() },
            name = sanitizeBuildPlanName(plan.name, normalized),
            config = normalized,
            createdAt = createdAt,
            updatedAt = plan.updatedAt.takeIf { it > 0L } ?: createdAt
        )
    }.getOrNull()

    private fun parseBuildQueue(json: String?): List<BuildQueueItem> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching<List<BuildQueueItem>> {
            val type = object : TypeToken<List<BuildQueueItem>>() {}.type
            gson.fromJson<List<BuildQueueItem>>(json, type).orEmpty()
                .map(::sanitizeBuildQueueItem)
                .distinctBy { it.id }
        }.getOrDefault(emptyList())
    }

    private fun sanitizeBuildQueueItem(item: BuildQueueItem): BuildQueueItem {
        val normalized = KernelSupport.normalize(item.config)
        val createdAt = item.createdAt.takeIf { it > 0L } ?: System.currentTimeMillis()
        val status = if (
            item.runId <= 0L &&
            item.status in setOf(BuildQueueItemStatus.DISPATCHING, BuildQueueItemStatus.RUNNING)
        ) {
            BuildQueueItemStatus.PENDING
        } else {
            item.status
        }
        return item.copy(
            id = item.id.ifBlank { UUID.randomUUID().toString() },
            name = item.name.ifBlank { sanitizeBuildPlanName("", normalized) },
            config = normalized,
            createdAt = createdAt,
            status = status,
            workflowId = item.workflowId.coerceAtLeast(0L),
            runId = item.runId.coerceAtLeast(0L),
            runNumber = item.runNumber.coerceAtLeast(0),
            error = item.error?.takeIf { it.isNotBlank() }
        )
    }

    private fun parseBuildModuleRepositories(json: String?): List<ModuleCatalogRepository> {
        if (json.isNullOrBlank()) return defaultBuildModuleRepositories()
        return runCatching<List<ModuleCatalogRepository>> {
            val type = object : TypeToken<List<ModuleCatalogRepository>>() {}.type
            sanitizeBuildModuleRepositories(
                gson.fromJson<List<ModuleCatalogRepository>>(json, type).orEmpty()
            )
        }.getOrDefault(defaultBuildModuleRepositories())
    }

    private fun sanitizeBuildModuleRepositories(
        repositories: List<ModuleCatalogRepository>
    ): List<ModuleCatalogRepository> {
        return repositories
            .mapNotNull { repository ->
                val url = normalizeModuleCatalogUrl(repository.url)
                if (url.isBlank()) return@mapNotNull null
                val modules = repository.modules
                    .mapNotNull(::sanitizeBuildModuleCatalogItem)
                    .distinctBy { it.repoUrl.trim().lowercase() }
                    .sortedBy { it.name.lowercase() }
                repository.copy(
                    id = repository.id.ifBlank { UUID.randomUUID().toString() },
                    url = url,
                    indexJsonUrl = repository.indexJsonUrl.trim(),
                    name = repository.name.trim().ifBlank { url.moduleCatalogFallbackName(localizedBuildModuleRepoTitle()) },
                    modules = modules,
                    lastUpdated = repository.lastUpdated.takeIf { it > 0L } ?: 0L,
                    error = repository.error?.takeIf { it.isNotBlank() },
                    skippedCount = repository.skippedCount.coerceAtLeast(0)
                )
            }
            .distinctBy { it.url.lowercase() }
            .sortedWith(compareByDescending<ModuleCatalogRepository> {
                if (it.url == OFFICIAL_BUILD_MODULE_CATALOG_URL) 1 else 0
            }
                .thenBy { it.name.lowercase() })
    }

    private fun sanitizeBuildModuleCatalogItem(item: ModuleCatalogItem): ModuleCatalogItem? {
        val repoUrl = item.repoUrl.trim()
        if (repoUrl.isBlank()) return null
        val kind = ModuleCatalogItemKind.normalize(item.kind)
        val supportedStages = item.supportedStages
            .map { CustomExternalModuleStage.normalize(it) }
            .distinct()
            .ifEmpty { listOf(CustomExternalModuleStage.AFTER_PATCH) }
        val defaultStage = CustomExternalModuleStage.normalize(item.defaultStage)
            .takeIf { it in supportedStages }
            ?: supportedStages.first()
        val recommendedStages = item.recommendedStages
            .map { CustomExternalModuleStage.normalize(it) }
            .distinct()
            .filter { it in supportedStages }
            .ifEmpty { listOf(defaultStage) }
        return item.copy(
            name = item.name.trim().ifBlank { repoUrl.moduleCatalogFallbackName(localizedBuildModuleRepoTitle()) },
            version = item.version.trim(),
            description = item.description.trim(),
            kind = kind,
            moduleSetId = item.moduleSetId.trim().ifBlank {
                if (kind == ModuleCatalogItemKind.MODULE_SET) repoUrl.moduleCatalogFallbackName(localizedBuildModuleRepoTitle()) else ""
            },
            repoUrl = repoUrl,
            defaultStage = defaultStage,
            supportedStages = supportedStages,
            recommendedStages = recommendedStages,
            author = item.author.trim(),
            homepage = item.homepage.trim()
        )
    }

    private fun defaultBuildModuleRepositories(): List<ModuleCatalogRepository> = listOf(
        ModuleCatalogRepository(
            id = OFFICIAL_BUILD_MODULE_CATALOG_ID,
            url = OFFICIAL_BUILD_MODULE_CATALOG_URL,
            name = text(R.string.vm_official_module_repo)
        )
    )

    private fun parseBuildArtifacts(json: String?): List<BuildArtifact> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching<List<BuildArtifact>> {
            val type = object : TypeToken<List<BuildArtifact>>() {}.type
            gson.fromJson<List<BuildArtifact>>(json, type).orEmpty()
        }.getOrDefault(emptyList())
    }

    private fun parseBuildParameterSummaries(json: String?): List<BuildParameterSummary> =
        parseStoredBuildParameterSummaries(json)

    private suspend fun findRunForParameterSummary(
        owner: String,
        repoName: String,
        runId: Long
    ): WorkflowRun? {
        val state = _uiState.value
        return state.recentRuns.firstOrNull { it.id == runId }
            ?: state.currentRun?.takeIf { it.id == runId }
            ?: state.artifacts.firstOrNull { it.runId == runId }?.toWorkflowRun()
            ?: state.downloadedArtifacts.firstOrNull { it.runId == runId }?.let { artifact ->
                WorkflowRun(
                    id = artifact.runId,
                    name = artifact.runTitle,
                    status = "completed",
                    conclusion = null,
                    htmlUrl = "",
                    createdAt = "",
                    updatedAt = "",
                    runNumber = artifact.runNumber,
                    workflowId = 0L,
                    headBranch = null,
                    displayTitle = artifact.runTitle
                )
            }
            ?: when (val runResult = github.getWorkflowRun(owner, repoName, runId)) {
                is Result.Success -> runResult.data
                else -> null
            }
    }

    private suspend fun setBuildParameterLoadError(runId: Long, message: String) {
        _uiState.update {
            it.copy(
                loadingBuildParameterRunIds = it.loadingBuildParameterRunIds - runId,
                buildParameterErrors = it.buildParameterErrors + (runId to message)
            )
        }
    }

    private fun parseBuildParameterSummaryLocalized(
        logs: String,
        runId: Long,
        run: WorkflowRun?
    ): BuildParameterSummary? = parseBuildParameterSummary(
        logs = logs,
        runId = runId,
        run = run,
        emptyValue = text(R.string.vm_value_none)
    )

    fun clearError() = _uiState.update { it.copy(error = null) }

    fun showSnackbar(message: String, longDuration: Boolean = false) {
        if (message.isBlank()) return
        _uiState.update {
            it.copy(
                snackbarMessage = message,
                snackbarLongDuration = longDuration
            )
        }
    }

    fun clearSnackbar() = _uiState.update {
        it.copy(snackbarMessage = null, snackbarLongDuration = false)
    }

    fun dismissPreferencesResetNotice() {
        _uiState.update { it.copy(showPreferencesResetNotice = false) }
        viewModelScope.launch {
            prefs.clearPreferencesResetNotice()
        }
    }

    fun clearCustomExternalModuleError() = _uiState.update { it.copy(customExternalModuleError = null) }

    private fun buildPlanCodecMessages(): BuildPlanCodecMessages = BuildPlanCodecMessages(
        unsupportedVersion = text(R.string.vm_plan_bad_version),
        tooManyModules = text(R.string.vm_plan_too_many_modules),
        tooManyKernelOptions = text(R.string.vm_plan_too_many_kernel_options),
        negativeNumber = text(R.string.vm_plan_negative_number),
        fieldTooLong = text(R.string.vm_plan_field_too_long),
        incomplete = text(R.string.vm_plan_incomplete),
        badNumber = text(R.string.vm_plan_bad_number),
        unknownData = text(R.string.vm_plan_unknown_data),
        unsupportedShareType = text(R.string.vm_plan_unsupported_share_type)
    )

    override fun onCleared() {
        runCatching { getApplication<Application>().unregisterReceiver(statusReceiver) }
        super.onCleared()
    }
}

private fun resolveManagerAccess(rootGranted: Boolean): RootUtils.ManagerAccessInfo =
    RootUtils.resolveManagerAccess(rootGranted)

internal fun RootUtils.ManagerAccessInfo.toUiState(): ManagerAccessState =
    when (kind) {
        RootUtils.ManagerAccessKind.NATIVE_MANAGER -> ManagerAccessState.NATIVE_MANAGER
        RootUtils.ManagerAccessKind.ROOT_ONLY -> ManagerAccessState.ROOT_ONLY
        RootUtils.ManagerAccessKind.NO_ROOT -> ManagerAccessState.NO_ROOT
        RootUtils.ManagerAccessKind.NATIVE_KERNEL_NO_MANAGER -> ManagerAccessState.NATIVE_KERNEL_NO_MANAGER
    }

internal fun sanitizeBuildPlanName(name: String, config: KernelBuildConfig): String =
    name.trim().ifBlank { defaultBuildPlanName(config) }.take(BUILD_PLAN_NAME_LIMIT)

internal fun defaultBuildPlanName(config: KernelBuildConfig): String {
    if (config.dynamicForm) {
        // The workflow the form dispatches is the only thing both sides agree on by name.
        return config.dynamicWorkflow.removeSuffix(".yml").ifBlank { "Build" }
    }
    if (config.buildTarget == BUILD_TARGET_ONEPLUS) {
        return listOf(KernelSupport.onePlusDeviceLabel(config.onePlusDeviceManifest), config.kernelsuVariant)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
    }
    if (config.buildTarget == BUILD_TARGET_CUSTOM_SOURCE) {
        val sourceName = config.sourceDeviceLabel.ifBlank {
            config.sourceUrl.substringAfterLast('/').removeSuffix(".git")
        }
        return listOf(sourceName, config.sourceRef, config.osPatchLevel)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
    }
    val android = config.androidVersion.removePrefix("android").ifBlank { config.androidVersion }
    return listOf("${config.kernelVersion}.${config.subLevel}", "Android $android", config.kernelsuVariant)
        .filter { it.isNotBlank() }
        .joinToString(" · ")
}

internal fun normalizeModuleCatalogUrl(url: String): String = url.trim().trimEnd('/')

internal fun String.moduleCatalogFallbackName(fallback: String = "Module repository"): String = trim()
    .trimEnd('/')
    .substringAfterLast('/')
    .removeSuffix(".git")
    .removeSuffix(".json")
    .ifBlank { fallback }

private fun MainViewModel.localizedBuildModuleRepoTitle(): String =
    when (LocaleHelper.getLanguage(getApplication())) {
        LocaleHelper.LANG_ZH -> "ABK 模块仓库"
        LocaleHelper.LANG_RU -> "Репозиторий модулей ABK"
        else -> "ABK Module Repo"
    }

private fun padBase64Url(value: String): String =
    value + "=".repeat((4 - value.length % 4) % 4)

private fun compressPlanPayload(bytes: ByteArray): ByteArray {
    val output = ByteArrayOutputStream()
    GZIPOutputStream(output).use { gzip -> gzip.write(bytes) }
    return output.toByteArray()
}

private fun decompressPlanPayload(bytes: ByteArray): ByteArray {
    val input = GZIPInputStream(ByteArrayInputStream(bytes))
    return input.use { it.readBytes() }
}

internal data class DecodedBuildPlanCode(
    val name: String,
    val config: KernelBuildConfig,
    val scope: BuildPlanShareScope
)

internal data class BuildPlanCodecMessages(
    val unsupportedVersion: String = "Unsupported plan code version",
    val tooManyModules: String = "External module count exceeds the limit",
    val tooManyKernelOptions: String = "Kernel option count exceeds the limit",
    val tooManyDefconfigs: String = "Defconfig count exceeds the limit",
    val negativeNumber: String = "Negative numbers can not be written to a plan code",
    val fieldTooLong: String = "Plan field is too long",
    val incomplete: String = "Plan code content is incomplete",
    val badNumber: String = "Plan code numeric field is invalid",
    val unknownData: String = "Plan code contains unrecognized data",
    val unsupportedShareType: String = "Unsupported plan share type"
)

internal fun encodeBuildPlanPayload(
    config: KernelBuildConfig,
    name: String,
    scope: BuildPlanShareScope,
    messages: BuildPlanCodecMessages = BuildPlanCodecMessages()
): ByteArray {
    val writer = BuildPlanBinaryWriter(messages)
    writer.writeByte(BUILD_PLAN_CODE_VERSION)
    writer.writeByte(scope.toWireValue())
    writer.writeString(name)
    if (scope == BuildPlanShareScope.FULL) {
        writer.writeString(config.androidVersion)
        writer.writeString(config.kernelVersion)
        writer.writeString(config.subLevel)
        writer.writeString(config.osPatchLevel)
        writer.writeString(config.revision)
        writer.writeString(config.buildTarget)
        writer.writeString(config.onePlusCpu)
        writer.writeString(config.onePlusDeviceManifest)
        writer.writeString(config.sourceUrl)
        writer.writeString(config.sourceRef)
        writer.writeString(config.sourceAccessMode)
        writer.writeVarInt(config.sourceDefconfigs.size)
        config.sourceDefconfigs.forEach(writer::writeString)
        writer.writeString(config.sourceDeviceLabel)
    }
    writer.writeByte(BUILD_PLAN_KSU_VARIANTS.indexOrZero(config.kernelsuVariant))
    writer.writeByte(BUILD_PLAN_KSU_BRANCHES.indexOrZero(config.kernelsuBranch))
    writer.writeByte(BUILD_PLAN_VIRTUALIZATION_OPTIONS.indexOrZero(config.virtualizationSupport))
    writer.writeVarInt(config.toBuildPlanFeatureMask())
    writer.writeString(config.version)
    writer.writeString(config.buildTime)
    writer.writeString(config.zramExtraAlgos)
    writer.writeString(config.customRef)
    val kernelOptions = config.customKernelOptions
        .mapNotNull { option ->
            val symbol = KernelSupport.normalizeCustomKernelSymbol(option.symbol)
            if (symbol.isBlank()) {
                null
            } else {
                CustomKernelOption(
                    symbol = symbol,
                    mode = CustomKernelOptionMode.normalize(option.mode),
                    rawValue = option.rawValue.trim(),
                    source = option.source.trim()
                )
            }
        }
        .take(BUILD_PLAN_MAX_KERNEL_OPTIONS)
    writer.writeVarInt(kernelOptions.size)
    kernelOptions.forEach { option ->
        writer.writeString(option.symbol)
        writer.writeByte(BUILD_PLAN_KERNEL_OPTION_MODES.indexOrZero(option.mode))
        writer.writeString(option.rawValue)
    }
    val modules = if (config.useCustomExternalModules) {
        config.customExternalModules
            .mapNotNull { module ->
                val url = module.url.trim()
                if (url.isBlank()) {
                    null
                } else {
                    CustomExternalModule(
                        url = url,
                        stage = CustomExternalModuleStage.normalize(module.stage),
                        entryKind = CustomExternalModuleEntryKind.normalize(module.entryKind),
                        groupRepoUrl = module.groupRepoUrl.trim(),
                        childId = module.childId.trim(),
                        childName = module.childName.trim(),
                        groupId = module.groupId.trim(),
                        groupName = module.groupName.trim(),
                        groupRole = module.groupRole.trim(),
                        groupDescription = module.groupDescription.trim()
                    )
                }
            }
            .take(BUILD_PLAN_MAX_MODULES)
    } else {
        emptyList()
    }
    writer.writeVarInt(modules.size)
    modules.forEach { module ->
        writer.writeString(module.url)
        writer.writeByte(BUILD_PLAN_MODULE_STAGES.indexOrZero(CustomExternalModuleStage.normalize(module.stage)))
        writer.writeString(CustomExternalModuleEntryKind.normalize(module.entryKind))
        writer.writeString(module.groupRepoUrl.trim())
        writer.writeString(module.childId.trim())
        writer.writeString(module.childName.trim())
        writer.writeString(module.groupId.trim())
        writer.writeString(module.groupName.trim())
        writer.writeString(module.groupRole.trim())
        writer.writeString(module.groupDescription.trim())
    }
    return writer.toByteArray()
}

internal fun decodeBuildPlanPayload(
    bytes: ByteArray,
    baseConfig: KernelBuildConfig,
    messages: BuildPlanCodecMessages = BuildPlanCodecMessages()
): DecodedBuildPlanCode {
    val payloadBytes = if (bytes.size >= 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()) {
        decompressPlanPayload(bytes)
    } else {
        bytes
    }
    val reader = BuildPlanBinaryReader(payloadBytes, messages)
    val version = reader.readByte()
    require(version in BUILD_PLAN_MIN_SUPPORTED_VERSION..BUILD_PLAN_CODE_VERSION) { messages.unsupportedVersion }
    val scope = buildPlanShareScopeFromWireValue(reader.readByte(), messages)
    val name = reader.readString()
    val versionBase = if (scope == BuildPlanShareScope.FULL) {
        val androidVersion = reader.readString()
        val kernelVersion = reader.readString()
        val subLevel = reader.readString()
        val osPatchLevel = reader.readString()
        val revision = reader.readString()
        if (version >= BUILD_PLAN_ONEPLUS_FIELDS_VERSION) {
            val targetBase = baseConfig.copy(
                androidVersion = androidVersion,
                kernelVersion = kernelVersion,
                subLevel = subLevel,
                osPatchLevel = osPatchLevel,
                revision = revision,
                buildTarget = reader.readString(),
                onePlusCpu = reader.readString(),
                onePlusDeviceManifest = reader.readString()
            )
            if (version >= BUILD_PLAN_CUSTOM_SOURCE_FIELDS_VERSION) {
                val sourceUrl = reader.readString()
                val sourceRef = reader.readString()
                val sourceAccessMode = reader.readString()
                val defconfigCount = reader.readVarInt()
                require(defconfigCount in 0..BUILD_PLAN_MAX_DEFCONFIGS) { messages.tooManyDefconfigs }
                val sourceDefconfigs = List(defconfigCount) { reader.readString() }
                targetBase.copy(
                    sourceUrl = sourceUrl,
                    sourceRef = sourceRef,
                    sourceAccessMode = sourceAccessMode,
                    sourceDefconfigs = sourceDefconfigs,
                    sourceDeviceLabel = reader.readString()
                )
            } else {
                targetBase
            }
        } else {
            baseConfig.copy(
                androidVersion = androidVersion,
                kernelVersion = kernelVersion,
                subLevel = subLevel,
                osPatchLevel = osPatchLevel,
                revision = revision
            )
        }
    } else {
        baseConfig
    }
    val ksuVariant = BUILD_PLAN_KSU_VARIANTS.valueOrDefault(reader.readByte(), versionBase.kernelsuVariant)
    val rawKsuBranchWire = reader.readByte()
    val ksuBranch = when {
        version < BUILD_PLAN_KSU_BRANCH_V5_VERSION && rawKsuBranchWire == 2 ->
            KSU_BRANCH_CUSTOM
        else ->
            BUILD_PLAN_KSU_BRANCHES.valueOrDefault(rawKsuBranchWire, versionBase.kernelsuBranch)
    }
    val virtualizationSupport = BUILD_PLAN_VIRTUALIZATION_OPTIONS.valueOrDefault(
        reader.readByte(),
        versionBase.virtualizationSupport
    )
    val featureMask = reader.readVarInt()
    val versionName = reader.readString()
    val buildTime = reader.readString()
    val zramExtraAlgos = reader.readString()
    if (version < BUILD_PLAN_NYASU_VERSION) {
        // 版本 9 起不再有 KPM 密码字段；旧分享码仍保留这一段，读出后丢弃。
        reader.readString()
    }
    val customRef = if (version >= BUILD_PLAN_CUSTOM_REF_VERSION) {
        reader.readString()
    } else {
        ""
    }
    val kernelOptions = if (version >= BUILD_PLAN_KERNEL_OPTIONS_VERSION) {
        val count = reader.readVarInt()
        require(count in 0..BUILD_PLAN_MAX_KERNEL_OPTIONS) { messages.tooManyKernelOptions }
        List(count) {
            CustomKernelOption(
                symbol = reader.readString().trim(),
                mode = BUILD_PLAN_KERNEL_OPTION_MODES.valueOrDefault(
                    reader.readByte(),
                    CustomKernelOptionMode.IGNORE
                ),
                rawValue = reader.readString().trim()
            )
        }
    } else {
        emptyList()
    }
    val moduleCount = reader.readVarInt()
    require(moduleCount in 0..BUILD_PLAN_MAX_MODULES) { messages.tooManyModules }
    val modules = List(moduleCount) {
        val url = reader.readString().trim()
        val stage = BUILD_PLAN_MODULE_STAGES.valueOrDefault(
            reader.readByte(),
            CustomExternalModuleStage.AFTER_PATCH
        )
        if (version >= BUILD_PLAN_MODULE_METADATA_VERSION) {
            CustomExternalModule(
                url = url,
                stage = stage,
                entryKind = CustomExternalModuleEntryKind.normalize(reader.readString()),
                groupRepoUrl = reader.readString().trim(),
                childId = reader.readString().trim(),
                childName = reader.readString().trim(),
                groupId = reader.readString().trim(),
                groupName = reader.readString().trim(),
                groupRole = reader.readString().trim(),
                groupDescription = reader.readString().trim()
            )
        } else {
            CustomExternalModule(
                url = url,
                stage = stage
            )
        }
    }.filter { it.url.isNotBlank() }
    reader.requireFullyRead()
    val merged = versionBase.copy(
        kernelsuVariant = ksuVariant,
        kernelsuBranch = ksuBranch,
        version = versionName,
        buildTime = buildTime,
        useZram = featureMask.hasBuildPlanFlag(0),
        useBbg = featureMask.hasBuildPlanFlag(1),
        useDdk = featureMask.hasBuildPlanFlag(2),
        useNtsync = featureMask.hasBuildPlanFlag(3),
        useNetworking = featureMask.hasBuildPlanFlag(4),
        useRekernel = featureMask.hasBuildPlanFlag(6),
        suppOp = featureMask.hasBuildPlanFlag(8),
        zramFullAlgo = featureMask.hasBuildPlanFlag(9),
        zramExtraAlgos = zramExtraAlgos,
        customRef = customRef,
        virtualizationSupport = virtualizationSupport,
        customKernelOptions = kernelOptions,
        useCustomExternalModules = featureMask.hasBuildPlanFlag(10),
        customExternalModules = modules,
        onePlusUseLz4kd = featureMask.hasBuildPlanFlag(11),
        onePlusUseBbr = featureMask.hasBuildPlanFlag(12),
        onePlusUseProxyOptimization = featureMask.hasBuildPlanFlag(13),
        onePlusUseUnicodeBypass = featureMask.hasBuildPlanFlag(14)
    )
    return DecodedBuildPlanCode(
        name = name,
        config = KernelSupport.normalize(merged),
        scope = scope
    )
}

private class BuildPlanBinaryWriter(
    private val messages: BuildPlanCodecMessages
) {
    private val output = ByteArrayOutputStream()

    fun writeByte(value: Int) {
        output.write(value and 0xff)
    }

    fun writeVarInt(value: Int) {
        require(value >= 0) { messages.negativeNumber }
        var remaining = value
        do {
            var byteValue = remaining and 0x7f
            remaining = remaining ushr 7
            if (remaining != 0) byteValue = byteValue or 0x80
            writeByte(byteValue)
        } while (remaining != 0)
    }

    fun writeString(value: String) {
        val bytes = value.toByteArray(StandardCharsets.UTF_8)
        require(bytes.size <= BUILD_PLAN_MAX_STRING_BYTES) { messages.fieldTooLong }
        writeVarInt(bytes.size)
        output.write(bytes)
    }

    fun toByteArray(): ByteArray = output.toByteArray()
}

private class BuildPlanBinaryReader(
    private val bytes: ByteArray,
    private val messages: BuildPlanCodecMessages
) {
    private var position = 0

    fun readByte(): Int {
        require(position < bytes.size) { messages.incomplete }
        return bytes[position++].toInt() and 0xff
    }

    fun readVarInt(): Int {
        var result = 0
        var shift = 0
        while (shift <= 28) {
            val byteValue = readByte()
            result = result or ((byteValue and 0x7f) shl shift)
            if (byteValue and 0x80 == 0) return result
            shift += 7
        }
        throw IllegalArgumentException(messages.badNumber)
    }

    fun readString(): String {
        val length = readVarInt()
        require(length in 0..BUILD_PLAN_MAX_STRING_BYTES) { messages.fieldTooLong }
        require(position + length <= bytes.size) { messages.incomplete }
        val value = String(bytes, position, length, StandardCharsets.UTF_8)
        position += length
        return value
    }

    fun requireFullyRead() {
        require(position == bytes.size) { messages.unknownData }
    }
}

private fun BuildPlanShareScope.toWireValue(): Int = when (this) {
    BuildPlanShareScope.FULL -> 0
    BuildPlanShareScope.FEATURES_ONLY -> 1
}

private fun KernelBuildConfig.toBuildPlanFeatureMask(): Int {
    var mask = 0
    fun set(bit: Int, enabled: Boolean) {
        if (enabled) mask = mask or (1 shl bit)
    }
    set(0, useZram)
    set(1, useBbg)
    set(2, useDdk)
    set(3, useNtsync)
    set(4, useNetworking)
    // 位 5（KPM）与位 7（SUSFS）自版本 9 起停用；编号保留，避免高位整体位移。
    set(6, useRekernel)
    set(8, suppOp)
    set(9, zramFullAlgo)
    set(10, useCustomExternalModules)
    set(11, onePlusUseLz4kd)
    set(12, onePlusUseBbr)
    set(13, onePlusUseProxyOptimization)
    set(14, onePlusUseUnicodeBypass)
    return mask
}

private fun Int.hasBuildPlanFlag(bit: Int): Boolean = this and (1 shl bit) != 0

private fun List<String>.indexOrZero(value: String): Int =
    indexOf(value).takeIf { it >= 0 } ?: 0

private fun List<String>.valueOrDefault(index: Int, fallback: String): String =
    getOrNull(index) ?: fallback

private fun buildPlanShareScopeFromWireValue(
    value: Int,
    messages: BuildPlanCodecMessages = BuildPlanCodecMessages()
): BuildPlanShareScope = when (value) {
    0 -> BuildPlanShareScope.FULL
    1 -> BuildPlanShareScope.FEATURES_ONLY
    else -> throw IllegalArgumentException(messages.unsupportedShareType)
}

private val CUSTOM_KERNEL_OPTION_DISABLED_LINE =
    Regex("^#\\s*CONFIG_([A-Za-z0-9_]+)\\s+is\\s+not\\s+set$", RegexOption.IGNORE_CASE)

private val CUSTOM_KERNEL_OPTION_ASSIGNED_LINE =
    Regex("^(CONFIG_[A-Za-z0-9_]+)=(.+)$")

private val CUSTOM_KERNEL_OPTION_BARE_LINE =
    Regex("^(CONFIG_[A-Za-z0-9_]+|[A-Za-z0-9_]+)$")

private data class ParsedCustomKernelOptionLine(
    val option: CustomKernelOption?,
    val skipped: Boolean
)

// Unescapes backslash escapes (\" and \\) in a RAW kconfig assignment value so that
// e.g. CONFIG_LOCALVERSION=\"-abk\" is stored as "-abk" rather than the escaped form.
private fun unescapeRawKernelOptionValue(value: String): String {
    if (!value.contains('\\')) return value
    val sb = StringBuilder(value.length)
    var i = 0
    while (i < value.length) {
        val c = value[i]
        if (c == '\\' && i + 1 < value.length) {
            when (val next = value[i + 1]) {
                '"' -> sb.append('"')
                '\\' -> sb.append('\\')
                else -> {
                    sb.append(c)
                    sb.append(next)
                }
            }
            i += 2
        } else {
            sb.append(c)
            i++
        }
    }
    return sb.toString()
}

private fun parseCustomKernelOptionLine(line: String): ParsedCustomKernelOptionLine {
    val clean = line.trim().replace("\r", "")
    if (clean.isBlank()) return ParsedCustomKernelOptionLine(option = null, skipped = true)
    if (clean.startsWith("#") && !clean.startsWith("# CONFIG_", ignoreCase = true)) {
        return ParsedCustomKernelOptionLine(option = null, skipped = true)
    }

    CUSTOM_KERNEL_OPTION_DISABLED_LINE.matchEntire(clean)?.let { match ->
        val symbol = KernelSupport.normalizeCustomKernelSymbol("CONFIG_${match.groupValues[1]}")
        require(symbol.isNotBlank()) { "Invalid kernel option symbol: $clean" }
        return ParsedCustomKernelOptionLine(
            option = CustomKernelOption(symbol = symbol, mode = CustomKernelOptionMode.DISABLED),
            skipped = false
        )
    }

    CUSTOM_KERNEL_OPTION_ASSIGNED_LINE.matchEntire(clean)?.let { match ->
        val symbol = KernelSupport.normalizeCustomKernelSymbol(match.groupValues[1])
        require(symbol.isNotBlank()) { "Invalid kernel option symbol: $clean" }
        val value = match.groupValues[2].trim()
        val mode = when (value.lowercase()) {
            "y" -> CustomKernelOptionMode.ENABLED_Y
            "m" -> CustomKernelOptionMode.ENABLED_M
            "n" -> CustomKernelOptionMode.DISABLED
            else -> CustomKernelOptionMode.RAW
        }
        return ParsedCustomKernelOptionLine(
            option = CustomKernelOption(
                symbol = symbol,
                mode = mode,
                rawValue = if (mode == CustomKernelOptionMode.RAW) unescapeRawKernelOptionValue(value) else ""
            ),
            skipped = false
        )
    }

    CUSTOM_KERNEL_OPTION_BARE_LINE.matchEntire(clean)?.let { match ->
        val symbol = KernelSupport.normalizeCustomKernelSymbol(match.groupValues[1])
        require(symbol.isNotBlank()) { "Invalid kernel option symbol: $clean" }
        return ParsedCustomKernelOptionLine(
            option = CustomKernelOption(symbol = symbol, mode = CustomKernelOptionMode.IGNORE),
            skipped = false
        )
    }

    throw IllegalArgumentException("Unsupported kernel option line: $clean")
}

internal fun parseCustomKernelOptionsText(text: String): CustomKernelOptionsImportResult {
    val merged = linkedMapOf<String, CustomKernelOption>()
    var skippedCount = 0
    var duplicateCount = 0

    text.lineSequence().forEach { rawLine ->
        val parsed = parseCustomKernelOptionLine(rawLine)
        if (parsed.skipped) {
            skippedCount += 1
            return@forEach
        }
        val option = parsed.option ?: return@forEach
        if (merged.containsKey(option.symbol)) duplicateCount += 1
        merged.remove(option.symbol)
        merged[option.symbol] = option
    }

    val options = KernelSupport.normalizeCustomKernelOptions(merged.values.toList())
    return CustomKernelOptionsImportResult(
        options = options,
        importedCount = options.size,
        skippedCount = skippedCount,
        duplicateCount = duplicateCount
    )
}

internal fun summarizeCustomKernelOptions(options: List<CustomKernelOption>): CustomKernelOptionSummary {
    var enabled = 0
    var disabled = 0
    var ignored = 0
    options.forEach { option ->
        when (CustomKernelOptionMode.normalize(option.mode)) {
            CustomKernelOptionMode.ENABLED_Y,
            CustomKernelOptionMode.ENABLED_M,
            CustomKernelOptionMode.RAW -> enabled += 1
            CustomKernelOptionMode.DISABLED -> disabled += 1
            else -> ignored += 1
        }
    }
    return CustomKernelOptionSummary(
        total = options.size,
        enabled = enabled,
        disabled = disabled,
        ignored = ignored
    )
}

internal fun mergeCustomKernelOptions(
    options: List<CustomKernelOption>,
    updates: List<CustomKernelOption>
): List<CustomKernelOption> {
    if (updates.isEmpty()) return options
    return KernelSupport.normalizeCustomKernelOptions(options + updates)
}

internal fun removeCustomKernelOptionsAtIndices(
    options: List<CustomKernelOption>,
    indices: Collection<Int>
): List<CustomKernelOption> {
    if (options.isEmpty() || indices.isEmpty()) return options
    val targetIndices = indices.filter { it in options.indices }.toSet()
    if (targetIndices.isEmpty()) return options
    return options.filterIndexed { index, _ ->
        index !in targetIndices
    }
}

internal fun CustomKernelOption.toWorkflowLine(): String? {
    val symbol = KernelSupport.normalizeCustomKernelSymbol(symbol)
    if (symbol.isBlank()) return null
    return when (CustomKernelOptionMode.normalize(mode)) {
        CustomKernelOptionMode.ENABLED_Y -> "$symbol=y"
        CustomKernelOptionMode.ENABLED_M -> "$symbol=m"
        CustomKernelOptionMode.DISABLED -> "# $symbol is not set"
        CustomKernelOptionMode.RAW -> rawValue.trim().takeIf { it.isNotBlank() }?.let { "$symbol=$it" }
        else -> null
    }
}

private const val LATE_FAILED_ARTIFACT_POLL_ATTEMPTS = 6
private const val LATE_FAILED_ARTIFACT_POLL_INTERVAL_MS = 5_000L

private const val BUILD_PLAN_CODE_PREFIX = "ABKP2:"
private const val BUILD_PLAN_LEGACY_CODE_PREFIX = "ABKP1:"
private const val BUILD_PLAN_CODE_VERSION = 9
private const val BUILD_PLAN_MIN_SUPPORTED_VERSION = 2
private const val BUILD_PLAN_CUSTOM_REF_VERSION = 3
private const val BUILD_PLAN_ONEPLUS_FIELDS_VERSION = 4
private const val BUILD_PLAN_KSU_BRANCH_V5_VERSION = 5
private const val BUILD_PLAN_MODULE_METADATA_VERSION = 6
private const val BUILD_PLAN_KERNEL_OPTIONS_VERSION = 7
private const val BUILD_PLAN_CUSTOM_SOURCE_FIELDS_VERSION = 8
private const val BUILD_PLAN_NYASU_VERSION = 9
private const val BUILD_PLAN_NAME_LIMIT = 80
private const val BUILD_PLAN_MAX_STRING_BYTES = 4096
private const val BUILD_PLAN_MAX_MODULES = 32
private const val BUILD_PLAN_MAX_KERNEL_OPTIONS = 256
private const val BUILD_PLAN_MAX_DEFCONFIGS = 128
private const val OFFICIAL_BUILD_MODULE_CATALOG_ID = "official-abk-module-catalog"
private const val OFFICIAL_BUILD_MODULE_CATALOG_URL = "https://github.com/xingguangcuican6666/ABK_repo"

// 索引表只追加不改位：旧分享码的 0/1/2 曾代表 Official/SukiSU/BakaSU，解码后由
// KernelSupport.normalizeKsuVariant() 归一到 NyaSU；编码侧只会写入 None(3) / NyaSU(4)。
private val BUILD_PLAN_KSU_VARIANTS = listOf("Official", "SukiSU", "BakaSU", "None", "NyaSU")
private val BUILD_PLAN_KSU_BRANCHES = KSU_BRANCH_BUILD_PLAN_OPTIONS
private val BUILD_PLAN_VIRTUALIZATION_OPTIONS = listOf("off", "on", "678", "123", "345")
private val BUILD_PLAN_MODULE_STAGES = listOf(
    CustomExternalModuleStage.AFTER_PATCH,
    CustomExternalModuleStage.BEFORE_BUILD
)
private val BUILD_PLAN_KERNEL_OPTION_MODES = CustomKernelOptionMode.options

private const val BUILD_SUMMARY_STEP_NAME = "\u6784\u5efa\u4fe1\u606f\u6458\u8981"
private const val BUILD_SUMMARY_HEADER = "\u5185\u6838\u6784\u5efa\u914d\u7f6e\u6458\u8981"
private const val BUILD_SUMMARY_ANDROID_VERSION_LINE = "Android \u7248\u672c"
private const val SUMMARY_LABEL_ANDROID_VERSION = "android\u7248\u672c"
private const val SUMMARY_LABEL_KERNEL_VERSION = "\u5185\u6838\u7248\u672c"
private const val SUMMARY_LABEL_SUB_LEVEL = "\u5b50\u7248\u672c\u53f7"
private const val SUMMARY_LABEL_PATCH_LEVEL = "\u8865\u4e01\u7ea7\u522b"
private const val SUMMARY_LABEL_KSU_VARIANT = "ksu\u53d8\u4f53"
private const val SUMMARY_LABEL_KSU_BRANCH = "ksu\u5206\u652f"
private const val SUMMARY_LABEL_BUILD_TIME = "\u6784\u5efa\u65f6\u95f4"
private const val SUMMARY_LABEL_ZRAM = "zram\u589e\u5f3a"
private const val SUMMARY_LABEL_ZRAM_FULL_ALGO = "zram\u5b8c\u6574\u7b97\u6cd5"
private const val SUMMARY_LABEL_ZRAM_EXTRA_ALGOS = "zram\u989d\u5916\u7b97\u6cd5"
private const val SUMMARY_LABEL_BBG = "bbg\u8865\u4e01"
private const val SUMMARY_LABEL_NTSYNC = "ntsync\u8865\u4e01"
private const val SUMMARY_LABEL_NETWORKING = "networking\u589e\u5f3a"
private const val SUMMARY_LABEL_NETWORKING_TYPO = "networing\u589e\u5f3a"
private const val SUMMARY_LABEL_VIRTUALIZATION = "\u865a\u62df\u5316\u652f\u6301"
private const val SUMMARY_LABEL_CUSTOM_INJECTION = "\u81ea\u5b9a\u4e49\u6ce8\u5165"
private const val SUMMARY_VALUE_NONE_ZH = "\u65e0"
private const val PREBUILT_TERM_ZH = "\u9884\u7f16\u8bd1"
private const val KERNEL_IMAGE_TERM_ZH = "\u5185\u6838\u955c\u50cf"
private const val FLASH_PACKAGE_TERM_ZH = "\u5237\u5199\u5305"

internal fun parseBuildParameterSummary(
    logs: String,
    runId: Long,
    run: WorkflowRun?,
    emptyValue: String = SUMMARY_VALUE_NONE_ZH
): BuildParameterSummary? {
    val values = mutableMapOf<String, String>()
    val extraRows = linkedMapOf<String, String>()
    var summarySeen = false
    logs.lineSequence()
        .map(::cleanBuildSummaryLogLine)
        .forEach { line ->
            if (line.contains(BUILD_SUMMARY_HEADER)) {
                summarySeen = true
                return@forEach
            }
            if (!summarySeen && !line.contains(BUILD_SUMMARY_ANDROID_VERSION_LINE)) return@forEach
            if (summarySeen && values.isNotEmpty() && line.all { it == '=' || it.isWhitespace() }) return@forEach

            val separator = listOf(line.indexOf(':'), line.indexOf('：'))
                .filter { it >= 0 }
                .minOrNull() ?: return@forEach
            val label = line.substring(0, separator).trim()
            val value = line.substring(separator + 1).trim()
            val key = normalizeBuildSummaryLabel(label)
            if (key != null) {
                values[key] = value.ifBlank { emptyValue }
            } else if (isBuildSummaryExtraLabel(label)) {
                extraRows[label] = value.ifBlank { emptyValue }
            }
        }
    if (values.isEmpty() && extraRows.isEmpty()) return null

    return BuildParameterSummary(
        runId = runId,
        runNumber = run?.runNumber ?: 0,
        runTitle = run?.displayTitle ?: run?.name.orEmpty(),
        runCreatedAt = run?.createdAt.orEmpty(),
        runHtmlUrl = run?.htmlUrl.orEmpty(),
        androidVersion = values["androidVersion"].orEmpty(),
        kernelVersion = values["kernelVersion"].orEmpty(),
        subLevel = values["subLevel"].orEmpty(),
        osPatchLevel = values["osPatchLevel"].orEmpty(),
        ksuVariant = values["ksuVariant"].orEmpty(),
        ksuBranch = values["ksuBranch"].orEmpty(),
        buildTime = values["buildTime"].orEmpty(),
        zramEnabled = values["zramEnabled"].orEmpty(),
        zramFullAlgo = values["zramFullAlgo"].orEmpty(),
        zramExtraAlgos = values["zramExtraAlgos"].orEmpty(),
        bbgEnabled = values["bbgEnabled"].orEmpty(),
        ddkLsm = values["ddkLsm"].orEmpty(),
        ntsyncEnabled = values["ntsyncEnabled"].orEmpty(),
        networkingEnabled = values["networkingEnabled"].orEmpty(),
        reKernelEnabled = values["reKernelEnabled"].orEmpty(),
        virtualizationSupport = values["virtualizationSupport"].orEmpty(),
        customInjection = values["customInjection"].orEmpty(),
        stockConfig = values["stockConfig"].orEmpty(),
        extraRows = extraRows
    )
}

/**
 * Restores summaries saved by an older build. Gson writes null for a String property the stored
 * JSON does not carry and skips the Kotlin default on construction, so a summary stored before a
 * field existed comes back with a null in a non-null String. Read the tree and fill the defaults.
 */
internal fun parseStoredBuildParameterSummaries(json: String?): List<BuildParameterSummary> {
    if (json.isNullOrBlank()) return emptyList()
    return runCatching {
        val element = JsonParser.parseString(json)
        if (!element.isJsonArray) return@runCatching emptyList()
        element.asJsonArray.mapNotNull { item ->
            val fields = item.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
            BuildParameterSummary(
                runId = fields.jsonField("runId")?.asLongOrNull() ?: return@mapNotNull null,
                runNumber = fields.jsonField("runNumber")?.asIntOrNull() ?: 0,
                runTitle = fields.jsonField("runTitle")?.asStringOrNull().orEmpty(),
                runCreatedAt = fields.jsonField("runCreatedAt")?.asStringOrNull().orEmpty(),
                runHtmlUrl = fields.jsonField("runHtmlUrl")?.asStringOrNull().orEmpty(),
                androidVersion = fields.jsonField("androidVersion")?.asStringOrNull().orEmpty(),
                kernelVersion = fields.jsonField("kernelVersion")?.asStringOrNull().orEmpty(),
                subLevel = fields.jsonField("subLevel")?.asStringOrNull().orEmpty(),
                osPatchLevel = fields.jsonField("osPatchLevel")?.asStringOrNull().orEmpty(),
                ksuVariant = fields.jsonField("ksuVariant")?.asStringOrNull().orEmpty(),
                ksuBranch = fields.jsonField("ksuBranch")?.asStringOrNull().orEmpty(),
                buildTime = fields.jsonField("buildTime")?.asStringOrNull().orEmpty(),
                zramEnabled = fields.jsonField("zramEnabled")?.asStringOrNull().orEmpty(),
                zramFullAlgo = fields.jsonField("zramFullAlgo")?.asStringOrNull().orEmpty(),
                zramExtraAlgos = fields.jsonField("zramExtraAlgos")?.asStringOrNull().orEmpty(),
                bbgEnabled = fields.jsonField("bbgEnabled")?.asStringOrNull().orEmpty(),
                ddkLsm = fields.jsonField("ddkLsm")?.asStringOrNull().orEmpty(),
                ntsyncEnabled = fields.jsonField("ntsyncEnabled")?.asStringOrNull().orEmpty(),
                networkingEnabled = fields.jsonField("networkingEnabled")?.asStringOrNull().orEmpty(),
                patchModules = fields.jsonField("patchModules")?.asStringOrNull().orEmpty(),
                reKernelEnabled = fields.jsonField("reKernelEnabled")?.asStringOrNull().orEmpty(),
                virtualizationSupport = fields.jsonField("virtualizationSupport")?.asStringOrNull().orEmpty(),
                customInjection = fields.jsonField("customInjection")?.asStringOrNull().orEmpty(),
                stockConfig = fields.jsonField("stockConfig")?.asStringOrNull().orEmpty(),
                source = fields.jsonField("source")?.asStringOrNull()?.takeIf { it.isNotBlank() }
                    ?: "workflow_log",
                extraRows = fields.jsonField("extraRows")
                    ?.takeIf { it.isJsonObject }
                    ?.asJsonObject
                    ?.entrySet()
                    ?.mapNotNull { (key, value) -> value.asStringOrNull()?.let { key to it } }
                    ?.toMap(),
            )
        }
    }.getOrDefault(emptyList())
}

// JsonObject is a Map, so getOrNull() already means something else there; give the
// null-tolerant field lookup its own name to keep the tree read unambiguous.
private fun JsonObject.jsonField(name: String): JsonElement? =
    get(name)?.takeUnless { it.isJsonNull }

private fun JsonElement.asStringOrNull(): String? =
    if (isJsonPrimitive && asJsonPrimitive.isString) asString else null

private fun JsonElement.asLongOrNull(): Long? =
    if (isJsonPrimitive && asJsonPrimitive.isNumber) asLong else null

private fun JsonElement.asIntOrNull(): Int? =
    if (isJsonPrimitive && asJsonPrimitive.isNumber) asInt else null

private fun cleanBuildSummaryLogLine(line: String): String {
    val withoutAnsi = line.replace(Regex("\u001B\\[[;\\d]*[ -/]*[@-~]"), "")
    return withoutAnsi
        .replace(Regex("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(?:\\.\\d+)?Z\\s+"), "")
        .trim()
}

private fun normalizeBuildSummaryLabel(label: String): String? {
    val compact = label.replace(Regex("\\s+"), "").lowercase()
    return when {
        compact.contains(SUMMARY_LABEL_ANDROID_VERSION) -> "androidVersion"
        compact.contains(SUMMARY_LABEL_KERNEL_VERSION) -> "kernelVersion"
        compact.contains(SUMMARY_LABEL_SUB_LEVEL) -> "subLevel"
        compact.contains(SUMMARY_LABEL_PATCH_LEVEL) -> "osPatchLevel"
        compact.contains(SUMMARY_LABEL_KSU_VARIANT) -> "ksuVariant"
        compact.contains(SUMMARY_LABEL_KSU_BRANCH) -> "ksuBranch"
        compact.contains(SUMMARY_LABEL_BUILD_TIME) -> "buildTime"
        compact.contains(SUMMARY_LABEL_ZRAM) -> "zramEnabled"
        compact.contains(SUMMARY_LABEL_ZRAM_FULL_ALGO) -> "zramFullAlgo"
        compact.contains(SUMMARY_LABEL_ZRAM_EXTRA_ALGOS) -> "zramExtraAlgos"
        compact.contains(SUMMARY_LABEL_BBG) -> "bbgEnabled"
        compact.contains("ddklsm") -> "ddkLsm"
        compact.contains(SUMMARY_LABEL_NTSYNC) -> "ntsyncEnabled"
        compact.contains(SUMMARY_LABEL_NETWORKING) || compact.contains(SUMMARY_LABEL_NETWORKING_TYPO) -> "networkingEnabled"
        compact.contains("re-kernel") || compact.contains("rekernel") -> "reKernelEnabled"
        compact.contains(SUMMARY_LABEL_VIRTUALIZATION) -> "virtualizationSupport"
        compact.contains(SUMMARY_LABEL_CUSTOM_INJECTION) -> "customInjection"
        compact.contains("stockconfig") -> "stockConfig"
        else -> null
    }
}

private fun isBuildSummaryExtraLabel(label: String): Boolean {
    val compact = label.replace(Regex("\\s+"), "").lowercase()
    return compact in setOf(
        "构建目标",
        "机型配置",
        "cpu分支",
        "手机型号",
        "上游xml",
        "unicode绕过"
    )
}

private fun detectRecommendedBuildConfig(): KernelBuildConfig? {
    val kernelVersion = RootUtils.getKernelVersion()
    if (kernelVersion.isBlank() || kernelVersion.equals("Unknown", ignoreCase = true)) return null
    return KernelSupport.recommendedFromKernel(kernelVersion)
}

internal fun prebuiltGkiReleaseFromGitHub(release: GitHubReleaseSummary): PrebuiltGkiRelease {
    val fallbackId = release.tagName.hashCode().toLong().let { if (it < 0) -it else it }
    return PrebuiltGkiRelease(
        id = if (release.id != 0L) release.id else fallbackId,
        apiId = release.id,
        tagName = release.tagName,
        name = release.name?.takeIf { it.isNotBlank() } ?: release.tagName,
        htmlUrl = release.htmlUrl,
        publishedAt = release.publishedAt.orEmpty(),
        body = release.body.orEmpty(),
        assetCount = 0,
        ksuVariant = prebuiltGkiReleaseKsuVariant(release.body.orEmpty())
    )
}

internal fun prebuiltGkiAssetsFromReleaseAssets(
    release: PrebuiltGkiRelease,
    assets: List<ReleaseAsset>
): List<PrebuiltGkiAsset> =
    assets.map { asset ->
        val fallbackId = "${release.tagName}/${asset.name}".hashCode().toLong().let {
            if (it < 0) -it else it
        }
        PrebuiltGkiAsset(
            id = if (asset.id != 0L) asset.id else fallbackId,
            name = asset.name,
            sizeBytes = asset.size,
            browserDownloadUrl = asset.browserDownloadUrl,
            contentType = asset.contentType,
            releaseTag = release.tagName,
            releaseName = release.name,
            releaseHtmlUrl = release.htmlUrl,
            publishedAt = release.publishedAt,
            releaseBody = release.body
        )
    }

internal fun prebuiltGkiReleaseComparator(): Comparator<PrebuiltGkiRelease> =
    compareByDescending<PrebuiltGkiRelease> { it.publishedAt }
        .thenBy { it.name }

/**
 * 这个 Release 是不是"预编译内核"，而不是 App 自己的安装包发布。
 *
 * 判定只看 tag / 标题 / 正文里是否出现内核镜像的实据，并且**绝不**接受 App 发布——
 * App 发布正文里写"修复 GKI 刷写"之类的话，早先的实现就是因为把这种说明当证据，
 * 让 `app_v1.2.9`、`app_v1.2.7` 这类安装包混进了预编译列表。
 */
internal fun isPrebuiltGkiReleaseCandidate(release: GitHubReleaseSummary): Boolean {
    val tag = release.tagName.lowercase().replace('_', '-').trim()
    // App / CLI / WSL 发布用固定 tag 前缀；它们是本仓库自己的交付物，不是内核。
    if (tag.startsWith("app")) return false
    if (tag.startsWith("v1.") || tag.startsWith("v0.") || tag.startsWith("wsl")) return false

    val title = release.name.orEmpty()
        .lowercase()
        .replace('_', ' ')
    val haystack = "$tag $title"
    // 标题要能说明它装的是内核："AnyBase Kernel 全属性矩阵 …" / "Prebuilt GKI …"。
    val kernelTitleTerms = listOf(
        "kernel",
        KERNEL_IMAGE_TERM_ZH,
        "gki",
        "prebuilt",
        "pre-built",
        PREBUILT_TERM_ZH,
        "anykernel",
        "ak3",
        FLASH_PACKAGE_TERM_ZH
    )
    return kernelTitleTerms.any { haystack.contains(it) }
}

/**
 * 全属性矩阵 Release 的 asset 名形如
 * `android14-6.1.162-2026-03-AnyKernel3.zip.bundle.zip`；账号只是签名/清单的外壳，
 * 真正的载荷在内层 zip 里。返回展示用的目标名（去掉外壳、后缀和刷写形态）。
 */
internal fun prebuiltGkiAssetTarget(name: String): String {
    val stem = prebuiltGkiAssetStem(name)
    if (prebuiltGkiTargetParts(stem).first.isNotBlank()) return stem
    // `-boot-gz` must be tried before `-boot`, or the stem keeps a stray `-gz`.
    return PREBUILT_GKI_VARIANT_SUFFIXES.firstNotNullOfOrNull { suffix ->
        stem.takeIf { it.endsWith(suffix) }?.dropLast(suffix.length)
            ?.takeIf { prebuiltGkiTargetParts(it).first.isNotBlank() }
    } ?: stem
}

/** The file name without the signature shell and extension: `…-AnyKernel3.zip.bundle.zip` → `…-AnyKernel3`. */
private fun prebuiltGkiAssetStem(name: String): String {
    var base = name.trim()
    if (base.endsWith(".bundle.zip", ignoreCase = true)) base = base.dropLast(".bundle.zip".length)
    return base.removeSuffix(".zip").removeSuffix(".img")
}

/** "android14-6.1.162-2026-03" → ["android14", "6.1.162", "2026-03"]；不合格式返回空串。 */
internal fun prebuiltGkiTargetParts(target: String): Triple<String, String, String> {
    val match = Regex("""^(android\d+)-([0-9][0-9.]*)(?:-(\d{4}-\d{2}))?$""").find(target.trim())
        ?: return Triple("", "", "")
    return Triple(match.groupValues[1], match.groupValues[2], match.groupValues[3])
}

internal val PREBUILT_GKI_VARIANTS = listOf("AnyKernel3", "boot", "boot-gz", "boot-lz4")

/** Longest suffix first: `-boot-gz` would otherwise be read as `-boot`. */
private val PREBUILT_GKI_VARIANT_SUFFIXES = listOf("-AnyKernel3", "-boot-gz", "-boot-lz4", "-boot")

/** 驱动/子工程这类不是内核镜像的载荷，不列进"预编译 GKI"，避免把整仓当刷写包。 */
private val NON_KERNEL_ASSET_TERMS = listOf("ksud", "manager", "driver", "susfs", "magisk", "kpm")

/** 同一套内核的四种刷写形态，按"推荐先用 AnyKernel3"的固定次序排。 */
internal fun prebuiltGkiAssetVariant(name: String): String {
    val stem = prebuiltGkiAssetStem(name)
    return when {
        stem.endsWith("-AnyKernel3") || stem.endsWith("AnyKernel3") -> "AnyKernel3"
        stem.endsWith("-boot-gz") -> "boot-gz"
        stem.endsWith("-boot-lz4") -> "boot-lz4"
        stem.endsWith("-boot") -> "boot"
        else -> ""
    }
}

/**
 * 把一套目标（同一 android / 内核版本 / 补丁级别）的 asset 收成一组。
 * 不是矩阵命名（例如 `boot-android14-6.1.162.img`）的 asset 各自成组，
 * 这样非矩阵的预编译发布也能继续列出。
 */
internal fun groupPrebuiltGkiAssets(assets: List<PrebuiltGkiAsset>): List<PrebuiltGkiAssetTarget> {
    val groups = linkedMapOf<String, MutableList<PrebuiltGkiAsset>>()
    assets.forEach { asset ->
        val target = prebuiltGkiAssetTarget(asset.name)
        val (android, kernel, patch) = prebuiltGkiTargetParts(target)
        val key = if (android.isNotBlank()) "$android|$kernel|$patch" else "single|${asset.name}"
        groups.getOrPut(key) { mutableListOf() }.add(asset)
    }
    return groups.map { (key, members) ->
        val sorted = members.sortedWith(
            compareBy<PrebuiltGkiAsset> { PREBUILT_GKI_VARIANTS.indexOf(prebuiltGkiAssetVariant(it.name)).takeIf { i -> i >= 0 } ?: Int.MAX_VALUE }
                .thenBy { it.name }
        )
        val (android, kernel, patch) = if (key.startsWith("single|")) {
            Triple("", "", "")
        } else {
            key.split("|").let { Triple(it[0], it[1], it[2]) }
        }
        PrebuiltGkiAssetTarget(
            key = key,
            android = android,
            kernel = kernel,
            patchLevel = patch,
            assets = sorted
        )
    }
}

/** 一个可刷写目标：同一内核版本的 AnyKernel3 / boot 等形态，推荐先下载的排第一。 */
data class PrebuiltGkiAssetTarget(
    val key: String,
    val android: String,
    val kernel: String,
    val patchLevel: String,
    val assets: List<PrebuiltGkiAsset>
)

/** 正文表格里的 `| KSU 变体 | ReSukiSU |` 一行，或标题尾部；取不到返回空串。 */
internal fun prebuiltGkiReleaseKsuVariant(body: String): String {
    val row = Regex("""(?m)^\|\s*KSU\s*变体\s*\|\s*([^|\n]+?)\s*\|""")
        .find(body)
        ?.groupValues
        ?.get(1)
        ?.trim()
        .orEmpty()
    if (row.isNotBlank() && !row.equals("无", ignoreCase = true)) return row
    val title = Regex("""全属性矩阵\s+(\S+)""").find(body)?.groupValues?.get(1).orEmpty()
    return title
}

internal fun isPrebuiltGkiCandidate(asset: PrebuiltGkiAsset): Boolean {
    val lower = asset.name.lowercase()
    val type = DownloadUtils.classifyArtifact(asset.name)
    if (type in setOf(ArtifactType.ABK_MANAGER, ArtifactType.KSU_MANAGER)) return false
    if (lower.endsWith(".apk")) return false
    if (NON_KERNEL_ASSET_TERMS.any { lower.contains(it) }) return false
    if (type in setOf(ArtifactType.KERNEL_PACKAGE, ArtifactType.KERNEL_IMG, ArtifactType.ANYKERNEL3)) return true
    return listOf("gki", "kernel", "boot", "anykernel", "ak3").any { lower.contains(it) }
}

internal fun prebuiltGkiComparator(
    recommended: KernelBuildConfig?
): Comparator<PrebuiltGkiAsset> =
    compareByDescending<PrebuiltGkiAsset> { prebuiltRecommendationScore(it, recommended) }
        .thenByDescending { it.publishedAt }
        .thenBy { it.name }

internal fun prebuiltRecommendationScore(asset: PrebuiltGkiAsset, recommended: KernelBuildConfig?): Int {
    recommended ?: return 0
    if (recommended.subLevel == "X") return 0
    val haystack = listOf(asset.name, asset.releaseTag, asset.releaseName, asset.releaseBody)
        .joinToString(" ")
        .lowercase()
        .replace('_', '-')
    val kernelSub = Regex(
        """(^|[^0-9])${Regex.escape(recommended.kernelVersion)}[.-]?${Regex.escape(recommended.subLevel)}([^0-9]|$)"""
    ).containsMatchIn(haystack)
    if (!kernelSub) return 0

    val androidNumber = recommended.androidVersion.removePrefix("android")
    val hasAndroid = haystack.contains(recommended.androidVersion.lowercase()) ||
        haystack.contains("android-$androidNumber") ||
        haystack.contains("a$androidNumber")
    val hasPatch = recommended.osPatchLevel.isNotBlank() && haystack.contains(recommended.osPatchLevel.lowercase())
    return 10 + (if (hasAndroid) 5 else 0) + (if (hasPatch) 8 else 0)
}

private fun WorkflowRun.toBuildStatus(): BuildStatus = when (status) {
    "queued", "waiting", "requested", "pending" -> BuildStatus.QUEUED
    "in_progress" -> BuildStatus.IN_PROGRESS
    "completed" -> when (conclusion) {
        "success" -> BuildStatus.SUCCESS
        "cancelled" -> BuildStatus.CANCELLED
        else -> BuildStatus.FAILURE
    }
    else -> BuildStatus.IDLE
}

// Helper to convert KernelBuildConfig to workflow dispatch inputs map
internal fun KernelBuildConfig.toInputMap(): Map<String, String> {
    val config = KernelSupport.normalize(this)
    if (config.buildTarget == BUILD_TARGET_CUSTOM_SOURCE) {
        return mapOf(
            "source_repo" to config.sourceUrl,
            "source_ref" to config.sourceRef,
            "source_private" to (config.sourceAccessMode == SOURCE_ACCESS_GITHUB_PRIVATE).toString(),
            "defconfigs" to config.sourceDefconfigs.joinToString("\n"),
            "device_label" to config.sourceDeviceLabel,
            "version_overrides" to buildVersionOverridesJson(config.osPatchLevel, config.sourceKernelVersionOverride),
            "kernelsu_variant" to config.kernelsuVariant,
            "kernelsu_branch" to config.kernelsuBranch,
            "custom_ref" to if (config.kernelsuBranch == KSU_BRANCH_CUSTOM) config.customRef else "",
            "version" to config.version,
            "build_time" to config.buildTime,
            "virtualization_support" to config.virtualizationSupport,
            "use_zram" to config.useZram.toString(),
            "use_bbg" to config.useBbg.toString(),
            "use_ddk" to config.useDdk.toString(),
            "use_ntsync" to config.useNtsync.toString(),
            "use_networking" to config.useNetworking.toString(),
            "use_rekernel" to config.useRekernel.toString(),
            "zram_full_algo" to config.zramFullAlgo.toString(),
            "zram_extra_algos" to config.zramExtraAlgos,
            "custom_external_modules" to if (config.useCustomExternalModules) config.customExternalModules.toWorkflowInput() else "",
            "custom_kernel_options" to config.customKernelOptions.mapNotNull { it.toWorkflowLine() }.joinToString("\n"),
            "patch_modules" to config.patchModules.trim(),
        )
    }
    if (config.buildTarget == BUILD_TARGET_ONEPLUS) {
        return mapOf(
            "cpu" to config.onePlusCpu,
            "device_manifest" to config.onePlusDeviceManifest,
            "android_version" to config.androidVersion,
            "kernel_version" to config.kernelVersion,
            "ksu_variant" to config.kernelsuVariant,
            "ksu_branch" to config.kernelsuBranch,
            "custom_ref" to if (config.kernelsuBranch == KSU_BRANCH_CUSTOM) config.customRef.trim() else "",
            "use_lz4kd" to config.onePlusUseLz4kd.toString(),
            "use_bbg" to config.useBbg.toString(),
            "use_bbr" to config.onePlusUseBbr.toString(),
            "use_proxy_optimization" to config.onePlusUseProxyOptimization.toString(),
            "use_unicode_bypass" to config.onePlusUseUnicodeBypass.toString()
        )
    }
    return mapOf(
        "android_version" to config.androidVersion,
        "kernel_version" to config.kernelVersion,
        "sub_level" to config.subLevel,
        "os_patch_level" to config.osPatchLevel,
        "revision" to config.revision,
        "kernelsu_variant" to config.kernelsuVariant,
        "kernelsu_branch" to config.kernelsuBranch,
        "version" to config.version,
        "build_time" to config.buildTime,
        "use_zram" to config.useZram.toString(),
        "use_bbg" to config.useBbg.toString(),
        "use_ddk" to config.useDdk.toString(),
        "use_ntsync" to config.useNtsync.toString(),
        "use_networking" to config.useNetworking.toString(),
        "use_rekernel" to config.useRekernel.toString(),
        "supp_op" to config.suppOp.toString(),
        "zram_full_algo" to config.zramFullAlgo.toString(),
        "zram_extra_algos" to config.zramExtraAlgos,
        "patch_modules" to config.patchModules.trim(),
        "virtualization_support" to config.virtualizationSupport,
        "custom_kernel_options" to config.customKernelOptions
            .mapNotNull { it.toWorkflowLine() }
            .joinToString("\n"),
        "custom_ref" to if (config.kernelsuBranch == KSU_BRANCH_CUSTOM) {
            config.customRef.trim()
        } else {
            ""
        },
        "custom_external_modules" to if (config.useCustomExternalModules) {
            config.customExternalModules.toWorkflowInput()
        } else {
            ""
        }
    )
}

private fun List<CustomExternalModule>?.toWorkflowInput(): String = this.orEmpty()
    .mapNotNull { module ->
        val url = module.url.trim()
        if (url.isBlank()) {
            null
        } else {
            val stage = CustomExternalModuleStage.normalize(module.stage)
            when (CustomExternalModuleEntryKind.normalize(module.entryKind)) {
                CustomExternalModuleEntryKind.MODULE_SET_CHILD -> {
                    val groupRepo = module.groupRepoUrl.trim()
                    val childId = module.childId.trim()
                    if (groupRepo.isBlank() || childId.isBlank()) {
                        "module:$url;$stage"
                    } else {
                        "set:${groupRepo}#${childId};$stage"
                    }
                }
                else -> "module:$url;$stage"
            }
        }
    }
    .joinToString("|")

// kernel-source.yml 的 workflow_dispatch inputs 有 25 个上限；把 os_patch_level 与
// kernel_version_override 两个"版本元数据覆盖"合并成一个 JSON input 以腾出槽位。
// 工作流侧用 fromJSON(inputs.version_overrides).<key> 取回。
private fun buildVersionOverridesJson(osPatchLevel: String, kernelVersionOverride: String): String =
    Gson().toJson(
        mapOf(
            "os_patch_level" to osPatchLevel.trim().lowercase(),
            "kernel_version_override" to kernelVersionOverride,
        )
    )

private const val KERNEL_WORKFLOW_FILE = "kernel-custom.yml"
private const val CUSTOM_SOURCE_WORKFLOW_FILE = "kernel-source.yml"
private const val ONEPLUS_WORKFLOW_FILE = "oneplus-custom.yml"
private const val FORK_ARTIFACT_SIGNING_SECRET_NAME = "ABK_ARTIFACT_SIGNING_KEY_BASE64"
private const val FORK_CUSTOM_SOURCE_SECRET_NAME = "ABK_CUSTOM_SOURCE_GITHUB_TOKEN"
private const val FORK_ARTIFACT_SIGNING_RELEASE_TAG = "abk-artifact-key"
private const val FORK_ARTIFACT_SIGNING_PUBLIC_KEY_ASSET_NAME = "abk-artifact-signing-public.pem"
private val buildWorkflowFiles = listOf(KERNEL_WORKFLOW_FILE, CUSTOM_SOURCE_WORKFLOW_FILE, ONEPLUS_WORKFLOW_FILE)
private const val MIRROR_WORKFLOW_FILE = "mirror-custom-artifacts.yml"
private val ACTIVE_BUILD_STATUSES = setOf(BuildStatus.QUEUED, BuildStatus.IN_PROGRESS)
private const val MANAGER_SETTING_APP_PROFILE_TEMPLATES = "app_profile_templates"
private const val MANAGER_SETTING_TOOLS = "manager_tools"
private const val MANAGER_SETTING_KPM = "kpm"
private const val MANAGER_SETTING_SU_COMPAT = "su_compat"
private const val MANAGER_SETTING_KERNEL_UMOUNT = "kernel_umount"
private const val MANAGER_SETTING_ADB_ROOT = "adb_root"
private const val MANAGER_SETTING_SULOG = "sulog"
private const val MANAGER_SETTING_SELINUX_HIDE = "selinux_hide"
private const val MANAGER_SETTING_DEFAULT_UMOUNT = "default_umount_modules"
private const val MANAGER_SETTING_WEBVIEW_DEBUG = "webview_debug"
private const val MANAGER_SETTING_SUSFS = "susfs_control"
private const val MANAGER_SETTING_KERNEL_CAPABILITIES = "kernel_capabilities"
private const val KERNEL_CAPABILITY_TCP_CONGESTION = "tcp_congestion"
private const val MANAGER_TOOL_SELINUX_MODE = "selinux_mode"
private const val MANAGER_TOOL_BACKUP_ALLOWLIST = "backup_allowlist"
private const val MANAGER_TOOL_RESTORE_ALLOWLIST = "restore_allowlist"

private data class ManagerSettingsLoad(
    val backend: String? = null,
    val title: String = "",
    val items: List<ManagerSettingItem> = emptyList(),
    val error: String? = null
)

private data class Quadruple<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

/** The workflow a build dispatches; it comes from the repository form and nowhere else. */
private fun workflowFileFor(config: KernelBuildConfig): String =
    if (config.dynamicForm && config.dynamicWorkflow.isNotBlank()) config.dynamicWorkflow else ""

/** What `workflow_dispatch` receives: the repository form's answers. */
internal fun KernelBuildConfig.dispatchInputs(): Map<String, String> =
    if (dynamicForm) customInputs else toInputMap()

/**
 * The workflow id a repository form pins, when the file offers one (`workflow_id: 123`).
 * Empty answers mean the app looks the workflow up by file name instead.
 */
private fun KernelBuildConfig.dynamicWorkflowId(): Long? =
    customInputs[WORKFLOW_ID_FIELD]?.trim()?.toLongOrNull()?.takeIf { it > 0L }

private const val WORKFLOW_ID_FIELD = "workflow_id"

/**
 * Picks the queue slot that owns [run]. Never reuses another item's RUNNING
 * row when it already has a different runId (kernel still going + new run).
 */
internal fun findBuildQueueItemForRun(
    queue: List<BuildQueueItem>,
    run: WorkflowRun
): BuildQueueItem? {
    queue.firstOrNull { it.runId == run.id }?.let { return it }
    if (run.workflowId <= 0L) return null

    val active = queue.filter { item ->
        item.status in BUILD_QUEUE_ATTACH_STATUSES &&
            (item.runId <= 0L || item.runId == run.id) &&
            (item.workflowId <= 0L || item.workflowId == run.workflowId)
    }
    active.firstOrNull {
        it.status == BuildQueueItemStatus.DISPATCHING && it.runId <= 0L
    }?.let { return it }

    val unlinked = active.filter { it.runId <= 0L }
    if (unlinked.size == 1) return unlinked.single()

    return null
}

private val BUILD_QUEUE_ATTACH_STATUSES = setOf(
    BuildQueueItemStatus.DISPATCHING,
    BuildQueueItemStatus.RUNNING
)

private fun workflowActionsUrl(owner: String, repoName: String, workflowFile: String = KERNEL_WORKFLOW_FILE): String =
    "https://github.com/$owner/$repoName/actions/workflows/$workflowFile"
private const val MIRROR_WORKFLOW_MAX_POLLS = 40
private const val MIRROR_RELEASE_ASSET_MAX_POLLS = 6
private const val CANCEL_COMPLETION_POLL_INITIAL_DELAY_MS = 2_000L
private const val CANCEL_COMPLETION_POLL_INTERVAL_MS = 5_000L
private const val CANCEL_COMPLETION_POLL_MAX_ATTEMPTS = 24

internal fun normalizeMirrorBaseUrl(url: String): String {
    val trimmed = url.trim()
    if (trimmed.isBlank()) return ""
    return if (trimmed.endsWith("/")) trimmed else "$trimmed/"
}

private fun releaseAssetUrl(owner: String, repoName: String, runId: Long, artifactName: String): String {
    val tag = mirrorReleaseTag(runId)
    val asset = Uri.encode("$artifactName.zip")
    return "https://github.com/$owner/$repoName/releases/download/$tag/$asset"
}

private fun mirrorReleaseTag(runId: Long): String = "mirror-custom-run-$runId"

private fun Artifact.toBuildArtifact(runId: Long, runTitle: String): BuildArtifact = BuildArtifact(
    id = id,
    name = name,
    sizeInBytes = sizeInBytes,
    archiveDownloadUrl = archiveDownloadUrl,
    expired = expired,
    createdAt = createdAt,
    runId = runId,
    runTitle = runTitle,
    runNumber = 0,
    runCreatedAt = createdAt
)

private fun List<DownloadedArtifact>.sortedDownloadedForDisplay(): List<DownloadedArtifact> =
    sortedWith(
        compareByDescending<DownloadedArtifact> { it.runNumber }
            .thenByDescending { it.runId }
            .thenBy { it.name }
    )

internal fun List<ActiveDownloadTask>.sortedDownloadTasks(): List<ActiveDownloadTask> =
    sortedWith(
        compareByDescending<ActiveDownloadTask> { it.runNumber }
            .thenByDescending { it.runId }
            .thenBy { it.name }
    )

internal fun BuildArtifact.toActiveDownloadTask(automatic: Boolean): ActiveDownloadTask =
    ActiveDownloadTask(
        key = id,
        artifactId = id,
        runId = runId,
        name = name,
        runTitle = runTitle,
        runNumber = runNumber,
        progress = 0,
        automatic = automatic
    )

internal fun MainUiState.withDownloadState(
    error: String? = this.error,
    downloadedArtifacts: List<DownloadedArtifact> = this.downloadedArtifacts,
    downloadProgress: Map<Long, Int> = this.downloadProgress,
    activeDownloadTasks: List<ActiveDownloadTask> = this.activeDownloadTasks
): MainUiState = copy(
    error = error,
    downloadedArtifacts = downloadedArtifacts,
    downloadProgress = downloadProgress,
    activeDownloadTasks = activeDownloadTasks
)

/** Flash list "Current downloads" — keeps tasks in sync when progress map updates alone. */
internal fun mergeWorkflowActiveDownloads(
    tasks: List<ActiveDownloadTask>,
    progress: Map<Long, Int>,
    artifacts: List<BuildArtifact>,
): List<ActiveDownloadTask> {
    val byKey = tasks.associateBy { it.key }.toMutableMap()
    progress.forEach { (key, pct) ->
        if (key <= 0L) return@forEach
        val clamped = pct.coerceIn(0, 100)
        val existing = byKey[key]
        if (existing != null) {
            if (existing.progress != clamped) {
                byKey[key] = existing.copy(progress = clamped)
            }
        } else {
            val artifact = artifacts.firstOrNull { it.id == key } ?: return@forEach
            byKey[key] = artifact.toActiveDownloadTask(automatic = false).copy(progress = clamped)
        }
    }
    return byKey.values.toList().sortedDownloadTasks()
}

private data class Quintuple<A, B, C, D, E>(val a: A, val b: B, val c: C, val d: D, val e: E)

private data class ThemePreferences(
    val themeMode: String,
    val dynamicColorEnabled: Boolean,
    val customThemeColorArgb: Int?,
    val customAccentColorArgb: Int?
)

private data class SecuritySigningPreferences(
    val enabled: Boolean,
    val configured: Boolean,
)

private data class BackgroundPreferences(
    val uri: String?,
    val enabled: Boolean,
    val alpha: Float
)

private data class FontPreferences(
    val mode: String,
    val customFontPath: String?,
    val customFontName: String?
)

private operator fun <A, B, C, D> Quadruple<A, B, C, D>.component1() = a
private operator fun <A, B, C, D> Quadruple<A, B, C, D>.component2() = b
private operator fun <A, B, C, D> Quadruple<A, B, C, D>.component3() = c
private operator fun <A, B, C, D> Quadruple<A, B, C, D>.component4() = d
private operator fun <A, B, C, D, E> Quintuple<A, B, C, D, E>.component1() = a
private operator fun <A, B, C, D, E> Quintuple<A, B, C, D, E>.component2() = b
private operator fun <A, B, C, D, E> Quintuple<A, B, C, D, E>.component3() = c
private operator fun <A, B, C, D, E> Quintuple<A, B, C, D, E>.component4() = d
private operator fun <A, B, C, D, E> Quintuple<A, B, C, D, E>.component5() = e
