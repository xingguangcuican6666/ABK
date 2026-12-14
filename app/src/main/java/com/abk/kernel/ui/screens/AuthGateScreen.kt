package com.abk.kernel.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import com.abk.kernel.viewmodel.MainUiState
import com.abk.kernel.data.repository.Result
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abk.kernel.R
import com.abk.kernel.ui.components.AppButton
import com.abk.kernel.ui.components.AppDialog
import com.abk.kernel.ui.components.AppHeroCard
import com.abk.kernel.ui.components.AppIconButton
import com.abk.kernel.ui.components.AppOutlinedButton
import com.abk.kernel.ui.components.AppSectionCard
import com.abk.kernel.ui.components.AppSpinner
import com.abk.kernel.ui.components.AppStatusChip
import com.abk.kernel.ui.components.AppTextButton
import com.abk.kernel.ui.components.ShimmerLinearProgress
import com.abk.kernel.ui.theme.LocalUiSurfaceAlpha
import com.abk.kernel.viewmodel.AuthStep
import com.abk.kernel.viewmodel.MainViewModel
import dev.abk.ui.AbkButton
import dev.abk.ui.AbkContours
import dev.abk.ui.AbkPanel
import dev.abk.ui.AbkProgress
import dev.abk.ui.AbkTextButton
import kotlin.math.pow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val OOBE_SKIP_LOADING_DELAY_MS = 320L
private const val OOBE_SKIP_EXIT_DELAY_MS = 280L
private const val OOBE_SKIP_BACK_VISUAL_EXPONENT = 1.8f
private const val OOBE_SKIP_BACK_SCALE_DELTA = 0.09f
private val OOBE_SKIP_MAX_CORNER = 32.dp

@Composable
fun OobeScreen(vm: MainViewModel) {
    val state by vm.uiState.collectAsState()
    val scope = rememberCoroutineScope()
    var skipInFlight by remember { mutableStateOf(false) }
    var skipExitStarted by remember { mutableStateOf(false) }
    val motionScheme = MaterialTheme.motionScheme
    val animatedSkipExitProgress by animateFloatAsState(
        targetValue = if (skipExitStarted) 1f else 0f,
        animationSpec = motionScheme.fastSpatialSpec(),
        label = "oobe-skip-exit-progress"
    )
    val visualSkipExitProgress = animatedSkipExitProgress
        .coerceIn(0f, 1f)
        .pow(OOBE_SKIP_BACK_VISUAL_EXPONENT)
    val density = LocalDensity.current

    fun requestSkip() {
        if (skipInFlight) return
        skipInFlight = true
        scope.launch {
            delay(OOBE_SKIP_LOADING_DELAY_MS)
            skipExitStarted = true
            delay(OOBE_SKIP_EXIT_DELAY_MS)
            vm.skipOobe()
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        val exitWidthPx = with(density) { maxWidth.toPx() }
        val exitCorner = with(density) {
            (OOBE_SKIP_MAX_CORNER.toPx() * visualSkipExitProgress).toDp()
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = exitWidthPx * animatedSkipExitProgress
                    scaleX = 1f - OOBE_SKIP_BACK_SCALE_DELTA * visualSkipExitProgress
                    scaleY = 1f - OOBE_SKIP_BACK_SCALE_DELTA * visualSkipExitProgress
                    alpha = 1f - 0.08f * visualSkipExitProgress
                    shape = RoundedCornerShape(exitCorner)
                    clip = visualSkipExitProgress > 0.01f
                }
        ) {
            AnimatedContent(
                targetState = state.authStep,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = { onboardingSlide(targetState.ordinal > initialState.ordinal) },
                label = "onboarding-step"
            ) { step ->
                when (step) {
                    AuthStep.INTRO -> OobeIntroScreen(
                        loggedIn = state.isLoggedIn,
                        skipping = skipInFlight,
                        onContinue = {
                            if (!skipInFlight) {
                                if (state.isLoggedIn) {
                                    vm.openBuildOobe()
                                } else {
                                    vm.continueOobeToLogin()
                                }
                            }
                        },
                        onSkip = ::requestSkip
                    )
                    AuthStep.LOGIN -> LoginScreen(
                        isLoading = state.isLoading,
                        userCode = state.userCode,
                        verificationUri = state.verificationUri,
                        isPolling = state.isPollingToken,
                        error = state.error,
                        onLogin = { if (!skipInFlight) vm.startDeviceFlow() },
                        onSkip = ::requestSkip,
                        skipInFlight = skipInFlight,
                        onClearError = { vm.clearError() }
                    )
                    AuthStep.WORKSPACE -> WorkspaceSetupScreen(
                        state = state, skipping = skipInFlight, onSkip = ::requestSkip,
                        onSave = vm::saveWorkspace, onSelect = vm::selectBuildRepository,
                        listBranches = vm::buildBranches, onFork = vm::forkRepo, onClearError = vm::clearError
                    )
                }
            }
        }

        if (skipInFlight) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AppSpinner(Modifier.size(28.dp))
                        Text(
                            text = stringResource(R.string.loading),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun OobeIntroScreen(
    loggedIn: Boolean,
    skipping: Boolean,
    onContinue: () -> Unit,
    onSkip: () -> Unit
) {
    AuthShell(step = 1) {
        val c = MaterialTheme.colorScheme
        AbkContours(1f, Modifier.fillMaxWidth().height(88.dp))
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.oobe_title), style = MaterialTheme.typography.headlineLarge)
            Text(stringResource(R.string.oobe_desc), style = MaterialTheme.typography.bodyLarge,
                color = c.onSurfaceVariant)
        }
        AbkPanel {
            OnboardingFeature(Icons.Default.Code, R.string.oobe_build_title,
                R.string.oobe_build_desc, R.string.oobe_build_detail)
            dev.abk.ui.AbkDivider()
            OnboardingFeature(Icons.Default.CloudDownload, R.string.oobe_flash_title,
                R.string.oobe_flash_desc, R.string.oobe_flash_detail)
        }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            AbkButton(stringResource(if (loggedIn) R.string.oobe_continue_setup else R.string.login_github),
                onContinue, Modifier.fillMaxWidth(), enabled = !skipping)
            AbkTextButton(stringResource(R.string.oobe_skip_for_now), onSkip, enabled = !skipping)
        }
    }
}

