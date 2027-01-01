package com.abk.kernel.data.repository

import android.content.Context
import com.abk.kernel.data.model.BuildWorkspace
import com.google.gson.Gson
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.abk.kernel.data.model.APP_UPDATE_LINE_NORMAL
import com.abk.kernel.data.model.APP_UPDATE_STABILITY_STABLE
import com.abk.kernel.data.model.RootGrantProfileRecoveryRecord
import com.abk.kernel.data.model.normalizeAppUpdateLine
import com.abk.kernel.data.model.normalizeAppUpdateStability
import com.abk.kernel.utils.DownloadDirectoryUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking

private val KEY_PREFERENCES_RESET_NOTICE = booleanPreferencesKey("preferences_reset_notice")

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(
    name = "abk_prefs",
    corruptionHandler = ReplaceFileCorruptionHandler {
        // Keep a marker in the replacement file so the next UI session can
        // explain why the local preferences disappeared.
        preferencesOf(KEY_PREFERENCES_RESET_NOTICE to true)
    },
)

data class BuildDefaults(
    val autoDownload: Boolean = true,
    val notifyBuild: Boolean = true,
    val downloadOverride: Boolean? = null,
    val notificationOverride: Boolean? = null
)

class PreferencesRepository(private val context: Context) {

    companion object {
        const val CURRENT_TERMS_VERSION = 1

        val KEY_ACCESS_TOKEN = stringPreferencesKey("github_access_token")
        val KEY_USERNAME = stringPreferencesKey("github_username")
        val KEY_AVATAR_URL = stringPreferencesKey("github_avatar_url")
        val KEY_BUILD_BRANCH = stringPreferencesKey("build_branch")
        val KEY_FORK_REPO_NAME = stringPreferencesKey("fork_repo_name")
        val KEY_AUTO_DOWNLOAD = booleanPreferencesKey("auto_download")
        val KEY_NOTIFY_BUILD = booleanPreferencesKey("notify_build")
        val KEY_WORKFLOW_FOREGROUND_REFRESH_ENABLED = booleanPreferencesKey("workflow_foreground_refresh_enabled")
        val KEY_WORKFLOW_FOREGROUND_REFRESH_INTERVAL_SEC = intPreferencesKey("workflow_foreground_refresh_interval_sec")
        const val DEFAULT_WORKFLOW_FOREGROUND_REFRESH_ENABLED = true
        const val DEFAULT_WORKFLOW_FOREGROUND_REFRESH_INTERVAL_SEC = 20
        val WORKFLOW_FOREGROUND_REFRESH_INTERVALS_SEC = setOf(10, 20, 30)
        val KEY_LAST_RUN_ID = longPreferencesKey("last_run_id")
        val KEY_THEME = stringPreferencesKey("theme_mode") // "system" | "light" | "dark"
        val KEY_DYNAMIC_COLOR_ENABLED = booleanPreferencesKey("dynamic_color_enabled")
        val KEY_CUSTOM_THEME_COLOR = intPreferencesKey("custom_theme_color_argb")
        val KEY_CUSTOM_ACCENT_COLOR = intPreferencesKey("custom_accent_color_argb")
        val KEY_CUSTOM_COLORS_USER_SET = booleanPreferencesKey("custom_colors_user_set")
        val KEY_CUSTOM_BACKGROUND_URI = stringPreferencesKey("custom_background_uri")
        val KEY_BACKGROUND_IMAGE_ENABLED = booleanPreferencesKey("background_image_enabled")
        val KEY_UI_SURFACE_ALPHA = floatPreferencesKey("ui_surface_alpha")
        val KEY_BLUR_ENABLED = booleanPreferencesKey("blur_enabled")
        val KEY_BLUR_BACKGROUND_EXP_ENABLED = booleanPreferencesKey("blur_background_exp_enabled")
        val KEY_BUILD_CONFIG = stringPreferencesKey("build_config_json")
        val KEY_BUILD_PLANS = stringPreferencesKey("build_plans_json")
        val KEY_BUILD_QUEUE = stringPreferencesKey("build_queue_json")
        val KEY_RUNTIME_MODULE_REPOSITORIES = stringPreferencesKey("runtime_module_repositories_json")
        val KEY_BUILD_MODULE_REPOSITORIES = stringPreferencesKey("build_module_repositories_json")
        val KEY_LEGACY_MODULE_CATALOG_REPOSITORIES = stringPreferencesKey("module_catalog_repositories_json")
        val KEY_DOWNLOADED_ARTIFACTS = stringPreferencesKey("downloaded_artifacts_json")
        val KEY_REMOTE_ARTIFACTS = stringPreferencesKey("remote_artifacts_json")
        val KEY_BUILD_PARAMETER_SUMMARIES = stringPreferencesKey("build_parameter_summaries_json")
        val KEY_PENDING_AUTO_DOWNLOAD_RUN_ID = longPreferencesKey("pending_auto_download_run_id")
        val KEY_DOWNLOAD_MIRROR_BASE_URL = stringPreferencesKey("download_mirror_base_url")
        val KEY_DOWNLOAD_DIRECTORY = stringPreferencesKey("download_directory")
        val KEY_DOWNLOAD_THREAD_COUNT = intPreferencesKey("download_thread_count")
        const val DEFAULT_DOWNLOAD_THREAD_COUNT = 8
        val KEY_PREBUILT_GKI_ENABLED = booleanPreferencesKey("prebuilt_gki_enabled")
        val KEY_ARTIFACT_SIGNING_VERIFICATION_ENABLED = booleanPreferencesKey("artifact_signing_verification_enabled")
        val KEY_FORK_ARTIFACT_SIGNING_PUBLIC_KEY = stringPreferencesKey("fork_artifact_signing_public_key")
        val KEY_FORK_ARTIFACT_SIGNING_RELEASE_TAG = stringPreferencesKey("fork_artifact_signing_release_tag")
        val KEY_FORK_ARTIFACT_SIGNING_SECRET_NAME = stringPreferencesKey("fork_artifact_signing_secret_name")
        val KEY_APP_UPDATE_STABILITY = stringPreferencesKey("app_update_stability")
        val KEY_APP_UPDATE_LINE = stringPreferencesKey("app_update_line")
        val KEY_PREDICTIVE_BACK_ENABLED = booleanPreferencesKey("predictive_back_enabled")
        val KEY_RUNTIME_NAVIGATION_ENABLED = booleanPreferencesKey("runtime_navigation_enabled")
        val KEY_WEBVIEW_DEBUG_ENABLED = booleanPreferencesKey("webview_debug_enabled")
        val KEY_TERMS_ACCEPTED_VERSION = intPreferencesKey("terms_accepted_version")
        val KEY_FLASH_FILTER = stringPreferencesKey("flash_filter_json")
        val KEY_GHOST_FAILED_RUNS = stringPreferencesKey("ghost_failed_runs_json")
        val KEY_DISMISSED_GHOST_RUN_IDS = stringPreferencesKey("dismissed_ghost_run_ids_json")
        val KEY_OOBE_COMPLETED = booleanPreferencesKey("oobe_completed")
        val KEY_PENDING_ROOT_GRANT_RECOVERY_PACKAGE = stringPreferencesKey("pending_root_grant_recovery_package")
        val KEY_PENDING_ROOT_GRANT_RECOVERY_UID = intPreferencesKey("pending_root_grant_recovery_uid")
        val KEY_PENDING_ROOT_GRANT_RECOVERY_LABEL = stringPreferencesKey("pending_root_grant_recovery_label")
        val KEY_ROOT_GRANT_PROFILE_READ_BLOCKED_PACKAGES = stringSetPreferencesKey("root_grant_profile_read_blocked_packages")
    }

