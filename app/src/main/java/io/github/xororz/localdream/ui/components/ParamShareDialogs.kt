package io.github.xororz.localdream.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.xororz.localdream.R
import io.github.xororz.localdream.data.GenerationMode
import io.github.xororz.localdream.ui.screens.GenerationParameters
import io.github.xororz.localdream.utils.ImportedParams
import io.github.xororz.localdream.utils.ParamShare
import io.github.xororz.localdream.utils.ParamShareField
import io.github.xororz.localdream.utils.schedulerDisplayName

@Composable
private fun fieldLabel(field: ParamShareField): String = when (field) {
    ParamShareField.PROMPT -> stringResource(R.string.image_prompt)
    ParamShareField.NEGATIVE_PROMPT -> stringResource(R.string.negative_prompt)
    ParamShareField.STEPS -> stringResource(R.string.share_field_steps)
    ParamShareField.CFG -> stringResource(R.string.share_field_cfg)
    ParamShareField.SEED -> stringResource(R.string.share_field_seed)
    ParamShareField.SCHEDULER -> stringResource(R.string.scheduler)
    ParamShareField.DENOISE_STRENGTH -> stringResource(R.string.share_field_denoise)
    ParamShareField.MODE -> stringResource(R.string.share_field_mode)
    ParamShareField.REGIONS -> stringResource(R.string.share_field_regions)
}

@Composable
private fun FieldRow(
    field: ParamShareField,
    checked: Boolean,
    preview: String?,
    onToggle: () -> Unit,
    labelSuffix: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
            Checkbox(checked = checked, onCheckedChange = { onToggle() })
        }
        Spacer(modifier = Modifier.width(4.dp))
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                labelSuffix?.let { "${fieldLabel(field)} · $it" } ?: fieldLabel(field),
                style = MaterialTheme.typography.titleSmall,
            )
            preview?.takeIf { it.isNotBlank() }?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                )
            }
        }
    }
}

@Composable
private fun SwitchRow(title: String, hint: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(
                hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}

@Composable
fun ShareParametersDialog(
    availableFields: List<ParamShareField>,
    fieldPreview: (ParamShareField) -> String?,
    useBase64Initial: Boolean,
    onUseBase64Changed: (Boolean) -> Unit,
    onConfirm: (selected: Set<ParamShareField>, useBase64: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val selected = remember {
        mutableStateOf<Set<ParamShareField>>(availableFields.toSet())
    }
    var useBase64 by remember(useBase64Initial) { mutableStateOf(useBase64Initial) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.share_params_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    stringResource(R.string.share_params_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                availableFields.forEach { field ->
                    FieldRow(
                        field = field,
                        checked = field in selected.value,
                        preview = fieldPreview(field),
                        onToggle = {
                            selected.value = if (field in selected.value) {
                                selected.value - field
                            } else {
                                selected.value + field
                            }
                        },
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                SwitchRow(
                    title = stringResource(R.string.share_use_base64),
                    hint = stringResource(R.string.params_share_base64_hint),
                    checked = useBase64,
                    onCheckedChange = {
                        useBase64 = it
                        onUseBase64Changed(it)
                    },
                )
            }
        },
        confirmButton = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val allSelected = selected.value.size == availableFields.size
                TextButton(
                    onClick = {
                        selected.value =
                            if (allSelected) emptySet() else availableFields.toSet()
                    },
                ) {
                    Text(
                        stringResource(
                            if (allSelected) R.string.deselect_all else R.string.select_all,
                        ),
                    )
                }
                Row {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.cancel))
                    }
                    TextButton(
                        onClick = { onConfirm(selected.value, useBase64) },
                        enabled = selected.value.isNotEmpty(),
                    ) {
                        Text(stringResource(R.string.share_copy_to_clipboard))
                    }
                }
            }
        },
    )
}

