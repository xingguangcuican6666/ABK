package com.abk.kernel.ui.screens

import com.abk.kernel.utils.findActivity
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.abk.kernel.ui.blur.blurredCardBackground
import com.abk.kernel.ui.blur.blurredCardSurfaceColor
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import com.abk.kernel.agent.McpSession
import com.abk.kernel.agent.McpAccess
import com.abk.kernel.agent.McpPolicy
import com.abk.kernel.ui.components.AppFilterChip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.graphics.ColorUtils
import coil.compose.AsyncImage
import com.abk.kernel.BuildConfig
import com.abk.kernel.R
import com.abk.kernel.data.model.APP_UPDATE_LINE_DEV
import com.abk.kernel.data.model.APP_UPDATE_LINE_NORMAL
import com.abk.kernel.data.model.APP_UPDATE_STABILITY_STABLE
import com.abk.kernel.data.model.APP_UPDATE_STABILITY_UNSTABLE
import com.abk.kernel.data.model.AppUpdateCheckResult
import com.abk.kernel.data.model.ManagerSettingItem
import com.abk.kernel.data.model.ManagerSettingKind
import com.abk.kernel.data.model.normalizeAppUpdateLine
import com.abk.kernel.data.model.normalizeAppUpdateStability
import com.abk.kernel.data.repository.PreferencesRepository
import com.abk.kernel.data.repository.Result
import com.abk.kernel.ui.webui.ModuleWebUiActivity
import com.abk.kernel.utils.RootUtils
import com.abk.kernel.ui.blur.BlurScreenScaffold
import com.abk.kernel.ui.components.AbkInlineLoadingPill
import com.abk.kernel.ui.components.AbkScreenHorizontalPadding
import com.abk.kernel.ui.components.AbkSegmentedButtonOption
import com.abk.kernel.ui.components.AbkSingleChoiceSegmentedButtonRow
import com.abk.kernel.ui.components.AppButton
import com.abk.kernel.ui.components.AppDialog
import com.abk.kernel.ui.components.AppHeroCard
import com.abk.kernel.ui.components.AppIconButton
import com.abk.kernel.ui.components.AppListItem
import com.abk.kernel.ui.components.AppOutlinedButton
import com.abk.kernel.ui.components.AppPageBackground
import com.abk.kernel.ui.components.AppSectionCard
import com.abk.kernel.ui.components.AppSpinner
import com.abk.kernel.ui.components.AppStatusChip
import com.abk.kernel.ui.components.AppSwitchItem
import com.abk.kernel.ui.components.AppTextButton
import com.abk.kernel.ui.components.AppTopBar
import com.abk.kernel.ui.components.ObserveChildPageVisibility
import com.abk.kernel.ui.components.appFieldColors
import com.abk.kernel.ui.components.childPageOverlayEnterTransition
import com.abk.kernel.ui.components.childPageOverlayExitTransition
import com.abk.kernel.ui.components.childPageScrimExitTransition
import com.abk.kernel.ui.components.rememberAbkInteractiveRefreshPresentation
import com.abk.kernel.ui.components.rememberChildPageBackController
import com.abk.kernel.ui.components.rememberChildPageOverlayTransition
import com.abk.kernel.ui.theme.appPageBackgroundColor
import com.abk.kernel.ui.theme.uiSurfaceColor
import com.abk.kernel.utils.DownloadDirectoryUtils
import com.abk.kernel.utils.DownloadUtils
import com.abk.kernel.utils.LocaleHelper
import com.abk.kernel.viewmodel.MainUiState
import com.abk.kernel.viewmodel.MainViewModel
import com.abk.kernel.viewmodel.exportDiagnosticBundle
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    vm: MainViewModel,
    outerPadding: PaddingValues = PaddingValues(0.dp),
    onChildPageVisibleChange: (Boolean) -> Unit = {},
    onOpenInstalledModules: () -> Unit = {}
) {
    val state by vm.uiState.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showLogoutDialog by remember { mutableStateOf(false) }
    var showKernelRunnerSettings by remember { mutableStateOf(false) }
    var exportingDiagnostics by remember { mutableStateOf(false) }
    // Retain the selected panel while the shared back transition finishes.
    var selectedPanel by rememberSaveable { mutableStateOf(SettingsPanel.Build) }
    var showPanel by rememberSaveable { mutableStateOf(false) }
    var showLanguage by rememberSaveable { mutableStateOf(false) }
    var showThemeSettings by rememberSaveable { mutableStateOf(false) }
    var showAppProfileTemplates by rememberSaveable { mutableStateOf(false) }
    var showManagerTools by rememberSaveable { mutableStateOf(false) }
    var showKernelCapabilities by rememberSaveable { mutableStateOf(false) }
    var showSusfsControl by rememberSaveable { mutableStateOf(false) }
    var showAboutPage by rememberSaveable { mutableStateOf(false) }
    var showOpenSourceLicenses by rememberSaveable { mutableStateOf(false) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    val showChildPage = showPanel || showThemeSettings || showAppProfileTemplates || showManagerTools || showKernelCapabilities ||
        showSusfsControl || showAboutPage || showOpenSourceLicenses
    val childPageTransition = rememberChildPageOverlayTransition(
        visible = showChildPage,
        label = "settings-child-page"
    )
    val motionScheme = MaterialTheme.motionScheme

    LaunchedEffect(Unit) {
        vm.refreshManagerSettings(force = true)
        vm.refreshSusfsState(force = true)
    }

    LaunchedEffect(state.hasNativeManagerPermission, state.runtimeNavigationEnabled) {
        if (state.hasNativeManagerPermission && state.runtimeNavigationEnabled) vm.refreshAbkRuntimeStatus()
        if (!state.hasNativeManagerPermission) {
            showAppProfileTemplates = false
            showManagerTools = false
        }
    }

    LaunchedEffect(state.appUpdatePendingInstallPath) {
        val apkPath = state.appUpdatePendingInstallPath ?: return@LaunchedEffect
        launchAppUpdateInstaller(context, apkPath)
        vm.consumeAppUpdatePendingInstallPath()
    }

    fun closeChildPage() {
        showPanel = false
        showThemeSettings = false
        showAppProfileTemplates = false
        showManagerTools = false
        showKernelCapabilities = false
        showSusfsControl = false
        showAboutPage = false
        showOpenSourceLicenses = false
    }

    val childPageBack = rememberChildPageBackController(
        enabled = showChildPage,
        predictiveBackEnabled = state.predictiveBackEnabled,
        onBack = ::closeChildPage,
    )

    ObserveChildPageVisibility(
        transition = childPageTransition,
        onVisibleChange = onChildPageVisibleChange,
        onAfterExitAnimation = { childPageBack.resetProgress() }
    )

    DisposableEffect(Unit) {
        onDispose { onChildPageVisibleChange(false) }
    }

    fun openThemeSettings() {
        childPageBack.resetProgress()
        showAppProfileTemplates = false
        showManagerTools = false
        showKernelCapabilities = false
        showSusfsControl = false
        showAboutPage = false
        showOpenSourceLicenses = false
        showThemeSettings = true
    }

    fun openAppProfileTemplates() {
        childPageBack.resetProgress()
        showThemeSettings = false
        showManagerTools = false
        showKernelCapabilities = false
        showSusfsControl = false
        showAboutPage = false
        showOpenSourceLicenses = false
        showAppProfileTemplates = true
        vm.refreshAppProfileTemplates()
    }

    fun openManagerTools() {
        childPageBack.resetProgress()
        showThemeSettings = false
        showAppProfileTemplates = false
        showSusfsControl = false
        showKernelCapabilities = false
        showAboutPage = false
        showOpenSourceLicenses = false
        showManagerTools = true
        vm.refreshManagerTools(force = true)
    }

    fun openKernelCapabilities() {
        childPageBack.resetProgress()
        showThemeSettings = false
        showAppProfileTemplates = false
        showManagerTools = false
        showSusfsControl = false
        showAboutPage = false
        showOpenSourceLicenses = false
        showKernelCapabilities = true
        vm.refreshKernelCapabilities(force = true)
    }

    fun openSusfsControl() {
        childPageBack.resetProgress()
        showThemeSettings = false
        showAppProfileTemplates = false
        showManagerTools = false
        showKernelCapabilities = false
        showAboutPage = false
        showOpenSourceLicenses = false
        showSusfsControl = true
        vm.refreshSusfsState(force = true)
    }

    fun openAboutPage() {
        childPageBack.resetProgress()
        showThemeSettings = false
        showAppProfileTemplates = false
        showManagerTools = false
        showKernelCapabilities = false
        showOpenSourceLicenses = false
        showAboutPage = true
    }

    fun openOpenSourceLicenses() {
        childPageBack.resetProgress()
        showThemeSettings = false
        showAppProfileTemplates = false
        showManagerTools = false
        showKernelCapabilities = false
        showAboutPage = false
        showOpenSourceLicenses = true
    }

    fun exportDiagnostics() {
        if (exportingDiagnostics) return
        scope.launch {
            exportingDiagnostics = true
            runCatching {
                exportDiagnosticBundle(context, state)
            }.onSuccess { result ->
                shareDiagnosticBundle(context, result.zipFile)
                if (result.warnings.isNotEmpty()) {
                    vm.showSnackbar(
                        context.getString(
                            R.string.settings_export_diagnostics_partial,
                            result.warnings.size
                        ),
                        longDuration = true
                    )
                }
            }.onFailure { error ->
                vm.showSnackbar(
                    context.getString(
                        R.string.settings_export_diagnostics_failed,
                        error.message ?: error::class.java.simpleName
                    ),
                    longDuration = true
                )
            }
            exportingDiagnostics = false
        }
    }

    if (showLanguage) {
        AppDialog(
            onDismissRequest = { showLanguage = false },
            title = { Text(stringResource(R.string.settings_language)) },
            text = {
                Column {
                    LanguageSettingsItem(LocaleHelper.getLanguage(context)) { lang ->
                        showLanguage = false
                        if (lang != LocaleHelper.getLanguage(context)) {
                            LocaleHelper.setLanguage(context, lang)
                            vm.onUiLanguageChanged()
                            context.findActivity()?.recreate()
                        }
                    }
                }
            },
            confirmButton = {
                AppTextButton(onClick = { showLanguage = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }

    if (showLogoutDialog) {
        AppDialog(
            onDismissRequest = { showLogoutDialog = false },
            icon = { Icon(Icons.Default.Logout, null) },
            title = { Text(stringResource(R.string.settings_logout_title)) },
            text = { Text(stringResource(R.string.settings_logout_message)) },
            confirmButton = {
                AppButton(
                    onClick = { showLogoutDialog = false; vm.logout() },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text(stringResource(R.string.confirm)) }
            },
            dismissButton = {
                AppTextButton(onClick = { showLogoutDialog = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }

    if (showKernelRunnerSettings) {
        KernelRunnerSettingsDialog(
            state = state.kernelRunnerSettings,
            onRefresh = vm::refreshKernelRunnerSettings,
            onSave = vm::saveKernelRunnerSettings,
            onDismiss = { showKernelRunnerSettings = false }
        )
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val childPageTopInset = outerPadding.calculateTopPadding()
        val childPageBottomInset = outerPadding.calculateBottomPadding()
        val childPageModifier = Modifier
            .fillMaxWidth()
            .height(maxHeight + childPageTopInset + childPageBottomInset)
            .offset(y = -childPageTopInset)
        BlurScreenScaffold(
            blurConfig = state.blurConfig,
            containerColor = appPageBackgroundColor(uiSurfaceColor(MaterialTheme.colorScheme.surface)),
            topBar = {
                AppTopBar(
                    title = stringResource(R.string.settings_title),
                    scrollBehavior = scrollBehavior,
                    enableBlur = state.blurEnabled
                )
            }
        ) { topBarHeight ->
            SettingsIndex(
                state = state,
                modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
                topPadding = topBarHeight,
                bottomPadding = outerPadding.calculateBottomPadding(),
                exportingDiagnostics = exportingDiagnostics,
                onOpenPanel = { panel ->
                    childPageBack.resetProgress()
                    selectedPanel = panel
                    showPanel = true
                },
                onLogin = vm::openLoginOobe,
                repositorySwitch = { BuildRepositorySwitch(state, vm, showBanner = false) },
                onLogout = { showLogoutDialog = true },
                onTheme = ::openThemeSettings,
                onLanguage = { showLanguage = true },
                onNotify = vm::setNotifyBuild,
                onAbout = ::openAboutPage,
                onLicenses = ::openOpenSourceLicenses,
                onExport = ::exportDiagnostics
            ) {
                ManagerInjectedSettingsGroup(
                    state = state, vm = vm,
                    onOpenAppProfileTemplates = ::openAppProfileTemplates,
                    onOpenManagerTools = ::openManagerTools,
                    onOpenKernelCapabilities = ::openKernelCapabilities,
                    onOpenSusfsControl = ::openSusfsControl,
                    onOpenInstalledModules = onOpenInstalledModules
                )
            }
        }

        childPageTransition.AnimatedVisibility(
            visible = { it },
            enter = fadeIn(animationSpec = motionScheme.defaultEffectsSpec()),
            exit = childPageScrimExitTransition(state.predictiveBackEnabled, motionScheme),
            modifier = childPageModifier
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = childPageBack.scrimAlpha))
            )
        }

        childPageTransition.AnimatedVisibility(
            visible = { it && showPanel },
            enter = childPageOverlayEnterTransition(state.predictiveBackEnabled, motionScheme),
            exit = childPageOverlayExitTransition(state.predictiveBackEnabled, motionScheme),
            modifier = childPageModifier
        ) {
            Box(Modifier.fillMaxSize().then(childPageBack.backTransformModifier())) {
                SettingsPageBackground(state.customBackgroundUri, state.backgroundImageEnabled)
                BlurScreenScaffold(
                    blurConfig = state.blurConfig,
                    containerColor = Color.Transparent,
                    topBar = {
                        AppTopBar(
                            title = stringResource(selectedPanel.title),
                            enableBlur = state.blurEnabled,
                            navigationIcon = {
                                AppIconButton(onClick = childPageBack::requestDismiss) {
                                    Icon(Icons.Default.ArrowBack, stringResource(R.string.settings_back))
                                }
                            }
                        )
                    }
                ) { height ->
                    key(selectedPanel) {
                        Column(
                            Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())
                                .padding(horizontal = AbkScreenHorizontalPadding)
                                .padding(top = height + 10.dp, bottom = 32.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            when (selectedPanel) {
                                SettingsPanel.Mcp -> McpPreferences()
                                SettingsPanel.Build -> BuildPreferences(state, vm) { showKernelRunnerSettings = true }
                                SettingsPanel.Downloads -> DownloadPreferences(state, vm)
                                SettingsPanel.Security -> SecuritySettingsGroup(state, vm)
                                SettingsPanel.Updates -> UpdatePreferences(state, vm)
                            }
                        }
                    }
                }
            }
        }

        childPageTransition.AnimatedVisibility(
            visible = { it && showThemeSettings },
            enter = childPageOverlayEnterTransition(state.predictiveBackEnabled, motionScheme),
            exit = childPageOverlayExitTransition(state.predictiveBackEnabled, motionScheme),
            modifier = childPageModifier
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(childPageBack.backTransformModifier())
            ) {
                SettingsPageBackground(
                    backgroundUri = state.customBackgroundUri,
                    backgroundImageEnabled = state.backgroundImageEnabled
                )
                BlurScreenScaffold(
                    blurConfig = state.blurConfig,
                    containerColor = Color.Transparent,
                    topBar = {
                        AppTopBar(
                            title = stringResource(R.string.settings_theme),
                            navigationIcon = {
                                AppIconButton(onClick = childPageBack::requestDismiss) {
                                    Icon(Icons.Default.ArrowBack, contentDescription = stringResource(R.string.settings_back))
                                }
                            },
                            enableBlur = state.blurEnabled
                        )
                    }
                ) { topBarHeight ->
                    ThemeSettingsScreen(
                        topBarHeight = topBarHeight,
                        themeMode = state.themeMode,
                        dynamicColorEnabled = state.dynamicColorEnabled,
                        customThemeColorArgb = state.customThemeColorArgb,
                        customAccentColorArgb = state.customAccentColorArgb,
                        backgroundUri = state.customBackgroundUri,
                        backgroundImageEnabled = state.backgroundImageEnabled,
                        uiSurfaceAlpha = state.uiSurfaceAlpha,
                        blurEnabled = state.blurEnabled,
                        blurBackgroundExpEnabled = state.blurBackgroundExpEnabled,
                        predictiveBackEnabled = state.predictiveBackEnabled,
                        onThemeModeChange = { value -> vm.setThemeMode(value) },
                        onDynamicColorEnabledChange = { enabled, themeColor, accentColor ->
                            vm.setDynamicColorEnabled(enabled, themeColor, accentColor)
                        },
                        onCustomThemeColorsChange = { themeColor, accentColor ->
                            vm.setCustomThemeColors(themeColor, accentColor)
                        },
                        onBackgroundImageChange = { uri -> vm.setBackgroundImageUri(uri) },
                        onBackgroundImageEnabledChange = { enabled -> vm.setBackgroundImageEnabled(enabled) },
                        onUiSurfaceAlphaChange = { alpha -> vm.setUiSurfaceAlpha(alpha) },
                        onUiSurfaceAlphaPreviewChange = { alpha -> vm.setUiSurfaceAlphaPreview(alpha) },
                        onBlurEnabledChange = vm::setBlurEnabled,
                        onBlurBackgroundExpEnabledChange = vm::setBlurBackgroundExpEnabled,
                        onPredictiveBackEnabledChange = vm::setPredictiveBackEnabled,
                        onUiSurfaceAlphaSync = vm::syncUiSurfaceAlphaPreview
                    )
                }
            }
        }

        childPageTransition.AnimatedVisibility(
            visible = { it && showAppProfileTemplates },
            enter = childPageOverlayEnterTransition(state.predictiveBackEnabled, motionScheme),
            exit = childPageOverlayExitTransition(state.predictiveBackEnabled, motionScheme),
            modifier = childPageModifier
        ) {
            val refreshPresentation = rememberAbkInteractiveRefreshPresentation(loading = state.appProfileTemplatesLoading)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(childPageBack.backTransformModifier())
            ) {
                SettingsPageBackground(
                    backgroundUri = state.customBackgroundUri,
                    backgroundImageEnabled = state.backgroundImageEnabled
                )
                BlurScreenScaffold(
                    blurConfig = state.blurConfig,
                    containerColor = Color.Transparent,
                    topBar = {
                        AppTopBar(
                            title = stringResource(R.string.settings_app_profile_templates),
                            navigationIcon = {
                                AppIconButton(onClick = childPageBack::requestDismiss) {
                                    Icon(Icons.Default.ArrowBack, contentDescription = stringResource(R.string.settings_back))
                                }
                            },
                            enableBlur = state.blurEnabled,
                            actions = {
                                AppIconButton(onClick = {
                                    refreshPresentation.beginRefresh()
                                    vm.refreshAppProfileTemplates()
                                }) {
                                    Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.refresh))
                                }
                            }
                        )
                    }
                ) { topBarHeight ->
                    AppProfileTemplateSettingsScreen(
                        topBarHeight = topBarHeight,
                        state = state,
                        showRefreshLoading = refreshPresentation.showLoading && state.appProfileTemplates.isNotEmpty(),
                        onRefresh = {
                            refreshPresentation.beginRefresh()
                            vm.refreshAppProfileTemplates()
                        },
                        onSelect = vm::selectAppProfileTemplate,
                        onSave = vm::saveAppProfileTemplate,
                        onDelete = vm::deleteAppProfileTemplate
                    )
                }
            }
        }

        childPageTransition.AnimatedVisibility(
            visible = { it && showManagerTools },
            enter = childPageOverlayEnterTransition(state.predictiveBackEnabled, motionScheme),
            exit = childPageOverlayExitTransition(state.predictiveBackEnabled, motionScheme),
            modifier = childPageModifier
        ) {
            val refreshPresentation = rememberAbkInteractiveRefreshPresentation(loading = state.managerToolsLoading)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(childPageBack.backTransformModifier())
            ) {
                SettingsPageBackground(
                    backgroundUri = state.customBackgroundUri,
                    backgroundImageEnabled = state.backgroundImageEnabled
                )
                BlurScreenScaffold(
                    blurConfig = state.blurConfig,
                    containerColor = Color.Transparent,
                    topBar = {
                        AppTopBar(
                            title = stringResource(R.string.settings_tools),
                            navigationIcon = {
                                AppIconButton(onClick = childPageBack::requestDismiss) {
                                    Icon(Icons.Default.ArrowBack, contentDescription = stringResource(R.string.settings_back))
                                }
                            },
                            enableBlur = state.blurEnabled,
                            actions = {
                                AppIconButton(onClick = {
                                    refreshPresentation.beginRefresh()
                                    vm.refreshManagerTools(force = true)
                                }) {
                                    Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.refresh))
                                }
                            }
                        )
                    }
                ) { topBarHeight ->
                    ManagerToolsSettingsScreen(
                        topBarHeight = topBarHeight,
                        state = state,
                        showRefreshLoading = refreshPresentation.showLoading,
                        onSelinuxChange = vm::setSelinuxEnforcing,
                        onBackupAllowlist = vm::backupRootGrantAllowlist,
                        onRestoreAllowlist = vm::restoreRootGrantAllowlist
                    )
                }
            }
        }

        childPageTransition.AnimatedVisibility(
            visible = { it && showKernelCapabilities },
            enter = childPageOverlayEnterTransition(state.predictiveBackEnabled, motionScheme),
            exit = childPageOverlayExitTransition(state.predictiveBackEnabled, motionScheme),
            modifier = childPageModifier
        ) {
            val refreshPresentation = rememberAbkInteractiveRefreshPresentation(loading = state.kernelCapabilitiesLoading)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(childPageBack.backTransformModifier())
            ) {
                SettingsPageBackground(
                    backgroundUri = state.customBackgroundUri,
                    backgroundImageEnabled = state.backgroundImageEnabled
                )
                BlurScreenScaffold(
                    blurConfig = state.blurConfig,
                    containerColor = Color.Transparent,
                    topBar = {
                        AppTopBar(
                            title = stringResource(R.string.settings_kernel_capabilities),
                            navigationIcon = {
                                AppIconButton(onClick = childPageBack::requestDismiss) {
                                    Icon(Icons.Default.ArrowBack, contentDescription = stringResource(R.string.settings_back))
                                }
                            },
                            enableBlur = state.blurEnabled,
                            actions = {
                                AppIconButton(onClick = {
                                    refreshPresentation.beginRefresh()
                                    vm.refreshKernelCapabilities(force = true)
                                }) {
                                    Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.refresh))
                                }
                            }
                        )
                    }
                ) { topBarHeight ->
                    KernelCapabilitiesSettingsScreen(
                        topBarHeight = topBarHeight,
                        state = state,
                        showRefreshLoading = refreshPresentation.showLoading,
                        onRefresh = {
                            refreshPresentation.beginRefresh()
                            vm.refreshKernelCapabilities(force = true)
                        },
                        onTcpAlgorithmSelected = vm::setTcpCongestionControlAlgorithm
                    )
                }
            }
        }

        childPageTransition.AnimatedVisibility(
            visible = { it && showSusfsControl },
            enter = childPageOverlayEnterTransition(state.predictiveBackEnabled, motionScheme),
            exit = childPageOverlayExitTransition(state.predictiveBackEnabled, motionScheme),
            modifier = childPageModifier
        ) {
            val refreshPresentation = rememberAbkInteractiveRefreshPresentation(loading = state.susfsLoading)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(childPageBack.backTransformModifier())
            ) {
                SettingsPageBackground(
                    backgroundUri = state.customBackgroundUri,
                    backgroundImageEnabled = state.backgroundImageEnabled
                )
                BlurScreenScaffold(
                    blurConfig = state.blurConfig,
                    containerColor = Color.Transparent,
                    topBar = {
                        AppTopBar(
                            title = stringResource(R.string.susfs_title),
                            navigationIcon = {
                                AppIconButton(onClick = childPageBack::requestDismiss) {
                                    Icon(Icons.Default.ArrowBack, contentDescription = stringResource(R.string.settings_back))
                                }
                            },
                            enableBlur = state.blurEnabled,
                            actions = {
                                AppIconButton(onClick = {
                                    refreshPresentation.beginRefresh()
                                    vm.refreshSusfsState(force = true)
                                }) {
                                    Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.refresh))
                                }
                            }
                        )
                    }
                ) { topBarHeight ->
                    SusfsControlScreen(
                        topBarHeight = topBarHeight,
                        state = state,
                        showRefreshLoading = refreshPresentation.showLoading,
                        onApply = vm::applySusfsConfig,
                        onReset = vm::resetSusfsConfig,
                        onRefresh = {
                            refreshPresentation.beginRefresh()
                            vm.refreshSusfsState(force = true)
                        }
                    )
                }
            }
        }

        childPageTransition.AnimatedVisibility(
            visible = { it && showAboutPage },
            enter = childPageOverlayEnterTransition(state.predictiveBackEnabled, motionScheme),
            exit = childPageOverlayExitTransition(state.predictiveBackEnabled, motionScheme),
            modifier = childPageModifier
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(childPageBack.backTransformModifier())
            ) {
                SettingsPageBackground(
                    backgroundUri = state.customBackgroundUri,
                    backgroundImageEnabled = state.backgroundImageEnabled
                )
                BlurScreenScaffold(
                    blurConfig = state.blurConfig,
                    containerColor = Color.Transparent,
                    topBar = {
                        AppTopBar(
                            title = stringResource(R.string.settings_about_title),
                            navigationIcon = {
                                AppIconButton(onClick = childPageBack::requestDismiss) {
                                    Icon(Icons.Default.ArrowBack, contentDescription = stringResource(R.string.settings_back))
                                }
                            },
                            enableBlur = state.blurEnabled
                        )
                    }
                ) { topBarHeight ->
                    AboutRepositoryScreen(
                        topBarHeight = topBarHeight,
                        onOpenUrl = { openUrl(context, it) },
                        onOpenSourceLicenses = ::openOpenSourceLicenses
                    )
                }
            }
        }

        childPageTransition.AnimatedVisibility(
            visible = { it && showOpenSourceLicenses },
            enter = childPageOverlayEnterTransition(state.predictiveBackEnabled, motionScheme),
            exit = childPageOverlayExitTransition(state.predictiveBackEnabled, motionScheme),
            modifier = childPageModifier
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(childPageBack.backTransformModifier())
            ) {
                SettingsPageBackground(
                    backgroundUri = state.customBackgroundUri,
                    backgroundImageEnabled = state.backgroundImageEnabled
                )
                BlurScreenScaffold(
                    blurConfig = state.blurConfig,
                    containerColor = Color.Transparent,
                    topBar = {
                        AppTopBar(
                            title = stringResource(R.string.settings_open_source_licenses),
                            navigationIcon = {
                                AppIconButton(onClick = childPageBack::requestDismiss) {
                                    Icon(Icons.Default.ArrowBack, contentDescription = stringResource(R.string.settings_back))
                                }
                            },
                            enableBlur = state.blurEnabled
                        )
                    }
                ) { topBarHeight ->
                    OpenSourceLicensesScreen(
                        topBarHeight = topBarHeight,
                        onOpenUrl = { openUrl(context, it) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsPageBackground(
    backgroundUri: String?,
    backgroundImageEnabled: Boolean
) {
    AppPageBackground(
        backgroundUri = backgroundUri,
        backgroundImageEnabled = backgroundImageEnabled
    )
}

internal enum class SettingsPanel(val title: Int) {
    Mcp(R.string.mcp_title),
    Build(R.string.settings_build_options),
    Downloads(R.string.settings_download_options),
    Security(R.string.settings_security),
    Updates(R.string.settings_app_update)
}

@Composable
private fun SettingsPanelCard(
    compact: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = MaterialTheme.shapes.large
    val c = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().clip(shape).blurredCardBackground(shape)
            .background(blurredCardSurfaceColor(c.surfaceContainer))
            .border(1.dp, c.onSurface.copy(alpha = .07f), shape)
            .padding(if (compact) 5.dp else 14.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 0.dp else 8.dp),
        content = content
    )
}

@Composable
private fun SettingsCategory(title: Int, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(stringResource(title), Modifier.padding(start = 4.dp).semantics { heading() },
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        SettingsPanelCard(compact = true, content = content)
    }
}

@Composable
private fun SettingsLink(
    title: Int, icon: ImageVector, onClick: () -> Unit, detail: String? = null, busy: Boolean = false
) {
    AppListItem(
        title = stringResource(title), leadingIcon = icon, subtitle = detail,
        enabled = !busy, onClick = onClick,
        trailingContent = {
            if (busy) AppSpinner(Modifier.size(18.dp))
            else Icon(Icons.Default.ChevronRight, null, Modifier.size(19.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    )
}

@Composable
internal fun SettingsIndex(
    state: MainUiState,
    modifier: Modifier,
    topPadding: Dp,
    bottomPadding: Dp,
    exportingDiagnostics: Boolean,
    onOpenPanel: (SettingsPanel) -> Unit,
    onLogin: () -> Unit,
    onLogout: () -> Unit,
    onTheme: () -> Unit,
    onLanguage: () -> Unit,
    onNotify: (Boolean) -> Unit,
    onAbout: () -> Unit,
    onLicenses: () -> Unit,
    onExport: () -> Unit,
    repositorySwitch: (@Composable () -> Unit)? = null,
    managerContent: @Composable () -> Unit
) {
    val language = when (LocaleHelper.getLanguage(LocalContext.current)) {
        LocaleHelper.LANG_EN -> R.string.settings_language_en
        LocaleHelper.LANG_RU -> R.string.settings_language_ru
        else -> R.string.settings_language_zh
    }
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(horizontal = AbkScreenHorizontalPadding)
            .padding(top = topPadding + 8.dp, bottom = bottomPadding + 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        SettingsPanelCard(compact = true) {
            state.user?.let { user ->
                AppListItem(
                    title = user.login,
                    subtitle = user.name ?: user.htmlUrl,
                    leadingContent = {
                        AsyncImage(
                            model = user.avatarUrl,
                            contentDescription = null,
                            modifier = Modifier.size(42.dp)
                                .clip(CircleShape)
                        )
                    },
                    trailingContent = {
                        AppIconButton(onClick = onLogout) {
                            Icon(
                                Icons.Default.Logout,
                                contentDescription = stringResource(R.string.settings_logout_desc),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                )
                val forkUrl = state.forkRepo?.let { repo ->
                    repo.htmlUrl.takeIf { it.isNotBlank() } ?: "https://github.com/${repo.fullName}"
                }
                val openCtx = LocalContext.current
                val onForkClick: (() -> Unit)? = if (forkUrl != null) {
                    { openUrl(openCtx, forkUrl) }
                } else null
                AppListItem(
                    title = stringResource(R.string.settings_fork_repo),
                    subtitle = state.buildRepositoryLabel ?: stringResource(R.string.settings_waiting_fork),
                    leadingIcon = Icons.Default.ForkRight,
                    onClick = onForkClick
                )
                repositorySwitch?.invoke()
            } ?: AppListItem(
                title = stringResource(R.string.settings_not_logged_in),
                subtitle = stringResource(R.string.settings_login_hint),
                leadingIcon = Icons.Default.AccountCircle,
                trailingContent = {
                    Icon(
                        Icons.Default.ChevronRight,
                        contentDescription = stringResource(R.string.settings_login_hint)
                    )
                },
                onClick = onLogin
            )
        }
        WorkspaceReadOnlyBanner(state)
        SettingsCategory(R.string.settings_section_general) {
            SettingsLink(R.string.settings_color_appearance, Icons.Default.Palette, onTheme,
                "${themeModeLabel(state.themeMode)} · ${dynamicColorLabel(state.dynamicColorEnabled)}")
            SettingsLink(R.string.settings_language, Icons.Default.Language, onLanguage, stringResource(language))
            AppSwitchItem(title = stringResource(R.string.settings_notify_build), icon = Icons.Default.Notifications,
                checked = state.buildDefaults.notifyBuild, onCheckedChange = onNotify)
            SettingsLink(SettingsPanel.Mcp.title, Icons.Default.Hub, { onOpenPanel(SettingsPanel.Mcp) },
                stringResource(mcpStatus(McpSession.token.value != null, McpSession.busy.value)))
        }
        SettingsCategory(R.string.settings_section_workflow) {
            SettingsLink(SettingsPanel.Build.title, Icons.Default.Build,
                { onOpenPanel(SettingsPanel.Build) }, stringResource(R.string.settings_build_summary))
            SettingsLink(SettingsPanel.Downloads.title, Icons.Default.Download,
                { onOpenPanel(SettingsPanel.Downloads) }, stringResource(R.string.settings_download_summary))
            SettingsLink(SettingsPanel.Security.title, Icons.Default.VerifiedUser,
                { onOpenPanel(SettingsPanel.Security) }, stringResource(R.string.settings_security_summary))
        }
        if (state.managerSettingsItems.isNotEmpty() || state.managerSettingsLoading || state.managerSettingsError != null) {
            SettingsCategory(R.string.settings_section_management) {
                var expanded by rememberSaveable { mutableStateOf(false) }
                AppListItem(
                    title = state.managerSettingsTitle.ifBlank { stringResource(R.string.settings_manager_settings) },
                    subtitle = if (state.managerSettingsError != null) stringResource(R.string.settings_manager_load_failed) else null,
                    leadingIcon = Icons.Default.Tune,
                    onClick = { expanded = !expanded },
                    trailingContent = {
                        if (state.managerSettingsLoading) AppSpinner(Modifier.size(18.dp))
                        else Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                    }
                )
                AnimatedVisibility(expanded) { managerContent() }
            }
        }
        if (state.runtimeNavigationEnabled && state.hasNativeManagerPermission) {
            val modules = state.abkRuntimeStatus?.modules.orEmpty().filter {
                it.enabled && !it.remove && it.hasWebUi && RootUtils.isSafeModuleIdForPath(it.id)
            }.distinctBy { it.id }
            if (modules.isNotEmpty()) SettingsCategory(R.string.settings_module_pages) {
                val context = LocalContext.current
                modules.forEach { module ->
                    val name = module.name.ifBlank { module.id }
                    AppListItem(
                        title = name,
                        subtitle = module.id,
                        leadingIcon = Icons.Default.Tune,
                        onClick = {
                            context.startActivity(Intent(context, ModuleWebUiActivity::class.java)
                                .putExtra(ModuleWebUiActivity.EXTRA_MODULE_ID, module.id)
                                .putExtra(ModuleWebUiActivity.EXTRA_MODULE_NAME, name))
                        },
                        trailingContent = { Icon(Icons.Default.ChevronRight, null) }
                    )
                }
            }
        }
        SettingsCategory(R.string.settings_section_support) {
            SettingsLink(SettingsPanel.Updates.title, Icons.Default.SystemUpdate,
                { onOpenPanel(SettingsPanel.Updates) },
                when {
                    state.appUpdateDownloading -> stringResource(R.string.settings_app_update_downloading_progress,
                        state.appUpdateDownloadProgress)
                    state.appUpdateInfo?.hasUpdate == true -> stringResource(R.string.settings_app_update_available)
                    else -> "v${BuildConfig.VERSION_NAME} · ${appUpdateStabilityLabel(state.appUpdateStability)}"
                })
            SettingsLink(R.string.settings_about, Icons.Default.Info, onAbout)
            SettingsLink(R.string.settings_open_source_licenses, Icons.Default.Article, onLicenses)
            SettingsLink(R.string.settings_export_diagnostics, Icons.Default.BugReport, onExport, busy = exportingDiagnostics)
        }
    }
}

@Composable
private fun WorkspaceSwitch(
    title: Int, icon: ImageVector, default: Boolean, overrideValue: Boolean?, change: (Boolean?) -> Unit
) {
    SwitchSettingsItem(
        icon = icon, title = stringResource(title),
        subtitle = stringResource(if (overrideValue == null) R.string.settings_inherit else R.string.settings_override),
        checked = overrideValue ?: default, onCheckedChange = { change(it) }
    )
    if (overrideValue != null) {
        AppTextButton(onClick = { change(null) }) { Text(stringResource(R.string.settings_inherit)) }
    }
}

@Composable
private fun BuildPreferences(state: MainUiState, vm: MainViewModel, onOpenKernelRunnerSettings: () -> Unit) {
    SettingsPanelCard {
        state.buildRepositoryLabel?.let { label ->
            Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(16.dp))
            val defaults = state.buildDefaults
            WorkspaceSwitch(R.string.settings_notify_build, Icons.Default.Notifications,
                defaults.notifyBuild, defaults.notificationOverride) { vm.setBuildOverride(state, true, it) }
            WorkspaceSwitch(R.string.settings_auto_download, Icons.Default.Download,
                defaults.autoDownload, defaults.downloadOverride) { vm.setBuildOverride(state, false, it) }
        }
        if (state.kernelRunnerSettings.context != null && state.runnerTargets.isNotEmpty()) AppListItem(
            title = stringResource(R.string.settings_kernel_runner_title),
            subtitle = state.buildRepositoryLabel,
            leadingIcon = Icons.Default.Computer,
            onClick = onOpenKernelRunnerSettings,
            trailingContent = { Icon(Icons.Default.ChevronRight, contentDescription = null) }
        )
        SwitchSettingsItem(
            icon = Icons.Default.Sync,
            title = stringResource(R.string.settings_workflow_foreground_refresh),
            subtitle = stringResource(R.string.settings_workflow_foreground_refresh_desc),
            checked = state.workflowForegroundRefreshEnabled,
            onCheckedChange = { vm.setWorkflowForegroundRefreshEnabled(it) }
        )
        AnimatedVisibility(
            visible = state.workflowForegroundRefreshEnabled,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            WorkflowForegroundRefreshIntervalPicker(
                selectedSec = state.workflowForegroundRefreshIntervalSec,
                onSelect = { vm.setWorkflowForegroundRefreshIntervalSec(it) }
            )
        }
    }
}

@Composable
private fun DownloadPreferences(state: MainUiState, vm: MainViewModel) {
    SettingsPanelCard {
        SwitchSettingsItem(
            icon = Icons.Default.Download,
            title = stringResource(R.string.settings_auto_download),
            subtitle = stringResource(R.string.settings_auto_download_desc),
            checked = state.buildDefaults.autoDownload,
            onCheckedChange = { vm.setAutoDownload(it) }
        )
        if (state.workspaceRules.prebuilt && (!state.isLoggedIn || state.buildOverlay != null)) SwitchSettingsItem(
            icon = Icons.Default.CloudDownload,
            title = stringResource(R.string.settings_prebuilt_gki),
            subtitle = state.buildRepositoryLabel ?: stringResource(R.string.settings_prebuilt_gki_desc),
            checked = state.prebuiltGkiEnabled,
            onCheckedChange = { vm.setPrebuiltGkiEnabled(state.preferenceWorkspace, it) }
        )
        Spacer(Modifier.height(10.dp))
        DownloadDirectorySettingsItem(
            value = state.downloadDirectory,
            onValueChange = { vm.setDownloadDirectory(it) }
        )
        Spacer(Modifier.height(10.dp))
        MirrorSettingsItem(
            value = state.downloadMirrorBaseUrl,
            onValueChange = { vm.setDownloadMirrorBaseUrl(it) }
        )
        AppListItem(
            title = stringResource(R.string.settings_download_threads),
            subtitle = stringResource(R.string.settings_download_threads_desc, state.downloadThreadCount),
            leadingIcon = Icons.Default.Speed
        )
        Slider(
            value = state.downloadThreadCount.toFloat(),
            onValueChange = { vm.setDownloadThreadCount(it.toInt()) },
            valueRange = 1f..64f,
            steps = 62,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
        )
        dev.abk.ui.AbkDivider()
        val hasArtifacts = state.downloadedArtifacts.isNotEmpty()
        var showClearArtifactsDialog by remember { mutableStateOf(false) }
        AppListItem(
            title = stringResource(R.string.settings_clear_artifacts),
            subtitle = if (hasArtifacts) {
                val count = state.downloadedArtifacts.size
                val totalBytes = state.downloadedArtifacts.sumOf { it.sizeBytes }
                "$count ${stringResource(R.string.settings_clear_artifacts_files)} · ${DownloadUtils.formatSize(totalBytes)}"
            } else {
                stringResource(R.string.settings_clear_artifacts_empty)
            },
            leadingIcon = Icons.Default.Delete,
            enabled = hasArtifacts,
            onClick = if (hasArtifacts) {{ showClearArtifactsDialog = true }} else null
        )
        if (showClearArtifactsDialog) {
            AppDialog(
                onDismissRequest = { showClearArtifactsDialog = false },
                icon = { Icon(Icons.Default.Delete, contentDescription = null) },
                title = { Text(stringResource(R.string.settings_clear_artifacts_title)) },
                text = { Text(stringResource(R.string.settings_clear_artifacts_message)) },
                confirmButton = {
                    AppTextButton(onClick = {
                        vm.clearAllDownloadedArtifacts()
                        showClearArtifactsDialog = false
                    }) {
                        Text(stringResource(R.string.settings_clear_artifacts_confirm))
                    }
                },
                dismissButton = {
                    AppTextButton(onClick = { showClearArtifactsDialog = false }) {
                        Text(stringResource(android.R.string.cancel))
                    }
                }
            )
        }
    }
}

@Composable
private fun UpdatePreferences(state: MainUiState, vm: MainViewModel) {
    SettingsPanelCard {
        AppUpdateStabilityPicker(
            selected = state.appUpdateStability,
            onSelect = vm::setAppUpdateStability
        )
        AppUpdateLinePicker(
            selected = state.appUpdateLine,
            onSelect = vm::setAppUpdateLine
        )
        AppListItem(
            title = stringResource(R.string.settings_check_app_update),
            subtitle = appUpdateCheckSubtitle(state),
            leadingIcon = Icons.Default.Download,
            trailingContent = {
                if (state.appUpdateChecking) {
                    AppSpinner(Modifier.size(22.dp))
                } else {
                    Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.settings_check_app_update))
                }
            },
            onClick = vm::checkAppUpdate
        )
        state.appUpdateInfo?.let { info ->
            AppListItem(
                title = if (info.hasUpdate) {
                    stringResource(R.string.settings_app_update_available)
                } else {
                    stringResource(R.string.settings_app_update_latest)
                },
                subtitle = appUpdateResultSubtitle(info),
                leadingIcon = if (info.hasUpdate) Icons.Default.Download else Icons.Default.Verified
            )
            if (info.hasUpdate) {
                val downloadUrl = info.remote.downloadUrl
                AppListItem(
                    title = stringResource(R.string.settings_download_install_update),
                    subtitle = when {
                        state.appUpdateDownloading -> stringResource(
                            R.string.settings_app_update_downloading_progress,
                            state.appUpdateDownloadProgress
                        )
                        downloadUrl.isBlank() -> stringResource(R.string.settings_app_update_link_missing)
                        else -> downloadUrl
                    },
                    leadingIcon = Icons.Default.InstallMobile,
                    enabled = downloadUrl.isNotBlank(),
                    trailingContent = {
                        if (state.appUpdateDownloading) {
                            AppSpinner(Modifier.size(22.dp))
                        } else if (downloadUrl.isNotBlank()) {
                            Icon(Icons.Default.Download, contentDescription = stringResource(R.string.settings_download_install_update))
                        }
                    },
                    onClick = downloadUrl.takeIf { it.isNotBlank() }?.let { { vm.downloadAndInstallAppUpdate() } }
                )
            }
        }
        state.appUpdateError?.takeIf { it.isNotBlank() }?.let { error ->
            AppListItem(
                title = stringResource(R.string.settings_app_update_error),
                subtitle = error,
                leadingIcon = Icons.Default.Error
            )
        }
    }
}

@Composable
private fun ManagerInjectedSettingsGroup(
    state: MainUiState,
    vm: MainViewModel,
    onOpenAppProfileTemplates: () -> Unit,
    onOpenManagerTools: () -> Unit,
    onOpenKernelCapabilities: () -> Unit,
    onOpenSusfsControl: () -> Unit,
    onOpenInstalledModules: () -> Unit
) {
    val hasInjectedSettings = state.managerSettingsItems.isNotEmpty()
    val refreshPresentation = rememberAbkInteractiveRefreshPresentation(loading = state.managerSettingsLoading)
    val showRefreshLoading = refreshPresentation.showLoading
    if (!hasInjectedSettings && !state.managerSettingsLoading && state.managerSettingsError == null) return

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        when {
            state.managerSettingsLoading && !hasInjectedSettings -> {
                AbkInlineLoadingPill(
                    text = stringResource(R.string.settings_manager_loading_title),
                    modifier = Modifier.fillMaxWidth(),
                    compact = false
                )
            }
            state.managerSettingsError != null -> {
                AppListItem(
                    title = stringResource(R.string.settings_manager_load_failed),
                    subtitle = state.managerSettingsError,
                    leadingIcon = Icons.Default.Error,
                    trailingContent = {
                        AppIconButton(onClick = {
                            refreshPresentation.beginRefresh()
                            vm.refreshManagerSettings(force = true)
                        }) {
                            Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.retry))
                        }
                    }
                )
            }
        }

        if (showRefreshLoading) {
            AbkInlineLoadingPill(
                text = stringResource(R.string.settings_manager_loading_title),
                modifier = Modifier.fillMaxWidth(),
                compact = false
            )
        } else {
            state.managerSettingsItems.forEach { item ->
                val actionInFlight = state.managerSettingActionId == item.id
                when (item.kind) {
                    ManagerSettingKind.NAVIGATION -> AppListItem(
                        title = item.title,
                        subtitle = item.subtitle,
                        leadingIcon = managerSettingIcon(item.id),
                        enabled = item.enabled && !actionInFlight,
                        trailingContent = { Icon(Icons.Default.ChevronRight, contentDescription = stringResource(R.string.settings_enter)) },
                        onClick = {
                            when (item.id) {
                                "app_profile_templates" -> onOpenAppProfileTemplates()
                                "manager_tools" -> onOpenManagerTools()
                                "kernel_capabilities" -> onOpenKernelCapabilities()
                                "susfs_control" -> onOpenSusfsControl()
                                "kpm" -> onOpenInstalledModules()
                            }
                        }
                    )
                    ManagerSettingKind.MODE -> ManagerModeSettingItem(
                        item = item,
                        actionInFlight = actionInFlight,
                        onSelected = { index -> vm.setManagerSettingMode(item.id, index) }
                    )
                    ManagerSettingKind.SWITCH -> SwitchSettingsItem(
                        icon = managerSettingIcon(item.id),
                        title = item.title,
                        subtitle = item.subtitle,
                        checked = item.checked,
                        enabled = item.enabled && !actionInFlight,
                        onCheckedChange = { checked -> vm.setManagerSettingChecked(item.id, checked) }
                    )
                }
            }
        }
    }
}

private fun mcpStatus(active: Boolean, busy: Boolean) = when {
    busy && McpSession.stopping.value -> R.string.mcp_stopping
    busy -> R.string.mcp_starting
    active -> R.string.mcp_running
    else -> R.string.mcp_off
}

@Composable
internal fun McpPreferences(token: String? = McpSession.token.value) {
    val context = LocalContext.current
    val busy = McpSession.busy.value
    val policy = McpSession.settings(context)
    fun allow(group: McpAccess, granted: Boolean) {
        val updated = if (granted) policy.access + group else policy.access - group
        McpSession.update(context, policy.copy(access =
            if (McpAccess.WORKSPACE in updated) updated else updated - McpAccess.SUBMIT))
    }
    SettingsPanelCard(compact = true) {
        AppSwitchItem(
            title = stringResource(R.string.mcp_enable),
            icon = Icons.Default.Hub,
            subtitle = stringResource(mcpStatus(token != null, busy)) + " · " + stringResource(R.string.mcp_lifetime),
            checked = token != null,
            enabled = !busy,
            onCheckedChange = { McpSession.toggle(context, it) }
        )
        val error = McpSession.error.value
        AnimatedVisibility(error != null) {
            AppListItem(title = stringResource(error ?: R.string.mcp_error),
                leadingContent = { Icon(Icons.Default.Error, null, tint = MaterialTheme.colorScheme.error) })
        }
    }
    Column(Modifier.fillMaxWidth()) {
        AnimatedVisibility(
            visible = token != null,
            enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
            exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()
        ) {
            Column(Modifier.padding(bottom = 12.dp)) {
                SettingsCategory(R.string.mcp_connection) {
                    val urls = McpSession.urls
                    McpCopyItem(R.string.mcp_address, Icons.Default.Link, urls.first().takeIf { token != null }, urls.first())
                    if (urls.size > 1) {
                        var more by remember(token) { mutableStateOf(false) }
                        AppListItem(title = stringResource(R.string.mcp_other_addresses),
                            leadingIcon = Icons.Default.Lan, onClick = { more = !more },
                            trailingContent = { Icon(if (more) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null) })
                        AnimatedVisibility(more) {
                            Column {
                                urls.drop(1).forEach { url ->
                                    McpCopyItem(R.string.mcp_address, Icons.Default.Link, url.takeIf { token != null }, url)
                                }
                            }
                        }
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 12.dp))
                    McpCopyItem(R.string.mcp_copy, Icons.Default.Key, token, stringResource(R.string.mcp_rotates))
                    McpSession.certificate?.let {
                        McpCopyItem(R.string.mcp_cert, Icons.Default.Verified, it, stringResource(R.string.mcp_trust))
                    }
                }
            }
        }
        SettingsCategory(R.string.mcp_access) {
            AppSwitchItem(
                title = stringResource(R.string.mcp_external), icon = Icons.Default.Lan,
                subtitle = stringResource(when {
                    token != null -> if (policy.allInterfaces) R.string.mcp_external_active else R.string.mcp_local_active
                    policy.allInterfaces -> R.string.mcp_external_hint
                    else -> R.string.mcp_local
                }),
                checked = policy.allInterfaces, enabled = token == null && !busy,
                onCheckedChange = { McpSession.update(context, policy.copy(allInterfaces = it)) }
            )
            AnimatedVisibility(policy.allInterfaces) {
                AppSwitchItem(
                    title = stringResource(R.string.mcp_https), icon = Icons.Default.Lock,
                    subtitle = stringResource(if (policy.https) R.string.mcp_https_hint else R.string.mcp_http_warning),
                    checked = policy.https, enabled = token == null && !busy,
                    onCheckedChange = { McpSession.update(context, policy.copy(https = it)) }
                )
            }
            var expanded by rememberSaveable { mutableStateOf(false) }
            val groups = McpAccess.entries.filter { it != McpAccess.SUBMIT }
            AppListItem(title = stringResource(R.string.mcp_read), leadingIcon = Icons.Default.Visibility,
                subtitle = stringResource(R.string.mcp_scope, groups.count { policy.allows(it) }, groups.size),
                onClick = { expanded = !expanded },
                trailingContent = { Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null) })
            AnimatedVisibility(expanded) {
                Column(Modifier.padding(start = 16.dp)) {
                    groups.forEach { group ->
                        val (title, icon) = when (group) {
                            McpAccess.DEVICE -> R.string.mcp_device to Icons.Default.PhoneAndroid
                            McpAccess.MODULES -> R.string.mcp_modules to Icons.Default.Extension
                            McpAccess.WORKSPACE -> R.string.mcp_workspace to Icons.Default.Folder
                            McpAccess.RUNS -> R.string.mcp_runs to Icons.Default.History
                            McpAccess.ARTIFACTS -> R.string.mcp_artifacts to Icons.Default.Download
                            McpAccess.SUBMIT -> return@forEach
                        }
                        AppSwitchItem(title = stringResource(title), icon = icon, checked = policy.allows(group),
                            enabled = !busy, onCheckedChange = { allow(group, it) })
                    }
                }
            }
            val workspace = policy.allows(McpAccess.WORKSPACE)
            AppSwitchItem(title = stringResource(R.string.mcp_submit), icon = Icons.Default.VerifiedUser,
                checked = policy.allows(McpAccess.SUBMIT), enabled = workspace && !busy,
                subtitle = stringResource(if (workspace) R.string.mcp_consent else R.string.mcp_need_workspace),
                onCheckedChange = { allow(McpAccess.SUBMIT, it) })
            AnimatedVisibility(policy.allows(McpAccess.SUBMIT)) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 44.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    McpPolicy.timeouts.forEach { seconds ->
                        AppFilterChip(selected = policy.timeoutSeconds == seconds, enabled = !busy,
                            onClick = { McpSession.update(context, policy.copy(timeoutSeconds = seconds)) },
                            label = { Text(stringResource(R.string.mcp_seconds, seconds)) })
                    }
                }
            }
        }
    }
}