    val accessToken: Flow<String?> = context.dataStore.data.map { it[KEY_ACCESS_TOKEN] }
    val username: Flow<String?> = context.dataStore.data.map { it[KEY_USERNAME] }
    val avatarUrl: Flow<String?> = context.dataStore.data.map { it[KEY_AVATAR_URL] }
    val buildBranch: Flow<String?> = context.dataStore.data.map { it[KEY_BUILD_BRANCH] }
    val forkRepoName: Flow<String?> = context.dataStore.data.map { it[KEY_FORK_REPO_NAME] }
    private val activeWorkspace = stringPreferencesKey("active_workspace")
    private fun overrideKey(key: Preferences.Key<Boolean>, workspace: String) =
        booleanPreferencesKey("override:${key.name}:$workspace")

    val buildDefaults = context.dataStore.data.map { prefs ->
        val workspace = prefs[activeWorkspace]
        BuildDefaults(
            prefs[KEY_AUTO_DOWNLOAD] ?: true, prefs[KEY_NOTIFY_BUILD] ?: true,
            workspace?.let { prefs[overrideKey(KEY_AUTO_DOWNLOAD, it)] },
            workspace?.let { prefs[overrideKey(KEY_NOTIFY_BUILD, it)] }
        )
    }.distinctUntilChanged()
    val autoDownload = buildDefaults.map { it.downloadOverride ?: it.autoDownload }.distinctUntilChanged()
    val notifyBuild = buildDefaults.map { it.notificationOverride ?: it.notifyBuild }.distinctUntilChanged()

