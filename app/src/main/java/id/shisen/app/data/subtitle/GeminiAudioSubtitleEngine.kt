package id.shisen.app.data.subtitle

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Base64
import id.shisen.app.data.model.SubtitleCue
import id.shisen.app.data.network.HttpClientProvider
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.sqrt

enum class AudioAiSubMode(val id: String, val label: String) {
    REALTIME_CHUNK("realtime_chunk", "AI Audio Real-Time"),
    LOOKAHEAD_BUFFER("lookahead_buffer", "AI Audio Buffer Depan")
}

data class HlsSegment(
    val index: Int,
    val url: String,
    val startMs: Long,
    val endMs: Long,
    val durationMs: Long
)

data class HlsPlaylistInfo(
    val isMaster: Boolean = false,
    val lowestVariantUrl: String? = null,
    val segments: List<HlsSegment> = emptyList(),
    val isEncrypted: Boolean = false,
    val initMapUrl: String? = null
)

class GeminiAudioSubtitleEngine(private val context: Context) {

    interface Listener {
        fun onStatus(statusText: String?, isLoading: Boolean)
        fun onCuesGenerated(cues: List<SubtitleCue>, modeLabel: String)
        fun onFallbackToRealtime(reason: String)
        fun onError(message: String)
    }

    var listener: Listener? = null

    private val workerExecutor = Executors.newSingleThreadExecutor()
    private val sessionSeq = AtomicInteger(0)
    private val currentPosMs = AtomicLong(0L)
    private val lookaheadWakeLock = Object()

    @Volatile
    var activeMode: AudioAiSubMode? = null
        private set

    // State buffer audio PCM real-time (16kHz mono 16-bit LE)
    private val pcmLock = Any()
    private val pcmBuffer = ByteArrayOutputStream(TARGET_SAMPLE_RATE * 2 * 14)
    private var pcmFormatSampleRate = 48_000
    private var pcmFormatChannels = 2
    private var pcmFormatEncoding = AudioFormat.ENCODING_PCM_16BIT
    private var chunkStartPosMs = -1L
    private var lastIngestPosMs = -1L
    private var accumulatedSamples = 0L

    private var activeAnimeTitle = ""
    private var activeStreamUrl = ""
    private var activeStreamHeaders: Map<String, String> = emptyMap()
    private var activeIsHls = true
    private var lookaheadThread: Thread? = null