@Composable
internal fun McpCopyItem(title: Int, icon: ImageVector, value: String?, detail: String) {
    val context = LocalContext.current
    var feedback by remember(value) { mutableStateOf<Int?>(null) }
    var attempt by remember(value) { mutableIntStateOf(0) }
    LaunchedEffect(attempt) {
        if (attempt > 0) {
            delay(2200)
            feedback = null
        }
    }
    AppListItem(
        title = stringResource(feedback ?: title),
        subtitle = detail,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        leadingIcon = icon,
        selected = feedback == R.string.mcp_copied,
        enabled = value != null && !McpSession.busy.value,
        trailingContent = {
            Crossfade(feedback, label = "mcp-copy") { result ->
                val failed = result == R.string.mcp_copy_failed
                Icon(when (result) {
                    R.string.mcp_copied -> Icons.Default.CheckCircle
                    R.string.mcp_copy_failed -> Icons.Default.Error
                    else -> Icons.Default.ContentCopy
                }, null, Modifier.size(21.dp), tint = if (failed) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.primary)
            }
        },
        onClick = {
            val copied = runCatching {
                val clip = android.content.ClipData.newPlainText("ABK MCP", checkNotNull(value))
                if (Build.VERSION.SDK_INT >= 33) {
                    clip.description.extras = android.os.PersistableBundle().apply {
                        putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true)
                    }
                }
                checkNotNull(context.getSystemService(android.content.ClipboardManager::class.java)).setPrimaryClip(clip)
            }.isSuccess
            feedback = if (copied) R.string.mcp_copied else R.string.mcp_copy_failed
            attempt++
        }
    )
}

