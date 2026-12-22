package id.shisen.app.data.subtitle

import android.content.Context
import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.SubtitleCue
import id.shisen.app.data.model.SubtitleTrack
import id.shisen.app.data.network.HttpClientProvider
import okhttp3.Request
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/**
 * Orkestrator subtitle Anidesu dengan kontrak Smart Merge ID:
 * - loadFromTracks() SELALU mengambil jalur Indonesia (Official ID atau Smart Merge Fansub/GTX+/AI)
 * - Opsi non-ID wajib memakai loadRawTrack() dengan setMode eksplisit agar state tidak bocor
 * - Premature English display DILARANG selama proses terjemahan berlangsung
 */
class SubtitleManager(private val context: Context) {
    interface Listener {
        fun onSubtitleStatusChanged(statusText: String?, isLoading: Boolean)
        fun onCuesReady(cues: List<SubtitleCue>, modeLabel: String)
        fun onError(message: String)
    }

    private val aiService = AiSubtitleService()
    private val loadSeq = AtomicInteger(0)

    @Volatile
    var currentCues: List<SubtitleCue> = emptyList()
        private set

    @Volatile
    var lastEnglishCues: List<SubtitleCue> = emptyList()
        private set

    @Volatile
    var currentOffsetMs: Long = 0L

    @Volatile
    var currentSpeedRatio: Double = 1.0

    @Volatile
    var currentLanguage: String = "id"
        private set

    @Volatile
    var currentEngine: String = "smart_merge"
        private set

    @Volatile
    var isSyncingOrTranslating: Boolean = false
        private set

    var listener: Listener? = null
    var onBeforeModeChange: (() -> Unit)? = null

    fun setMode(lang: String, engine: String) {
        currentLanguage = lang
        currentEngine = engine
    }

    fun prepareForAudioAiMode(engineId: String, modeLabel: String) {
        loadSeq.incrementAndGet()
        setMode("id", engineId)
        currentCues = emptyList()
        isSyncingOrTranslating = false
        listener?.onCuesReady(emptyList(), modeLabel)
    }

    @Synchronized
    fun mergeGeneratedCues(newCues: List<SubtitleCue>, modeLabel: String) {
        if (newCues.isEmpty()) return
        val combined = ArrayList<SubtitleCue>(currentCues.size + newCues.size)
        for (existing in currentCues) {
            val overlapsNew = newCues.any { n ->
                absOverlap(existing.startMs, existing.endMs, n.startMs, n.endMs) > 250L
            }
            if (!overlapsNew) combined.add(existing)
        }
        combined.addAll(newCues)
        combined.sortBy { it.startMs }
        currentCues = combined
        isSyncingOrTranslating = false
        listener?.onCuesReady(combined, modeLabel)
    }

    private fun absOverlap(aStart: Long, aEnd: Long, bStart: Long, bEnd: Long): Long =
        (minOf(aEnd, bEnd) - maxOf(aStart, bStart)).coerceAtLeast(0L)

    fun resetEpisodeState() {
        onBeforeModeChange?.invoke()
        loadSeq.incrementAndGet()
        currentCues = emptyList()
        lastEnglishCues = emptyList()
        currentOffsetMs = 0L
        currentSpeedRatio = 1.0
        isSyncingOrTranslating = false
        listener?.onSubtitleStatusChanged(null, false)
    }

    fun getCurrentSubtitleText(positionMs: Long): String {
        val list = currentCues
        if (list.isEmpty()) return ""
        val adjusted = ((positionMs * currentSpeedRatio).toLong() - currentOffsetMs).coerceAtLeast(0L)
        val activeLines = ArrayList<String>(2)
        for (c in list) {
            if (adjusted in c.startMs..c.endMs) {
                val t = c.text.trim()
                if (t.isNotEmpty() && !activeLines.contains(t)) {
                    activeLines.add(t)
                }
            }
        }
        return activeLines.joinToString("\n")
    }

