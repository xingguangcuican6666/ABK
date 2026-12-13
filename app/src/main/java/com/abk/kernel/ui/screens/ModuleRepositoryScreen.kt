package com.abk.kernel.ui.screens

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Source
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.abk.kernel.R
import com.abk.kernel.data.model.RuntimeModuleCatalogItem
import com.abk.kernel.data.model.RuntimeModuleRepository
import com.abk.kernel.data.model.downloadFileName
import com.abk.kernel.ui.blur.BlurScreenScaffold
import com.abk.kernel.ui.blur.blurredCardBackground
import com.abk.kernel.ui.blur.blurredCardSurfaceColor
import com.abk.kernel.ui.components.AbkInlineLoadingPill
import com.abk.kernel.ui.components.AbkScreenHorizontalPadding
import com.abk.kernel.ui.components.AppButton
import com.abk.kernel.ui.components.AppDialog
import com.abk.kernel.ui.components.AppIconButton
import com.abk.kernel.ui.components.AppOutlinedButton
import com.abk.kernel.ui.components.AppPageBackground
import com.abk.kernel.ui.components.AppSectionCard
import com.abk.kernel.ui.components.AppSpinner
import com.abk.kernel.ui.components.AppStatusChip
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
import com.abk.kernel.utils.DownloadUtils
import com.abk.kernel.utils.LocaleHelper
import com.abk.kernel.utils.RootUtils
import com.abk.kernel.viewmodel.MainViewModel
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val RUNTIME_MODULE_DOWNLOAD_RUN_ID = -2_000_000_001L

