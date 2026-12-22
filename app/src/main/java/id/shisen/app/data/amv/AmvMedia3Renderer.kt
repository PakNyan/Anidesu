package id.shisen.app.data.amv

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.Clock
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultAssetLoaderFactory
import androidx.media3.transformer.DefaultDecoderFactory
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume

data class RenderProgressUpdate(
    val fraction: Float,
    val statusText: String
)

/**
 * Merakit klip video lokal atau potongan segmen HLS (.ts/.m4s) menjadi file .mp4
 * menggunakan akselerasi lokal perangkat:
 * - GPU OpenGL ES (`Presentation` crop/scale via Media3 Effect)
 * - Hardware MediaCodec decoder & H.264 encoder (dengan fallback otomatis ke CPU software)
 * - Penggabungan akhir cepat via `MediaExtractor` + `MediaMuxer` di RAM/CPU tanpa re-encode ulang.
 */
@OptIn(UnstableApi::class)
object AmvMedia3Renderer {
    private const val TAG = "AmvMedia3Renderer"
    private const val DEFAULT_VIDEO_BITRATE = 8_000_000
    private const val STALL_TIMEOUT_MS = 20_000L
    private const val MIN_CUT_DURATION_MS = 300L

    private data class CutSpec(
        val uri: Uri,
        val mimeType: String?,
        val startMs: Long,
        val endMs: Long,
        val targetEndUs: Long,
        val label: String
    )

    private data class RenderedPart(
        val file: File,
        val trimStartUs: Long,
        val maxDurationUs: Long,
        val targetEndUs: Long
    )

    internal fun computeTargetDimensions(ratio: AmvAspectRatio): Pair<Int, Int> {
        val (rawW, rawH) = when (ratio) {
            AmvAspectRatio.VERTICAL_9_16 -> 1080 to 1920
            AmvAspectRatio.LANDSCAPE_16_9 -> 1920 to 1080
            AmvAspectRatio.SQUARE_1_1 -> 1080 to 1080
        }
        // Gunakan dimensi genap (kompatibel H.264 hardware 1080p)
        val w = (rawW / 2) * 2
        val h = (rawH / 2) * 2
        return w.coerceAtLeast(320) to h.coerceAtLeast(320)
    }

    suspend fun renderToMp4(
        context: Context,
        videoUri: Uri,
        audioUri: Uri?,
        edl: AmvEdl,
        audioStartMs: Long = 0L,
        audioEndMs: Long? = null,
        onProgress: (Float) -> Unit,
        onStatus: (RenderProgressUpdate) -> Unit = { onProgress(it.fraction) }
    ): Result<File> {
        if (edl.cuts.isEmpty()) {
            return Result.failure(IllegalStateException("Daftar cut EDL kosong."))
        }
        var cumUs = 0L
        val specs = edl.cuts.map { cut ->
            val startMs = (cut.startSec * 1000.0).toLong().coerceAtLeast(0L)
            val exactDurMs = (cut.durationSec.takeIf { it > 0.1 } ?: (cut.endSec - cut.startSec))
                .let { kotlin.math.round(it * 1000.0).toLong() }
                .coerceAtLeast(MIN_CUT_DURATION_MS)
            val endMs = startMs + exactDurMs
            cumUs += exactDurMs * 1000L
            CutSpec(
                uri = videoUri,
                mimeType = null,
                startMs = startMs,
                endMs = endMs,
                targetEndUs = cumUs,
                label = "Klip #${cut.index}"
            )
        }
        return renderClipByClipAndMux(
            context = context,
            specs = specs,
            ratio = resolveRatio(edl.aspectRatio),
            audioUri = audioUri,
            audioStartMs = audioStartMs,
            audioEndMs = audioEndMs,
            onStatus = { update ->
                onProgress(update.fraction)
                onStatus(update)
            }
        )
    }

    suspend fun renderCutClipsToMp4(
        context: Context,
        cutClips: List<DownloadedCutClip>,
        aspectRatioValue: String,
        audioUri: Uri?,
        audioStartMs: Long = 0L,
        audioEndMs: Long? = null,
        onProgress: (Float) -> Unit,
        onStatus: (RenderProgressUpdate) -> Unit = { onProgress(it.fraction) }
    ): Result<File> {
        if (cutClips.isEmpty()) {
            return Result.failure(IllegalStateException("Tidak ada potongan HLS untuk dirakit."))
        }
        var cumUs = 0L
        val specs = cutClips.map { clip ->
            val startMs = clip.clipStartMs.coerceAtLeast(0L)
            val exactDurMs = (clip.cut.durationSec.takeIf { it > 0.1 }?.let { kotlin.math.round(it * 1000.0).toLong() }
                ?: (clip.clipEndMs - startMs))
                .coerceAtLeast(MIN_CUT_DURATION_MS)
            val endMs = startMs + exactDurMs
            cumUs += exactDurMs * 1000L
            val ext = clip.localFile.extension.lowercase()
            val mime = when (ext) {
                "ts", "m2ts" -> MimeTypes.VIDEO_MP2T
                "mp4", "m4s", "m4v" -> MimeTypes.VIDEO_MP4
                else -> null
            }
            CutSpec(
                uri = Uri.fromFile(clip.localFile),
                mimeType = mime,
                startMs = startMs,
                endMs = endMs,
                targetEndUs = cumUs,
                label = "Ep ${clip.cut.episodeNumber} #${clip.cut.index}"
            )
        }
        return renderClipByClipAndMux(
            context = context,
            specs = specs,
            ratio = resolveRatio(aspectRatioValue),
            audioUri = audioUri,
            audioStartMs = audioStartMs,
            audioEndMs = audioEndMs,
            onStatus = { update ->
                onProgress(update.fraction)
                onStatus(update)
            }
        )
    }