    fun loadLocalFile(file: File, lang: String = "id", engine: String = "offline") {
        val seq = loadSeq.incrementAndGet()
        setMode(lang, engine)
        isSyncingOrTranslating = true
        listener?.onSubtitleStatusChanged("Memuat subtitle...", true)
        Thread {
            runCatching {
                val cues = SubtitleParser.parse(file.readText(StandardCharsets.UTF_8))
                if (seq == loadSeq.get()) {
                    currentCues = cues
                    isSyncingOrTranslating = false
                    listener?.onSubtitleStatusChanged(null, false)
                    listener?.onCuesReady(cues, "Offline")
                }
            }.onFailure {
                if (seq == loadSeq.get()) {
                    isSyncingOrTranslating = false
                    listener?.onSubtitleStatusChanged(null, false)
                    listener?.onError("Gagal membaca subtitle lokal")
                }
            }
        }.start()
    }

    fun loadRawCues(cues: List<SubtitleCue>, lang: String, engine: String, label: String) {
        onBeforeModeChange?.invoke()
        loadSeq.incrementAndGet()
        setMode(lang, engine)
        currentCues = cues
        isSyncingOrTranslating = false
        listener?.onSubtitleStatusChanged(null, false)
        listener?.onCuesReady(cues, label)
    }

    fun loadRawTrack(track: SubtitleTrack, lang: String, engine: String) {
        onBeforeModeChange?.invoke()
        val seq = loadSeq.incrementAndGet()
        setMode(lang, engine)
        val isLocalUrl = track.url.contains("localhost", true) || track.url.contains("127.0.0.1")
        if (!isLocalUrl && !HttpClientProvider.isNetworkAvailable(context)) {
            isSyncingOrTranslating = false
            currentCues = emptyList()
            listener?.onSubtitleStatusChanged(null, false)
            listener?.onError("Tidak ada koneksi internet")
            return
        }
        isSyncingOrTranslating = true
        currentCues = emptyList()
        listener?.onSubtitleStatusChanged("Mengunduh subtitle...", true)

        Thread {
            try {
                val cues = fetchTrackCues(track.url)
                if (seq != loadSeq.get()) return@Thread
                if (lang.equals("en", ignoreCase = true) || track.isEnglish()) {
                    lastEnglishCues = cues
                }
                currentCues = cues
                isSyncingOrTranslating = false
                listener?.onSubtitleStatusChanged(null, false)
                listener?.onCuesReady(cues, track.label.ifBlank { lang.uppercase(Locale.US) })
            } catch (e: Exception) {
                if (seq == loadSeq.get()) {
                    isSyncingOrTranslating = false
                    listener?.onSubtitleStatusChanged(null, false)
                    listener?.onError(e.message ?: "Gagal memuat track subtitle")
                }
            }
        }.start()
    }

