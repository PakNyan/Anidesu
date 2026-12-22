package id.shisen.app.data.amv

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.round

/**
 * Mengekstrak metadata durasi/resolusi nyata dan sampel frame visual terkompresi dari klip video lokal
 * agar Gemini dapat menganalisis adegan nyata sambil menjaga payload multimodal di bawah 20 MB.
 */
object VideoFrameSampler {
    private const val TAG = "VideoFrameSampler"
    private const val DEFAULT_SAMPLE_COUNT = 8
    private const val MAX_FRAME_WIDTH = 512

    suspend fun inspectAndSample(
        context: Context,
        uri: Uri,
        sampleCount: Int = DEFAULT_SAMPLE_COUNT
    ): Result<AmvLocalVideoInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val displayName = AudioBeatAnalyzer.queryDisplayName(context, uri) ?: "video_clip.mp4"
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                val durationSec = (durationMs / 1000.0).coerceAtLeast(0.5)
                val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                    ?.toIntOrNull() ?: 0
                val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    ?.toIntOrNull() ?: 0

                val count = sampleCount.coerceIn(4, 12)
                val safeStart = (durationSec * 0.04).coerceAtMost(durationSec * 0.2)
                val safeEnd = (durationSec * 0.96).coerceAtLeast(safeStart + 0.2)
                val step = if (count > 1) (safeEnd - safeStart) / (count - 1) else 0.0

                val frames = ArrayList<SampledVideoFrame>(count)
                for (i in 0 until count) {
                    val tsSec = (safeStart + step * i).coerceIn(0.0, durationSec)
                    val timeUs = (tsSec * 1_000_000L).toLong()
                    val raw = runCatching {
                        retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    }.getOrNull()
                    if (raw != null) {
                        val scaled = scaleDown(raw, MAX_FRAME_WIDTH)
                        if (scaled !== raw) raw.recycle()
                        frames.add(SampledVideoFrame(round2(tsSec), scaled))
                    }
                }

                AmvLocalVideoInfo(
                    uriString = uri.toString(),
                    displayName = displayName,
                    durationSec = round2(durationSec),
                    width = width,
                    height = height,
                    sampledFrames = frames
                )
            } finally {
                runCatching { retriever.release() }
            }
        }.onFailure { err ->
            Log.e(TAG, "Video inspection failed", err)
        }
    }

    private fun scaleDown(source: Bitmap, maxWidth: Int): Bitmap {
        if (source.width <= maxWidth || source.width <= 0 || source.height <= 0) return source
        val ratio = maxWidth.toFloat() / source.width.toFloat()
        val targetH = (source.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, maxWidth, targetH, true)
    }

    private fun round2(v: Double): Double = round(v * 100.0) / 100.0
}