    suspend fun setBuildOverride(workspace: String, notification: Boolean, value: Boolean?) =
        context.dataStore.edit { prefs ->
            if (prefs[activeWorkspace] != workspace) return@edit
            val base = if (notification) KEY_NOTIFY_BUILD else KEY_AUTO_DOWNLOAD
            val key = overrideKey(base, workspace)
            if (value == null) prefs.remove(key) else prefs[key] = value
            if (!notification && (value ?: prefs[base]) == false) prefs.remove(KEY_PENDING_AUTO_DOWNLOAD_RUN_ID)
        }
    val workflowForegroundRefreshEnabled: Flow<Boolean> = context.dataStore.data.map {
        it[KEY_WORKFLOW_FOREGROUND_REFRESH_ENABLED] ?: DEFAULT_WORKFLOW_FOREGROUND_REFRESH_ENABLED
    }
    val workflowForegroundRefreshIntervalSec: Flow<Int> = context.dataStore.data.map { preferences ->
        normalizeWorkflowForegroundRefreshIntervalSec(
            preferences[KEY_WORKFLOW_FOREGROUND_REFRESH_INTERVAL_SEC]
        )
    }
    val lastRunId: Flow<Long> = context.dataStore.data.map { it[KEY_LAST_RUN_ID] ?: -1L }
    val themeMode: Flow<String> = context.dataStore.data.map { it[KEY_THEME] ?: "system" }
    val dynamicColorEnabled: Flow<Boolean> = context.dataStore.data.map { it[KEY_DYNAMIC_COLOR_ENABLED] ?: true }
    val customThemeColorArgb: Flow<Int?> = context.dataStore.data.map { it[KEY_CUSTOM_THEME_COLOR] }
    val customAccentColorArgb: Flow<Int?> = context.dataStore.data.map { it[KEY_CUSTOM_ACCENT_COLOR] }
    val customBackgroundUri: Flow<String?> =
        context.dataStore.data.map { it[KEY_CUSTOM_BACKGROUND_URI] }.distinctUntilChanged()
    val backgroundImageEnabled: Flow<Boolean> =
        context.dataStore.data.map { it[KEY_BACKGROUND_IMAGE_ENABLED] ?: false }.distinctUntilChanged()
    val uiSurfaceAlpha: Flow<Float> =
        context.dataStore.data.map { it[KEY_UI_SURFACE_ALPHA] ?: 1f }.distinctUntilChanged()
    val blurEnabled: Flow<Boolean> =
        context.dataStore.data.map { it[KEY_BLUR_ENABLED] ?: true }.distinctUntilChanged()
    val blurBackgroundExpEnabled: Flow<Boolean> =
        context.dataStore.data.map { it[KEY_BLUR_BACKGROUND_EXP_ENABLED] ?: false }.distinctUntilChanged()
    val buildConfigJson: Flow<String?> = context.dataStore.data.map { it[KEY_BUILD_CONFIG] }
    val buildPlansJson: Flow<String?> = context.dataStore.data.map { it[KEY_BUILD_PLANS] }
    private fun queueKey(repoId: Long, branch: String?) =
        stringPreferencesKey("build_queue_repo_$repoId" + (branch?.let { ":$it" } ?: ""))
    val runtimeModuleRepositoriesJson: Flow<String?> = context.dataStore.data.map {
        it[KEY_RUNTIME_MODULE_REPOSITORIES]
    }
    val buildModuleRepositoriesJson: Flow<String?> = context.dataStore.data.map {
        it[KEY_BUILD_MODULE_REPOSITORIES] ?: it[KEY_LEGACY_MODULE_CATALOG_REPOSITORIES]
    }
    val downloadedArtifactsJson: Flow<String?> = context.dataStore.data.map { it[KEY_DOWNLOADED_ARTIFACTS] }
    val remoteArtifactsJson: Flow<String?> = context.dataStore.data.map { it[KEY_REMOTE_ARTIFACTS] }
    val buildParameterSummariesJson: Flow<String?> = context.dataStore.data.map { it[KEY_BUILD_PARAMETER_SUMMARIES] }
    val pendingAutoDownloadRunId: Flow<Long> = context.dataStore.data.map { it[KEY_PENDING_AUTO_DOWNLOAD_RUN_ID] ?: -1L }
    val downloadMirrorBaseUrl: Flow<String> = context.dataStore.data.map { it[KEY_DOWNLOAD_MIRROR_BASE_URL] ?: "" }
    val downloadDirectory: Flow<String> = context.dataStore.data.map {
        DownloadDirectoryUtils.normalizeDirectoryPath(it[KEY_DOWNLOAD_DIRECTORY])
    }
    val downloadThreadCount: Flow<Int> = context.dataStore.data.map {
        (it[KEY_DOWNLOAD_THREAD_COUNT] ?: DEFAULT_DOWNLOAD_THREAD_COUNT).coerceIn(1, 64)
    }
    private fun prebuiltKey(prefs: Preferences) =
        prefs[activeWorkspace]?.let { booleanPreferencesKey("prebuilt:$it") } ?: KEY_PREBUILT_GKI_ENABLED

