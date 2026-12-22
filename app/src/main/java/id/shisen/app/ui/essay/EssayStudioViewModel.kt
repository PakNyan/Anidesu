package id.shisen.app.ui.essay

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import id.shisen.app.data.db.AnidesuRepository
import id.shisen.app.data.essay.EssayAiService
import id.shisen.app.data.essay.EssayMediaPipeline
import id.shisen.app.data.essay.EssayPackage
import id.shisen.app.data.essay.EssayRequestConfig
import id.shisen.app.data.essay.EssayYouTubeFormat
import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.Episode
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

/**
 * Penampung sementara konteks anime/episode saat membuka layar YouTube Essay Studio.
 */
object EssayStudioHolder {
    @Volatile
    private var pendingAnime: Anime? = null

    @Volatile
    private var pendingEpisodes: List<Episode> = emptyList()

    fun setSelection(anime: Anime?, episodes: List<Episode> = emptyList()) {
        pendingAnime = anime
        pendingEpisodes = episodes
    }

    fun consumeSelection(): Pair<Anime?, List<Episode>> {
        val out = pendingAnime to pendingEpisodes
        pendingAnime = null
        pendingEpisodes = emptyList()
        return out
    }
}

enum class EssayStudioTab(val label: String, val testTag: String) {
    INPUT("01 INPUT", "essay_tab_input"),
    SCRIPT("02 NASKAH", "essay_tab_script"),
    TIMELINE("03 TIMELINE", "essay_tab_timeline"),
    PACKAGING("04 PACK", "essay_tab_packaging")
}

data class EssayStudioUiState(
    val activeTab: EssayStudioTab = EssayStudioTab.INPUT,
    val libraryAnimes: List<Anime> = emptyList(),
    val selectedAnime: Anime? = null,
    val availableEpisodes: List<Episode> = emptyList(),
    val selectedEpisodeNumbers: Set<Int> = emptySet(),
    val title: String = "",
    val episodeOrArc: String = "",
    val isDetectingHls: Boolean = false,
    val detectedServerSummary: String = "",
    val detectedOpEdSummary: String = "",
    val copyrightAudioRanges: String = "",
    val watermarkCropRule: String = "verify_clean_or_crop=iw*0.92:ih*0.92:0:0",
    val targetDurationSec: Int = 3600,
    val voiceProfile: String = "calm analytical dynamic narrator",
    val youtubeFormat: EssayYouTubeFormat = EssayYouTubeFormat.LONG_FORM_16X9,
    val thumbnailStyle: String = "dark editorial high-contrast, woodcut accents, split data-hook",
    val synopsisHint: String = "",
    val episodeTitlesHint: String = "",
    val isGenerating: Boolean = false,
    val streamedChars: Int = 0,
    val errorMessage: String? = null,
    val resultPackage: EssayPackage? = null,
    // Produksi Voice Over (TTS)
    val isGeneratingVo: Boolean = false,
    val voStatusText: String = "",
    val voWavFile: File? = null,
    val voDurationMs: Long = 0L,
    // Ekstraksi Gambar & Micro-clip HLS
    val isExtractingMedia: Boolean = false,
    val mediaProgress: Float = 0f,
    val mediaStatusText: String = "",
    val extractedStills: List<File> = emptyList(),
    val extractedClips: List<File> = emptyList(),
    // Pembuatan Thumbnail AI (Firebase AI Logic)
    val isGeneratingThumbnail: Boolean = false,
    val generatedThumbnail: Bitmap? = null,
    val thumbnailError: String? = null,
    // Perakitan Video Final MP4 (Media3)
    val isRenderingVideo: Boolean = false,
    val renderProgress: Float = 0f,
    val renderStatusText: String = "",
    val finalMp4File: File? = null
)

class EssayStudioViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val repository = AnidesuRepository.getInstance(appContext)
    private val aiService = EssayAiService()
    private val prettyJson = Json {
        prettyPrint = true
        encodeDefaults = true
    }

    private val _uiState = MutableStateFlow(EssayStudioUiState())
    val uiState: StateFlow<EssayStudioUiState> = _uiState.asStateFlow()

    private var generateJob: Job? = null
    private var detectJob: Job? = null
    private var voJob: Job? = null
    private var mediaJob: Job? = null
    private var thumbJob: Job? = null
    private var renderJob: Job? = null

    init {
        val (anime, episodes) = EssayStudioHolder.consumeSelection()
        if (anime != null) {
            applySelectedAnime(anime, episodes)
        }
        loadLibraryAnimes()
    }

    private fun loadLibraryAnimes() {
        viewModelScope.launch {
            runCatching {
                val combined = (repository.getHistorySnapshot() + repository.getBookmarksSnapshot())
                    .distinctBy { it.slug }
                    .take(24)
                _uiState.update { it.copy(libraryAnimes = combined) }
            }
        }
    }

    private fun applySelectedAnime(anime: Anime, preloadedEpisodes: List<Episode> = emptyList()) {
        val eps = preloadedEpisodes.ifEmpty { buildDefaultEpisodes(anime) }
        val chosen = if (anime.format.equals("MOVIE", true)) {
            eps.take(1).map { it.number }.toSet()
        } else {
            eps.take(3).map { it.number }.toSet()
        }
        val selectedEps = eps.filter { it.number in chosen }.sortedBy { it.number }
        _uiState.update {
            it.copy(
                selectedAnime = anime,
                availableEpisodes = eps,
                selectedEpisodeNumbers = chosen,
                title = anime.displayTitle(),
                episodeOrArc = buildArcLabel(anime, selectedEps),
                synopsisHint = anime.synopsis.take(400),
                episodeTitlesHint = buildEpisodeTitlesHint(selectedEps),
                detectedServerSummary = "",
                detectedOpEdSummary = "",
                extractedStills = emptyList(),
                extractedClips = emptyList(),
                finalMp4File = null,
                errorMessage = null
            )
        }
    }

    fun selectAnime(anime: Anime) {
        applySelectedAnime(anime)
        detectHlsAndOpEd()
    }

    fun clearSelectedAnime() {
        detectJob?.cancel()
        _uiState.update {
            it.copy(
                selectedAnime = null,
                availableEpisodes = emptyList(),
                selectedEpisodeNumbers = emptySet(),
                detectedServerSummary = "",
                detectedOpEdSummary = ""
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
            val selectedEps = cur.availableEpisodes.filter { it.number in next }.sortedBy { it.number }
            cur.copy(
                selectedEpisodeNumbers = next,
                episodeOrArc = cur.selectedAnime?.let { buildArcLabel(it, selectedEps) } ?: cur.episodeOrArc,
                episodeTitlesHint = buildEpisodeTitlesHint(selectedEps),
                detectedServerSummary = "",
                detectedOpEdSummary = ""
            )
        }
    }

    fun selectFirstBatchEpisodes() {
        _uiState.update { cur ->
            val next = cur.availableEpisodes.take(6).map { it.number }.toSet()
            val selectedEps = cur.availableEpisodes.filter { it.number in next }.sortedBy { it.number }
            cur.copy(
                selectedEpisodeNumbers = next,
                episodeOrArc = cur.selectedAnime?.let { buildArcLabel(it, selectedEps) } ?: cur.episodeOrArc,
                episodeTitlesHint = buildEpisodeTitlesHint(selectedEps),
                detectedServerSummary = "",
                detectedOpEdSummary = ""
            )
        }
    }

    fun selectAllEpisodes() {
        _uiState.update { cur ->
            val next = cur.availableEpisodes.map { it.number }.toSet()
            val selectedEps = cur.availableEpisodes.sortedBy { it.number }
            cur.copy(
                selectedEpisodeNumbers = next,
                episodeOrArc = cur.selectedAnime?.let { buildArcLabel(it, selectedEps) } ?: cur.episodeOrArc,
                episodeTitlesHint = buildEpisodeTitlesHint(selectedEps),
                detectedServerSummary = "",
                detectedOpEdSummary = ""
            )
        }
    }

    fun selectTab(tab: EssayStudioTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun updateTitle(v: String) = _uiState.update { it.copy(title = v, errorMessage = null) }
    fun updateEpisodeOrArc(v: String) = _uiState.update { it.copy(episodeOrArc = v, errorMessage = null) }
    fun updateCopyrightAudioRanges(v: String) = _uiState.update { it.copy(copyrightAudioRanges = v) }
    fun updateWatermarkCropRule(v: String) = _uiState.update { it.copy(watermarkCropRule = v) }
    fun updateVoiceProfile(v: String) = _uiState.update { it.copy(voiceProfile = v) }
    fun updateThumbnailStyle(v: String) = _uiState.update { it.copy(thumbnailStyle = v) }

    fun updateFormat(format: EssayYouTubeFormat) {
        _uiState.update {
            val suggestedDuration = if (format == EssayYouTubeFormat.SHORTS_9X16 && it.targetDurationSec > 180) {
                60
            } else if (format == EssayYouTubeFormat.LONG_FORM_16X9 && it.targetDurationSec < 3600) {
                3600
            } else {
                it.targetDurationSec
            }
            it.copy(youtubeFormat = format, targetDurationSec = suggestedDuration)
        }
    }

    fun updateTargetDuration(sec: Int) {
        _uiState.update { it.copy(targetDurationSec = sec.coerceIn(30, 7200)) }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun detectHlsAndOpEd() {
        val state = _uiState.value
        val anime = state.selectedAnime ?: return
        val selectedEps = state.availableEpisodes.filter { it.number in state.selectedEpisodeNumbers }.sortedBy { it.number }
        if (selectedEps.isEmpty()) return

        detectJob?.cancel()
        detectJob = viewModelScope.launch {
            _uiState.update { it.copy(isDetectingHls = true, errorMessage = null) }
            EssayMediaPipeline.detectHlsAndOpEd(anime, selectedEps)
                .onSuccess { res ->
                    _uiState.update {
                        it.copy(
                            isDetectingHls = false,
                            detectedServerSummary = res.serverSummary,
                            detectedOpEdSummary = res.opEdSummary
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isDetectingHls = false,
                            detectedServerSummary = "Server HLS belum terhubung (${err.message ?: "coba ulangi"})"
                        )
                    }
                }
        }
    }

    fun generatePackage() {
        val state = _uiState.value
        if (state.title.isBlank() || state.episodeOrArc.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Pilih anime atau isi Judul Anime dan Episode / Arc terlebih dahulu.") }
            return
        }
        generateJob?.cancel()
        generateJob = viewModelScope.launch {
            _uiState.update { it.copy(isGenerating = true, streamedChars = 0, errorMessage = null) }

            var serverInfo = state.detectedServerSummary
            var opEdInfo = state.detectedOpEdSummary
            val anime = state.selectedAnime
            val selectedEps = state.availableEpisodes.filter { it.number in state.selectedEpisodeNumbers }.sortedBy { it.number }
            if (anime != null && selectedEps.isNotEmpty() && opEdInfo.isBlank()) {
                EssayMediaPipeline.detectHlsAndOpEd(anime, selectedEps).onSuccess { det ->
                    serverInfo = det.serverSummary
                    opEdInfo = det.opEdSummary
                    _uiState.update {
                        it.copy(
                            detectedServerSummary = det.serverSummary,
                            detectedOpEdSummary = det.opEdSummary
                        )
                    }
                }
            }

            val config = EssayRequestConfig(
                title = state.title.trim(),
                episodeOrArc = state.episodeOrArc.trim(),
                hlsManifestUrl = serverInfo.ifBlank { "auto_selected_hls_server" },
                opEdRanges = opEdInfo.ifBlank { "auto_detected_aniskip_excluded" },
                copyrightAudioRanges = state.copyrightAudioRanges.trim(),
                watermarkCropRule = state.watermarkCropRule.trim(),
                targetDurationSec = state.targetDurationSec,
                voiceProfile = state.voiceProfile.trim(),
                youtubeFormat = state.youtubeFormat,
                thumbnailStyle = state.thumbnailStyle.trim(),
                synopsisHint = state.synopsisHint,
                episodeTitlesHint = state.episodeTitlesHint
            )
            try {
                val res = aiService.generateEssayPackage(config) { chars ->
                    _uiState.update { it.copy(streamedChars = chars) }
                }
                res.onSuccess { pkg ->
                    _uiState.update {
                        it.copy(
                            isGenerating = false,
                            resultPackage = pkg,
                            activeTab = EssayStudioTab.SCRIPT,
                            voWavFile = null,
                            voDurationMs = 0L,
                            finalMp4File = null,
                            errorMessage = null
                        )
                    }
                }.onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isGenerating = false,
                            errorMessage = err.message ?: "Gagal menyusun paket esai AI."
                        )
                    }
                }
            } catch (e: CancellationException) {
                _uiState.update { it.copy(isGenerating = false) }
                throw e
            }
        }
    }

    fun generateVoiceover(onToast: (String) -> Unit) {
        val plain = _uiState.value.resultPackage?.voiceoverPlain.orEmpty()
        if (plain.isBlank()) {
            onToast("Naskah Voice Over belum tersedia.")
            return
        }
        voJob?.cancel()
        voJob = viewModelScope.launch {
            _uiState.update { it.copy(isGeneratingVo = true, voStatusText = "Menyiapkan TTS Bahasa Inggris...", errorMessage = null) }
            EssayMediaPipeline.synthesizeVoiceoverWav(
                context = appContext,
                plainEnglishText = plain,
                onProgress = { msg -> _uiState.update { it.copy(voStatusText = msg) } }
            ).onSuccess { vo ->
                _uiState.update {
                    it.copy(
                        isGeneratingVo = false,
                        voStatusText = "Siap (${EssayMediaPipeline.formatMmSs(vo.durationMs / 1000.0)})",
                        voWavFile = vo.wavFile,
                        voDurationMs = vo.durationMs,
                        finalMp4File = null
                    )
                }
                onToast("Voice Over berhasil dibuat!")
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isGeneratingVo = false,
                        voStatusText = "",
                        errorMessage = err.message ?: "Gagal membuat Voice Over TTS."
                    )
                }
            }
        }
    }

    fun extractAnimeMedia(onToast: (String) -> Unit) {
        val state = _uiState.value
        val anime = state.selectedAnime
        if (anime == null) {
            onToast("Pilih anime di tab 01 INPUT terlebih dahulu.")
            return
        }
        val selectedEps = state.availableEpisodes.filter { it.number in state.selectedEpisodeNumbers }.sortedBy { it.number }
        if (selectedEps.isEmpty()) {
            onToast("Pilih minimal 1 episode terlebih dahulu.")
            return
        }
        mediaJob?.cancel()
        mediaJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isExtractingMedia = true,
                    mediaProgress = 0.05f,
                    mediaStatusText = "Menghubungkan ke server HLS otomatis...",
                    errorMessage = null
                )
            }
            EssayMediaPipeline.extractEssayMedia(
                context = appContext,
                anime = anime,
                selectedEpisodes = selectedEps,
                onProgress = { msg, frac ->
                    _uiState.update { it.copy(mediaStatusText = msg, mediaProgress = frac) }
                }
            ).onSuccess { res ->
                _uiState.update {
                    it.copy(
                        isExtractingMedia = false,
                        mediaProgress = 1f,
                        mediaStatusText = "${res.stillFiles.size} gambar & ${res.microClipFiles.size} klip siap",
                        extractedStills = res.stillFiles,
                        extractedClips = res.microClipFiles,
                        detectedServerSummary = res.serverSummary.ifBlank { it.detectedServerSummary },
                        detectedOpEdSummary = res.opEdSummary.ifBlank { it.detectedOpEdSummary },
                        finalMp4File = null
                    )
                }
                onToast("Gambar & klip anime bersih berhasil diambil!")
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isExtractingMedia = false,
                        mediaProgress = 0f,
                        mediaStatusText = "",
                        errorMessage = err.message ?: "Gagal mengambil media dari HLS."
                    )
                }
            }
        }
    }

    fun generateAiThumbnail(onToast: (String) -> Unit) {
        val state = _uiState.value
        val pkg = state.resultPackage ?: run {
            onToast("Susun paket esai terlebih dahulu.")
            return
        }
        val concept = pkg.thumbnails.firstOrNull()
        val prompt = concept?.promptTextToImage?.takeIf { it.isNotBlank() }
            ?: "High-contrast dark editorial YouTube video essay thumbnail inspired by ${pkg.title}, ${state.thumbnailStyle}, bold minimal typography '${concept?.overlayText.orEmpty().ifBlank { "HIDDEN TRUTH" }}', no clutter"
        val negPrompt = concept?.negativePrompt.orEmpty()
            .ifBlank { "watermark, extra limbs, blurry text, garbled letters, anime logo" }

        thumbJob?.cancel()
        thumbJob = viewModelScope.launch {
            _uiState.update { it.copy(isGeneratingThumbnail = true, thumbnailError = null) }
            EssayMediaPipeline.generateThumbnailBitmap(
                prompt = prompt,
                negativePrompt = negPrompt,
                format = state.youtubeFormat
            ).onSuccess { bmp ->
                _uiState.update {
                    it.copy(
                        isGeneratingThumbnail = false,
                        generatedThumbnail = bmp,
                        thumbnailError = null
                    )
                }
                onToast("Thumbnail AI berhasil dibuat!")
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isGeneratingThumbnail = false,
                        thumbnailError = err.message ?: "Gagal membuat thumbnail AI."
                    )
                }
            }
        }
    }

    fun renderFinalVideo(onToast: (String) -> Unit) {
        val state = _uiState.value
        val voFile = state.voWavFile
        if (voFile == null || state.voDurationMs <= 0L) {
            onToast("Buat Voice Over terlebih dahulu.")
            return
        }
        if (state.extractedStills.isEmpty() && state.extractedClips.isEmpty()) {
            onToast("Ambil gambar & klip dari anime terlebih dahulu.")
            return
        }
        renderJob?.cancel()
        renderJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isRenderingVideo = true,
                    renderProgress = 0.05f,
                    renderStatusText = "Memulai proses editing & penggabungan...",
                    finalMp4File = null,
                    errorMessage = null
                )
            }
            try {
                EssayMediaPipeline.assembleEssayMp4(
                    context = appContext,
                    voWavFile = voFile,
                    voDurationMs = state.voDurationMs,
                    stillFiles = state.extractedStills,
                    microClipFiles = state.extractedClips,
                    format = state.youtubeFormat,
                    onProgress = { frac, txt ->
                        _uiState.update { it.copy(renderProgress = frac, renderStatusText = txt) }
                    }
                ).onSuccess { mp4 ->
                    _uiState.update {
                        it.copy(
                            isRenderingVideo = false,
                            renderProgress = 1f,
                            renderStatusText = "Selesai! Video MP4 siap diupload (${mp4.length() / (1024 * 1024)} MB)",
                            finalMp4File = mp4
                        )
                    }
                    onToast("Video MP4 esai berhasil digabungkan!")
                }.onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isRenderingVideo = false,
                            renderProgress = 0f,
                            renderStatusText = "",
                            errorMessage = err.message ?: "Gagal merakit video MP4."
                        )
                    }
                }
            } catch (e: CancellationException) {
                _uiState.update {
                    it.copy(isRenderingVideo = false, renderProgress = 0f, renderStatusText = "Dibatalkan.")
                }
                throw e
            }
        }
    }

    fun cancelRender() {
        renderJob?.cancel()
    }

    fun saveThumbnailPngToUri(uri: Uri, onResult: (String) -> Unit) {
        val bmp = _uiState.value.generatedThumbnail ?: return
        viewModelScope.launch {
            val msg = withContext(Dispatchers.IO) {
                runCatching {
                    appContext.contentResolver.openOutputStream(uri)?.use { out ->
                        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                    } ?: error("Tidak dapat membuka lokasi simpan.")
                    "Thumbnail AI PNG berhasil disimpan."
                }.getOrElse { "Gagal simpan thumbnail: ${it.message}" }
            }
            onResult(msg)
        }
    }

    fun saveMp4ToUri(uri: Uri, onResult: (String) -> Unit) {
        val mp4 = _uiState.value.finalMp4File ?: return
        viewModelScope.launch {
            val msg = withContext(Dispatchers.IO) {
                runCatching {
                    appContext.contentResolver.openOutputStream(uri)?.use { out ->
                        mp4.inputStream().use { inp -> inp.copyTo(out) }
                    } ?: error("Tidak dapat membuka lokasi simpan.")
                    "Video esai MP4 berhasil disimpan!"
                }.getOrElse { "Gagal simpan video MP4: ${it.message}" }
            }
            onResult(msg)
        }
    }

    fun exportJsonToUri(uri: Uri, onResult: (String) -> Unit) {
        val pkg = _uiState.value.resultPackage ?: return
        viewModelScope.launch {
            val message = withContext(Dispatchers.IO) {
                runCatching {
                    val json = prettyJson.encodeToString(pkg)
                    appContext.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                    } ?: error("Tidak dapat membuka berkas tujuan.")
                    "Paket JSON esai berhasil diekspor."
                }.getOrElse { "Gagal ekspor JSON: ${it.message}" }
            }
            onResult(message)
        }
    }

    fun exportScriptToUri(uri: Uri, onResult: (String) -> Unit) {
        val pkg = _uiState.value.resultPackage ?: return
        viewModelScope.launch {
            val message = withContext(Dispatchers.IO) {
                runCatching {
                    val text = buildString {
                        appendLine("${pkg.title} — ${pkg.episodeOrArc}")
                        appendLine("Format: ${pkg.youtubeFormat} | Audio: ${pkg.audioPolicy}")
                        appendLine()
                        appendLine("=== VOICEOVER (WITH PROSODY TAGS) ===")
                        appendLine(pkg.voiceoverTagged)
                        appendLine()
                        appendLine("=== VOICEOVER (PLAIN TTS TRACK) ===")
                        appendLine(pkg.voiceoverPlain)
                        appendLine()
                        appendLine("=== PRONUNCIATION NOTES ===")
                        appendLine(pkg.pronunciationNotes)
                        appendLine()
                        appendLine("=== CHAPTERS ===")
                        appendLine(pkg.chapters)
                        appendLine()
                        appendLine("=== FFMPEG MASTER COMMAND ===")
                        appendLine(pkg.ffmpegMasterCmd)
                    }
                    appContext.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(text.toByteArray(Charsets.UTF_8))
                    } ?: error("Tidak dapat membuka berkas tujuan.")
                    "Naskah & chapters berhasil diekspor."
                }.getOrElse { "Gagal ekspor naskah: ${it.message}" }
            }
            onResult(message)
        }
    }

    private fun buildDefaultEpisodes(anime: Anime): List<Episode> {
        val isMovie = anime.format.equals("MOVIE", true)
        val total = if (isMovie) 1 else anime.inferReleasedEpisodeCount().coerceIn(1, 36)
        return (1..total).map { n ->
            Episode(
                number = n,
                title = if (isMovie) anime.displayTitle() else "Episode $n",
                thumbnail = anime.bannerImage.ifBlank { anime.poster }
            )
        }
    }

    private fun buildArcLabel(anime: Anime, eps: List<Episode>): String = when {
        anime.format.equals("MOVIE", true) -> "Full Movie"
        eps.size >= 2 -> "Episodes ${eps.first().number}-${eps.last().number}"
        eps.size == 1 -> "Episode ${eps.first().number}"
        else -> "Arc 1"
    }

    private fun buildEpisodeTitlesHint(eps: List<Episode>): String =
        eps.take(12).joinToString("; ") { ep ->
            "Ep ${ep.number}: ${ep.title.ifBlank { "Episode ${ep.number}" }}"
        }

    override fun onCleared() {
        generateJob?.cancel()
        detectJob?.cancel()
        voJob?.cancel()
        mediaJob?.cancel()
        thumbJob?.cancel()
        renderJob?.cancel()
        super.onCleared()
    }
}