    private suspend fun renderClipByClipAndMux(
        context: Context,
        specs: List<CutSpec>,
        ratio: AmvAspectRatio,
        audioUri: Uri?,
        audioStartMs: Long,
        audioEndMs: Long?,
        onStatus: (RenderProgressUpdate) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val outDir = File(context.cacheDir, "amv").apply { mkdirs() }
        val partsDir = File(outDir, "parts_${System.currentTimeMillis()}").apply { mkdirs() }
        val finalFile = File(outDir, "amv_${System.currentTimeMillis()}.mp4")
        val (targetW, targetH) = computeTargetDimensions(ratio)

        try {
            val renderedParts = ArrayList<RenderedPart>(specs.size)
            val totalCuts = specs.size
            val videoShare = if (audioUri != null) 0.80f else 0.90f
            var preferHardwareEncoder = true
            var skippedCount = 0

            for ((idx, spec) in specs.withIndex()) {
                coroutineContext.ensureActive()
                val baseFrac = (idx.toFloat() / totalCuts) * videoShare
                val perCutWeight = (1f / totalCuts) * videoShare
                val accelLabel = if (preferHardwareEncoder) "GPU/CPU" else "CPU Fallback"
                onStatus(
                    RenderProgressUpdate(
                        fraction = baseFrac.coerceIn(0f, 0.98f),
                        statusText = "Render ${idx + 1}/$totalCuts (${spec.label}) · $accelLabel ${targetW}×${targetH}"
                    )
                )

                val partFile = File(partsDir, "part_${idx.toString().padStart(3, '0')}.mp4")
                val clipResult = renderSingleCutWithRetries(
                    context = context,
                    spec = spec,
                    targetW = targetW,
                    targetH = targetH,
                    removeAudio = audioUri != null,
                    outputFile = partFile,
                    preferHardwareEncoder = preferHardwareEncoder,
                    onClipProgress = { localP ->
                        val totalP = (baseFrac + localP.coerceIn(0f, 1f) * perCutWeight).coerceIn(0f, 0.98f)
                        onStatus(
                            RenderProgressUpdate(
                                fraction = totalP,
                                statusText = "Render ${idx + 1}/$totalCuts (${spec.label}) · $accelLabel ${targetW}×${targetH}"
                            )
                        )
                    }
                )

                val rendered = clipResult.getOrNull()
                if (rendered != null && rendered.file.exists() && rendered.file.length() > 1024L) {
                    renderedParts.add(rendered)
                } else {
                    val err = clipResult.exceptionOrNull()
                    if (err is CancellationException) throw err
                    Log.w(TAG, "Cut ${idx + 1} gagal dirender (${spec.label}): ${err?.message}")
                    if (preferHardwareEncoder) {
                        preferHardwareEncoder = false
                        val retryFile = File(partsDir, "part_${idx.toString().padStart(3, '0')}_sw.mp4")
                        val swRes = renderSingleCutWithRetries(
                            context = context,
                            spec = spec,
                            targetW = targetW,
                            targetH = targetH,
                            removeAudio = audioUri != null,
                            outputFile = retryFile,
                            preferHardwareEncoder = false,
                            onClipProgress = { localP ->
                                val totalP = (baseFrac + localP.coerceIn(0f, 1f) * perCutWeight).coerceIn(0f, 0.98f)
                                onStatus(
                                    RenderProgressUpdate(
                                        fraction = totalP,
                                        statusText = "Render ulang ${idx + 1}/$totalCuts (${spec.label}) · CPU"
                                    )
                                )
                            }
                        )
                        val swPart = swRes.getOrNull()
                        if (swPart != null && swPart.file.exists() && swPart.file.length() > 1024L) {
                            renderedParts.add(swPart)
                        } else {
                            if (swRes.exceptionOrNull() is CancellationException) throw swRes.exceptionOrNull()!!
                            skippedCount++
                        }
                    } else {
                        skippedCount++
                    }
                }
            }

            if (renderedParts.isEmpty()) {
                return@withContext Result.failure(
                    IllegalStateException("Semua potongan video gagal didecode oleh codec perangkat.")
                )
            }

            val totalDurationMs = renderedParts.lastOrNull()?.let { it.targetEndUs / 1000L }
                ?.coerceAtLeast(1000L)
                ?: renderedParts.sumOf { it.maxDurationUs / 1000L }.coerceAtLeast(1000L)

            var preparedAudioFile: File? = null
            if (audioUri != null) {
                coroutineContext.ensureActive()
                onStatus(RenderProgressUpdate(0.84f, "Menyiapkan potongan musik AAC di RAM/CPU..."))
                val audioOut = File(partsDir, "music_aac.m4a")
                val safeStartMs = audioStartMs.coerceAtLeast(0L)
                val maxAudioSpanMs = audioEndMs?.let { (it - safeStartMs).coerceAtLeast(1000L) } ?: totalDurationMs
                val effectiveAudioDurMs = minOf(totalDurationMs, maxAudioSpanMs).coerceAtLeast(1000L)
                preparedAudioFile = encodeAudioTrackToAac(
                    context = context,
                    audioUri = audioUri,
                    startMs = safeStartMs,
                    durationMs = effectiveAudioDurMs,
                    outputFile = audioOut
                ).getOrNull()
            }

            coroutineContext.ensureActive()
            onStatus(RenderProgressUpdate(0.92f, "Menggabungkan ${renderedParts.size} klip ke MP4 1080p (RAM/CPU)..."))

            val muxResult = runCatching {
                muxPartsWithMediaMuxer(renderedParts, preparedAudioFile, finalFile)
            }
            if (muxResult.isFailure || !finalFile.exists() || finalFile.length() < 1024L) {
                Log.w(TAG, "MediaMuxer stitch gagal, fallback ke Transformer concat: ${muxResult.exceptionOrNull()?.message}")
                if (finalFile.exists()) finalFile.delete()
                onStatus(RenderProgressUpdate(0.94f, "Menyatukan ulang klip MP4 1080p (Media3)..."))
                val concatRes = concatCleanPartsWithTransformer(
                    context = context,
                    parts = renderedParts,
                    externalAudioFile = preparedAudioFile,
                    finalFile = finalFile,
                    onProgress = { p ->
                        onStatus(
                            RenderProgressUpdate(
                                fraction = (0.94f + p * 0.05f).coerceIn(0.94f, 0.99f),
                                statusText = "Menyatukan ulang klip MP4 1080p (Media3)..."
                            )
                        )
                    }
                )
                if (concatRes.isFailure) {
                    return@withContext concatRes
                }
            }

            if (!finalFile.exists() || finalFile.length() < 1024L) {
                return@withContext Result.failure(
                    IllegalStateException("File MP4 hasil render kosong atau gagal ditulis.")
                )
            }

            val suffix = if (skippedCount > 0) " ($skippedCount klip dilewati)" else ""
            onStatus(RenderProgressUpdate(1f, "Selesai$suffix"))
            Result.success(finalFile)
        } catch (ce: CancellationException) {
            runCatching { finalFile.delete() }
            throw ce
        } catch (t: Throwable) {
            runCatching { finalFile.delete() }
            Result.failure(t)
        } finally {
            runCatching { partsDir.deleteRecursively() }
        }
    }