    private val httpClient by lazy {
        HttpClientProvider.getClient().newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    fun isRunning(): Boolean = activeMode != null

    fun configureAudioFormat(sampleRateHz: Int, channelCount: Int, encoding: Int) {
        synchronized(pcmLock) {
            pcmFormatSampleRate = sampleRateHz.coerceAtLeast(8_000)
            pcmFormatChannels = channelCount.coerceAtLeast(1)
            pcmFormatEncoding = encoding
        }
    }

    fun updatePlaybackPosition(posMs: Long) {
        val prev = currentPosMs.getAndSet(posMs.coerceAtLeast(0L))
        if (activeMode == AudioAiSubMode.LOOKAHEAD_BUFFER && abs(posMs - prev) > SEEK_RESET_THRESHOLD_MS) {
            synchronized(lookaheadWakeLock) { lookaheadWakeLock.notifyAll() }
        }
    }

    fun start(
        mode: AudioAiSubMode,
        animeTitle: String,
        streamUrl: String,
        headers: Map<String, String>,
        isHls: Boolean,
        startPosMs: Long
    ) {
        stop()
        val apiKey = getGeminiApiKey(context)
        if (apiKey.isBlank()) {
            listener?.onError("API Key Google Gemini belum diatur")
            return
        }
        if (!HttpClientProvider.isNetworkAvailable(context)) {
            listener?.onError("Tidak ada koneksi internet")
            return
        }

        val seq = sessionSeq.incrementAndGet()
        activeMode = mode
        activeAnimeTitle = animeTitle
        activeStreamUrl = streamUrl
        activeStreamHeaders = headers
        activeIsHls = isHls
        currentPosMs.set(startPosMs.coerceAtLeast(0L))
        resetPcmBuffer()

        when (mode) {
            AudioAiSubMode.REALTIME_CHUNK -> {
                listener?.onStatus("AI Audio Real-Time: mendengarkan dialog...", true)
            }
            AudioAiSubMode.LOOKAHEAD_BUFFER -> {
                listener?.onStatus("AI Audio Buffer: menyiapkan segmen audio...", true)
                startLookaheadLoop(seq, apiKey)
            }
        }
    }

    fun stop() {
        sessionSeq.incrementAndGet()
        activeMode = null
        resetPcmBuffer()
        lookaheadThread?.interrupt()
        lookaheadThread = null
        synchronized(lookaheadWakeLock) { lookaheadWakeLock.notifyAll() }
    }

    fun release() {
        stop()
        workerExecutor.shutdownNow()
    }

    fun ingestPcm(buffer: ByteBuffer, posMs: Long) {
        if (activeMode != AudioAiSubMode.REALTIME_CHUNK) return
        if (!buffer.hasRemaining()) return
        val seq = sessionSeq.get()
        currentPosMs.set(posMs.coerceAtLeast(0L))

        var chunkToSend: ByteArray? = null
        var sendStartMs = 0L
        var sendDurationMs = 0L

        synchronized(pcmLock) {
            if (activeMode != AudioAiSubMode.REALTIME_CHUNK) return
            // Jika pengguna lompat seek, kirim sisa buffer yang cukup atau reset
            if (lastIngestPosMs >= 0L && abs(posMs - lastIngestPosMs) > SEEK_RESET_THRESHOLD_MS) {
                resetPcmBufferLocked()
            }
            if (chunkStartPosMs < 0L) chunkStartPosMs = posMs.coerceAtLeast(0L)
            lastIngestPosMs = posMs.coerceAtLeast(0L)

            val mono16k = downsamplePcmTo16kMono(
                buffer = buffer,
                srcSampleRate = pcmFormatSampleRate,
                srcChannels = pcmFormatChannels,
                encoding = pcmFormatEncoding
            )
            if (mono16k.isEmpty()) return
            pcmBuffer.write(mono16k)
            accumulatedSamples += (mono16k.size / 2)

            val durationMs = (accumulatedSamples * 1000L) / TARGET_SAMPLE_RATE
            val isNaturalPause = durationMs >= REALTIME_SOFT_CHUNK_MS &&
                computePcm16Rms(mono16k) < SILENCE_RMS_THRESHOLD

            if (durationMs >= REALTIME_MAX_CHUNK_MS || isNaturalPause) {
                chunkToSend = pcmBuffer.toByteArray()
                sendStartMs = chunkStartPosMs
                sendDurationMs = durationMs
                resetPcmBufferLocked()
            }
        }

        val pcm = chunkToSend ?: return
        if (computePcm16Rms(pcm) < SILENCE_RMS_THRESHOLD) {
            if (seq == sessionSeq.get()) {
                listener?.onStatus("AI Audio Real-Time: mendengarkan dialog...", false)
            }
            return
        }

        workerExecutor.execute {
            if (seq != sessionSeq.get()) return@execute
            val apiKey = getGeminiApiKey(context)
            if (apiKey.isBlank()) return@execute
            val rangeLabel = "${formatMmSs(sendStartMs)}–${formatMmSs(sendStartMs + sendDurationMs)}"
            listener?.onStatus("AI Audio: menerjemahkan $rangeLabel...", true)
            val wav = buildWavBytes(pcm, TARGET_SAMPLE_RATE)
            val res = requestGeminiAudioSubtitles(
                apiKey = apiKey,
                preferredModel = getGeminiAudioModel(context),
                audioBytes = wav,
                mimeType = "audio/wav",
                animeTitle = activeAnimeTitle,
                clipStartMs = sendStartMs,
                clipDurationMs = sendDurationMs
            )
            if (seq != sessionSeq.get()) return@execute
            res.onSuccess { cues ->
                if (cues.isNotEmpty()) {
                    listener?.onCuesGenerated(cues, AudioAiSubMode.REALTIME_CHUNK.label)
                    listener?.onStatus("AI Audio Real-Time: aktif ($rangeLabel)", false)
                } else {
                    listener?.onStatus("AI Audio Real-Time: mendengarkan dialog...", false)
                }
            }.onFailure { err ->
                listener?.onStatus("AI Audio Real-Time: ${err.message?.take(60) ?: "gagal"}", false)
            }
        }
    }

    private fun startLookaheadLoop(seq: Int, apiKey: String) {
        val streamUrl = activeStreamUrl
        val headers = activeStreamHeaders
        val isHls = activeIsHls || streamUrl.contains(".m3u8", ignoreCase = true)

        if (streamUrl.isBlank()) {
            switchToRealtimeFallback("URL stream kosong, beralih ke Real-Time")
            return
        }

        lookaheadThread = Thread({
            try {
                if (isHls) {
                    runHlsLookahead(seq, apiKey, streamUrl, headers)
                } else {
                    runProgressiveLookahead(seq, apiKey, streamUrl, headers)
                }
            } catch (_: InterruptedException) {
                // Dihentikan secara normal saat pengguna ganti episode/mode
            } catch (e: Throwable) {
                if (seq == sessionSeq.get()) {
                    switchToRealtimeFallback("Buffer depan terkendala (${e.message?.take(40) ?: "error"}), beralih ke Real-Time")
                }
            }
        }, "AnidesuGeminiAudioLookahead").apply {
            isDaemon = true
            start()
        }
    }

    private fun runHlsLookahead(seq: Int, apiKey: String, url: String, headers: Map<String, String>) {
        var playlistUrl = url
        var playlist = fetchAndParseHls(playlistUrl, headers)
            ?: throw IllegalStateException("Playlist HLS tidak terbaca")

        if (playlist.isMaster && !playlist.lowestVariantUrl.isNullOrBlank()) {
            playlistUrl = playlist.lowestVariantUrl!!
            playlist = fetchAndParseHls(playlistUrl, headers)
                ?: throw IllegalStateException("Varian HLS tidak terbaca")
        }

        if (playlist.isEncrypted) {
            if (seq == sessionSeq.get()) {
                switchToRealtimeFallback("Stream HLS terenkripsi, otomatis beralih ke Real-Time")
            }
            return
        }
        if (playlist.segments.isEmpty()) {
            if (seq == sessionSeq.get()) {
                switchToRealtimeFallback("Segmen HLS tidak ditemukan, beralih ke Real-Time")
            }
            return
        }

        val initBytes = playlist.initMapUrl?.let { mapUrl ->
            runCatching { downloadBytes(mapUrl, headers) }.getOrNull()
        }
        val processedIndices = HashSet<Int>()

        while (seq == sessionSeq.get()) {
            val posMs = currentPosMs.get()
            val horizonMs = posMs + LOOKAHEAD_HORIZON_MS
            val startIdx = playlist.segments.indexOfFirst { it.endMs > posMs }
                .takeIf { it >= 0 } ?: 0

            val batch = ArrayList<HlsSegment>()
            var batchDurMs = 0L
            for (i in startIdx until playlist.segments.size) {
                val seg = playlist.segments[i]
                if (seg.startMs > horizonMs && batch.isEmpty()) break
                if (seg.index in processedIndices) {
                    if (batch.isNotEmpty()) break
                    continue
                }
                batch.add(seg)
                batchDurMs += seg.durationMs
                if (batchDurMs >= LOOKAHEAD_BATCH_MS) break
            }

            if (batch.isEmpty()) {
                listener?.onStatus("AI Audio Buffer: siap hingga ${formatMmSs(horizonMs)}", false)
                synchronized(lookaheadWakeLock) { lookaheadWakeLock.wait(1_500L) }
                continue
            }

            val batchStartMs = batch.first().startMs
            val batchEndMs = batch.last().endMs
            val rangeLabel = "${formatMmSs(batchStartMs)}–${formatMmSs(batchEndMs)}"
            listener?.onStatus("AI Audio Buffer: memproses $rangeLabel...", true)

            val segData = ByteArrayOutputStream()
            if (initBytes != null && initBytes.isNotEmpty()) segData.write(initBytes)
            var downloadedOk = false
            for (seg in batch) {
                if (seq != sessionSeq.get()) return
                val bytes = runCatching { downloadBytes(seg.url, headers) }.getOrNull()
                if (bytes != null && bytes.isNotEmpty()) {
                    segData.write(bytes)
                    downloadedOk = true
                }
            }

            if (!downloadedOk || seq != sessionSeq.get()) {
                batch.forEach { processedIndices.add(it.index) }
                continue
            }

            val combined = segData.toByteArray()
            val isAac = batch.first().url.substringBefore('?').endsWith(".aac", ignoreCase = true)
            val ext = when {
                isAac -> ".aac"
                initBytes != null -> ".mp4"
                else -> ".ts"
            }
            val tmpFile = writeTempFile(combined, ext)
            val audioPayload: Pair<ByteArray, String>? = try {
                val decoded = runCatching { extractAudioToPcm16kMono(tmpFile, 0L, batchDurMs + 4_000L) }.getOrNull()
                when {
                    decoded != null && decoded.isNotEmpty() -> {
                        if (computePcm16Rms(decoded) < SILENCE_RMS_THRESHOLD) {
                            null // segmen hening, lewati agar hemat kuota
                        } else {
                            buildWavBytes(decoded, TARGET_SAMPLE_RATE) to "audio/wav"
                        }
                    }
                    isAac -> combined to "audio/aac"
                    else -> null
                }
            } finally {
                tmpFile.delete()
            }

            if (seq != sessionSeq.get()) return
            if (audioPayload == null) {
                batch.forEach { processedIndices.add(it.index) }
                continue
            }

            val res = requestGeminiAudioSubtitles(
                apiKey = apiKey,
                preferredModel = getGeminiAudioModel(context),
                audioBytes = audioPayload.first,
                mimeType = audioPayload.second,
                animeTitle = activeAnimeTitle,
                clipStartMs = batchStartMs,
                clipDurationMs = batchDurMs.coerceAtLeast(1_000L)
            )
            if (seq != sessionSeq.get()) return

            res.onSuccess { cues ->
                batch.forEach { processedIndices.add(it.index) }
                if (cues.isNotEmpty()) {
                    listener?.onCuesGenerated(cues, AudioAiSubMode.LOOKAHEAD_BUFFER.label)
                }
                listener?.onStatus("AI Audio Buffer: siap ($rangeLabel)", false)
            }.onFailure { err ->
                val msg = err.message.orEmpty()
                if (msg.contains("HTTP 400") || msg.contains("HTTP 401") || msg.contains("HTTP 403")) {
                    listener?.onError("Gemini Audio gagal: $msg")
                    stop()
                    return
                }
                batch.forEach { processedIndices.add(it.index) }
                listener?.onStatus("AI Audio Buffer: lewati $rangeLabel (${msg.take(36)})", false)
            }
        }
    }

    private fun runProgressiveLookahead(seq: Int, apiKey: String, url: String, headers: Map<String, String>) {
        val processedBuckets = HashSet<Long>()
        var consecutiveFailures = 0

        while (seq == sessionSeq.get()) {
            val posMs = currentPosMs.get()
            val startBucket = (posMs / LOOKAHEAD_BATCH_MS) * LOOKAHEAD_BATCH_MS
            val horizonBucket = startBucket + LOOKAHEAD_HORIZON_MS
            var targetStart = -1L
            var candidate = startBucket
            while (candidate <= horizonBucket) {
                if (candidate !in processedBuckets) {
                    targetStart = candidate
                    break
                }
                candidate += LOOKAHEAD_BATCH_MS
            }

            if (targetStart < 0L) {
                listener?.onStatus("AI Audio Buffer: siap di depan", false)
                synchronized(lookaheadWakeLock) { lookaheadWakeLock.wait(1_500L) }
                continue
            }

            val rangeLabel = "${formatMmSs(targetStart)}–${formatMmSs(targetStart + LOOKAHEAD_BATCH_MS)}"
            listener?.onStatus("AI Audio Buffer: mengekstrak $rangeLabel...", true)

            val pcm = runCatching {
                extractRemoteAudioToPcm16kMono(url, headers, targetStart, LOOKAHEAD_BATCH_MS)
            }.getOrNull()

            if (seq != sessionSeq.get()) return
            if (pcm == null || pcm.isEmpty()) {
                consecutiveFailures++
                if (consecutiveFailures >= 2) {
                    switchToRealtimeFallback("Server tidak mendukung seek audio langsung, beralih ke Real-Time")
                    return
                }
                processedBuckets.add(targetStart)
                continue
            }
            consecutiveFailures = 0

            if (computePcm16Rms(pcm) < SILENCE_RMS_THRESHOLD) {
                processedBuckets.add(targetStart)
                continue
            }

            listener?.onStatus("AI Audio Buffer: menerjemahkan $rangeLabel...", true)
            val wav = buildWavBytes(pcm, TARGET_SAMPLE_RATE)
            val res = requestGeminiAudioSubtitles(
                apiKey = apiKey,
                preferredModel = getGeminiAudioModel(context),
                audioBytes = wav,
                mimeType = "audio/wav",
                animeTitle = activeAnimeTitle,
                clipStartMs = targetStart,
                clipDurationMs = LOOKAHEAD_BATCH_MS
            )
            if (seq != sessionSeq.get()) return

            res.onSuccess { cues ->
                processedBuckets.add(targetStart)
                if (cues.isNotEmpty()) {
                    listener?.onCuesGenerated(cues, AudioAiSubMode.LOOKAHEAD_BUFFER.label)
                }
                listener?.onStatus("AI Audio Buffer: siap ($rangeLabel)", false)
            }.onFailure { err ->
                processedBuckets.add(targetStart)
                listener?.onStatus("AI Audio Buffer: ${err.message?.take(48) ?: "gagal"}", false)
            }
        }
    }

    private fun switchToRealtimeFallback(reason: String) {
        val title = activeAnimeTitle
        val url = activeStreamUrl
        val headers = activeStreamHeaders
        val isHls = activeIsHls
        val pos = currentPosMs.get()
        listener?.onFallbackToRealtime(reason)
        start(AudioAiSubMode.REALTIME_CHUNK, title, url, headers, isHls, pos)
    }

    private fun fetchAndParseHls(url: String, headers: Map<String, String>): HlsPlaylistInfo? {
        val reqBuilder = Request.Builder().url(url).header("User-Agent", HttpClientProvider.USER_AGENT)
        headers.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) reqBuilder.header(k, v)
        }
        return httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            val body = resp.body?.string()
            if (!resp.isSuccessful || body.isNullOrBlank()) null
            else parseHlsPlaylist(body, url)
        }
    }

    private fun downloadBytes(url: String, headers: Map<String, String>): ByteArray? {
        val reqBuilder = Request.Builder().url(url).header("User-Agent", HttpClientProvider.USER_AGENT)
        headers.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) reqBuilder.header(k, v)
        }
        return httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) null else resp.body?.bytes()
        }
    }

    private fun writeTempFile(bytes: ByteArray, ext: String): File {
        val dir = File(context.cacheDir, "gemini_audio_tmp").apply { if (!exists()) mkdirs() }
        val file = File(dir, "seg_${System.nanoTime()}$ext")
        FileOutputStream(file).use { it.write(bytes) }
        return file
    }

    private fun extractRemoteAudioToPcm16kMono(
        url: String,
        headers: Map<String, String>,
        startMs: Long,
        windowMs: Long
    ): ByteArray? {
        val extractor = MediaExtractor()
        return try {
            val cleanHeaders = HashMap<String, String>()
            cleanHeaders["User-Agent"] = HttpClientProvider.USER_AGENT
            headers.forEach { (k, v) -> if (k.isNotBlank() && v.isNotBlank()) cleanHeaders[k] = v }
            extractor.setDataSource(url, cleanHeaders)
            decodeAudioTrack(extractor, startMs, windowMs)
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun extractAudioToPcm16kMono(file: File, startMs: Long, windowMs: Long): ByteArray? {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.absolutePath)
            decodeAudioTrack(extractor, startMs, windowMs)
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun decodeAudioTrack(extractor: MediaExtractor, startMs: Long, windowMs: Long): ByteArray? {
        var audioTrackIdx = -1
        var audioFormat: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val fmt = extractor.getTrackFormat(i)
            val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith("audio/")) {
                audioTrackIdx = i
                audioFormat = fmt
                break
            }
        }
        if (audioTrackIdx < 0 || audioFormat == null) return null

        val mime = audioFormat.getString(MediaFormat.KEY_MIME) ?: return null
        extractor.selectTrack(audioTrackIdx)
        if (startMs > 0L) {
            extractor.seekTo(startMs * 1000L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        }
        val endUs = (startMs + windowMs) * 1000L

        val codec = MediaCodec.createDecoderByType(mime)
        val outStream = ByteArrayOutputStream()
        try {
            codec.configure(audioFormat, null, null, 0)
            codec.start()

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var sampleRate = audioFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8_000)
            var channels = audioFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            var encoding = AudioFormat.ENCODING_PCM_16BIT

            while (!outputDone) {
                if (Thread.currentThread().isInterrupted) break
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            val sampleTimeUs = extractor.sampleTime
                            if (sampleSize < 0 || (sampleTimeUs >= 0 && sampleTimeUs > endUs)) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, sampleSize, sampleTimeUs, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(info, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val of = codec.outputFormat
                        if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8_000)
                        }
                        if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        }
                        if (of.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            encoding = of.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        }
                    }
                    outIdx >= 0 -> {
                        if (info.size > 0) {
                            val outBuf = codec.getOutputBuffer(outIdx)
                            if (outBuf != null) {
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                if (info.presentationTimeUs >= startMs * 1000L - 500_000L) {
                                    val down = downsamplePcmTo16kMono(outBuf, sampleRate, channels, encoding)
                                    outStream.write(down)
                                }
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }
        } finally {
            runCatching { codec.stop() }
            runCatching { codec.release() }
        }
        return outStream.toByteArray()
    }

    private fun requestGeminiAudioSubtitles(
        apiKey: String,
        preferredModel: String,
        audioBytes: ByteArray,
        mimeType: String,
        animeTitle: String,
        clipStartMs: Long,
        clipDurationMs: Long
    ): Result<List<SubtitleCue>> {
        val base64Audio = Base64.encodeToString(audioBytes, Base64.NO_WRAP)
        val clipSec = (clipDurationMs / 1000.0).coerceAtLeast(1.0)
        val titleHint = if (animeTitle.isNotBlank()) " dari anime \"$animeTitle\"" else ""
        val prompt = """
            Dengarkan potongan audio dialog$titleHint ini (durasi sekitar ${String.format(Locale.US, "%.1f", clipSec)} detik).
            Transkripsikan ucapan karakter (umumnya bahasa Jepang) lalu terjemahkan ke bahasa Indonesia yang natural seperti subtitle fansub anime.
            Abaikan musik latar tanpa dialog, lagu pembuka/penutup tanpa ucapan cerita, atau efek suara murni.
            Balas HANYA dalam format JSON array valid tanpa markdown:
            [{"start": 0.4, "end": 2.8, "text": "Dialog bahasa Indonesia"}]
            Aturan:
            - start dan end dalam detik relatif terhadap awal klip ini (0.0 sampai ${String.format(Locale.US, "%.1f", clipSec)}).
            - Jika tidak ada dialog yang jelas, balas [].
        """.trimIndent()

        val modelsToTry = LinkedHashSet<String>().apply {
            if (preferredModel.isNotBlank()) add(preferredModel)
            addAll(GEMINI_AUDIO_FALLBACK_MODELS)
        }.toList()

        var lastError = "Gagal menghubungi Gemini API"
        for (model in modelsToTry) {
            val useThinkingZero = model.startsWith("gemini-2.5", ignoreCase = true)
            val payload = JSONObject().apply {
                put("contents", JSONArray().put(
                    JSONObject().put("parts", JSONArray().apply {
                        put(JSONObject().put("text", prompt))
                        put(JSONObject().put("inlineData", JSONObject().apply {
                            put("mimeType", mimeType)
                            put("data", base64Audio)
                        }))
                    })
                ))
                put("generationConfig", JSONObject().apply {
                    put("temperature", 0.2)
                    put("responseMimeType", "application/json")
                    if (useThinkingZero) {
                        put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
                    }
                })
            }.toString()

            val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
            val req = Request.Builder()
                .url(url)
                .header("x-goog-api-key", apiKey)
                .header("Accept", "application/json")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            val outcome = runCatching {
                httpClient.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val errMsg = runCatching {
                            JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
                        }.getOrDefault("")
                        return@use Result.failure<List<SubtitleCue>>(
                            IllegalStateException("HTTP ${resp.code}${if (errMsg.isNotBlank()) ": $errMsg" else ""}")
                        )
                    }
                    val root = JSONObject(body)
                    val parts = root.optJSONArray("candidates")
                        ?.optJSONObject(0)
                        ?.optJSONObject("content")
                        ?.optJSONArray("parts")
                    val textBuilder = StringBuilder()
                    if (parts != null) {
                        for (i in 0 until parts.length()) {
                            val t = parts.optJSONObject(i)?.optString("text").orEmpty()
                            if (t.isNotBlank()) textBuilder.append(t).append('\n')
                        }
                    }
                    Result.success(parseGeminiAudioJson(textBuilder.toString(), clipStartMs, clipDurationMs))
                }
            }.getOrElse { Result.failure(it) }

            if (outcome.isSuccess) return outcome
            lastError = outcome.exceptionOrNull()?.message ?: lastError
            // Jika API key tidak valid, jangan buang waktu mencoba model lain
            if (lastError.contains("HTTP 401") || lastError.contains("HTTP 403")) {
                return Result.failure(IllegalStateException(lastError))
            }
        }
        return Result.failure(IllegalStateException(lastError))
    }

    private fun resetPcmBuffer() {
        synchronized(pcmLock) { resetPcmBufferLocked() }
    }

    private fun resetPcmBufferLocked() {
        pcmBuffer.reset()
        chunkStartPosMs = -1L
        lastIngestPosMs = -1L
        accumulatedSamples = 0L
    }

    companion object {
        const val TARGET_SAMPLE_RATE = 16_000
        private const val REALTIME_SOFT_CHUNK_MS = 8_500L
        private const val REALTIME_MAX_CHUNK_MS = 12_000L
        private const val LOOKAHEAD_BATCH_MS = 14_000L
        private const val LOOKAHEAD_HORIZON_MS = 45_000L
        private const val SEEK_RESET_THRESHOLD_MS = 2_500L
        private const val SILENCE_RMS_THRESHOLD = 0.008f
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val GEMINI_AUDIO_FALLBACK_MODELS = listOf(
            "gemini-2.5-flash-lite",
            "gemini-2.5-flash",
            "gemini-2.0-flash",
            "gemini-2.0-flash-lite"
        )

        fun getGeminiApiKey(context: Context): String {
            val key = AiSubtitleService.getKey(context).trim()
            val provider = AiSubtitleService.Provider.detect(key, AiSubtitleService.getCustomBaseUrl(context))
            return if (provider == AiSubtitleService.Provider.GEMINI && key.isNotBlank()) key else ""
        }

        fun hasGeminiKey(context: Context): Boolean = getGeminiApiKey(context).isNotBlank()

        fun getGeminiAudioModel(context: Context): String {
            val raw = AiSubtitleService.getModel(context).trim().removePrefix("models/").trim()
            return if (raw.startsWith("gemini-", ignoreCase = true)) {
                AiSubtitleService.getEffectiveModel(AiSubtitleService.Provider.GEMINI, raw)
            } else {
                "gemini-2.5-flash-lite"
            }
        }

        fun formatMmSs(ms: Long): String {
            val totalSec = (ms / 1000L).coerceAtLeast(0L)
            val m = totalSec / 60L
            val s = totalSec % 60L
            return String.format(Locale.US, "%02d:%02d", m, s)
        }

        /**
         * Membungkus PCM 16-bit mono little-endian menjadi file WAV valid (header 44 byte).
         */
        fun buildWavBytes(pcm16Mono: ByteArray, sampleRate: Int = TARGET_SAMPLE_RATE): ByteArray {
            val totalDataLen = pcm16Mono.size + 36
            val byteRate = sampleRate * 2 // mono 16-bit
            val out = ByteArray(44 + pcm16Mono.size)
            val hdr = ByteBuffer.wrap(out, 0, 44).order(ByteOrder.LITTLE_ENDIAN)
            hdr.put("RIFF".toByteArray(Charsets.US_ASCII))
            hdr.putInt(totalDataLen)
            hdr.put("WAVE".toByteArray(Charsets.US_ASCII))
            hdr.put("fmt ".toByteArray(Charsets.US_ASCII))
            hdr.putInt(16) // PCM chunk size
            hdr.putShort(1) // AudioFormat = PCM
            hdr.putShort(1) // Channels = Mono
            hdr.putInt(sampleRate)
            hdr.putInt(byteRate)
            hdr.putShort(2) // BlockAlign
            hdr.putShort(16) // BitsPerSample
            hdr.put("data".toByteArray(Charsets.US_ASCII))
            hdr.putInt(pcm16Mono.size)
            System.arraycopy(pcm16Mono, 0, out, 44, pcm16Mono.size)
            return out
        }

        fun computePcm16Rms(pcm16: ByteArray): Float {
            if (pcm16.size < 2) return 0f
            val buf = ByteBuffer.wrap(pcm16).order(ByteOrder.LITTLE_ENDIAN)
            var sumSq = 0.0
            var count = 0
            while (buf.remaining() >= 2) {
                val sample = buf.short.toDouble() / 32768.0
                sumSq += sample * sample
                count++
            }
            return if (count == 0) 0f else sqrt(sumSq / count).toFloat()
        }

        /**
         * Downmix multi-channel & downsample PCM ke 16kHz mono 16-bit LE agar hemat bandwidth & kuota Gemini.
         */
        fun downsamplePcmTo16kMono(
            buffer: ByteBuffer,
            srcSampleRate: Int,
            srcChannels: Int,
            encoding: Int = AudioFormat.ENCODING_PCM_16BIT
        ): ByteArray {
            if (!buffer.hasRemaining()) return ByteArray(0)
            val channels = srcChannels.coerceAtLeast(1)
            val sr = srcSampleRate.coerceAtLeast(8_000)
            val dup = buffer.slice().order(ByteOrder.LITTLE_ENDIAN)

            val bytesPerSample = if (encoding == AudioFormat.ENCODING_PCM_FLOAT) 4 else 2
            val bytesPerFrame = bytesPerSample * channels
            val totalFrames = dup.remaining() / bytesPerFrame
            if (totalFrames <= 0) return ByteArray(0)

            val monoSamples = ShortArray(totalFrames)
            for (f in 0 until totalFrames) {
                var acc = 0.0
                for (c in 0 until channels) {
                    val sample = if (encoding == AudioFormat.ENCODING_PCM_FLOAT) {
                        dup.float.toDouble().coerceIn(-1.0, 1.0)
                    } else {
                        dup.short.toDouble() / 32768.0
                    }
                    acc += sample
                }
                val avg = (acc / channels).coerceIn(-1.0, 1.0)
                monoSamples[f] = (avg * 32767.0).toInt().toShort()
            }

            if (sr == TARGET_SAMPLE_RATE) {
                val out = ByteArray(monoSamples.size * 2)
                val outBuf = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
                monoSamples.forEach { outBuf.putShort(it) }
                return out
            }

            val ratio = sr.toDouble() / TARGET_SAMPLE_RATE.toDouble()
            val targetFrames = ((totalFrames / ratio).toInt()).coerceAtLeast(1)
            val out = ByteArray(targetFrames * 2)
            val outBuf = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until targetFrames) {
                val srcStart = (i * ratio).toInt().coerceIn(0, totalFrames - 1)
                val srcEnd = (((i + 1) * ratio).toInt()).coerceIn(srcStart + 1, totalFrames)
                var sum = 0L
                for (k in srcStart until srcEnd) {
                    sum += monoSamples[k].toLong()
                }
                val avg = (sum / (srcEnd - srcStart)).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                outBuf.putShort(avg.toShort())
            }
            return out
        }

        fun parseHlsPlaylist(content: String, baseUrl: String): HlsPlaylistInfo {
            val lines = content.replace("\r", "").split('\n')
            val isMaster = lines.any { it.startsWith("#EXT-X-STREAM-INF:") }
            if (isMaster) {
                var bestBandwidth = Int.MAX_VALUE
                var bestUrl: String? = null
                var i = 0
                while (i < lines.size) {
                    val line = lines[i].trim()
                    if (line.startsWith("#EXT-X-STREAM-INF:")) {
                        val bw = Regex("BANDWIDTH=(\\d+)").find(line)?.groupValues?.get(1)?.toIntOrNull()
                            ?: Int.MAX_VALUE - 1
                        var nextIdx = i + 1
                        while (nextIdx < lines.size && (lines[nextIdx].trim().isEmpty() || lines[nextIdx].trim().startsWith("#"))) {
                            nextIdx++
                        }
                        if (nextIdx < lines.size) {
                            val resolved = resolveUrl(baseUrl, lines[nextIdx].trim())
                            if (bw < bestBandwidth || bestUrl == null) {
                                bestBandwidth = bw
                                bestUrl = resolved
                            }
                        }
                        i = nextIdx
                    }
                    i++
                }
                return HlsPlaylistInfo(isMaster = true, lowestVariantUrl = bestUrl)
            }

            val segments = ArrayList<HlsSegment>()
            var encrypted = false
            var initMapUrl: String? = null
            var pendingDurationMs = 0L
            var cursorMs = 0L
            var segIdx = 0

            for (raw in lines) {
                val line = raw.trim()
                if (line.isEmpty()) continue
                when {
                    line.startsWith("#EXT-X-KEY:") -> {
                        val method = Regex("METHOD=([^,\\s]+)", RegexOption.IGNORE_CASE)
                            .find(line)?.groupValues?.get(1).orEmpty()
                        if (method.isNotBlank() && !method.equals("NONE", ignoreCase = true)) {
                            encrypted = true
                        }
                    }
                    line.startsWith("#EXT-X-MAP:") -> {
                        val uri = Regex("URI=\"([^\"]+)\"").find(line)?.groupValues?.get(1)
                        if (!uri.isNullOrBlank()) {
                            initMapUrl = resolveUrl(baseUrl, uri)
                        }
                    }
                    line.startsWith("#EXTINF:") -> {
                        val durStr = line.removePrefix("#EXTINF:").substringBefore(',').trim()
                        val durSec = durStr.toDoubleOrNull() ?: 4.0
                        pendingDurationMs = (durSec * 1000.0).toLong().coerceAtLeast(250L)
                    }
                    line.startsWith("#") -> Unit
                    else -> {
                        val dur = pendingDurationMs.takeIf { it > 0L } ?: 4_000L
                        val segUrl = resolveUrl(baseUrl, line)
                        segments.add(HlsSegment(segIdx++, segUrl, cursorMs, cursorMs + dur, dur))
                        cursorMs += dur
                        pendingDurationMs = 0L
                    }
                }
            }
            return HlsPlaylistInfo(
                isMaster = false,
                segments = segments,
                isEncrypted = encrypted,
                initMapUrl = initMapUrl
            )
        }

        fun resolveUrl(baseUrl: String, relativeOrAbsolute: String): String {
            return if (relativeOrAbsolute.startsWith("http://", true) || relativeOrAbsolute.startsWith("https://", true)) {
                relativeOrAbsolute
            } else {
                runCatching { URI(baseUrl).resolve(relativeOrAbsolute).toString() }.getOrDefault(relativeOrAbsolute)
            }
        }

        fun parseGeminiAudioJson(rawText: String, baseOffsetMs: Long, clipDurationMs: Long): List<SubtitleCue> {
            val cleaned = rawText.trim()
                .removePrefix("```json")
                .removePrefix("```JSON")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
            if (cleaned.isEmpty()) return emptyList()

            val arr: JSONArray = when {
                cleaned.startsWith("[") -> runCatching { JSONArray(cleaned) }.getOrNull()
                cleaned.startsWith("{") -> runCatching {
                    val obj = JSONObject(cleaned)
                    obj.optJSONArray("subtitles") ?: obj.optJSONArray("cues") ?: obj.optJSONArray("items")
                }.getOrNull()
                else -> {
                    val start = cleaned.indexOf('[')
                    val end = cleaned.lastIndexOf(']')
                    if (start >= 0 && end > start) {
                        runCatching { JSONArray(cleaned.substring(start, end + 1)) }.getOrNull()
                    } else null
                }
            } ?: return emptyList()

            val maxEndMs = (clipDurationMs + 1_500L).coerceAtLeast(1_500L)
            val result = ArrayList<SubtitleCue>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val text = obj.optString("text", "").trim()
                if (text.isEmpty()) continue
                val relStartMs = parseFlexibleTimeMs(obj.opt("start")) ?: continue
                val rawEndMs = parseFlexibleTimeMs(obj.opt("end")) ?: (relStartMs + 2_000L)
                val clampedStart = relStartMs.coerceIn(0L, maxEndMs)
                val clampedEnd = rawEndMs.coerceAtLeast(clampedStart + 600L).coerceAtMost(maxEndMs + 1_000L)
                result.add(
                    SubtitleCue(
                        startMs = baseOffsetMs + clampedStart,
                        endMs = baseOffsetMs + clampedEnd,
                        text = text
                    )
                )
            }
            return result.sortedBy { it.startMs }
        }

        private fun parseFlexibleTimeMs(raw: Any?): Long? {
            if (raw == null) return null
            if (raw is Number) return (raw.toDouble() * 1000.0).toLong().coerceAtLeast(0L)
            val str = raw.toString().trim()
            if (str.isEmpty()) return null
            str.toDoubleOrNull()?.let { return (it * 1000.0).toLong().coerceAtLeast(0L) }
            val parts = str.split(':').map { it.replace(',', '.').toDoubleOrNull() ?: return null }
            val seconds = when (parts.size) {
                2 -> parts[0] * 60.0 + parts[1]
                3 -> parts[0] * 3600.0 + parts[1] * 60.0 + parts[2]
                else -> return null
            }
            return (seconds * 1000.0).toLong().coerceAtLeast(0L)
        }
    }
}