@Composable
private fun SecuritySettingsGroup(
    state: MainUiState,
    vm: MainViewModel,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val canManageKeys = state.isLoggedIn && state.ownsBuildRepository
    var showImportDialog by remember { mutableStateOf(false) }
    var showDisableConfirm1 by remember { mutableStateOf(false) }
    var showDisableConfirm2 by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }
    var showCustomSourceSecretDialog by remember { mutableStateOf(false) }
    var showDeleteCustomSourceSecretConfirm by remember { mutableStateOf(false) }
    var customSourcePat by remember { mutableStateOf("") }
    var importPublicKeyText by remember { mutableStateOf("") }
    var importPrivateKeyText by remember { mutableStateOf("") }
    var importError by remember { mutableStateOf<String?>(null) }
    var importPickerTarget by remember { mutableStateOf<SecurityKeyImportTarget?>(null) }
    val importKeyPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = importPickerTarget ?: return@rememberLauncherForActivityResult
        importPickerTarget = null
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val text = try {
                readTextFromUri(context, uri)
            } catch (_: Throwable) {
                importError = context.getString(R.string.settings_security_import_read_failed)
                return@launch
            }
            when (target) {
                SecurityKeyImportTarget.PUBLIC -> importPublicKeyText = text
                SecurityKeyImportTarget.PRIVATE -> importPrivateKeyText = text
            }
            importError = null
        }
    }
    LaunchedEffect(canManageKeys) {
        if (canManageKeys) vm.refreshCustomSourceSecretStatus()
    }
    SettingsPanelCard {
        SwitchSettingsItem(
            icon = Icons.Default.VerifiedUser,
            title = stringResource(R.string.settings_security_signing_title),
            subtitle = when {
                !canManageKeys -> stringResource(R.string.settings_security_requires_fork)
                state.artifactSigningVerificationEnabled && state.artifactSigningConfigured ->
                    stringResource(R.string.settings_security_status_enabled_configured)
                state.artifactSigningVerificationEnabled ->
                    stringResource(R.string.settings_security_status_enabled_pending)
                else ->
                    stringResource(R.string.settings_security_status_disabled)
            },
            checked = state.artifactSigningVerificationEnabled,
            enabled = !state.artifactSigningOperationInFlight && canManageKeys,
            onCheckedChange = { enabled ->
                when {
                    enabled -> vm.enableArtifactSigningVerification()
                    else -> showDisableConfirm1 = true
                }
            }
        )
        AppListItem(
            title = stringResource(R.string.settings_security_import_keys),
            subtitle = when {
                !canManageKeys -> stringResource(R.string.settings_security_requires_fork)
                !state.artifactSigningVerificationEnabled -> stringResource(R.string.settings_security_import_requires_enabled)
                else -> stringResource(R.string.settings_security_import_keys_desc)
            },
            leadingIcon = Icons.Default.UploadFile,
            enabled = !state.artifactSigningOperationInFlight && canManageKeys && state.artifactSigningVerificationEnabled,
            onClick = {
                importPublicKeyText = ""
                importPrivateKeyText = ""
                importError = null
                showImportDialog = true
            }
        )
        AppListItem(
            title = stringResource(R.string.settings_security_reset_keys),
            subtitle = stringResource(R.string.settings_security_reset_keys_desc),
            leadingIcon = Icons.Default.Key,
            enabled = !state.artifactSigningOperationInFlight && state.artifactSigningVerificationEnabled && canManageKeys,
            onClick = { showResetConfirm = true }
        )
        AppListItem(
            title = stringResource(R.string.settings_custom_source_secret_title),
            subtitle = when {
                !canManageKeys -> stringResource(R.string.settings_security_requires_fork)
                state.customSourceSecretConfigured -> stringResource(R.string.settings_custom_source_secret_configured)
                else -> stringResource(R.string.settings_custom_source_secret_missing)
            },
            leadingIcon = Icons.Default.Password,
            enabled = canManageKeys && !state.customSourceSecretOperationInFlight,
            onClick = {
                customSourcePat = ""
                showCustomSourceSecretDialog = true
            }
        )
        if (state.customSourceSecretConfigured) {
            AppListItem(
                title = stringResource(R.string.settings_custom_source_secret_delete),
                subtitle = stringResource(R.string.settings_custom_source_secret_delete_desc),
                leadingIcon = Icons.Default.Delete,
                enabled = canManageKeys && !state.customSourceSecretOperationInFlight,
                onClick = { showDeleteCustomSourceSecretConfirm = true }
            )
        }
        if (state.customSourceSecretOperationInFlight) {
            AbkInlineLoadingPill(
                text = stringResource(R.string.settings_custom_source_secret_operation),
                modifier = Modifier.fillMaxWidth(),
                compact = false
            )
        }
        if (state.artifactSigningOperationInFlight) {
            AbkInlineLoadingPill(
                text = stringResource(R.string.settings_security_operation_running),
                modifier = Modifier.fillMaxWidth(),
                compact = false
            )
        }
    }

    if (showImportDialog) {
        ImportArtifactSigningKeysDialog(
            publicKeyText = importPublicKeyText,
            privateKeyText = importPrivateKeyText,
            error = importError,
            importing = state.artifactSigningOperationInFlight,
            onPublicKeyTextChange = {
                importPublicKeyText = it
                importError = null
            },
            onPrivateKeyTextChange = {
                importPrivateKeyText = it
                importError = null
            },
            onPickPublicKey = {
                importPickerTarget = SecurityKeyImportTarget.PUBLIC
                importKeyPicker.launch(arrayOf("text/*", "*/*"))
            },
            onPickPrivateKey = {
                importPickerTarget = SecurityKeyImportTarget.PRIVATE
                importKeyPicker.launch(arrayOf("text/*", "*/*"))
            },
            onImport = {
                scope.launch {
                    importError = null
                    when (val result = vm.importArtifactSigningKeys(importPublicKeyText, importPrivateKeyText)) {
                        is Result.Success -> {
                            showImportDialog = false
                            importPublicKeyText = ""
                            importPrivateKeyText = ""
                        }
                        is Result.Error -> importError = result.message
                        Result.Loading -> Unit
                    }
                }
            },
            onDismiss = {
                if (!state.artifactSigningOperationInFlight) {
                    showImportDialog = false
                }
            }
        )
    }

    if (showDisableConfirm1) {
        TimedConfirmationDialog(
            title = stringResource(R.string.settings_security_disable_dialog_title_1),
            message = stringResource(R.string.settings_security_disable_dialog_message_1),
            confirmLabel = stringResource(R.string.confirm),
            onDismiss = { showDisableConfirm1 = false },
            onConfirm = {
                showDisableConfirm1 = false
                showDisableConfirm2 = true
            }
        )
    }

    if (showDisableConfirm2) {
        TimedConfirmationDialog(
            title = stringResource(R.string.settings_security_disable_dialog_title_2),
            message = stringResource(R.string.settings_security_disable_dialog_message_2),
            confirmLabel = stringResource(R.string.confirm),
            onDismiss = { showDisableConfirm2 = false },
            onConfirm = {
                showDisableConfirm2 = false
                vm.disableArtifactSigningVerification()
            }
        )
    }

    if (showResetConfirm) {
        TimedConfirmationDialog(
            title = stringResource(R.string.settings_security_reset_dialog_title),
            message = stringResource(R.string.settings_security_reset_dialog_message),
            confirmLabel = stringResource(R.string.confirm),
            onDismiss = { showResetConfirm = false },
            onConfirm = {
                showResetConfirm = false
                vm.resetArtifactSigningKeys()
            }
        )
    }

    if (showCustomSourceSecretDialog) {
        AppDialog(
            onDismissRequest = {
                if (!state.customSourceSecretOperationInFlight) showCustomSourceSecretDialog = false
            },
            icon = { Icon(Icons.Default.Password, contentDescription = null) },
            title = { Text(stringResource(R.string.settings_custom_source_secret_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.settings_custom_source_secret_dialog_desc))
                    OutlinedTextField(
                        colors = appFieldColors(),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                        value = customSourcePat,
                        onValueChange = { customSourcePat = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.build_source_pat)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation()
                    )
                }
            },
            confirmButton = {
                AppTextButton(
                    onClick = {
                        vm.updateCustomSourceSecret(customSourcePat)
                        customSourcePat = ""
                        showCustomSourceSecretDialog = false
                    },
                    enabled = customSourcePat.isNotBlank() && !state.customSourceSecretOperationInFlight
                ) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                AppTextButton(
                    onClick = { showCustomSourceSecretDialog = false },
                    enabled = !state.customSourceSecretOperationInFlight
                ) { Text(stringResource(android.R.string.cancel)) }
            }
        )
    }

    if (showDeleteCustomSourceSecretConfirm) {
        AppDialog(
            onDismissRequest = { showDeleteCustomSourceSecretConfirm = false },
            icon = { Icon(Icons.Default.Delete, contentDescription = null) },
            title = { Text(stringResource(R.string.settings_custom_source_secret_delete)) },
            text = { Text(stringResource(R.string.settings_custom_source_secret_delete_confirm)) },
            confirmButton = {
                AppTextButton(onClick = {
                    vm.deleteCustomSourceSecret()
                    showDeleteCustomSourceSecretConfirm = false
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                AppTextButton(onClick = { showDeleteCustomSourceSecretConfirm = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun TimedConfirmationDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    delaySeconds: Int = 5,
) {
    var remainingSeconds by remember { mutableStateOf(delaySeconds) }
    LaunchedEffect(Unit) {
        while (remainingSeconds > 0) {
            delay(1_000)
            remainingSeconds -= 1
        }
    }
    AppDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Warning, null) },
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            AppButton(
                onClick = onConfirm,
                enabled = remainingSeconds <= 0,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) {
                Text(
                    if (remainingSeconds > 0) {
                        "$confirmLabel (${remainingSeconds}s)"
                    } else {
                        confirmLabel
                    }
                )
            }
        },
        dismissButton = {
            AppTextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

private enum class SecurityKeyImportTarget {
    PUBLIC,
    PRIVATE,
}

@Composable
private fun KernelCapabilitiesSettingsScreen(
    topBarHeight: Dp,
    state: MainUiState,
    showRefreshLoading: Boolean,
    onRefresh: () -> Unit,
    onTcpAlgorithmSelected: (String) -> Unit
) {
    val tcp = state.kernelTcpCongestionControl
    val showInitialLoading = state.kernelCapabilitiesLoading && tcp == null && state.kernelCapabilitiesError == null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AbkScreenHorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Spacer(Modifier.height(topBarHeight))
        Crossfade(targetState = showRefreshLoading || showInitialLoading, label = "kernel-capabilities-refresh") { refreshing ->
            if (refreshing) {
                AbkInlineLoadingPill(
                    text = stringResource(
                        if (showRefreshLoading) {
                            R.string.settings_kernel_capabilities_refreshing
                        } else {
                            R.string.loading
                        }
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    compact = false
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (tcp != null && tcp.available) {
                        SettingsGroup(title = stringResource(R.string.settings_tcp_congestion_control)) {
                            val actionId = state.kernelCapabilityActionId
                            val actionRunning = actionId != null
                            tcp.availableAlgorithms.forEach { algorithm ->
                                val selected = algorithm == tcp.currentAlgorithm
                                val itemActionId = "tcp_congestion:$algorithm"
                                AppListItem(
                                    title = algorithm,
                                    subtitle = if (selected) {
                                        stringResource(R.string.settings_tcp_congestion_selected)
                                    } else {
                                        stringResource(R.string.settings_tcp_congestion_available)
                                    },
                                    leadingIcon = Icons.Default.Tune,
                                    selected = selected,
                                    enabled = !actionRunning && !selected,
                                    trailingContent = {
                                        when {
                                            actionId == itemActionId -> AppSpinner(Modifier.size(22.dp))
                                            selected -> Icon(Icons.Default.Check, contentDescription = null)
                                        }
                                    },
                                    onClick = if (!selected) {
                                        { onTcpAlgorithmSelected(algorithm) }
                                    } else {
                                        null
                                    }
                                )
                            }
                        }
                    } else {
                        SettingsGroup(title = stringResource(R.string.settings_kernel_capabilities)) {
                            AppListItem(
                                title = stringResource(R.string.settings_kernel_capabilities_unavailable),
                                subtitle = state.kernelCapabilitiesError
                                    ?: stringResource(R.string.settings_kernel_capabilities_unavailable_desc),
                                leadingIcon = Icons.Default.Extension,
                                trailingContent = {
                                    AppIconButton(onClick = onRefresh) {
                                        Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.refresh))
                                    }
                                }
                            )
                        }
                    }

                    state.kernelCapabilitiesError?.takeIf { it.isNotBlank() && tcp != null }?.let { error ->
                        SettingsGroup(title = stringResource(R.string.settings_status)) {
                            AppListItem(
                                title = stringResource(R.string.settings_operation_incomplete),
                                subtitle = error,
                                leadingIcon = Icons.Default.Error,
                                trailingContent = {
                                    AppIconButton(onClick = onRefresh) {
                                        Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.refresh))
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(80.dp))
    }
}

@Composable
private fun ImportArtifactSigningKeysDialog(
    publicKeyText: String,
    privateKeyText: String,
    error: String?,
    importing: Boolean,
    onPublicKeyTextChange: (String) -> Unit,
    onPrivateKeyTextChange: (String) -> Unit,
    onPickPublicKey: () -> Unit,
    onPickPrivateKey: () -> Unit,
    onImport: () -> Unit,
    onDismiss: () -> Unit,
) {
    AppDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Key, null) },
        title = { Text(stringResource(R.string.settings_security_import_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.settings_security_import_keys_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    colors = appFieldColors(),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                    value = publicKeyText,
                    onValueChange = onPublicKeyTextChange,
                    label = { Text(stringResource(R.string.settings_security_import_public_key)) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 4,
                    maxLines = 8,
                    enabled = !importing
                )
                AppOutlinedButton(
                    onClick = onPickPublicKey,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !importing
                ) {
                    Icon(Icons.Default.FolderOpen, null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.settings_security_import_pick_public_key))
                }
                OutlinedTextField(
                    colors = appFieldColors(),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                    value = privateKeyText,
                    onValueChange = onPrivateKeyTextChange,
                    label = { Text(stringResource(R.string.settings_security_import_private_key)) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 4,
                    maxLines = 8,
                    enabled = !importing
                )
                AppOutlinedButton(
                    onClick = onPickPrivateKey,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !importing
                ) {
                    Icon(Icons.Default.FolderOpen, null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.settings_security_import_pick_private_key))
                }
                error?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            AppButton(
                onClick = onImport,
                enabled = !importing && publicKeyText.isNotBlank() && privateKeyText.isNotBlank()
            ) {
                if (importing) {
                    AppSpinner(Modifier.size(18.dp))
                } else {
                    Text(stringResource(R.string.settings_import))
                }
            }
        },
        dismissButton = {
            AppTextButton(onClick = onDismiss, enabled = !importing) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

private suspend fun readTextFromUri(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
    context.contentResolver.openInputStream(uri)?.use { input ->
        input.bufferedReader(Charsets.UTF_8).readText()
    } ?: error(context.getString(R.string.settings_security_import_read_failed))
}

@Composable
private fun ManagerModeSettingItem(
    item: ManagerSettingItem,
    actionInFlight: Boolean,
    onSelected: (Int) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val options = remember(item.options) {
        item.options.map { it.trim() }.filter { it.isNotBlank() }
    }
    val selectedIndex = if (options.isNotEmpty()) {
        item.selectedIndex.coerceIn(0, options.lastIndex)
    } else {
        0
    }
    val selectedLabel = options.getOrNull(selectedIndex) ?: stringResource(R.string.settings_unknown)
    val enabled = item.enabled && !actionInFlight && options.isNotEmpty()
    AppListItem(
        title = item.title,
        subtitle = item.subtitle,
        leadingIcon = managerSettingIcon(item.id),
        enabled = enabled,
        trailingContent = {
            Box {
                AppTextButton(
                    onClick = { expanded = true },
                    enabled = enabled
                ) {
                    if (actionInFlight) {
                        AppSpinner(Modifier.size(18.dp))
                    } else {
                        Text(selectedLabel)
                        Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                    }
                }
                DropdownMenu(
                    shape = MaterialTheme.shapes.medium,
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    expanded = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    options.forEachIndexed { index, option ->
                        DropdownMenuItem(
                            text = { Text(option) },
                            leadingIcon = {
                                if (index == selectedIndex) {
                                    Icon(Icons.Default.Check, contentDescription = null)
                                }
                            },
                            onClick = {
                                expanded = false
                                if (index != selectedIndex) onSelected(index)
                            }
                        )
                    }
                }
            }
        },
        onClick = { if (enabled) expanded = true }
    )
}

@Composable
private fun ManagerToolsSettingsScreen(
    topBarHeight: Dp,
    state: MainUiState,
    showRefreshLoading: Boolean,
    onSelinuxChange: (Boolean) -> Unit,
    onBackupAllowlist: (Uri) -> Unit,
    onRestoreAllowlist: (Uri) -> Unit
) {
    val backupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) onBackupAllowlist(uri)
    }
    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onRestoreAllowlist(uri)
    }
    val selinuxBusy = state.managerToolActionId == "selinux_mode"
    val backupBusy = state.managerToolActionId == "backup_allowlist"
    val restoreBusy = state.managerToolActionId == "restore_allowlist"
    val showInitialLoading = state.managerToolsLoading && state.umountPaths.isEmpty() && state.managerToolsError == null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AbkScreenHorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Spacer(Modifier.height(topBarHeight))
        Crossfade(targetState = showRefreshLoading || showInitialLoading, label = "manager-tools-refresh") { refreshing ->
            if (refreshing) {
                AbkInlineLoadingPill(
                    text = stringResource(
                        if (showRefreshLoading) {
                            R.string.settings_tools_refreshing
                        } else {
                            R.string.loading
                        }
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    compact = false
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SettingsGroup(title = stringResource(R.string.settings_system_tools)) {
                        SwitchSettingsItem(
                            icon = Icons.Default.Security,
                            title = stringResource(R.string.settings_selinux_mode),
                            subtitle = stringResource(R.string.settings_current_value, selinuxModeLabel(state.selinuxModeText)),
                            checked = state.selinuxEnforcing,
                            enabled = !state.managerToolsLoading && !selinuxBusy,
                            onCheckedChange = onSelinuxChange
                        )
                        AppListItem(
                            title = stringResource(R.string.settings_umount_paths),
                            subtitle = if (state.umountPaths.isEmpty()) {
                                stringResource(R.string.settings_umount_no_paths)
                            } else {
                                stringResource(R.string.settings_umount_path_count, state.umountPaths.size)
                            },
                            leadingIcon = Icons.Default.FolderDelete,
                        )
                    }

                    SettingsGroup(title = stringResource(R.string.settings_allowlist)) {
                        AppListItem(
                            title = stringResource(R.string.settings_backup_allowlist),
                            subtitle = stringResource(R.string.settings_backup_allowlist_desc),
                            leadingIcon = Icons.Default.CloudUpload,
                            enabled = !backupBusy,
                            trailingContent = {
                                if (backupBusy) {
                                    AppSpinner(Modifier.size(22.dp))
                                } else {
                                    Icon(Icons.Default.ChevronRight, contentDescription = stringResource(R.string.settings_export))
                                }
                            },
                            onClick = { backupLauncher.launch("abk-root-allowlist.json") }
                        )
                        AppListItem(
                            title = stringResource(R.string.settings_restore_allowlist),
                            subtitle = stringResource(R.string.settings_restore_allowlist_desc),
                            leadingIcon = Icons.Default.History,
                            enabled = !restoreBusy,
                            trailingContent = {
                                if (restoreBusy) {
                                    AppSpinner(Modifier.size(22.dp))
                                } else {
                                    Icon(Icons.Default.ChevronRight, contentDescription = stringResource(R.string.settings_import))
                                }
                            },
                            onClick = { restoreLauncher.launch(arrayOf("application/json", "text/*", "*/*")) }
                        )
                    }

                    if (state.managerToolsError != null) {
                        SettingsGroup(title = stringResource(R.string.settings_tool_status)) {
                            AppListItem(
                                title = stringResource(R.string.settings_operation_incomplete),
                                subtitle = state.managerToolsError,
                                leadingIcon = Icons.Default.Error
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(80.dp))
    }
}

@Composable
private fun selinuxModeLabel(mode: String): String =
    when (mode.trim().lowercase()) {
        "enforcing" -> stringResource(R.string.settings_selinux_enforcing)
        "permissive" -> stringResource(R.string.settings_selinux_permissive)
        "disabled" -> stringResource(R.string.settings_selinux_disabled)
        else -> mode.ifBlank { stringResource(R.string.settings_unknown) }
    }

@Composable
private fun AppProfileTemplateSettingsScreen(
    topBarHeight: Dp,
    state: MainUiState,
    showRefreshLoading: Boolean,
    onRefresh: () -> Unit,
    onSelect: (String?) -> Unit,
    onSave: (String, String) -> Unit,
    onDelete: (String) -> Unit
) {
    var editingId by rememberSaveable { mutableStateOf("") }
    var editingContent by rememberSaveable { mutableStateOf("") }
    var creating by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state.selectedAppProfileTemplateId, state.selectedAppProfileTemplateContent) {
        if (!state.selectedAppProfileTemplateId.isNullOrBlank()) {
            creating = false
            editingId = state.selectedAppProfileTemplateId
            editingContent = state.selectedAppProfileTemplateContent
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AbkScreenHorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Spacer(Modifier.height(topBarHeight))
        Crossfade(targetState = showRefreshLoading, label = "template-refresh") { refreshing ->
            if (refreshing) {
                AbkInlineLoadingPill(
                    text = stringResource(R.string.settings_templates_loading),
                    modifier = Modifier.fillMaxWidth(),
                    compact = false
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SettingsGroup(title = stringResource(R.string.settings_local_templates)) {
                        when {
                            state.appProfileTemplatesLoading -> AbkInlineLoadingPill(
                                text = stringResource(R.string.settings_templates_loading),
                                modifier = Modifier.fillMaxWidth(),
                                compact = false
                            )
                            state.appProfileTemplates.isEmpty() -> AppListItem(
                                title = stringResource(R.string.settings_templates_empty),
                                subtitle = stringResource(R.string.settings_templates_empty_desc),
                                leadingIcon = Icons.Default.Description
                            )
                        }
                        state.appProfileTemplates.forEach { template ->
                            AppListItem(
                                title = template.id,
                                subtitle = if (state.selectedAppProfileTemplateId == template.id) {
                                    stringResource(R.string.settings_template_editing)
                                } else {
                                    stringResource(R.string.settings_app_profile_templates)
                                },
                                leadingIcon = Icons.Default.Description,
                                selected = state.selectedAppProfileTemplateId == template.id,
                                trailingContent = { Icon(Icons.Default.ChevronRight, contentDescription = stringResource(R.string.settings_edit)) },
                                onClick = { onSelect(template.id) }
                            )
                        }
                        AppListItem(
                            title = stringResource(R.string.settings_new_template),
                            subtitle = stringResource(R.string.settings_new_template_desc),
                            leadingIcon = Icons.Default.Add,
                            onClick = {
                                creating = true
                                editingId = ""
                                editingContent = defaultAppProfileTemplateJson()
                                onSelect(null)
                            }
                        )
                    }

                    if (state.appProfileTemplatesError != null) {
                        SettingsGroup(title = stringResource(R.string.settings_status)) {
                            AppListItem(
                                title = stringResource(R.string.settings_operation_incomplete),
                                subtitle = state.appProfileTemplatesError,
                                leadingIcon = Icons.Default.Error,
                                trailingContent = {
                                    AppIconButton(onClick = onRefresh) {
                                        Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.refresh))
                                    }
                                }
                            )
                        }
                    }

                    val hasEditor = creating || !state.selectedAppProfileTemplateId.isNullOrBlank()
                    if (hasEditor) {
                        SettingsGroup(title = stringResource(R.string.settings_edit_template)) {
                            OutlinedTextField(
                                colors = appFieldColors(),
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                                value = editingId,
                                onValueChange = { editingId = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text(stringResource(R.string.settings_template_name)) },
                                singleLine = true,
                                enabled = state.selectedAppProfileTemplateId.isNullOrBlank()
                            )
                            OutlinedTextField(
                                colors = appFieldColors(),
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                                value = editingContent,
                                onValueChange = { editingContent = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 220.dp),
                                label = { Text(stringResource(R.string.settings_template_json)) },
                                minLines = 10
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (state.appProfileTemplateSaving) {
                                    AppSpinner(Modifier.size(22.dp))
                                }
                                if (!state.selectedAppProfileTemplateId.isNullOrBlank()) {
                                    AppTextButton(
                                        onClick = { onDelete(state.selectedAppProfileTemplateId.orEmpty()) },
                                        enabled = !state.appProfileTemplateSaving,
                                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                                    ) {
                                        Text(stringResource(R.string.delete))
                                    }
                                }
                                AppButton(
                                    onClick = { onSave(editingId, editingContent) },
                                    enabled = !state.appProfileTemplateSaving && editingId.isNotBlank()
                                ) {
                                    Text(stringResource(R.string.save))
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(80.dp))
    }
}

private fun managerSettingIcon(id: String) = when (id) {
    "app_profile_templates" -> Icons.Default.Apps
    "manager_tools" -> Icons.Default.Build
    "kpm" -> Icons.Default.Extension
    "su_compat" -> Icons.Default.RemoveModerator
    "kernel_umount" -> Icons.Default.RemoveCircle
    "adb_root" -> Icons.Default.Adb
    "sulog" -> Icons.Default.Article
    "selinux_hide" -> Icons.Default.Shield
    "default_umount_modules" -> Icons.Default.FolderDelete
    "webview_debug" -> Icons.Default.Code
    "susfs_control" -> Icons.Default.Extension
    "kernel_capabilities" -> Icons.Default.Tune
    else -> Icons.Default.Settings
}

private fun defaultAppProfileTemplateJson(): String =
    """
    {
      "uid": 0,
      "gid": 0,
      "groups": [],
      "capabilities": [],
      "context": "u:r:ksu:s0",
      "namespace": 0,
      "rules": ""
    }
    """.trimIndent()

@Composable
private fun ThemeSettingsScreen(
    topBarHeight: Dp,
    themeMode: String,
    dynamicColorEnabled: Boolean,
    customThemeColorArgb: Int?,
    customAccentColorArgb: Int?,
    backgroundUri: String?,
    backgroundImageEnabled: Boolean,
    uiSurfaceAlpha: Float,
    blurEnabled: Boolean,
    blurBackgroundExpEnabled: Boolean,
    predictiveBackEnabled: Boolean,
    onThemeModeChange: (String) -> Unit,
    onDynamicColorEnabledChange: (Boolean, Int?, Int?) -> Unit,
    onCustomThemeColorsChange: (Int, Int) -> Unit,
    onBackgroundImageChange: (String?) -> Unit,
    onBackgroundImageEnabledChange: (Boolean) -> Unit,
    onUiSurfaceAlphaChange: (Float) -> Unit,
    onUiSurfaceAlphaPreviewChange: (Float) -> Unit,
    onBlurEnabledChange: (Boolean) -> Unit,
    onBlurBackgroundExpEnabledChange: (Boolean) -> Unit,
    onPredictiveBackEnabledChange: (Boolean) -> Unit,
    onUiSurfaceAlphaSync: () -> Unit
) {
    // An interrupted slider drag (back gesture / backgrounding / the slider being
    // disabled mid-drag) never fires onValueChangeFinished, so the in-memory preview
    // would stay stuck on an un-persisted alpha for the whole session. Restore it from
    // prefs when the settings page goes away.
    DisposableEffect(Unit) {
        onDispose(onUiSurfaceAlphaSync)
    }
    val context = LocalContext.current
    val dynamicColorAvailable = isDynamicColorAvailable()
    val effectiveDynamicColorEnabled = dynamicColorAvailable && dynamicColorEnabled
    val colorScheme = MaterialTheme.colorScheme
    val selectedThemeColorArgb = customThemeColorArgb ?: colorScheme.primary.toArgb()
    val selectedAccentColorArgb = customAccentColorArgb ?: colorScheme.secondary.toArgb()
    val backgroundPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            onBackgroundImageChange(uri.toString())
        }
    }
    val themes = listOf(
        Triple("system", stringResource(R.string.settings_theme_system), Icons.Default.BrightnessMedium),
        Triple("light", stringResource(R.string.settings_theme_light), Icons.Default.LightMode),
        Triple("dark", stringResource(R.string.settings_theme_dark), Icons.Default.DarkMode)
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AbkScreenHorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Spacer(Modifier.height(topBarHeight))
        SettingsGroup(title = stringResource(R.string.settings_appearance_mode)) {
            themes.forEach { (key, label, icon) ->
                val selected = themeMode == key
                AppListItem(
                    title = label,
                    leadingIcon = icon,
                    selected = selected,
                    trailingContent = {
                        if (selected) {
                            Icon(Icons.Default.Check, null)
                        }
                    },
                    onClick = { onThemeModeChange(key) }
                )
            }
        }

        SettingsGroup(title = stringResource(R.string.settings_color_source)) {
            SwitchSettingsItem(
                icon = Icons.Default.AutoAwesome,
                title = stringResource(R.string.settings_monet),
                subtitle = if (dynamicColorAvailable) {
                    stringResource(R.string.settings_monet_desc)
                } else {
                    stringResource(R.string.settings_monet_unavailable_desc)
                },
                checked = effectiveDynamicColorEnabled,
                enabled = dynamicColorAvailable,
                onCheckedChange = { enabled ->
                    onDynamicColorEnabledChange(
                        enabled,
                        if (!enabled) colorScheme.primary.toArgb() else null,
                        if (!enabled) colorScheme.secondary.toArgb() else null
                    )
                }
            )
        }

        if (!effectiveDynamicColorEnabled) {
            SettingsGroup(title = stringResource(R.string.settings_custom_colors)) {
                ThemeColorPicker(
                    title = stringResource(R.string.settings_theme_color),
                    subtitle = stringResource(R.string.settings_theme_color_desc),
                    selectedColorArgb = selectedThemeColorArgb,
                    presets = themeColorPresets(),
                    onColorSelected = { color ->
                        onCustomThemeColorsChange(color, selectedAccentColorArgb)
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ThemeColorPicker(
                    title = stringResource(R.string.settings_accent_color),
                    subtitle = stringResource(R.string.settings_accent_color_desc),
                    selectedColorArgb = selectedAccentColorArgb,
                    presets = themeColorPresets(),
                    onColorSelected = { color ->
                        onCustomThemeColorsChange(selectedThemeColorArgb, color)
                    }
                )
            }
        }

        SettingsGroup(title = stringResource(R.string.settings_navigation)) {
            SwitchSettingsItem(
                icon = Icons.Default.SwipeLeft,
                title = stringResource(R.string.settings_predictive_back),
                subtitle = stringResource(R.string.settings_predictive_back_desc),
                checked = predictiveBackEnabled,
                onCheckedChange = onPredictiveBackEnabledChange
            )
        }

        SettingsGroup(title = stringResource(R.string.settings_background)) {
            SwitchSettingsItem(
                icon = Icons.Default.Image,
                title = stringResource(R.string.settings_custom_background),
                subtitle = if (backgroundUri.isNullOrBlank()) {
                    stringResource(R.string.settings_custom_background_desc)
                } else {
                    stringResource(R.string.settings_background_selected)
                },
                checked = backgroundImageEnabled && !backgroundUri.isNullOrBlank(),
                enabled = !backgroundUri.isNullOrBlank(),
                onCheckedChange = onBackgroundImageEnabledChange
            )
            AppListItem(
                title = if (backgroundUri.isNullOrBlank()) {
                    stringResource(R.string.settings_choose_background)
                } else {
                    stringResource(R.string.settings_change_background)
                },
                subtitle = stringResource(R.string.settings_choose_background_desc),
                leadingIcon = Icons.Default.Image,
                onClick = { backgroundPicker.launch(arrayOf("image/*")) }
            )
            if (!backgroundUri.isNullOrBlank()) {
                AppListItem(
                    title = stringResource(R.string.settings_remove_background),
                    subtitle = stringResource(R.string.settings_remove_background_desc),
                    leadingIcon = Icons.Default.Delete,
                    onClick = { onBackgroundImageChange(null) }
                )
            }
            // Blur controls (merged in from the former "模糊" card): they pop out above the
            // opacity slider once a custom background is configured, reusing the original
            // expand/fade animation. The master switch controls every blur surface (AGSL
            // bars on API 33+ and the software card blur on every API level); the nested
            // "render custom background into blur" item expands out from below the toggle
            // when blur is enabled.
            val backgroundConfigured = backgroundImageEnabled && !backgroundUri.isNullOrBlank()
            AnimatedVisibility(
                visible = backgroundConfigured,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppSwitchItem(
                        title = stringResource(R.string.settings_blur),
                        subtitle = stringResource(R.string.settings_blur_desc),
                        icon = Icons.Default.BlurOn,
                        checked = blurEnabled,
                        onCheckedChange = onBlurEnabledChange
                    )
                    AnimatedVisibility(
                        visible = blurEnabled,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        AppSwitchItem(
                            title = stringResource(R.string.settings_blur_background),
                            subtitle = stringResource(R.string.settings_blur_background_desc),
                            icon = Icons.Default.Image,
                            checked = blurBackgroundExpEnabled,
                            enabled = backgroundConfigured,
                            onCheckedChange = onBlurBackgroundExpEnabledChange
                        )
                    }
                }
            }
            BackgroundAlphaControl(
                alpha = uiSurfaceAlpha,
                enabled = backgroundImageEnabled && !backgroundUri.isNullOrBlank(),
                onAlphaChange = onUiSurfaceAlphaPreviewChange,
                onAlphaChangeFinished = onUiSurfaceAlphaChange
            )
        }

        Spacer(Modifier.height(80.dp))
    }
}

@Composable
private fun BackgroundAlphaControl(
    alpha: Float,
    enabled: Boolean,
    onAlphaChange: (Float) -> Unit,
    onAlphaChangeFinished: ((Float) -> Unit)? = null
) {
    // Keep drag state local so every pointer tick redraws the slider and the shared
    // surface-alpha CompositionLocal without recomposing this entire settings page.
    // Persistence remains deferred until the gesture finishes.
    var previewAlpha by remember(alpha) { mutableFloatStateOf(alpha.coerceIn(0f, 1f)) }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.settings_ui_opacity),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "${(previewAlpha * 100).toInt()}%",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Slider(
            value = previewAlpha,
            onValueChange = {
                previewAlpha = it
                onAlphaChange(it)
            },
            onValueChangeFinished = {
                onAlphaChangeFinished?.invoke(previewAlpha)
            },
            valueRange = 0f..1f,
            enabled = enabled
        )
        Text(
            text = stringResource(R.string.settings_ui_opacity_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ThemeColorPicker(
    title: String,
    subtitle: String,
    selectedColorArgb: Int,
    presets: List<ThemeColorPreset>,
    onColorSelected: (Int) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (presets.none { colorsMatch(selectedColorArgb, it.argb) }) {
                ThemeColorSwatch(
                    preset = ThemeColorPreset(stringResource(R.string.settings_current_color), selectedColorArgb),
                    selected = true,
                    enabled = false,
                    onClick = {}
                )
            }
            presets.forEach { preset ->
                ThemeColorSwatch(
                    preset = preset,
                    selected = colorsMatch(selectedColorArgb, preset.argb),
                    onClick = { onColorSelected(preset.argb) }
                )
            }
        }
    }
}

@Composable
private fun ThemeColorSwatch(
    preset: ThemeColorPreset,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(Color(preset.argb))
            .border(
                BorderStroke(if (selected) 3.dp else 1.dp, borderColor),
                CircleShape
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = preset.label,
                tint = readableSwatchContentColor(preset.argb),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

private data class ThemeColorPreset(
    val label: String,
    val argb: Int
)

@Composable
private fun themeColorPresets(): List<ThemeColorPreset> = listOf(
    ThemeColorPreset(stringResource(R.string.settings_color_green), 0xFF8BC34A.toInt()),
    ThemeColorPreset(stringResource(R.string.settings_color_blue), 0xFF42A5F5.toInt()),
    ThemeColorPreset(stringResource(R.string.settings_color_purple), 0xFF9575CD.toInt()),
    ThemeColorPreset(stringResource(R.string.settings_color_pink), 0xFFEC6A9A.toInt()),
    ThemeColorPreset(stringResource(R.string.settings_color_orange), 0xFFFFA726.toInt()),
    ThemeColorPreset(stringResource(R.string.settings_color_cyan), 0xFF26C6DA.toInt())
)

private fun colorsMatch(left: Int, right: Int): Boolean {
    return (left or 0xFF000000.toInt()) == (right or 0xFF000000.toInt())
}

private fun readableSwatchContentColor(argb: Int): Color {
    return if (ColorUtils.calculateLuminance(argb) > 0.5) {
        Color(0xFF11140F.toInt())
    } else {
        Color(0xFFFFFFFF.toInt())
    }
}

@Composable
private fun themeModeLabel(themeMode: String): String = when (themeMode) {
    "light" -> stringResource(R.string.settings_theme_light)
    "dark" -> stringResource(R.string.settings_theme_dark)
    else -> stringResource(R.string.settings_theme_system)
}

@Composable
private fun dynamicColorLabel(enabled: Boolean): String = when {
    !isDynamicColorAvailable() -> stringResource(R.string.settings_monet_unavailable)
    enabled -> stringResource(R.string.settings_monet)
    else -> stringResource(R.string.settings_custom_palette)
}

private fun isDynamicColorAvailable(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

@Composable
private fun AboutRepositoryScreen(
    topBarHeight: Dp,
    onOpenUrl: (String) -> Unit,
    onOpenSourceLicenses: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AbkScreenHorizontalPadding)
            .padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Spacer(Modifier.height(topBarHeight))
        AppHeroCard(
            title = stringResource(R.string.app_full_name),
            subtitle = stringResource(R.string.settings_about_intro),
            icon = Icons.Default.Info
        ) {
            Text(
                text = stringResource(R.string.settings_about_version, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
            )
        }

        SettingsGroup(title = stringResource(R.string.settings_repository_info)) {
            repositoryLinks().forEach { link ->
                AboutLinkRow(link, onOpenUrl)
            }
            AppListItem(
                title = stringResource(R.string.settings_open_source_licenses),
                subtitle = stringResource(R.string.settings_open_source_licenses_desc),
                leadingIcon = Icons.Default.Article,
                trailingContent = { Icon(Icons.Default.ChevronRight, null) },
                onClick = onOpenSourceLicenses
            )
        }

        SettingsGroup(title = stringResource(R.string.settings_contributors)) {
            Text(
                text = stringResource(R.string.settings_contributors_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )
            contributors().forEach { contributor ->
                val profileUrl = "https://github.com/${contributor.username}"
                AppListItem(
                    title = "@${contributor.username}",
                    leadingIcon = Icons.Default.Person,
                    trailingContent = { Icon(Icons.Default.OpenInBrowser, null) },
                    onClick = { onOpenUrl(profileUrl) }
                )
            }
        }
        Spacer(Modifier.height(80.dp))
    }
}

@Composable
private fun OpenSourceLicensesScreen(
    topBarHeight: Dp,
    onOpenUrl: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AbkScreenHorizontalPadding)
            .padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Spacer(Modifier.height(topBarHeight))
        AppHeroCard(
            title = stringResource(R.string.settings_open_source_licenses),
            subtitle = stringResource(R.string.settings_open_source_licenses_intro),
            icon = Icons.Default.Gavel
        )

        openSourceNoticeGroups().forEach { group ->
            SettingsGroup(title = stringResource(group.titleRes)) {
                group.items.forEach { notice ->
                    OpenSourceNoticeRow(notice, onOpenUrl)
                }
            }
        }
        Spacer(Modifier.height(80.dp))
    }
}

@Composable
private fun AboutLinkRow(
    link: AboutLink,
    onOpenUrl: (String) -> Unit
) {
    AppListItem(
        title = link.title,
        subtitle = link.url,
        leadingIcon = Icons.Default.Code,
        trailingContent = { Icon(Icons.Default.OpenInBrowser, null) },
        onClick = { onOpenUrl(link.url) }
    )
}

@Composable
private fun OpenSourceNoticeRow(
    notice: OpenSourceNotice,
    onOpenUrl: (String) -> Unit
) {
    val subtitle = listOfNotNull(
        notice.license,
        notice.source.takeIf { it.isNotBlank() }
    ).joinToString(" · ")
    AppListItem(
        title = notice.name,
        subtitle = subtitle,
        leadingIcon = Icons.Default.Source,
        trailingContent = {
            if (!notice.url.isNullOrBlank()) {
                Icon(Icons.Default.OpenInBrowser, null)
            }
        },
        onClick = notice.url?.let { url -> { onOpenUrl(url) } }
    )
}

private data class AboutLink(
    val title: String,
    val url: String
)

private data class AboutContributor(
    val username: String
)

private data class OpenSourceNotice(
    val name: String,
    val license: String,
    val source: String,
    val url: String? = null
)

private data class OpenSourceNoticeGroup(
    val titleRes: Int,
    val items: List<OpenSourceNotice>
)

@Composable
private fun repositoryLinks(): List<AboutLink> = listOf(
    AboutLink(stringResource(R.string.settings_source_repository), sourceRepoUrl()),
    AboutLink("Releases", "${sourceRepoUrl()}/releases"),
    AboutLink("Actions", "${sourceRepoUrl()}/actions"),
    AboutLink("Pages", "https://${BuildConfig.SOURCE_REPO_OWNER}.github.io/${BuildConfig.SOURCE_REPO_NAME}/"),
    AboutLink("README", "${sourceRepoUrl()}/blob/main/README.md"),
    AboutLink(stringResource(R.string.settings_third_party_notices), "${sourceRepoUrl()}/blob/main/THIRD_PARTY_NOTICES.md")
)

private fun contributors(): List<AboutContributor> = listOf(
    AboutContributor("Akuma-Noko"),
    AboutContributor("DebugBoard"),
    AboutContributor("DreamFerry"),
    AboutContributor("elysias123"),
    AboutContributor("fanziyun"),
    AboutContributor("Fede2782"),
    AboutContributor("FixeQyt"),
    AboutContributor("FunLay123"),
    AboutContributor("gsf114"),
    AboutContributor("guruji-byte"),
    AboutContributor("huime180"),
    AboutContributor("liqideqq"),
    AboutContributor("LX200944"),
    AboutContributor("Mazha0309"),
    AboutContributor("MiRinChan"),
    AboutContributor("prpjzz"),
    AboutContributor("ReeViiS69"),
    AboutContributor("ShirkNeko"),
    AboutContributor("Starsun"),
    AboutContributor("TheSillyOk"),
    AboutContributor("TheWildJames"),
    AboutContributor("Tools-cx-app"),
    AboutContributor("ukriu"),
    AboutContributor("wrnxr233"),
    AboutContributor("Xiaomichael"),
    AboutContributor("xingguangcuican6666"),
    AboutContributor("yx1234587"),
    AboutContributor("zzh20188")
)

private fun openSourceNoticeGroups(): List<OpenSourceNoticeGroup> = listOf(
    OpenSourceNoticeGroup(
        R.string.settings_license_group_repository,
        listOf(
            OpenSourceNotice("AnyBase Kernel", "GPL-3.0", "LICENSE", sourceRepoUrl()),
            OpenSourceNotice("ABK Control native bridge", "GPL-2.0", "app/src/main/cpp/uapi/abk_control.h"),
            OpenSourceNotice("xingguang DDK module", "GPL", "ddk/xingguang-ddk/xingguang_ddk.c"),
            OpenSourceNotice("DDK kernel API patch", "GPL-2.0", "ddk/patches/xingguang-ddk/0001-xingguang-ddk-api.patch"),
            OpenSourceNotice("ZRAM LZ4 kernel glue", "GPL-2.0-only", "zram/lz4/Makefile")
        )
    ),
    OpenSourceNoticeGroup(
        R.string.settings_license_group_upstream,
        listOf(
            OpenSourceNotice("zzh20188/GKI_KernelSU_SUSFS", "Upstream repository license", "BuildConfig.UPSTREAM_REPO_URL", BuildConfig.UPSTREAM_REPO_URL),
            OpenSourceNotice("WildKernels/GKI_KernelSU_SUSFS", "Upstream repository license", "BuildConfig.TOP_LEVEL_REPO_URL", BuildConfig.TOP_LEVEL_REPO_URL),
            OpenSourceNotice("CodeLinaro CLO LA", "Top-level upstream project licenses", "OnePlus manifest upstream", "https://git.codelinaro.org/clo/la"),
            OpenSourceNotice("OnePlusOSS/kernel_manifest", "Upstream repository license / no SPDX detected", "OnePlus manifest parent", "https://github.com/OnePlusOSS/kernel_manifest"),
            OpenSourceNotice("Xiaomichael/kernel_manifest", "Upstream repository license / no SPDX detected", "OnePlus manifest branch source", "https://github.com/Xiaomichael/kernel_manifest"),
            OpenSourceNotice("Xiaomichael/kernel_patches", "Upstream repository license / no SPDX detected", "OnePlus patch source", "https://github.com/Xiaomichael/kernel_patches"),
            OpenSourceNotice("KernelSU", "GPL-3.0", "workflow setup.sh source", "https://github.com/tiann/KernelSU"),
            OpenSourceNotice("KernelSU Next", "GPL-3.0", "workflow setup.sh source", "https://github.com/KernelSU-Next/KernelSU-Next"),
            OpenSourceNotice("SukiSU Ultra", "GPL-3.0", "kernel setup, ksud, android_bootimg", "https://github.com/SukiSU-Ultra/SukiSU-Ultra"),
            OpenSourceNotice("BakaSU", "GPL-3.0", "workflow setup.sh source", "https://github.com/Baka-SU/BakaSU"),
            OpenSourceNotice("SUSFS", "GPL-2.0", "kernel patches and module integration", "https://gitlab.com/simonpunk/susfs4ksu"),
            OpenSourceNotice("ShirkNeko/susfs4ksu", "GPL-2.0", "GitHub mirror / patch source", "https://github.com/ShirkNeko/susfs4ksu"),
            OpenSourceNotice("SukiSU_patch", "GPL-2.0", "workflow patch source", "https://github.com/ShirkNeko/SukiSU_patch"),
            OpenSourceNotice("AnyKernel3", "GPL-2.0", "flashable kernel packaging", "https://github.com/WildKernels/AnyKernel3"),
            OpenSourceNotice("Xiaomichael/AnyKernel3", "Upstream repository license / NOASSERTION", "OnePlus flashable packaging source", "https://github.com/Xiaomichael/AnyKernel3"),
            OpenSourceNotice("WildKernels/kernel_patches", "GPL-2.0", "NTsync, IPSet, BBR and related patches", "https://github.com/WildKernels/kernel_patches"),
            OpenSourceNotice("cctv18/susfs4oki", "GPL-3.0", "OnePlus/OPPO/Realme SUSFS patch source", "https://github.com/cctv18/susfs4oki"),
            OpenSourceNotice("SukiSU_KernelPatch_patch", "Upstream repository license", "KPM patch source", "https://github.com/SukiSU-Ultra/SukiSU_KernelPatch_patch"),
            OpenSourceNotice("Action-Build", "Upstream repository license", "workflow integration", "https://github.com/Numbersf/Action-Build"),
            OpenSourceNotice("sidex15/susfs4ksu-module", "Upstream repository license", "SUSFS module build source", "https://github.com/sidex15/susfs4ksu-module"),
            OpenSourceNotice("LineageOS GCC prebuilts", "GPL-family toolchain notices", "workflow toolchain source", "https://github.com/LineageOS/android_prebuilts_gcc_linux-x86_aarch64_aarch64-linux-gnu-6.4.1"),
            OpenSourceNotice("Baseband Guard", "Upstream repository license", "workflow setup source", "https://github.com/vc-teahouse/Baseband-guard"),
            OpenSourceNotice("Re-Kernel", "Upstream repository license", "workflow patch source", "https://github.com/Sakion-Team/Re-Kernel"),
            OpenSourceNotice("Droidspaces-OSS", "Upstream repository license", "virtualization support patches", "https://github.com/ravindu644/Droidspaces-OSS"),
            OpenSourceNotice("ABK_repo module catalog", "Upstream repository license", "official module catalog", "https://github.com/xingguangcuican6666/ABK_repo")
        )
    ),
    OpenSourceNoticeGroup(
        R.string.settings_license_group_embedded,
        listOf(
            OpenSourceNotice("LZ4", "BSD-2-Clause", "zram/lz4 and zram/include/linux/lz4.h", "https://github.com/lz4/lz4"),
            OpenSourceNotice("AOSP kernel/common", "GPL-2.0 WITH Linux-syscall-note and AOSP notices", "android.googlesource.com/kernel/common", "https://android.googlesource.com/kernel/common"),
            OpenSourceNotice("AOSP kernel manifest", "AOSP project notices", "android.googlesource.com/kernel/manifest", "https://android.googlesource.com/kernel/manifest"),
            OpenSourceNotice("AOSP mkbootimg", "Apache-2.0", "android.googlesource.com/platform/system/tools/mkbootimg", "https://android.googlesource.com/platform/system/tools/mkbootimg"),
            OpenSourceNotice("AOSP kernel build-tools", "AOSP project notices", "android.googlesource.com/kernel/prebuilts/build-tools", "https://android.googlesource.com/kernel/prebuilts/build-tools"),
            OpenSourceNotice("Android GKI certified boot images", "Android image distribution terms", "dl.google.com/android/gki"),
            OpenSourceNotice("Android command line tools", "Android SDK License", "Dockerfile.test", "https://developer.android.com/studio")
        )
    ),
    OpenSourceNoticeGroup(
        R.string.settings_license_group_android,
        androidDependencyNotices()
    ),
    OpenSourceNoticeGroup(
        R.string.settings_license_group_web,
        webDependencyNotices()
    )
)

private fun androidDependencyNotices(): List<OpenSourceNotice> = listOf(
    OpenSourceNotice("Android Gradle Plugin 9.1.1", "Apache-2.0", "com.android.application"),
    OpenSourceNotice("Kotlin Gradle/Compose plugin 2.3.21", "Apache-2.0", "org.jetbrains.kotlin.plugin.compose"),
    OpenSourceNotice("androidx.core:core-ktx 1.15.0", "Apache-2.0", "Gradle direct dependency"),
    OpenSourceNotice("androidx.lifecycle:lifecycle-runtime-ktx 2.8.7", "Apache-2.0", "Gradle direct dependency"),
    OpenSourceNotice("androidx.lifecycle:lifecycle-viewmodel-compose 2.8.7", "Apache-2.0", "Gradle direct dependency"),
    OpenSourceNotice("androidx.activity:activity-compose 1.9.3", "Apache-2.0", "Gradle direct dependency"),
    OpenSourceNotice("androidx.compose:compose-bom 2026.05.00", "Apache-2.0", "Gradle direct dependency"),
    OpenSourceNotice("androidx.compose.ui:ui", "Apache-2.0", "Gradle direct dependency"),
    OpenSourceNotice("androidx.compose.ui:ui-graphics", "Apache-2.0", "Gradle direct dependency"),
    OpenSourceNotice("androidx.compose.ui:ui-tooling-preview", "Apache-2.0", "Gradle direct dependency"),
    OpenSourceNotice("androidx.compose.material3:material3 1.5.0-alpha19", "Apache-2.0", "Gradle direct dependency"),
    OpenSourceNotice("androidx.compose.material:material-icons-extended", "Apache-2.0", "Gradle direct dependency"),
    OpenSourceNotice("com.google.android.material:material 1.12.0", "Apache-2.0", "Gradle direct dependency"),
    OpenSourceNotice("androidx.navigation:navigation-compose 2.8.5", "Apache-2.0", "Gradle direct dependency"),
    OpenSourceNotice("Retrofit 2.11.0", "Apache-2.0", "com.squareup.retrofit2:retrofit"),
    OpenSourceNotice("Retrofit Gson converter 2.11.0", "Apache-2.0", "com.squareup.retrofit2:converter-gson"),
    OpenSourceNotice("OkHttp 4.12.0", "Apache-2.0", "com.squareup.okhttp3:okhttp"),
    OpenSourceNotice("OkHttp logging-interceptor 4.12.0", "Apache-2.0", "com.squareup.okhttp3:logging-interceptor"),
    OpenSourceNotice("Gson 2.11.0", "Apache-2.0", "com.google.code.gson:gson"),
    OpenSourceNotice("SnakeYAML 2.4", "Apache-2.0", "org.yaml:snakeyaml"),
    OpenSourceNotice("kotlinx-serialization-json 1.7.3", "Apache-2.0", "org.jetbrains.kotlinx:kotlinx-serialization-json"),
    OpenSourceNotice("libsu core 5.2.2", "Apache-2.0", "com.github.topjohnwu.libsu:core"),
    OpenSourceNotice("libsu io 5.2.2", "Apache-2.0", "com.github.topjohnwu.libsu:io"),
    OpenSourceNotice("Coil Compose 2.7.0", "Apache-2.0", "io.coil-kt:coil-compose"),
    OpenSourceNotice("WorkManager runtime-ktx 2.10.0", "Apache-2.0", "androidx.work:work-runtime-ktx"),
    OpenSourceNotice("DataStore preferences 1.1.2", "Apache-2.0", "androidx.datastore:datastore-preferences"),
    OpenSourceNotice("JUnit 4.13.2", "EPL-1.0", "testImplementation"),
    OpenSourceNotice("AndroidX Test JUnit 1.2.1", "Apache-2.0", "androidTestImplementation"),
    OpenSourceNotice("Espresso Core 3.6.1", "Apache-2.0", "androidTestImplementation")
)

private fun webDependencyNotices(): List<OpenSourceNotice> = listOf(
    OpenSourceNotice("@discoveryjs/json-ext 0.6.3", "MIT", "web/package-lock.json"),
    OpenSourceNotice("@jridgewell/gen-mapping 0.3.13", "MIT", "web/package-lock.json"),
    OpenSourceNotice("@jridgewell/resolve-uri 3.1.2", "MIT", "web/package-lock.json"),
    OpenSourceNotice("@jridgewell/source-map 0.3.11", "MIT", "web/package-lock.json"),
    OpenSourceNotice("@jridgewell/sourcemap-codec 1.5.5", "MIT", "web/package-lock.json"),
    OpenSourceNotice("@jridgewell/trace-mapping 0.3.31", "MIT", "web/package-lock.json"),
    OpenSourceNotice("@parcel/watcher 2.5.6 and platform packages", "MIT", "web/package-lock.json"),
    OpenSourceNotice("@types/eslint 9.6.1", "MIT", "web/package-lock.json"),
    OpenSourceNotice("@types/eslint-scope 3.7.7", "MIT", "web/package-lock.json"),
    OpenSourceNotice("@types/estree 1.0.8", "MIT", "web/package-lock.json"),
    OpenSourceNotice("@types/json-schema 7.0.15", "MIT", "web/package-lock.json"),
    OpenSourceNotice("@types/node 25.3.3", "MIT", "web/package-lock.json"),
    OpenSourceNotice("@webassemblyjs/* 1.13.2-1.14.1", "MIT / Apache-2.0", "web/package-lock.json"),
    OpenSourceNotice("@webpack-cli/* 3.0.1", "MIT", "web/package-lock.json"),
    OpenSourceNotice("@xtuc/ieee754 1.2.0", "BSD-3-Clause", "web/package-lock.json"),
    OpenSourceNotice("@xtuc/long 4.2.2", "Apache-2.0", "web/package-lock.json"),
    OpenSourceNotice("acorn 8.16.0", "MIT", "web/package-lock.json"),
    OpenSourceNotice("acorn-import-phases 1.0.4", "MIT", "web/package-lock.json"),
    OpenSourceNotice("ajv 8.18.0", "MIT", "web/package-lock.json"),
    OpenSourceNotice("ajv-formats 2.1.1", "MIT", "web/package-lock.json"),
    OpenSourceNotice("ajv-keywords 5.1.0", "MIT", "web/package-lock.json"),
    OpenSourceNotice("baseline-browser-mapping 2.10.0", "Apache-2.0", "web/package-lock.json"),
    OpenSourceNotice("browserslist 4.28.1", "MIT", "web/package-lock.json"),
    OpenSourceNotice("buffer-from 1.1.2", "MIT", "web/package-lock.json"),
    OpenSourceNotice("caniuse-lite 1.0.30001776", "CC-BY-4.0", "web/package-lock.json"),
    OpenSourceNotice("chokidar 4.0.3", "MIT", "web/package-lock.json"),
    OpenSourceNotice("chrome-trace-event 1.0.4", "MIT", "web/package-lock.json"),
    OpenSourceNotice("clone-deep 4.0.1", "MIT", "web/package-lock.json"),
    OpenSourceNotice("colorette 2.0.20", "MIT", "web/package-lock.json"),
    OpenSourceNotice("commander 2.20.3 / 12.1.0", "MIT", "web/package-lock.json"),
    OpenSourceNotice("cross-spawn 7.0.6", "MIT", "web/package-lock.json"),
    OpenSourceNotice("css-loader 7.1.4", "MIT", "web/package-lock.json"),
    OpenSourceNotice("cssesc 3.0.0", "MIT", "web/package-lock.json"),
    OpenSourceNotice("detect-libc 2.1.2", "Apache-2.0", "web/package-lock.json"),
    OpenSourceNotice("electron-to-chromium 1.5.307", "ISC", "web/package-lock.json"),
    OpenSourceNotice("enhanced-resolve 5.20.0", "MIT", "web/package-lock.json"),
    OpenSourceNotice("envinfo 7.21.0", "MIT", "web/package-lock.json"),
    OpenSourceNotice("es-module-lexer 2.0.0", "MIT", "web/package-lock.json"),
    OpenSourceNotice("escalade 3.2.0", "MIT", "web/package-lock.json"),
    OpenSourceNotice("eslint-scope 5.1.1", "BSD-2-Clause", "web/package-lock.json"),
    OpenSourceNotice("esrecurse 4.3.0", "BSD-2-Clause", "web/package-lock.json"),
    OpenSourceNotice("estraverse 4.3.0 / 5.3.0", "BSD-2-Clause", "web/package-lock.json"),
    OpenSourceNotice("events 3.3.0", "MIT", "web/package-lock.json"),
    OpenSourceNotice("fast-deep-equal 3.1.3", "MIT", "web/package-lock.json"),
    OpenSourceNotice("fast-uri 3.1.0", "BSD-3-Clause", "web/package-lock.json"),
    OpenSourceNotice("fastest-levenshtein 1.0.16", "MIT", "web/package-lock.json"),
    OpenSourceNotice("find-up 4.1.0", "MIT", "web/package-lock.json"),
    OpenSourceNotice("flat 5.0.2", "BSD-3-Clause", "web/package-lock.json"),
    OpenSourceNotice("function-bind 1.1.2", "MIT", "web/package-lock.json"),
    OpenSourceNotice("glob-to-regexp 0.4.1", "BSD-2-Clause", "web/package-lock.json"),
    OpenSourceNotice("graceful-fs 4.2.11", "ISC", "web/package-lock.json"),
    OpenSourceNotice("has-flag 4.0.0", "MIT", "web/package-lock.json"),
    OpenSourceNotice("hasown 2.0.2", "MIT", "web/package-lock.json"),
    OpenSourceNotice("icss-utils 5.1.0", "ISC", "web/package-lock.json"),
    OpenSourceNotice("immutable 5.1.5", "MIT", "web/package-lock.json"),
    OpenSourceNotice("import-local 3.2.0", "MIT", "web/package-lock.json"),
    OpenSourceNotice("interpret 3.1.1", "MIT", "web/package-lock.json"),
    OpenSourceNotice("is-core-module 2.16.1", "MIT", "web/package-lock.json"),
    OpenSourceNotice("is-extglob 2.1.1", "MIT", "web/package-lock.json"),
    OpenSourceNotice("is-glob 4.0.3", "MIT", "web/package-lock.json"),
    OpenSourceNotice("is-plain-object 2.0.4", "MIT", "web/package-lock.json"),
    OpenSourceNotice("isexe 2.0.0", "ISC", "web/package-lock.json"),
    OpenSourceNotice("isobject 3.0.1", "MIT", "web/package-lock.json"),
    OpenSourceNotice("jest-worker 27.5.1", "MIT", "web/package-lock.json"),
    OpenSourceNotice("json-parse-even-better-errors 2.3.1", "MIT", "web/package-lock.json"),
    OpenSourceNotice("json-schema-traverse 1.0.0", "MIT", "web/package-lock.json"),
    OpenSourceNotice("kind-of 6.0.3", "MIT", "web/package-lock.json"),
    OpenSourceNotice("loader-runner 4.3.1", "MIT", "web/package-lock.json"),
    OpenSourceNotice("locate-path 5.0.0", "MIT", "web/package-lock.json"),
    OpenSourceNotice("merge-stream 2.0.0", "MIT", "web/package-lock.json"),
    OpenSourceNotice("mime-db 1.52.0", "MIT", "web/package-lock.json"),
    OpenSourceNotice("mime-types 2.1.35", "MIT", "web/package-lock.json"),
    OpenSourceNotice("mini-css-extract-plugin 2.10.0", "MIT", "web/package-lock.json"),
    OpenSourceNotice("nanoid 3.3.11", "MIT", "web/package-lock.json"),
    OpenSourceNotice("neo-async 2.6.2", "MIT", "web/package-lock.json"),
    OpenSourceNotice("node-addon-api 7.1.1", "MIT", "web/package-lock.json"),
    OpenSourceNotice("node-releases 2.0.36", "MIT", "web/package-lock.json"),
    OpenSourceNotice("p-limit / p-locate / p-try", "MIT", "web/package-lock.json"),
    OpenSourceNotice("path-exists / path-key / path-parse", "MIT", "web/package-lock.json"),
    OpenSourceNotice("picocolors 1.1.1", "ISC", "web/package-lock.json"),
    OpenSourceNotice("picomatch 4.0.3", "MIT", "web/package-lock.json"),
    OpenSourceNotice("pkg-dir 4.2.0", "MIT", "web/package-lock.json"),
    OpenSourceNotice("postcss 8.5.8", "MIT", "web/package-lock.json"),
    OpenSourceNotice("postcss-modules-*", "ISC / MIT", "web/package-lock.json"),
    OpenSourceNotice("postcss-selector-parser 7.1.1", "MIT", "web/package-lock.json"),
    OpenSourceNotice("postcss-value-parser 4.2.0", "MIT", "web/package-lock.json"),
    OpenSourceNotice("readdirp 4.1.2", "MIT", "web/package-lock.json"),
    OpenSourceNotice("rechoir 0.8.0", "MIT", "web/package-lock.json"),
    OpenSourceNotice("require-from-string 2.0.2", "MIT", "web/package-lock.json"),
    OpenSourceNotice("resolve 1.22.11", "MIT", "web/package-lock.json"),
    OpenSourceNotice("resolve-cwd 3.0.0", "MIT", "web/package-lock.json"),
    OpenSourceNotice("resolve-from 5.0.0", "MIT", "web/package-lock.json"),
    OpenSourceNotice("sass 1.97.3", "MIT", "web/package-lock.json"),
    OpenSourceNotice("sass-loader 16.0.7", "MIT", "web/package-lock.json"),
    OpenSourceNotice("schema-utils 4.3.3", "MIT", "web/package-lock.json"),
    OpenSourceNotice("semver 7.7.4", "ISC", "web/package-lock.json"),
    OpenSourceNotice("shallow-clone 3.0.1", "MIT", "web/package-lock.json"),
    OpenSourceNotice("shebang-command / shebang-regex", "MIT", "web/package-lock.json"),
    OpenSourceNotice("source-map 0.6.1", "BSD-3-Clause", "web/package-lock.json"),
    OpenSourceNotice("source-map-js 1.2.1", "BSD-3-Clause", "web/package-lock.json"),
    OpenSourceNotice("source-map-support 0.5.21", "MIT", "web/package-lock.json"),
    OpenSourceNotice("supports-color 8.1.1", "MIT", "web/package-lock.json"),
    OpenSourceNotice("supports-preserve-symlinks-flag 1.0.0", "MIT", "web/package-lock.json"),
    OpenSourceNotice("tapable 2.3.0", "MIT", "web/package-lock.json"),
    OpenSourceNotice("terser 5.46.0", "BSD-2-Clause", "web/package-lock.json"),
    OpenSourceNotice("terser-webpack-plugin 5.3.17", "MIT", "web/package-lock.json"),
    OpenSourceNotice("undici-types 7.18.2", "MIT", "web/package-lock.json"),
    OpenSourceNotice("update-browserslist-db 1.2.3", "MIT", "web/package-lock.json"),
    OpenSourceNotice("util-deprecate 1.0.2", "MIT", "web/package-lock.json"),
    OpenSourceNotice("watchpack 2.5.1", "MIT", "web/package-lock.json"),
    OpenSourceNotice("webpack 5.105.4", "MIT", "web/package-lock.json"),
    OpenSourceNotice("webpack-cli 6.0.1", "MIT", "web/package-lock.json"),
    OpenSourceNotice("webpack-merge 6.0.1", "MIT", "web/package-lock.json"),
    OpenSourceNotice("webpack-sources 3.3.4", "MIT", "web/package-lock.json"),
    OpenSourceNotice("which 2.0.2", "ISC", "web/package-lock.json"),
    OpenSourceNotice("wildcard 2.0.1", "MIT", "web/package-lock.json")
)

private fun sourceRepoUrl(): String =
    "https://github.com/${BuildConfig.SOURCE_REPO_OWNER}/${BuildConfig.SOURCE_REPO_NAME}"

private fun openUrl(context: android.content.Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }
}

private fun launchAppUpdateInstaller(context: android.content.Context, apkPath: String) {
    val apkFile = File(apkPath)
    if (!apkFile.isFile) {
        Toast.makeText(context, context.getString(R.string.ru_apk_not_found, apkPath), Toast.LENGTH_SHORT).show()
        return
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        !context.packageManager.canRequestPackageInstalls()
    ) {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
            .onFailure {
                Toast.makeText(context, context.getString(R.string.settings_app_update_install_permission), Toast.LENGTH_LONG).show()
            }
        return
    }
    val uri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        apkFile
    )
    val intent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
        data = uri
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
        putExtra(Intent.EXTRA_RETURN_RESULT, false)
    }
    runCatching { context.startActivity(intent) }
        .onFailure {
            Toast.makeText(context, context.getString(R.string.settings_app_update_install_failed), Toast.LENGTH_LONG).show()
        }
}

private fun shareDiagnosticBundle(context: Context, zipFile: File) {
    val uri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        zipFile
    )
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "application/zip"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, zipFile.name)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(
        Intent.createChooser(intent, context.getString(R.string.settings_export_diagnostics_share))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}

@Composable
private fun SettingsHero(
    login: String?,
    forkName: String?,
    themeMode: String
) {
    AppHeroCard(
        title = login?.let { stringResource(R.string.settings_connected_github, it) }
            ?: stringResource(R.string.settings_center_title),
        subtitle = forkName ?: stringResource(R.string.settings_center_subtitle),
        icon = Icons.Default.Tune,
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        badge = {
            AppStatusChip(
                label = when (themeMode) {
                    "dark" -> stringResource(R.string.settings_dark_theme)
                    "light" -> stringResource(R.string.settings_light_theme)
                    else -> stringResource(R.string.settings_theme_system)
                },
                icon = Icons.Default.Palette,
                color = MaterialTheme.colorScheme.primary
            )
            AppStatusChip(
                label = if (forkName != null) {
                    stringResource(R.string.settings_fork_connected)
                } else {
                    stringResource(R.string.settings_waiting_fork)
                },
                icon = Icons.Default.ForkRight,
                color = if (forkName != null) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
            )
        }
    )
}

@Composable
private fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    AppSectionCard(
        title = title,
        subtitle = when (title) {
            stringResource(R.string.settings_navigation) -> stringResource(R.string.settings_group_navigation_desc)
            stringResource(R.string.settings_kernel_capabilities) -> stringResource(R.string.settings_group_kernel_capabilities_desc)
            stringResource(R.string.settings_tcp_congestion_control) -> stringResource(R.string.settings_group_tcp_congestion_control_desc)
            stringResource(R.string.settings_system_tools) -> stringResource(R.string.settings_group_system_tools_desc)
            stringResource(R.string.settings_allowlist) -> stringResource(R.string.settings_group_allowlist_desc)
            stringResource(R.string.settings_tool_status) -> stringResource(R.string.settings_group_tool_status_desc)
            stringResource(R.string.settings_local_templates) -> stringResource(R.string.settings_group_local_templates_desc)
            stringResource(R.string.settings_status) -> stringResource(R.string.settings_group_status_desc)
            stringResource(R.string.settings_edit_template) -> stringResource(R.string.settings_group_edit_template_desc)
            stringResource(R.string.settings_appearance_mode) -> stringResource(R.string.settings_group_appearance_desc)
            stringResource(R.string.settings_color_source) -> stringResource(R.string.settings_group_color_source_desc)
            stringResource(R.string.settings_custom_colors) -> stringResource(R.string.settings_group_custom_colors_desc)
            stringResource(R.string.settings_background) -> stringResource(R.string.settings_group_background_desc)
            else -> stringResource(R.string.settings_group_about_desc)
        },
        icon = when (title) {
            stringResource(R.string.settings_navigation) -> Icons.Default.SwipeLeft
            "BakaSU", "SukiSU", "KernelSU" -> Icons.Default.AdminPanelSettings
            stringResource(R.string.settings_kernel_capabilities) -> Icons.Default.Tune
            stringResource(R.string.settings_tcp_congestion_control) -> Icons.Default.Tune
            stringResource(R.string.settings_system_tools) -> Icons.Default.Build
            stringResource(R.string.settings_allowlist) -> Icons.Default.VerifiedUser
            stringResource(R.string.settings_tool_status) -> Icons.Default.Info
            stringResource(R.string.settings_local_templates) -> Icons.Default.Apps
            stringResource(R.string.settings_status) -> Icons.Default.Info
            stringResource(R.string.settings_edit_template) -> Icons.Default.Edit
            stringResource(R.string.settings_appearance_mode) -> Icons.Default.BrightnessMedium
            stringResource(R.string.settings_color_source) -> Icons.Default.AutoAwesome
            stringResource(R.string.settings_custom_colors) -> Icons.Default.Palette
            stringResource(R.string.settings_background) -> Icons.Default.Image
            else -> Icons.Default.Info
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@Composable
private fun AppUpdateStabilityPicker(
    selected: String,
    onSelect: (String) -> Unit
) {
    val options = listOf(
        AbkSegmentedButtonOption(
            value = APP_UPDATE_STABILITY_STABLE,
            label = stringResource(R.string.settings_app_update_stable)
        ),
        AbkSegmentedButtonOption(
            value = APP_UPDATE_STABILITY_UNSTABLE,
            label = stringResource(R.string.settings_app_update_unstable)
        )
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 8.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = stringResource(R.string.settings_app_update_stability),
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        AbkSingleChoiceSegmentedButtonRow(
            options = options,
            selectedValue = normalizeAppUpdateStability(selected),
            onSelect = onSelect,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun AppUpdateLinePicker(
    selected: String,
    onSelect: (String) -> Unit
) {
    val options = listOf(
        AbkSegmentedButtonOption(
            value = APP_UPDATE_LINE_NORMAL,
            label = stringResource(R.string.settings_app_update_line_normal)
        ),
        AbkSegmentedButtonOption(
            value = APP_UPDATE_LINE_DEV,
            label = stringResource(R.string.settings_app_update_line_dev)
        )
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 8.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = stringResource(R.string.settings_app_update_line),
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        AbkSingleChoiceSegmentedButtonRow(
            options = options,
            selectedValue = normalizeAppUpdateLine(selected),
            onSelect = onSelect,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun appUpdateCheckSubtitle(state: MainUiState): String = when {
    state.appUpdateDownloading -> stringResource(
        R.string.settings_app_update_downloading_progress,
        state.appUpdateDownloadProgress
    )
    state.appUpdateChecking -> stringResource(R.string.settings_app_update_checking)
    state.appUpdateInfo != null -> appUpdateResultSubtitle(state.appUpdateInfo)
    state.appUpdateError?.isNotBlank() == true -> state.appUpdateError
    else -> stringResource(
        R.string.settings_app_update_desc,
        appUpdateStabilityLabel(state.appUpdateStability),
        appUpdateLineLabel(state.appUpdateLine)
    )
}

@Composable
private fun appUpdateResultSubtitle(info: AppUpdateCheckResult): String {
    val status = if (info.hasUpdate) {
        stringResource(R.string.settings_app_update_status_available)
    } else {
        stringResource(R.string.settings_app_update_status_latest)
    }
    val publishedAt = info.remote.publishedAt.ifBlank {
        stringResource(R.string.settings_unknown)
    }
    return stringResource(
        R.string.settings_app_update_result,
        info.currentVersionName,
        info.remote.versionName,
        appUpdateStabilityLabel(info.stability),
        appUpdateLineLabel(info.line),
        publishedAt,
        status
    )
}

@Composable
private fun appUpdateStabilityLabel(value: String): String = when (normalizeAppUpdateStability(value)) {
    APP_UPDATE_STABILITY_UNSTABLE -> stringResource(R.string.settings_app_update_unstable)
    else -> stringResource(R.string.settings_app_update_stable)
}

@Composable
private fun appUpdateLineLabel(value: String): String = when (normalizeAppUpdateLine(value)) {
    APP_UPDATE_LINE_DEV -> stringResource(R.string.settings_app_update_line_dev)
    else -> stringResource(R.string.settings_app_update_line_normal)
}

@Composable
private fun WorkflowForegroundRefreshIntervalPicker(
    selectedSec: Int,
    onSelect: (Int) -> Unit
) {
    val options = PreferencesRepository.WORKFLOW_FOREGROUND_REFRESH_INTERVALS_SEC
        .sorted()
        .map { sec ->
            AbkSegmentedButtonOption(
                value = sec,
                label = stringResource(R.string.settings_workflow_foreground_refresh_interval_sec, sec)
            )
        }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 8.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = stringResource(R.string.settings_workflow_foreground_refresh_interval),
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        AbkSingleChoiceSegmentedButtonRow(
            options = options,
            selectedValue = selectedSec,
            onSelect = onSelect,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun SwitchSettingsItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    AppSwitchItem(
        title = title,
        subtitle = subtitle,
        icon = icon,
        checked = checked,
        enabled = enabled,
        onCheckedChange = onCheckedChange
    )
}

@Composable
private fun DownloadDirectorySettingsItem(
    value: String,
    onValueChange: (String) -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val defaultDirectory = remember { DownloadDirectoryUtils.defaultDirectoryPath() }
    val needsAllFilesAccess = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()
    val unsupportedTreeMessage = stringResource(R.string.settings_download_directory_tree_unsupported)
    val restoredMessage = stringResource(R.string.settings_download_directory_default_restored)
    var draft by rememberSaveable { mutableStateOf(value) }
    var isEditing by remember { mutableStateOf(false) }

    LaunchedEffect(value, isEditing) {
        if (shouldSyncSettingsTextDraft(isEditing = isEditing, persistedValue = value, draftValue = draft)) {
            draft = value
        }
    }

    fun commitDraft(newValue: String = draft) {
        draft = newValue
        pendingSettingsTextCommit(persistedValue = value, draftValue = newValue)?.let(onValueChange)
    }

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            val selectedPath = DownloadDirectoryUtils.directoryPathFromTreeUri(uri)
            if (selectedPath == null) {
                Toast.makeText(context, unsupportedTreeMessage, Toast.LENGTH_SHORT).show()
            } else {
                commitDraft(selectedPath)
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AppListItem(
            title = stringResource(R.string.settings_download_directory),
            subtitle = stringResource(R.string.settings_download_directory_desc),
            leadingIcon = Icons.Default.FolderOpen
        )
        OutlinedTextField(
            colors = appFieldColors(),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
            value = draft,
            onValueChange = { draft = it },
            singleLine = true,
            placeholder = { Text(defaultDirectory) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { focusState ->
                    val wasEditing = isEditing
                    isEditing = focusState.isFocused
                    if (wasEditing && !focusState.isFocused) {
                        commitDraft()
                    }
                },
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AppOutlinedButton(
                onClick = { folderPicker.launch(null) },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.settings_download_directory_choose))
            }
            AppTextButton(
                onClick = {
                    commitDraft(defaultDirectory)
                    Toast.makeText(context, restoredMessage, Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.settings_download_directory_reset))
            }
        }
        AnimatedVisibility(visible = needsAllFilesAccess) {
            AppOutlinedButton(
                onClick = { openAllFilesAccessSettings(context) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.FolderSpecial, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.settings_download_directory_storage_permission))
            }
        }
    }
}

private fun openAllFilesAccessSettings(context: android.content.Context) {
    val packageUri = Uri.parse("package:${context.packageName}")
    val appSettings = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, packageUri)
    runCatching {
        context.startActivity(appSettings)
    }.getOrElse {
        context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
    }
}

@Composable
private fun MirrorSettingsItem(
    value: String,
    onValueChange: (String) -> Unit
) {
    val focusManager = LocalFocusManager.current
    var draft by rememberSaveable { mutableStateOf(value) }
    var isEditing by remember { mutableStateOf(false) }

    LaunchedEffect(value, isEditing) {
        if (shouldSyncSettingsTextDraft(isEditing = isEditing, persistedValue = value, draftValue = draft)) {
            draft = value
        }
    }

    fun commitDraft(newValue: String = draft) {
        draft = newValue
        pendingSettingsTextCommit(persistedValue = value, draftValue = newValue)?.let(onValueChange)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AppListItem(
            title = stringResource(R.string.settings_download_mirror),
            subtitle = stringResource(R.string.settings_download_mirror_desc),
            leadingIcon = Icons.Default.Public
        )
        OutlinedTextField(
            colors = appFieldColors(),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
            value = draft,
            onValueChange = { draft = it },
            singleLine = true,
            placeholder = { Text("https://hk.gh-proxy.org/") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { focusState ->
                    val wasEditing = isEditing
                    isEditing = focusState.isFocused
                    if (wasEditing && !focusState.isFocused) {
                        commitDraft()
                    }
                },
        )
    }
}

internal fun shouldSyncSettingsTextDraft(
    isEditing: Boolean,
    persistedValue: String,
    draftValue: String
): Boolean = !isEditing && persistedValue != draftValue

internal fun pendingSettingsTextCommit(
    persistedValue: String,
    draftValue: String
): String? = draftValue.takeIf { it != persistedValue }

@Composable
private fun LanguageSettingsItem(
    current: String,
    onSelect: (String) -> Unit
) {
    val options = listOf(
        Triple(LocaleHelper.LANG_ZH, stringResource(R.string.settings_language_zh), Icons.Default.Language),
        Triple(LocaleHelper.LANG_EN, stringResource(R.string.settings_language_en), Icons.Default.Language),
        Triple(LocaleHelper.LANG_RU, stringResource(R.string.settings_language_ru), Icons.Default.Language)
    )
    options.forEach { (lang, label, icon) ->
        val selected = current == lang
        AppListItem(
            title = label,
            leadingIcon = icon,
            selected = selected,
            trailingContent = {
                if (selected) Icon(Icons.Default.Check, null)
            },
            onClick = { onSelect(lang) }
        )
    }
}
