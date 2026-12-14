package com.abk.kernel.ui.screens

import com.abk.kernel.viewmodel.toInputMap
import com.abk.kernel.data.model.moduleTree
import com.abk.kernel.data.model.selectedModules
import com.abk.kernel.data.model.flattenNodes
import com.abk.kernel.data.model.ModuleRow
import com.abk.kernel.data.model.FormNode
import com.abk.kernel.data.model.handleEvent
import com.abk.kernel.data.model.navigateOverlay
import com.abk.kernel.ui.components.rememberSectionMotion
import com.abk.kernel.data.model.moduleRepoKey
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.selection.selectable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.abk.kernel.R
import com.abk.kernel.data.model.BUILD_TARGET_CUSTOM_SOURCE
import com.abk.kernel.data.model.BUILD_TARGET_GKI
import com.abk.kernel.data.model.BUILD_TARGET_ONEPLUS
import com.abk.kernel.data.model.BuildPlan
import com.abk.kernel.data.model.BuildStage
import com.abk.kernel.data.model.WorkspaceOrigin
import com.abk.kernel.data.model.BuildProgress
import com.abk.kernel.data.model.BuildQueueItem
import com.abk.kernel.data.model.BuildQueueItemStatus
import com.abk.kernel.data.model.BuildStatus
import com.abk.kernel.data.model.CustomKernelOption
import com.abk.kernel.data.model.CustomKernelOptionMode
import com.abk.kernel.data.model.KSU_BRANCH_STABLE
import com.abk.kernel.data.model.selectOverlayTarget
import com.abk.kernel.data.model.updateOverlayField
import com.abk.kernel.data.model.KSU_VARIANT_NONE
import com.abk.kernel.data.model.KSU_VARIANT_NYASU
import com.abk.kernel.data.model.KSU_VARIANT_OFFICIAL
import com.abk.kernel.data.model.KernelBuildConfig
import com.abk.kernel.data.model.KernelSupport
import com.abk.kernel.data.model.SOURCE_ACCESS_GITHUB_PRIVATE
import com.abk.kernel.data.model.SOURCE_ACCESS_PUBLIC
import com.abk.kernel.data.model.WorkflowRun
import com.abk.kernel.data.model.isKernelBuild
import com.abk.kernel.data.model.isManagerBuild
import com.abk.kernel.data.model.isManagerDevBuild
import com.abk.kernel.ui.blur.BlurScreenScaffold
import com.abk.kernel.ui.blur.blurredCardBackground
import com.abk.kernel.ui.blur.blurredCardSurfaceColor
import com.abk.kernel.ui.components.AbkScreenHorizontalPadding
import com.abk.kernel.ui.components.AppButton
import com.abk.kernel.ui.components.AppCheckbox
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
import com.abk.kernel.ui.components.AppTonalButton
import com.abk.kernel.ui.components.AppTopBar
import com.abk.kernel.ui.components.ObserveChildPageVisibility
import com.abk.kernel.ui.components.ShimmerLinearProgress
import com.abk.kernel.ui.components.appFieldColors
import com.abk.kernel.ui.components.childPageOverlayEnterTransition
import com.abk.kernel.ui.components.childPageOverlayExitTransition
import com.abk.kernel.ui.components.childPageScrimExitTransition
import com.abk.kernel.ui.components.rememberChildPageBackController
import com.abk.kernel.ui.components.rememberChildPageOverlayTransition
import com.abk.kernel.ui.theme.appPageBackgroundColor
import com.abk.kernel.ui.theme.uiSurfaceColor
import com.abk.kernel.viewmodel.BuildPlanImportPreview
import com.abk.kernel.viewmodel.BuildPlanShareScope
import com.abk.kernel.viewmodel.CustomKernelOptionSummary
import com.abk.kernel.viewmodel.CustomKernelOptionsImportResult
import com.abk.kernel.viewmodel.MainViewModel
import com.abk.kernel.viewmodel.summarizeCustomKernelOptions
import com.abk.kernel.viewmodel.toWorkflowLine
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BuildScreen(
    vm: MainViewModel,
    outerPadding: PaddingValues = PaddingValues(0.dp),
    onPlanPageVisibleChange: (Boolean) -> Unit = {},
    onNavigateToStatus: () -> Unit = {}
) {
    val state by vm.uiState.collectAsState()
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val rawConfig = state.buildConfig
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val definition = remember(state.buildOverlay, locale) { state.buildOverlay?.form?.localized(locale) }
    val repository = state.buildRepositoryLabel.orEmpty()
    LaunchedEffect(repository) { vm.refreshWorkspaceOrigin() }
    val onlyTarget = state.buildOverlay?.workflows?.keys?.singleOrNull()
    val config = remember(rawConfig, definition, onlyTarget) {
        KernelSupport.normalize(if (definition != null && onlyTarget != null) rawConfig.copy(buildTarget = onlyTarget) else rawConfig)
    }
    val form = remember(definition, config, repository, state.buildBranch) {
        definition?.evaluate(config, repository, state.buildBranch.orEmpty(), config.toInputMap())
    }
    val isOnePlusBuild = config.buildTarget == BUILD_TARGET_ONEPLUS
    val isCustomSourceBuild = config.buildTarget == BUILD_TARGET_CUSTOM_SOURCE
    val recommended = state.recommendedBuildConfig
    val motionScheme = MaterialTheme.motionScheme
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    val suggestedPlanName = remember(config) { vm.suggestedBuildPlanName(config) }
    var showConfirmDialog by remember(repository, definition?.revision) { mutableStateOf(false) }
    var showDeviceTokenRiskDialog by remember(repository, definition?.revision) { mutableStateOf(false) }
    var customSourcePat by remember(state.forkRepo?.id) { mutableStateOf("") }
    var useDeviceFlowSourceToken by remember(state.forkRepo?.id) { mutableStateOf(false) }
    var sourceCredentialAdvanced by rememberSaveable { mutableStateOf(false) }
    var showBuildSubmittedDialog by rememberSaveable { mutableStateOf(false) }
    var showSavePlanDialog by remember { mutableStateOf(false) }
    var showImportPlanDialog by remember { mutableStateOf(false) }
    var showPlanLibraryPage by rememberSaveable { mutableStateOf(false) }
    var showBuildQueuePage by rememberSaveable { mutableStateOf(false) }
    var routeStack by rememberSaveable(repository, state.buildBranch, definition?.revision) { mutableStateOf(listOf<String>()) }
    val route = routeStack.lastOrNull()?.let { form?.routes?.get(it) }
    val kernelRoute = route?.nodes?.singleOrNull()?.type == "kernel_options"
    LaunchedEffect(routeStack, form?.routes?.keys) {
        if (routeStack.isNotEmpty() && route == null) routeStack = emptyList()
    }
    var showModulesPage by rememberSaveable(repository) { mutableStateOf(false) }
    val moduleTree = remember(definition, config, form) {
        val modules = definition?.modules.orEmpty()
        modules.moduleTree(modules.selectedModules(config, form?.inputs.orEmpty()))
    }
    val builtinCount = moduleTree.filter { it.module.repository.isBlank() }.distinctBy { it.module.id }.size
    var showKernelOptionsPage by rememberSaveable { mutableStateOf(false) }
    var showDefconfigEditorPage by rememberSaveable { mutableStateOf(false) }
    var planToolsExpanded by rememberSaveable { mutableStateOf(false) }
    var savePlanName by remember { mutableStateOf("") }
    var importPlanCode by remember { mutableStateOf("") }
    var importPlanPreview by remember { mutableStateOf<BuildPlanImportPreview?>(null) }
    var importPlanError by remember { mutableStateOf<String?>(null) }
    var showKernelOptionImportDialog by remember { mutableStateOf(false) }
    var kernelOptionImportText by remember { mutableStateOf("") }
    var kernelOptionImportSummary by remember { mutableStateOf<String?>(null) }
    var kernelOptionImportError by remember { mutableStateOf<String?>(null) }
    var showKernelOptionEditorDialog by remember { mutableStateOf(false) }
    var editingKernelOptionIndex by remember { mutableStateOf<Int?>(null) }
    var editingKernelOption by remember { mutableStateOf(CustomKernelOption()) }
    var kernelOptionSearchQuery by rememberSaveable { mutableStateOf("") }
    var showKernelOptionActionMenu by remember { mutableStateOf(false) }
    var showClearKernelOptionsDialog by remember { mutableStateOf(false) }
    var clearAllKernelOptions by rememberSaveable { mutableStateOf(false) }
    var sharePlanTarget by remember { mutableStateOf<BuildPlan?>(null) }
    var pendingPrivatePlanShare by remember { mutableStateOf<Pair<BuildPlan, BuildPlanShareScope>?>(null) }
    var renamePlanTarget by remember { mutableStateOf<BuildPlan?>(null) }
    var renamePlanName by remember { mutableStateOf("") }
    var deletePlanTarget by remember { mutableStateOf<BuildPlan?>(null) }
    val coroutineScope = rememberCoroutineScope()
    val kernelOptionFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        coroutineScope.launch {
            runCatching { vm.loadCustomKernelOptionsFromUri(uri) }
                .onSuccess {
                    kernelOptionImportText = it
                    kernelOptionImportError = null
                }
                .onFailure {
                    kernelOptionImportError = it.message ?: context.getString(R.string.build_kernel_option_import_read_failed)
                }
        }
    }
    val kernelOptionSummary = summarizeCustomKernelOptions(config.customKernelOptions)
    val kernelOptionModeEnabledYLabel = stringResource(R.string.build_kernel_option_mode_y)
    val kernelOptionModeEnabledMLabel = stringResource(R.string.build_kernel_option_mode_m)
    val kernelOptionModeDisabledLabel = stringResource(R.string.build_kernel_option_mode_disabled)
    val kernelOptionModeIgnoreLabel = stringResource(R.string.build_kernel_option_mode_ignore)
    val kernelOptionModeRawLabel = stringResource(R.string.build_kernel_option_mode_raw)
    val filteredKernelOptions = config.customKernelOptions
        .mapIndexed { index, option -> IndexedValue(index, option) }
        .filter { indexed ->
            val query = kernelOptionSearchQuery.trim().lowercase(Locale.ROOT)
            query.isBlank() || buildCustomKernelOptionSearchText(
                option = indexed.value,
                enabledYLabel = kernelOptionModeEnabledYLabel,
                enabledMLabel = kernelOptionModeEnabledMLabel,
                disabledLabel = kernelOptionModeDisabledLabel,
                ignoreLabel = kernelOptionModeIgnoreLabel,
                rawLabel = kernelOptionModeRawLabel
            ).contains(query)
        }
    val filteredKernelOptionIndices = filteredKernelOptions.map { it.index }
    val canToggleKernelOptionClearAll = kernelOptionSearchQuery.isNotBlank() &&
        filteredKernelOptions.size != config.customKernelOptions.size
    val clearAllKernelOptionsTarget = !canToggleKernelOptionClearAll || clearAllKernelOptions
    var graphTitle by rememberSaveable(repository, state.buildBranch, definition?.revision) { mutableStateOf<String?>(null) }
    var graphReset by remember { mutableIntStateOf(0) }
    val expandGraph: (String) -> Unit = { graphReset = 0; graphTitle = it }
    val routeState = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val childPageVisible = graphTitle != null || route != null || showModulesPage || showPlanLibraryPage || showBuildQueuePage || showKernelOptionsPage || showDefconfigEditorPage
    val childPageTransition = rememberChildPageOverlayTransition(
        visible = childPageVisible,
        label = "build-child-page"
    )
    val activeBuild = state.buildStatus in listOf(BuildStatus.QUEUED, BuildStatus.IN_PROGRESS)
    val pendingQueueCount = state.buildQueue.count { it.status == BuildQueueItemStatus.PENDING }
    val activeQueueCount = state.buildQueue.count {
        it.status in listOf(
            BuildQueueItemStatus.PENDING,
            BuildQueueItemStatus.DISPATCHING,
            BuildQueueItemStatus.RUNNING
        )
    }

    LaunchedEffect(config, rawConfig) {
        if (config != rawConfig) vm.updateBuildConfig(config)
    }

    LaunchedEffect(isCustomSourceBuild, config.sourceAccessMode, state.isLoggedIn, state.forkRepo?.id) {
        if (isCustomSourceBuild && config.sourceAccessMode == SOURCE_ACCESS_GITHUB_PRIVATE) {
            vm.refreshCustomSourceSecretStatus()
        }
    }

    fun closeChildPage() {
        if (graphTitle != null) {
            graphTitle = null
            return
        }
        if (routeStack.isNotEmpty()) routeStack = routeStack.navigateOverlay("")
        showModulesPage = false
        showPlanLibraryPage = false
        showBuildQueuePage = false
        showKernelOptionsPage = false
        showDefconfigEditorPage = false
        kernelOptionSearchQuery = ""
        showKernelOptionActionMenu = false
        showClearKernelOptionsDialog = false
        clearAllKernelOptions = false
    }

    val childPageBack = rememberChildPageBackController(
        enabled = childPageVisible,
        predictiveBackEnabled = state.predictiveBackEnabled,
        onBack = ::closeChildPage,
    )

    fun openPlanLibraryPage() {
        childPageBack.resetProgress()
        showBuildQueuePage = false
        showKernelOptionsPage = false
        showDefconfigEditorPage = false
        showPlanLibraryPage = true
    }

    fun openBuildQueuePage() {
        childPageBack.resetProgress()
        showPlanLibraryPage = false
        showKernelOptionsPage = false
        showDefconfigEditorPage = false
        kernelOptionSearchQuery = ""
        showBuildQueuePage = true
    }

    LaunchedEffect(routeStack, graphTitle) {
        if (routeStack.isNotEmpty()) childPageBack.resetProgress()
    }
    val eventHandler: (FormNode, String?) -> Unit = { node, value ->
        if (definition != null && form != null) {
            val result = definition.handleEvent(config, repository, state.buildBranch.orEmpty(),
                form, node, value) { it.toInputMap() }
            if (result.config != config) vm.updateBuildConfig(result.config)
            result.error?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
            result.navigation?.let { destination ->
                if (destination.isEmpty()) {
                    if (route != null) childPageBack.requestDismiss()
                } else {
                    childPageBack.resetProgress()
                    routeStack = routeStack.navigateOverlay(destination)
                }
            }
        }
    }
    val summaries = form?.routes.orEmpty().mapValues { (_, page) ->
        when {
            page.nodes.any { it.type == "module_graph" || it.type == "module_tree" } ->
                stringResource(R.string.build_modules_counts, builtinCount, config.nyasuModules.size)
            page.nodes.singleOrNull()?.type == "kernel_options" -> buildCustomKernelOptionSummaryText(kernelOptionSummary)
            else -> ""
        }
    }
    val graphContext = remember(definition, state.buildModuleRepositories, repository) {
        GraphContext(definition?.modules.orEmpty(), state.buildModuleRepositories.flatMap { it.modules }, repository)
    }
    val moduleContent: @Composable (String) -> Unit = { type ->
        if (type == "module_tree") {
            val builtins = moduleTree.filter { it.rootRepo.isBlank() }
            if (builtins.isNotEmpty()) {
                AppSectionCard(title = stringResource(R.string.build_modules_builtin),
                    icon = Icons.Default.Extension) {
                    builtins.forEach { ModuleTreeItem(it) }
                }
            }
        } else if (type == "module_picker") {
            BuildModuleRepositoryEditor(vm, state, dependencies = { url ->
                moduleTree.filter { it.depth > 0 && it.rootRepo == url.moduleRepoKey() }
                    .forEach { ModuleTreeItem(it) }
            })
        } else {
            val inactive = definition?.modules.orEmpty().filter { module ->
                module.repository.isBlank() && module.input.isNotEmpty() &&
                    (module.targets.isEmpty() || config.buildTarget in module.targets) &&
                    (module.roots.isEmpty() || config.kernelsuVariant in module.roots) &&
                    moduleTree.none { it.module.id == module.id }
            }
            if (definition?.schema == 4 && form != null) {
                val controls = (form.pages + form.routes.values).flatMap { it.nodes.flattenNodes() }
                val selectedUrls = config.nyasuModules.map { it.moduleRepoKey() }.toSet()
                val external = graphContext.catalog.distinctBy { it.repoUrl.moduleRepoKey() }.filter {
                    it.repoUrl.isNotBlank() && it.repoUrl.moduleRepoKey() !in selectedUrls &&
                        it.kind != com.abk.kernel.data.model.BUILD_MODULE_CATALOG_KIND_MODULE_SET
                }
                if (inactive.isNotEmpty() || external.isNotEmpty()) {
                    WizardDisclosure(stringResource(R.string.graph_available, inactive.size + external.size)) {
                        var query by rememberSaveable { mutableStateOf("") }
                        OutlinedTextField(query, { query = it }, singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                            label = { Text(stringResource(R.string.module_repo_search)) },
                            shape = RoundedCornerShape(16.dp), colors = appFieldColors())
                        val add = stringResource(R.string.build_external_modules_add)
                        inactive.filter { it.name.contains(query.trim(), true) }.forEach { module ->
                            val control = controls.firstOrNull { it.bind == module.input && it.id !in form.disabled &&
                                it.type == "switch" && "true" in module.values }
                            AppListItem(title = module.name, subtitle = stringResource(R.string.graph_builtin),
                                trailingContent = {
                                    if (control != null) AppIconButton(onClick = { eventHandler(control, "true") }) {
                                        Icon(Icons.Default.Add, add)
                                    }
                                })
                        }
                        external.filter { "${it.name} ${it.repoUrl}".contains(query.trim(), true) }.forEach { item ->
                            AppListItem(title = item.name.ifBlank { item.repoUrl },
                                subtitle = stringResource(R.string.graph_external),
                                trailingContent = {
                                    AppIconButton(onClick = {
                                        vm.updateBuildConfig(config.copy(nyasuModules = config.nyasuModules + item.repoUrl))
                                    }) { Icon(Icons.Default.Add, add) }
                                })
                        }
                    }
                }
            } else if (inactive.isNotEmpty()) {
                WizardDisclosure(stringResource(R.string.build_modules_inactive, inactive.size)) {
                    inactive.forEach { module ->
                        Text(module.name, Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    val moduleEntry: @Composable () -> Unit = {
        WizardDisclosure(
            title = stringResource(R.string.build_modules_page),
            summary = stringResource(R.string.build_modules_counts, builtinCount, config.nyasuModules.size),
            icon = "extension",
            open = {
                childPageBack.resetProgress()
                showModulesPage = true
            }
        )
    }

    fun openKernelOptionsPage() {
        childPageBack.resetProgress()
        showPlanLibraryPage = false
        showBuildQueuePage = false
        showDefconfigEditorPage = false
        kernelOptionSearchQuery = ""
        showKernelOptionsPage = true
    }

    fun openDefconfigEditorPage() {
        childPageBack.resetProgress()
        showPlanLibraryPage = false
        showBuildQueuePage = false
        showKernelOptionsPage = false
        showDefconfigEditorPage = true
    }

    LaunchedEffect(isOnePlusBuild, showKernelOptionsPage) {
        if (isOnePlusBuild && showKernelOptionsPage) {
            closeChildPage()
        }
    }

    ObserveChildPageVisibility(
        transition = childPageTransition,
        onVisibleChange = onPlanPageVisibleChange,
        onAfterExitAnimation = { childPageBack.resetProgress() }
    )

    DisposableEffect(Unit) {
        onDispose { onPlanPageVisibleChange(false) }
    }

    if (showBuildSubmittedDialog) {
        AppDialog(
            onDismissRequest = {},
            icon = { Icon(Icons.Default.CheckCircle, contentDescription = null) },
            title = {
                Text(
                    text = stringResource(R.string.build_submitted_title),
                    fontWeight = FontWeight.Bold
                )
            },
            text = { Text(stringResource(R.string.build_submitted_desc)) },
            confirmButton = {
                AppTonalButton(onClick = {
                    showBuildSubmittedDialog = false
                    onNavigateToStatus()
                }) {
                    Text(stringResource(R.string.build_submitted_ok))
                }
            },
            dismissButton = {
                AppTextButton(onClick = { showBuildSubmittedDialog = false }) {
                    Text(stringResource(R.string.close))
                }
            }
        )
    }

    if (showConfirmDialog && state.buildOverlay != null) {
        AppDialog(
            onDismissRequest = { showConfirmDialog = false },
            icon = { Icon(Icons.Default.Build, null) },
            title = { Text(stringResource(R.string.build_confirm_submit)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${state.buildRepositoryLabel} · ${state.buildOverlay?.workflow(config.buildTarget)}")
                    InputReview(form?.review ?: config.toInputMap().filterValues { it.isNotBlank() }.map { (key, value) ->
                        com.abk.kernel.data.model.ReviewItem(com.abk.kernel.data.model.readableKey(key),
                            if (key == "kpm_password") "••••••" else value, value.toBooleanStrictOrNull())
                    })
                    if (isCustomSourceBuild) {
                        if (config.sourceAccessMode == SOURCE_ACCESS_GITHUB_PRIVATE) {
                            HorizontalDivider(Modifier.padding(vertical = 6.dp))
                            Text(stringResource(R.string.build_source_private_credential_title), fontWeight = FontWeight.SemiBold)
                            Text(
                                stringResource(
                                    if (state.customSourceSecretConfigured) {
                                        R.string.build_source_secret_reuse_desc
                                    } else {
                                        R.string.build_source_secret_required_desc
                                    }
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedTextField(
                                colors = appFieldColors(),
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                                value = customSourcePat,
                                onValueChange = { customSourcePat = it; useDeviceFlowSourceToken = false },
                                label = { Text(stringResource(R.string.build_source_pat)) },
                                placeholder = { Text("github_pat_...") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            AppTextButton(onClick = { sourceCredentialAdvanced = !sourceCredentialAdvanced }) {
                                Icon(Icons.Default.AdminPanelSettings, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.build_source_credential_advanced))
                            }
                            AnimatedVisibility(sourceCredentialAdvanced) {
                                Column {
                                    SwitchRow(
                                        stringResource(R.string.build_source_use_device_token),
                                        useDeviceFlowSourceToken
                                    ) {
                                        useDeviceFlowSourceToken = it
                                        if (it) customSourcePat = ""
                                    }
                                    Text(
                                        stringResource(R.string.build_source_device_token_risk),
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                    }
                    if (activeBuild || activeQueueCount > 0) {
                        Text(
                            text = stringResource(R.string.build_active_queue_notice),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                AppButton(
                    onClick = {
                        if (isCustomSourceBuild &&
                            config.sourceAccessMode == SOURCE_ACCESS_GITHUB_PRIVATE &&
                            useDeviceFlowSourceToken
                        ) {
                            showDeviceTokenRiskDialog = true
                        } else {
                            showConfirmDialog = false
                            vm.dispatchBuild(config, customSourcePat = customSourcePat)
                            customSourcePat = ""
                            showBuildSubmittedDialog = true
                        }
                    },
                    enabled = !isCustomSourceBuild ||
                        config.sourceAccessMode != SOURCE_ACCESS_GITHUB_PRIVATE ||
                        state.customSourceSecretConfigured ||
                        customSourcePat.isNotBlank() ||
                        useDeviceFlowSourceToken
                ) { Text(stringResource(R.string.confirm)) }
            },
            dismissButton = {
                AppTextButton(onClick = { showConfirmDialog = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }

    if (showDeviceTokenRiskDialog) {
        AppDialog(
            onDismissRequest = { showDeviceTokenRiskDialog = false },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text(stringResource(R.string.build_source_device_token_confirm_title)) },
            text = { Text(stringResource(R.string.build_source_device_token_confirm_desc)) },
            confirmButton = {
                AppButton(
                    onClick = {
                        showDeviceTokenRiskDialog = false
                        showConfirmDialog = false
                        vm.dispatchBuild(config, useDeviceFlowToken = true)
                        showBuildSubmittedDialog = true
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text(stringResource(R.string.confirm)) }
            },
            dismissButton = {
                AppTextButton(onClick = { showDeviceTokenRiskDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (showSavePlanDialog) {
        SaveBuildPlanDialog(
            name = savePlanName,
            onNameChange = { savePlanName = it },
            onDismiss = { showSavePlanDialog = false },
            onConfirm = {
                vm.saveCurrentBuildPlan(savePlanName)
                showSavePlanDialog = false
                Toast.makeText(context, context.getString(R.string.build_plan_saved), Toast.LENGTH_SHORT).show()
            }
        )
    }

    if (showImportPlanDialog) {
        ImportBuildPlanDialog(
            code = importPlanCode,
            preview = importPlanPreview,
            error = importPlanError,
            onCodeChange = {
                importPlanCode = it
                importPlanPreview = null
                importPlanError = null
            },
            onParse = {
                runCatching { vm.parseBuildPlanCode(importPlanCode, config) }
                    .onSuccess {
                        importPlanPreview = it
                        importPlanError = null
                    }
                    .onFailure {
                        importPlanPreview = null
                        importPlanError = it.message ?: context.getString(R.string.build_plan_parse_failed)
                    }
            },
            onApply = { preview ->
                vm.importBuildPlanToCurrentConfig(preview)
                showImportPlanDialog = false
                Toast.makeText(context, context.getString(R.string.build_plan_applied), Toast.LENGTH_SHORT).show()
            },
            onSave = { preview ->
                vm.importBuildPlanToLibrary(preview)
                showImportPlanDialog = false
                Toast.makeText(context, context.getString(R.string.build_plan_saved_library), Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showImportPlanDialog = false }
        )
    }

    if (showKernelOptionImportDialog) {
        ImportCustomKernelOptionsDialog(
            text = kernelOptionImportText,
            summary = kernelOptionImportSummary,
            error = kernelOptionImportError,
            onTextChange = {
                kernelOptionImportText = it
                kernelOptionImportSummary = null
                kernelOptionImportError = null
            },
            onPickFile = { kernelOptionFilePicker.launch(arrayOf("text/*", "*/*")) },
            onImport = {
                runCatching { vm.importCustomKernelOptions(kernelOptionImportText) }
                    .onSuccess { result ->
                        kernelOptionImportSummary = formatCustomKernelImportSummary(context, result)
                        kernelOptionImportError = null
                    }
                    .onFailure {
                        kernelOptionImportError = it.message ?: context.getString(R.string.build_kernel_option_import_failed)
                    }
            },
            onDismiss = { showKernelOptionImportDialog = false }
        )
    }

    if (showKernelOptionEditorDialog) {
        EditCustomKernelOptionDialog(
            option = editingKernelOption,
            isEditing = editingKernelOptionIndex != null,
            onOptionChange = { editingKernelOption = it },
            onDismiss = {
                showKernelOptionEditorDialog = false
                editingKernelOptionIndex = null
                editingKernelOption = CustomKernelOption()
            },
            onConfirm = {
                runCatching { vm.upsertCustomKernelOption(editingKernelOption, editingKernelOptionIndex) }
                    .onSuccess {
                        showKernelOptionEditorDialog = false
                        editingKernelOptionIndex = null
                        editingKernelOption = CustomKernelOption()
                    }
                    .onFailure {
                        Toast.makeText(context, it.message ?: context.getString(R.string.build_kernel_option_save_failed), Toast.LENGTH_SHORT).show()
                    }
            }
        )
    }

    if (showClearKernelOptionsDialog) {
        ClearCustomKernelOptionsDialog(
            totalCount = config.customKernelOptions.size,
            filteredCount = filteredKernelOptions.size,
            canToggleClearAll = canToggleKernelOptionClearAll,
            clearAll = clearAllKernelOptions,
            onClearAllChange = { clearAllKernelOptions = it },
            onDismiss = {
                showClearKernelOptionsDialog = false
                clearAllKernelOptions = false
            },
            onConfirm = {
                if (clearAllKernelOptionsTarget) {
                    vm.clearCustomKernelOptions()
                } else {
                    vm.removeCustomKernelOptions(filteredKernelOptionIndices)
                }
                showClearKernelOptionsDialog = false
                clearAllKernelOptions = false
            }
        )
    }

    sharePlanTarget?.let { plan ->
        ShareBuildPlanScopeDialog(
            plan = plan,
            onDismiss = { sharePlanTarget = null },
            onShare = { scope ->
                if (scope == BuildPlanShareScope.FULL &&
                    plan.config.buildTarget == BUILD_TARGET_CUSTOM_SOURCE &&
                    plan.config.sourceAccessMode == SOURCE_ACCESS_GITHUB_PRIVATE
                ) {
                    pendingPrivatePlanShare = plan to scope
                    sharePlanTarget = null
                } else {
                    copyTextToClipboard(
                        context = context,
                        label = context.getString(R.string.build_plan_clipboard_label),
                        text = vm.shareBuildPlanCode(plan.config, plan.name, scope)
                    )
                    sharePlanTarget = null
                    Toast.makeText(context, context.getString(R.string.build_plan_code_copied), Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    pendingPrivatePlanShare?.let { (plan, scope) ->
        AppDialog(
            onDismissRequest = { pendingPrivatePlanShare = null },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text(stringResource(R.string.build_source_private_plan_share_title)) },
            text = { Text(stringResource(R.string.build_source_private_plan_share_desc, plan.config.sourceUrl)) },
            confirmButton = {
                AppTextButton(onClick = {
                    copyTextToClipboard(
                        context = context,
                        label = context.getString(R.string.build_plan_clipboard_label),
                        text = vm.shareBuildPlanCode(plan.config, plan.name, scope)
                    )
                    pendingPrivatePlanShare = null
                    Toast.makeText(context, context.getString(R.string.build_plan_code_copied), Toast.LENGTH_SHORT).show()
                }) { Text(stringResource(R.string.confirm)) }
            },
            dismissButton = {
                AppTextButton(onClick = { pendingPrivatePlanShare = null }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    renamePlanTarget?.let { plan ->
        RenameBuildPlanDialog(
            name = renamePlanName,
            onNameChange = { renamePlanName = it },
            onDismiss = { renamePlanTarget = null },
            onConfirm = {
                vm.renameBuildPlan(plan.id, renamePlanName)
                renamePlanTarget = null
                Toast.makeText(context, context.getString(R.string.build_plan_renamed), Toast.LENGTH_SHORT).show()
            }
        )
    }

    deletePlanTarget?.let { plan ->
        DeleteBuildPlanDialog(
            plan = plan,
            onDismiss = { deletePlanTarget = null },
            onConfirm = {
                vm.deleteBuildPlan(plan.id)
                deletePlanTarget = null
                Toast.makeText(context, context.getString(R.string.build_plan_deleted), Toast.LENGTH_SHORT).show()
            }
        )
    }

    state.workflowEnablementPrompt?.let { prompt ->
        AppDialog(
            onDismissRequest = { vm.dismissWorkflowEnablementPrompt() },
            icon = { Icon(Icons.Default.OpenInBrowser, null) },
            title = { Text(stringResource(R.string.build_workflow_required)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.build_workflow_required_desc_1))
                    Text(stringResource(R.string.build_workflow_required_desc_2))
                    Text(stringResource(R.string.build_workflow_required_desc_3))
                    Text(
                        text = stringResource(R.string.build_workflow_check_result, prompt.message),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                AppButton(
                    onClick = {
                        runCatching { uriHandler.openUri(prompt.actionUrl) }
                        vm.dismissWorkflowEnablementPrompt()
                    }
                ) {
                    Icon(Icons.Default.OpenInBrowser, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.build_open_actions_page))
                }
            },
            dismissButton = {
                AppTextButton(onClick = { vm.dismissWorkflowEnablementPrompt() }) {
                    Text(stringResource(R.string.build_handle_later))
                }
            }
        )
    }

    val overlay = state.buildOverlay
    val selectedRepository = state.forkRepo
    if (!state.isLoggedIn || selectedRepository == null || overlay == null) {
        val needsLogin = !state.isLoggedIn
        BlurScreenScaffold(
            blurConfig = state.blurConfig,
            containerColor = appPageBackgroundColor(uiSurfaceColor(MaterialTheme.colorScheme.surface)),
            topBar = {
                AppTopBar(
                    title = stringResource(R.string.build_title),
                    scrollBehavior = scrollBehavior,
                    enableBlur = state.blurEnabled
                )
            }
        ) { topBarHeight ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = AbkScreenHorizontalPadding)
                    .nestedScroll(scrollBehavior.nestedScrollConnection)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Spacer(Modifier.height(topBarHeight))
                if (!needsLogin) {
                    if (state.repositoryLoading) {
                        AppSpinner(Modifier.size(24.dp))
                        return@Column
                    }
                    BuildRepositorySwitch(state, vm)
                    if (state.repositoryError != null || state.forkRepo != null) {
                        AppOutlinedButton(onClick = {
                            val retry = state.attemptedRepository
                            if (retry != null) vm.selectBuildRepository(retry, state.attemptedBranch.orEmpty())
                            else vm.checkFork()
                        }) {
                            Text(stringResource(R.string.repository_reload))
                        }
                        return@Column
                    }
                }
                AppHeroCard(
                    title = stringResource(
                        if (needsLogin) {
                            R.string.build_login_required_title
                        } else {
                            R.string.build_fork_required_title
                        }
                    ),
                    subtitle = stringResource(
                        if (needsLogin) {
                            R.string.build_login_required_desc
                        } else {
                            R.string.build_fork_required_desc
                        }
                    ),
                    icon = if (needsLogin) Icons.Default.Code else Icons.Default.FolderOpen,
                    badge = {
                        AppStatusChip(
                            label = stringResource(
                                if (needsLogin) {
                                    R.string.github_auth_required
                                } else {
                                    R.string.fork_create_badge
                                }
                            ),
                            icon = if (needsLogin) Icons.Default.VerifiedUser else Icons.Default.CallSplit,
                            color = if (needsLogin) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                        )
                    }
                )
                AppButton(
                    onClick = vm::openBuildOobe,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                ) {
                    Icon(
                        if (needsLogin) Icons.Default.Code else Icons.Default.FolderOpen,
                        contentDescription = null
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(
                            if (needsLogin) {
                                R.string.login_github
                            } else {
                                R.string.oobe_continue_setup
                            }
                        )
                    )
                }
            }
        }
        return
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
                    title = stringResource(R.string.build_title),
                    enableBlur = state.blurEnabled
                )
            }
        ) { topBarHeight ->
            val unsupported = stringResource(R.string.repository_overlay_required)
            BuildWizard(
                stages = form?.pages?.map { it.stage } ?: overlay.stagesFor(isOnePlusBuild),
                fieldErrors = form?.errors.orEmpty(),
                origin = state.workspaceOrigin,
                repositoryId = definition?.scope(repository) ?: repository,
                modifier = Modifier.fillMaxSize().padding(top = topBarHeight, bottom = childPageBottomInset),
                canGoBack = !childPageVisible,
                busy = state.customSourceSecretOperationInFlight || state.repositoryLoading,
                validate = { KernelSupport.validateCustomSource(config) },
                targetSupported = overlay.workflow(config.buildTarget) != null,
                unsupportedMessage = unsupported,
                review = {
                    val error = when {
                        !state.canSubmitBuild -> R.string.repository_read_only
                        !state.ownsBuildRepository && isCustomSourceBuild &&
                            config.sourceAccessMode == SOURCE_ACCESS_GITHUB_PRIVATE -> R.string.repository_private_owner
                        else -> null
                    }
                    if (error != null) Toast.makeText(context, error, Toast.LENGTH_LONG).show()
                    else showConfirmDialog = true
                }
            ) { index ->
                val stage = LocalWizardStage.current
                if (stage?.id == (form?.pages?.first()?.stage?.id ?: "target")) {
                    Text(repository, style = MaterialTheme.typography.titleMedium)
                    BuildRepositorySwitch(state, vm)
                }
                val nativeControl: @Composable (String) -> Unit = { step ->
                if (step == "target" || step == "plan_tools") {
                    if (step == "target") BuildTargetSelector(
                        targets = overlay.workflows.keys.toList(),
                        selected = config.buildTarget,
                        onSelect = { target ->
                            vm.updateBuildConfig(config.selectOverlayTarget(target))
                        }
                    )

                    BuildPlanToolsCard(
                        plansCount = state.buildPlans.size,
                        pendingQueueCount = pendingQueueCount,
                        activeQueueCount = activeQueueCount,
                        expanded = planToolsExpanded,
                        currentSummary = buildPlanSummary(config),
                        onExpandedChange = { planToolsExpanded = it },
                        onSave = {
                            savePlanName = suggestedPlanName
                            showSavePlanDialog = true
                        },
                        onLibrary = ::openPlanLibraryPage,
                        onQueue = ::openBuildQueuePage,
                        onShare = {
                            sharePlanTarget = BuildPlan(name = suggestedPlanName, config = config)
                        },
                        onImport = {
                            importPlanCode = ""
                            importPlanPreview = null
                            importPlanError = null
                            showImportPlanDialog = true
                        }
                    )

                    AnimatedVisibility(
                        visible = state.buildStatus != BuildStatus.IDLE,
                        enter = fadeIn() + slideInVertically { -it / 3 } + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        val kernelActiveRuns = remember(state.activeBuildRuns) {
                            state.activeBuildRuns.filter { it.isKernelBuild() }
                        }
                        val managerActiveRuns = remember(state.activeBuildRuns) {
                            state.activeBuildRuns.filter { it.isManagerBuild() }
                        }
                        val kernelRunningChips = remember(kernelActiveRuns, state.buildQueue) {
                            buildRunChipsForStatus(kernelActiveRuns, state.buildQueue, running = true)
                        }
                        val kernelQueuedChips = remember(kernelActiveRuns, state.buildQueue) {
                            buildRunChipsForStatus(kernelActiveRuns, state.buildQueue, running = false)
                        }
                        val managerRunningChips = remember(managerActiveRuns, state.buildQueue) {
                            buildRunChipsForStatus(managerActiveRuns, state.buildQueue, running = true)
                        }
                        val managerQueuedChips = remember(managerActiveRuns, state.buildQueue) {
                            buildRunChipsForStatus(managerActiveRuns, state.buildQueue, running = false)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            BuildKindProgressBlock(
                                title = stringResource(R.string.status_build),
                                status = state.kernelBuildStatus,
                                progress = state.kernelBuildProgress,
                                currentRun = state.kernelCurrentRun,
                                activeRunCount = state.kernelActiveBuildRuns.size,
                                cancellingRunIds = state.cancellingWorkflowRunIds,
                                runningChips = kernelRunningChips,
                                queuedChips = kernelQueuedChips,
                                onCancel = vm::cancelWorkflowRun,
                            )
                            if (state.managerBuildStatus != BuildStatus.IDLE || state.managerCurrentRun != null) {
                                BuildKindProgressBlock(
                                    title = stringResource(R.string.status_manager_build),
                                    status = state.managerBuildStatus,
                                    progress = state.managerBuildProgress,
                                    currentRun = state.managerCurrentRun,
                                    activeRunCount = state.managerActiveBuildRuns.size,
                                    cancellingRunIds = state.cancellingWorkflowRunIds,
                                    runningChips = managerRunningChips,
                                    queuedChips = managerQueuedChips,
                                    onCancel = vm::cancelWorkflowRun,
                                )
                            }
                        }
                    }
                } else if (step in setOf("version", "source_editor", "device_picker", "gki_versions")) {
                    WizardPanel {
                        if (step == "source_editor" || (step == "version" && isCustomSourceBuild)) {
                            OutlinedTextField(
                                colors = appFieldColors(),
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                                value = config.sourceUrl,
                                onValueChange = { vm.updateBuildConfig(config.copy(sourceUrl = it)) },
                                label = { Text(stringResource(R.string.build_source_repo_url)) },
                                placeholder = { Text("https://github.com/LineageOS/android_kernel_xxx.git") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                            var sourceRefFocused by remember { mutableStateOf(false) }
                            OutlinedTextField(
                                colors = appFieldColors(),
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                                value = config.sourceRef,
                                onValueChange = { vm.updateBuildConfig(config.copy(sourceRef = it)) },
                                label = { Text(stringResource(R.string.build_source_ref)) },
                                placeholder = { Text("lineage-23.2 或 40 位 commit SHA") },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onFocusChanged { focusState ->
                                        val wasFocused = sourceRefFocused
                                        sourceRefFocused = focusState.isFocused
                                        // 失焦时自动从源码 Makefile 检测内核版本
                                        if (wasFocused && !focusState.isFocused) {
                                            vm.detectCustomSourceVersion()
                                        }
                                    },
                                singleLine = true
                            )
                            val publicSourceLabel = stringResource(R.string.build_source_public)
                            val privateSourceLabel = stringResource(R.string.build_source_private)
                            WizardPicker(
                                label = stringResource(R.string.build_source_access),
                                value = config.sourceAccessMode,
                                options = listOf(SOURCE_ACCESS_PUBLIC, SOURCE_ACCESS_GITHUB_PRIVATE),
                                optionLabel = { mode ->
                                    if (mode == SOURCE_ACCESS_GITHUB_PRIVATE) {
                                        privateSourceLabel
                                    } else {
                                        publicSourceLabel
                                    }
                                },
                                onSelect = { vm.updateBuildConfig(config.copy(sourceAccessMode = it)) }
                            )
                            OutlinedTextField(
                                colors = appFieldColors(),
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                                value = config.sourceKernelVersionOverride,
                                onValueChange = {
                                    vm.updateBuildConfig(config.copy(sourceKernelVersionOverride = it))
                                },
                                label = { Text(stringResource(R.string.build_source_kernel_version)) },
                                placeholder = { Text("5.10.177") },
                                supportingText = {
                                    when {
                                        state.customSourceDetecting ->
                                            Text(stringResource(R.string.build_source_detecting))
                                        state.customSourceDetectError != null ->
                                            Text(
                                                state.customSourceDetectError!!,
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        else ->
                                            Text(stringResource(R.string.build_source_kernel_version_hint))
                                    }
                                },
                                trailingIcon = if (state.customSourceDetecting) {
                                    {
                                        AppSpinner(
                                            modifier = Modifier.size(20.dp),
                                            strokeWidth = 2.dp
                                        )
                                    }
                                } else {
                                    null
                                },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                            OutlinedTextField(
                                colors = appFieldColors(),
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                                value = config.osPatchLevel,
                                onValueChange = { vm.updateBuildConfig(config.copy(osPatchLevel = it)) },
                                label = { Text(stringResource(R.string.build_source_patch_month)) },
                                placeholder = { Text(stringResource(R.string.build_source_patch_month_placeholder)) },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                            OutlinedTextField(
                                colors = appFieldColors(),
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                                value = config.sourceDeviceLabel,
                                onValueChange = { vm.updateBuildConfig(config.copy(sourceDeviceLabel = it)) },
                                label = { Text(stringResource(R.string.build_source_device_label)) },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                            AppListItem(
                                title = stringResource(R.string.build_source_defconfigs),
                                subtitle = config.sourceDefconfigs.joinToString(" -> ")
                                    .ifBlank { stringResource(R.string.build_source_defconfig_base_hint) },
                                leadingIcon = Icons.Default.Tune,
                                trailingContent = {
                                    Icon(
                                        Icons.Default.ChevronRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                onClick = ::openDefconfigEditorPage
                            )
                            if (config.sourceAccessMode == SOURCE_ACCESS_GITHUB_PRIVATE) {
                                Text(
                                    text = stringResource(
                                        if (state.customSourceSecretConfigured) {
                                            R.string.build_source_secret_exists
                                        } else {
                                            R.string.build_source_secret_missing
                                        }
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        } else if (step == "device_picker" || (step == "version" && isOnePlusBuild)) {
                            WizardPicker(
                                label = stringResource(R.string.build_oneplus_device_manifest),
                                value = config.onePlusDeviceManifest,
                                options = KernelSupport.onePlusDeviceManifestOptions,
                                optionLabel = KernelSupport::onePlusDeviceLabel,
                                onSelect = { manifest ->
                                    val profile = KernelSupport.onePlusDeviceProfile(manifest)
                                    vm.updateBuildConfig(
                                        KernelSupport.normalize(
                                            config.copy(
                                                onePlusDeviceManifest = manifest,
                                                onePlusCpu = profile?.cpu ?: config.onePlusCpu,
                                                androidVersion = profile?.androidVersion ?: config.androidVersion,
                                                kernelVersion = profile?.kernelVersion ?: config.kernelVersion
                                            )
                                        )
                                    )
                                }
                            )
                            Text(
                                text = stringResource(R.string.build_oneplus_profile_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            ReadOnlyField(
                                label = stringResource(R.string.build_oneplus_cpu),
                                value = config.onePlusCpu
                            )
                            ReadOnlyField(
                                label = stringResource(R.string.build_android_version),
                                value = config.androidVersion
                            )
                            ReadOnlyField(
                                label = stringResource(R.string.build_kernel_version),
                                value = config.kernelVersion
                            )
                        } else {
                            GkiVersionFields(config, recommended, vm::updateBuildConfig)
                        }
                    }
                } else if (step == "root") {
                    WizardRoot(config, vm::updateBuildConfig, state.workspaceRules.roots)
                } else if (step == "features") {
                    WizardFeatures(config, vm::updateBuildConfig)
                } else {
                    overlay.stages.first { it.id == "extras" }.sections.forEach { section ->
                        key(section) {
                            when (section) {
                                "summary" -> WizardSummary(config)
                                "kernel_options" -> WizardDisclosure(stringResource(R.string.build_kernel_options_title),
                                    buildCustomKernelOptionSummaryText(kernelOptionSummary), ::openKernelOptionsPage)
                                "modules" -> moduleEntry()
                                "stamp" -> WizardStamp(config, vm::updateBuildConfig)
                            }
                        }
                    }
                }
                }
                if (form == null || definition == null) {
                    nativeControl(BuildStage.ids[index])
                } else {
                    val page = form.pages.first { it.stage.id == stage?.id }
                    CompositionLocalProvider(LocalExpandGraph provides expandGraph, LocalGraphContext provides graphContext, LocalOverlayEvent provides eventHandler, LocalRouteSummaries provides summaries) {
                        OverlayControls(page.nodes, form, config, { id, value ->
                            vm.updateBuildConfig(config.updateOverlayField(form, definition.scope(repository), id, value))
                        }) { type ->
                            when (type) {
                                "plan_tools", "source_editor", "device_picker", "gki_versions" -> nativeControl(type)
                                "target_picker" -> nativeControl("target")
                                "kernel_picker", "source_picker" -> nativeControl("version")
                                "root_picker", "features" -> CompositionLocalProvider(LocalOverlayStrings provides definition.strings) {
                                    nativeControl(if (type == "root_picker") "root" else "features")
                                }
                                "module_picker" -> if (definition.schema == 4) moduleContent("module_picker") else moduleEntry()
                                "module_tree", "module_inactive" -> moduleContent(type)
                                "stamp" -> WizardStamp(config, vm::updateBuildConfig)
                                "summary" -> InputReview(form.review)
                                "kernel_options" -> WizardDisclosure(stringResource(R.string.build_kernel_options_title),
                                    buildCustomKernelOptionSummaryText(kernelOptionSummary), ::openKernelOptionsPage)
                            }
                        }
                    }
                }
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
            visible = { it },
            enter = childPageOverlayEnterTransition(state.predictiveBackEnabled, motionScheme),
            exit = childPageOverlayExitTransition(state.predictiveBackEnabled, motionScheme),
            modifier = childPageModifier
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(childPageBack.backTransformModifier())
            ) {
                BuildPlanPageBackground(
                    backgroundUri = state.customBackgroundUri,
                    backgroundImageEnabled = state.backgroundImageEnabled
                )
                BlurScreenScaffold(
                    blurConfig = state.blurConfig,
                    containerColor = Color.Transparent,
                    topBar = {
                        AppTopBar(
                            title = when {
                                graphTitle != null -> graphTitle.orEmpty()
                                showBuildQueuePage -> stringResource(R.string.build_queue_title)
                                route != null -> route.stage.title.orEmpty()
                                showModulesPage -> stringResource(R.string.build_modules_page)
                                showKernelOptionsPage -> stringResource(R.string.build_kernel_options_title)
                                showDefconfigEditorPage -> stringResource(R.string.build_source_defconfigs)
                                else -> stringResource(R.string.build_plan_library)
                            },
                            navigationIcon = {
                                AppIconButton(onClick = childPageBack::requestDismiss) {
                                    Icon(Icons.Default.ArrowBack, contentDescription = stringResource(R.string.build_back_to_config))
                                }
                            },
                            enableBlur = state.blurEnabled,
                            actions = {
                                if (graphTitle != null) {
                                    AppIconButton(onClick = { graphReset++ }) {
                                        Icon(Icons.Default.CenterFocusStrong, stringResource(R.string.graph_center))
                                    }
                                } else if (showKernelOptionsPage || kernelRoute) {
                                    Box {
                                        AppIconButton(onClick = { showKernelOptionActionMenu = true }) {
                                            Icon(
                                                Icons.Default.Add,
                                                contentDescription = stringResource(R.string.build_kernel_option_menu)
                                            )
                                        }
                                        DropdownMenu(
                                            shape = MaterialTheme.shapes.medium,
                                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                            expanded = showKernelOptionActionMenu,
                                            onDismissRequest = { showKernelOptionActionMenu = false }
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.build_kernel_option_add)) },
                                                onClick = {
                                                    showKernelOptionActionMenu = false
                                                    showKernelOptionEditorDialog = true
                                                    editingKernelOptionIndex = null
                                                    editingKernelOption = CustomKernelOption()
                                                },
                                                leadingIcon = { Icon(Icons.Default.Add, null) }
                                            )
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.build_import)) },
                                                onClick = {
                                                    showKernelOptionActionMenu = false
                                                    showKernelOptionImportDialog = true
                                                    kernelOptionImportError = null
                                                    kernelOptionImportSummary = null
                                                },
                                                leadingIcon = { Icon(Icons.Default.Download, null) }
                                            )
                                        }
                                    }
                                    AppIconButton(
                                        onClick = {
                                            clearAllKernelOptions = false
                                            showClearKernelOptionsDialog = true
                                        },
                                        enabled = config.customKernelOptions.isNotEmpty()
                                    ) {
                                        Icon(
                                            Icons.Default.DeleteSweep,
                                            contentDescription = stringResource(R.string.build_kernel_option_clear)
                                        )
                                    }
                                }
                            }
                        )
                    }
                ) { topBarHeight ->
                    val graphMotion = rememberSectionMotion(graphTitle != null, graphTitle != null)
                    if (graphTitle != null && form != null) {
                        Box(Modifier.fillMaxSize().then(graphMotion)
                            .padding(top = topBarHeight, bottom = childPageBottomInset + 12.dp)) {
                            CompositionLocalProvider(LocalGraphContext provides graphContext) {
                                ModuleGraphView(config, form, true, graphReset, fullscreen = true)
                            }
                        }
                    } else if (showBuildQueuePage) {
                        BuildQueuePage(
                            topBarHeight = topBarHeight,
                            queue = state.buildQueue,
                            cancellingRunIds = state.cancellingWorkflowRunIds,
                            onApply = {
                                vm.updateBuildConfig(it.config)
                                childPageBack.requestDismiss()
                                Toast.makeText(context, context.getString(R.string.build_queue_applied), Toast.LENGTH_SHORT).show()
                            },
                            onRemove = { vm.removeBuildQueueItem(it.id) },
                            onRetry = { vm.retryBuildQueueItem(it.id) },
                            onCancelRun = { runId -> vm.cancelWorkflowRun(runId) },
                            onClearCompleted = vm::clearCompletedBuildQueueItems,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else if (showModulesPage || (route != null && !kernelRoute)) {
                        val motion = rememberSectionMotion(routeStack, routeStack.size > 1)
                        routeState.SaveableStateProvider("$repository/${definition?.revision}/${route?.stage?.id}") {
                            Column(
                                Modifier.fillMaxSize().then(graphMotion).then(motion).verticalScroll(rememberScrollState())
                                    .padding(top = topBarHeight + 12.dp, bottom = childPageBottomInset + 24.dp)
                                    .padding(horizontal = 16.dp),
                                verticalArrangement = Arrangement.spacedBy((route?.stage?.spacing ?: 16).dp)
                            ) {
                                if (route != null && definition != null && form != null) {
                                    CompositionLocalProvider(LocalExpandGraph provides expandGraph, LocalGraphContext provides graphContext, LocalOverlayEvent provides eventHandler, LocalRouteSummaries provides summaries) {
                                        OverlayControls(route.nodes, form, config, { id, value ->
                                            vm.updateBuildConfig(config.updateOverlayField(form, definition.scope(repository), id, value))
                                        }) { type ->
                                            when (type) {
                                                "module_tree", "module_picker", "module_inactive" -> moduleContent(type)
                                                "summary" -> InputReview(form.review)
                                            }
                                        }
                                    }
                                } else {
                                    moduleContent("module_tree")
                                    moduleContent("module_picker")
                                    moduleContent("module_inactive")
                                }
                            }
                        }
                    } else if (showKernelOptionsPage || kernelRoute) {
                        BuildKernelOptionsPage(
                            topBarHeight = topBarHeight,
                            options = filteredKernelOptions,
                            summary = kernelOptionSummary,
                            searchQuery = kernelOptionSearchQuery,
                            onSearchQueryChange = { kernelOptionSearchQuery = it },
                            onEditOption = { index, option ->
                                showKernelOptionEditorDialog = true
                                editingKernelOptionIndex = index
                                editingKernelOption = option
                            },
                            onDeleteOption = vm::removeCustomKernelOption,
                            bottomPadding = outerPadding.calculateBottomPadding()
                        )
                    } else if (showDefconfigEditorPage) {
                        BuildDefconfigEditorPage(
                            topBarHeight = topBarHeight,
                            values = config.sourceDefconfigs,
                            onValuesChange = { vm.updateBuildConfig(config.copy(sourceDefconfigs = it)) },
                            bottomPadding = outerPadding.calculateBottomPadding(),
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        BuildPlanLibraryPage(
                            topBarHeight = topBarHeight,
                            plans = state.buildPlans,
                            onApply = {
                                vm.applyBuildPlan(it)
                                childPageBack.requestDismiss()
                                Toast.makeText(context, context.getString(R.string.build_plan_applied_edit), Toast.LENGTH_SHORT).show()
                            },
                            onShare = { sharePlanTarget = it },
                            onRename = {
                                renamePlanTarget = it
                                renamePlanName = it.name
                            },
                            onDelete = { deletePlanTarget = it },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BuildPlanPageBackground(
    backgroundUri: String?,
    backgroundImageEnabled: Boolean
) {
    AppPageBackground(
        backgroundUri = backgroundUri,
        backgroundImageEnabled = backgroundImageEnabled
    )
}

@Composable
internal fun BuildPlanToolsCard(
    plansCount: Int,
    pendingQueueCount: Int,
    activeQueueCount: Int,
    expanded: Boolean,
    currentSummary: String,
    onExpandedChange: (Boolean) -> Unit,
    onSave: () -> Unit,
    onLibrary: () -> Unit,
    onQueue: () -> Unit,
    onShare: () -> Unit,
    onImport: () -> Unit
) {
    Column {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { onExpandedChange(!expanded) }
            .padding(horizontal = 6.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Default.FolderOpen, null, Modifier.size(20.dp))
            Text(stringResource(R.string.build_plan_tools_title), Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall)
            Icon(if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                stringResource(if (expanded) R.string.build_collapse_plan_tools else R.string.build_expand_plan_tools))
        }
        Column {
            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(currentSummary, style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppOutlinedButton(
                            onClick = onSave,
                            modifier = Modifier.weight(1f).height(44.dp)
                        ) {
                            Icon(Icons.Default.Add, null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.build_save))
                        }
                        AppOutlinedButton(
                            onClick = onLibrary,
                            modifier = Modifier.weight(1f).height(44.dp)
                        ) {
                            Icon(Icons.Default.FolderOpen, null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.build_library))
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppOutlinedButton(
                            onClick = onQueue,
                            modifier = Modifier.weight(1f).height(44.dp)
                        ) {
                            Icon(Icons.Default.Queue, null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.build_queue_short))
                        }
                        AppButton(
                            onClick = onShare,
                            modifier = Modifier.weight(1f).height(44.dp)
                        ) {
                            Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.build_share))
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppOutlinedButton(
                            onClick = onImport,
                            modifier = Modifier.fillMaxWidth().height(44.dp)
                        ) {
                            Icon(Icons.Default.Download, null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.build_import))
                        }
                    }
                    Text(
                        text = buildString {
                            append(
                                if (plansCount > 0) {
                                    stringResource(R.string.build_saved_plans_count, plansCount)
                                } else {
                                    stringResource(R.string.build_no_saved_plans)
                                }
                            )
                            append(" · ")
                            append(
                                if (activeQueueCount > 0) {
                                    stringResource(R.string.build_queue_summary, activeQueueCount, pendingQueueCount)
                                } else {
                                    stringResource(R.string.build_queue_empty)
                                }
                            )
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun SaveBuildPlanDialog(
    name: String,
    onNameChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AppDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Add, null) },
        title = { Text(stringResource(R.string.build_save_plan)) },
        text = {
            OutlinedTextField(
                colors = appFieldColors(),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                value = name,
                onValueChange = onNameChange,
                label = { Text(stringResource(R.string.build_plan_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            AppButton(onClick = onConfirm) {
                Text(stringResource(R.string.build_save))
            }
        },
        dismissButton = {
            AppTextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
private fun ImportBuildPlanDialog(
    code: String,
    preview: BuildPlanImportPreview?,
    error: String?,
    onCodeChange: (String) -> Unit,
    onParse: () -> Unit,
    onApply: (BuildPlanImportPreview) -> Unit,
    onSave: (BuildPlanImportPreview) -> Unit,
    onDismiss: () -> Unit
) {
    AppDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Download, null) },
        title = { Text(stringResource(R.string.build_import_plan)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    colors = appFieldColors(),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                    value = code,
                    onValueChange = onCodeChange,
                    label = { Text(stringResource(R.string.build_abkp2_code)) },
                    placeholder = { Text(stringResource(R.string.build_abkp2_placeholder)) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 5
                )
                error?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                preview?.let {
                    AppListItem(
                        title = it.plan.name,
                        subtitle = "${buildPlanScopeLabel(it.scope)}\n${buildPlanSummary(it.plan.config)}",
                        leadingIcon = Icons.Default.CheckCircle,
                        selected = true
                    )
                }
            }
        },
        confirmButton = {
            if (preview == null) {
                AppButton(
                    onClick = onParse,
                    enabled = code.isNotBlank()
                ) {
                    Text(stringResource(R.string.build_parse))
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppTextButton(onClick = { onSave(preview) }) {
                        Text(stringResource(R.string.build_save))
                    }
                    AppButton(onClick = { onApply(preview) }) {
                        Text(stringResource(R.string.build_apply))
                    }
                }
            }
        },
        dismissButton = {
            AppTextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
private fun ShareBuildPlanScopeDialog(
    plan: BuildPlan,
    onDismiss: () -> Unit,
    onShare: (BuildPlanShareScope) -> Unit
) {
    AppDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Share, null) },
        title = { Text(stringResource(R.string.build_share_plan)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AppListItem(
                    title = plan.name.ifBlank { stringResource(R.string.build_current_plan) },
                    subtitle = buildPlanSummary(plan.config),
                    leadingIcon = Icons.Default.FolderOpen
                )
                Text(
                    text = stringResource(R.string.build_share_plan_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            AppButton(onClick = { onShare(BuildPlanShareScope.FULL) }) {
                Text(stringResource(R.string.build_full_plan))
            }
        },
        dismissButton = {
            AppTextButton(onClick = { onShare(BuildPlanShareScope.FEATURES_ONLY) }) {
                Text(stringResource(R.string.build_features_only))
            }
        }
    )
}

@Composable
private fun BuildPlanLibraryPage(
    topBarHeight: Dp,
    plans: List<BuildPlan>,
    onApply: (BuildPlan) -> Unit,
    onShare: (BuildPlan) -> Unit,
    onRename: (BuildPlan) -> Unit,
    onDelete: (BuildPlan) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AbkScreenHorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Spacer(Modifier.height(topBarHeight))
        if (plans.isEmpty()) {
            AppSectionCard(
                title = stringResource(R.string.build_no_plans),
                subtitle = stringResource(R.string.build_no_plans_desc),
                icon = Icons.Default.FolderOpen
            ) {
                Text(
                    text = stringResource(R.string.build_no_plans_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            plans.forEach { plan ->
                BuildPlanLibraryItem(
                    plan = plan,
                    onApply = { onApply(plan) },
                    onShare = { onShare(plan) },
                    onRename = { onRename(plan) },
                    onDelete = { onDelete(plan) }
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun BuildPlanLibraryItem(
    plan: BuildPlan,
    onApply: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    AppSectionCard(
        title = plan.name,
        subtitle = buildPlanSummary(plan.config),
        icon = Icons.Default.FolderOpen
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppButton(
                onClick = onApply,
                modifier = Modifier.weight(1f).height(42.dp)
            ) {
                Icon(Icons.Default.Edit, null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.build_apply_edit))
            }
            AppOutlinedButton(
                onClick = onShare,
                modifier = Modifier.weight(1f).height(42.dp)
            ) {
                Icon(Icons.Default.Share, null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.build_share))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppOutlinedButton(
                onClick = onRename,
                modifier = Modifier.weight(1f).height(42.dp)
            ) {
                Icon(Icons.Default.Edit, null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.build_rename))
            }
            AppOutlinedButton(
                onClick = onDelete,
                modifier = Modifier.weight(1f).height(42.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) {
                Icon(Icons.Default.Delete, null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.delete))
            }
        }
    }
}

@Composable
private fun BuildQueuePage(
    topBarHeight: Dp,
    queue: List<BuildQueueItem>,
    cancellingRunIds: Set<Long>,
    onApply: (BuildQueueItem) -> Unit,
    onRemove: (BuildQueueItem) -> Unit,
    onRetry: (BuildQueueItem) -> Unit,
    onCancelRun: (Long) -> Unit,
    onClearCompleted: () -> Unit,
    modifier: Modifier = Modifier
) {
    val terminalItems = queue.filter { it.status.isTerminalQueueStatus() }
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AbkScreenHorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Spacer(Modifier.height(topBarHeight))
        AppSectionCard(
            title = stringResource(R.string.build_queue_status),
            subtitle = if (queue.isEmpty()) {
                stringResource(R.string.build_queue_status_desc)
            } else {
                stringResource(R.string.build_queue_status_count, queue.size, queue.count { it.status == BuildQueueItemStatus.PENDING })
            },
            icon = Icons.Default.Queue
        ) {
            if (terminalItems.isNotEmpty()) {
                AppOutlinedButton(
                    onClick = onClearCompleted,
                    modifier = Modifier.fillMaxWidth().height(42.dp)
                ) {
                    Icon(Icons.Default.Delete, null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.build_clear_finished))
                }
            } else {
                Text(
                    text = if (queue.isEmpty()) {
                        stringResource(R.string.build_queue_empty)
                    } else {
                        stringResource(R.string.build_dispatching_in_order)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (queue.isEmpty()) {
            AppSectionCard(
                title = stringResource(R.string.build_no_queue_items),
                subtitle = stringResource(R.string.build_no_queue_items_desc),
                icon = Icons.Default.Inbox
            ) {
                Text(
                    text = stringResource(R.string.build_queue_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            queue.forEachIndexed { index, item ->
                BuildQueueItemCard(
                    index = index,
                    item = item,
                    cancelling = item.runId > 0L && item.runId in cancellingRunIds,
                    onApply = { onApply(item) },
                    onRemove = { onRemove(item) },
                    onRetry = { onRetry(item) },
                    onCancelRun = { if (item.runId > 0L) onCancelRun(item.runId) }
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun BuildQueueItemCard(
    index: Int,
    item: BuildQueueItem,
    cancelling: Boolean,
    onApply: () -> Unit,
    onRemove: () -> Unit,
    onRetry: () -> Unit,
    onCancelRun: () -> Unit
) {
    AppSectionCard(
        title = "${index + 1}. ${item.name.ifBlank { stringResource(R.string.build_queue_item) }}",
        subtitle = buildPlanSummary(item.config),
        icon = when (item.status) {
            BuildQueueItemStatus.PENDING -> Icons.Default.Schedule
            BuildQueueItemStatus.DISPATCHING -> Icons.Default.CloudUpload
            BuildQueueItemStatus.RUNNING -> Icons.Default.RunCircle
            BuildQueueItemStatus.DONE -> Icons.Default.CheckCircle
            BuildQueueItemStatus.FAILED -> Icons.Default.Error
            BuildQueueItemStatus.CANCELLED -> Icons.Default.Cancel
        }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AppStatusChip(label = item.status.queueStatusLabel(), color = item.status.queueStatusColor())
            if (item.runNumber > 0) {
                AppStatusChip(label = "#${item.runNumber}", color = MaterialTheme.colorScheme.secondary)
            }
            if (item.runId > 0L) {
                AppStatusChip(
                    label = stringResource(R.string.build_status_run_id, item.runId),
                    color = MaterialTheme.colorScheme.outline,
                )
            }
        }
        item.error?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppOutlinedButton(
                onClick = onApply,
                modifier = Modifier.weight(1f).height(42.dp)
            ) {
                Icon(Icons.Default.Edit, null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.build_apply))
            }
            when (item.status) {
                BuildQueueItemStatus.PENDING -> AppOutlinedButton(
                    onClick = onRemove,
                    modifier = Modifier.weight(1f).height(42.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Icon(Icons.Default.Delete, null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.build_remove))
                }
                BuildQueueItemStatus.DISPATCHING,
                BuildQueueItemStatus.RUNNING -> AppButton(
                    onClick = onCancelRun,
                    enabled = item.runId > 0L && !cancelling,
                    modifier = Modifier.weight(1f).height(42.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    if (cancelling) {
                        AppSpinner(Modifier.size(17.dp))
                    } else {
                        Icon(Icons.Default.Cancel, null, modifier = Modifier.size(17.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (cancelling) {
                            stringResource(R.string.status_cancelling)
                        } else {
                            stringResource(R.string.status_cancel)
                        }
                    )
                }
                BuildQueueItemStatus.FAILED,
                BuildQueueItemStatus.CANCELLED -> AppButton(
                    onClick = onRetry,
                    modifier = Modifier.weight(1f).height(42.dp)
                ) {
                    Icon(Icons.Default.Replay, null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.retry))
                }
                BuildQueueItemStatus.DONE -> AppOutlinedButton(
                    onClick = onRemove,
                    modifier = Modifier.weight(1f).height(42.dp)
                ) {
                    Icon(Icons.Default.Delete, null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.clear))
                }
            }
        }
    }
}

@Composable
private fun BuildQueueItemStatus.queueStatusColor(): Color = when (this) {
    BuildQueueItemStatus.PENDING -> MaterialTheme.colorScheme.tertiary
    BuildQueueItemStatus.DISPATCHING,
    BuildQueueItemStatus.RUNNING -> MaterialTheme.colorScheme.secondary
    BuildQueueItemStatus.DONE -> MaterialTheme.colorScheme.primary
    BuildQueueItemStatus.FAILED -> MaterialTheme.colorScheme.error
    BuildQueueItemStatus.CANCELLED -> MaterialTheme.colorScheme.outline
}

@Composable
private fun BuildQueueItemStatus.queueStatusLabel(): String = when (this) {
    BuildQueueItemStatus.PENDING -> stringResource(R.string.build_queue_pending)
    BuildQueueItemStatus.DISPATCHING -> stringResource(R.string.build_queue_dispatching)
    BuildQueueItemStatus.RUNNING -> stringResource(R.string.status_in_progress)
    BuildQueueItemStatus.DONE -> stringResource(R.string.build_queue_done)
    BuildQueueItemStatus.FAILED -> stringResource(R.string.status_failure)
    BuildQueueItemStatus.CANCELLED -> stringResource(R.string.status_cancelled_label)
}

private fun BuildQueueItemStatus.isTerminalQueueStatus(): Boolean =
    this in setOf(BuildQueueItemStatus.DONE, BuildQueueItemStatus.FAILED, BuildQueueItemStatus.CANCELLED)

@Composable
private fun ImportCustomKernelOptionsDialog(
    text: String,
    summary: String?,
    error: String?,
    onTextChange: (String) -> Unit,
    onPickFile: () -> Unit,
    onImport: () -> Unit,
    onDismiss: () -> Unit
) {
    AppDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Tune, null) },
        title = { Text(stringResource(R.string.build_kernel_option_import_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.build_kernel_option_import_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    colors = appFieldColors(),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                    value = text,
                    onValueChange = onTextChange,
                    label = { Text(stringResource(R.string.build_kernel_option_import_text)) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 4,
                    maxLines = 8
                )
                AppOutlinedButton(onClick = onPickFile, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.FolderOpen, null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.build_kernel_option_pick_file))
                }
                summary?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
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
            AppButton(onClick = onImport, enabled = text.isNotBlank()) {
                Text(stringResource(R.string.build_import))
            }
        },
        dismissButton = {
            AppTextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
private fun EditCustomKernelOptionDialog(
    option: CustomKernelOption,
    isEditing: Boolean,
    onOptionChange: (CustomKernelOption) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val modeLabels = mapOf(
        CustomKernelOptionMode.ENABLED_Y to stringResource(R.string.build_kernel_option_mode_y),
        CustomKernelOptionMode.ENABLED_M to stringResource(R.string.build_kernel_option_mode_m),
        CustomKernelOptionMode.DISABLED to stringResource(R.string.build_kernel_option_mode_disabled),
        CustomKernelOptionMode.IGNORE to stringResource(R.string.build_kernel_option_mode_ignore),
        CustomKernelOptionMode.RAW to stringResource(R.string.build_kernel_option_mode_raw)
    )
    AppDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Tune, null) },
        title = {
            Text(
                if (isEditing) {
                    stringResource(R.string.build_kernel_option_edit)
                } else {
                    stringResource(R.string.build_kernel_option_add)
                }
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    colors = appFieldColors(),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                    value = option.symbol,
                    onValueChange = { onOptionChange(option.copy(symbol = it)) },
                    label = { Text(stringResource(R.string.build_kernel_option_symbol)) },
                    placeholder = { Text("CONFIG_EXAMPLE") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                DropdownField(
                    label = stringResource(R.string.build_kernel_option_mode),
                    value = option.mode,
                    options = CustomKernelOptionMode.options,
                    optionLabel = { modeLabels[CustomKernelOptionMode.normalize(it)] ?: it },
                    onSelect = { onOptionChange(option.copy(mode = it)) }
                )
                if (CustomKernelOptionMode.normalize(option.mode) == CustomKernelOptionMode.RAW) {
                    OutlinedTextField(
                        colors = appFieldColors(),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                        value = option.rawValue,
                        onValueChange = { onOptionChange(option.copy(rawValue = it)) },
                        label = { Text(stringResource(R.string.build_kernel_option_raw_value)) },
                        placeholder = { Text(stringResource(R.string.build_kernel_option_raw_placeholder)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                }
            }
        },
        confirmButton = {
            AppButton(onClick = onConfirm) {
                Text(stringResource(R.string.build_save))
            }
        },
        dismissButton = {
            AppTextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

private fun formatCustomKernelImportSummary(context: Context, result: CustomKernelOptionsImportResult): String =
    context.getString(
        R.string.build_kernel_option_import_summary,
        result.importedCount,
        result.duplicateCount,
        result.skippedCount
    )

@Composable
private fun BuildKernelOptionsPage(
    topBarHeight: Dp,
    options: List<IndexedValue<CustomKernelOption>>,
    summary: CustomKernelOptionSummary,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onEditOption: (Int, CustomKernelOption) -> Unit,
    onDeleteOption: (Int) -> Unit,
    bottomPadding: Dp
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = AbkScreenHorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(top = topBarHeight + 10.dp, bottom = bottomPadding + 24.dp)
    ) {
        item(key = "search") {
            BuildKernelOptionSearchField(
                value = searchQuery,
                onValueChange = onSearchQueryChange
            )
        }
        item(key = "summary") {
            Text(
                text = buildCustomKernelOptionSummaryText(summary),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (options.isEmpty()) {
            item(key = "empty") {
                BuildKernelOptionsEmptyState(
                    hasQuery = searchQuery.isNotBlank()
                )
            }
        } else {
            items(
                items = options,
                key = { indexed -> "${indexed.index}:${indexed.value.symbol}" }
            ) { indexed ->
                AppListItem(
                    title = indexed.value.symbol,
                    subtitle = buildCustomKernelOptionSubtitle(indexed.value),
                    leadingIcon = Icons.Default.Tune,
                    trailingContent = {
                        AppIconButton(onClick = { onDeleteOption(indexed.index) }) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete))
                        }
                    },
                    onClick = { onEditOption(indexed.index, indexed.value) }
                )
            }
        }
    }
}

@Composable
private fun BuildKernelOptionSearchField(
    value: String,
    onValueChange: (String) -> Unit
) {
    dev.abk.ui.AbkSearch(value, onValueChange, placeholder = stringResource(R.string.build_kernel_option_search),
        clearLabel = stringResource(R.string.clear))
}

@Composable
private fun BuildKernelOptionsEmptyState(
    hasQuery: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = if (hasQuery) {
                stringResource(R.string.build_kernel_option_no_matching)
            } else {
                stringResource(R.string.build_kernel_option_empty)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ClearCustomKernelOptionsDialog(
    totalCount: Int,
    filteredCount: Int,
    canToggleClearAll: Boolean,
    clearAll: Boolean,
    onClearAllChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val clearAllTarget = !canToggleClearAll || clearAll
    val confirmEnabled = if (clearAllTarget) {
        totalCount > 0
    } else {
        filteredCount > 0
    }
    val message = when {
        clearAllTarget -> stringResource(R.string.build_kernel_option_clear_all_confirm, totalCount)
        filteredCount > 0 -> stringResource(R.string.build_kernel_option_clear_filtered_confirm, filteredCount)
        else -> stringResource(R.string.build_kernel_option_clear_no_matching, totalCount)
    }
    AppDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.DeleteSweep, null) },
        title = { Text(stringResource(R.string.build_kernel_option_clear_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(message)
                if (canToggleClearAll) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onClearAllChange(!clearAll) },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AppCheckbox(
                            checked = clearAll,
                            onCheckedChange = onClearAllChange
                        )
                        Text(
                            text = stringResource(R.string.build_kernel_option_clear_toggle_all, totalCount),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        },
        confirmButton = {
            AppButton(
                onClick = onConfirm,
                enabled = confirmEnabled,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Text(
                    stringResource(
                        if (clearAllTarget) {
                            R.string.build_kernel_option_clear_all_action
                        } else {
                            R.string.build_kernel_option_clear_filtered_action
                        }
                    )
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

@Composable
private fun buildCustomKernelOptionSummaryText(summary: CustomKernelOptionSummary): String =
    stringResource(
        R.string.build_kernel_options_summary,
        summary.total,
        summary.enabled,
        summary.disabled,
        summary.ignored
    )

private fun buildCustomKernelOptionSearchText(
    option: CustomKernelOption,
    enabledYLabel: String,
    enabledMLabel: String,
    disabledLabel: String,
    ignoreLabel: String,
    rawLabel: String
): String {
    val modeLabel = when (CustomKernelOptionMode.normalize(option.mode)) {
        CustomKernelOptionMode.ENABLED_Y -> enabledYLabel
        CustomKernelOptionMode.ENABLED_M -> enabledMLabel
        CustomKernelOptionMode.DISABLED -> disabledLabel
        CustomKernelOptionMode.RAW -> rawLabel
        else -> ignoreLabel
    }
    return buildString {
        append(KernelSupport.normalizeCustomKernelSymbol(option.symbol))
        append(' ')
        append(modeLabel)
        if (option.rawValue.isNotBlank()) {
            append(' ')
            append(option.rawValue.trim())
        }
        option.toWorkflowLine()?.let { workflowLine ->
            append(' ')
            append(workflowLine)
        }
    }.lowercase(Locale.ROOT)
}

@Composable
private fun customKernelOptionModeLabel(mode: String): String = when (CustomKernelOptionMode.normalize(mode)) {
    CustomKernelOptionMode.ENABLED_Y -> stringResource(R.string.build_kernel_option_mode_y)
    CustomKernelOptionMode.ENABLED_M -> stringResource(R.string.build_kernel_option_mode_m)
    CustomKernelOptionMode.DISABLED -> stringResource(R.string.build_kernel_option_mode_disabled)
    CustomKernelOptionMode.RAW -> stringResource(R.string.build_kernel_option_mode_raw)
    else -> stringResource(R.string.build_kernel_option_mode_ignore)
}

@Composable
private fun buildCustomKernelOptionSubtitle(option: CustomKernelOption): String = when (CustomKernelOptionMode.normalize(option.mode)) {
    CustomKernelOptionMode.ENABLED_Y -> stringResource(R.string.build_kernel_option_mode_y)
    CustomKernelOptionMode.ENABLED_M -> stringResource(R.string.build_kernel_option_mode_m)
    CustomKernelOptionMode.DISABLED -> stringResource(R.string.build_kernel_option_mode_disabled)
    CustomKernelOptionMode.RAW -> stringResource(R.string.build_kernel_option_raw_summary, option.rawValue)
    else -> stringResource(R.string.build_kernel_option_mode_ignore)
}

@Composable
private fun RenameBuildPlanDialog(
    name: String,
    onNameChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AppDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Edit, null) },
        title = { Text(stringResource(R.string.build_rename_plan)) },
        text = {
            OutlinedTextField(
                colors = appFieldColors(),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                value = name,
                onValueChange = onNameChange,
                label = { Text(stringResource(R.string.build_plan_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            AppButton(onClick = onConfirm) {
                Text(stringResource(R.string.build_save))
            }
        },
        dismissButton = {
            AppTextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
private fun DeleteBuildPlanDialog(
    plan: BuildPlan,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AppDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Delete, null) },
        title = { Text(stringResource(R.string.build_delete_plan)) },
        text = { Text(stringResource(R.string.build_delete_plan_confirm, plan.name)) },
        confirmButton = {
            AppButton(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Text(stringResource(R.string.delete))
            }
        },
        dismissButton = {
            AppTextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
internal fun ConfigPreviewText(preview: String) {
    AppListItem(
        title = stringResource(R.string.build_config_preview),
        subtitle = preview,
        leadingIcon = Icons.Default.Visibility,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
internal fun BuildWizard(
    modifier: Modifier,
    stages: List<BuildStage>,
    canGoBack: Boolean,
    busy: Boolean,
    validate: () -> String?,
    review: () -> Unit,
    repositoryId: String = "",
    targetSupported: Boolean = true,
    unsupportedMessage: String = "",
    fieldErrors: Map<String, String> = emptyMap(),
    origin: WorkspaceOrigin = WorkspaceOrigin.UPSTREAM,
    content: @Composable ColumnScope.(Int) -> Unit
) {
    val titles = listOf(R.string.wizard_target, R.string.wizard_version, R.string.wizard_root,
        R.string.wizard_features,
        R.string.wizard_extras)
    var position by rememberSaveable(repositoryId) { mutableIntStateOf(0) }
    var forward by remember { mutableStateOf(true) }
    val step = if (targetSupported) position.coerceIn(0, stages.lastIndex) else 0
    val stage = stages[step]
    val last = step == stages.lastIndex
    val context = LocalContext.current
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    fun move(to: Int) {
        focus.clearFocus()
        forward = to > step
        position = to
    }
    var confirming by remember(repositoryId, stage) { mutableStateOf(false) }
    fun advance() {
        if (last) review() else move(step + 1)
    }
    if (confirming && stage.confirm != null) {
        AppDialog(
            onDismissRequest = { confirming = false },
            text = { Text(stage.confirm) },
            confirmButton = {
                AppButton(onClick = { confirming = false; advance() }, enabled = !busy) {
                    Text(stringResource(R.string.confirm))
                }
            },
            dismissButton = {
                AppTextButton(onClick = { confirming = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
    val backPreview = com.abk.kernel.ui.components.rememberBackPreview(
        enabled = canGoBack && step > 0 && !confirming
    ) { move(step - 1) }
    val sectionMotion = com.abk.kernel.ui.components.rememberSectionMotion(stage.id, forward)
    Column(modifier.padding(horizontal = AbkScreenHorizontalPadding)) {
        WorkspaceOriginBanner(origin)
        Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            stages.indices.forEach { index ->
                val color by androidx.compose.animation.animateColorAsState(
                    if (index <= step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    label = "progress")
                Box(Modifier.weight(1f).height(3.dp).background(color, RoundedCornerShape(2.dp)))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
            stage.icon?.let { name ->
                val image = overlayIcon(name)
                Icon(image, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
            }
            Text(stage.title ?: stringResource(titles[stage.index]), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold)
            Text("${step + 1} / ${stages.size}", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        key(repositoryId, stage.id) {
            Column(Modifier.weight(1f).fillMaxWidth().then(backPreview).then(sectionMotion)
                .verticalScroll(rememberScrollState()).padding(vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(stage.spacing.dp)) {
                stage.hint?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                CompositionLocalProvider(LocalWizardStage provides stage) { content(stage.index) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (step > 0) {
                AppOutlinedButton({ move(step - 1) }, Modifier.weight(1f).height(50.dp)) {
                    Text(stringResource(R.string.wizard_back))
                }
            }
            AppButton(onClick = {
                val error = if (stage.validateSource || last) validate() else null
                val invalid = if (last) stages.firstOrNull { it.id in fieldErrors }
                    else stage.takeIf { it.id in fieldErrors }
                when {
                    !targetSupported -> Toast.makeText(context, unsupportedMessage, Toast.LENGTH_LONG).show()
                    invalid != null -> {
                        move(stages.indexOf(invalid))
                        Toast.makeText(context, fieldErrors.getValue(invalid.id), Toast.LENGTH_LONG).show()
                    }
                    error != null -> {
                        move(stages.indexOfFirst { it.validateSource || it.id == "version" }.coerceAtLeast(0))
                        Toast.makeText(context, error, Toast.LENGTH_LONG).show()
                    }
                    stage.confirm != null -> confirming = true
                    else -> advance()
                }
            }, enabled = !busy, modifier = Modifier.weight(1.4f).height(50.dp)) {
                Text(stage.next ?: stringResource(if (last) R.string.wizard_review else R.string.wizard_next))
                Spacer(Modifier.width(6.dp))
                Icon(Icons.Default.ChevronRight, null, Modifier.size(18.dp))
            }
        }
    }
}

@Composable
internal fun BuildTargetSelector(
    selected: String,
    targets: List<String> = listOf(BUILD_TARGET_GKI, BUILD_TARGET_CUSTOM_SOURCE, BUILD_TARGET_ONEPLUS),
    onSelect: (String) -> Unit
) {
    targets.forEach { target ->
        val hint = when (target) {
            BUILD_TARGET_GKI -> R.string.wizard_gki
            BUILD_TARGET_CUSTOM_SOURCE -> R.string.wizard_source
            else -> R.string.wizard_oneplus
        }
        val active = selected == target
        val icon = when (target) {
            BUILD_TARGET_GKI -> Icons.Default.Memory
            BUILD_TARGET_ONEPLUS -> Icons.Default.PhoneAndroid
            else -> Icons.Default.Code
        }
        WizardIconChoice(buildTargetLabel(target), stringResource(hint), icon, active, true) { onSelect(target) }
    }
}

@Composable
internal fun WizardIconChoice(title: String, description: String, icon: androidx.compose.ui.graphics.vector.ImageVector,
                              active: Boolean, enabled: Boolean, onSelect: () -> Unit) {
    val tint by androidx.compose.animation.animateColorAsState(
        if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, label = "target")
    val shape = RoundedCornerShape(20.dp)
    val base = if (LocalWizardStage.current?.flat == true) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer
    Row(Modifier.fillMaxWidth().clip(shape).background(base)
        .background(tint.copy(alpha = if (active) .06f else 0f))
        .border(1.dp, if (active) tint else Color.Transparent, shape)
        .selectable(active, enabled = enabled, role = androidx.compose.ui.semantics.Role.RadioButton) {
            if (!active) onSelect()
        }.padding(18.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(icon, null, Modifier.size(24.dp), tint = tint)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold)
            if (description.isNotBlank()) Text(description, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (active) Icon(Icons.Default.CheckCircle, null, Modifier.size(20.dp), tint = tint)
    }
}

@Composable
private fun BuildDefconfigEditorPage(
    topBarHeight: Dp,
    values: List<String>,
    onValuesChange: (List<String>) -> Unit,
    bottomPadding: Dp,
    modifier: Modifier = Modifier
) {
    var draft by remember { mutableStateOf("") }
    LazyColumn(
        modifier = modifier.padding(horizontal = AbkScreenHorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(top = topBarHeight + 10.dp, bottom = bottomPadding + 24.dp)
    ) {
        item(key = "hint") {
            Text(
                text = stringResource(R.string.build_source_defconfig_base_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (values.isEmpty()) {
            item(key = "empty") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = stringResource(R.string.build_source_defconfig_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            itemsIndexed(
                items = values,
                key = { index, value -> "$index:$value" }
            ) { index, value ->
                AppListItem(
                    title = "${index + 1}. $value",
                    subtitle = stringResource(R.string.build_source_defconfig_base_hint),
                    leadingIcon = Icons.Default.Tune,
                    trailingContent = {
                        Row {
                            AppIconButton(
                                onClick = {
                                    if (index > 0) {
                                        val next = values.toMutableList()
                                        next[index] = next[index - 1].also { next[index - 1] = next[index] }
                                        onValuesChange(next)
                                    }
                                },
                                enabled = index > 0
                            ) { Icon(Icons.Default.KeyboardArrowUp, contentDescription = stringResource(R.string.build_source_move_up)) }
                            AppIconButton(
                                onClick = {
                                    if (index < values.lastIndex) {
                                        val next = values.toMutableList()
                                        next[index] = next[index + 1].also { next[index + 1] = next[index] }
                                        onValuesChange(next)
                                    }
                                },
                                enabled = index < values.lastIndex
                            ) { Icon(Icons.Default.KeyboardArrowDown, contentDescription = stringResource(R.string.build_source_move_down)) }
                            AppIconButton(
                                onClick = { onValuesChange(values.filterIndexed { itemIndex, _ -> itemIndex != index }) },
                                enabled = values.size > 1
                            ) { Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete)) }
                        }
                    }
                )
            }
        }
        item(key = "add") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    colors = appFieldColors(),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text(stringResource(R.string.build_source_add_defconfig)) },
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
                AppIconButton(
                    onClick = {
                        val item = draft.trim()
                        if (item.isNotBlank()) {
                            onValuesChange(values + item)
                            draft = ""
                        }
                    },
                    enabled = draft.isNotBlank()
                ) { Icon(Icons.Default.Add, contentDescription = stringResource(R.string.add)) }
            }
        }
    }
}

@Composable
private fun buildTargetLabel(target: String): String = when (target) {
    BUILD_TARGET_CUSTOM_SOURCE -> stringResource(R.string.build_target_custom_source)
    BUILD_TARGET_ONEPLUS -> stringResource(R.string.build_target_oneplus)
    else -> stringResource(R.string.build_target_gki)
}

private fun copyTextToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
}

@Composable
internal fun buildPlanSummary(config: KernelBuildConfig): String {
    if (config.buildTarget == BUILD_TARGET_CUSTOM_SOURCE) {
        val sourceName = config.sourceUrl.substringAfterLast('/').removeSuffix(".git").ifBlank {
            stringResource(R.string.build_target_custom_source)
        }
        return "${buildTargetLabel(config.buildTarget)} · $sourceName · ${config.sourceRef}\n" +
            "${config.osPatchLevel} · ${config.sourceDefconfigs.joinToString(" -> ")} · ${ksuVariantDisplayName(config.kernelsuVariant)}"
    }
    if (config.buildTarget == BUILD_TARGET_ONEPLUS) {
        val enabled = mutableListOf<String>()
        if (!config.cancelSusfs) enabled += "SUSFS"
        if (config.onePlusUseLz4kd) enabled += "lz4kd"
        if (config.useBbg) enabled += "BBG"
        if (config.useKpm) enabled += "KPM"
        if (config.onePlusUseBbr) enabled += "BBR"
        if (config.onePlusUseProxyOptimization) enabled += stringResource(R.string.build_oneplus_proxy_short)
        if (config.onePlusUseUnicodeBypass) enabled += stringResource(R.string.build_oneplus_unicode_short)
        val featureSummary = enabled.ifEmpty { listOf(stringResource(R.string.build_base_config)) }.joinToString("、")
        val externalModuleCount = config.nyasuModules.size
        return "${buildTargetLabel(config.buildTarget)} · ${KernelSupport.onePlusDeviceLabel(config.onePlusDeviceManifest)}\n" +
            "${config.kernelVersion} · ${config.androidVersion} · ${ksuVariantDisplayName(config.kernelsuVariant)} · $featureSummary · " +
            stringResource(R.string.build_summary_external_modules, externalModuleCount)
    }
    val android = config.androidVersion.removePrefix("android").ifBlank { config.androidVersion }
    val featureSummary = wizardFeatureSummary(config)
    val externalModuleCount = config.nyasuModules.size
    val kernelOptionCount = config.customKernelOptions.size
    val ksuSummary = ksuVariantDisplayName(config.kernelsuVariant)
    return "${config.kernelVersion}.${config.subLevel} · Android $android · ${config.osPatchLevel}\n" +
        "$ksuSummary · $featureSummary · ${stringResource(R.string.build_summary_external_modules, externalModuleCount)} · ${stringResource(R.string.build_summary_kernel_options, kernelOptionCount)}"
}

@Composable
private fun buildPlanScopeLabel(scope: BuildPlanShareScope): String = when (scope) {
    BuildPlanShareScope.FULL -> stringResource(R.string.build_full_plan)
    BuildPlanShareScope.FEATURES_ONLY -> stringResource(R.string.build_features_only)
}

@Composable
private fun virtualizationSupportLabel(value: String): String = when (value) {
    "off" -> stringResource(R.string.build_virtualization_off)
    "on" -> stringResource(R.string.build_virtualization_on)
    "678" -> stringResource(R.string.build_virtualization_slot_678)
    "123" -> stringResource(R.string.build_virtualization_slot_123)
    "345" -> stringResource(R.string.build_virtualization_slot_345)
    else -> value
}

internal fun buildVersionPreview(context: Context, config: KernelBuildConfig): String {
    val compact = config.version.filterNot { it.isWhitespace() }
    if (compact.isBlank()) {
        return context.getString(R.string.build_preview_default_version)
    }
    val cleanVersion = compact.replace(Regex("""^[0-9]+\.[0-9]+\.[0-9]+"""), "")
    val preview = "${config.kernelVersion}.${config.subLevel}$cleanVersion"
    return context.getString(R.string.build_preview_value, preview)
}

internal fun buildTimePreview(context: Context, buildTime: String): String {
    val input = buildTime.trim()
    if (input.isBlank() || input.equals("N", ignoreCase = true)) {
        val sample = ZonedDateTime.now(ZoneOffset.UTC).format(BUILD_TIME_FORMATTER)
        return context.getString(R.string.build_preview_default_time, sample)
    }
    return context.getString(R.string.build_preview_kbuild_time, input)
}

private val BUILD_TIME_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("EEE MMM dd HH:mm:ss z yyyy", Locale.US)

@Composable
private fun BuildKindProgressBlock(
    title: String,
    status: BuildStatus,
    progress: BuildProgress,
    currentRun: WorkflowRun?,
    activeRunCount: Int,
    cancellingRunIds: Set<Long>,
    runningChips: List<BuildRunChip>,
    queuedChips: List<BuildRunChip>,
    onCancel: (Long) -> Unit,
) {
    if (
        status == BuildStatus.IDLE &&
        currentRun == null &&
        runningChips.isEmpty() &&
        queuedChips.isEmpty()
    ) {
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        BuildStatusBanner(
            status = status,
            progress = progress,
            runId = currentRun?.id ?: 0L,
            activeRunCount = activeRunCount,
            cancelling = currentRun?.id in cancellingRunIds,
            onCancel = onCancel,
        )
        BuildProgressCard(
            progress = progress,
            runningChips = runningChips,
            queuedChips = queuedChips,
        )
    }
}

@Composable
private fun BuildStatusBanner(
    status: BuildStatus,
    progress: BuildProgress,
    runId: Long,
    activeRunCount: Int,
    cancelling: Boolean,
    onCancel: (Long) -> Unit
) {
    val (icon, text, color) = when (status) {
        BuildStatus.QUEUED -> Triple(
            Icons.Default.Queue,
            if (activeRunCount > 1) {
                stringResource(R.string.build_multiple_queued, activeRunCount)
            } else {
                stringResource(R.string.build_queued_waiting)
            },
            MaterialTheme.colorScheme.tertiary
        )
        BuildStatus.IN_PROGRESS -> Triple(
            Icons.Default.RunCircle,
            if (activeRunCount > 1) {
                stringResource(R.string.build_multiple_running, activeRunCount)
            } else {
                stringResource(R.string.build_running_ellipsis)
            },
            MaterialTheme.colorScheme.secondary
        )
        BuildStatus.SUCCESS -> Triple(Icons.Default.CheckCircle, stringResource(R.string.build_success_bang), MaterialTheme.colorScheme.primary)
        BuildStatus.FAILURE -> Triple(Icons.Default.Error, stringResource(R.string.build_failed), MaterialTheme.colorScheme.error)
        BuildStatus.CANCELLED -> Triple(Icons.Default.Cancel, stringResource(R.string.build_cancelled), MaterialTheme.colorScheme.outline)
        else -> return
    }
    val shape = MaterialTheme.shapes.medium
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .blurredCardBackground(shape),
        shape = shape,
        colors = CardDefaults.cardColors(
            containerColor = blurredCardSurfaceColor(MaterialTheme.colorScheme.surfaceContainer)
        )
    ) {
        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (status == BuildStatus.IN_PROGRESS) {
                AppSpinner(Modifier.size(24.dp))
            } else {
                Icon(icon, null, tint = color, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(text, color = color, style = MaterialTheme.typography.bodyMedium)
                if (progress.totalSteps > 0) {
                    // Drop the "·" separator the user explicitly asked to remove —
                    // percent on the left, then the compact chip format text
                    // (already comma-joined for multi-run). maxLines=1 so the
                    // banner stays at a fixed height; full chip layout lives
                    // in BuildProgressCard below.
                    Text(
                        "${progress.percent}% ${progress.currentStep}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1
                    )
                }
            }
            if (status in listOf(BuildStatus.QUEUED, BuildStatus.IN_PROGRESS) && runId > 0L && activeRunCount <= 1) {
                AppTextButton(
                    onClick = { onCancel(runId) },
                    enabled = !cancelling,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    if (cancelling) {
                        AppSpinner(Modifier.size(18.dp))
                    } else {
                        Icon(Icons.Default.Cancel, null, modifier = Modifier.size(17.dp))
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (cancelling) {
                            stringResource(R.string.status_cancelling)
                        } else {
                            stringResource(R.string.status_cancel)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun BuildProgressCard(
    progress: BuildProgress,
    runningChips: List<BuildRunChip> = emptyList(),
    queuedChips: List<BuildRunChip> = emptyList()
) {
    val animatedProgress by animateFloatAsState(
        targetValue = (progress.percent / 100f).coerceIn(0f, 1f),
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "build-progress"
    )
    val shape = MaterialTheme.shapes.medium
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .blurredCardBackground(shape),
        shape = shape,
        colors = CardDefaults.cardColors(
            containerColor = blurredCardSurfaceColor(MaterialTheme.colorScheme.surfaceContainer)
        )
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.build_progress_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text("${progress.percent}%", style = MaterialTheme.typography.labelLarge)
            }
            ShimmerLinearProgress(
                progress = { animatedProgress },
                modifier = Modifier.fillMaxWidth(),
            )
            // Top row = currently running runs, bottom row = queued runs.
            // Each chip is one workflow rendered in the compact
            // "#65 SukiSU SUSFS 6.6.89-android15-2025-06" format. Rows scroll
            // horizontally so an arbitrary number of parallel builds fit
            // without wrapping the page.
            if (runningChips.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    runningChips.forEach { chip -> BuildRunChipView(chip) }
                }
            }
            if (queuedChips.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    queuedChips.forEach { chip -> BuildRunChipView(chip) }
                }
            }
            if (runningChips.isEmpty() && queuedChips.isEmpty() && progress.currentStep.isNotBlank()) {
                Text(
                    progress.currentStep,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 2
                )
            }
        }
    }
}

private data class BuildRunChip(
    val runId: Long,
    val text: String,
    val running: Boolean
)

/**
 * Compact "#65 SukiSU SUSFS 6.6.89-android15-2025-06" chips for the Build
 * tab progress card. Mirrors the descriptor logic that the merged-progress
 * text uses, but renders separate UI tiles rather than concatenated text.
 * Manager-only runs become "#42 Manager" / "#42 Manager Dev" chips.
 */
private fun buildRunChipsForStatus(
    activeRuns: List<WorkflowRun>,
    queue: List<BuildQueueItem>,
    running: Boolean
): List<BuildRunChip> {
    val queueByRunId = queue.filter { it.runId > 0L }.associateBy { it.runId }
    return activeRuns
        .asSequence()
        .filter { run ->
            val isRunning = run.status == "in_progress"
            isRunning == running
        }
        .map { run ->
            val label = buildRunChipLabel(run, queueByRunId[run.id])
            BuildRunChip(runId = run.id, text = label, running = running)
        }
        .toList()
}

private fun buildRunChipLabel(run: WorkflowRun, item: BuildQueueItem?): String {
    val runLabel = if (run.runNumber > 0) "#${run.runNumber}" else "#${run.id}"
    if (run.isManagerBuild()) {
        return buildString {
            append(runLabel)
            append(' ')
            append(if (run.isManagerDevBuild()) "Manager Dev" else "Manager")
        }
    }
    val cfg = item?.config
    val variant = cfg?.kernelsuVariant?.takeIf { it != KSU_VARIANT_NONE }.orEmpty()
    val susfs = cfg != null && !cfg.cancelSusfs && cfg.kernelsuVariant != KSU_VARIANT_NONE
    val kernelLabel = if (cfg != null) {
        "${cfg.kernelVersion}.${cfg.subLevel}-${cfg.androidVersion}-${cfg.osPatchLevel}"
    } else ""
    return buildString {
        append(runLabel)
        if (variant.isNotBlank()) append(' ').append(variant)
        if (susfs) append(" SUSFS")
        if (kernelLabel.isNotBlank()) append(' ').append(kernelLabel)
        if (variant.isBlank() && !susfs && kernelLabel.isBlank()) {
            runChipTitleFallback(run, runLabel)?.let { append(' ').append(it) }
        }
    }
}

private fun runChipTitleFallback(run: WorkflowRun, runLabel: String): String? {
    val disallowed = setOf(runLabel, "#${run.id}")
    return listOf(run.displayTitle, run.name)
        .asSequence()
        .mapNotNull { it?.trim()?.takeIf(String::isNotBlank) }
        .map { title ->
            title.removePrefix(runLabel)
                .removePrefix("#${run.id}")
                .trimStart(' ', '-', ':', '·', ',', '#')
                .trim()
        }
        .firstOrNull { title -> title.isNotBlank() && title !in disallowed }
}

@Composable
private fun BuildRunChipView(chip: BuildRunChip) {
    val containerColor = if (chip.running) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val contentColor = if (chip.running) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = containerColor,
        contentColor = contentColor
    ) {
        Text(
            text = chip.text,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            maxLines = 1
        )
    }
}

@Composable
internal fun GkiVersionFields(config: KernelBuildConfig, recommended: KernelBuildConfig?, update: (KernelBuildConfig) -> Unit) {
    val subLevelOptions = remember(config.androidVersion, config.kernelVersion) {
        KernelSupport.subLevelOptions(config.androidVersion, config.kernelVersion)
    }
    val osPatchOptions = remember(config.androidVersion, config.kernelVersion, config.subLevel) {
        KernelSupport.patchLevelOptions(config.androidVersion, config.kernelVersion, config.subLevel)
    }
    WizardPicker(
        label = stringResource(R.string.build_android_version),
        value = config.androidVersion,
        optionLabel = { it.removePrefix("android") },
        options = KernelSupport.androidVersions(),
        recommendedValue = recommended?.androidVersion,
        onSelect = {
            update(
                KernelSupport.normalize(
                    config.copy(
                        androidVersion = it,
                        kernelVersion = KernelSupport.kernelForAndroid(it)
                    )
                )
            )
        }
    )
    WizardPicker(
        label = stringResource(R.string.build_kernel_version),
        value = config.kernelVersion,
        options = KernelSupport.kernelVersions(),
        recommendedValue = recommended?.kernelVersion,
        onSelect = {
            update(
                KernelSupport.normalize(
                    config.copy(
                        androidVersion = KernelSupport.androidForKernel(it),
                        kernelVersion = it
                    )
                )
            )
        }
    )
    WizardPicker(
        label = stringResource(R.string.build_sub_level),
        value = config.subLevel,
        options = subLevelOptions,
        recommendedValue = recommended
            ?.takeIf {
                it.androidVersion == config.androidVersion && it.kernelVersion == config.kernelVersion
            }
            ?.subLevel,
        onSelect = {
            update(KernelSupport.normalize(config.copy(subLevel = it)))
        }
    )
    WizardPicker(
        label = stringResource(R.string.build_security_patch_level),
        value = config.osPatchLevel,
        options = osPatchOptions,
        recommendedValue = recommended
            ?.takeIf {
                it.androidVersion == config.androidVersion &&
                    it.kernelVersion == config.kernelVersion &&
                    it.subLevel == config.subLevel
            }
            ?.osPatchLevel,
        onSelect = {
            update(config.copy(osPatchLevel = it))
        }
    )
    if (config.kernelVersion == "5.10") {
        OutlinedTextField(
            colors = appFieldColors(),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
            value = config.revision,
            onValueChange = { update(config.copy(revision = it)) },
            label = {
                Text(
                    recommended?.revision?.let {
                        stringResource(R.string.build_revision_recommended, it)
                    } ?: stringResource(R.string.build_revision_510)
                )
            },
            placeholder = { Text(stringResource(R.string.build_revision_placeholder)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
    }
}

@Composable
internal fun WizardRoot(
    config: KernelBuildConfig,
    update: (KernelBuildConfig) -> Unit,
    workspaceRoots: List<String> = emptyList()
) {
    val isOnePlusBuild = config.buildTarget == BUILD_TARGET_ONEPLUS
    WizardPanel {
        WizardRootChoice(
            title = LocalOverlayStrings.current["root.none"] ?: stringResource(R.string.build_ksu_none),
            description = LocalOverlayStrings.current[if (isOnePlusBuild) "root.oneplus_none" else "root.none_desc"] ?: stringResource(
                if (isOnePlusBuild) R.string.build_oneplus_no_root_scheme_desc
                else R.string.build_no_root_scheme_desc
            ),
            selected = config.kernelsuVariant == KSU_VARIANT_NONE,
            testTag = "build-root-choice-none",
            onSelect = { update(config.copy(kernelsuVariant = KSU_VARIANT_NONE)) }
        )
        WizardRootChoice(
            title = LocalOverlayStrings.current["root.nyasu"] ?: stringResource(R.string.build_ksu_nyasu),
            description = LocalOverlayStrings.current["root.nyasu_desc"] ?: stringResource(R.string.build_nyasu_root_scheme_desc),
            selected = config.kernelsuVariant == KSU_VARIANT_NYASU,
            testTag = "build-root-choice-nyasu",
            onSelect = { update(config.copy(kernelsuVariant = KSU_VARIANT_NYASU)) }
        )
        val labels = LocalOverlayStrings.current
        workspaceRoots.map { KernelSupport.normalizeKsuVariant(it) }.distinct()
            .filterNot { it == KSU_VARIANT_NONE || it == KSU_VARIANT_NYASU }
            .forEach { variant ->
                val id = variant.lowercase()
                WizardRootChoice(
                    title = labels["root.$id"] ?: ksuVariantDisplayName(variant),
                    description = labels["root.provider_desc"] ?: stringResource(R.string.build_provider_desc),
                    selected = config.kernelsuVariant == variant,
                    testTag = "build-root-choice-$id",
                    onSelect = { update(config.copy(kernelsuVariant = variant)) }
                )
            }
    }
}

@Composable
internal fun WizardRootChoice(
    title: String,
    description: String,
    selected: Boolean,
    testTag: String,
    enabled: Boolean = true,
    onSelect: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val background = if (selected) colors.primaryContainer.copy(alpha = 0.72f) else colors.surfaceContainerHigh
    Card(
        modifier = Modifier.fillMaxWidth().testTag(testTag).selectable(
            selected = selected, enabled = enabled,
            role = androidx.compose.ui.semantics.Role.RadioButton,
            onClick = onSelect
        ),
        shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) colors.primary else colors.outlineVariant
        ),
        colors = CardDefaults.cardColors(containerColor = background)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
            Icon(
                imageVector = if (selected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (selected) colors.primary else colors.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun WizardFeatures(config: KernelBuildConfig, update: (KernelBuildConfig) -> Unit) {
    val isOnePlus = config.buildTarget == BUILD_TARGET_ONEPLUS
    val modules = LocalWizardStage.current?.modules ?: BuildStage.defaultModules
    val labels = LocalOverlayStrings.current
    WizardPanel {
        modules.forEach { module ->
            if (module != "bbg" && module.startsWith("oplus_") != isOnePlus) return@forEach
            if (module == "oneplus_8e" && config.buildTarget != BUILD_TARGET_GKI) return@forEach
            key(module) {
                when (module) {
                    "zram" -> ZramModuleOptions(config, update)
                    "bbg" -> {
                        val supported = isOnePlus || KernelSupport.bbgSupported(config.androidVersion, config.kernelVersion)
                        SwitchRow(labels["input.use_bbg"] ?: stringResource(R.string.build_enable_bbg), config.useBbg, enabled = supported) {
                            update(config.copy(useBbg = it))
                        }
                    }
                    "ntsync" -> SwitchRow(labels["input.use_ntsync"] ?: stringResource(R.string.build_enable_ntsync), config.useNtsync) {
                        update(config.copy(useNtsync = it))
                    }
                    "networking" -> SwitchRow(labels["input.use_networking"] ?: stringResource(R.string.build_enable_networking), config.useNetworking) {
                        update(config.copy(useNetworking = it))
                    }
                    "rekernel" -> SwitchRow(labels["input.use_rekernel"] ?: stringResource(R.string.build_enable_rekernel), config.useRekernel) {
                        update(config.copy(useRekernel = it))
                    }
                    "virtualization" -> {
                        val options = KernelSupport.virtualizationSupportOptions(config.kernelVersion)
                        val optionLabels = options.map { labels["value.virtualization_support.$it"] ?: virtualizationSupportLabel(it) }
                        DropdownField(
                            label = labels["input.virtualization_support"] ?: "Droidspaces · " + stringResource(R.string.build_virtualization_support),
                            value = config.virtualizationSupport,
                            options = options,
                            optionLabel = { optionLabels.getOrNull(options.indexOf(it)) ?: it }
                        ) { update(config.copy(virtualizationSupport = it)) }
                    }
                    "oneplus_8e" -> {
                        val supported = KernelSupport.suppOpSupported(config.androidVersion, config.kernelVersion)
                        SwitchRow(labels["input.supp_op"] ?: stringResource(R.string.build_enable_oneplus_8e),
                            config.suppOp && supported, enabled = supported) {
                            update(config.copy(suppOp = it))
                        }
                    }
                    "oplus_lz4kd" -> {
                        val supported = KernelSupport.onePlusLz4kdSupported(config.kernelVersion)
                        SwitchRow(labels["input.use_lz4kd"] ?: stringResource(R.string.build_oneplus_lz4kd),
                            config.onePlusUseLz4kd && supported, enabled = supported) {
                            update(KernelSupport.normalize(config.copy(onePlusUseLz4kd = it)))
                        }
                        if (!supported) Text(stringResource(R.string.build_oneplus_lz4kd_unsupported),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    "oplus_bbr" -> SwitchRow(labels["input.use_bbr"] ?: stringResource(R.string.build_oneplus_bbr),
                        config.onePlusUseBbr) { update(config.copy(onePlusUseBbr = it)) }
                    "oplus_proxy" -> {
                        val supported = !config.onePlusCpu.startsWith("mt")
                        SwitchRow(labels["input.use_proxy_optimization"] ?: stringResource(R.string.build_oneplus_proxy_optimization),
                            config.onePlusUseProxyOptimization && supported, enabled = supported) {
                            update(KernelSupport.normalize(config.copy(onePlusUseProxyOptimization = it)))
                        }
                        if (!supported) Text(stringResource(R.string.build_oneplus_proxy_mtk_disabled),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    "oplus_unicode" -> SwitchRow(labels["input.use_unicode_bypass"] ?: stringResource(R.string.build_oneplus_unicode_bypass),
                        config.onePlusUseUnicodeBypass) { update(config.copy(onePlusUseUnicodeBypass = it)) }
                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun ZramModuleOptions(config: KernelBuildConfig, update: (KernelBuildConfig) -> Unit) {
    SwitchRow(LocalOverlayStrings.current["input.use_zram"] ?: stringResource(R.string.build_enable_zram), config.useZram) {
        update(config.copy(useZram = it))
    }
    if (!config.useZram) return
    SwitchRow(stringResource(R.string.build_zram_full_algo), config.zramFullAlgo) {
        update(config.copy(zramFullAlgo = it))
    }
    if (config.zramFullAlgo) return
    val selected = config.zramExtraAlgos.split(",").filter(String::isNotBlank).toSet()
    Text(stringResource(R.string.build_zram_custom_algo), style = MaterialTheme.typography.labelLarge)
    KernelSupport.zramAlgorithms(config.kernelVersion).chunked(3).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            row.forEach { algo ->
                FilterChip(
                    selected = algo in selected,
                    onClick = {
                        val next = if (algo in selected) selected - algo else selected + algo
                        update(config.copy(zramExtraAlgos = next.joinToString(",")))
                    },
                    label = { Text(algo) }
                )
            }
        }
    }
}

@Composable
internal fun WizardStamp(config: KernelBuildConfig, update: (KernelBuildConfig) -> Unit) {
    val context = LocalContext.current
    val versionPreview = remember(context, config.version, config.kernelVersion, config.subLevel) {
        buildVersionPreview(context, config)
    }
    val buildTimePreview = remember(context, config.buildTime) {
        buildTimePreview(context, config.buildTime)
    }
    WizardDisclosure(stringResource(R.string.wizard_stamp),
        listOf(config.version, config.buildTime).filter { it.isNotBlank() }.joinToString(" · ")
            .ifBlank { stringResource(R.string.wizard_defaults) }) {
        OutlinedTextField(
            colors = appFieldColors(),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
            value = config.version,
            onValueChange = { update(config.copy(version = it)) },
            label = { Text(stringResource(R.string.build_custom_version_optional)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        ConfigPreviewText(versionPreview)
        OutlinedTextField(
            colors = appFieldColors(),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
            value = config.buildTime,
            onValueChange = { update(config.copy(buildTime = it)) },
            label = { Text(stringResource(R.string.build_custom_time_optional)) },
            placeholder = { Text(stringResource(R.string.build_time_placeholder)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        ConfigPreviewText(buildTimePreview)
    }
}

@Composable
fun SwitchRow(
    label: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    AppSwitchItem(
        title = label,
        checked = checked,
        enabled = enabled,
        onCheckedChange = onCheckedChange
    )
}

@Composable
private fun ksuVariantDisplayName(variant: String): String =
    when (variant) {
        KSU_VARIANT_NONE -> stringResource(R.string.build_ksu_none)
        KSU_VARIANT_OFFICIAL -> "KernelSU"
        else -> variant
    }

@Composable
private fun ReadOnlyField(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, Modifier.weight(1.6f), style = MaterialTheme.typography.titleSmall,
            textAlign = androidx.compose.ui.text.style.TextAlign.End)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DropdownField(
    label: String,
    value: String,
    options: List<String>,
    recommendedValue: String? = null,
    optionLabel: (String) -> String = { it },
    onSelect: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            colors = appFieldColors(),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
            value = optionLabel(value),
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { opt ->
                val labelText = optionLabel(opt)
                val text = if (opt == recommendedValue) {
                    "$labelText${stringResource(R.string.build_recommended_suffix)}"
                } else {
                    labelText
                }
                DropdownMenuItem(
                    text = { Text(text) },
                    onClick = { onSelect(opt); expanded = false },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                )
            }
        }
    }
}

private val LocalOverlayStrings = compositionLocalOf<Map<String, String>> { emptyMap() }
private val LocalWizardStage = compositionLocalOf<BuildStage?> { null }

@Composable
internal fun WizardPanel(content: @Composable ColumnScope.() -> Unit) {
    val stage = LocalWizardStage.current
    val panel = Modifier.fillMaxWidth()
    val modifier = if (stage?.flat == true) panel else panel.clip(RoundedCornerShape(20.dp))
        .background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = 16.dp, vertical = 10.dp)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(((stage?.spacing ?: 12) / 2).dp), content = content)
}

@Composable
internal fun ModuleTreeItem(row: ModuleRow) {
    Row(
        Modifier.fillMaxWidth().padding(start = (row.depth.coerceAtMost(5) * 20).dp)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (row.depth == 0) {
            Icon(Icons.Default.CheckCircle, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        } else {
            Icon(Icons.Default.Lock, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Text(row.module.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (row.depth > 0) Text(stringResource(R.string.build_modules_dependency),
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
internal fun BuildModuleRepositoryEditor(
    vm: MainViewModel,
    state: com.abk.kernel.viewmodel.MainUiState,
    pagePadding: PaddingValues? = null,
    dependencies: @Composable (String) -> Unit = {}
) {
    val config = remember(state.buildConfig) { KernelSupport.normalize(state.buildConfig) }
    ExternalModuleRepositoryEditor(
        config = config,
        update = vm::updateBuildConfig,
        dependencies = dependencies,
        pagePadding = pagePadding,
        catalogRepositories = state.buildModuleRepositories,
        refreshingRepositoryIds = state.refreshingBuildModuleRepositoryIds,
        onAddRepository = vm::addBuildModuleRepository,
        onRefreshRepository = vm::refreshBuildModuleRepository,
        onRefreshAll = vm::refreshAllBuildModuleRepositories,
        onDeleteRepository = vm::deleteBuildModuleRepository,
        onLoadModuleSetChildren = vm::fetchBuildModuleSetChildren
    )
}

@Composable
internal fun ExternalModuleRepositoryEditor(
    config: KernelBuildConfig,
    update: (KernelBuildConfig) -> Unit,
    dependencies: @Composable (String) -> Unit = {},
    pagePadding: PaddingValues? = null,
    catalogRepositories: List<com.abk.kernel.data.model.BuildModuleCatalogRepository>,
    refreshingRepositoryIds: Set<String>,
    onAddRepository: (String) -> Unit,
    onRefreshRepository: (String) -> Unit,
    onRefreshAll: () -> Unit,
    onDeleteRepository: (String) -> Unit,
    onLoadModuleSetChildren: suspend (String) -> com.abk.kernel.data.repository.Result<List<com.abk.kernel.data.model.BuildModuleCatalogChild>>
) {
    val picker: @Composable () -> Unit = {
        BuildModuleCatalogPicker(
            dependencies = dependencies,
            pagePadding = pagePadding,
            selectedUrls = config.nyasuModules,
            repositories = catalogRepositories,
            refreshingRepositoryIds = refreshingRepositoryIds,
            onSelectionChange = { urls -> update(config.copy(nyasuModules = urls)) },
            onAddRepository = onAddRepository,
            onRefreshRepository = onRefreshRepository,
            onRefreshAll = onRefreshAll,
            onDeleteRepository = onDeleteRepository,
            onLoadModuleSetChildren = onLoadModuleSetChildren
        )
    }
    if (pagePadding != null || LocalWizardStage.current?.flat == true) {
        picker()
    } else {
        AppSectionCard(
            title = stringResource(R.string.build_external_modules_title),
            icon = Icons.Default.Extension
        ) { picker() }
    }
}

@Composable
internal fun WizardSummary(config: KernelBuildConfig) {
    WizardPanel {
        if (config.buildTarget == BUILD_TARGET_CUSTOM_SOURCE) {
            ReadOnlyField(stringResource(R.string.build_target_title),
                config.sourceUrl.substringAfterLast('/').removeSuffix(".git"))
            ReadOnlyField("Ref", config.sourceRef)
        } else {
            ReadOnlyField(stringResource(R.string.build_kernel_version),
                "GKI ${config.kernelVersion}.${config.subLevel}")
            ReadOnlyField("Android", config.androidVersion.removePrefix("android") + " · " + config.osPatchLevel)
        }
        ReadOnlyField(stringResource(R.string.build_kernelsu_variant), ksuVariantDisplayName(config.kernelsuVariant))
        ReadOnlyField(stringResource(R.string.build_features), wizardFeatureSummary(config))
    }
}

@Composable
private fun wizardFeatureSummary(config: KernelBuildConfig): String {
    val enabled = mutableListOf<String>()
    if (!config.cancelSusfs) enabled += "SUSFS"
    if (config.useZram) enabled += "ZRAM"
    if (config.useBbg) enabled += "BBG"
    if (config.useDdk) enabled += "DDK"
    if (config.useNtsync) enabled += "NTsync"
    if (config.useNetworking) enabled += stringResource(R.string.build_feature_networking)
    if (config.useKpm) enabled += "KPM"
    if (config.useRekernel) enabled += "Re-Kernel"
    if (config.virtualizationSupport != "off") {
        enabled += stringResource(R.string.build_feature_virtualization, virtualizationSupportLabel(config.virtualizationSupport))
    }
    if (config.suppOp) enabled += stringResource(R.string.build_enable_oneplus_8e)
    return enabled.ifEmpty { listOf(stringResource(R.string.build_base_config)) }.joinToString("、")
}

@Composable
internal fun WizardDisclosure(title: String, summary: String? = null, open: (() -> Unit)? = null,
    icon: String? = null, initiallyExpanded: Boolean = false,
    content: @Composable ColumnScope.() -> Unit = {}) {
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
        .background(MaterialTheme.colorScheme.surfaceContainer)) {
        Row(Modifier.fillMaxWidth().clickable { if (open != null) open() else expanded = !expanded }
            .heightIn(min = 56.dp).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(overlayIcon(icon), null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                if (!summary.isNullOrBlank()) Text(summary, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Icon(when {
                open != null -> Icons.Default.ChevronRight
                expanded -> Icons.Default.KeyboardArrowUp
                else -> Icons.Default.KeyboardArrowDown
            }, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AnimatedVisibility(expanded) {
            Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WizardPicker(label: String, value: String, options: List<String>,
    recommendedValue: String? = null, optionLabel: (String) -> String = { it }, onSelect: (String) -> Unit) {
    var visible by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { visible = true }
        .heightIn(min = 62.dp).padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(optionLabel(value), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        Icon(Icons.Default.UnfoldMore, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (!visible) return
    ModalBottomSheet(onDismissRequest = { visible = false }, containerColor = MaterialTheme.colorScheme.surface) {
        var query by remember { mutableStateOf("") }
        val choices = options.filter { optionLabel(it).contains(query.trim(), ignoreCase = true) }
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).imePadding()) {
            Text(label, style = MaterialTheme.typography.titleLarge)
            if (options.size > 10) {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(vertical = 10.dp),
                    singleLine = true, leadingIcon = { Icon(Icons.Default.Search, label) },
                    shape = RoundedCornerShape(16.dp), colors = appFieldColors())
            }
            if (choices.isEmpty()) {
                Text(stringResource(R.string.flash_filter_empty), Modifier.padding(vertical = 20.dp))
            }
            key(query) {
                LazyColumn(Modifier.heightIn(max = 410.dp),
                    state = rememberLazyListState(choices.indexOf(value).coerceAtLeast(0)),
                    contentPadding = PaddingValues(vertical = 12.dp)) {
                    items(choices) { item ->
                        Row(Modifier.fillMaxWidth().selectable(item == value,
                            role = androidx.compose.ui.semantics.Role.RadioButton) {
                            visible = false
                            onSelect(item)
                        }.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(optionLabel(item) + if (item == recommendedValue)
                                stringResource(R.string.build_recommended_suffix) else "", Modifier.weight(1f))
                            if (item == value) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkspaceOriginBanner(origin: WorkspaceOrigin) {
    val title = when (origin) {
        WorkspaceOrigin.THIRD_PARTY -> R.string.workspace_unofficial
        WorkspaceOrigin.MODIFIED_FORK -> R.string.workspace_modified
        WorkspaceOrigin.UNVERIFIED -> R.string.workspace_unverified
        WorkspaceOrigin.UPSTREAM, WorkspaceOrigin.UNCHANGED_FORK -> return
    }
    val colors = MaterialTheme.colorScheme
    Surface(modifier = Modifier.fillMaxWidth().padding(top = 6.dp), shape = MaterialTheme.shapes.large,
        color = colors.errorContainer, contentColor = colors.onErrorContainer) {
        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Default.Warning, null, Modifier.size(22.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.workspace_code_warning), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