    /**
     * Invarian: SELALU jalur Smart Merge Subtitle Indonesia!
     */
    fun loadFromTracks(
        tracks: List<SubtitleTrack>,
        anime: Anime,
        epNumber: Int,
        defaultSubLang: String = "id"
    ) {
        onBeforeModeChange?.invoke()
        if (defaultSubLang == "off") {
            loadSeq.incrementAndGet()
            setMode("off", "none")
            currentCues = emptyList()
            isSyncingOrTranslating = false
            listener?.onSubtitleStatusChanged(null, false)
            listener?.onCuesReady(emptyList(), "Off")
            return
        }

        if (defaultSubLang == "en") {
            SubtitleTrack.findEnglishTrack(tracks)?.let { en ->
                loadRawTrack(en, "en", "builtin_en")
                return
            }
        }

        if (defaultSubLang == "ja") {
            val seq = loadSeq.incrementAndGet()
            setMode("ja", "kitsunekko")
            isSyncingOrTranslating = true
            currentCues = emptyList()
            listener?.onSubtitleStatusChanged("Mencari subtitle Jepang...", true)
            KitsunekkoClient.searchAsync(anime.displayTitle(), epNumber, object : KitsunekkoClient.SearchCallback {
                override fun onSuccess(results: List<KitsunekkoClient.JapaneseSubResult>) {
                    if (seq != loadSeq.get()) return
                    val first = results.firstOrNull()
                    if (first == null) {
                        SubtitleTrack.findEnglishTrack(tracks)?.let { loadRawTrack(it, "en", "builtin_en") }
                        return
                    }
                    KitsunekkoClient.downloadAndParseAsync(first.downloadUrl, object : KitsunekkoClient.DownloadCallback {
                        override fun onSuccess(cues: List<SubtitleCue>) {
                            if (seq != loadSeq.get()) return
                            currentCues = cues
                            isSyncingOrTranslating = false
                            listener?.onSubtitleStatusChanged(null, false)
                            listener?.onCuesReady(cues, "日本語")
                        }

                        override fun onError(error: String) {
                            if (seq == loadSeq.get()) {
                                isSyncingOrTranslating = false
                                listener?.onSubtitleStatusChanged(null, false)
                                listener?.onError(error)
                            }
                        }
                    })
                }

                override fun onError(error: String) {
                    if (seq == loadSeq.get()) {
                        isSyncingOrTranslating = false
                        listener?.onSubtitleStatusChanged(null, false)
                        listener?.onError(error)
                    }
                }
            })
            return
        }

        val officialId = SubtitleTrack.findFullIndonesianTrack(tracks)
        if (officialId != null) {
            loadRawTrack(officialId, "id", "official_id")
            return
        }

        val enTrack = SubtitleTrack.findEnglishTrack(tracks)
        loadFromEnglishSource(enTrack, anime, epNumber)
    }

