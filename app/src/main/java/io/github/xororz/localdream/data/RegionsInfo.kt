package io.github.xororz.localdream.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Regional prompting (beta) as recorded with a generation: the layout and the
 * region prompts, never pixels. [layout] is "columns" or "rows" (prompt-page
 * strips, sized by [ratios]) or "painted" (canvas regions, whose shapes live
 * only in the canvas project). The prompts are the regions' own, without the
 * main prompt the backend puts in front.
 *
 * Recorded, shown, shared and applied only while Settings → Local Dream
 * Modifiers → Regional prompting is on.
 */
data class RegionsInfo(
    val layout: String,
    val ratios: List<Float> = emptyList(),
    val prompts: List<String>,
    /** Region weights (0..2); empty = all 1. */
    val weights: List<Float> = emptyList(),
) {
    val isStrips: Boolean get() = layout == LAYOUT_COLUMNS || layout == LAYOUT_ROWS

    fun weightOf(i: Int): Float = weights.getOrElse(i) { 1f }

    fun toJson(): JSONObject = JSONObject().apply {
        put("layout", layout)
        if (ratios.isNotEmpty()) put("ratios", JSONArray(ratios.map { (it * 1000).toInt() / 1000.0 }))
        put("prompts", JSONArray(prompts))
        if (weights.any { it != 1f }) put("weights", JSONArray(weights.map { (it * 100).toInt() / 100.0 }))
    }

    /** One line for the parameters dialog / PNG metadata. */
    fun summary(): String = prompts.mapIndexed { i, p ->
        val w = weightOf(i)
        if (w != 1f) "${i + 1} (×${trim(w)}): $p" else "${i + 1}: $p"
    }.joinToString(" | ")

    companion object {
        const val LAYOUT_COLUMNS = "columns"
        const val LAYOUT_ROWS = "rows"
        const val LAYOUT_PAINTED = "painted"
        val WEIGHT_RANGE = 0f..2f

        private fun trim(f: Float): String =
            String.format(java.util.Locale.US, "%.2f", f).trimEnd('0').trimEnd('.')

        /** Tolerant: unknown layouts, bad ratios or empty prompts give null. */
        fun fromJson(j: JSONObject?): RegionsInfo? {
            j ?: return null
            val layout = j.optString("layout").takeIf { it in setOf(LAYOUT_COLUMNS, LAYOUT_ROWS, LAYOUT_PAINTED) } ?: return null
            val prompts = j.optJSONArray("prompts")?.let { a -> List(a.length()) { a.optString(it) } }
                ?.takeIf { it.size in 1..8 } ?: return null
            val ratios = j.optJSONArray("ratios")?.let { a -> List(a.length()) { a.optDouble(it, 0.0).toFloat() } }
                ?.takeIf { r -> r.size == prompts.size && r.all { it > 0f } }
                ?.let { r -> r.map { it / r.sum() } }
                .orEmpty()
            if (layout != LAYOUT_PAINTED && (ratios.size !in 2..4)) return null
            val weights = j.optJSONArray("weights")?.let { a ->
                List(a.length()) { a.optDouble(it, 1.0).toFloat().coerceIn(WEIGHT_RANGE) }
            }?.takeIf { it.size == prompts.size }.orEmpty()
            return RegionsInfo(layout, ratios, prompts, weights)
        }

        fun parse(text: String?): RegionsInfo? =
            text?.let { runCatching { fromJson(JSONObject(it)) }.getOrNull() }
    }
}
