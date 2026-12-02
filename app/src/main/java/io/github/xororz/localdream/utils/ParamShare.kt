package io.github.xororz.localdream.utils

import io.github.xororz.localdream.data.GenerationMode
import io.github.xororz.localdream.data.ModelConfig
import io.github.xororz.localdream.ui.screens.GenerationParameters
import java.util.Base64
import kotlin.math.roundToInt
import org.json.JSONObject

enum class ParamShareField {
    PROMPT,
    NEGATIVE_PROMPT,
    STEPS,
    CFG,
    SEED,
    SCHEDULER,
    DENOISE_STRENGTH,
    MODE,
    // Fork: regional prompting layout (only while the Modifiers switch is on).
    REGIONS,
}

data class ImportedParams(
    val prompt: String? = null,
    val negativePrompt: String? = null,
    val steps: Int? = null,
    val cfg: Float? = null,
    val seed: Long? = null,
    val scheduler: String? = null,
    val denoiseStrength: Float? = null,
    val mode: GenerationMode? = null,
    // Context only (fork additions): shown in the import dialog, never applied.
    val modelId: String? = null,
    val modelName: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val inpaintBlendFix: Boolean? = null,
    val regions: io.github.xororz.localdream.data.RegionsInfo? = null,
    // Fields whose value was out of range and got clamped on import.
    val adjusted: Set<ParamShareField> = emptySet(),
    // Values that could not be used at all and were dropped.
    val droppedScheduler: String? = null,
    val droppedSeed: Boolean = false,
) {
    fun availableFields(): Set<ParamShareField> {
        // Switching mode requires user interaction (tab switching, source image
        // selection, etc.), so MODE is preserved in the JSON for context but is
        // not surfaced as an applicable field here.
        val set = mutableSetOf<ParamShareField>()
        if (prompt != null) set += ParamShareField.PROMPT
        if (negativePrompt != null) set += ParamShareField.NEGATIVE_PROMPT
        if (steps != null) set += ParamShareField.STEPS
        if (cfg != null) set += ParamShareField.CFG
        if (seed != null) set += ParamShareField.SEED
        if (scheduler != null) set += ParamShareField.SCHEDULER
        if (denoiseStrength != null) set += ParamShareField.DENOISE_STRENGTH
        // Only strips apply on the prompt page; painted regions' shapes live
        // in the canvas project (shown as a note instead).
        if (regions?.isStrips == true) set += ParamShareField.REGIONS
        return set
    }
}

/**
 * Clipboard format for generation parameters. The base format is upstream
 * Local Dream's (identity key + "v": 1); this fork only adds keys, so either
 * app reads what the other writes (unknown keys are ignored on both sides).
 *
 * Fork additions: an "_about" note so a chat assistant can edit the payload
 * and hand back something valid, model_name / width / height /
 * inpaint_blend_fix as read-only context, pretty-printed plain JSON, and a
 * tolerant import (JSON inside code fences or surrounding text, values
 * clamped to the ranges the UI allows).
 */
object ParamShare {
    private const val MARKER_PREFIX = "LDPARAMS:"
    private const val IDENTITY_KEY = "_localdream_params"
    private const val SCHEMA_VERSION = 1

    // Written into every payload; kept in English since it is read by chat
    // assistants rather than shown in the app.
    private val ABOUT = "Local Dream generation parameters. To change them, edit the values and copy " +
        "the whole JSON back (keep \"$IDENTITY_KEY\": true); Local Dream offers to import it from " +
        "the clipboard. Applied on import: prompt, negative_prompt (text), steps (integer " +
        "${ModelConfig.STEPS_RANGE.start.roundToInt()}-${ModelConfig.STEPS_RANGE.endInclusive.roundToInt()}), " +
        "cfg (number ${ModelConfig.CFG_RANGE.start.roundToInt()}-${ModelConfig.CFG_RANGE.endInclusive.roundToInt()}), " +
        "seed (integer >= 0; remove the key for a random seed), scheduler (one of " +
        ModelConfig.VALID_SCHEDULERS.joinToString(", ") + "), denoise_strength (0-1, img2img/inpaint only: " +
        "how much of the input image is redrawn), regions (regional prompting, only with that setting on: " +
        "layout \"columns\" or \"rows\" with one ratio and one prompt per region, 2-4 regions, optional " +
        "\"weights\" 0-2 per region (below 1 mixes the main prompt back in, above 1 wins the borders); each region " +
        "runs on the main prompt plus its own; \"painted\" regions come from the canvas and are not applied). " +
        "Context only, not applied: model_id, model_name, " +
        "width, height, mode, inpaint_blend_fix. Unknown keys are ignored and out-of-range values " +
        "are clamped."

