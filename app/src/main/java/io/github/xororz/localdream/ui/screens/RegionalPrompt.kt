package io.github.xororz.localdream.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import io.github.xororz.localdream.R
import io.github.xororz.localdream.canvas.RegionPalette
import io.github.xororz.localdream.data.RegionsInfo
import io.github.xororz.localdream.utils.Http
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/**
 * Regional prompting (beta) on the prompt page: the image split into 2-4
 * strips (columns or rows) with adjustable sizes, one prompt per strip. The
 * backend conditions each strip with "main prompt, strip prompt"; the canvas
 * uses painted regions instead.
 */
data class RegionalLayout(
    val enabled: Boolean = false,
    /** true = side-by-side columns, false = stacked rows. */
    val columns: Boolean = true,
    /** Strip sizes, summing to 1. */
    val ratios: List<Float> = listOf(0.5f, 0.5f),
    val prompts: List<String> = listOf("", ""),
    /** Strip weights, 0..2 (see RegionsInfo / the backend's RegionPrompt). */
    val weights: List<Float> = listOf(1f, 1f),
) {
    val count: Int get() = ratios.size

    fun weightOf(i: Int): Float = weights.getOrElse(i) { 1f }

    fun withCount(n: Int): RegionalLayout = copy(
        ratios = List(n) { 1f / n },
        prompts = List(n) { prompts.getOrElse(it) { "" } },
        weights = List(n) { weightOf(it) },
    )

    fun withPrompt(i: Int, text: String): RegionalLayout =
        copy(prompts = prompts.toMutableList().also { it[i] = text })

    fun withWeight(i: Int, w: Float): RegionalLayout =
        copy(weights = List(count) { if (it == i) w.coerceIn(RegionsInfo.WEIGHT_RANGE) else weightOf(it) })

    /** Moves divider [k] (between strip k and k+1) by [delta] of the image. */
    fun movedDivider(k: Int, delta: Float): RegionalLayout {
        val min = 0.1f
        val r = ratios.toMutableList()
        val d = delta.coerceIn(min - r[k], r[k + 1] - min)
        r[k] += d
        r[k + 1] -= d
        return copy(ratios = r)
    }

    fun hasPrompts(): Boolean = prompts.any { it.isNotBlank() }

    /** What a generation records (history, PNG metadata, shared JSON). */
    fun toInfo(): RegionsInfo = RegionsInfo(
        layout = if (columns) RegionsInfo.LAYOUT_COLUMNS else RegionsInfo.LAYOUT_ROWS,
        ratios = ratios,
        prompts = prompts,
        weights = List(count) { weightOf(it) },
    )

    fun toJson(): JSONObject = JSONObject().apply {
        put("enabled", enabled)
        put("columns", columns)
        put("ratios", JSONArray(ratios.map { it.toDouble() }))
        put("prompts", JSONArray(prompts))
        put("weights", JSONArray(List(count) { weightOf(it).toDouble() }))
    }

    companion object {
        /** Back from a recorded / imported strips layout (enabled). */
        fun fromInfo(info: RegionsInfo): RegionalLayout? {
            if (!info.isStrips || info.ratios.size != info.prompts.size) return null
            return RegionalLayout(
                enabled = true,
                columns = info.layout == RegionsInfo.LAYOUT_COLUMNS,
                ratios = info.ratios,
                prompts = info.prompts,
                weights = List(info.prompts.size) { info.weightOf(it) },
            )
        }

        fun fromJson(j: JSONObject): RegionalLayout {
            val ratios = j.optJSONArray("ratios")?.let { a -> List(a.length()) { a.optDouble(it, 0.0).toFloat() } }
                ?.takeIf { it.size in 2..4 && it.all { r -> r > 0f } }
                ?.let { r -> r.map { it / r.sum() } }
                ?: return RegionalLayout()
            val prompts = j.optJSONArray("prompts")?.let { a -> List(a.length()) { a.optString(it) } }.orEmpty()
            val weights = j.optJSONArray("weights")?.let { a -> List(a.length()) { a.optDouble(it, 1.0).toFloat() } }.orEmpty()
            return RegionalLayout(
                enabled = j.optBoolean("enabled", false),
                columns = j.optBoolean("columns", true),
                ratios = ratios,
                prompts = List(ratios.size) { prompts.getOrElse(it) { "" } },
                weights = List(ratios.size) { weights.getOrElse(it) { 1f }.coerceIn(RegionsInfo.WEIGHT_RANGE) },
            )
        }
    }
}

/** The layout is kept per model, like the other prompt-page fields. */
object RegionalStore {
    private const val PREFS = "regional_layouts"

