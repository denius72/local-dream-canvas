package io.github.xororz.localdream.canvas.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.xororz.localdream.R
import io.github.xororz.localdream.canvas.CanvasDocument
import io.github.xororz.localdream.canvas.CanvasEditorState
import io.github.xororz.localdream.canvas.CanvasRegion
import io.github.xororz.localdream.canvas.RegionPalette

/**
 * Floating row over the canvas while regions are on: one dot per region (tap
 * = paint that region with the inpaint brush), add, and the regions list.
 */
@Composable
internal fun RegionChips(
    doc: CanvasDocument,
    editor: CanvasEditorState,
    onSelect: (CanvasRegion) -> Unit,
    onAdd: () -> Unit,
    onOpenList: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.55f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        doc.regions.forEach { region ->
            val active = editor.activeRegionId == region.id
            Box(
                Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(Color(region.color))
                    .border(if (active) 3.dp else 1.dp, if (active) Color.White else Color.Black.copy(alpha = 0.4f), CircleShape)
                    .clickable { onSelect(region) },
            )
        }
        if (doc.regions.size < RegionPalette.max) {
            IconButton(onClick = onAdd, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Default.Add, stringResource(R.string.canvas_region_add), tint = Color.White)
            }
        }
        IconButton(onClick = onOpenList, modifier = Modifier.size(30.dp)) {
            Icon(Icons.AutoMirrored.Filled.List, stringResource(R.string.canvas_regions), tint = Color.White)
        }
    }
}

/**
 * Regions list: prompt, seed and denoise per region, generation order, and
 * regenerating one region on the current canvas.
 */
@Composable
internal fun RegionsDialog(
    doc: CanvasDocument,
    editor: CanvasEditorState,
    /** Regional prompting: one pass, so no background pass, seeds, denoise or redo. */
    regional: Boolean = false,
    onPaint: (CanvasRegion) -> Unit,
    onRegenerate: (CanvasRegion, sameSeed: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.canvas_regions)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(if (regional) R.string.canvas_regions_regional_hint else R.string.canvas_regions_hint),
                    style = MaterialTheme.typography.bodySmall,
                )
                if (!regional) Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.canvas_region_background), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            stringResource(R.string.canvas_region_background_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = doc.regionBackgroundPass, onCheckedChange = { doc.regionBackgroundPass = it; doc.touch() })
                }
                doc.regions.forEachIndexed { index, region ->
                    HorizontalDivider()
                    RegionRow(
                        index = index,
                        region = region,
                        isFirst = index == 0,
                        isLast = index == doc.regions.lastIndex,
                        active = editor.activeRegionId == region.id,
                        onMove = { doc.moveRegion(region, it) },
                        onDelete = {
                            if (editor.activeRegionId == region.id) editor.activeRegionId = null
                            doc.removeRegion(region)
                        },
                        onPaint = { onPaint(region) },
                        onRegenerate = { onRegenerate(region, it) },
                        onChanged = { doc.touch() },
                        regional = regional,
                    )
                }
                if (doc.regions.size < RegionPalette.max) {
                    OutlinedButton(
                        onClick = { doc.addRegion()?.let { editor.activeRegionId = it.id } },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.Add, null)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.canvas_region_add))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.canvas_ok)) } },
    )
}

@Composable
private fun RegionRow(
    index: Int,
    region: CanvasRegion,
    isFirst: Boolean,
    isLast: Boolean,
    active: Boolean,
    onMove: (Int) -> Unit,
    onDelete: () -> Unit,
    onPaint: () -> Unit,
    onRegenerate: (sameSeed: Boolean) -> Unit,
    onChanged: () -> Unit,
    regional: Boolean = false,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(Color(region.color))
                    .border(if (active) 2.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.canvas_region_n, index + 1),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onPaint, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.Brush, stringResource(R.string.canvas_region_paint))
            }
            IconButton(onClick = { onMove(-1) }, enabled = !isFirst, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.KeyboardArrowUp, stringResource(R.string.queue_move_up))
            }
            IconButton(onClick = { onMove(1) }, enabled = !isLast, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.queue_move_down))
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.Delete, stringResource(R.string.canvas_region_delete))
            }
        }
        // Same tag dictionary as the main prompt.
        io.github.xororz.localdream.ui.screens.DictionaryPromptField(
            text = region.prompt,
            onTextChange = {
                region.prompt = it
                onChanged()
            },
            label = { Text(stringResource(R.string.canvas_region_prompt)) },
            modifier = Modifier.fillMaxWidth(),
        )
        if (regional) {
            io.github.xororz.localdream.ui.screens.RegionWeightSlider(region.weight) {
                region.weight = it
                onChanged()
            }
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = region.seed,
                onValueChange = { v ->
                    region.seed = v.filter { it.isDigit() }.take(10)
                    onChanged()
                },
                label = { Text(stringResource(R.string.canvas_region_seed)) },
                placeholder = { region.lastSeed?.let { Text(it.toString()) } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
        }
        LabeledSlider(
            stringResource(R.string.canvas_region_denoise),
            String.format(java.util.Locale.US, "%.2f", region.denoise),
            region.denoise,
            0.1f..1f,
        ) {
            region.denoise = (it * 100).toInt() / 100f
            onChanged()
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { onRegenerate(true) }, enabled = region.lastSeed != null, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.canvas_region_regen_same))
            }
            OutlinedButton(onClick = { onRegenerate(false) }, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.canvas_region_regen_new))
            }
        }
    }
}