@Composable
fun ReproduceParametersDialog(
    params: GenerationParameters,
    onApply: (selected: Set<ParamShareField>) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val regionalOn = remember { io.github.xororz.localdream.data.ModifierOptions.regionalPrompting(context) }
    val available = remember(params) {
        buildList {
            if (regionalOn && params.regions?.isStrips == true) add(ParamShareField.REGIONS)
            add(ParamShareField.PROMPT)
            add(ParamShareField.NEGATIVE_PROMPT)
            add(ParamShareField.STEPS)
            add(ParamShareField.CFG)
            if (params.seed != null) add(ParamShareField.SEED)
            add(ParamShareField.SCHEDULER)
            if (params.mode == GenerationMode.IMG2IMG ||
                params.mode == GenerationMode.INPAINT ||
                params.mode == GenerationMode.ULTRAFIX
            ) {
                add(ParamShareField.DENOISE_STRENGTH)
            }
        }
    }
    val selected = remember(params) {
        mutableStateOf<Set<ParamShareField>>(available.toSet())
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.reproduce_params_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    stringResource(R.string.reproduce_params_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                available.forEach { field ->
                    val preview = when (field) {
                        ParamShareField.PROMPT -> params.prompt

                        ParamShareField.NEGATIVE_PROMPT -> params.negativePrompt

                        ParamShareField.STEPS -> params.steps.toString()

                        ParamShareField.CFG -> "%.1f".format(params.cfg)

                        ParamShareField.SEED -> params.seed?.toString()

                        ParamShareField.SCHEDULER -> schedulerDisplayName(params.scheduler)

                        ParamShareField.DENOISE_STRENGTH ->
                            "%.2f".format(params.denoiseStrength)

                        ParamShareField.MODE -> null

                        ParamShareField.REGIONS -> params.regions?.summary()
                    }
                    FieldRow(
                        field = field,
                        checked = field in selected.value,
                        preview = preview,
                        onToggle = {
                            selected.value = if (field in selected.value) {
                                selected.value - field
                            } else {
                                selected.value + field
                            }
                        },
                    )
                }
            }
        },
        confirmButton = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val allSelected = selected.value.size == available.size
                TextButton(
                    onClick = {
                        selected.value =
                            if (allSelected) emptySet() else available.toSet()
                    },
                ) {
                    Text(
                        stringResource(
                            if (allSelected) R.string.deselect_all else R.string.select_all,
                        ),
                    )
                }
                Row {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.cancel))
                    }
                    TextButton(
                        onClick = { onApply(selected.value) },
                        enabled = selected.value.isNotEmpty(),
                    ) {
                        Text(stringResource(R.string.import_apply))
                    }
                }
            }
        },
    )
}

@Composable
// Same formatting for imported and current values, so "unchanged" compares
// what the user sees.
private fun previewOf(p: ImportedParams, field: ParamShareField): String? = when (field) {
    ParamShareField.PROMPT -> p.prompt
    ParamShareField.NEGATIVE_PROMPT -> p.negativePrompt
    ParamShareField.STEPS -> p.steps?.toString()
    ParamShareField.CFG -> p.cfg?.let { "%.1f".format(it) }
    ParamShareField.SEED -> p.seed?.toString()
    ParamShareField.SCHEDULER -> p.scheduler?.let { schedulerDisplayName(it) }
    ParamShareField.DENOISE_STRENGTH -> p.denoiseStrength?.let { "%.2f".format(it) }
    ParamShareField.MODE -> p.mode?.name?.lowercase()
    ParamShareField.REGIONS -> p.regions?.summary()
}

// Context lines above the field list: different model, clamped or dropped
// values, and settings the import does not change (size, inpaint fix).
@Composable
private fun importNotes(imported: ImportedParams, current: ImportedParams?): List<String> {
    val notes = mutableListOf<String>()
    val otherModel = imported.modelId != null && current?.modelId != null && imported.modelId != current.modelId
    if (otherModel) {
        notes += stringResource(R.string.params_import_other_model, imported.modelName ?: imported.modelId.orEmpty())
    }
    if (imported.adjusted.isNotEmpty()) {
        val names = imported.adjusted.sortedBy { it.ordinal }.map { fieldLabel(it) }.joinToString(", ")
        notes += stringResource(R.string.params_import_adjusted, names)
    }
    imported.droppedScheduler?.let { notes += stringResource(R.string.params_import_dropped_scheduler, it) }
    imported.regions?.let { regions ->
        val regionalOn = io.github.xororz.localdream.data.ModifierOptions.regionalPrompting(LocalContext.current)
        when {
            !regionalOn -> notes += stringResource(R.string.params_import_regions_off)
            !regions.isStrips -> notes += stringResource(R.string.params_import_regions_painted, regions.summary())
        }
    }
    if (imported.droppedSeed) notes += stringResource(R.string.params_import_dropped_seed)
    val importedSize = imported.width?.let { w -> imported.height?.let { h -> w to h } }
    val currentSize = current?.width?.let { w -> current.height?.let { h -> w to h } }
    if (importedSize != null && currentSize != null && importedSize != currentSize) {
        notes += stringResource(
            R.string.params_import_size,
            importedSize.first,
            importedSize.second,
            currentSize.first,
            currentSize.second,
        )
    }
    val fix = imported.inpaintBlendFix
    if (fix != null && current?.inpaintBlendFix != null && fix != current.inpaintBlendFix) {
        notes += stringResource(if (fix) R.string.params_import_inpaint_fix_on else R.string.params_import_inpaint_fix_off)
    }
    return notes
}

/**
 * [current] holds the screen's values in the same shape (including model id,
 * visible size and the inpaint-fix setting); when given, unchanged fields are
 * marked and context notes are shown.
 */
