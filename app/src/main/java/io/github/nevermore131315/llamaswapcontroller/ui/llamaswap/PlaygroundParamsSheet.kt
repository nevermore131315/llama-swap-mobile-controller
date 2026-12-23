package io.github.nevermore131315.llamaswapcontroller.ui.llamaswap

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.nevermore131315.llamaswapcontroller.R
import io.github.nevermore131315.llamaswapcontroller.data.llamaswap.PlaygroundParam
import io.github.nevermore131315.llamaswapcontroller.data.llamaswap.PlaygroundParamEntry
import io.github.nevermore131315.llamaswapcontroller.data.llamaswap.PlaygroundParams
import io.github.nevermore131315.llamaswapcontroller.theme.LocalSpacing

/** Per-message overrides. Everything starts off, which leaves the server's settings in charge. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlaygroundParamsSheet(
    params: PlaygroundParams,
    onParam: (PlaygroundParam, PlaygroundParamEntry) -> Unit,
    onSystemPrompt: (PlaygroundParamEntry) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        PlaygroundParamsContent(params, onParam, onSystemPrompt, onReset)
    }
}

@Composable
internal fun PlaygroundParamsContent(
    params: PlaygroundParams,
    onParam: (PlaygroundParam, PlaygroundParamEntry) -> Unit,
    onSystemPrompt: (PlaygroundParamEntry) -> Unit,
    onReset: () -> Unit,
) {
    val spacing = LocalSpacing.current
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = spacing.lg, end = spacing.lg, bottom = spacing.lg),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.llamaswap_playground_params),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onReset, enabled = params != PlaygroundParams()) {
                Text(stringResource(R.string.llamaswap_playground_params_reset))
            }
        }
        Text(
            text = stringResource(R.string.llamaswap_playground_params_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        PlaygroundParam.entries.forEach { param ->
            ParamRow(
                param = param,
                entry = params[param],
                invalid = params.isInvalid(param),
                onChange = { onParam(param, it) },
            )
        }

        val system = params.systemPrompt
        val systemLabel = stringResource(R.string.llamaswap_param_system)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = systemLabel, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Switch(
                checked = system.on,
                onCheckedChange = { onSystemPrompt(system.copy(on = it)) },
                modifier = Modifier.semantics { contentDescription = systemLabel },
            )
        }
        if (system.on) {
            OutlinedTextField(
                value = system.text,
                onValueChange = { onSystemPrompt(system.copy(text = it)) },
                placeholder = { Text(stringResource(R.string.llamaswap_param_system_hint)) },
                minLines = 2,
                maxLines = 8,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ParamRow(
    param: PlaygroundParam,
    entry: PlaygroundParamEntry,
    invalid: Boolean,
    onChange: (PlaygroundParamEntry) -> Unit,
) {
    val spacing = LocalSpacing.current
    val label = stringResource(param.labelRes())
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, style = MaterialTheme.typography.bodyLarge)
            val color = if (invalid) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            Text(
                text =
                    if (invalid) {
                        stringResource(R.string.llamaswap_param_range, param.min.short(), param.max.short())
                    } else {
                        stringResource(param.descRes())
                    },
                style = MaterialTheme.typography.bodySmall,
                color = color,
            )
        }
        OutlinedTextField(
            value = entry.text,
            onValueChange = { onChange(entry.copy(text = it)) },
            enabled = entry.on,
            isError = invalid,
            singleLine = true,
            // Phone number pads often have no minus key, which the penalties need.
            keyboardOptions =
                KeyboardOptions(
                    keyboardType =
                        when {
                            param.min < 0 -> KeyboardType.Text
                            param.isInteger -> KeyboardType.Number
                            else -> KeyboardType.Decimal
                        },
                ),
            modifier =
                Modifier
                    .width(112.dp)
                    .testTag("param_${param.key}")
                    .semantics { contentDescription = label },
        )
        Switch(
            checked = entry.on,
            onCheckedChange = { onChange(entry.copy(on = it)) },
            modifier = Modifier.testTag("switch_${param.key}").semantics { contentDescription = label },
        )
    }
}

private fun Double.short(): String = if (this % 1.0 == 0.0) toLong().toString() else toString()

@StringRes
private fun PlaygroundParam.labelRes(): Int =
    when (this) {
        PlaygroundParam.TEMPERATURE -> R.string.llamaswap_param_temperature
        PlaygroundParam.TOP_K -> R.string.llamaswap_param_top_k
        PlaygroundParam.TOP_P -> R.string.llamaswap_param_top_p
        PlaygroundParam.MIN_P -> R.string.llamaswap_param_min_p
        PlaygroundParam.REPEAT_PENALTY -> R.string.llamaswap_param_repeat
        PlaygroundParam.PRESENCE_PENALTY -> R.string.llamaswap_param_presence
        PlaygroundParam.FREQUENCY_PENALTY -> R.string.llamaswap_param_frequency
        PlaygroundParam.MAX_TOKENS -> R.string.llamaswap_param_max_tokens
        PlaygroundParam.SEED -> R.string.llamaswap_param_seed
    }

@StringRes
private fun PlaygroundParam.descRes(): Int =
    when (this) {
        PlaygroundParam.TEMPERATURE -> R.string.llamaswap_param_temperature_desc
        PlaygroundParam.TOP_K -> R.string.llamaswap_param_top_k_desc
        PlaygroundParam.TOP_P -> R.string.llamaswap_param_top_p_desc
        PlaygroundParam.MIN_P -> R.string.llamaswap_param_min_p_desc
        PlaygroundParam.REPEAT_PENALTY -> R.string.llamaswap_param_repeat_desc
        PlaygroundParam.PRESENCE_PENALTY -> R.string.llamaswap_param_presence_desc
        PlaygroundParam.FREQUENCY_PENALTY -> R.string.llamaswap_param_frequency_desc
        PlaygroundParam.MAX_TOKENS -> R.string.llamaswap_param_max_tokens_desc
        PlaygroundParam.SEED -> R.string.llamaswap_param_seed_desc
    }