    private suspend fun renderSingleCutWithRetries(
        context: Context,
        spec: CutSpec,
        targetW: Int,
        targetH: Int,
        removeAudio: Boolean,
        outputFile: File,
        preferHardwareEncoder: Boolean,
        onClipProgress: (Float) -> Unit
    ): Result<RenderedPart> {
        val requestedDurationUs = ((spec.endMs - spec.startMs).coerceAtLeast(MIN_CUT_DURATION_MS)) * 1000L

        // Percobaan 1: dengan ClippingConfiguration presisi + shader ambient blur 9:16/1:1 (tanpa crop zoom)
        val first = runSingleTransformer(
            context = context,
            spec = spec,
            useClipping = true,
            useAmbientBlur = true,
            targetW = targetW,
            targetH = targetH,
            removeAudio = removeAudio,
            outputFile = outputFile,
            preferHardwareEncoder = preferHardwareEncoder,
            onProgress = onClipProgress
        )
        if (first.isSuccess) {
            return Result.success(
                RenderedPart(
                    file = first.getOrThrow(),
                    trimStartUs = 0L,
                    maxDurationUs = requestedDurationUs,
                    targetEndUs = spec.targetEndUs
                )
            )
        }
        if (first.exceptionOrNull() is CancellationException) {
            return Result.failure(first.exceptionOrNull()!!)
        }

        Log.w(TAG, "Cut clipped gagal (${spec.label}), retry tanpa seek/shader lalu potong ketat di muxer: ${first.exceptionOrNull()?.message}")
        if (outputFile.exists()) outputFile.delete()

        // Percobaan 2: fallback aman ke LAYOUT_SCALE_TO_FIT (tetap TANPA zoom-crop berlebihan!)
        val second = runSingleTransformer(
            context = context,
            spec = spec,
            useClipping = false,
            useAmbientBlur = false,
            targetW = targetW,
            targetH = targetH,
            removeAudio = true,
            outputFile = outputFile,
            preferHardwareEncoder = false,
            onProgress = onClipProgress
        )
        return second.map { file ->
            RenderedPart(
                file = file,
                trimStartUs = spec.startMs.coerceAtLeast(0L) * 1000L,
                maxDurationUs = requestedDurationUs,
                targetEndUs = spec.targetEndUs
            )
        }
    }