    fun loadFromEnglishSource(
        enTrack: SubtitleTrack?,
        anime: Anime,
        epNumber: Int,
        forceAiRefresh: Boolean = false
    ) {
        onBeforeModeChange?.invoke()
        val seq = loadSeq.incrementAndGet()
        setMode("id", "smart_merge")
        isSyncingOrTranslating = true
        listener?.onSubtitleStatusChanged("Mencari subtitle Indonesia & fansub...", true)

        Thread {
            val parallelPool = java.util.concurrent.Executors.newFixedThreadPool(4)
            try {
                val isOnline = HttpClientProvider.isNetworkAvailable(context)
                val hasAiKey = AiSubtitleService.hasAiConfig(context)
                var baseEnCues = lastEnglishCues

                if (!isOnline && baseEnCues.isEmpty()) {
                    if (seq == loadSeq.get()) {
                        isSyncingOrTranslating = false
                        listener?.onSubtitleStatusChanged(null, false)
                        listener?.onError("Tidak ada koneksi internet")
                    }
                    return@Thread
                }

                val isMovie = anime.format.equals("MOVIE", true)
                val skipIdFansub = !isOnline || (forceAiRefresh && hasAiKey && (baseEnCues.isNotEmpty() || (enTrack != null && enTrack.url.isNotBlank())))

                // Jalankan pengunduhan track EN, AnimeTosho ID, dan OpenSubtitles ID secara paralel (tanpa menunggu berurutan)
                val enTrackFuture = if (isOnline && baseEnCues.isEmpty() && enTrack != null && enTrack.url.isNotBlank()) {
                    parallelPool.submit(java.util.concurrent.Callable {
                        runCatching { fetchTrackCues(enTrack.url) }.getOrElse { emptyList() }
                    })
                } else null

                val toshoIdFuture = if (!skipIdFansub) {
                    parallelPool.submit(java.util.concurrent.Callable {
                        fetchFirstValidExternalCues(
                            animeTitle = anime.displayTitle(),
                            epNumber = epNumber,
                            isMovie = isMovie,
                            langMode = "id",
                            preferOpenSubtitles = false,
                            seq = seq
                        )
                    })
                } else null

                val openSubIdFuture = if (!skipIdFansub) {
                    parallelPool.submit(java.util.concurrent.Callable {
                        fetchFirstValidExternalCues(
                            animeTitle = anime.displayTitle(),
                            epNumber = epNumber,
                            isMovie = isMovie,
                            langMode = "id",
                            preferOpenSubtitles = true,
                            seq = seq
                        )
                    })
                } else null

                if (enTrackFuture != null) {
                    baseEnCues = runCatching { enTrackFuture.get(4500, java.util.concurrent.TimeUnit.MILLISECONDS) }.getOrElse { emptyList() }
                    if (baseEnCues.isNotEmpty()) lastEnglishCues = baseEnCues
                }

                if (seq != loadSeq.get()) return@Thread

                if (!skipIdFansub) {
                    val toshoCues = runCatching { toshoIdFuture?.get(3500, java.util.concurrent.TimeUnit.MILLISECONDS) }.getOrNull()
                    if (seq != loadSeq.get()) return@Thread
                    if (!toshoCues.isNullOrEmpty()) {
                        val merged = mergeFansubWithGapsIfValid(baseEnCues, toshoCues)
                        if (merged != null) {
                            if (forceAiRefresh && hasAiKey) {
                                val resolvedEn = resolveEnglishCues(enTrack, anime, epNumber)
                                if (resolvedEn.isNotEmpty()) baseEnCues = resolvedEn
                            }
                            if (!(forceAiRefresh && hasAiKey && baseEnCues.isNotEmpty())) {
                                currentCues = merged
                                isSyncingOrTranslating = false
                                listener?.onSubtitleStatusChanged(null, false)
                                listener?.onCuesReady(merged, "SmartFansub & Lexicon ID")
                                return@Thread
                            }
                        }
                    }

                    val openCues = runCatching { openSubIdFuture?.get(2800, java.util.concurrent.TimeUnit.MILLISECONDS) }.getOrNull()
                    if (seq != loadSeq.get()) return@Thread
                    if (!openCues.isNullOrEmpty()) {
                        val normalized = SmartLexicon.automateOpenSubtitlesPronouns(openCues)
                        val merged = mergeFansubWithGapsIfValid(baseEnCues, normalized)
                        if (merged != null) {
                            if (forceAiRefresh && hasAiKey) {
                                val resolvedEn = resolveEnglishCues(enTrack, anime, epNumber)
                                if (resolvedEn.isNotEmpty()) baseEnCues = resolvedEn
                            }
                            if (!(forceAiRefresh && hasAiKey && baseEnCues.isNotEmpty())) {
                                currentCues = merged
                                isSyncingOrTranslating = false
                                listener?.onSubtitleStatusChanged(null, false)
                                listener?.onCuesReady(merged, "SmartFansub & Lexicon ID")
                                return@Thread
                            }
                        }
                    }
                }

                // 3. Fallback paralel: Cari English cues jika baseEnCues masih kosong agar terjemahan GTX+ / AI tetap berjalan
                if (baseEnCues.isEmpty()) {
                    baseEnCues = resolveEnglishCues(enTrack, anime, epNumber)
                }

                if (seq != loadSeq.get()) return@Thread

                if (baseEnCues.isEmpty()) {
                    isSyncingOrTranslating = false
                    listener?.onSubtitleStatusChanged(null, false)
                    listener?.onError("Subtitle tidak ditemukan")
                    return@Thread
                }

                val sourceId = "${anime.slug}_ep$epNumber"
                // Ekstraksi glosarium dijalankan di background sambil GTX+ langsung mulai menerjemahkan tanpa menunggu AI selesai dulu
                val glossaryFuture = if (hasAiKey) {
                    parallelPool.submit(java.util.concurrent.Callable {
                        aiService.extractProtectedGlossarySync(
                            context = context,
                            sourceIdentifier = sourceId,
                            animeTitle = anime.displayTitle(),
                            enCues = baseEnCues,
                            forceRefresh = forceAiRefresh,
                            isCancelled = { seq != loadSeq.get() }
                        )
                    })
                } else null

                if (seq != loadSeq.get()) return@Thread
                listener?.onSubtitleStatusChanged("Menerjemahkan subtitle (GTX+)...", true)

                GtxTranslator.translateAsync(
                    context = context,
                    sourceIdentifier = sourceId,
                    cues = baseEnCues,
                    protectedTerms = SmartLexicon.CORE_PROTECTED_TERMS.toList(),
                    sourceLang = "en",
                    forceRefresh = forceAiRefresh,
                    callback = object : GtxTranslator.TranslateCallback {
                        override fun onProgress(progress: Int, total: Int) {
                            if (seq == loadSeq.get()) {
                                listener?.onSubtitleStatusChanged("Menerjemahkan ID ($progress/$total)...", true)
                            }
                        }

                        override fun onPartialSuccess(partialCues: List<SubtitleCue>) {
                            if (seq == loadSeq.get()) {
                                currentCues = partialCues
                                listener?.onCuesReady(partialCues, "SmartFansub & Lexicon ID")
                            }
                        }

                        override fun onSuccess(translatedCues: List<SubtitleCue>) {
                            if (seq != loadSeq.get()) return
                            val sanitized = SmartLexicon.sanitizeCuesWithContext(translatedCues, "fansub", 3, 15.0)
                            currentCues = sanitized
                            if (!hasAiKey) {
                                isSyncingOrTranslating = false
                                listener?.onSubtitleStatusChanged(null, false)
                                listener?.onCuesReady(sanitized, "SmartFansub & Lexicon ID")
                                return
                            }
                            listener?.onCuesReady(sanitized, "SmartFansub & Lexicon ID")
                            listener?.onSubtitleStatusChanged("Menghaluskan dialog AI (TLC)...", true)
                            val episodeGlossary = runCatching {
                                glossaryFuture?.get(1200, java.util.concurrent.TimeUnit.MILLISECONDS)
                            }.getOrNull() ?: SmartLexicon.CORE_PROTECTED_TERMS.toList()
                            aiService.refineWithTlcAsync(
                                context = context,
                                sourceIdentifier = sourceId,
                                enCues = baseEnCues,
                                draftCues = sanitized,
                                episodeGlossary = episodeGlossary,
                                forceRefresh = forceAiRefresh,
                                isCancelled = { seq != loadSeq.get() },
                                callback = object : AiSubtitleService.TranslateCuesCallback {
                                    override fun onProgress(progress: Int, total: Int) {
                                        if (seq == loadSeq.get()) {
                                            listener?.onSubtitleStatusChanged("AI TLC ($progress/$total)...", true)
                                        }
                                    }

                                    override fun onPartialSuccess(partialCues: List<SubtitleCue>, refinedCount: Int) {
                                        if (seq == loadSeq.get() && refinedCount > 0) {
                                            currentCues = partialCues
                                            listener?.onCuesReady(partialCues, "AI Fansub ID")
                                        }
                                    }

                                    override fun onSuccess(cues: List<SubtitleCue>) {
                                        if (seq != loadSeq.get()) return
                                        currentCues = cues
                                        isSyncingOrTranslating = false
                                        listener?.onSubtitleStatusChanged(null, false)
                                        listener?.onCuesReady(cues, "AI Fansub ID")
                                    }

                                    override fun onError(error: String) {
                                        if (seq != loadSeq.get()) return
                                        isSyncingOrTranslating = false
                                        listener?.onSubtitleStatusChanged(null, false)
                                        listener?.onError("AI terkendala ($error), memakai terjemahan GTX+")
                                    }
                                }
                            )
                        }

                        override fun onError(error: String) {
                            if (seq == loadSeq.get()) {
                                isSyncingOrTranslating = false
                                listener?.onSubtitleStatusChanged(null, false)
                                listener?.onError(error)
                            }
                        }
                    }
                )
            } catch (e: Exception) {
                if (seq == loadSeq.get()) {
                    isSyncingOrTranslating = false
                    listener?.onSubtitleStatusChanged(null, false)
                    listener?.onError(e.message ?: "Gagal memuat subtitle")
                }
            } finally {
                parallelPool.shutdown()
            }
        }.start()
    }

