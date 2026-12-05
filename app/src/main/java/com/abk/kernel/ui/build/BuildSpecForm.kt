package com.abk.kernel.ui.build

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.abk.kernel.R
import com.abk.kernel.logic.BuildUiField
import com.abk.kernel.logic.BuildUiFieldType
import com.abk.kernel.logic.BuildUiSpec
import com.abk.kernel.ui.common.MutedText
import io.github.xingguangcuican6666.abk.ui.components.AbkCard
import io.github.xingguangcuican6666.abk.ui.components.AbkDivider
import io.github.xingguangcuican6666.abk.ui.components.AbkHeading
import io.github.xingguangcuican6666.abk.ui.components.AbkOption
import io.github.xingguangcuican6666.abk.ui.components.AbkSelect
import io.github.xingguangcuican6666.abk.ui.components.AbkSegmented
import io.github.xingguangcuican6666.abk.ui.components.AbkSettingSwitch
import io.github.xingguangcuican6666.abk.ui.components.AbkTextField

/**
 * The form `abk/buildui.yml` describes, drawn with the same controls as the built-in wizard.
 *
 * Every field writes the string `workflow_dispatch` receives: a choice keeps its option value,
 * a switch writes `true` / `false`, and a multi-line field keeps the newlines somebody typed.
 */
@Composable
internal fun BuildSpecForm(
    spec: BuildUiSpec,
    answers: Map<String, String>,
    enabled: Boolean,
    onChange: (String, String) -> Unit,
) {
    AbkCard {
        AbkHeading(spec.title.ifBlank { spec.workflow })
        MutedText(
            spec.description.ifBlank { stringResource(R.string.build_spec_source, spec.workflow) },
        )
        spec.fields.forEachIndexed { index, field ->
            if (index > 0) AbkDivider()
            BuildSpecField(
                field = field,
                value = answers[field.id] ?: field.defaultValue,
                enabled = enabled,
                onChange = { value -> onChange(field.id, value) },
            )
        }
    }
}

@Composable
private fun BuildSpecField(
    field: BuildUiField,
    value: String,
    enabled: Boolean,
    onChange: (String) -> Unit,
) {
    val hint = field.description.ifBlank { null }
    when (field.type) {
        BuildUiFieldType.Bool -> AbkSettingSwitch(
            title = field.label,
            description = hint,
            checked = value == "true",
            enabled = enabled,
            onCheckedChange = { onChange(if (it) "true" else "false") },
        )
        BuildUiFieldType.Select -> {
            // Two choices read faster as a segmented pair; more as a list, the same rule the
            // wizard uses for its own selects.
            val options = field.options.map { AbkOption(it.value, it.label) }
            if (options.size in 2..3) {
                AbkSegmented(
                    options = options,
                    selectedId = value,
                    onSelect = onChange,
                )
                if (hint != null) MutedText(hint)
            } else {
                AbkSelect(
                    options = options,
                    selectedId = value,
                    onSelect = onChange,
                    label = field.label,
                    placeholder = hint ?: "",
                    enabled = enabled,
                )
            }
        }
        BuildUiFieldType.Multi -> AbkTextField(
            value = value,
            onValueChange = onChange,
            label = field.label,
            hint = hint,
            enabled = enabled,
            singleLine = false,
            minLines = 3,
        )
        BuildUiFieldType.Text -> AbkTextField(
            value = value,
            onValueChange = onChange,
            label = field.label,
            hint = hint,
            enabled = enabled,
        )
    }
}