    private suspend fun runSingleTransformer(
        context: Context,
        spec: CutSpec,
        useClipping: Boolean,
        useAmbientBlur: Boolean,
        targetW: Int,
        targetH: Int,
        removeAudio: Boolean,
        outputFile: File,
        preferHardwareEncoder: Boolean,
        onProgress: (Float) -> Unit
    ): Result<File> = suspendCancellableCoroutine { cont ->
        val mainHandler = Handler(Looper.getMainLooper())
        if (outputFile.exists()) outputFile.delete()

        val itemBuilder = MediaItem.Builder().setUri(spec.uri)
        if (!spec.mimeType.isNullOrBlank()) {
            itemBuilder.setMimeType(spec.mimeType)
        }
        if (useClipping) {
            // Tambah margin ekor +250ms agar encoder HW tidak pernah berhenti lebih pendek dari batas beat
            itemBuilder.setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(spec.startMs)
                    .setEndPositionMs(spec.endMs + 250L)
                    .build()
            )
        }

        val isVerticalOrSquare = targetH >= targetW
        val videoEffect: Effect = if (useAmbientBlur && isVerticalOrSquare) {
            AmvFitBlurGlEffect(targetW, targetH)
        } else {
            Presentation.createForWidthAndHeight(
                targetW,
                targetH,
                Presentation.LAYOUT_SCALE_TO_FIT
            )
        }

        val effects = Effects(
            emptyList(),
            listOf(videoEffect)
        )

        val editedItem = EditedMediaItem.Builder(itemBuilder.build())
            .setRemoveAudio(removeAudio)
            .setEffects(effects)
            .build()

        val decoderFactory = DefaultDecoderFactory.Builder(context)
            .setEnableDecoderFallback(true)
            .build()

        val encoderFactory = DefaultEncoderFactory.Builder(context)
            .setEnableFallback(true)
            .setRequestedVideoEncoderSettings(
                VideoEncoderSettings.Builder()
                    .setBitrate(if (preferHardwareEncoder) DEFAULT_VIDEO_BITRATE else 4_500_000)
                    .build()
            )
            .build()

        val startTimeMs = System.currentTimeMillis()
        var lastProgressValue = -1
        var lastProgressAdvanceMs = startTimeMs
        var finished = false

        var progressRunnable: Runnable? = null