@Composable
private fun OnboardingFeature(
    icon: androidx.compose.ui.graphics.vector.ImageVector, title: Int, description: Int, detail: Int
) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, null, Modifier.padding(top = 16.dp).size(20.dp), tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            dev.abk.ui.AbkDisclosure(stringResource(title), open, { open = it }) {
                Text(stringResource(detail), style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(bottom = 8.dp))
            }
            Text(stringResource(description), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 10.dp))
        }
    }
}

// ── Root Check ────────────────────────────────────────────────────────────────

@Composable
private fun RootCheckScreen(isLoading: Boolean, onRequestRoot: () -> Unit) {
    AuthShell(step = 1) {
        AppHeroCard(
            title = stringResource(R.string.root_check_title),
            subtitle = stringResource(R.string.root_check_desc),
            icon = Icons.Default.AdminPanelSettings,
            badge = {
                AppStatusChip(
                    label = stringResource(R.string.root_required_badge),
                    icon = Icons.Default.Lock,
                    color = MaterialTheme.colorScheme.tertiary
                )
            }
        )
        AppSectionCard(
            title = stringResource(R.string.root_local_capability_title),
            subtitle = stringResource(R.string.root_local_capability_desc),
            icon = Icons.Default.Security
        ) {
            Text(
                stringResource(R.string.root_after_auth_flow),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        AppButton(
            onClick = onRequestRoot,
            enabled = !isLoading,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
        ) {
            if (isLoading) {
                AppSpinner(Modifier.size(24.dp))
            } else {
                Icon(Icons.Default.Lock, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.grant_root))
            }
        }
    }
}

// ── Login ─────────────────────────────────────────────────────────────────────

@Composable
internal fun LoginScreen(
    isLoading: Boolean,
    userCode: String?,
    verificationUri: String?,
    isPolling: Boolean,
    error: String?,
    onLogin: () -> Unit,
    onSkip: () -> Unit,
    skipInFlight: Boolean,
    onClearError: () -> Unit
) {
    val context = LocalContext.current
    var showConsentDialog by remember { mutableStateOf(false) }

    if (showConsentDialog) {
        AppDialog(
            onDismissRequest = { showConsentDialog = false },
            icon = { Icon(Icons.Default.VerifiedUser, null) },
            title = { Text(stringResource(R.string.github_auth_title)) },
            text = {
                Text(stringResource(R.string.github_auth_desc))
            },
            confirmButton = {
                AppButton(onClick = {
                    showConsentDialog = false
                    onLogin()
                }) { Text(stringResource(R.string.confirm)) }
            },
            dismissButton = {
                AppTextButton(onClick = { showConsentDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    AuthShell(step = 2) {
        AppHeroCard(
            title = stringResource(R.string.login_title),
            subtitle = stringResource(R.string.login_desc),
            icon = Icons.Default.Code,
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
            badge = {
                AppStatusChip(
                    label = if (isPolling) {
                        stringResource(R.string.github_waiting_confirm)
                    } else {
                        stringResource(R.string.github_auth_required)
                    },
                    icon = if (isPolling) Icons.Default.Sync else Icons.Default.VerifiedUser,
                    color = if (isPolling) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary
                )
            }
        )

        AnimatedVisibility(userCode != null) {
            userCode?.let { code ->
                DeviceCodeCard(
                    code = code,
                    verificationUri = verificationUri ?: "https://github.com/login/device",
                    isPolling = isPolling,
                    context = context
                )
            }
        }

        if (error != null) {
            ErrorCard(error = error, onClearError = onClearError)
        }

        if (userCode == null) {
            AppButton(
                onClick = { showConsentDialog = true },
                enabled = !isLoading && !skipInFlight,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
            ) {
                if (isLoading) {
                    AppSpinner(Modifier.size(24.dp))
                } else {
                    Icon(Icons.Default.Code, null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.login_github))
                }
            }
        }

        AppTextButton(onClick = onSkip, enabled = !skipInFlight) {
            Text(stringResource(R.string.oobe_skip_for_now))
        }
    }
}

private fun onboardingSlide(forward: Boolean): ContentTransform {
    val direction = if (forward) 1 else -1
    val enter = slideInHorizontally(tween(320)) { direction * it / 5 } +
        fadeIn(tween(220, delayMillis = 60))
    val exit = slideOutHorizontally(tween(200)) { -direction * it / 8 } + fadeOut(tween(150))
    return enter togetherWith exit
}

@Composable
private fun AuthShell(step: Int, content: @Composable ColumnScope.() -> Unit) {
    val c = MaterialTheme.colorScheme
    val enter = remember(step) { Animatable(0f) }
    var started by remember(step) { mutableStateOf(false) }
    LaunchedEffect(step) {
        started = true
        enter.animateTo(1f, tween(340))
    }
    CompositionLocalProvider(LocalUiSurfaceAlpha provides 1f) {
        Box(Modifier.fillMaxSize().background(c.surface).safeDrawingPadding().imePadding(),
            contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 520.dp).fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("ABK", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                        letterSpacing = 2.sp)
                    Text("0$step  /  03", fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.labelMedium, color = c.primary)
                }
                AbkProgress((if (started) step else step - 1) / 3f)
                if (step > 1) {
                    AbkContours(if (started) step / 3f else 0f, Modifier.fillMaxWidth().height(72.dp)
                        .graphicsLayer {
                            alpha = enter.value
                            scaleY = 0.55f + 0.45f * enter.value
                        })
                }
                Column(Modifier.fillMaxWidth().graphicsLayer {
                    alpha = enter.value
                    translationY = (1f - enter.value) * 14.dp.toPx()
                }, horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp), content = content)
            }
        }
    }
}

@Composable
private fun DeviceCodeCard(
    code: String,
    verificationUri: String,
    isPolling: Boolean,
    context: Context
) {
    var copied by remember(code) { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                stringResource(R.string.auth_code_title),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                stringResource(R.string.auth_code_desc),
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedCard {
                Text(
                    code,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.titleLarge,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppOutlinedButton(onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("user_code", code))
                    copied = true
                }) {
                    Icon(
                        if (copied) Icons.Default.Check else Icons.Default.ContentCopy,
                        null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (copied) stringResource(R.string.copied) else stringResource(R.string.copy))
                }
                AppButton(onClick = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(verificationUri)))
                    }
                }) {
                    Icon(Icons.Default.OpenInBrowser, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.open_browser))
                }
            }
            if (isPolling) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppSpinner(Modifier.size(22.dp))
                    Text(
                        stringResource(R.string.waiting_auth),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
internal fun WorkspaceSetupScreen(
    state: MainUiState,
    skipping: Boolean,
    onSkip: () -> Unit,
    onSave: (String, String, String) -> Unit,
    onSelect: (String, String) -> Unit,
    listBranches: suspend (String) -> Result<List<String>>,
    onFork: () -> Unit,
    onClearError: () -> Unit
) {
    val login = state.user?.login
    val busy = state.repositoryLoading || state.isLoading
    val ready = !busy && !skipping
    val saved = state.workspaces
    val current = state.forkRepo?.takeIf { state.buildOverlay != null && saved.none { w -> w.label == state.buildRepositoryLabel } }
    val firstProject = saved.isEmpty() && current == null
    var editing by rememberSaveable(login) { mutableStateOf(false) }
    val backPreview = com.abk.kernel.ui.components.rememberBackPreview(
        enabled = editing && ready, predictive = state.predictiveBackEnabled
    ) { editing = false; onClearError() }
    var repo by rememberSaveable(login) { mutableStateOf(state.attemptedRepository.orEmpty()) }
    var branch by rememberSaveable(login) { mutableStateOf(state.attemptedBranch.orEmpty()) }
    var name by rememberSaveable(login) { mutableStateOf("") }

    LaunchedEffect(state.repositoryError, state.attemptedRepository) {
        if (state.repositoryError != null && !state.attemptedRepository.isNullOrBlank()) {
            if (repo.trim() != state.attemptedRepository) {
                repo = state.attemptedRepository
                branch = state.attemptedBranch.orEmpty()
                name = saved.find { it.repository == repo && it.branch == branch }?.name.orEmpty()
            }
            editing = true
        }
    }

    AuthShell(step = 3) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val title = when {
                editing -> R.string.project_custom_title
                firstProject -> R.string.project_first
                else -> R.string.oobe_workspace_title
            }
            Text(stringResource(title), style = MaterialTheme.typography.headlineMedium)
            if (!editing && !firstProject) Text(stringResource(R.string.oobe_workspace_desc),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            login?.let { Text("@$it", color = MaterialTheme.colorScheme.primary) }
        }
        if (busy) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AppSpinner(Modifier.size(22.dp))
                Text(stringResource(R.string.oobe_workspace_loading))
            }
        } else {
            AnimatedContent(
                targetState = editing,
                modifier = backPreview,
                transitionSpec = { onboardingSlide(targetState) },
                label = "project-setup"
            ) { showForm ->
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (showForm) {
                        AbkPanel {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                WorkspaceFields(name, repo, branch, { name = it }, { repo = it; branch = "" },
                                    { branch = it }, listBranches)
                                AppButton(onClick = { onSave(repo.trim(), branch.trim(), name.trim()) },
                                    enabled = ready && repo.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                                    Text(stringResource(R.string.workspace_save))
                                }
                            }
                        }
                        AppTextButton(onClick = { editing = false; onClearError() }, enabled = ready) {
                            Text(stringResource(R.string.back))
                        }
                    } else {
                        current?.let { repoInfo ->
                            val workspace = com.abk.kernel.data.model.BuildWorkspace("", repoInfo.fullName, state.buildBranch.orEmpty())
                            WorkspaceRow(workspace, true, onSelect = {
                                if (ready) onSave(workspace.repository, workspace.branch, "")
                            })
                        }
                        saved.forEach { workspace ->
                            WorkspaceRow(workspace, state.buildRepositoryLabel == workspace.label, onSelect = {
                                if (ready) onSelect(workspace.repository, workspace.branch)
                            })
                        }
                        ProjectChoice(R.string.project_quick, R.string.project_quick_desc, Icons.Default.RocketLaunch,
                            primary = true, enabled = ready, onClick = onFork)
                        ProjectChoice(R.string.project_custom, R.string.project_custom_desc, Icons.Default.Tune,
                            primary = false, enabled = ready, onClick = { onClearError(); editing = true })
                    }
                }
            }
            state.error?.let { ErrorCard(it, onClearError) }
        }
        AppTextButton(onClick = onSkip, enabled = ready) {
            Text(stringResource(R.string.oobe_skip_for_now))
        }
    }
}

