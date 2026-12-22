package id.shisen.app.ui.amv

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import id.shisen.app.data.amv.AmvAspectRatio
import id.shisen.app.data.amv.AmvAudioBeatInfo
import id.shisen.app.data.amv.AmvEdl
import id.shisen.app.data.amv.AmvEdlAiService
import id.shisen.app.data.amv.AmvFfmpegExporter
import id.shisen.app.data.amv.AmvHlsClipFetcher
import id.shisen.app.data.amv.AmvLocalVideoInfo
import id.shisen.app.data.amv.AmvMedia3Renderer
import id.shisen.app.data.amv.AmvRequestConfig
import id.shisen.app.data.amv.AmvStylePreset
import id.shisen.app.data.amv.AudioBeatAnalyzer
import id.shisen.app.data.amv.VideoFrameSampler
import id.shisen.app.data.db.AnidesuRepository
import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.Episode
import id.shisen.app.util.AmvStudioHolder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

private const val TAG = "AmvStudioViewModel"

enum class AmvStudioTab {
    SOURCE,
    DIRECTION,
    RESULT
}

data class AmvStudioUiState(
    val activeTab: AmvStudioTab = AmvStudioTab.SOURCE,
    val selectedAnime: Anime? = null,
    val libraryAnimes: List<Anime> = emptyList(),
    val availableEpisodes: List<Episode> = emptyList(),
    val selectedEpisodeNumbers: Set<Int> = emptySet(),
    val localVideo: AmvLocalVideoInfo? = null,
    val isInspectingVideo: Boolean = false,
    val audioBeatInfo: AmvAudioBeatInfo? = null,
    val isAnalyzingAudio: Boolean = false,
    val audioTrimStartSec: Double = 0.0,
    val audioTrimEndSec: Double = 30.0,
    val stylePreset: AmvStylePreset = AmvStylePreset.SHONEN_HYPE,
    val aspectRatio: AmvAspectRatio = AmvAspectRatio.VERTICAL_9_16,
    val targetDurationSec: Int = 30,
    val spoilerFree: Boolean = true,
    val directorNotes: String = "",
    val isGeneratingEdl: Boolean = false,
    val aiStatusText: String = "",
    val generationCharsReceived: Int = 0,
    val resolvedHlsInfo: String = "",
    val edl: AmvEdl? = null,
    val prettyEdlJson: String = "",
    val ffmpegScript: String = "",
    val isRenderingMp4: Boolean = false,
    val isDownloadingHls: Boolean = false,
    val hlsStatusText: String = "",
    val hlsDownloadedBytes: Long = 0L,
    val hlsProgress: Float = 0f,
    val renderProgress: Float = 0f,
    val renderStatusText: String = "",
    val renderedMp4Path: String? = null,
    val renderedMp4SizeBytes: Long = 0L,
    val errorMessage: String? = null,
    val toastMessage: String? = null
) {
    val canGenerate: Boolean
        get() = !isGeneratingEdl && !isInspectingVideo && !isAnalyzingAudio &&
            (selectedAnime != null || localVideo != null)
}

class AmvStudioViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val repository = AnidesuRepository.getInstance(appContext)
    private val aiService = AmvEdlAiService()
    private val prettyJson = Json { prettyPrint = true; encodeDefaults = true }

    private val _uiState = MutableStateFlow(AmvStudioUiState())
    val uiState: StateFlow<AmvStudioUiState> = _uiState.asStateFlow()
    private var hlsRenderJob: Job? = null

    init {
        val (initialAnime, initialEpisodes, preselected) = AmvStudioHolder.consumeSelection()
        if (initialAnime != null) {
            val eps = initialEpisodes.ifEmpty { buildDefaultEpisodes(initialAnime) }
            val chosen = preselected.takeIf { it.isNotEmpty() }
                ?: eps.take(3).map { it.number }.toSet()
            _uiState.update {
                it.copy(
                    selectedAnime = initialAnime,
                    availableEpisodes = eps,
                    selectedEpisodeNumbers = chosen
                )
            }
        }
        loadLibraryAnimes()
    }

    private fun loadLibraryAnimes() {
        viewModelScope.launch {
            runCatching {
                val combined = (repository.getHistorySnapshot() + repository.getBookmarksSnapshot())
                    .distinctBy { it.slug }
                    .take(24)
                _uiState.update { cur ->
                    cur.copy(libraryAnimes = combined)
                }
            }
        }
    }

    fun selectTab(tab: AmvStudioTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun selectAnime(anime: Anime) {
        val eps = buildDefaultEpisodes(anime)
        _uiState.update {
            it.copy(
                selectedAnime = anime,
                availableEpisodes = eps,
                selectedEpisodeNumbers = eps.take(3).map { ep -> ep.number }.toSet(),
                errorMessage = null
            )
        }
    }

    fun clearSelectedAnime() {
        _uiState.update {
            it.copy(
                selectedAnime = null,
                availableEpisodes = emptyList(),
                selectedEpisodeNumbers = emptySet()
            )
        }
    }

    fun toggleEpisode(number: Int) {
        _uiState.update { cur ->
            val next = cur.selectedEpisodeNumbers.toMutableSet()
            if (number in next) {
                if (next.size > 1) next.remove(number)
            } else {
                next.add(number)
            }
            cur.copy(selectedEpisodeNumbers = next)
        }
    }

    fun selectFirstBatchEpisodes() {
        _uiState.update { cur ->
            cur.copy(selectedEpisodeNumbers = cur.availableEpisodes.take(6).map { it.number }.toSet())
        }
    }

    fun onLocalVideoPicked(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isInspectingVideo = true, errorMessage = null, renderedMp4Path = null) }
            VideoFrameSampler.inspectAndSample(appContext, uri)
                .onSuccess { info ->
                    _uiState.update {
                        it.copy(
                            isInspectingVideo = false,
                            localVideo = info,
                            toastMessage = "Klip dianalisis: ${info.sampledFrames.size} frame siap (${info.durationSec.toInt()}d)"
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isInspectingVideo = false,
                            errorMessage = err.localizedMessage ?: "Gagal membaca klip video lokal."
                        )
                    }
                }
        }
    }

    fun clearLocalVideo() {
        _uiState.update { it.copy(localVideo = null, renderedMp4Path = null) }
    }

    fun onAudioTrackPicked(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isAnalyzingAudio = true, errorMessage = null) }
            AudioBeatAnalyzer.analyze(appContext, uri)
                .onSuccess { beatInfo ->
                    val defaultEnd = beatInfo.durationSec.coerceAtMost(60.0)
                    val syncedTarget = defaultEnd.toInt().coerceIn(10, 180)
                    _uiState.update {
                        it.copy(
                            isAnalyzingAudio = false,
                            audioBeatInfo = beatInfo,
                            audioTrimStartSec = 0.0,
                            audioTrimEndSec = defaultEnd,
                            targetDurationSec = syncedTarget,
                            toastMessage = "Beat terdeteksi: ${beatInfo.estimatedBpm} BPM (${beatInfo.dropTimestampsSec.size} drop)"
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isAnalyzingAudio = false,
                            errorMessage = err.localizedMessage ?: "Gagal menganalisis trek musik."
                        )
                    }
                }
        }
    }

    fun clearAudioTrack() {
        _uiState.update {
            it.copy(
                audioBeatInfo = null,
                audioTrimStartSec = 0.0,
                audioTrimEndSec = it.targetDurationSec.toDouble()
            )
        }
    }

    fun setAudioTrimRange(startSec: Double, endSec: Double) {
        _uiState.update { cur ->
            val audio = cur.audioBeatInfo ?: return@update cur
            val maxDur = audio.durationSec.coerceAtLeast(10.0)
            val minLen = 10.0.coerceAtMost(maxDur)
            val maxLen = 180.0.coerceAtMost(maxDur)
            var safeStart = startSec.coerceIn(0.0, (maxDur - minLen).coerceAtLeast(0.0))
            var safeEnd = endSec.coerceIn(safeStart + minLen, maxDur)
            if (safeEnd - safeStart > maxLen) {
                safeEnd = (safeStart + maxLen).coerceAtMost(maxDur)
            }
            val syncedTarget = kotlin.math.round(safeEnd - safeStart).toInt().coerceIn(10, 180)
            cur.copy(
                audioTrimStartSec = safeStart,
                audioTrimEndSec = safeEnd,
                targetDurationSec = syncedTarget
            )
        }
    }

    fun applyAudioTrimPreset(durationSec: Int?) {
        _uiState.update { cur ->
            val audio = cur.audioBeatInfo ?: return@update cur
            val maxDur = audio.durationSec.coerceAtLeast(10.0)
            val desiredLen = (durationSec?.toDouble() ?: maxDur).coerceIn(10.0.coerceAtMost(maxDur), minOf(180.0, maxDur))
            val start = if (durationSec == null) {
                0.0
            } else {
                cur.audioTrimStartSec.coerceIn(0.0, (maxDur - desiredLen).coerceAtLeast(0.0))
            }
            val end = (start + desiredLen).coerceAtMost(maxDur)
            cur.copy(
                audioTrimStartSec = start,
                audioTrimEndSec = end,
                targetDurationSec = kotlin.math.round(end - start).toInt().coerceIn(10, 180)
            )
        }
    }

    fun shiftAudioTrimWindow(deltaSec: Double) {
        _uiState.update { cur ->
            val audio = cur.audioBeatInfo ?: return@update cur
            val maxDur = audio.durationSec.coerceAtLeast(10.0)
            val len = (cur.audioTrimEndSec - cur.audioTrimStartSec).coerceIn(10.0.coerceAtMost(maxDur), maxDur)
            val newStart = (cur.audioTrimStartSec + deltaSec).coerceIn(0.0, (maxDur - len).coerceAtLeast(0.0))
            val newEnd = (newStart + len).coerceAtMost(maxDur)
            cur.copy(
                audioTrimStartSec = newStart,
                audioTrimEndSec = newEnd,
                targetDurationSec = kotlin.math.round(newEnd - newStart).toInt().coerceIn(10, 180)
            )
        }
    }

    fun syncTargetDurationToAudio() {
        _uiState.update { cur ->
            val audio = cur.audioBeatInfo ?: return@update cur
            val len = (cur.audioTrimEndSec - cur.audioTrimStartSec).coerceIn(10.0, minOf(180.0, audio.durationSec))
            cur.copy(targetDurationSec = kotlin.math.round(len).toInt().coerceIn(10, 180))
        }
    }

    fun setStylePreset(preset: AmvStylePreset) {
        _uiState.update { it.copy(stylePreset = preset) }
    }

    fun setAspectRatio(ratio: AmvAspectRatio) {
        _uiState.update { it.copy(aspectRatio = ratio) }
    }

    fun setTargetDurationSec(seconds: Int) {
        val clamped = seconds.coerceIn(10, 180)
        _uiState.update { cur ->
            val audio = cur.audioBeatInfo
            if (audio != null) {
                val maxDur = audio.durationSec.coerceAtLeast(10.0)
                val effective = clamped.toDouble().coerceAtMost(maxDur)
                val start = cur.audioTrimStartSec.coerceIn(0.0, (maxDur - effective).coerceAtLeast(0.0))
                cur.copy(
                    targetDurationSec = kotlin.math.round(effective).toInt().coerceIn(10, 180),
                    audioTrimStartSec = start,
                    audioTrimEndSec = (start + effective).coerceAtMost(maxDur)
                )
            } else {
                cur.copy(targetDurationSec = clamped)
            }
        }
    }

    fun setSpoilerFree(enabled: Boolean) {
        _uiState.update { it.copy(spoilerFree = enabled) }
    }

    fun setDirectorNotes(notes: String) {
        _uiState.update { it.copy(directorNotes = notes.take(400)) }
    }

    fun generateEdl() {
        val snapshot = _uiState.value
        if (!snapshot.canGenerate) {
            _uiState.update { it.copy(errorMessage = "Pilih anime/film atau klip video lokal terlebih dahulu.") }
            return
        }
        val selectedEps = snapshot.availableEpisodes
            .filter { it.number in snapshot.selectedEpisodeNumbers }
            .sortedBy { it.number }

        val config = AmvRequestConfig(
            anime = snapshot.selectedAnime,
            selectedEpisodes = selectedEps,
            localVideo = snapshot.localVideo,
            audioBeatInfo = snapshot.audioBeatInfo,
            stylePreset = snapshot.stylePreset,
            aspectRatio = snapshot.aspectRatio,
            targetDurationSec = snapshot.targetDurationSec,
            spoilerFree = snapshot.spoilerFree,
            directorNotes = snapshot.directorNotes,
            audioTrimStartSec = snapshot.audioTrimStartSec,
            audioTrimEndSec = snapshot.audioTrimEndSec
        )

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isGeneratingEdl = true,
                    aiStatusText = if (snapshot.localVideo == null && snapshot.selectedAnime != null) {
                        "Mencari stream HLS 1080p tanpa watermark..."
                    } else {
                        "Menyiapkan analisis visual AI..."
                    },
                    generationCharsReceived = 0,
                    errorMessage = null,
                    renderedMp4Path = null
                )
            }
            var hlsFrames = emptyList<id.shisen.app.data.amv.SampledVideoFrame>()
            try {
                var hlsAnchors = emptyList<id.shisen.app.data.amv.AnalyzedSceneAnchor>()
                var hlsDurations = emptyMap<Int, Double>()
                var hlsSkipWindows = emptyMap<Int, id.shisen.app.data.amv.EpisodeSkipWindow>()
                var hlsServerInfo = ""
                var watermarkWarn = false

                if (snapshot.localVideo == null && snapshot.selectedAnime != null && selectedEps.isNotEmpty()) {
                    val sampleResult = AmvHlsClipFetcher.sampleFramesFromHlsEpisodes(
                        context = appContext,
                        anime = snapshot.selectedAnime,
                        episodes = selectedEps,
                        onStatus = { msg ->
                            _uiState.update { it.copy(aiStatusText = msg) }
                        }
                    ).getOrNull()
                    if (sampleResult != null) {
                        hlsFrames = sampleResult.frames
                        hlsAnchors = sampleResult.anchors
                        hlsDurations = sampleResult.episodeDurationsSec
                        hlsSkipWindows = sampleResult.skipWindowsByEp
                        hlsServerInfo = sampleResult.serverSummary
                        watermarkWarn = sampleResult.hasWatermarkWarning
                    }
                }

                val groundedConfig = config.copy(
                    hlsSampledFrames = hlsFrames,
                    analyzedAnchors = hlsAnchors,
                    episodeDurationsSec = hlsDurations,
                    skipWindowsByEp = hlsSkipWindows,
                    resolvedHlsInfo = hlsServerInfo
                )

                _uiState.update {
                    it.copy(
                        resolvedHlsInfo = hlsServerInfo,
                        aiStatusText = if (hlsFrames.isNotEmpty()) {
                            "Gemini menganalisis ${hlsFrames.size} anchor nyata bebas OP/ED..."
                        } else {
                            "Gemini menganalisis visual, beat, dan struktur arc..."
                        },
                        toastMessage = if (watermarkWarn) {
                            "Peringatan: hanya server hardsub/watermark yang merespons untuk sebagian episode."
                        } else {
                            it.toastMessage
                        }
                    )
                }

                aiService.generateEdl(
                    config = groundedConfig,
                    onStreamProgress = { chars ->
                        _uiState.update { it.copy(generationCharsReceived = chars) }
                    }
                ).onSuccess { edl ->
                    val jsonText = prettyJson.encodeToString(edl)
                    val script = AmvFfmpegExporter.buildShellScript(
                        edl = edl,
                        inputVideoPlaceholder = snapshot.localVideo?.displayName ?: "input_anime_1080p.mp4",
                        inputMusicPlaceholder = snapshot.audioBeatInfo?.displayName
                    )
                    _uiState.update {
                        it.copy(
                            isGeneratingEdl = false,
                            aiStatusText = "",
                            edl = edl,
                            prettyEdlJson = jsonText,
                            ffmpegScript = script,
                            activeTab = AmvStudioTab.RESULT,
                            toastMessage = if (hlsFrames.isNotEmpty()) {
                                "EDL tersinkron ${hlsFrames.size} frame nyata: ${edl.totalCuts} cut (${edl.bpm} BPM)"
                            } else {
                                "EDL selesai: ${edl.totalCuts} cut (${edl.bpm} BPM)"
                            }
                        )
                    }
                }.onFailure { err ->
                    Log.e(TAG, "EDL generation error", err)
                    _uiState.update {
                        it.copy(
                            isGeneratingEdl = false,
                            aiStatusText = "",
                            errorMessage = err.localizedMessage ?: "Gagal menghasilkan EDL AMV."
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                // Bersihkan bitmap sampel HLS dari RAM segera setelah dikirim ke AI
                hlsFrames.forEach { runCatching { if (!it.bitmap.isRecycled) it.bitmap.recycle() } }
            }
        }
    }

    fun renderLocalMp4() {
        val state = _uiState.value
        val edl = state.edl ?: return
        val videoUriStr = state.localVideo?.uriString ?: run {
            _uiState.update { it.copy(toastMessage = "Tambahkan klip video lokal di tab SUMBER untuk render MP4.") }
            return
        }
        val audioUri = state.audioBeatInfo?.uriString?.let { Uri.parse(it) }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isRenderingMp4 = true,
                    renderProgress = 0f,
                    renderStatusText = "Menyiapkan render lokal (GPU/CPU)...",
                    errorMessage = null
                )
            }
            val audioStartMs = if (audioUri != null) (state.audioTrimStartSec * 1000.0).toLong().coerceAtLeast(0L) else 0L
            val audioEndMs = if (audioUri != null) (state.audioTrimEndSec * 1000.0).toLong().takeIf { it > audioStartMs + 1000L } else null
            AmvMedia3Renderer.renderToMp4(
                context = appContext,
                videoUri = Uri.parse(videoUriStr),
                audioUri = audioUri,
                edl = edl,
                audioStartMs = audioStartMs,
                audioEndMs = audioEndMs,
                onProgress = { p ->
                    _uiState.update { it.copy(renderProgress = p) }
                },
                onStatus = { status ->
                    _uiState.update {
                        it.copy(
                            renderProgress = status.fraction,
                            renderStatusText = status.statusText
                        )
                    }
                }
            ).onSuccess { outFile ->
                _uiState.update {
                    it.copy(
                        isRenderingMp4 = false,
                        renderProgress = 1f,
                        renderStatusText = "",
                        renderedMp4Path = outFile.absolutePath,
                        renderedMp4SizeBytes = outFile.length(),
                        toastMessage = "AMV MP4 selesai dirakit!"
                    )
                }
            }.onFailure { err ->
                Log.e(TAG, "Render MP4 failed", err)
                _uiState.update {
                    it.copy(
                        isRenderingMp4 = false,
                        renderStatusText = "",
                        errorMessage = err.localizedMessage ?: "Gagal merender AMV MP4 di perangkat."
                    )
                }
            }
        }
    }

    fun downloadHlsAndRenderMp4() {
        val state = _uiState.value
        val edl = state.edl ?: return
        val anime = state.selectedAnime ?: run {
            _uiState.update {
                it.copy(toastMessage = "Pilih serial atau film anime terlebih dahulu di tab SUMBER.")
            }
            return
        }
        if (state.isDownloadingHls || state.isRenderingMp4) return

        val audioUri = state.audioBeatInfo?.uriString?.let { Uri.parse(it) }
        val job = viewModelScope.launch {
            val baseDir = File(appContext.cacheDir, "amv")
            try {
                _uiState.update {
                    it.copy(
                        isDownloadingHls = true,
                        isRenderingMp4 = false,
                        hlsProgress = 0f,
                        hlsDownloadedBytes = 0L,
                        hlsStatusText = "Menyiapkan daftar segmen HLS...",
                        renderProgress = 0f,
                        errorMessage = null
                    )
                }

                val clipsResult = AmvHlsClipFetcher.fetchClipsForEdl(
                    context = appContext,
                    anime = anime,
                    availableEpisodes = state.availableEpisodes,
                    edl = edl,
                    onProgress = { progress ->
                        _uiState.update {
                            it.copy(
                                hlsStatusText = progress.statusText,
                                hlsProgress = progress.fraction,
                                hlsDownloadedBytes = progress.downloadedBytes
                            )
                        }
                    }
                )

                val cutClips = clipsResult.getOrElse { err ->
                    if (err is CancellationException) throw err
                    Log.e(TAG, "HLS clip download failed", err)
                    _uiState.update {
                        it.copy(
                            isDownloadingHls = false,
                            hlsStatusText = "",
                            errorMessage = err.localizedMessage
                                ?: "Gagal mengunduh potongan segmen HLS dari stream."
                        )
                    }
                    return@launch
                }

                _uiState.update {
                    it.copy(
                        isDownloadingHls = false,
                        hlsProgress = 1f,
                        hlsStatusText = "",
                        isRenderingMp4 = true,
                        renderProgress = 0f,
                        renderStatusText = "Menyiapkan render lokal (GPU/CPU)..."
                    )
                }

                val audioStartMs = if (audioUri != null) (state.audioTrimStartSec * 1000.0).toLong().coerceAtLeast(0L) else 0L
                val audioEndMs = if (audioUri != null) (state.audioTrimEndSec * 1000.0).toLong().takeIf { it > audioStartMs + 1000L } else null
                AmvMedia3Renderer.renderCutClipsToMp4(
                    context = appContext,
                    cutClips = cutClips,
                    aspectRatioValue = edl.aspectRatio,
                    audioUri = audioUri,
                    audioStartMs = audioStartMs,
                    audioEndMs = audioEndMs,
                    onProgress = { p ->
                        _uiState.update { it.copy(renderProgress = p) }
                    },
                    onStatus = { status ->
                        _uiState.update {
                            it.copy(
                                renderProgress = status.fraction,
                                renderStatusText = status.statusText
                            )
                        }
                    }
                ).onSuccess { outFile ->
                    _uiState.update {
                        it.copy(
                            isRenderingMp4 = false,
                            renderProgress = 1f,
                            renderStatusText = "",
                            renderedMp4Path = outFile.absolutePath,
                            renderedMp4SizeBytes = outFile.length(),
                            toastMessage = "AMV MP4 selesai dibuat dari potongan HLS!"
                        )
                    }
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    Log.e(TAG, "Render MP4 from HLS cuts failed", err)
                    _uiState.update {
                        it.copy(
                            isRenderingMp4 = false,
                            renderStatusText = "",
                            errorMessage = err.localizedMessage
                                ?: "Gagal merakit potongan HLS menjadi file MP4."
                        )
                    }
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        isDownloadingHls = false,
                        isRenderingMp4 = false,
                        hlsStatusText = "",
                        renderStatusText = "",
                        hlsProgress = 0f,
                        renderProgress = 0f,
                        toastMessage = "Proses unduh & render HLS dibatalkan."
                    )
                }
            } finally {
                withContext(Dispatchers.IO) {
                    runCatching { File(baseDir, "hls_segs").deleteRecursively() }
                    runCatching { File(baseDir, "clips").deleteRecursively() }
                }
                hlsRenderJob = null
            }
        }
        hlsRenderJob = job
    }

    fun cancelHlsRender() {
        hlsRenderJob?.cancel()
    }

    fun saveMp4ToUri(destUri: Uri) {
        val path = _uiState.value.renderedMp4Path ?: run {
            _uiState.update { it.copy(toastMessage = "Belum ada file MP4 yang siap disimpan.") }
            return
        }
        val sourceFile = File(path)
        if (!sourceFile.exists()) {
            _uiState.update { it.copy(toastMessage = "File MP4 sementara tidak ditemukan.") }
            return
        }

        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val out = appContext.contentResolver.openOutputStream(destUri)
                        ?: throw IllegalStateException("Tidak dapat membuka lokasi penyimpanan.")
                    out.use { output ->
                        sourceFile.inputStream().use { input ->
                            input.copyTo(output, bufferSize = 64 * 1024)
                        }
                    }
                }
            }
            result.onSuccess {
                _uiState.update { it.copy(toastMessage = "File AMV MP4 berhasil disimpan!") }
            }.onFailure { err ->
                Log.e(TAG, "Save MP4 to URI failed", err)
                _uiState.update {
                    it.copy(errorMessage = err.localizedMessage ?: "Gagal menyimpan file MP4.")
                }
            }
        }
    }

    fun writeExportFile(fileName: String, content: String): File {
        val dir = File(appContext.cacheDir, "amv").apply { mkdirs() }
        return File(dir, fileName).apply { writeText(content) }
    }

    fun showToast(message: String) {
        _uiState.update { it.copy(toastMessage = message) }
    }

    fun consumeToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private fun buildDefaultEpisodes(anime: Anime): List<Episode> {
        val isMovie = anime.format.equals("MOVIE", ignoreCase = true)
        val total = if (isMovie) 1 else anime.inferReleasedEpisodeCount().coerceIn(1, 36)
        return (1..total).map { n ->
            Episode(
                number = n,
                title = if (isMovie) anime.displayTitle() else "Episode $n",
                thumbnail = anime.bannerImage.ifBlank { anime.poster }
            )
        }
    }
}
