package io.github.xororz.localdream.canvas

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Fixed region colours; a region keeps its colour for life. */
object RegionPalette {
    // Red comes last: the plain inpaint mask is tinted red.
    val colors = intArrayOf(
        0xFF1E88E5.toInt(), // blue
        0xFF43A047.toInt(), // green
        0xFFFDD835.toInt(), // yellow
        0xFF8E24AA.toInt(), // purple
        0xFFFB8C00.toInt(), // orange
        0xFF00ACC1.toInt(), // cyan
        0xFFD81B60.toInt(), // pink
        0xFFE53935.toInt(), // red
    )
    val max: Int get() = colors.size
}

/**
 * A painted area with its own prompt, for batch inpaint ("regions"). [mask] is
 * an ALPHA_8 bitmap the size of the document. Regions never overlap: painting
 * one removes those pixels from the others (the last paint wins), so the
 * masks together work as an index map. The colours only live in this overlay;
 * they are never part of the image sent to the model.
 */
class CanvasRegion(
    val id: Long,
    val color: Int,
    mask: Bitmap,
    prompt: String = "",
    seed: String = "",
    denoise: Float = 1f,
    weight: Float = 1f,
) {
    var mask: Bitmap = mask
        private set

    var prompt by mutableStateOf(prompt)

    /** Fixed seed as typed; blank = a new random seed every run. */
    var seed by mutableStateOf(seed)

    /** Inpaint strength inside the region; 1 redraws it from scratch. */
    var denoise by mutableFloatStateOf(denoise)

    /** Regional prompting weight, 0..2 (batch inpaint ignores it). */
    var weight by mutableFloatStateOf(weight)

    /** Seed the last run used, for "regenerate with the same seed". */
    var lastSeed by mutableStateOf<Long?>(null)

    /** Bumped when [mask] changes, so the overlay redraws. */
    var maskVersion by mutableIntStateOf(0)
        private set

    fun replaceMask(newMask: Bitmap) {
        mask = newMask
        maskVersion++
    }

    /** Removes [other]'s painted pixels from this region. */
    fun subtract(other: Bitmap) {
        Canvas(mask).drawBitmap(other, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) })
        maskVersion++
    }

    fun isPainted(): Boolean = Selection.fromMask(mask, null) != null
}

/**
 * What the magic button does with the regions. BATCH_INPAINT: one inpaint per
 * region, chained. REGIONAL: a single generation where each region gets its
 * own prompt (regional prompting, beta; needs the Local Dream Modifiers
 * switch and a backend that supports it).
 */
enum class RegionMode { BATCH_INPAINT, REGIONAL }

/** One area of a regional prompting run: prompt, ARGB mask at doc size, weight. */
data class RegionalArea(val prompt: String, val mask: Bitmap, val weight: Float)

/** One inpaint pass of a regions run, as handed to the generation screen. */
data class RegionPass(
    /** White-on-transparent ARGB mask at document size (feathered). */
    val mask: Bitmap,
    val prompt: String,
    val seed: Long,
    val denoise: Float,
)
