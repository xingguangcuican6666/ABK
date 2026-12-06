package com.abk.kernel.ui

import android.widget.Toast
import androidx.activity.BackEventCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarDuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.abk.kernel.R
import com.abk.kernel.ui.build.BuildDestination
import com.abk.kernel.ui.flash.FlashDestination
import com.abk.kernel.ui.home.StatusDestination
import com.abk.kernel.ui.settings.SettingsDestination
import com.abk.kernel.utils.findActivity
import com.abk.kernel.viewmodel.MainViewModel
import io.github.xingguangcuican6666.abk.ui.components.AbkBottomNavigation
import io.github.xingguangcuican6666.abk.ui.components.AbkNavigationItem
import io.github.xingguangcuican6666.abk.ui.components.AbkPageSwitch
import io.github.xingguangcuican6666.abk.ui.components.AbkSnackbarHost
import io.github.xingguangcuican6666.abk.ui.components.rememberAbkSnackbarHostState
import io.github.xingguangcuican6666.abk.ui.icons.AbkIcons
import io.github.xingguangcuican6666.abk.ui.theme.AbkMotion
import io.github.xingguangcuican6666.abk.ui.theme.AbkTheme
import io.github.xingguangcuican6666.abk.ui.theme.AbkTone
import io.github.xingguangcuican6666.abk.ui.theme.abkTween
import kotlinx.coroutines.CancellationException

/** Top-level destinations: equal weight, listed in bottom-bar order. */
enum class AbkDestination(val labelRes: Int, val icon: ImageVector) {
    Status(R.string.nav_status, AbkIcons.Home),
    Build(R.string.nav_build, AbkIcons.Build),
    Flash(R.string.nav_flash, AbkIcons.Upload),
    Settings(R.string.nav_settings, AbkIcons.Settings),
}

private const val EXIT_BACK_INTERVAL_MS = 2_000L

/**
 * The application shell: a single background, four equal-weight destinations,
 * a snackbar host driven by the view model's message/error fields, and a
 * second-press-to-exit back handler for top-level pages.
 *
 * Child pages hide the bar by reporting [onChildPageVisibleChange] upwards.
 *
 * Switching destinations slides the pages sideways — towards the far end of
 * the reading direction when moving forward in the bar and towards the near
 * end when moving back — and the predictive back gesture lifts the whole shell
 * out of the way while the finger is still down.
 */
