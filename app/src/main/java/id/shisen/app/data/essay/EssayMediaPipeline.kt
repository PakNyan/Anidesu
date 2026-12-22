package id.shisen.app.data.essay

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AspectRatio
import com.google.firebase.ai.type.ImageConfig
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ImageSize
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.generationConfig
import id.shisen.app.data.amv.AmvCut
import id.shisen.app.data.amv.AmvEdl
import id.shisen.app.data.amv.AmvHlsClipFetcher
import id.shisen.app.data.amv.EpisodeSkipWindow
import id.shisen.app.data.amv.ResolvedHlsEpisode
import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.Episode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume

data class AutoHlsDetectionResult(
    val serverSummary: String,
    val opEdSummary: String,
    val skipWindowsByEp: Map<Int, EpisodeSkipWindow>,
    val episodeDurationsSec: Map<Int, Double>,
    val hasWatermarkWarning: Boolean
)

data class GeneratedVoiceover(
    val wavFile: File,
    val durationMs: Long
)

data class ExtractedEssayMedia(
    val stillFiles: List<File>,
    val microClipFiles: List<File>,
    val serverSummary: String,
    val opEdSummary: String
)

/**
 * Pipeline media nyata di perangkat untuk Essay Studio:
 * - Deteksi otomatis server HLS & rentang OP/ED (AniSkip)
 * - Sintesis Voice Over Inggris via Android TextToSpeech -> WAV
 * - Ekstraksi frame still bersih & micro-clip (-an) dari stream HLS
 * - Pembuatan thumbnail AI via Firebase AI Logic (gemini-nano-banana-2.1)
 * - Perakitan video MP4 final (VO + still + klip bisu) via Media3 Transformer + MediaMuxer
 */
object EssayMediaPipeline {
    private const val TAG = "EssayMediaPipeline"
    private const val MAX_TTS_CHUNK_CHARS = 3_400

    suspend fun detectHlsAndOpEd(
        anime: Anime,
        selectedEpisodes: List<Episode>
    ): Result<AutoHlsDetectionResult> = withContext(Dispatchers.IO) {
        runCatching {
            val resolvedMap = LinkedHashMap<Int, ResolvedHlsEpisode>()
            val targets = selectedEpisodes.take(6)
            targets.forEach { ep ->
                coroutineContext.ensureActive()
                val res = AmvHlsClipFetcher.resolveEpisodeHls(anime, ep)
                if (res != null) {
                    resolvedMap[ep.number] = res
                }
            }
            if (resolvedMap.isEmpty()) {
                error("Server HLS otomatis tidak tersedia untuk episode yang dipilih.")
            }
            val skipMap = resolvedMap.mapValues { (epNum, r) -> r.toSkipWindow(epNum) }
            val durMap = resolvedMap.mapValues { (_, r) -> r.playlist.totalDurationSec }
            val firstServer = resolvedMap.values.first()
            val heightText = if (firstServer.variantHeight > 0) "${firstServer.variantHeight}p" else "HLS"
            val watermarkTag = if (firstServer.isCleanNoWatermark) "bersih" else "cek watermark"
            val serverSummary = "${firstServer.serverLabel} · $heightText ($watermarkTag) · ${resolvedMap.size} ep siap"
            val hasWarn = resolvedMap.values.any { !it.isCleanNoWatermark }

            val opEdSummary = skipMap.entries.sortedBy { it.key }.joinToString(" | ") { (epNum, sw) ->
                val ranges = sw.excludedRanges()
                if (ranges.isEmpty()) {
                    "Ep $epNum: aman"
                } else {
                    val text = ranges.joinToString(", ") { (s, e) -> "${formatMmSs(s)}–${formatMmSs(e)}" }
                    val sourceTag = if (sw.introStartSec >= 0.0 || sw.outroStartSec >= 0.0) "AniSkip" else "Auto"
                    "Ep $epNum ($sourceTag): $text"
                }
            }

            AutoHlsDetectionResult(
                serverSummary = serverSummary,
                opEdSummary = opEdSummary,
                skipWindowsByEp = skipMap,
                episodeDurationsSec = durMap,
                hasWatermarkWarning = hasWarn
            )
        }
    }