    fun triggerAiOrDeepTranslate(
        enTrack: SubtitleTrack?,
        anime: Anime,
        epNumber: Int,
        forceRefresh: Boolean = true
    ) {
        onBeforeModeChange?.invoke()
        val seq = loadSeq.incrementAndGet()
        val hasAiKey = AiSubtitleService.hasAiConfig(context)
        setMode("id", if (hasAiKey) "ai_scene" else "deeptranslate")
        isSyncingOrTranslating = true
        listener?.onSubtitleStatusChanged(
            if (hasAiKey) "Menyiapkan terjemahan AI..." else "Menyiapkan DeepTranslate AI...",
            true
        )

        Thread {
            try {
                val enCues = resolveEnglishCues(enTrack, anime, epNumber)
                if (seq != loadSeq.get()) return@Thread
                if (enCues.isEmpty()) {
                    isSyncingOrTranslating = false
                    listener?.onSubtitleStatusChanged(null, false)
                    listener?.onError("Subtitle sumber bahasa Inggris tidak ditemukan")
                    return@Thread
                }

                val sourceId = "${anime.slug}_ep$epNumber"
                val deepSourceKey = enTrack?.url?.takeIf { it.isNotBlank() } ?: sourceId

                if (hasAiKey) {
                    listener?.onSubtitleStatusChanged("Menerjemahkan dengan AI (0/${enCues.size})...", true)
                    aiService.translateCuesAsync(
                        context = context,
                        sourceIdentifier = sourceId,
                        cues = enCues,
                        forceRefresh = forceRefresh,
                        isCancelled = { seq != loadSeq.get() },
                        callback = object : AiSubtitleService.TranslateCuesCallback {
                            override fun onProgress(progress: Int, total: Int) {
                                if (seq == loadSeq.get()) {
                                    listener?.onSubtitleStatusChanged("AI Scene ($progress/$total)...", true)
                                }
                            }

                            override fun onPartialSuccess(partialCues: List<SubtitleCue>, refinedCount: Int) {
                                if (seq == loadSeq.get() && partialCues.isNotEmpty()) {
                                    currentCues = partialCues
                                    listener?.onCuesReady(partialCues, "AI Scene ID")
                                }
                            }

                            override fun onSuccess(cues: List<SubtitleCue>) {
                                if (seq != loadSeq.get()) return
                                currentCues = cues
                                isSyncingOrTranslating = false
                                listener?.onSubtitleStatusChanged(null, false)
                                listener?.onCuesReady(cues, "AI Scene ID")
                            }

                            override fun onError(error: String) {
                                if (seq != loadSeq.get()) return
                                listener?.onError("AI terkendala ($error), beralih ke DeepTranslate...")
                                runDeepTranslate(seq, deepSourceKey, enCues, forceRefresh)
                            }
                        }
                    )
                } else {
                    runDeepTranslate(seq, deepSourceKey, enCues, forceRefresh)
                }
            } catch (e: Exception) {
                if (seq == loadSeq.get()) {
                    isSyncingOrTranslating = false
                    listener?.onSubtitleStatusChanged(null, false)
                    listener?.onError(e.message ?: "Gagal memulai terjemahan AI")
                }
            }
        }.start()
    }

