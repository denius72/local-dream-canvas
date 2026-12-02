package io.github.xororz.localdream.data

import android.content.Context
import androidx.core.content.edit

/**
 * Fork options that change Local Dream's default behaviour beyond the canvas
 * (Settings → Local Dream Modifiers). Stored in "app_prefs" next to the
 * prompt-metadata setting, which the same section shows.
 */
object ModifierOptions {
    private const val PREFS = "app_prefs"

    // Sent as "inpaint_blend_fix" in every /generate request. The backend
    // applies it to the LCM scheduler (DMD2 models); off gives upstream's
    // inpaint behaviour.
    private const val KEY_INPAINT_BLEND_FIX = "inpaint_blend_fix"
    private const val DEFAULT_INPAINT_BLEND_FIX = true

    fun inpaintBlendFix(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getBoolean(KEY_INPAINT_BLEND_FIX, DEFAULT_INPAINT_BLEND_FIX)

    fun setInpaintBlendFix(context: Context, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean(KEY_INPAINT_BLEND_FIX, value) }
    }

    // Generation queue on the model screen: Generate stays available while an
    // image is being made and adds to a queue. Off gives upstream's behaviour
    // (button locked while running, batch loop re-reading the screen).
    private const val KEY_GENERATION_QUEUE = "generation_queue"
    private const val DEFAULT_GENERATION_QUEUE = true

    fun generationQueue(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getBoolean(KEY_GENERATION_QUEUE, DEFAULT_GENERATION_QUEUE)

    fun setGenerationQueue(context: Context, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean(KEY_GENERATION_QUEUE, value) }
    }

    // Regional prompting (beta): one prompt per area of the image, in a single
    // generation. Changes the backend's denoising loop, so it is opt-in.
    private const val KEY_REGIONAL_PROMPTING = "regional_prompting"
    private const val DEFAULT_REGIONAL_PROMPTING = false

    fun regionalPrompting(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getBoolean(KEY_REGIONAL_PROMPTING, DEFAULT_REGIONAL_PROMPTING)

    fun setRegionalPrompting(context: Context, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean(KEY_REGIONAL_PROMPTING, value) }
    }

    // Prompt wildcards: {a|b|c} picks one option per image (utils/Wildcards).
    // Off keeps braces as plain prompt text, as upstream does.
    private const val KEY_WILDCARDS = "prompt_wildcards"
    private const val DEFAULT_WILDCARDS = true

    fun wildcards(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getBoolean(KEY_WILDCARDS, DEFAULT_WILDCARDS)

    fun setWildcards(context: Context, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean(KEY_WILDCARDS, value) }
    }
}
