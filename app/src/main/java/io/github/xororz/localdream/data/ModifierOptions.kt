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
}