    fun triggerDeepTranslate(
        sourceUrl: String,
        englishCues: List<SubtitleCue>,
        forceRefresh: Boolean = false
    ) {
        val seq = loadSeq.incrementAndGet()
        runDeepTranslate(seq, sourceUrl, englishCues, forceRefresh)
    }

    private fun runDeepTranslate(
        seq: Int,
        sourceUrl: String,
        englishCues: List<SubtitleCue>,
        forceRefresh: Boolean
    ) {
        setMode("id", "deeptranslate")
        isSyncingOrTranslating = true
        listener?.onSubtitleStatusChanged("DeepTranslate AI bekerja...", true)
        DeepTranslateClient.translateAsync(
            context = context,
            sourceUrl = sourceUrl,
            cues = englishCues,
            forceRefresh = forceRefresh,
            isCancelled = { seq != loadSeq.get() },
            callback = object : DeepTranslateClient.Callback {
                override fun onProgress(progress: Int, total: Int) {
                    if (seq == loadSeq.get()) {
                        listener?.onSubtitleStatusChanged("DeepTranslate ($progress/$total)...", true)
                    }
                }

                override fun onPartialSuccess(partialCues: List<SubtitleCue>) {
                    if (seq == loadSeq.get() && partialCues.isNotEmpty()) {
                        currentCues = partialCues
                        listener?.onCuesReady(partialCues, "DeepTranslate AI ID")
                    }
                }

                override fun onSuccess(translatedCues: List<SubtitleCue>) {
                    if (seq != loadSeq.get()) return
                    currentCues = translatedCues
                    isSyncingOrTranslating = false
                    listener?.onSubtitleStatusChanged(null, false)
                    listener?.onCuesReady(translatedCues, "DeepTranslate AI ID")
                }

                override fun onError(error: String) {
                    if (seq != loadSeq.get()) return
                    isSyncingOrTranslating = false
                    listener?.onSubtitleStatusChanged(null, false)
                    listener?.onError(error)
                }
            }
        )
    }

