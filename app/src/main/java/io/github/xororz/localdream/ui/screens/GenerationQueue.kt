package io.github.xororz.localdream.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect as AndroidRect
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.xororz.localdream.R
import io.github.xororz.localdream.data.GenerationMode
import io.github.xororz.localdream.service.BackgroundGenerationService
import java.io.File
import kotlin.random.Random

enum class QueueJobStatus { PENDING, RUNNING, DONE, FAILED, CANCELLED }

/**
 * The prompt-page state an inpaint result needs to be stitched back into the
 * original image on save, captured when the job is queued (the screen may
 * have moved on to another image by the time it finishes).
 */
data class StitchSnapshot(
    val isInpaintMode: Boolean,
    val selectedImageUri: Uri?,
    val cropRect: AndroidRect?,
    val maskBitmap: Bitmap?,
    val drawingOverlay: Bitmap?,
    val hasOriginalImage: Boolean,
)

/**
 * One queued generation: an immutable snapshot of everything the request
 * needs, taken when it was queued, so editing the prompt page afterwards
 * never changes it. Image, mask and references are copies in [dir].
 *
 * [params] carries the request (width/height = backend canvas size), the
 * resolved seed and the mode; [canvasGroup] is set for jobs started from the
 * canvas, whose results go back to the canvas overlay.
 *
 * Regions runs chain their jobs: [chainInput] takes the previous job's result
 * as the input image (written just before the job runs), and [intermediate]
 * results are passed on without going to the history.
 */
class QueueJob(
    val id: Long,
    val params: GenerationParameters,
    val effectiveWidth: Int,
    val effectiveHeight: Int,
    val aspectRatio: String,
    val backendHost: String,
    val inpaintBlendFix: Boolean,
    val dir: File,
    val hasImage: Boolean,
    val hasMask: Boolean,
    val hasRefs: Boolean,
    val canvasGroup: Long? = null,
    val stitch: StitchSnapshot? = null,
    val chainInput: Boolean = false,
    val intermediate: Boolean = false,
    /** Regional prompting: the "regions" array is in [regionsFile]. */
    val hasRegions: Boolean = false,
) {
    var status by mutableStateOf(QueueJobStatus.PENDING)
    var error by mutableStateOf<String?>(null)

    val isCanvas: Boolean get() = canvasGroup != null
    val isFinished: Boolean
        get() = status == QueueJobStatus.DONE || status == QueueJobStatus.FAILED ||
            status == QueueJobStatus.CANCELLED

    val imageFile: File get() = File(dir, "image.txt")
    val maskFile: File get() = File(dir, "mask.txt")
    val refsFile: File get() = File(dir, "references.json")
    val regionsFile: File get() = File(dir, "regions.json")

    fun toIntent(context: Context): Intent = Intent(context, BackgroundGenerationService::class.java).apply {
        putExtra("prompt", params.prompt)
        putExtra("negative_prompt", params.negativePrompt)
        putExtra("steps", params.steps)
        putExtra("cfg", params.cfg)
        params.seed?.let { putExtra("seed", it) }
        putExtra("width", params.width)
        putExtra("height", params.height)
        putExtra("effective_width", effectiveWidth)
        putExtra("effective_height", effectiveHeight)
        putExtra("denoise_strength", params.denoiseStrength)
        putExtra("use_opencl", params.useOpenCL)
        putExtra("scheduler", params.scheduler)
        putExtra("aspect_ratio", aspectRatio)
        putExtra("batch_index", 0)
        putExtra("backend_host", backendHost)
        putExtra("inpaint_blend_fix", inpaintBlendFix)
        if (hasImage) {
            putExtra("has_image", true)
            putExtra("image_path", imageFile.absolutePath)
            if (hasMask) {
                putExtra("has_mask", true)
                putExtra("mask_path", maskFile.absolutePath)
            }
        }
        if (hasRefs) {
            putExtra("has_reference_images", true)
            putExtra("refs_path", refsFile.absolutePath)
        }
        if (hasRegions) putExtra("regions_path", regionsFile.absolutePath)
    }
}

object QueueFiles {
    private fun root(context: Context) = File(context.filesDir, "queue")

    fun newDir(context: Context, id: Long): File = File(root(context), id.toString()).apply {
        deleteRecursively()
        mkdirs()
    }