    fun load(context: Context, modelId: String): RegionalLayout =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(modelId, null)
            ?.let { runCatching { RegionalLayout.fromJson(JSONObject(it)) }.getOrNull() }
            ?: RegionalLayout()

    fun save(context: Context, modelId: String, layout: RegionalLayout) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString(modelId, layout.toJson().toString()) }
    }
}

/** "main, region": the region keeps the main prompt's style and subject words. */
fun combineRegionPrompt(main: String, region: String): String {
    val m = main.trim().trimEnd(',').trim()
    val r = region.trim().trimStart(',').trim()
    return when {
        m.isEmpty() -> r
        r.isEmpty() -> m
        else -> "$m, $r"
    }
}

/**
 * One white-on-black mask per strip at [w]×[h], with soft edges between
 * strips (the backend normalises the overlap) and none at the image border.
 */
fun regionalStripMasks(layout: RegionalLayout, w: Int, h: Int): List<Bitmap> {
    val span = if (layout.columns) w else h
    val feather = (span * 0.03f).coerceAtLeast(2f)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE
        maskFilter = BlurMaskFilter(feather, BlurMaskFilter.Blur.NORMAL)
    }
    var start = 0f
    return layout.ratios.mapIndexed { i, ratio ->
        val end = if (i == layout.ratios.lastIndex) span.toFloat() else start + ratio * span
        // Outer edges reach past the border so the blur doesn't fade them.
        val a = if (i == 0) -feather * 3 else start
        val b = if (i == layout.ratios.lastIndex) span + feather * 3 else end
        val rect = if (layout.columns) RectF(a, -feather * 3, b, h + feather * 3) else RectF(-feather * 3, a, w + feather * 3, b)
        start = end
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
            bmp.eraseColor(AndroidColor.BLACK)
            Canvas(bmp).drawRect(rect, paint)
        }
    }
}

/**
 * The request's "regions" array: combined prompt + base64 PNG mask for every
 * region that has a prompt. [masks] are at the visible size; they are padded
 * to the backend canvas like every other upload. Null when nothing applies.
 */
fun buildRegionsJson(
    mainPrompt: String,
    prompts: List<String>,
    masks: List<Bitmap>,
    weights: List<Float>,
    effW: Int,
    effH: Int,
    canvasW: Int,
    canvasH: Int,
): String? {
    val arr = JSONArray()
    prompts.forEachIndexed { i, p ->
        if (p.isBlank()) return@forEachIndexed
        val mask = masks.getOrNull(i) ?: return@forEachIndexed
        val scaled = if (mask.width != effW || mask.height != effH) {
            Bitmap.createScaledBitmap(mask, effW, effH, true)
        } else {
            mask
        }
        val padded = padBitmapToCanvas(scaled, canvasW, canvasH)
        arr.put(
            JSONObject().apply {
                put("prompt", combineRegionPrompt(mainPrompt, p))
                put("mask", bitmapToBase64Png(padded))
                put("weight", weights.getOrElse(i) { 1f }.toDouble())
            },
        )
    }
    return if (arr.length() > 0) arr.toString() else null
}

/**
 * Features the backend at [host] announces on /health (this fork's backend:
 * "regions", "inpaint_blend_fix"). Empty for upstream backends, which answer
 * /health without a body; null when the backend can't be reached.
 */
suspend fun fetchBackendFeatures(host: String): Set<String>? = withContext(Dispatchers.IO) {
    runCatching {
        Http.client.newCall(Request.Builder().url("http://$host/health").get().build()).execute().use { res ->
            if (!res.isSuccessful) return@use null as Set<String>?
            val body = res.body?.string().orEmpty()
            val arr = runCatching { JSONObject(body).optJSONArray("features") }.getOrNull()
            val features = mutableSetOf<String>()
            if (arr != null) for (i in 0 until arr.length()) features += arr.optString(i)
            features
        }
    }.getOrNull()
}

