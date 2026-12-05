package com.abk.kernel.ui.build

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.abk.kernel.R
import com.abk.kernel.data.model.KernelBuildConfig
import com.abk.kernel.logic.BuildUiSpec
import com.abk.kernel.ui.common.MutedText
import io.github.xingguangcuican6666.abk.ui.components.AbkAlert
import io.github.xingguangcuican6666.abk.ui.components.AbkButton
import io.github.xingguangcuican6666.abk.ui.components.AbkButtonStyle
import io.github.xingguangcuican6666.abk.ui.components.AbkCard
import io.github.xingguangcuican6666.abk.ui.components.AbkFeatureSurface
import io.github.xingguangcuican6666.abk.ui.components.AbkSurfaceSecondaryText
import io.github.xingguangcuican6666.abk.ui.components.AbkText
import io.github.xingguangcuican6666.abk.ui.components.AbkTone
import io.github.xingguangcuican6666.abk.ui.theme.AbkSpacing
import io.github.xingguangcuican6666.abk.ui.theme.AbkTheme

/**
 * Build page body. The form is the repository's `abk/buildui.yml`; there is no built-in
 * fallback, so the page is one of four states: the form itself, still loading, the file is
 * missing, or the file (or the branch) could not be read.
 */
@Composable
internal fun BuildFormBody(
    config: KernelBuildConfig,
    spec: BuildUiSpec?,
    loading: Boolean,
    error: String?,
    formEnabled: Boolean,
    isLoadingRepository: Boolean,
    repositoryLabel: String,
    branchLabel: String,
    onInputChange: (String, String) -> Unit,
    onRetry: () -> Unit,
    onChangeRepository: () -> Unit,
) {
    when {
        spec != null -> {
            // The form remembers choices per repository; a repository whose spec is not in
            // force yet renders its previews read-only until the click is committed.
            val editable = formEnabled && config.dynamicWorkflow == spec.workflow
            AbkFeatureSurface {
                Column(verticalArrangement = Arrangement.spacedBy(AbkSpacing.Sm)) {
                    AbkText(
                        spec.title.ifBlank { spec.workflow },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    AbkSurfaceSecondaryText(stringResource(R.string.build_form_location, repositoryLabel, branchLabel))
                    AbkSurfaceSecondaryText(stringResource(R.string.build_build_workflow_line, spec.workflow))
                }
            }
            BuildSpecForm(
                spec = spec,
                answers = config.customInputs,
                enabled = editable,
                onChange = onInputChange,
            )
        }
        loading || isLoadingRepository -> FormLoading()
        else -> FormUnavailable(
            error = error,
            repositoryLabel = repositoryLabel,
            hasRepository = repositoryLabel.isNotBlank(),
            onRetry = onRetry,
            onChangeRepository = onChangeRepository,
        )
    }
}

@Composable
private fun FormLoading() {
    AbkCard {
        AbkText(stringResource(R.string.build_spec_loading_title), style = MaterialTheme.typography.titleMedium)
        MutedText(stringResource(R.string.build_spec_loading_desc))
    }
}

@Composable
private fun FormUnavailable(
    error: String?,
    repositoryLabel: String,
    hasRepository: Boolean,
    onRetry: () -> Unit,
    onChangeRepository: () -> Unit,
) {
    AbkAlert(
        title = stringResource(
            if (hasRepository) R.string.build_spec_missing_title else R.string.build_spec_no_repo_title
        ),
        message = when {
            error != null -> error
            hasRepository -> stringResource(R.string.build_spec_missing_desc, repositoryLabel, "abk/buildui.yml")
            else -> stringResource(R.string.build_spec_no_repo_desc)
        },
        tone = AbkTone.Error,
        actions = {
            if (hasRepository) {
                AbkButton(onClick = onRetry, style = AbkButtonStyle.Secondary) {
                    AbkText(stringResource(R.string.build_spec_reload))
                }
            }
            AbkButton(onClick = onChangeRepository, style = if (hasRepository) AbkButtonStyle.Ghost else AbkButtonStyle.Primary) {
                AbkText(stringResource(R.string.build_spec_change_repo))
            }
        },
    )
    AbkCard {
        AbkText(stringResource(R.string.build_spec_missing_hint), color = AbkTheme.colors.inkSoft)
    }
}