    /** Leftovers from a queue that died with the process are never resumed. */
    fun clearAll(context: Context) {
        root(context).deleteRecursively()
    }
}

/**
 * A random seed fixed when the job is queued, so every queued image is
 * reproducible from its history entry. Kept below 2^31 so it fits both the
 * backend's unsigned 32-bit seed and any signed-int handling on the way.
 */
fun randomQueueSeed(): Long = Random.nextLong(0L, 1L shl 31)

private fun formatEta(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(1)
    return if (totalSec < 60) "${totalSec}s" else "${totalSec / 60}m${"%02d".format(totalSec % 60)}s"
}

@Composable
private fun modeLabel(mode: GenerationMode): String = when (mode) {
    GenerationMode.TXT2IMG -> "txt2img"
    GenerationMode.IMG2IMG -> "img2img"
    GenerationMode.INPAINT -> "inpaint"
    GenerationMode.EDIT -> "edit"
    else -> mode.name.lowercase()
}

/**
 * Queue list under the Generate button: running and pending jobs (cancel,
 * reorder), and failed ones until dismissed or cleared. [etaMs] is the estimated time
 * for what is left, from the last finished job's duration.
 */
@Composable
fun GenerationQueuePanel(
    jobs: List<QueueJob>,
    etaMs: Long?,
    onCancel: (QueueJob) -> Unit,
    onMove: (QueueJob, Int) -> Unit,
    onClearFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val waiting = jobs.count { it.status == QueueJobStatus.PENDING }
    ElevatedCard(modifier = modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
        Column(Modifier.padding(vertical = 8.dp)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.queue_title, waiting), style = MaterialTheme.typography.titleMedium)
                    if (etaMs != null && etaMs > 0) {
                        Text(
                            stringResource(R.string.queue_eta, formatEta(etaMs)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (jobs.any { it.isFinished }) {
                    TextButton(onClick = onClearFinished) { Text(stringResource(R.string.queue_clear_finished)) }
                }
            }
            val pendingIds = jobs.filter { it.status == QueueJobStatus.PENDING }.map { it.id }
            jobs.forEachIndexed { index, job ->
                if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                QueueRow(
                    job = job,
                    canMoveUp = job.status == QueueJobStatus.PENDING && pendingIds.firstOrNull() != job.id,
                    canMoveDown = job.status == QueueJobStatus.PENDING && pendingIds.lastOrNull() != job.id,
                    onCancel = { onCancel(job) },
                    onMove = { onMove(job, it) },
                )
            }
        }
    }
}

@Composable
private fun QueueRow(
    job: QueueJob,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onCancel: () -> Unit,
    onMove: (Int) -> Unit,
) {
    val status = when (job.status) {
        QueueJobStatus.PENDING -> stringResource(R.string.queue_status_pending)
        QueueJobStatus.RUNNING -> stringResource(R.string.queue_status_running)
        QueueJobStatus.DONE -> stringResource(R.string.queue_status_done)
        QueueJobStatus.FAILED -> stringResource(R.string.queue_status_failed)
        QueueJobStatus.CANCELLED -> stringResource(R.string.queue_status_cancelled)
    }
    val statusColor = when (job.status) {
        QueueJobStatus.RUNNING -> MaterialTheme.colorScheme.primary
        QueueJobStatus.FAILED -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                job.params.prompt.ifBlank { "—" },
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val details = buildString {
                append(status)
                append(" · ")
                append(modeLabel(job.params.mode))
                if (job.isCanvas) append(" · canvas")
                if (job.hasRegions) append(" · regional")
                job.params.seed?.let { append(" · seed $it") }
                job.error?.let { append(" · $it") }
            }
            Text(
                details,
                style = MaterialTheme.typography.bodySmall,
                color = statusColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (job.status == QueueJobStatus.PENDING) {
            IconButton(onClick = { onMove(-1) }, enabled = canMoveUp, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.KeyboardArrowUp, contentDescription = stringResource(R.string.queue_move_up))
            }
            IconButton(onClick = { onMove(1) }, enabled = canMoveDown, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = stringResource(R.string.queue_move_down))
            }
        }
        // Waiting / running: cancel. Failed: dismiss (done and cancelled
        // jobs leave the list on their own).
        IconButton(onClick = onCancel, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.queue_cancel))
        }
    }
}