@Composable
fun AppShell(
    vm: MainViewModel,
    state: com.abk.kernel.viewmodel.MainUiState,
    pendingModuleInstallUri: String? = null,
    onModuleInstallUriConsumed: () -> Unit = {},
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var selected by rememberSaveable { mutableStateOf(AbkDestination.Status) }
    var childPageVisible by rememberSaveable { mutableStateOf(false) }
    // Entry rows and queue links open a child page on another destination; the request is
    // handed down once and cleared by the page that consumed it.
    var flashRunRequest by rememberSaveable { mutableStateOf<Long?>(null) }
    // Which flash tab the overview asked for; reset when another destination is picked, so the
    // page keeps whatever tab the user last chose unless they arrived through an entry row.
    var flashTabRequest by rememberSaveable { mutableStateOf<String?>(null) }
    var buildPlansRequested by rememberSaveable { mutableStateOf(false) }
    // Which settings category to open; the build page sends people to the build target there
    // instead of re-running onboarding, and the settings page clears it once it has opened.
    var settingsCategoryRequest by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { vm.markMainUiEntered() }

    LaunchedEffect(selected) {
        childPageVisible = false
        if (selected != AbkDestination.Flash) flashTabRequest = null
    }

    LaunchedEffect(pendingModuleInstallUri) {
        // There is no separate module page any more: a shared module zip belongs to the
        // build wizard's Root step, where module repositories are configured.
        if (!pendingModuleInstallUri.isNullOrBlank()) {
            selected = AbkDestination.Build
            vm.showSnackbar(context.getString(R.string.modules_pending_zip))
            onModuleInstallUriConsumed()
        }
    }

    val snackbar = rememberAbkSnackbarHostState()
    val closeError = stringResource(R.string.close_error)
    LaunchedEffect(state.snackbarMessage, state.error, state.snackbarLongDuration) {
        val message = state.snackbarMessage
        if (message != null) {
            val hadError = state.error != null
            vm.clearSnackbar()
            if (hadError) vm.clearError()
            snackbar.show(
                message = message,
                tone = if (hadError) AbkTone.Danger else AbkTone.Neutral,
                withDismissAction = true,
                duration = if (state.snackbarLongDuration) SnackbarDuration.Long else SnackbarDuration.Short,
            )
        } else {
            val error = state.error ?: return@LaunchedEffect
            vm.clearError()
            snackbar.show(
                message = error,
                tone = AbkTone.Danger,
                actionLabel = closeError,
                duration = SnackbarDuration.Long,
            )
        }
    }

    var lastBackAt by remember { mutableLongStateOf(0L) }
    // The same action the button triggers, so the gesture and the button never disagree.
    fun exitOrAskToExit() {
        val now = System.currentTimeMillis()
        if (now - lastBackAt > EXIT_BACK_INTERVAL_MS) {
            lastBackAt = now
            Toast.makeText(context, context.getString(R.string.press_again_exit), Toast.LENGTH_SHORT).show()
        } else {
            context.findActivity()?.finish()
        }
    }

    BackHandler(enabled = !childPageVisible) { exitOrAskToExit() }

    // The progress of the edge swipe, 0 when the finger is not down. It drives the preview
    // below and is reset when the gesture ends, whatever the outcome.
    var backProgress by remember { mutableFloatStateOf(0f) }
    var backFromLeftEdge by remember { mutableStateOf(true) }
    PredictiveBackHandler(enabled = state.predictiveBackEnabled && !childPageVisible) { progress ->
        try {
            progress.collect { event ->
                backFromLeftEdge = event.swipeEdge != BackEventCompat.EDGE_RIGHT
                backProgress = event.progress
            }
            // The gesture was let go of, so it commits: the same action the button triggers.
            exitOrAskToExit()
        } catch (cancelled: CancellationException) {
            // The gesture was taken back, so nothing happens.
        } finally {
            backProgress = 0f
        }
    }

    // The shell lifts away from the finger: it slides towards the far edge and shrinks a
    // little, so the gesture shows the app leaving before the app actually leaves.
    val previewProgress by animateFloatAsState(
        targetValue = backProgress,
        animationSpec = abkTween(AbkMotion.Fast, AbkMotion.EaseOut),
        label = "abkBackPreview",
    )

    Box(Modifier.fillMaxSize().background(AbkTheme.colors.background)) {
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                val travel = previewProgress * 48.dp.toPx()
                translationX = if (backFromLeftEdge) travel else -travel
                scaleX = 1f - previewProgress * 0.04f
                scaleY = 1f - previewProgress * 0.04f
                alpha = 1f - previewProgress * 0.2f
            },
        ) {
            AbkPageSwitch(
                target = selected,
                modifier = Modifier.fillMaxSize(),
                forward = { from, to -> to.ordinal > from.ordinal },
            ) { destination ->
                when (destination) {
                    AbkDestination.Status -> StatusDestination(
                        vm = vm,
                        state = state,
                        onChildPageVisibleChange = { childPageVisible = it },
                        onOpenFlashRuns = {
                            flashTabRequest = "runs"
                            selected = AbkDestination.Flash
                        },
                        onOpenFlashRun = { runId ->
                            flashRunRequest = runId
                            selected = AbkDestination.Flash
                        },
                        onOpenBuildPlans = {
                            buildPlansRequested = true
                            selected = AbkDestination.Build
                        },
                    )
                    AbkDestination.Build -> BuildDestination(
                        vm = vm,
                        state = state,
                        onChildPageVisibleChange = { childPageVisible = it },
                        openPlansRequest = buildPlansRequested,
                        onOpenPlansRequestConsumed = { buildPlansRequested = false },
                        // Changing the build repository is an ordinary setting, not onboarding:
                        // hand the person to settings and the build target section there.
                        onOpenSettingsCategory = { name ->
                            settingsCategoryRequest = name
                            selected = AbkDestination.Settings
                        },
                        onCopyText = { text, messageRes ->
                            clipboard.setText(AnnotatedString(text))
                            vm.showSnackbar(context.getString(messageRes))
                        },
                    )
                    AbkDestination.Flash -> FlashDestination(
                        vm = vm,
                        state = state,
                        onChildPageVisibleChange = { childPageVisible = it },
                        tabRequest = flashTabRequest,
                        onTabRequestConsumed = { flashTabRequest = null },
                        openRunRequest = flashRunRequest,
                        onOpenRunRequestConsumed = { flashRunRequest = null },
                    )
                    AbkDestination.Settings -> SettingsDestination(
                        vm = vm,
                        state = state,
                        onChildPageVisibleChange = { childPageVisible = it },
                        openCategoryRequest = settingsCategoryRequest,
                        onOpenCategoryRequestConsumed = { settingsCategoryRequest = null },
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = !childPageVisible,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn(abkTween(AbkMotion.Base)) + slideInVertically(abkTween(AbkMotion.Base)) { it },
            exit = fadeOut(abkTween(AbkMotion.Fast)) + slideOutVertically(abkTween(AbkMotion.Fast)) { it },
        ) {
            AbkBottomNavigation(
                items = AbkDestination.entries.map {
                    AbkNavigationItem(id = it.name, label = stringResource(it.labelRes), icon = it.icon)
                },
                selectedId = selected.name,
                onSelect = { id ->
                    AbkDestination.entries.firstOrNull { it.name == id }?.let { selected = it }
                },
            )
        }

        AbkSnackbarHost(
            state = snackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = if (childPageVisible) 12.dp else 84.dp),
        )
    }
}