private data class ModuleListComputation<T>(
    val items: List<T> = emptyList(),
    val loading: Boolean = false
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModuleRepositoryScreen(
    vm: MainViewModel,
    outerPadding: PaddingValues = PaddingValues(0.dp),
    onRepositoryPageVisibleChange: (Boolean) -> Unit = {}
) {
    val state by vm.uiState.collectAsState()
    if (!state.runtimeNavigationEnabled) {
        BlurScreenScaffold(
            blurConfig = state.blurConfig,
            containerColor = appPageBackgroundColor(uiSurfaceColor(MaterialTheme.colorScheme.surface)),
            topBar = {
                AppTopBar(
                    title = stringResource(R.string.build_external_modules_title),
                    enableBlur = state.blurEnabled
                )
            }
        ) { topBarHeight ->
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(horizontal = AbkScreenHorizontalPadding),
                contentPadding = PaddingValues(
                    top = topBarHeight + 10.dp,
                    bottom = outerPadding.calculateBottomPadding() + 24.dp
                )
            ) {
                item { BuildModuleRepositoryEditor(vm, state) }
            }
        }
        return
    }

    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val motionScheme = MaterialTheme.motionScheme
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showRepositorySettings by rememberSaveable { mutableStateOf(false) }
    val repositoryPageTransition = rememberChildPageOverlayTransition(
        visible = showRepositorySettings,
        label = "runtime-module-repository-settings"
    )
    var pendingInstallModule by remember { mutableStateOf<MergedRuntimeCatalogModule?>(null) }
    var installDialogVisible by remember { mutableStateOf(false) }
    var installRunning by remember { mutableStateOf(false) }
    var installSuccess by remember { mutableStateOf<Boolean?>(null) }
    var installLog by remember { mutableStateOf<List<String>>(emptyList()) }
    val mergedModulesState by produceState(
        initialValue = ModuleListComputation<MergedRuntimeCatalogModule>(
            loading = state.runtimeModuleRepositories.isNotEmpty()
        ),
        key1 = state.runtimeModuleRepositories
    ) {
        if (state.runtimeModuleRepositories.isEmpty()) {
            value = ModuleListComputation(items = emptyList(), loading = false)
            return@produceState
        }
        value = ModuleListComputation(loading = true)
        val merged = withContext(Dispatchers.Default) {
            mergeRuntimeCatalogModules(state.runtimeModuleRepositories)
        }
        value = ModuleListComputation(items = merged, loading = false)
    }
    val mergedModules = mergedModulesState.items
    val filteredModulesState by produceState(
        initialValue = ModuleListComputation<MergedRuntimeCatalogModule>(
            loading = mergedModulesState.loading
        ),
        key1 = mergedModulesState,
        key2 = searchQuery
    ) {
        if (mergedModulesState.loading) {
            value = ModuleListComputation(loading = true)
            return@produceState
        }
        value = ModuleListComputation(loading = true)
        val filtered = withContext(Dispatchers.Default) {
            if (searchQuery.isBlank()) {
                mergedModules
            } else {
                mergedModules.filter { it.matchesQuery(searchQuery) }
            }
        }
        value = ModuleListComputation(items = filtered, loading = false)
    }
    val filteredModules = filteredModulesState.items
    val listComputing = mergedModulesState.loading

    fun closeRepositorySettings() {
        showRepositorySettings = false
    }

    val childPageBack = rememberChildPageBackController(
        enabled = showRepositorySettings,
        predictiveBackEnabled = state.predictiveBackEnabled,
        onBack = ::closeRepositorySettings,
    )

    fun openRepositorySettings() {
        childPageBack.resetProgress()
        showRepositorySettings = true
    }

    ObserveChildPageVisibility(
        transition = repositoryPageTransition,
        onVisibleChange = onRepositoryPageVisibleChange,
        onAfterExitAnimation = { childPageBack.resetProgress() }
    )

    fun appendInstallLog(line: String) {
        installLog = installLog + line
    }

    fun startInstall(module: MergedRuntimeCatalogModule) {
        if (installRunning) return
        pendingInstallModule = null
        installDialogVisible = true
        installRunning = true
        installSuccess = null
        installLog = listOf(
            "$ module install",
            "name: ${module.module.name}",
            "source: ${module.module.zipUrl}",
            "",
            runtimeRepoDownloadingLabel(context)
        )
        scope.launch {
            val downloadName = module.module.downloadFileName()
            val downloadResult = withContext(Dispatchers.IO) {
                DownloadUtils.downloadRuntimeModuleAsset(
                    context = context,
                    token = null,
                    url = module.module.zipUrl,
                    name = downloadName,
                    sizeBytes = 0L,
                    runId = RUNTIME_MODULE_DOWNLOAD_RUN_ID,
                    runTitle = module.sources.firstOrNull().orEmpty().ifBlank {
                        runtimeRepoUnknownSourceLabel(context)
                    },
                    downloadDirectoryPath = state.downloadDirectory,
                    downloadThreadCount = state.downloadThreadCount
                )
            }
            val downloadedFile = downloadResult.artifacts.firstOrNull()?.filePath?.let(::File)
            if (downloadedFile == null || !downloadedFile.exists()) {
                installRunning = false
                installSuccess = false
                installLog = installLog + listOf(
                    "",
                    downloadResult.errorMessage ?: runtimeRepoDownloadFailedLabel(context)
                )
                return@launch
            }

            appendInstallLog("file: ${downloadedFile.absolutePath}")
            appendInstallLog(context.getString(R.string.runtime_wait_root_shell))
            val result = withContext(Dispatchers.IO) {
                if (!RootUtils.refreshRootState()) {
                    RootUtils.ShellResult(false, listOf(context.getString(R.string.runtime_manager_inactive)))
                } else {
                    RootUtils.installModule(downloadedFile.absolutePath) { line ->
                        scope.launch(Dispatchers.Main.immediate) {
                            appendInstallLog(line)
                        }
                    }
                }
            }
            installRunning = false
            installSuccess = result.success
            installLog = listOf(
                "$ module install ${downloadedFile.name}",
                "file: ${downloadedFile.absolutePath}",
                ""
            ) + result.output.ifEmpty {
                listOf(
                    if (result.success) {
                        context.getString(R.string.runtime_module_install_done_no_output)
                    } else {
                        context.getString(R.string.runtime_module_install_failed_no_log)
                    }
                )
            }
            if (result.success) vm.refreshAbkRuntimeStatus()
        }
    }

    DisposableEffect(Unit) {
        onDispose { onRepositoryPageVisibleChange(false) }
    }

    pendingInstallModule?.let { merged ->
        RuntimeRepositoryInstallConfirmDialog(
            module = merged,
            onDismiss = { pendingInstallModule = null },
            onConfirm = { startInstall(merged) }
        )
    }

    if (installDialogVisible) {
        RuntimeRepositoryInstallDialog(
            running = installRunning,
            success = installSuccess,
            logLines = installLog,
            onClose = { if (!installRunning) installDialogVisible = false },
            onReboot = {
                if (!installRunning) {
                    scope.launch(Dispatchers.IO) { RootUtils.reboot() }
                }
            }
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
                    title = runtimeRepoTitleLabel(context),
                    scrollBehavior = scrollBehavior,
                    enableBlur = state.blurEnabled,
                    actions = {
                        AppIconButton(onClick = ::openRepositorySettings) {
                            Icon(
                                Icons.Default.Dns,
                                contentDescription = runtimeRepoConfigureLabel(context)
                            )
                        }
                    }
                )
            }
        ) { topBarHeight ->
            RuntimeModuleRepositoryListContent(
                topBarHeight = topBarHeight,
                modules = filteredModules,
                totalModules = mergedModules.size,
                computing = listComputing,
                repositories = state.runtimeModuleRepositories,
                refreshing = state.refreshingRuntimeModuleRepositoryIds.isNotEmpty(),
                searchQuery = searchQuery,
                onSearchQueryChange = { searchQuery = it },
                onOpenRepositorySettings = ::openRepositorySettings,
                onOpenModule = { module ->
                    val url = module.module.preferredOpenUrl()
                    if (url.isBlank()) {
                        Toast.makeText(context, context.getString(R.string.module_repo_open_failed), Toast.LENGTH_SHORT).show()
                    } else {
                        runCatching { uriHandler.openUri(url) }
                            .onFailure {
                                Toast.makeText(context, context.getString(R.string.module_repo_open_failed), Toast.LENGTH_SHORT).show()
                            }
                    }
                },
                onInstallModule = { module ->
                    if (module.module.zipUrl.isBlank()) {
                        Toast.makeText(context, runtimeRepoNoZipLabel(context), Toast.LENGTH_SHORT).show()
                    } else {
                        pendingInstallModule = module
                    }
                },
                scrollBehavior = scrollBehavior,
                bottomPadding = outerPadding.calculateBottomPadding()
            )
        }

        repositoryPageTransition.AnimatedVisibility(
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

        repositoryPageTransition.AnimatedVisibility(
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
                ModuleRepositoryPageBackground(
                    backgroundUri = state.customBackgroundUri,
                    backgroundImageEnabled = state.backgroundImageEnabled
                )
                BlurScreenScaffold(
                    blurConfig = state.blurConfig,
                    containerColor = Color.Transparent,
                    topBar = {
                        AppTopBar(
                            title = runtimeRepoCentralLabel(context),
                            navigationIcon = {
                                AppIconButton(onClick = childPageBack::requestDismiss) {
                                    Icon(Icons.Default.ArrowBack, contentDescription = stringResource(R.string.module_repo_back))
                                }
                            },
                            enableBlur = state.blurEnabled
                        )
                    }
                ) { topBarHeight ->
                    RuntimeModuleRepositorySettingsPage(
                        topBarHeight = topBarHeight,
                        repositories = state.runtimeModuleRepositories,
                        refreshingRepositoryIds = state.refreshingRuntimeModuleRepositoryIds,
                        onAddRepository = vm::addRuntimeModuleRepository,
                        onRefreshAll = vm::refreshAllRuntimeModuleRepositories,
                        onRefreshRepository = vm::refreshRuntimeModuleRepository,
                        onDeleteRepository = vm::deleteRuntimeModuleRepository
                    )
                }
            }
        }
    }
}

