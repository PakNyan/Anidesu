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
 * Orkestrator subtitle Shisen dengan kontrak Smart Merge ID:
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

    fun setMode(lang: String, engine: String) {
        currentLanguage = lang
        currentEngine = engine
    }

    fun getCurrentSubtitleText(positionMs: Long): String {
        val list = currentCues
        if (list.isEmpty()) return ""
        val adjusted = ((positionMs * currentSpeedRatio).toLong() - currentOffsetMs).coerceAtLeast(0L)
        var lo = 0
        var hi = list.lastIndex
        val activeLines = ArrayList<String>(2)
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val c = list[mid]
            if (adjusted < c.startMs) {
                hi = mid - 1
            } else if (adjusted > c.endMs) {
                lo = mid + 1
            } else {
                var idx = mid
                while (idx >= 0 && adjusted <= list[idx].endMs && adjusted >= list[idx].startMs - 50) {
                    if (adjusted in list[idx].startMs..list[idx].endMs) {
                        activeLines.add(0, list[idx].text)
                    }
                    idx--
                }
                idx = mid + 1
                while (idx < list.size && list[idx].startMs <= adjusted) {
                    if (adjusted in list[idx].startMs..list[idx].endMs) {
                        activeLines.add(list[idx].text)
                    }
                    idx++
                }
                break
            }
        }
        return activeLines.distinct().joinToString("\n")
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
        loadSeq.incrementAndGet()
        setMode(lang, engine)
        currentCues = cues
        isSyncingOrTranslating = false
        listener?.onSubtitleStatusChanged(null, false)
        listener?.onCuesReady(cues, label)
    }

    fun loadRawTrack(track: SubtitleTrack, lang: String, engine: String) {
        val seq = loadSeq.incrementAndGet()
        setMode(lang, engine)
        isSyncingOrTranslating = true
        currentCues = emptyList()
        listener?.onSubtitleStatusChanged("Mengunduh subtitle...", true)

        Thread {
            try {
                val cues = fetchTrackCues(track.url)
                if (seq != loadSeq.get()) return@Thread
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
        val seq = loadSeq.incrementAndGet()
        setMode("id", "smart_merge")
        isSyncingOrTranslating = true
        listener?.onSubtitleStatusChanged("Mencari subtitle Indonesia & fansub...", true)

        Thread {
            try {
                var baseEnCues = if (enTrack != null && enTrack.url.isNotBlank()) {
                    runCatching { fetchTrackCues(enTrack.url) }.getOrElse { emptyList() }
                } else emptyList()

                if (seq != loadSeq.get()) return@Thread

                // 1. Cek AnimeTosho Fansub ID (selaras timing & isi gap terjemahan saja!)
                val isMovie = anime.format.equals("MOVIE", true)
                val toshoId = runCatching {
                    AnimeToshoClient.searchSync(anime.displayTitle(), epNumber, isMovie, "id")
                }.getOrElse { emptyList() }

                for (cand in toshoId.take(2)) {
                    var loaded: List<SubtitleCue>? = null
                    val latch = java.util.concurrent.CountDownLatch(1)
                    AnimeToshoClient.downloadAndParseAsync(cand.downloadUrl, object : AnimeToshoClient.DownloadCallback {
                        override fun onSuccess(cues: List<SubtitleCue>) { loaded = cues; latch.countDown() }
                        override fun onError(error: String) { latch.countDown() }
                    })
                    latch.await(6, java.util.concurrent.TimeUnit.SECONDS)
                    if (seq != loadSeq.get()) return@Thread
                    val extCues = loaded
                    if (!extCues.isNullOrEmpty()) {
                        val merged = mergeFansubWithGapsIfValid(baseEnCues, extCues)
                        if (merged != null) {
                            currentCues = merged
                            isSyncingOrTranslating = false
                            listener?.onSubtitleStatusChanged(null, false)
                            listener?.onCuesReady(merged, "SmartFansub & Lexicon ID")
                            return@Thread
                        }
                    }
                }

                // 2. Cek OpenSubtitles ID
                val openSubs = runCatching {
                    OpenSubtitlesClient.searchSync(anime.displayTitle(), epNumber, isMovie, "id")
                }.getOrElse { emptyList() }
                for (cand in openSubs.take(2)) {
                    var loaded: List<SubtitleCue>? = null
                    val latch = java.util.concurrent.CountDownLatch(1)
                    OpenSubtitlesClient.downloadAndParseAsync(cand.downloadUrl, object : OpenSubtitlesClient.DownloadCallback {
                        override fun onSuccess(cues: List<SubtitleCue>) { loaded = cues; latch.countDown() }
                        override fun onError(error: String) { latch.countDown() }
                    })
                    latch.await(6, java.util.concurrent.TimeUnit.SECONDS)
                    if (seq != loadSeq.get()) return@Thread
                    val extCues = loaded
                    if (!extCues.isNullOrEmpty()) {
                        val normalized = SmartLexicon.automateOpenSubtitlesPronouns(extCues)
                        val merged = mergeFansubWithGapsIfValid(baseEnCues, normalized)
                        if (merged != null) {
                            currentCues = merged
                            isSyncingOrTranslating = false
                            listener?.onSubtitleStatusChanged(null, false)
                            listener?.onCuesReady(merged, "SmartFansub & Lexicon ID")
                            return@Thread
                        }
                    }
                }

                // 3. Fallback: Cari English cues jika baseEnCues kosong agar terjemahan GTX+ / AI tetap berjalan
                if (baseEnCues.isEmpty()) {
                    val toshoEn = runCatching {
                        AnimeToshoClient.searchSync(anime.displayTitle(), epNumber, isMovie, "en")
                    }.getOrElse { emptyList() }
                    for (cand in toshoEn.take(2)) {
                        var loaded: List<SubtitleCue>? = null
                        val latch = java.util.concurrent.CountDownLatch(1)
                        AnimeToshoClient.downloadAndParseAsync(cand.downloadUrl, object : AnimeToshoClient.DownloadCallback {
                            override fun onSuccess(cues: List<SubtitleCue>) { loaded = cues; latch.countDown() }
                            override fun onError(error: String) { latch.countDown() }
                        })
                        latch.await(5, java.util.concurrent.TimeUnit.SECONDS)
                        if (!loaded.isNullOrEmpty()) {
                            baseEnCues = loaded!!
                            break
                        }
                    }
                }
                if (baseEnCues.isEmpty()) {
                    val openSubsEn = runCatching {
                        OpenSubtitlesClient.searchSync(anime.displayTitle(), epNumber, isMovie, "en")
                    }.getOrElse { emptyList() }
                    for (cand in openSubsEn.take(2)) {
                        var loaded: List<SubtitleCue>? = null
                        val latch = java.util.concurrent.CountDownLatch(1)
                        OpenSubtitlesClient.downloadAndParseAsync(cand.downloadUrl, object : OpenSubtitlesClient.DownloadCallback {
                            override fun onSuccess(cues: List<SubtitleCue>) { loaded = cues; latch.countDown() }
                            override fun onError(error: String) { latch.countDown() }
                        })
                        latch.await(5, java.util.concurrent.TimeUnit.SECONDS)
                        if (!loaded.isNullOrEmpty()) {
                            baseEnCues = loaded!!
                            break
                        }
                    }
                }

                if (baseEnCues.isEmpty() && currentCues.isNotEmpty()) {
                    baseEnCues = currentCues
                }

                if (baseEnCues.isEmpty()) {
                    if (seq == loadSeq.get()) {
                        isSyncingOrTranslating = false
                        listener?.onSubtitleStatusChanged(null, false)
                        listener?.onError("Subtitle tidak ditemukan")
                    }
                    return@Thread
                }

                val hasAiKey = AiSubtitleService.getKey(context).isNotBlank()
                val sourceId = "${anime.slug}_ep$epNumber"
                val protectedGlossary = if (hasAiKey) {
                    listener?.onSubtitleStatusChanged("Mengekstrak istilah anime...", true)
                    aiService.extractProtectedGlossarySync(
                        context = context,
                        sourceIdentifier = sourceId,
                        animeTitle = anime.displayTitle(),
                        enCues = baseEnCues,
                        forceRefresh = forceAiRefresh,
                        isCancelled = { seq != loadSeq.get() }
                    )
                } else null

                if (seq != loadSeq.get()) return@Thread
                listener?.onSubtitleStatusChanged("Menerjemahkan subtitle (GTX+)...", true)

                GtxTranslator.translateAsync(
                    context = context,
                    sourceIdentifier = sourceId,
                    cues = baseEnCues,
                    protectedTerms = protectedGlossary,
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
                            aiService.refineWithTlcAsync(
                                context = context,
                                sourceIdentifier = sourceId,
                                enCues = baseEnCues,
                                draftCues = sanitized,
                                episodeGlossary = protectedGlossary,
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
            }
        }.start()
    }

    fun triggerDeepTranslate(
        sourceUrl: String,
        englishCues: List<SubtitleCue>,
        forceRefresh: Boolean = false
    ) {
        val seq = loadSeq.incrementAndGet()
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
            if (!resp.isSuccessful || resp.body == null) {
                throw IllegalStateException("HTTP ${resp.code}")
            }
            return SubtitleParser.parse(resp.body!!.string())
        }
    }
}