@Composable
private fun ProjectChoice(
    title: Int, description: Int, icon: androidx.compose.ui.graphics.vector.ImageVector,
    primary: Boolean, enabled: Boolean, onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        reveal.animateTo(1f, tween(320, delayMillis = if (primary) 60 else 145))
    }
    Surface(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().graphicsLayer {
        alpha = reveal.value
        translationY = (1f - reveal.value) * 22.dp.toPx()
        scaleX = 0.97f + 0.03f * reveal.value
        scaleY = scaleX
    },
        shape = MaterialTheme.shapes.extraLarge,
        color = if (primary) colors.primaryContainer else colors.surfaceContainerHigh,
        contentColor = if (primary) colors.onPrimaryContainer else colors.onSurface) {
        Row(Modifier.padding(20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(description), style = MaterialTheme.typography.bodyMedium,
                    color = LocalContentColor.current.copy(alpha = 0.82f))
            }
            Icon(Icons.Default.ChevronRight, null)
        }
    }
}

@Composable
private fun ErrorCard(error: String, onClearError: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Error, null, tint = MaterialTheme.colorScheme.error)
            Spacer(Modifier.width(8.dp))
            Text(
                error,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f)
            )
            AppIconButton(onClick = onClearError) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = stringResource(R.string.close_error),
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}