@Composable
fun RegionalPromptDialog(
    layout: RegionalLayout,
    aspect: Float,
    onChange: (RegionalLayout) -> Unit,
    onDismiss: () -> Unit,
) {
    val latestLayout by rememberUpdatedState(layout)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.regional_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.regional_enable), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(checked = layout.enabled, onCheckedChange = { onChange(layout.copy(enabled = it)) })
                }
                Text(
                    stringResource(R.string.regional_hint, layout.count + 1),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.regional_count), style = MaterialTheme.typography.bodyMedium)
                    for (n in 2..4) {
                        FilterChip(selected = layout.count == n, onClick = { onChange(layout.withCount(n)) }, label = { Text("$n") })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = layout.columns,
                        onClick = { onChange(layout.copy(columns = true)) },
                        label = { Text(stringResource(R.string.regional_columns)) },
                    )
                    FilterChip(
                        selected = !layout.columns,
                        onClick = { onChange(layout.copy(columns = false)) },
                        label = { Text(stringResource(R.string.regional_rows)) },
                    )
                }
                RegionalPreview(layout, aspect, onChange)
                Text(
                    stringResource(R.string.regional_drag_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(R.string.regional_weight_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                layout.prompts.forEachIndexed { i, p ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(Color(RegionPalette.colors[i])),
                        )
                        Spacer(Modifier.width(8.dp))
                        // Same tag dictionary as the main prompt. Edits go through
                        // the latest layout so typing in one strip never undoes
                        // another strip's change.
                        DictionaryPromptField(
                            text = p,
                            onTextChange = { onChange(latestLayout.withPrompt(i, it)) },
                            label = { Text(stringResource(R.string.regional_prompt_n, i + 1)) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    RegionWeightSlider(layout.weightOf(i)) { onChange(layout.withWeight(i, it)) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.regional_done)) } },
    )
}

// Strips in the region colours, at the image's aspect ratio; drag anywhere
// to move the nearest divider.
@Composable
private fun RegionalPreview(layout: RegionalLayout, aspect: Float, onChange: (RegionalLayout) -> Unit) {
    val current by rememberUpdatedState(layout)
    val change by rememberUpdatedState(onChange)
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(max = 260.dp)
            .aspectRatio(aspect.coerceIn(0.4f, 2.5f), matchHeightConstraintsFirst = aspect < 1f)
            .clip(MaterialTheme.shapes.small)
            .pointerInput(Unit) {
                var divider = -1
                detectDragGestures(
                    onDragStart = { pos ->
                        val l = current
                        val along = if (l.columns) pos.x / size.width else pos.y / size.height
                        var acc = 0f
                        var best = -1
                        var bestDist = Float.MAX_VALUE
                        for (k in 0 until l.count - 1) {
                            acc += l.ratios[k]
                            val dist = abs(acc - along)
                            if (dist < bestDist) {
                                bestDist = dist
                                best = k
                            }
                        }
                        divider = best
                    },
                    onDrag = { pointer, drag ->
                        pointer.consume()
                        if (divider >= 0) {
                            val l = current
                            val delta = if (l.columns) drag.x / size.width else drag.y / size.height
                            change(l.movedDivider(divider, delta))
                        }
                    },
                )
            },
    ) {
        ComposeCanvas(Modifier.matchParentSize()) {
            var start = 0f
            layout.ratios.forEachIndexed { i, r ->
                val color = Color(RegionPalette.colors[i]).copy(alpha = 0.75f)
                if (layout.columns) {
                    drawRect(color, Offset(start * size.width, 0f), Size(r * size.width, size.height))
                } else {
                    drawRect(color, Offset(0f, start * size.height), Size(size.width, r * size.height))
                }
                start += r
                if (i < layout.ratios.lastIndex) {
                    if (layout.columns) {
                        drawLine(Color.White, Offset(start * size.width, 0f), Offset(start * size.width, size.height), strokeWidth = 4.dp.toPx())
                    } else {
                        drawLine(Color.White, Offset(0f, start * size.height), Offset(size.width, start * size.height), strokeWidth = 4.dp.toPx())
                    }
                }
            }
        }
        Row(Modifier.matchParentSize()) {
            if (layout.columns) {
                layout.ratios.forEachIndexed { i, r ->
                    Box(Modifier.weight(r).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        Text("${i + 1}", color = Color.White, style = MaterialTheme.typography.titleLarge)
                    }
                }
            }
        }
        if (!layout.columns) {
            Column(Modifier.matchParentSize()) {
                layout.ratios.forEachIndexed { i, r ->
                    Box(Modifier.weight(r).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text("${i + 1}", color = Color.White, style = MaterialTheme.typography.titleLarge)
                    }
                }
            }
        }
    }
}

/** Region weight, 0..2 in steps of 0.05 (shared with the canvas regions panel). */
@Composable
fun RegionWeightSlider(weight: Float, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.regional_weight, String.format(java.util.Locale.US, "%.2f", weight)),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.width(88.dp),
        )
        androidx.compose.material3.Slider(
            value = weight,
            onValueChange = { onChange((it * 20).roundToInt() / 20f) },
            valueRange = RegionsInfo.WEIGHT_RANGE,
            modifier = Modifier.weight(1f),
        )
    }
}