    suspend fun synthesizeVoiceoverWav(
        context: Context,
        plainEnglishText: String,
        onProgress: (String) -> Unit = {}
    ): Result<GeneratedVoiceover> = withContext(Dispatchers.IO) {
        val cleaned = plainEnglishText.trim()
        if (cleaned.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Naskah voiceover teks polos kosong."))
        }
        val dir = File(context.cacheDir, "essay/vo_parts").apply {
            if (exists()) deleteRecursively()
            mkdirs()
        }
        val outWav = File(context.cacheDir, "essay/essay_vo.wav").apply {
            parentFile?.mkdirs()
            if (exists()) delete()
        }

        val initLatch = CountDownLatch(1)
        var initStatus = TextToSpeech.ERROR
        var ttsRef: TextToSpeech? = null
        val mainHandler = Handler(Looper.getMainLooper())
        mainHandler.post {
            ttsRef = TextToSpeech(context.applicationContext) { status ->
                initStatus = status
                initLatch.countDown()
            }
        }
        if (!initLatch.await(12, TimeUnit.SECONDS) || initStatus != TextToSpeech.SUCCESS) {
            mainHandler.post { ttsRef?.shutdown() }
            return@withContext Result.failure(
                IllegalStateException("Mesin Text-to-Speech perangkat gagal diinisialisasi.")
            )
        }
        val tts = ttsRef ?: return@withContext Result.failure(
            IllegalStateException("Text-to-Speech tidak tersedia.")
        )

        try {
            val langResult = tts.setLanguage(Locale.US)
            if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                val fallbackRes = tts.setLanguage(Locale.ENGLISH)
                if (fallbackRes == TextToSpeech.LANG_MISSING_DATA || fallbackRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                    return@withContext Result.failure(
                        IllegalStateException("Paket suara Bahasa Inggris (TTS) belum terpasang di perangkat.")
                    )
                }
            }
            tts.setSpeechRate(0.95f)
            tts.setPitch(0.96f)

            val chunks = splitIntoTtsChunks(cleaned, MAX_TTS_CHUNK_CHARS)
            val partFiles = ArrayList<File>(chunks.size)

            chunks.forEachIndexed { idx, chunk ->
                coroutineContext.ensureActive()
                onProgress("Mensintesis Voice Over bagian ${idx + 1}/${chunks.size}...")
                val partFile = File(dir, "part_${idx}.wav")
                val ok = synthesizeSingleChunk(tts, chunk, partFile)
                if (!ok || !partFile.exists() || partFile.length() <= 44L) {
                    return@withContext Result.failure(
                        IllegalStateException("Sintesis suara TTS gagal pada bagian ${idx + 1}.")
                    )
                }
                partFiles += partFile
            }

            onProgress("Menggabungkan track Voice Over WAV...")
            mergeWavFiles(partFiles, outWav)
            val durMs = readMediaDurationMs(outWav)
            if (durMs <= 0L) {
                return@withContext Result.failure(IllegalStateException("Durasi audio Voice Over tidak valid."))
            }
            Result.success(GeneratedVoiceover(outWav, durMs))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "TTS synthesis failed", e)
            Result.failure(e)
        } finally {
            mainHandler.post { tts.shutdown() }
        }
    }

    private suspend fun synthesizeSingleChunk(
        tts: TextToSpeech,
        text: String,
        outputFile: File
    ): Boolean = suspendCancellableCoroutine { cont ->
        val utteranceId = "essay_${UUID.randomUUID()}"
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) {
                if (id == utteranceId && cont.isActive) cont.resume(true)
            }
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) {
                if (id == utteranceId && cont.isActive) cont.resume(false)
            }
            override fun onError(id: String?, errorCode: Int) {
                if (id == utteranceId && cont.isActive) cont.resume(false)
            }
        })
        val res = tts.synthesizeToFile(text, null, outputFile, utteranceId)
        if (res != TextToSpeech.SUCCESS && cont.isActive) {
            cont.resume(false)
        }
        cont.invokeOnCancellation { runCatching { tts.stop() } }
    }

    suspend fun extractEssayMedia(
        context: Context,
        anime: Anime,
        selectedEpisodes: List<Episode>,
        onProgress: (String, Float) -> Unit
    ): Result<ExtractedEssayMedia> = withContext(Dispatchers.IO) {
        runCatching {
            val stillsDir = File(context.cacheDir, "essay/stills").apply {
                if (exists()) deleteRecursively()
                mkdirs()
            }
            onProgress("Menyiapkan server HLS & filter OP/ED otomatis...", 0.1f)
            val sampled = AmvHlsClipFetcher.sampleFramesFromHlsEpisodes(
                context = context,
                anime = anime,
                episodes = selectedEpisodes.take(6),
                onStatus = { txt -> onProgress(txt, 0.35f) }
            ).getOrElse { throw it }

            val stillFiles = ArrayList<File>(sampled.frames.size)
            sampled.frames.forEachIndexed { idx, frame ->
                coroutineContext.ensureActive()
                val f = File(stillsDir, String.format(Locale.US, "still_%02d_ep%02d.jpg", idx + 1, frame.episodeNumber))
                FileOutputStream(f).use { fos ->
                    frame.bitmap.compress(Bitmap.CompressFormat.JPEG, 92, fos)
                }
                if (f.exists() && f.length() > 0L) stillFiles += f
            }

            if (stillFiles.isEmpty()) {
                error("Tidak ada gambar bersih yang berhasil diambil dari stream HLS.")
            }

            // Ambil hingga 3 micro-clip singkat (2.5s, tanpa audio) dari anchor yang sudah bebas OP/ED
            val clipFiles = ArrayList<File>()
            val clipAnchors = sampled.anchors.take(3)
            if (clipAnchors.isNotEmpty()) {
                onProgress("Mengunduh ${clipAnchors.size} micro-clip HLS bersih (-an)...", 0.65f)
                val miniEdl = AmvEdl(
                    projectTitle = "${anime.displayTitle()} Essay Micro Clips",
                    aspectRatio = "16:9",
                    targetDurationSec = clipAnchors.size * 2.5,
                    cuts = clipAnchors.mapIndexed { idx, anchor ->
                        val start = anchor.startSec
                        val end = (start + 2.5).coerceAtMost(anchor.endSec.coerceAtLeast(start + 1.5))
                        AmvCut(
                            index = idx + 1,
                            episodeNumber = anchor.episodeNumber,
                            startSec = start,
                            endSec = end,
                            durationSec = (end - start).coerceAtLeast(1.5)
                        )
                    }
                )
                AmvHlsClipFetcher.fetchClipsForEdl(
                    context = context,
                    anime = anime,
                    availableEpisodes = selectedEpisodes,
                    edl = miniEdl,
                    onProgress = { fp -> onProgress(fp.statusText, 0.65f + fp.fraction * 0.3f) }
                ).onSuccess { downloaded ->
                    downloaded.forEach { if (it.localFile.exists() && it.localFile.length() > 0L) clipFiles += it.localFile }
                }
            }

            val opEdSummary = sampled.skipWindowsByEp.entries.sortedBy { it.key }.joinToString(" | ") { (ep, sw) ->
                val txt = sw.excludedRanges().joinToString(", ") { (s, e) -> "${formatMmSs(s)}–${formatMmSs(e)}" }
                "Ep $ep: $txt"
            }
            onProgress("Selesai mengambil ${stillFiles.size} gambar & ${clipFiles.size} klip.", 1f)
            ExtractedEssayMedia(
                stillFiles = stillFiles,
                microClipFiles = clipFiles,
                serverSummary = sampled.serverSummary,
                opEdSummary = opEdSummary
            )
        }
    }

    suspend fun generateThumbnailBitmap(
        prompt: String,
        negativePrompt: String,
        format: EssayYouTubeFormat
    ): Result<Bitmap> {
        val fullPrompt = buildString {
            append(prompt.trim())
            if (negativePrompt.isNotBlank()) {
                append("\nAvoid: ")
                append(negativePrompt.trim())
            }
        }
        return try {
            val aspect = if (format == EssayYouTubeFormat.SHORTS_9X16) {
                AspectRatio.PORTRAIT_9x16
            } else {
                AspectRatio.LANDSCAPE_16x9
            }
            val config = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
                imageConfig = ImageConfig.builder()
                    .setAspectRatio(aspect)
                    .setImageSize(ImageSize.SIZE_1K)
                    .build()
            }
            val model = Firebase.ai.generativeModel(
                modelName = "gemini-nano-banana-2.1",
                generationConfig = config
            )
            val bitmap = withTimeout(60_000L) {
                val response = model.generateContent(fullPrompt)
                response.candidates.firstOrNull()
                    ?.content?.parts?.filterIsInstance<ImagePart>()
                    ?.firstOrNull()?.image
            }
            if (bitmap != null) {
                Result.success(bitmap)
            } else {
                Result.failure(IllegalStateException("Model AI tidak mengembalikan gambar thumbnail."))
            }
        } catch (e: TimeoutCancellationException) {
            Result.failure(IllegalStateException("Pembuatan thumbnail AI melebihi 60 detik. Coba lagi."))
        } catch (e: QuotaExceededException) {
            Result.failure(IllegalStateException("Kuota pembuatan gambar AI sedang penuh. Coba beberapa saat lagi."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI thumbnail generation failed", e)
            Result.failure(e)
        }
    }

    @OptIn(UnstableApi::class)
    suspend fun assembleEssayMp4(
        context: Context,
        voWavFile: File,
        voDurationMs: Long,
        stillFiles: List<File>,
        microClipFiles: List<File>,
        format: EssayYouTubeFormat,
        onProgress: (Float, String) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!voWavFile.exists() || voDurationMs <= 0L) {
            return@withContext Result.failure(IllegalStateException("Buat Voice Over (TTS) terlebih dahulu."))
        }
        if (stillFiles.isEmpty() && microClipFiles.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("Ambil gambar & klip anime terlebih dahulu."))
        }

        val outDir = File(context.cacheDir, "essay/render").apply {
            if (exists()) deleteRecursively()
            mkdirs()
        }
        val silentVideoFile = File(outDir, "video_silent.mp4")
        val aacAudioFile = File(outDir, "vo_audio.m4a")
        val finalMp4 = File(outDir, "essay_final.mp4")

        val (targetW, targetH) = if (format == EssayYouTubeFormat.SHORTS_9X16) 720 to 1280 else 1280 to 720
        val presentationEffect: Effect = Presentation.createForWidthAndHeight(
            targetW,
            targetH,
            Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
        )
        val videoEffects = Effects(emptyList(), listOf(presentationEffect))

        try {
            onProgress(0.08f, "Mengonversi Voice Over ke AAC...")
            runAudioEncode(context, voWavFile, aacAudioFile)

            onProgress(0.20f, "Menyusun timeline gambar & klip (${formatMmSs(voDurationMs / 1000.0)})...")
            val visualItems = ArrayList<EditedMediaItem>()
            var remainingMs = voDurationMs
            val clipBudgetCount = microClipFiles.size.coerceAtMost(3)
            var clipIdx = 0
            var stillIdx = 0
            val defaultStillMs = 4_500L

            while (remainingMs > 100L) {
                if (clipIdx < clipBudgetCount && visualItems.size % 3 == 1 && remainingMs > 2_000L) {
                    val clipFile = microClipFiles[clipIdx++]
                    val clipDurMs = readMediaDurationMs(clipFile).coerceIn(1_500L, 3_500L).coerceAtMost(remainingMs)
                    val mediaItem = MediaItem.Builder()
                        .setUri(Uri.fromFile(clipFile))
                        .setClippingConfiguration(
                            MediaItem.ClippingConfiguration.Builder()
                                .setStartPositionMs(0L)
                                .setEndPositionMs(clipDurMs)
                                .build()
                        )
                        .build()
                    visualItems += EditedMediaItem.Builder(mediaItem)
                        .setRemoveAudio(true)
                        .setEffects(videoEffects)
                        .build()
                    remainingMs -= clipDurMs
                } else if (stillFiles.isNotEmpty()) {
                    val stillFile = stillFiles[stillIdx % stillFiles.size]
                    stillIdx++
                    val durMs = minOf(defaultStillMs, remainingMs)
                    val mediaItem = MediaItem.Builder()
                        .setUri(Uri.fromFile(stillFile))
                        .setImageDurationMs(durMs)
                        .build()
                    visualItems += EditedMediaItem.Builder(mediaItem)
                        .setFrameRate(24)
                        .setRemoveAudio(true)
                        .setEffects(videoEffects)
                        .build()
                    remainingMs -= durMs
                } else {
                    break
                }
            }

            if (visualItems.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("Timeline visual kosong."))
            }

            onProgress(0.28f, "Merender video H.264 lokal (${targetW}x${targetH})...")
            val sequence = EditedMediaItemSequence.Builder(visualItems).build()
            val composition = Composition.Builder(sequence).build()
            runVideoComposition(context, composition, silentVideoFile) { frac ->
                onProgress(0.28f + frac * 0.62f, "Merender video... ${(frac * 100).toInt()}%")
            }

            onProgress(0.92f, "Menggabungkan video & Voice Over ke MP4 final...")
            muxVideoAndAudio(silentVideoFile, aacAudioFile, finalMp4)

            if (!finalMp4.exists() || finalMp4.length() == 0L) {
                return@withContext Result.failure(IllegalStateException("Berkas MP4 final kosong."))
            }
            onProgress(1f, "Video esai siap diupload!")
            Result.success(finalMp4)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Essay MP4 assembly failed", e)
            Result.failure(e)
        }
    }

    @OptIn(UnstableApi::class)
    private suspend fun runAudioEncode(
        context: Context,
        inputWav: File,
        outputM4a: File
    ) = suspendCancellableCoroutine<Unit> { cont ->
        val mainHandler = Handler(Looper.getMainLooper())
        mainHandler.post {
            val encoderFactory = DefaultEncoderFactory.Builder(context).build()
            val transformer = Transformer.Builder(context)
                .setEncoderFactory(encoderFactory)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        if (cont.isActive) cont.resume(Unit)
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException
                    ) {
                        if (cont.isActive) cont.resumeWith(Result.failure(exportException))
                    }
                })
                .build()
            val item = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(inputWav)))
                .setRemoveVideo(true)
                .build()
            transformer.start(item, outputM4a.absolutePath)
            cont.invokeOnCancellation { mainHandler.post { runCatching { transformer.cancel() } } }
        }
    }

    @OptIn(UnstableApi::class)
    private suspend fun runVideoComposition(
        context: Context,
        composition: Composition,
        outputMp4: File,
        onFraction: (Float) -> Unit
    ) = suspendCancellableCoroutine<Unit> { cont ->
        val mainHandler = Handler(Looper.getMainLooper())
        val progressHolder = ProgressHolder()
        var cancelled = false
        mainHandler.post {
            val encoderFactory = DefaultEncoderFactory.Builder(context)
                .setRequestedVideoEncoderSettings(
                    VideoEncoderSettings.Builder().setBitrate(3_500_000).build()
                )
                .build()
            val transformer = Transformer.Builder(context)
                .setEncoderFactory(encoderFactory)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(comp: Composition, exportResult: ExportResult) {
                        if (cont.isActive) cont.resume(Unit)
                    }

                    override fun onError(
                        comp: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException
                    ) {
                        if (cont.isActive) cont.resumeWith(Result.failure(exportException))
                    }
                })
                .build()

            val pollRunnable = object : Runnable {
                override fun run() {
                    if (cancelled || !cont.isActive) return
                    val state = transformer.getProgress(progressHolder)
                    if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                        onFraction((progressHolder.progress / 100f).coerceIn(0f, 1f))
                    }
                    mainHandler.postDelayed(this, 350L)
                }
            }
            transformer.start(composition, outputMp4.absolutePath)
            mainHandler.postDelayed(pollRunnable, 350L)
            cont.invokeOnCancellation {
                cancelled = true
                mainHandler.post {
                    mainHandler.removeCallbacks(pollRunnable)
                    runCatching { transformer.cancel() }
                }
            }
        }
    }

    private fun muxVideoAndAudio(videoMp4: File, audioM4a: File, outputMp4: File) {
        val vExt = MediaExtractor().apply { setDataSource(videoMp4.absolutePath) }
        val aExt = MediaExtractor().apply { setDataSource(audioM4a.absolutePath) }
        val muxer = MediaMuxer(outputMp4.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            val vIdx = findTrack(vExt, "video/") ?: error("Track video tidak ditemukan.")
            val aIdx = findTrack(aExt, "audio/") ?: error("Track audio tidak ditemukan.")
            vExt.selectTrack(vIdx)
            aExt.selectTrack(aIdx)

            val outV = muxer.addTrack(vExt.getTrackFormat(vIdx))
            val outA = muxer.addTrack(aExt.getTrackFormat(aIdx))
            muxer.start()

            val buf = ByteBuffer.allocate(512 * 1024)
            val info = MediaCodec.BufferInfo()
            copyExtractorTrack(vExt, muxer, outV, buf, info)
            copyExtractorTrack(aExt, muxer, outA, buf, info)
        } finally {
            runCatching { muxer.stop() }
            runCatching { muxer.release() }
            runCatching { vExt.release() }
            runCatching { aExt.release() }
        }
    }

    private fun copyExtractorTrack(
        extractor: MediaExtractor,
        muxer: MediaMuxer,
        outTrack: Int,
        buffer: ByteBuffer,
        info: MediaCodec.BufferInfo
    ) {
        while (true) {
            val size = extractor.readSampleData(buffer, 0)
            if (size < 0) break
            info.offset = 0
            info.size = size
            info.presentationTimeUs = extractor.sampleTime.coerceAtLeast(0L)
            info.flags = if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                MediaCodec.BUFFER_FLAG_KEY_FRAME
            } else 0
            muxer.writeSampleData(outTrack, buffer, info)
            extractor.advance()
        }
    }

    private fun findTrack(extractor: MediaExtractor, prefix: String): Int? {
        for (i in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith(prefix)) return i
        }
        return null
    }

    private fun splitIntoTtsChunks(text: String, maxChars: Int): List<String> {
        if (text.length <= maxChars) return listOf(text)
        val out = ArrayList<String>()
        val sentences = text.split(Regex("(?<=[.!?])\\s+"))
        val cur = StringBuilder()
        sentences.forEach { s ->
            if (cur.length + s.length + 1 > maxChars && cur.isNotEmpty()) {
                out += cur.toString().trim()
                cur.clear()
            }
            cur.append(s).append(' ')
        }
        if (cur.isNotBlank()) out += cur.toString().trim()
        return out.ifEmpty { listOf(text.take(maxChars)) }
    }

    private fun mergeWavFiles(parts: List<File>, output: File) {
        if (parts.size == 1) {
            parts.first().copyTo(output, overwrite = true)
            return
        }
        val firstBytes = parts.first().readBytes()
        val header = firstBytes.copyOfRange(0, 44.coerceAtMost(firstBytes.size))
        val pcmStream = ByteArrayOutputStream()
        parts.forEach { f ->
            val bytes = f.readBytes()
            if (bytes.size > 44) {
                pcmStream.write(bytes, 44, bytes.size - 44)
            }
        }
        val pcmData = pcmStream.toByteArray()
        val totalDataLen = pcmData.size + 36
        if (header.size >= 44) {
            writeIntLe(header, 4, totalDataLen)
            writeIntLe(header, 40, pcmData.size)
        }
        FileOutputStream(output).use { fos ->
            fos.write(header)
            fos.write(pcmData)
        }
    }

    private fun writeIntLe(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = (value and 0xFF).toByte()
        bytes[offset + 1] = ((value shr 8) and 0xFF).toByte()
        bytes[offset + 2] = ((value shr 16) and 0xFF).toByte()
        bytes[offset + 3] = ((value shr 24) and 0xFF).toByte()
    }

    private fun readMediaDurationMs(file: File): Long {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(file.absolutePath)
            mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { mmr.release() }
        }
    }

    fun formatMmSs(sec: Double): String {
        val s = sec.toInt().coerceAtLeast(0)
        return String.format(Locale.US, "%02d:%02d", s / 60, s % 60)
    }
}