    fun buildJson(
        params: GenerationParameters,
        modelId: String?,
        fields: Set<ParamShareField>,
        modelName: String? = null,
        inpaintBlendFix: Boolean? = null,
        pretty: Boolean = false,
    ): String {
        val json = JSONObject()
        json.put(IDENTITY_KEY, true)
        json.put("v", SCHEMA_VERSION)
        json.put("_about", ABOUT)
        if (!modelId.isNullOrBlank()) json.put("model_id", modelId)
        if (!modelName.isNullOrBlank()) json.put("model_name", modelName)
        if (ParamShareField.PROMPT in fields) json.put("prompt", params.prompt)
        if (ParamShareField.NEGATIVE_PROMPT in fields) {
            json.put("negative_prompt", params.negativePrompt)
        }
        if (ParamShareField.STEPS in fields) json.put("steps", params.steps)
        if (ParamShareField.CFG in fields) json.put("cfg", params.cfg.toDouble())
        if (ParamShareField.SEED in fields) {
            params.seed?.let { json.put("seed", it) }
        }
        if (ParamShareField.SCHEDULER in fields) json.put("scheduler", params.scheduler)
        if (ParamShareField.DENOISE_STRENGTH in fields) {
            json.put("denoise_strength", params.denoiseStrength.toDouble())
        }
        // Mode is included as metadata (not a user-selectable field) when known.
        if (params.mode != GenerationMode.UNKNOWN) json.put("mode", params.mode.name)
        if (params.width > 0 && params.height > 0) {
            json.put("width", params.width)
            json.put("height", params.height)
        }
        inpaintBlendFix?.let { json.put("inpaint_blend_fix", it) }
        if (ParamShareField.REGIONS in fields) params.regions?.let { json.put("regions", it.toJson()) }
        return if (pretty) json.toString(2) else json.toString()
    }

    fun encodeForClipboard(jsonStr: String, useBase64: Boolean): String {
        if (!useBase64) return jsonStr
        // Base64 carries the compact form; indentation would only add bytes.
        val compact = runCatching { JSONObject(jsonStr).toString() }.getOrDefault(jsonStr)
        val b64 = Base64.getEncoder()
            .encodeToString(compact.toByteArray(Charsets.UTF_8))
        return "$MARKER_PREFIX$b64"
    }

    // The outermost {...} in the text, so JSON wrapped in a code fence or in a
    // chat reply ("Here are the updated parameters: {...}") still imports.
    // The identity key check below keeps arbitrary clipboard JSON out.
    private fun extractJsonObject(text: String): String? {
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        return if (start >= 0 && end > start) text.substring(start, end + 1) else null
    }

    fun tryDecode(raw: String?): ImportedParams? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        val jsonStr = when {
            trimmed.startsWith(MARKER_PREFIX) -> {
                val payload = trimmed.removePrefix(MARKER_PREFIX).trim()
                runCatching {
                    String(Base64.getDecoder().decode(payload), Charsets.UTF_8)
                }.getOrNull() ?: return null
            }

            else -> extractJsonObject(trimmed) ?: return null
        }
        return runCatching {
            val json = JSONObject(jsonStr)
            if (!json.optBoolean(IDENTITY_KEY, false)) return null
            val adjusted = mutableSetOf<ParamShareField>()

            fun has(key: String) = json.has(key) && !json.isNull(key)

            val steps = if (has("steps")) {
                val v = json.optDouble("steps")
                if (v.isNaN()) {
                    null
                } else {
                    val range = ModelConfig.STEPS_RANGE.start.roundToInt()..ModelConfig.STEPS_RANGE.endInclusive.roundToInt()
                    val clamped = v.roundToInt().coerceIn(range)
                    if (clamped.toDouble() != v) adjusted += ParamShareField.STEPS
                    clamped
                }
            } else {
                null
            }
            val cfg = if (has("cfg")) {
                val v = json.optDouble("cfg")
                if (v.isNaN()) {
                    null
                } else {
                    val clamped = v.toFloat().coerceIn(ModelConfig.CFG_RANGE)
                    if (clamped.toDouble() != v.toFloat().toDouble()) adjusted += ParamShareField.CFG
                    clamped
                }
            } else {
                null
            }
            val denoise = if (has("denoise_strength")) {
                val v = json.optDouble("denoise_strength")
                if (v.isNaN()) {
                    null
                } else {
                    val clamped = v.toFloat().coerceIn(0f, 1f)
                    if (clamped.toDouble() != v.toFloat().toDouble()) adjusted += ParamShareField.DENOISE_STRENGTH
                    clamped
                }
            } else {
                null
            }
            val rawSeed = if (has("seed")) {
                when (val v = json.opt("seed")) {
                    is Number -> v.toLong()
                    is String -> v.trim().toLongOrNull()
                    else -> null
                }
            } else {
                null
            }
            val seed = rawSeed?.takeIf { it >= 0 }
            val rawScheduler = if (has("scheduler")) json.optString("scheduler").trim() else null
            val scheduler = rawScheduler?.takeIf { it in ModelConfig.VALID_SCHEDULERS }

            ImportedParams(
                prompt = if (has("prompt")) json.optString("prompt") else null,
                negativePrompt = if (has("negative_prompt")) json.optString("negative_prompt") else null,
                steps = steps,
                cfg = cfg,
                seed = seed,
                scheduler = scheduler,
                denoiseStrength = denoise,
                mode = if (has("mode")) {
                    runCatching { GenerationMode.valueOf(json.optString("mode")) }.getOrNull()
                } else {
                    null
                },
                modelId = if (has("model_id")) json.optString("model_id").takeIf { it.isNotBlank() } else null,
                modelName = if (has("model_name")) json.optString("model_name").takeIf { it.isNotBlank() } else null,
                width = if (has("width")) json.optInt("width").takeIf { it > 0 } else null,
                height = if (has("height")) json.optInt("height").takeIf { it > 0 } else null,
                inpaintBlendFix = if (has("inpaint_blend_fix")) json.optBoolean("inpaint_blend_fix") else null,
                regions = io.github.xororz.localdream.data.RegionsInfo.fromJson(json.optJSONObject("regions")),
                adjusted = adjusted,
                droppedScheduler = rawScheduler?.takeIf { scheduler == null && it.isNotEmpty() },
                droppedSeed = has("seed") && seed == null,
            )
        }.getOrNull()
    }
}