@Composable
fun ImportParametersDialog(
    imported: ImportedParams,
    current: ImportedParams? = null,
    clearClipboardInitial: Boolean,
    onClearClipboardChanged: (Boolean) -> Unit,
    onApply: (selected: Set<ParamShareField>, clearClipboard: Boolean) -> Unit,
    onDismiss: (clearClipboard: Boolean) -> Unit,
) {
    val context = LocalContext.current
    val available = remember(imported) {
        val regionalOn = io.github.xororz.localdream.data.ModifierOptions.regionalPrompting(context)
        imported.availableFields().filter { it != ParamShareField.REGIONS || regionalOn }
    }
    val selected = remember(imported) {
        mutableStateOf<Set<ParamShareField>>(available.toSet())
    }
    var clearClipboard by remember(clearClipboardInitial) {
        mutableStateOf(clearClipboardInitial)
    }

    AlertDialog(
        onDismissRequest = { onDismiss(clearClipboard) },
        title = { Text(stringResource(R.string.import_params_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    stringResource(R.string.import_params_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                importNotes(imported, current).forEach { note ->
                    Text(
                        note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
                val unchangedLabel = stringResource(R.string.params_import_unchanged)
                available.forEach { field ->
                    val preview = previewOf(imported, field)
                    val unchanged = current != null && previewOf(current, field) == preview
                    FieldRow(
                        field = field,
                        checked = field in selected.value,
                        preview = preview,
                        labelSuffix = if (unchanged) unchangedLabel else null,
                        onToggle = {
                            selected.value = if (field in selected.value) {
                                selected.value - field
                            } else {
                                selected.value + field
                            }
                        },
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                SwitchRow(
                    title = stringResource(R.string.import_clear_clipboard),
                    hint = stringResource(R.string.import_clear_clipboard_hint),
                    checked = clearClipboard,
                    onCheckedChange = {
                        clearClipboard = it
                        onClearClipboardChanged(it)
                    },
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onApply(selected.value, clearClipboard) },
                enabled = selected.value.isNotEmpty(),
            ) {
                Text(stringResource(R.string.import_apply))
            }
        },
        dismissButton = {
            TextButton(onClick = { onDismiss(clearClipboard) }) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

// Full share flow for a set of generation parameters: field selection
// dialog, clipboard payload, confirmation toast. Shared by the model run
// screen and the global history screen.
@Composable
fun ShareParamsFlow(
    source: GenerationParameters,
    modelId: String?,
    useBase64Initial: Boolean,
    onUseBase64Changed: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onCopied: () -> Unit = {},
    modelName: String? = null,
    // The "Fix inpaint artifacts (LCM / DMD2)" setting the parameters go with;
    // null when unknown (history items don't record it).
    inpaintBlendFix: Boolean? = null,
) {
    val context = LocalContext.current
    val msgShareCopied = stringResource(R.string.share_copied)
    val regionalOn = remember { io.github.xororz.localdream.data.ModifierOptions.regionalPrompting(context) }

    val available = remember(source) {
        val list = mutableListOf<ParamShareField>()
        if (regionalOn && source.regions != null) list += ParamShareField.REGIONS
        list += ParamShareField.PROMPT
        list += ParamShareField.NEGATIVE_PROMPT
        list += ParamShareField.STEPS
        list += ParamShareField.CFG
        if (source.seed != null) list += ParamShareField.SEED
        list += ParamShareField.SCHEDULER
        if (source.mode == GenerationMode.IMG2IMG ||
            source.mode == GenerationMode.INPAINT ||
            source.mode == GenerationMode.ULTRAFIX
        ) {
            list += ParamShareField.DENOISE_STRENGTH
        }
        list
    }
    ShareParametersDialog(
        availableFields = available,
        fieldPreview = { field ->
            when (field) {
                ParamShareField.PROMPT -> source.prompt

                ParamShareField.NEGATIVE_PROMPT -> source.negativePrompt

                ParamShareField.STEPS -> source.steps.toString()

                ParamShareField.CFG -> "%.1f".format(source.cfg)

                ParamShareField.SEED -> source.seed?.toString()

                ParamShareField.SCHEDULER -> schedulerDisplayName(source.scheduler)

                ParamShareField.DENOISE_STRENGTH ->
                    "%.2f".format(source.denoiseStrength)

                ParamShareField.MODE -> source.mode.name.lowercase()

                ParamShareField.REGIONS -> source.regions?.summary()
            }
        },
        useBase64Initial = useBase64Initial,
        onUseBase64Changed = onUseBase64Changed,
        onConfirm = { selectedFields, useBase64 ->
            val json = ParamShare.buildJson(
                params = source,
                modelId = modelId,
                fields = selectedFields,
                modelName = modelName,
                inpaintBlendFix = inpaintBlendFix,
                pretty = !useBase64,
            )
            val payload = ParamShare.encodeForClipboard(json, useBase64)
            val clipboard =
                context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(
                ClipData.newPlainText("Local Dream params", payload),
            )
            Toast.makeText(context, msgShareCopied, Toast.LENGTH_SHORT).show()
            onCopied()
            onDismiss()
        },
        onDismiss = onDismiss,
    )
}