        val transformer = Transformer.Builder(context)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setAssetLoaderFactory(DefaultAssetLoaderFactory(context, decoderFactory, Clock.DEFAULT))
            .setEncoderFactory(encoderFactory)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    finished = true
                    progressRunnable?.let { mainHandler.removeCallbacks(it) }
                    onProgress(1f)
                    if (cont.isActive) cont.resume(Result.success(outputFile))
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    finished = true
                    progressRunnable?.let { mainHandler.removeCallbacks(it) }
                    if (cont.isActive) cont.resume(Result.failure(exportException))
                }
            })
            .build()

        val progressHolder = ProgressHolder()
        progressRunnable = object : Runnable {
            override fun run() {
                if (finished || !cont.isActive) return
                val now = System.currentTimeMillis()
                val state = transformer.getProgress(progressHolder)
                if (state == Transformer.PROGRESS_STATE_AVAILABLE && progressHolder.progress >= 0) {
                    val p = progressHolder.progress.coerceIn(0, 99)
                    if (p > lastProgressValue) {
                        lastProgressValue = p
                        lastProgressAdvanceMs = now
                    }
                    onProgress(p / 100f)
                } else {
                    // Estimasi halus berbasis waktu jika container .ts belum melaporkan durasi total
                    val elapsedSec = (now - startTimeMs) / 1000f
                    val estimated = (elapsedSec / 4f).coerceIn(0.05f, 0.85f)
                    onProgress(estimated)
                }

                if (now - lastProgressAdvanceMs > STALL_TIMEOUT_MS) {
                    finished = true
                    runCatching { transformer.cancel() }
                    if (cont.isActive) {
                        cont.resume(
                            Result.failure(
                                IllegalStateException("Codec timeout (${STALL_TIMEOUT_MS / 1000}s) pada ${spec.label}")
                            )
                        )
                    }
                    return
                }
                mainHandler.postDelayed(this, 200L)
            }
        }

        mainHandler.post {
            runCatching {
                transformer.start(editedItem, outputFile.absolutePath)
                mainHandler.post(progressRunnable)
            }.onFailure { err ->
                finished = true
                mainHandler.removeCallbacks(progressRunnable)
                if (cont.isActive) cont.resume(Result.failure(err))
            }
        }

        cont.invokeOnCancellation {
            finished = true
            mainHandler.post {
                progressRunnable.let { mainHandler.removeCallbacks(it) }
                runCatching { transformer.cancel() }
            }
        }
    }

    private suspend fun encodeAudioTrackToAac(
        context: Context,
        audioUri: Uri,
        startMs: Long,
        durationMs: Long,
        outputFile: File
    ): Result<File> = suspendCancellableCoroutine { cont ->
        val mainHandler = Handler(Looper.getMainLooper())
        if (outputFile.exists()) outputFile.delete()

        val safeStart = startMs.coerceAtLeast(0L)
        val safeEnd = (safeStart + durationMs.coerceAtLeast(1000L))
        val audioItem = MediaItem.Builder()
            .setUri(audioUri)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(safeStart)
                    .setEndPositionMs(safeEnd)
                    .build()
            )
            .build()

        val editedAudio = EditedMediaItem.Builder(audioItem)
            .setRemoveVideo(true)
            .build()

        val transformer = Transformer.Builder(context)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    if (cont.isActive) cont.resume(Result.success(outputFile))
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    if (cont.isActive) cont.resume(Result.failure(exportException))
                }
            })
            .build()

        mainHandler.post {
            runCatching { transformer.start(editedAudio, outputFile.absolutePath) }
                .onFailure { if (cont.isActive) cont.resume(Result.failure(it)) }
        }
        cont.invokeOnCancellation {
            mainHandler.post { runCatching { transformer.cancel() } }
        }
    }

    private fun muxPartsWithMediaMuxer(
        parts: List<RenderedPart>,
        externalAudioFile: File?,
        outputFile: File
    ) {
        if (outputFile.exists()) outputFile.delete()
        val firstInfo = inspectTrackFormats(parts.first().file)
        val firstVideoFormat = firstInfo.videoFormat
            ?: throw IllegalStateException("Track video tidak ditemukan pada part pertama.")

        val useEmbeddedAudio = if (externalAudioFile != null) {
            false
        } else {
            val baseAudio = firstInfo.audioFormat
            baseAudio != null && parts.all { part ->
                val af = inspectTrackFormats(part.file).audioFormat ?: return@all false
                af.getIntegerSafe(MediaFormat.KEY_SAMPLE_RATE) == baseAudio.getIntegerSafe(MediaFormat.KEY_SAMPLE_RATE) &&
                    af.getIntegerSafe(MediaFormat.KEY_CHANNEL_COUNT) == baseAudio.getIntegerSafe(MediaFormat.KEY_CHANNEL_COUNT)
            }
        }

        val externalAudioFormat = externalAudioFile?.let { inspectTrackFormats(it).audioFormat }
        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var muxerStarted = false

        try {
            val outVideoTrack = muxer.addTrack(firstVideoFormat)
            val outAudioTrack = when {
                externalAudioFormat != null -> muxer.addTrack(externalAudioFormat)
                useEmbeddedAudio && firstInfo.audioFormat != null -> muxer.addTrack(firstInfo.audioFormat)
                else -> -1
            }

            muxer.start()
            muxerStarted = true

            val maxInputBytes = firstVideoFormat.getIntegerSafe(MediaFormat.KEY_MAX_INPUT_SIZE)
                .takeIf { it > 0 } ?: (1024 * 1024)
            val buffer = ByteBuffer.allocateDirect(maxOf(2 * 1024 * 1024, maxInputBytes * 2))
            val bufferInfo = MediaCodec.BufferInfo()
            var videoOffsetUs = 0L
            var audioOffsetUs = 0L
            var lastVideoWrittenPtsUs = -1L
            var lastAudioWrittenPtsUs = -1L

            for (part in parts) {
                val extractor = MediaExtractor()
                try {
                    extractor.setDataSource(part.file.absolutePath)
                    val vTrack = findTrackIndex(extractor, "video/")
                    val aTrack = if (useEmbeddedAudio) findTrackIndex(extractor, "audio/") else -1
                    if (vTrack < 0) continue

                    extractor.selectTrack(vTrack)
                    if (part.trimStartUs > 0L) {
                        extractor.seekTo(part.trimStartUs, MediaExtractor.SEEK_TO_NEXT_SYNC)
                    }
                    // Kunci panjang klip terhadap timeline kumulatif beat (menghapus drift +33ms per cut!)
                    val rawSpanUs = part.targetEndUs - videoOffsetUs
                    val hasHealthyGap = part.targetEndUs > videoOffsetUs && rawSpanUs <= part.maxDurationUs + 150_000L
                    val allowedDurUs = if (hasHealthyGap) rawSpanUs else part.maxDurationUs.coerceAtLeast(33_333L)
                    var firstPtsUs = -1L
                    var maxRelPtsUs = 0L

                    while (true) {
                        buffer.clear()
                        val sampleSize = extractor.readSampleData(buffer, 0)
                        if (sampleSize < 0) break
                        val sampleTimeUs = extractor.sampleTime
                        if (part.trimStartUs > 0L && sampleTimeUs < part.trimStartUs) {
                            extractor.advance()
                            continue
                        }
                        if (firstPtsUs < 0L) firstPtsUs = sampleTimeUs
                        val relPtsUs = (sampleTimeUs - firstPtsUs).coerceAtLeast(0L)
                        // Berhenti tepat sebelum melewati batas beat berikutnya (toleransi setengah frame ~16ms)
                        if (relPtsUs >= allowedDurUs - 16_000L && maxRelPtsUs > 0L) break
                        if (relPtsUs > maxRelPtsUs) maxRelPtsUs = relPtsUs

                        var ptsUs = videoOffsetUs + relPtsUs
                        if (ptsUs <= lastVideoWrittenPtsUs) ptsUs = lastVideoWrittenPtsUs + 1_000L
                        lastVideoWrittenPtsUs = ptsUs

                        val flags = extractor.sampleFlags
                        bufferInfo.offset = 0
                        bufferInfo.size = sampleSize
                        bufferInfo.presentationTimeUs = ptsUs
                        bufferInfo.flags = if ((flags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                            MediaCodec.BUFFER_FLAG_KEY_FRAME
                        } else {
                            0
                        }
                        muxer.writeSampleData(outVideoTrack, buffer, bufferInfo)
                        extractor.advance()
                    }
                    extractor.unselectTrack(vTrack)

                    // Snap posisi awal klip berikutnya PERSIS ke timestamp beat (nol drift kumulatif dari awal sampai akhir!)
                    val snappedNextOffsetUs = if (hasHealthyGap) {
                        part.targetEndUs
                    } else {
                        videoOffsetUs + (maxRelPtsUs + 16_667L).coerceAtLeast(33_333L)
                    }
                    val partDurationUs = (snappedNextOffsetUs - videoOffsetUs).coerceAtLeast(33_333L)
                    if (useEmbeddedAudio && aTrack >= 0 && outAudioTrack >= 0) {
                        extractor.selectTrack(aTrack)
                        if (part.trimStartUs > 0L) {
                            extractor.seekTo(part.trimStartUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                        }
                        var aFirstPtsUs = -1L
                        var aMaxRelUs = 0L
                        while (true) {
                            buffer.clear()
                            val sampleSize = extractor.readSampleData(buffer, 0)
                            if (sampleSize < 0) break
                            val sampleTimeUs = extractor.sampleTime
                            if (aFirstPtsUs < 0L) aFirstPtsUs = sampleTimeUs
                            val relPtsUs = (sampleTimeUs - aFirstPtsUs).coerceAtLeast(0L)
                            if (relPtsUs > partDurationUs) break
                            if (relPtsUs > aMaxRelUs) aMaxRelUs = relPtsUs

                            var ptsUs = audioOffsetUs + relPtsUs
                            if (ptsUs <= lastAudioWrittenPtsUs) ptsUs = lastAudioWrittenPtsUs + 1_000L
                            lastAudioWrittenPtsUs = ptsUs

                            bufferInfo.offset = 0
                            bufferInfo.size = sampleSize
                            bufferInfo.presentationTimeUs = ptsUs
                            bufferInfo.flags = 0
                            muxer.writeSampleData(outAudioTrack, buffer, bufferInfo)
                            extractor.advance()
                        }
                        extractor.unselectTrack(aTrack)
                        audioOffsetUs = maxOf(audioOffsetUs + aMaxRelUs + 21_333L, snappedNextOffsetUs)
                    }
                    videoOffsetUs = snappedNextOffsetUs
                } finally {
                    extractor.release()
                }
            }

            if (externalAudioFile != null && outAudioTrack >= 0) {
                val aExtractor = MediaExtractor()
                try {
                    aExtractor.setDataSource(externalAudioFile.absolutePath)
                    val aTrack = findTrackIndex(aExtractor, "audio/")
                    if (aTrack >= 0) {
                        aExtractor.selectTrack(aTrack)
                        var aFirstPtsUs = -1L
                        while (true) {
                            buffer.clear()
                            val sampleSize = aExtractor.readSampleData(buffer, 0)
                            if (sampleSize < 0) break
                            val sampleTimeUs = aExtractor.sampleTime
                            if (aFirstPtsUs < 0L) aFirstPtsUs = sampleTimeUs
                            val relPtsUs = (sampleTimeUs - aFirstPtsUs).coerceAtLeast(0L)
                            if (relPtsUs > videoOffsetUs) break
                            var ptsUs = relPtsUs
                            if (ptsUs <= lastAudioWrittenPtsUs) ptsUs = lastAudioWrittenPtsUs + 1_000L
                            lastAudioWrittenPtsUs = ptsUs
                            bufferInfo.offset = 0
                            bufferInfo.size = sampleSize
                            bufferInfo.presentationTimeUs = ptsUs
                            bufferInfo.flags = 0
                            muxer.writeSampleData(outAudioTrack, buffer, bufferInfo)
                            aExtractor.advance()
                        }
                    }
                } finally {
                    aExtractor.release()
                }
            }
        } finally {
            if (muxerStarted) {
                runCatching { muxer.stop() }
            }
            runCatching { muxer.release() }
        }
    }

    private suspend fun concatCleanPartsWithTransformer(
        context: Context,
        parts: List<RenderedPart>,
        externalAudioFile: File?,
        finalFile: File,
        onProgress: (Float) -> Unit
    ): Result<File> = suspendCancellableCoroutine { cont ->
        val mainHandler = Handler(Looper.getMainLooper())
        val videoItems = parts.map { part ->
            val startMs = (part.trimStartUs / 1000L).coerceAtLeast(0L)
            val endMs = startMs + (part.maxDurationUs / 1000L).coerceAtLeast(MIN_CUT_DURATION_MS)
            EditedMediaItem.Builder(
                MediaItem.Builder()
                    .setUri(Uri.fromFile(part.file))
                    .setMimeType(MimeTypes.VIDEO_MP4)
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(startMs)
                            .setEndPositionMs(endMs)
                            .build()
                    )
                    .build()
            )
                .setRemoveAudio(externalAudioFile != null)
                .build()
        }
        val sequences = ArrayList<EditedMediaItemSequence>()
        sequences.add(EditedMediaItemSequence(videoItems))
        if (externalAudioFile != null) {
            sequences.add(
                EditedMediaItemSequence(
                    listOf(
                        EditedMediaItem.Builder(
                            MediaItem.Builder()
                                .setUri(Uri.fromFile(externalAudioFile))
                                .build()
                        )
                            .setRemoveVideo(true)
                            .build()
                    )
                )
            )
        }
        val composition = Composition.Builder(sequences).build()
        var progressRunnable: Runnable? = null
        val transformer = Transformer.Builder(context)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    progressRunnable?.let { mainHandler.removeCallbacks(it) }
                    onProgress(1f)
                    if (cont.isActive) cont.resume(Result.success(finalFile))
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    progressRunnable?.let { mainHandler.removeCallbacks(it) }
                    if (cont.isActive) cont.resume(Result.failure(exportException))
                }
            })
            .build()

        val progressHolder = ProgressHolder()
        progressRunnable = object : Runnable {
            override fun run() {
                if (!cont.isActive) return
                val state = transformer.getProgress(progressHolder)
                if (state == Transformer.PROGRESS_STATE_AVAILABLE && progressHolder.progress >= 0) {
                    onProgress((progressHolder.progress / 100f).coerceIn(0f, 0.99f))
                }
                mainHandler.postDelayed(this, 250L)
            }
        }

        mainHandler.post {
            runCatching {
                transformer.start(composition, finalFile.absolutePath)
                mainHandler.post(progressRunnable)
            }.onFailure { err ->
                mainHandler.removeCallbacks(progressRunnable)
                if (cont.isActive) cont.resume(Result.failure(err))
            }
        }

        cont.invokeOnCancellation {
            mainHandler.post {
                progressRunnable.let { mainHandler.removeCallbacks(it) }
                runCatching { transformer.cancel() }
            }
        }
    }

    private data class TrackFormats(val videoFormat: MediaFormat?, val audioFormat: MediaFormat?)

    private fun inspectTrackFormats(file: File): TrackFormats {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.absolutePath)
            val vIdx = findTrackIndex(extractor, "video/")
            val aIdx = findTrackIndex(extractor, "audio/")
            TrackFormats(
                videoFormat = if (vIdx >= 0) extractor.getTrackFormat(vIdx) else null,
                audioFormat = if (aIdx >= 0) extractor.getTrackFormat(aIdx) else null
            )
        } catch (_: Throwable) {
            TrackFormats(null, null)
        } finally {
            extractor.release()
        }
    }

    private fun findTrackIndex(extractor: MediaExtractor, mimePrefix: String): Int {
        for (i in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith(mimePrefix)) return i
        }
        return -1
    }

    private fun readDurationMs(file: File): Long {
        val formats = inspectTrackFormats(file)
        val durUs = formats.videoFormat?.takeIf { it.containsKey(MediaFormat.KEY_DURATION) }
            ?.getLong(MediaFormat.KEY_DURATION) ?: 0L
        return (durUs / 1000L).coerceAtLeast(350L)
    }

    private fun MediaFormat.getIntegerSafe(key: String): Int =
        if (containsKey(key)) getInteger(key) else -1

    private fun resolveRatio(aspectRatioValue: String): AmvAspectRatio = when (aspectRatioValue) {
        "16:9" -> AmvAspectRatio.LANDSCAPE_16_9
        "1:1" -> AmvAspectRatio.SQUARE_1_1
        else -> AmvAspectRatio.VERTICAL_9_16
    }
}