    val prebuiltGkiEnabled: Flow<Boolean> = context.dataStore.data.map {
        it[prebuiltKey(it)] ?: it[KEY_PREBUILT_GKI_ENABLED] ?: true
    }.distinctUntilChanged()
    val artifactSigningVerificationEnabled: Flow<Boolean> = context.dataStore.data.map {
        it[KEY_ARTIFACT_SIGNING_VERIFICATION_ENABLED] ?: true
    }
    val forkArtifactSigningPublicKey: Flow<String?> = context.dataStore.data.map { it[KEY_FORK_ARTIFACT_SIGNING_PUBLIC_KEY] }
    val forkArtifactSigningReleaseTag: Flow<String?> = context.dataStore.data.map { it[KEY_FORK_ARTIFACT_SIGNING_RELEASE_TAG] }
    val forkArtifactSigningSecretName: Flow<String?> = context.dataStore.data.map { it[KEY_FORK_ARTIFACT_SIGNING_SECRET_NAME] }
    val appUpdateStability: Flow<String> = context.dataStore.data.map {
        normalizeAppUpdateStability(it[KEY_APP_UPDATE_STABILITY] ?: APP_UPDATE_STABILITY_STABLE)
    }
    val appUpdateLine: Flow<String> = context.dataStore.data.map {
        normalizeAppUpdateLine(it[KEY_APP_UPDATE_LINE] ?: APP_UPDATE_LINE_NORMAL)
    }
    val predictiveBackEnabled: Flow<Boolean> = context.dataStore.data.map { it[KEY_PREDICTIVE_BACK_ENABLED] ?: true }
    val runtimeNavigationEnabled: Flow<Boolean> = context.dataStore.data.map {
        it[KEY_RUNTIME_NAVIGATION_ENABLED] ?: false
    }
    val webViewDebugEnabled: Flow<Boolean> = context.dataStore.data.map {
        it[KEY_WEBVIEW_DEBUG_ENABLED] ?: false
    }

    /** Blocking read for non-Compose entry points; never call from the main thread. */
    fun readWebViewDebugEnabledBlocking(): Boolean = runCatching {
        runBlocking(Dispatchers.IO) {
            context.dataStore.data.first()[KEY_WEBVIEW_DEBUG_ENABLED] ?: false
        }
    }.getOrDefault(false)

    fun readForkArtifactSigningPublicKeyBlocking(): String? = runCatching {
        runBlocking(Dispatchers.IO) {
            context.dataStore.data.first()[KEY_FORK_ARTIFACT_SIGNING_PUBLIC_KEY]
        }
    }.getOrNull()

    fun readArtifactSigningVerificationEnabledBlocking(): Boolean = runCatching {
        runBlocking(Dispatchers.IO) {
            context.dataStore.data.first()[KEY_ARTIFACT_SIGNING_VERIFICATION_ENABLED] ?: true
        }
    }.getOrDefault(true)

