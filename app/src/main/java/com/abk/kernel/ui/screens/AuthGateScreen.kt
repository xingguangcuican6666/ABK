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
            when (state.authStep) {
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
                AuthStep.FORK_CHECK -> ForkCheckScreen(
                    isLoading = state.isLoading,
                    hasFork = state.forkRepo != null && state.buildOverlay != null,
                    repositorySwitch = { BuildRepositorySwitch(state, vm::selectBuildRepository, vm::buildBranches) },
                    behindBy = state.behindBy,
                    showSyncDialog = false,
                    error = state.error,
                    onFork = { if (!skipInFlight) vm.forkRepo() },
                    onSync = { if (!skipInFlight) vm.syncFork() },
                    onSkip = ::requestSkip,
                    showSkipAction = true,
                    skipInFlight = skipInFlight,
                    onClearError = { vm.clearError() }
                )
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

@Composable
private fun AuthShell(step: Int, content: @Composable ColumnScope.() -> Unit) {
    val c = MaterialTheme.colorScheme
    val enter = remember(step) { Animatable(0f) }
    LaunchedEffect(step) { enter.animateTo(1f, tween(250)) }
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
                AbkProgress(step / 3f)
                if (step > 1) {
                    AbkContours(enter.value * step / 3f, Modifier.fillMaxWidth().height(72.dp))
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

// ── Fork Check ────────────────────────────────────────────────────────────────

@Composable
internal fun ForkCheckScreen(
    isLoading: Boolean,
    hasFork: Boolean,
    behindBy: Int,
    showSyncDialog: Boolean,
    error: String?,
    onFork: () -> Unit,
    onSync: () -> Unit,
    onSkip: () -> Unit,
    showSkipAction: Boolean = false,
    skipInFlight: Boolean = false,
    repositorySwitch: @Composable () -> Unit = {},
    onClearError: () -> Unit
) {
    if (showSyncDialog) {
        AppDialog(
            onDismissRequest = onSkip,
            icon = { Icon(Icons.Default.Sync, null) },
            title = { Text(stringResource(R.string.sync_title)) },
            text = {
                Text("${stringResource(R.string.sync_desc)}\n\n${stringResource(R.string.sync_behind_commits, behindBy)}")
            },
            confirmButton = {
                AppButton(onClick = onSync) { Text(stringResource(R.string.sync_action)) }
            },
            dismissButton = {
                AppTextButton(onClick = onSkip) { Text(stringResource(R.string.skip)) }
            }
        )
    }

    AuthShell(step = 3) {
        if (isLoading) {
            AppHeroCard(
                title = stringResource(R.string.fork_checking_title),
                subtitle = stringResource(R.string.fork_checking_desc),
                icon = Icons.Default.Sync,
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                badge = {
                    AppStatusChip(
                        label = stringResource(R.string.loading),
                        icon = Icons.Default.HourglassTop,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
            ) {
                ShimmerLinearProgress(
                    progress = { null },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else if (!hasFork) {
            AppHeroCard(
                title = stringResource(R.string.fork_title),
                subtitle = stringResource(R.string.fork_desc),
                icon = Icons.Default.ForkRight,
                badge = {
                    AppStatusChip(
                        label = stringResource(R.string.fork_create_badge),
                        icon = Icons.Default.CallSplit,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            )
            AppButton(
                onClick = onFork,
                enabled = !skipInFlight,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
            ) {
                Icon(Icons.Default.ForkRight, null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.fork_action))
            }
        } else {
            AppHeroCard(
                title = stringResource(R.string.fork_ready_title),
                subtitle = if (behindBy > 0) {
                    stringResource(R.string.fork_ready_behind, behindBy)
                } else {
                    stringResource(R.string.fork_ready_ok)
                },
                icon = Icons.Default.CheckCircle,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                badge = {
                    AppStatusChip(
                        label = if (behindBy > 0) {
                            stringResource(R.string.fork_sync_recommended)
                        } else {
                            stringResource(R.string.fork_enter_main)
                        },
                        icon = if (behindBy > 0) Icons.Default.Warning else Icons.Default.Verified,
                        color = if (behindBy > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                    )
                }
            )
        }
        if (!isLoading && !skipInFlight) repositorySwitch()
        if (error != null) {
            ErrorCard(error = error, onClearError = onClearError)
        }
        if (showSkipAction) {
            AppTextButton(onClick = onSkip, enabled = !skipInFlight) {
                Text(stringResource(R.string.oobe_skip_for_now))
            }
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