    private fun fetchFirstValidExternalCues(
        animeTitle: String,
        epNumber: Int,
        isMovie: Boolean,
        langMode: String,
        preferOpenSubtitles: Boolean,
        seq: Int
    ): List<SubtitleCue>? {
        val urls: List<String> = if (preferOpenSubtitles) {
            runCatching {
                OpenSubtitlesClient.searchSync(animeTitle, epNumber, isMovie, langMode)
            }.getOrElse { emptyList() }.take(2).map { it.downloadUrl }
        } else {
            runCatching {
                AnimeToshoClient.searchSync(animeTitle, epNumber, isMovie, langMode)
            }.getOrElse { emptyList() }.take(2).map { it.downloadUrl }
        }
        for (dlUrl in urls) {
            if (seq != loadSeq.get()) return null
            var loaded: List<SubtitleCue>? = null
            val latch = java.util.concurrent.CountDownLatch(1)
            if (preferOpenSubtitles) {
                OpenSubtitlesClient.downloadAndParseAsync(dlUrl, object : OpenSubtitlesClient.DownloadCallback {
                    override fun onSuccess(cues: List<SubtitleCue>) { loaded = cues; latch.countDown() }
                    override fun onError(error: String) { latch.countDown() }
                })
            } else {
                AnimeToshoClient.downloadAndParseAsync(dlUrl, object : AnimeToshoClient.DownloadCallback {
                    override fun onSuccess(cues: List<SubtitleCue>) { loaded = cues; latch.countDown() }
                    override fun onError(error: String) { latch.countDown() }
                })
            }
            latch.await(3200, java.util.concurrent.TimeUnit.MILLISECONDS)
            if (!loaded.isNullOrEmpty()) return loaded
        }
        return null
    }

    private fun resolveEnglishCues(
        enTrack: SubtitleTrack?,
        anime: Anime,
        epNumber: Int
    ): List<SubtitleCue> {
        if (lastEnglishCues.isNotEmpty()) return lastEnglishCues
        if (enTrack != null && enTrack.url.isNotBlank()) {
            val direct = runCatching { fetchTrackCues(enTrack.url) }.getOrNull()
            if (!direct.isNullOrEmpty()) {
                lastEnglishCues = direct
                return direct
            }
        }
        if (currentLanguage.equals("en", ignoreCase = true) && currentCues.isNotEmpty()) {
            lastEnglishCues = currentCues
            return currentCues
        }
        if (!HttpClientProvider.isNetworkAvailable(context)) {
            return emptyList()
        }
        val isMovie = anime.format.equals("MOVIE", true)
        val seqNow = loadSeq.get()
        val enPool = java.util.concurrent.Executors.newFixedThreadPool(2)
        return try {
            val ecs = java.util.concurrent.ExecutorCompletionService<List<SubtitleCue>?>(enPool)
            ecs.submit {
                fetchFirstValidExternalCues(anime.displayTitle(), epNumber, isMovie, "en", preferOpenSubtitles = false, seq = seqNow)
            }
            ecs.submit {
                fetchFirstValidExternalCues(anime.displayTitle(), epNumber, isMovie, "en", preferOpenSubtitles = true, seq = seqNow)
            }
            val deadline = System.currentTimeMillis() + 5000L
            for (i in 0 until 2) {
                val rem = (deadline - System.currentTimeMillis()).coerceAtLeast(100L)
                val done = ecs.poll(rem, java.util.concurrent.TimeUnit.MILLISECONDS) ?: break
                val ext = runCatching { done.get() }.getOrNull()
                if (!ext.isNullOrEmpty()) {
                    lastEnglishCues = ext
                    return ext
                }
            }
            emptyList()
        } finally {
            enPool.shutdownNow()
        }
    }