    val termsAcceptedVersion: Flow<Int> = context.dataStore.data.map { it[KEY_TERMS_ACCEPTED_VERSION] ?: 0 }
    val flashFilterJson: Flow<String?> = context.dataStore.data.map { it[KEY_FLASH_FILTER] }
    val ghostFailedRunsJson: Flow<String?> = context.dataStore.data.map { it[KEY_GHOST_FAILED_RUNS] }
    val dismissedGhostRunIdsJson: Flow<String?> = context.dataStore.data.map { it[KEY_DISMISSED_GHOST_RUN_IDS] }
    val oobeCompleted: Flow<Boolean> = context.dataStore.data.map { it[KEY_OOBE_COMPLETED] ?: false }
    val pendingRootGrantProfileRecovery: Flow<RootGrantProfileRecoveryRecord?> = context.dataStore.data.map { preferences ->
        val packageName = preferences[KEY_PENDING_ROOT_GRANT_RECOVERY_PACKAGE]?.trim().orEmpty()
        if (packageName.isBlank()) {
            null
        } else {
            RootGrantProfileRecoveryRecord(
                packageName = packageName,
                uid = preferences[KEY_PENDING_ROOT_GRANT_RECOVERY_UID] ?: 0,
                label = preferences[KEY_PENDING_ROOT_GRANT_RECOVERY_LABEL].orEmpty()
            )
        }
    }
    val rootGrantProfileReadBlockedPackages: Flow<Set<String>> = context.dataStore.data.map { preferences ->
        preferences[KEY_ROOT_GRANT_PROFILE_READ_BLOCKED_PACKAGES]
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() }
            ?.toSet()
            .orEmpty()
    }
    val preferencesResetNoticePending: Flow<Boolean> = context.dataStore.data.map {
        it[KEY_PREFERENCES_RESET_NOTICE] ?: false
    }

    suspend fun saveToken(token: String) = context.dataStore.edit { it[KEY_ACCESS_TOKEN] = token }
    suspend fun saveUsername(name: String) = context.dataStore.edit { it[KEY_USERNAME] = name }
    suspend fun saveAvatarUrl(url: String) = context.dataStore.edit { it[KEY_AVATAR_URL] = url }
    private val workspaceFields = listOf(KEY_BUILD_CONFIG, KEY_BUILD_PLANS, KEY_BUILD_MODULE_REPOSITORIES,
        KEY_FLASH_FILTER, KEY_DOWNLOADED_ARTIFACTS)
    private fun bookmark(owner: String, label: String) = stringPreferencesKey("workspace:${owner.lowercase()}:$label")
    val workspaces = context.dataStore.data.map { prefs ->
        val prefix = bookmark(prefs[KEY_USERNAME].orEmpty(), "").name
        prefs.asMap().filterKeys { it.name.startsWith(prefix) }.values.mapNotNull { raw ->
            runCatching { Gson().fromJson(raw as String, BuildWorkspace::class.java) }.getOrNull()
        }.sortedBy { it.name.lowercase() }
    }.distinctUntilChanged()

    suspend fun forgetWorkspace(workspace: BuildWorkspace) = context.dataStore.edit {
        it.remove(bookmark(it[KEY_USERNAME].orEmpty(), workspace.label))
    }

    private fun moveWorkspace(prefs: MutablePreferences, next: String?) {
        val old = prefs[activeWorkspace]
        if (old == next) return
        workspaceFields.forEach { key ->
            if (old != null) {
                val backup = stringPreferencesKey("saved:${key.name}:$old")
                prefs[key]?.let { prefs[backup] = it } ?: prefs.remove(backup)
                prefs.remove(key)
            }
            if (next != null) {
                val backup = stringPreferencesKey("saved:${key.name}:$next")
                prefs.remove(backup)?.let { prefs[key] = it }
            }
        }
        if (next == null) prefs.remove(activeWorkspace) else prefs[activeWorkspace] = next
    }

    suspend fun selectBuildRepository(fullName: String, repoId: Long, legacyFork: Boolean,
        branch: String? = null, defaultBranch: String? = null, workspaceName: String? = null
    ): String? {
        val resolved = branch ?: defaultBranch
        val key = queueKey(repoId, resolved)
        val data = context.dataStore.edit { prefs ->
            val previous = prefs[KEY_FORK_REPO_NAME]
            val owner = prefs[KEY_USERNAME].orEmpty().lowercase()
            val workspaceId = "$owner:$repoId:$resolved"
            val changed = prefs[activeWorkspace]?.let { it != workspaceId } ?: false
            if (prefs[KEY_BUILD_MODULE_REPOSITORIES] == null) {
                prefs.remove(KEY_LEGACY_MODULE_CATALOG_REPOSITORIES)?.let { prefs[KEY_BUILD_MODULE_REPOSITORIES] = it }
            }
            moveWorkspace(prefs, workspaceId)
            if (workspaceName != null && resolved != null) {
                val workspace = BuildWorkspace(workspaceName.ifBlank { "$fullName@$resolved" }, fullName, resolved)
                prefs[bookmark(owner, workspace.label)] = Gson().toJson(workspace)
            }
            if (resolved != null && resolved == defaultBranch && prefs[key] == null) {
                prefs[queueKey(repoId, null)]?.let { prefs[key] = it }
                prefs.remove(queueKey(repoId, null))
            }
            if (resolved == defaultBranch && legacyFork && previous?.equals(fullName.substringAfter('/'), true) == true) {
                prefs[KEY_BUILD_QUEUE]?.let { prefs[key] = it }
                prefs.remove(KEY_BUILD_QUEUE)
            }
            val switchedRepo = !previous.equals(fullName, true) && !(legacyFork && previous == fullName.substringAfter('/'))
            if (changed || switchedRepo || prefs[KEY_BUILD_BRANCH] != branch) {
                prefs.remove(KEY_GHOST_FAILED_RUNS)
                prefs.remove(KEY_DISMISSED_GHOST_RUN_IDS)
                prefs.remove(KEY_LAST_RUN_ID)
                prefs.remove(KEY_REMOTE_ARTIFACTS)
                prefs.remove(KEY_BUILD_PARAMETER_SUMMARIES)
                prefs.remove(KEY_PENDING_AUTO_DOWNLOAD_RUN_ID)
            }
            if (switchedRepo) {
                prefs.remove(KEY_FORK_ARTIFACT_SIGNING_PUBLIC_KEY)
                prefs.remove(KEY_FORK_ARTIFACT_SIGNING_SECRET_NAME)
                prefs.remove(KEY_FORK_ARTIFACT_SIGNING_RELEASE_TAG)
            }
            if (branch == null) prefs.remove(KEY_BUILD_BRANCH) else prefs[KEY_BUILD_BRANCH] = branch
            prefs[KEY_FORK_REPO_NAME] = fullName
        }
        return data[key]
    }
    suspend fun setAutoDownload(v: Boolean) = context.dataStore.edit { it[KEY_AUTO_DOWNLOAD] = v }
    suspend fun setNotifyBuild(v: Boolean) = context.dataStore.edit { it[KEY_NOTIFY_BUILD] = v }
    suspend fun setWorkflowForegroundRefreshEnabled(v: Boolean) = context.dataStore.edit {
        it[KEY_WORKFLOW_FOREGROUND_REFRESH_ENABLED] = v
    }
    suspend fun setWorkflowForegroundRefreshIntervalSec(seconds: Int) = context.dataStore.edit {
        it[KEY_WORKFLOW_FOREGROUND_REFRESH_INTERVAL_SEC] = normalizeWorkflowForegroundRefreshIntervalSec(seconds)
    }

    private fun normalizeWorkflowForegroundRefreshIntervalSec(raw: Int?): Int {
        val value = raw ?: DEFAULT_WORKFLOW_FOREGROUND_REFRESH_INTERVAL_SEC
        return if (value in WORKFLOW_FOREGROUND_REFRESH_INTERVALS_SEC) {
            value
        } else {
            DEFAULT_WORKFLOW_FOREGROUND_REFRESH_INTERVAL_SEC
        }
    }
    suspend fun saveLastRunId(id: Long) = context.dataStore.edit { it[KEY_LAST_RUN_ID] = id }
    suspend fun setThemeMode(mode: String) = context.dataStore.edit { it[KEY_THEME] = mode }
    suspend fun setDynamicColorEnabled(
        v: Boolean,
        snapshotThemeColorArgb: Int? = null,
        snapshotAccentColorArgb: Int? = null
    ) = context.dataStore.edit { preferences ->
        preferences[KEY_DYNAMIC_COLOR_ENABLED] = v
        if (!v && preferences[KEY_CUSTOM_COLORS_USER_SET] != true) {
            snapshotThemeColorArgb?.let { color -> preferences[KEY_CUSTOM_THEME_COLOR] = color }
            snapshotAccentColorArgb?.let { color -> preferences[KEY_CUSTOM_ACCENT_COLOR] = color }
        }
    }
    suspend fun setCustomThemeColors(themeColorArgb: Int, accentColorArgb: Int) = context.dataStore.edit { preferences ->
        preferences[KEY_CUSTOM_THEME_COLOR] = themeColorArgb
        preferences[KEY_CUSTOM_ACCENT_COLOR] = accentColorArgb
        preferences[KEY_CUSTOM_COLORS_USER_SET] = true
    }
    suspend fun setBackgroundImageUri(uri: String?) = context.dataStore.edit { preferences ->
        if (uri.isNullOrBlank()) {
            preferences.remove(KEY_CUSTOM_BACKGROUND_URI)
            preferences[KEY_BACKGROUND_IMAGE_ENABLED] = false
        } else {
            preferences[KEY_CUSTOM_BACKGROUND_URI] = uri
            preferences[KEY_BACKGROUND_IMAGE_ENABLED] = true
        }
    }
    suspend fun setBackgroundImageEnabled(v: Boolean) = context.dataStore.edit {
        it[KEY_BACKGROUND_IMAGE_ENABLED] = v
    }
    suspend fun setUiSurfaceAlpha(alpha: Float) = context.dataStore.edit {
        it[KEY_UI_SURFACE_ALPHA] = alpha.coerceIn(0f, 1f)
    }
    suspend fun setBlurEnabled(v: Boolean) = context.dataStore.edit {
        it[KEY_BLUR_ENABLED] = v
    }
    suspend fun setBlurBackgroundExpEnabled(v: Boolean) = context.dataStore.edit {
        it[KEY_BLUR_BACKGROUND_EXP_ENABLED] = v
    }
    suspend fun saveBuildConfigJson(json: String) = context.dataStore.edit { it[KEY_BUILD_CONFIG] = json }
    suspend fun saveBuildPlansJson(json: String) = context.dataStore.edit { it[KEY_BUILD_PLANS] = json }
    suspend fun saveBuildQueueJson(repoId: Long, json: String, branch: String? = null) =
        context.dataStore.edit { it[queueKey(repoId, branch)] = json }
    suspend fun saveRuntimeModuleRepositoriesJson(json: String) = context.dataStore.edit {
        it[KEY_RUNTIME_MODULE_REPOSITORIES] = json
    }
    suspend fun saveBuildModuleRepositoriesJson(json: String) = context.dataStore.edit {
        it[KEY_BUILD_MODULE_REPOSITORIES] = json
    }
    suspend fun saveDownloadedArtifactsJson(json: String) = context.dataStore.edit { it[KEY_DOWNLOADED_ARTIFACTS] = json }
    suspend fun saveRemoteArtifactsJson(json: String) = context.dataStore.edit { it[KEY_REMOTE_ARTIFACTS] = json }
    suspend fun saveBuildParameterSummariesJson(json: String) = context.dataStore.edit {
        it[KEY_BUILD_PARAMETER_SUMMARIES] = json
    }
    suspend fun savePendingAutoDownloadRunId(id: Long) = context.dataStore.edit { it[KEY_PENDING_AUTO_DOWNLOAD_RUN_ID] = id }
    suspend fun setDownloadMirrorBaseUrl(url: String) = context.dataStore.edit { it[KEY_DOWNLOAD_MIRROR_BASE_URL] = url }
    suspend fun setDownloadDirectory(path: String) = context.dataStore.edit { preferences ->
        val normalized = DownloadDirectoryUtils.normalizeDirectoryPath(path)
        if (normalized == DownloadDirectoryUtils.defaultDirectoryPath()) {
            preferences.remove(KEY_DOWNLOAD_DIRECTORY)
        } else {
            preferences[KEY_DOWNLOAD_DIRECTORY] = normalized
        }
    }
    suspend fun setDownloadThreadCount(value: Int) = context.dataStore.edit {
        it[KEY_DOWNLOAD_THREAD_COUNT] = value.coerceIn(1, 64)
    }
    suspend fun setPrebuiltGkiEnabled(workspace: String?, value: Boolean) = context.dataStore.edit {
        if (it[activeWorkspace] == workspace) it[prebuiltKey(it)] = value
    }
    suspend fun setArtifactSigningVerificationEnabled(v: Boolean) = context.dataStore.edit {
        it[KEY_ARTIFACT_SIGNING_VERIFICATION_ENABLED] = v
    }
    suspend fun saveForkArtifactSigningState(
        publicKey: String,
        secretName: String,
        releaseTag: String,
    ) = context.dataStore.edit {
        it[KEY_FORK_ARTIFACT_SIGNING_PUBLIC_KEY] = publicKey
        it[KEY_FORK_ARTIFACT_SIGNING_SECRET_NAME] = secretName
        it[KEY_FORK_ARTIFACT_SIGNING_RELEASE_TAG] = releaseTag
    }
    suspend fun saveForkArtifactSigningPublicKey(value: String) = context.dataStore.edit {
        it[KEY_FORK_ARTIFACT_SIGNING_PUBLIC_KEY] = value
    }
    suspend fun saveForkArtifactSigningReleaseTag(value: String) = context.dataStore.edit {
        it[KEY_FORK_ARTIFACT_SIGNING_RELEASE_TAG] = value
    }
    suspend fun saveForkArtifactSigningSecretName(value: String) = context.dataStore.edit {
        it[KEY_FORK_ARTIFACT_SIGNING_SECRET_NAME] = value
    }
    suspend fun clearForkArtifactSigningState() = context.dataStore.edit {
        it.remove(KEY_FORK_ARTIFACT_SIGNING_PUBLIC_KEY)
        it.remove(KEY_FORK_ARTIFACT_SIGNING_RELEASE_TAG)
        it.remove(KEY_FORK_ARTIFACT_SIGNING_SECRET_NAME)
    }
    suspend fun setAppUpdateStability(value: String) = context.dataStore.edit {
        it[KEY_APP_UPDATE_STABILITY] = normalizeAppUpdateStability(value)
    }
    suspend fun setAppUpdateLine(value: String) = context.dataStore.edit {
        it[KEY_APP_UPDATE_LINE] = normalizeAppUpdateLine(value)
    }
    suspend fun setPredictiveBackEnabled(v: Boolean) = context.dataStore.edit { it[KEY_PREDICTIVE_BACK_ENABLED] = v }
    suspend fun setRuntimeNavigationEnabled(v: Boolean) = context.dataStore.edit {
        it[KEY_RUNTIME_NAVIGATION_ENABLED] = v
    }
    suspend fun setWebViewDebugEnabled(v: Boolean) = context.dataStore.edit {
        it[KEY_WEBVIEW_DEBUG_ENABLED] = v
    }
    suspend fun acceptCurrentTerms() = context.dataStore.edit {
        it[KEY_TERMS_ACCEPTED_VERSION] = CURRENT_TERMS_VERSION
    }
    suspend fun saveFlashFilterJson(json: String) = context.dataStore.edit { it[KEY_FLASH_FILTER] = json }
    suspend fun saveGhostStateJson(ghostsJson: String, dismissedIdsJson: String) = context.dataStore.edit {
        it[KEY_GHOST_FAILED_RUNS] = ghostsJson
        it[KEY_DISMISSED_GHOST_RUN_IDS] = dismissedIdsJson
    }
    suspend fun setOobeCompleted(v: Boolean) = context.dataStore.edit {
        it[KEY_OOBE_COMPLETED] = v
    }
    suspend fun savePendingRootGrantProfileRecovery(record: RootGrantProfileRecoveryRecord) = context.dataStore.edit { preferences ->
        preferences[KEY_PENDING_ROOT_GRANT_RECOVERY_PACKAGE] = record.packageName.trim()
        preferences[KEY_PENDING_ROOT_GRANT_RECOVERY_UID] = record.uid.coerceAtLeast(0)
        val label = record.label.trim()
        if (label.isBlank()) {
            preferences.remove(KEY_PENDING_ROOT_GRANT_RECOVERY_LABEL)
        } else {
            preferences[KEY_PENDING_ROOT_GRANT_RECOVERY_LABEL] = label
        }
    }
    suspend fun clearPendingRootGrantProfileRecovery() = context.dataStore.edit { preferences ->
        preferences.remove(KEY_PENDING_ROOT_GRANT_RECOVERY_PACKAGE)
        preferences.remove(KEY_PENDING_ROOT_GRANT_RECOVERY_UID)
        preferences.remove(KEY_PENDING_ROOT_GRANT_RECOVERY_LABEL)
    }
    suspend fun addRootGrantProfileReadBlockedPackage(packageName: String) = context.dataStore.edit { preferences ->
        val cleanPackage = packageName.trim()
        if (cleanPackage.isBlank()) return@edit
        val current = preferences[KEY_ROOT_GRANT_PROFILE_READ_BLOCKED_PACKAGES].orEmpty()
        preferences[KEY_ROOT_GRANT_PROFILE_READ_BLOCKED_PACKAGES] = current + cleanPackage
    }
    suspend fun clearPendingAutoDownloadRunId() = context.dataStore.edit { it.remove(KEY_PENDING_AUTO_DOWNLOAD_RUN_ID) }
    suspend fun clearPreferencesResetNotice() = context.dataStore.edit {
        it.remove(KEY_PREFERENCES_RESET_NOTICE)
    }

    private fun workflowStepsVersionKey(lang: String) = intPreferencesKey("workflow_steps_version_$lang")

    suspend fun getWorkflowStepsVersion(lang: String): Int {
        val key = workflowStepsVersionKey(lang)
        return context.dataStore.data.map { it[key] ?: 0 }.first()
    }

    suspend fun setWorkflowStepsVersion(lang: String, version: Int) = context.dataStore.edit {
        it[workflowStepsVersionKey(lang)] = version
    }

    suspend fun clearAuth() = context.dataStore.edit {
        moveWorkspace(it, null)
        it.remove(KEY_ACCESS_TOKEN)
        it.remove(KEY_USERNAME)
        it.remove(KEY_AVATAR_URL)
        it.remove(KEY_FORK_REPO_NAME)
        it.remove(KEY_BUILD_BRANCH)
        it.remove(KEY_LAST_RUN_ID)
        it.remove(KEY_BUILD_QUEUE)
        it.asMap().keys.filter { key -> key.name.startsWith("build_queue_repo_") }.forEach { key -> it.remove(key) }
        it.remove(KEY_REMOTE_ARTIFACTS)
        it.remove(KEY_BUILD_PARAMETER_SUMMARIES)
        it.remove(KEY_PENDING_AUTO_DOWNLOAD_RUN_ID)
    }
}