/**
 * Efek GPU OpenGL ES untuk format 9:16 dan 1:1 tanpa zoom-crop ekstrem:
 * menampilkan frame anime 16:9 UTUH (full width, nol karakter terpotong)
 * di atas latar ambient blur lembut gelap ala editor profesional.
 */
@OptIn(UnstableApi::class)
private class AmvFitBlurGlEffect(
    private val targetWidth: Int,
    private val targetHeight: Int
) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram {
        return AmvFitBlurShaderProgram(useHdr, targetWidth, targetHeight)
    }
}

@OptIn(UnstableApi::class)
private class AmvFitBlurShaderProgram(
    useHdr: Boolean,
    private val targetWidth: Int,
    private val targetHeight: Int
) : BaseGlShaderProgram(useHdr, /* inputTexturePoolCapacity= */ 1) {

    private var glProgram: GlProgram? = null
    private var inputAspect: Float = 16f / 9f
    private val outputAspect: Float = targetWidth.toFloat() / targetHeight.coerceAtLeast(1).toFloat()
    private var texelW: Float = 1f / 1280f
    private var texelH: Float = 1f / 720f

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        val safeW = inputWidth.coerceAtLeast(1)
        val safeH = inputHeight.coerceAtLeast(1)
        inputAspect = safeW.toFloat() / safeH.toFloat()
        texelW = 1f / safeW.toFloat()
        texelH = 1f / safeH.toFloat()

        if (glProgram == null) {
            val program = GlProgram(VERTEX_SHADER, FRAGMENT_SHADER)
            program.setBufferAttribute(
                "aFramePosition",
                GlUtil.getNormalizedCoordinateBounds(),
                GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE
            )
            glProgram = program
        }
        return Size(targetWidth, targetHeight)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        val program = glProgram ?: return
        program.use()
        program.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
        program.setFloatUniform("uInputAspect", inputAspect)
        program.setFloatUniform("uOutputAspect", outputAspect)
        program.setFloatsUniform("uTexelSize", floatArrayOf(texelW, texelH))
        program.bindAttributesAndUniforms()
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    override fun release() {
        super.release()
        runCatching { glProgram?.delete() }
        glProgram = null
    }

    companion object {
        private const val VERTEX_SHADER = """
            #version 100
            attribute vec4 aFramePosition;
            varying vec2 vTexCoord;
            void main() {
                gl_Position = aFramePosition;
                vTexCoord = vec2(aFramePosition.x * 0.5 + 0.5, aFramePosition.y * 0.5 + 0.5);
            }
        """

        private const val FRAGMENT_SHADER = """
            #version 100
            precision mediump float;
            uniform sampler2D uTexSampler;
            uniform float uInputAspect;
            uniform float uOutputAspect;
            uniform vec2 uTexelSize;
            varying vec2 vTexCoord;

            vec3 sampleBlurred(vec2 uv) {
                vec2 s1 = uTexelSize * 10.0;
                vec2 s2 = uTexelSize * 20.0;
                vec3 col = texture2D(uTexSampler, clamp(uv, 0.005, 0.995)).rgb * 0.20;
                col += texture2D(uTexSampler, clamp(uv + vec2( s1.x,  0.0), 0.005, 0.995)).rgb * 0.10;
                col += texture2D(uTexSampler, clamp(uv + vec2(-s1.x,  0.0), 0.005, 0.995)).rgb * 0.10;
                col += texture2D(uTexSampler, clamp(uv + vec2( 0.0,  s1.y), 0.005, 0.995)).rgb * 0.10;
                col += texture2D(uTexSampler, clamp(uv + vec2( 0.0, -s1.y), 0.005, 0.995)).rgb * 0.10;
                col += texture2D(uTexSampler, clamp(uv + vec2( s2.x,  s2.y), 0.005, 0.995)).rgb * 0.10;
                col += texture2D(uTexSampler, clamp(uv + vec2(-s2.x,  s2.y), 0.005, 0.995)).rgb * 0.10;
                col += texture2D(uTexSampler, clamp(uv + vec2( s2.x, -s2.y), 0.005, 0.995)).rgb * 0.10;
                col += texture2D(uTexSampler, clamp(uv + vec2(-s2.x, -s2.y), 0.005, 0.995)).rgb * 0.10;
                return col;
            }

            void main() {
                // Rasio tinggi area foreground fit penuh lebar
                float fitH = clamp(uOutputAspect / max(uInputAspect, 0.001), 0.2, 1.0);
                float halfFitH = fitH * 0.5;
                float yMin = 0.5 - halfFitH;
                float yMax = 0.5 + halfFitH;

                if (uInputAspect > uOutputAspect && vTexCoord.y >= yMin && vTexCoord.y <= yMax) {
                    vec2 fgUv = vec2(vTexCoord.x, (vTexCoord.y - yMin) / fitH);
                    vec3 fgCol = texture2D(uTexSampler, fgUv).rgb;
                    // Garis tipis halus di tepi atas & bawah frame agar terpisah elegan dari latar blur
                    float distEdge = min(abs(vTexCoord.y - yMin), abs(vTexCoord.y - yMax));
                    if (distEdge < 0.002) {
                        fgCol = mix(fgCol, vec3(0.95, 0.96, 1.0), 0.35);
                    }
                    gl_FragColor = vec4(fgCol, 1.0);
                } else {
                    // Latar belakang ambient blur (cover scale) yang diredupkan agar fokus tetap di tengah
                    float scaleX = max(uOutputAspect / max(uInputAspect, 0.001), 0.001);
                    float bgX = (vTexCoord.x - 0.5) * min(scaleX, 1.0) + 0.5;
                    float bgY = vTexCoord.y;
                    vec3 bgCol = sampleBlurred(vec2(bgX, bgY));
                    float vignette = 1.0 - smoothstep(0.18, 0.72, abs(vTexCoord.y - 0.5));
                    bgCol *= mix(0.24, 0.42, vignette);
                    gl_FragColor = vec4(bgCol, 1.0);
                }
            }
        """
    }
}