    private fun mergeFansubWithGapsIfValid(
        builtinEnCues: List<SubtitleCue>,
        extIdCues: List<SubtitleCue>
    ): List<SubtitleCue>? {
        if (builtinEnCues.isEmpty()) {
            return extIdCues.map { SubtitleCue(it.startMs, it.endMs, SmartLexicon.applyUniversalLexicon(it.text)) }
        }
        val offset = SubtitleMergeEngine.estimateOptimalOffset(builtinEnCues, extIdCues)
        val unmatched = SubtitleMergeEngine.findUnmatchedBuiltinIndices(builtinEnCues, extIdCues, offset)
        val translatedGaps = HashMap<Int, String>()
        if (unmatched.isNotEmpty() && unmatched.size <= 180) {
            val gapCues = unmatched.map { builtinEnCues[it] }
            val trTexts = GtxTranslator.translateBatchSync(gapCues)
            for (g in unmatched.indices) {
                val tr = trTexts.getOrNull(g)
                if (!tr.isNullOrBlank() && !tr.equals(gapCues[g].text, ignoreCase = true) &&
                    !SmartLexicon.isLikelyUntranslatedEnglish(gapCues[g].text, tr)
                ) {
                    translatedGaps[unmatched[g]] = tr
                }
            }
        }
        val mr = SubtitleMergeEngine.merge(builtinEnCues, extIdCues, offset, translatedGaps)
        if (!SubtitleMergeEngine.isMatchValid(mr, builtinEnCues.size, extIdCues.size)) return null
        return mr.mergedCues.map {
            SubtitleCue(it.startMs, it.endMs, SmartLexicon.applyUniversalLexicon(it.text))
        }
    }

    fun fetchTrackCues(url: String): List<SubtitleCue> {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", HttpClientProvider.USER_AGENT)
            .build()
        HttpClientProvider.getClient().newCall(req).execute().use { resp ->
            val raw = resp.body?.string()
            if (!resp.isSuccessful || raw == null) {
                throw IllegalStateException("HTTP ${resp.code}")
            }
            return SubtitleParser.parse(raw)
        }
    }

    companion object {
        fun clearSubtitleCache(context: Context): Int {
            var deleted = 0
            listOf("sub_cache", "sub_deeptranslate").forEach { dirName ->
                val dir = File(context.cacheDir, dirName)
                if (dir.exists()) {
                    dir.listFiles()?.forEach { file ->
                        if (file.isFile && file.delete()) deleted++
                    }
                }
            }
            GtxTranslator.clearMemoryCache()
            AiSubtitleService.clearCooldowns()
            return deleted
        }

        fun getSubtitleCacheSizeBytes(context: Context): Long {
            var total = 0L
            listOf("sub_cache", "sub_deeptranslate").forEach { dirName ->
                val dir = File(context.cacheDir, dirName)
                if (dir.exists()) {
                    dir.listFiles()?.forEach { file ->
                        if (file.isFile) total += file.length()
                    }
                }
            }
            return total
        }
    }
}