@Composable
private fun RuntimeModuleRepositoryListContent(
    topBarHeight: Dp,
    modules: List<MergedRuntimeCatalogModule>,
    totalModules: Int,
    computing: Boolean,
    repositories: List<RuntimeModuleRepository>,
    refreshing: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onOpenRepositorySettings: () -> Unit,
    onOpenModule: (MergedRuntimeCatalogModule) -> Unit,
    onInstallModule: (MergedRuntimeCatalogModule) -> Unit,
    scrollBehavior: androidx.compose.material3.TopAppBarScrollBehavior,
    bottomPadding: Dp
) {
    val showInitialLoading = computing || (refreshing && totalModules == 0 && searchQuery.isBlank())
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection)
            .padding(horizontal = AbkScreenHorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(top = topBarHeight + 10.dp, bottom = bottomPadding + 24.dp)
    ) {
        item(key = "search") {
            CompactModuleSearchField(
                value = searchQuery,
                onValueChange = onSearchQueryChange
            )
        }

        if (refreshing && !showInitialLoading) {
            item(key = "refreshing") {
                AbkInlineLoadingPill(
                    text = stringResource(R.string.module_repo_building_list),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        if (showInitialLoading) {
            item(key = "initial-loading") {
                ModuleRepositoryInitialLoading()
            }
        } else if (modules.isEmpty()) {
            item(key = "empty") {
                RuntimeModuleRepositoryEmptyState(
                    totalModules = totalModules,
                    repositoryCount = repositories.size,
                    hasQuery = searchQuery.isNotBlank(),
                    onOpenRepositorySettings = onOpenRepositorySettings
                )
            }
        } else {
            items(
                items = modules,
                key = { merged ->
                    "${merged.module.id.trim().lowercase().ifBlank { merged.module.name.trim().lowercase() }}-${merged.sources.joinToString("|")}"
                }
            ) { merged ->
                RuntimeModuleRepositoryListItem(
                    merged = merged,
                    onOpen = { onOpenModule(merged) },
                    onInstall = { onInstallModule(merged) }
                )
            }
        }
    }
}

@Composable
private fun ModuleRepositoryInitialLoading() {
    AbkInlineLoadingPill(
        text = stringResource(R.string.module_repo_building_list),
        modifier = Modifier.padding(vertical = 48.dp),
        compact = false
    )
}

@Composable
private fun RuntimeModuleRepositoryEmptyState(
    totalModules: Int,
    repositoryCount: Int,
    hasQuery: Boolean,
    onOpenRepositorySettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = Icons.Default.Extension,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(38.dp)
        )
        Text(
            text = when {
                hasQuery -> stringResource(R.string.module_repo_no_matching)
                repositoryCount == 0 -> runtimeRepoEmptyTitleLabel(LocalContext.current)
                totalModules == 0 -> runtimeRepoEmptyDescLabel(LocalContext.current)
                else -> stringResource(R.string.module_repo_no_display)
            },
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        AppTextButton(onClick = onOpenRepositorySettings) {
            Icon(Icons.Default.Dns, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(runtimeRepoManageLabel(LocalContext.current))
        }
    }
}

@Composable
private fun RuntimeModuleRepositoryListItem(
    merged: MergedRuntimeCatalogModule,
    onOpen: () -> Unit,
    onInstall: () -> Unit
) {
    val context = LocalContext.current
    val module = merged.module
    val shape = RoundedCornerShape(8.dp)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .blurredCardBackground(shape),
        shape = shape,
        colors = CardDefaults.cardColors(
            containerColor = blurredCardSurfaceColor(MaterialTheme.colorScheme.surfaceContainer)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = module.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = module.metaLine()
                    if (meta.isNotBlank()) {
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                if (merged.sources.size > 1) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            Icons.Default.Source,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = merged.sources.size.toString(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (module.description.isNotBlank()) {
                Text(
                    text = module.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                ModuleTagChip(label = module.id.ifBlank { module.name }, maxWidth = 170.dp)
                module.minApi?.let { ModuleTagChip(label = "API >= $it", secondary = true) }
                module.maxApi?.let { ModuleTagChip(label = "API <= $it", secondary = true) }
                if (module.verified) {
                    ModuleTagChip(label = runtimeRepoVerifiedLabel(LocalContext.current), secondary = true)
                }
                if (merged.sources.size > 1) {
                    ModuleTagChip(label = stringResource(R.string.module_repo_source_count, merged.sources.size), secondary = true)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CompactModuleActionButton(
                    icon = Icons.Default.OpenInBrowser,
                    contentDescription = context.getString(R.string.module_repo_open_repo),
                    onClick = onOpen
                )
                Spacer(Modifier.width(6.dp))
                CompactModuleActionButton(
                    icon = Icons.Default.UploadFile,
                    contentDescription = context.getString(R.string.runtime_install_module),
                    enabled = module.zipUrl.isNotBlank(),
                    onClick = onInstall
                )
            }
        }
    }
}

@Composable
private fun CompactModuleSearchField(
    value: String,
    onValueChange: (String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp),
        shape = RoundedCornerShape(14.dp),
        color = Color.Transparent,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.outline.copy(alpha = 0.72f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(10.dp))
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (value.isBlank()) {
                    Text(
                        text = stringResource(R.string.module_repo_search),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun CompactModuleActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(width = 42.dp, height = 36.dp),
        shape = RoundedCornerShape(18.dp),
        color = colors.secondaryContainer.copy(alpha = if (enabled) 0.82f else 0.44f),
        contentColor = if (enabled) colors.onSecondaryContainer else colors.onSurfaceVariant
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

@Composable
private fun ModuleTagChip(
    label: String,
    secondary: Boolean = false,
    maxWidth: Dp = 140.dp
) {
    val color = if (secondary) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.primary
    }
    val contentColor = if (secondary) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onPrimary
    }
    Surface(
        shape = RoundedCornerShape(5.dp),
        color = color.copy(alpha = if (secondary) 0.78f else 0.88f),
        contentColor = contentColor
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .widthIn(max = maxWidth)
                .padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun RuntimeModuleRepositorySettingsPage(
    topBarHeight: Dp,
    repositories: List<RuntimeModuleRepository>,
    refreshingRepositoryIds: Set<String>,
    onAddRepository: (String) -> Unit,
    onRefreshAll: () -> Unit,
    onRefreshRepository: (String) -> Unit,
    onDeleteRepository: (String) -> Unit
) {
    val refreshAllPresentation = rememberAbkInteractiveRefreshPresentation(
        loading = refreshingRepositoryIds.isNotEmpty()
    )
    var repositoryUrl by rememberSaveable { mutableStateOf("") }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AbkScreenHorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Spacer(Modifier.height(topBarHeight))
        AppSectionCard(
            title = runtimeRepoCentralLabel(LocalContext.current),
            subtitle = runtimeRepoCentralDescLabel(LocalContext.current),
            icon = Icons.Default.Dns
        ) {
            OutlinedTextField(
                colors = appFieldColors(),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                value = repositoryUrl,
                onValueChange = { repositoryUrl = it },
                label = { Text(runtimeRepoUrlLabel(LocalContext.current)) },
                placeholder = { Text("https://example.com/modules.json") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppButton(
                    onClick = {
                        onAddRepository(repositoryUrl)
                        repositoryUrl = ""
                    },
                    enabled = repositoryUrl.isNotBlank(),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                ) {
                    Icon(Icons.Default.Add, null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.add))
                }
                AppOutlinedButton(
                    onClick = {
                        refreshAllPresentation.beginRefresh()
                        onRefreshAll()
                    },
                    enabled = repositories.isNotEmpty(),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                ) {
                    Icon(Icons.Default.Refresh, null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.refresh_all))
                }
            }
        }

        if (repositories.isEmpty()) {
            AppSectionCard(
                title = runtimeRepoEmptyTitleLabel(LocalContext.current),
                subtitle = runtimeRepoEmptyDescLabel(LocalContext.current),
                icon = Icons.Default.Extension
            ) {
                Text(
                    text = runtimeRepoCentralDescLabel(LocalContext.current),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else if (refreshAllPresentation.showLoading) {
            AbkInlineLoadingPill(
                text = stringResource(R.string.module_repo_building_list),
                modifier = Modifier.fillMaxWidth(),
                compact = false
            )
        } else {
            repositories.forEach { repository ->
                RuntimeModuleRepositoryCard(
                    repository = repository,
                    refreshing = repository.id in refreshingRepositoryIds,
                    onRefresh = { onRefreshRepository(repository.id) },
                    onDelete = { onDeleteRepository(repository.id) }
                )
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun RuntimeModuleRepositoryCard(
    repository: RuntimeModuleRepository,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    onDelete: () -> Unit
) {
    val refreshPresentation = rememberAbkInteractiveRefreshPresentation(loading = refreshing)
    AppSectionCard(
        title = repository.name.ifBlank { repository.url },
        subtitle = repository.url,
        icon = Icons.Default.Dns
    ) {
        Crossfade(targetState = refreshPresentation.showLoading, label = "runtime-repo-card-refresh") { showingLoading ->
            if (showingLoading) {
                AbkInlineLoadingPill(
                    text = stringResource(R.string.module_repo_refreshing_repository),
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AppStatusChip(
                            label = stringResource(R.string.module_repo_module_count, repository.modules.size),
                            icon = Icons.Default.Extension,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (repository.skippedCount > 0) {
                            AppStatusChip(
                                label = stringResource(R.string.module_repo_skipped_count, repository.skippedCount),
                                icon = Icons.Default.Link,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    repository.error?.let {
                        Text(
                            text = it,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    val indexUrl = repository.indexJsonUrl.ifBlank { repository.url }
                    Text(
                        text = indexUrl,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppOutlinedButton(
                            onClick = {
                                refreshPresentation.beginRefresh()
                                onRefresh()
                            },
                            enabled = !refreshing,
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                        ) {
                            Icon(Icons.Default.Refresh, null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.refresh))
                        }
                        AppOutlinedButton(
                            onClick = onDelete,
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                        ) {
                            Icon(Icons.Default.Delete, null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.delete))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RuntimeRepositoryInstallConfirmDialog(
    module: MergedRuntimeCatalogModule,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val context = LocalContext.current
    AppDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.UploadFile, null) },
        title = { Text(runtimeRepoConfirmInstallTitle(context)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = module.module.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                module.module.metaLine().takeIf { it.isNotBlank() }?.let { meta ->
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = "${context.getString(R.string.runtime_source)}: ${
                        module.sources.firstOrNull() ?: runtimeRepoUnknownSourceLabel(context)
                    }",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = module.module.zipUrl,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
                if (module.module.description.isNotBlank()) {
                    Text(
                        text = module.module.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = context.getString(R.string.runtime_confirm_flash_module_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            AppButton(onClick = onConfirm) {
                Icon(Icons.Default.UploadFile, null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(4.dp))
                Text(context.getString(R.string.runtime_install_module))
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
private fun RuntimeRepositoryInstallDialog(
    running: Boolean,
    success: Boolean?,
    logLines: List<String>,
    onClose: () -> Unit,
    onReboot: () -> Unit
) {
    val terminalScroll = rememberScrollState()
    val colorScheme = MaterialTheme.colorScheme
    val isLightTheme = colorScheme.surface.luminance() > 0.5f
    val terminalContainer = if (isLightTheme) {
        colorScheme.surfaceContainerHighest
    } else {
        colorScheme.surfaceContainerLowest
    }

    LaunchedEffect(logLines.size) {
        terminalScroll.animateScrollTo(terminalScroll.maxValue)
    }

    AppDialog(
        onDismissRequest = { if (!running) onClose() },
        icon = {
            when {
                running -> AppSpinner(modifier = Modifier.size(24.dp))
                success == true -> Icon(Icons.Default.CheckCircle, null, tint = colorScheme.primary)
                success == false -> Icon(Icons.Default.Error, null, tint = colorScheme.error)
                else -> Icon(Icons.Default.UploadFile, null)
            }
        },
        title = {
            Text(
                if (running) {
                    stringResource(R.string.runtime_installing_module)
                } else {
                    stringResource(R.string.runtime_install_module)
                }
            )
        },
        text = {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 190.dp, max = 360.dp),
                shape = RoundedCornerShape(12.dp),
                color = terminalContainer,
                contentColor = colorScheme.onSurface,
                border = BorderStroke(1.dp, colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(terminalScroll)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    logLines.ifEmpty { listOf(stringResource(R.string.runtime_waiting_output)) }.forEach { line ->
                        Text(
                            text = line,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = if (line.startsWith("$")) colorScheme.primary else colorScheme.onSurface
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (running) {
                AppTextButton(onClick = {}, enabled = false) {
                    Text(stringResource(R.string.runtime_running))
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppTextButton(onClick = onClose) {
                        Text(stringResource(R.string.close))
                    }
                    if (success == true) {
                        AppButton(
                            onClick = onReboot,
                            colors = ButtonDefaults.buttonColors(containerColor = colorScheme.error)
                        ) {
                            Icon(Icons.Default.RestartAlt, null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.runtime_reboot))
                        }
                    }
                }
            }
        }
    )
}

@Composable
private fun ModuleRepositoryPageBackground(
    backgroundUri: String?,
    backgroundImageEnabled: Boolean
) {
    AppPageBackground(
        backgroundUri = backgroundUri,
        backgroundImageEnabled = backgroundImageEnabled
    )
}

private data class MergedRuntimeCatalogModule(
    val module: RuntimeModuleCatalogItem,
    val sources: List<String>
)

private fun mergeRuntimeCatalogModules(repositories: List<RuntimeModuleRepository>): List<MergedRuntimeCatalogModule> =
    repositories
        .flatMap { repository ->
            repository.modules.map { module -> repository.name.ifBlank { repository.url } to module }
        }
        .groupBy { (_, module) -> module.id.trim().lowercase().ifBlank { module.name.trim().lowercase() } }
        .values
        .map { entries ->
            MergedRuntimeCatalogModule(
                module = entries.first().second,
                sources = entries.map { it.first }.distinct()
            )
        }
        .sortedBy { it.module.name.lowercase() }

private fun MergedRuntimeCatalogModule.matchesQuery(query: String): Boolean {
    val cleanQuery = query.trim()
    if (cleanQuery.isBlank()) return true
    val module = module
    return listOf(
        module.id,
        module.name,
        module.version,
        module.author,
        module.description,
        module.support,
        module.website,
        module.zipUrl,
        sources.joinToString(" ")
    ).any { it.contains(cleanQuery, ignoreCase = true) }
}

@Composable
private fun RuntimeModuleCatalogItem.metaLine(): String =
    listOfNotNull(
        version.takeIf { it.isNotBlank() }?.let { stringResource(R.string.module_repo_version, it) },
        author.takeIf { it.isNotBlank() }?.let { stringResource(R.string.runtime_module_author, it) }
    ).joinToString("\n")

private fun RuntimeModuleCatalogItem.preferredOpenUrl(): String =
    support.takeIf { it.isNotBlank() }
        ?: website.takeIf { it.isNotBlank() }
        ?: donate.takeIf { it.isNotBlank() }
        ?: zipUrl

private fun String.repoName(): String =
    trim()
        .trimEnd('/')
        .removeSuffix(".git")
        .substringAfterLast('/')
        .ifBlank { trim().trimEnd('/').substringAfterLast('/') }

private fun runtimeRepoTitleLabel(context: Context): String =
    when (LocaleHelper.getLanguage(context)) {
        LocaleHelper.LANG_ZH -> "普通模块仓库"
        LocaleHelper.LANG_RU -> "Репозиторий обычных модулей"
        else -> "Standard Module Repo"
    }

private fun runtimeRepoConfigureLabel(context: Context): String =
    when (LocaleHelper.getLanguage(context)) {
        LocaleHelper.LANG_ZH -> "配置普通模块仓库"
        LocaleHelper.LANG_RU -> "Настроить репозитории обычных модулей"
        else -> "Configure standard module repositories"
    }

private fun runtimeRepoCentralLabel(context: Context): String =
    when (LocaleHelper.getLanguage(context)) {
        LocaleHelper.LANG_ZH -> "普通模块中央仓库"
        LocaleHelper.LANG_RU -> "Центральный репозиторий обычных модулей"
        else -> "Standard module central repository"
    }

private fun runtimeRepoCentralDescLabel(context: Context): String =
    when (LocaleHelper.getLanguage(context)) {
        LocaleHelper.LANG_ZH -> "添加符合 Magisk 标准 JSON 格式的普通模块仓库。"
        LocaleHelper.LANG_RU -> "Добавьте репозиторий обычных модулей в стандартном формате JSON Magisk."
        else -> "Add standard module repositories that expose the Magisk JSON format."
    }

private fun runtimeRepoUrlLabel(context: Context): String =
    when (LocaleHelper.getLanguage(context)) {
        LocaleHelper.LANG_ZH -> "普通模块仓库链接"
        LocaleHelper.LANG_RU -> "Ссылка на репозиторий обычных модулей"
        else -> "Standard module repository URL"
    }

private fun runtimeRepoEmptyTitleLabel(context: Context): String =
    when (LocaleHelper.getLanguage(context)) {
        LocaleHelper.LANG_ZH -> "暂无普通模块仓库"
        LocaleHelper.LANG_RU -> "Нет репозиториев обычных модулей"
        else -> "No standard module repositories"
    }

private fun runtimeRepoEmptyDescLabel(context: Context): String =
    when (LocaleHelper.getLanguage(context)) {
        LocaleHelper.LANG_ZH -> "添加普通模块仓库后，模块会在这里合并展示并支持下载安装。"
        LocaleHelper.LANG_RU -> "После добавления репозитория обычных модулей они будут показаны здесь и смогут скачиваться для установки."
        else -> "After adding a standard module repository, modules are merged here and can be downloaded for installation."
    }

private fun runtimeRepoManageLabel(context: Context): String =
    when (LocaleHelper.getLanguage(context)) {
        LocaleHelper.LANG_ZH -> "管理普通模块仓库"
        LocaleHelper.LANG_RU -> "Управление репозиториями обычных модулей"
        else -> "Manage standard module repositories"
    }

private fun runtimeRepoDownloadingLabel(context: Context): String =
    when (LocaleHelper.getLanguage(context)) {
        LocaleHelper.LANG_ZH -> "正在下载模块..."
        LocaleHelper.LANG_RU -> "Скачивание модуля…"
        else -> "Downloading module..."
    }

private fun runtimeRepoDownloadFailedLabel(context: Context): String =
    when (LocaleHelper.getLanguage(context)) {
        LocaleHelper.LANG_ZH -> "模块下载失败"
        LocaleHelper.LANG_RU -> "Не удалось скачать модуль"
        else -> "Module download failed"
    }

private fun runtimeRepoUnknownSourceLabel(context: Context): String =
    when (LocaleHelper.getLanguage(context)) {
        LocaleHelper.LANG_ZH -> "未知来源"
        LocaleHelper.LANG_RU -> "Неизвестный источник"
        else -> "Unknown source"
    }

private fun runtimeRepoNoZipLabel(context: Context): String =
    when (LocaleHelper.getLanguage(context)) {
        LocaleHelper.LANG_ZH -> "该模块仓库项没有可安装的 ZIP 链接"
        LocaleHelper.LANG_RU -> "У этой записи репозитория нет ZIP для установки"
        else -> "This repository entry does not expose an installable ZIP URL"
    }

private fun runtimeRepoVerifiedLabel(context: Context): String =
    when (LocaleHelper.getLanguage(context)) {
        LocaleHelper.LANG_ZH -> "已验证"
        LocaleHelper.LANG_RU -> "Проверен"
        else -> "Verified"
    }

private fun runtimeRepoConfirmInstallTitle(context: Context): String =
    when (LocaleHelper.getLanguage(context)) {
        LocaleHelper.LANG_ZH -> "确认下载安装"
        LocaleHelper.LANG_RU -> "Подтвердить скачивание и установку"
        else -> "Confirm download and install"
    }
