package id.shisen.app.data.amv

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.util.Log
import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.Episode
import id.shisen.app.data.model.SkipResult
import id.shisen.app.data.model.StreamSource
import id.shisen.app.data.network.HttpClientProvider
import id.shisen.app.data.network.NetworkConfig
import id.shisen.app.data.service.AniSkipClient
import id.shisen.app.data.service.StreamResolver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume

data class HlsSegment(
    val uri: String,
    val startSec: Double,
    val durationSec: Double,
    val sequence: Long,
    val keyUri: String? = null,
    val keyIvHex: String? = null
)

data class ParsedHlsPlaylist(
    val totalDurationSec: Double,
    val initSegmentUri: String? = null,
    val segments: List<HlsSegment>,
    val isFmp4: Boolean = false
)

data class CutSegmentSelection(
    val segments: List<HlsSegment>,
    val clipStartMs: Long,
    val clipEndMs: Long,
    val clampedStartSec: Double,
    val clampedEndSec: Double
)

data class DownloadedCutClip(
    val cut: AmvCut,
    val localFile: File,
    val clipStartMs: Long,
    val clipEndMs: Long
)

data class HlsFetchProgress(
    val statusText: String,
    val fraction: Float,
    val downloadedBytes: Long
)

data class ResolvedHlsEpisode(
    val serverLabel: String,
    val playlist: ParsedHlsPlaylist,
    val headers: Map<String, String>,
    val introStartSec: Double = -1.0,
    val introEndSec: Double = -1.0,
    val outroStartSec: Double = -1.0,
    val outroEndSec: Double = -1.0,
    val variantHeight: Int = 0,
    val isCleanNoWatermark: Boolean = true
) {
    fun toSkipWindow(episodeNumber: Int): EpisodeSkipWindow = EpisodeSkipWindow(
        episodeNumber = episodeNumber,
        totalDurationSec = playlist.totalDurationSec,
        introStartSec = introStartSec,
        introEndSec = introEndSec,
        outroStartSec = outroStartSec,
        outroEndSec = outroEndSec
    )
}

data class HlsSampleResult(
    val frames: List<SampledVideoFrame>,
    val anchors: List<AnalyzedSceneAnchor>,
    val episodeDurationsSec: Map<Int, Double>,
    val skipWindowsByEp: Map<Int, EpisodeSkipWindow>,
    val serverSummary: String,
    val hasWatermarkWarning: Boolean = false
)

/**
 * Mengunduh HANYA segmen HLS (.ts / .m4s) 1080p bersih tanpa watermark (prioritas softsub)
 * baik untuk sampling frame nyata analisis AI maupun untuk dirakit menjadi MP4 final.
 */
object AmvHlsClipFetcher {
    private const val TAG = "AmvHlsClipFetcher"
    private const val RESOLVE_TIMEOUT_MS = 28_000L
    private const val MAX_AI_HLS_FRAMES = 24
    private const val MAX_SAMPLE_FRAME_WIDTH = 384

    private val BANDWIDTH_REGEX = Regex("""BANDWIDTH=(\d+)""")
    private val RESOLUTION_REGEX = Regex("""RESOLUTION=(\d+)x(\d+)""")
    private val EXTINF_REGEX = Regex("""#EXTINF:\s*([0-9.]+)""")
    private val SEQ_REGEX = Regex("""#EXT-X-MEDIA-SEQUENCE:\s*(\d+)""")
    private val MAP_URI_REGEX = Regex("""URI="([^"]+)"""")
    private val KEY_METHOD_REGEX = Regex("""METHOD=([A-Z0-9-]+)""")
    private val KEY_URI_REGEX = Regex("""URI="([^"]+)"""")
    private val KEY_IV_REGEX = Regex("""IV=0x([0-9A-Fa-f]+)""")

    // Cache playlist 1080p agar analisis AI dan render MP4 memakai server & timestamp yang 100% sama
    private val resolvedCache = LinkedHashMap<String, ResolvedHlsEpisode>()

    private fun cacheKey(anime: Anime, epNum: Int): String = "${anime.id}_${epNum}"

    fun clearCache() {
        synchronized(resolvedCache) { resolvedCache.clear() }
    }

    /**
     * Mengambil sampel frame visual NYATA secara menyeluruh dari seluruh episode yang dipilih
     * (bebas OP/ED berdasarkan AniSkip + metadata stream) dan menghasilkan AnalyzedSceneAnchor
     * agar Gemini mengunci setiap cut EDL ke adegan asli yang ada di video.
     */
    suspend fun sampleFramesFromHlsEpisodes(
        context: Context,
        anime: Anime,
        episodes: List<Episode>,
        maxTotalFrames: Int = MAX_AI_HLS_FRAMES,
        onStatus: (String) -> Unit = {}
    ): Result<HlsSampleResult> = withContext(Dispatchers.IO) {
        runCatching {
            if (episodes.isEmpty()) {
                return@runCatching HlsSampleResult(emptyList(), emptyList(), emptyMap(), emptyMap(), "")
            }
            val sampleDir = File(context.cacheDir, "amv/ai_samples").apply {
                if (exists()) deleteRecursively()
                mkdirs()
            }
            val keyCache = HashMap<String, ByteArray>()
            val initCache = HashMap<String, ByteArray>()
            val sampledFrames = ArrayList<SampledVideoFrame>()
            val anchors = ArrayList<AnalyzedSceneAnchor>()
            val durations = LinkedHashMap<Int, Double>()
            val skipWindows = LinkedHashMap<Int, EpisodeSkipWindow>()
            val serverLabels = ArrayList<String>()
            var watermarkWarn = false

            // Pastikan setiap episode terpilih terwakili secara merata & menyeluruh
            val targetCount = maxTotalFrames.coerceIn(6, MAX_AI_HLS_FRAMES)
            val perEpBase = (targetCount / episodes.size).coerceAtLeast(1)
            var remainder = (targetCount - perEpBase * episodes.size).coerceAtLeast(0)

            try {
                episodes.forEachIndexed { idx, episode ->
                    coroutineContext.ensureActive()
                    onStatus("Menghubungkan stream HLS 1080p bersih Ep ${episode.number} (${idx + 1}/${episodes.size})...")
                    val resolved = getOrResolveEpisode(anime, episode) ?: return@forEachIndexed
                    durations[episode.number] = resolved.playlist.totalDurationSec
                    val skipWin = resolved.toSkipWindow(episode.number)
                    skipWindows[episode.number] = skipWin
                    if (!resolved.isCleanNoWatermark) watermarkWarn = true

                    val label = buildString {
                        append(resolved.serverLabel)
                        if (resolved.variantHeight > 0) append(" ${resolved.variantHeight}p")
                        if (!resolved.isCleanNoWatermark) append(" (watermark/hardsub)")
                    }
                    if (label !in serverLabels) serverLabels.add(label)

                    val quota = (perEpBase + if (remainder > 0) { remainder--; 1 } else 0)
                        .coerceAtMost(MAX_AI_HLS_FRAMES - sampledFrames.size)
                    if (quota <= 0) return@forEachIndexed

                    val candidates = pickNonOpEdSegments(resolved, skipWin, quota)
                    candidates.forEachIndexed { sIdx, seg ->
                        coroutineContext.ensureActive()
                        onStatus("Analisis menyeluruh Ep ${episode.number} (${sIdx + 1}/${candidates.size}) @ ${formatSec(seg.startSec)}...")
                        val frame = runCatching {
                            extractSingleFrameFromSegment(
                                sampleDir = sampleDir,
                                seg = seg,
                                resolved = resolved,
                                keyCache = keyCache,
                                initCache = initCache,
                                epNum = episode.number
                            )
                        }.onFailure { err ->
                            Log.w(TAG, "Skip AI sample frame Ep ${episode.number} @ ${seg.startSec}: ${err.message}")
                        }.getOrNull()
                        if (frame != null) {
                            sampledFrames.add(frame)
                            val anchorStart = kotlin.math.round(seg.startSec * 100.0) / 100.0
                            val anchorEnd = kotlin.math.round((seg.startSec + seg.durationSec) * 100.0) / 100.0
                            anchors.add(
                                AnalyzedSceneAnchor(
                                    anchorId = anchors.size + 1,
                                    episodeNumber = episode.number,
                                    startSec = anchorStart,
                                    endSec = anchorEnd,
                                    midSec = frame.timestampSec
                                )
                            )
                        }
                    }
                }
            } finally {
                runCatching { sampleDir.deleteRecursively() }
            }

            HlsSampleResult(
                frames = sampledFrames,
                anchors = anchors,
                episodeDurationsSec = durations,
                skipWindowsByEp = skipWindows,
                serverSummary = serverLabels.joinToString(", "),
                hasWatermarkWarning = watermarkWarn
            )
        }
    }

    internal fun pickNonOpEdSegments(
        resolved: ResolvedHlsEpisode,
        skipWindow: EpisodeSkipWindow,
        count: Int
    ): List<HlsSegment> {
        val all = resolved.playlist.segments
        if (all.isEmpty()) return emptyList()
        val body = all.filter { seg ->
            val segEnd = seg.startSec + seg.durationSec
            !skipWindow.overlapsOpOrEd(seg.startSec, segEnd)
        }.ifEmpty {
            // Fallback ketat bila seluruh segmen dekat batas OP/ED: ambil tengah 20%..80%
            val total = resolved.playlist.totalDurationSec
            all.filter { it.startSec >= total * 0.2 && (it.startSec + it.durationSec) <= total * 0.8 }.ifEmpty { all }
        }
        if (body.size <= count) return body
        val step = (body.size - 1).toDouble() / (count - 1).coerceAtLeast(1)
        return (0 until count).map { i -> body[(i * step).toInt().coerceIn(0, body.lastIndex)] }
            .distinctBy { it.sequence }
    }

    private fun extractSingleFrameFromSegment(
        sampleDir: File,
        seg: HlsSegment,
        resolved: ResolvedHlsEpisode,
        keyCache: MutableMap<String, ByteArray>,
        initCache: MutableMap<String, ByteArray>,
        epNum: Int
    ): SampledVideoFrame? {
        val ext = if (resolved.playlist.isFmp4) "mp4" else "ts"
        val tempFile = File(sampleDir, "sample_ep${epNum}_${seg.sequence}.$ext")
        try {
            FileOutputStream(tempFile).use { fos ->
                if (resolved.playlist.isFmp4 && !resolved.playlist.initSegmentUri.isNullOrBlank()) {
                    val initUri = resolved.playlist.initSegmentUri
                    val initBytes = initCache[initUri] ?: downloadBytes(initUri, resolved.headers).also {
                        initCache[initUri] = it
                    }
                    fos.write(initBytes)
                }
                var data = downloadBytes(seg.uri, resolved.headers)
                if (!seg.keyUri.isNullOrBlank()) {
                    val keyBytes = keyCache[seg.keyUri] ?: downloadBytes(seg.keyUri, resolved.headers).also {
                        keyCache[seg.keyUri] = it
                    }
                    data = decryptAes128(data, keyBytes, seg.keyIvHex, seg.sequence)
                }
                if (!resolved.playlist.isFmp4) {
                    data = stripFakeTsPrefix(data)
                }
                fos.write(data)
            }
            if (tempFile.length() < 1024L) return null

            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(tempFile.absolutePath)
                val midUs = ((seg.durationSec * 0.45) * 1_000_000L).toLong().coerceAtLeast(0L)
                val raw = retriever.getFrameAtTime(midUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: return null
                val scaled = scaleDownBitmap(raw, MAX_SAMPLE_FRAME_WIDTH)
                if (scaled !== raw) raw.recycle()
                val realTs = kotlin.math.round((seg.startSec + seg.durationSec * 0.45) * 100.0) / 100.0
                return SampledVideoFrame(
                    timestampSec = realTs,
                    bitmap = scaled,
                    episodeNumber = epNum
                )
            } finally {
                runCatching { retriever.release() }
            }
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    private fun scaleDownBitmap(source: Bitmap, maxWidth: Int): Bitmap {
        if (source.width <= maxWidth || source.width <= 0 || source.height <= 0) return source
        val ratio = maxWidth.toFloat() / source.width.toFloat()
        val targetH = (source.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, maxWidth, targetH, true)
    }

    private suspend fun getOrResolveEpisode(anime: Anime, episode: Episode): ResolvedHlsEpisode? {
        val key = cacheKey(anime, episode.number)
        synchronized(resolvedCache) {
            resolvedCache[key]?.let { return it }
        }
        val source = resolveStreamSuspend(anime, episode) ?: return null
        val initial = resolvePlayableMediaPlaylist(source) ?: return null
        val enriched = attachAniSkipToResolved(anime, episode.number, initial)
        synchronized(resolvedCache) {
            resolvedCache[key] = enriched
        }
        return enriched
    }

    /**
     * Resolve playlist HLS terbaik (prioritas tanpa watermark) beserta rentang OP/ED AniSkip secara otomatis.
     */
    suspend fun resolveEpisodeHls(anime: Anime, episode: Episode): ResolvedHlsEpisode? =
        getOrResolveEpisode(anime, episode)

    private fun attachAniSkipToResolved(
        anime: Anime,
        epNum: Int,
        resolved: ResolvedHlsEpisode
    ): ResolvedHlsEpisode {
        val totalDur = resolved.playlist.totalDurationSec
        val rawEmbedded = SkipResult(
            resolved.introStartSec,
            resolved.introEndSec,
            resolved.outroStartSec,
            resolved.outroEndSec
        )
        val cleanEmbedded = AniSkipClient.sanitizeSkipResult(rawEmbedded, totalDur)
        val fetched = if ((cleanEmbedded.introStartSec < 0.0 || cleanEmbedded.outroStartSec < 0.0) && anime.idMal > 0) {
            AniSkipClient.fetchSkipTimesSync(anime.idMal, epNum, totalDur)
        } else {
            SkipResult()
        }
        val merged = AniSkipClient.mergeValidatedSkip(cleanEmbedded, fetched, totalDur)
        return resolved.copy(
            introStartSec = merged.introStartSec,
            introEndSec = merged.introEndSec,
            outroStartSec = merged.outroStartSec,
            outroEndSec = merged.outroEndSec
        )
    }

    suspend fun fetchClipsForEdl(
        context: Context,
        anime: Anime,
        availableEpisodes: List<Episode>,
        edl: AmvEdl,
        onProgress: (HlsFetchProgress) -> Unit
    ): Result<List<DownloadedCutClip>> = withContext(Dispatchers.IO) {
        runCatching {
            val baseDir = File(context.cacheDir, "amv").apply { mkdirs() }
            val segCacheDir = File(baseDir, "hls_segs").apply {
                if (exists()) deleteRecursively()
                mkdirs()
            }
            val clipsDir = File(baseDir, "clips").apply {
                if (exists()) deleteRecursively()
                mkdirs()
            }

            val cuts = edl.cuts
            if (cuts.isEmpty()) throw IllegalStateException("Daftar cut EDL kosong.")

            val epMap = availableEpisodes.associateBy { it.number }
            val uniqueEpNums = cuts.map { it.episodeNumber }.distinct().sorted()
            val resolvedPlaylists = HashMap<Int, ResolvedHlsEpisode>()
            val keyCache = HashMap<String, ByteArray>()
            val initCache = HashMap<String, ByteArray>()
            var totalDownloadedBytes = 0L

            // Tahap 1: Gunakan playlist 1080p bersih yang sudah di-cache (atau resolve baru jika belum ada)
            uniqueEpNums.forEachIndexed { idx, epNum ->
                coroutineContext.ensureActive()
                val frac = (idx.toFloat() / uniqueEpNums.size.coerceAtLeast(1)) * 0.28f
                onProgress(HlsFetchProgress("Menyiapkan stream HLS 1080p Episode $epNum...", frac, totalDownloadedBytes))

                val episode = epMap[epNum] ?: Episode(
                    number = epNum,
                    title = if (anime.format.equals("MOVIE", true)) anime.displayTitle() else "Episode $epNum"
                )
                val resolved = getOrResolveEpisode(anime, episode)
                    ?: throw IllegalStateException(
                        "Server Episode $epNum belum menyediakan playlist HLS 1080p (.m3u8) yang bisa diunduh."
                    )
                resolvedPlaylists[epNum] = resolved
            }

            // Tahap 2: Unduh HANYA segmen yang menutupi tiap timestamp cut di EDL
            val downloadedClips = ArrayList<DownloadedCutClip>(cuts.size)
            val totalCuts = cuts.size

            cuts.forEachIndexed { idx, cut ->
                coroutineContext.ensureActive()
                val resolved = resolvedPlaylists[cut.episodeNumber]
                    ?: throw IllegalStateException("Playlist Episode ${cut.episodeNumber} tidak tersedia.")
                val playlist = resolved.playlist
                val headers = resolved.headers

                val selection = selectSegmentsForCut(playlist, cut.startSec, cut.endSec)
                    ?: throw IllegalStateException("Rentang waktu cut #${cut.index} di luar playlist Episode ${cut.episodeNumber}.")

                val frac = 0.30f + ((idx.toFloat() / totalCuts.coerceAtLeast(1)) * 0.68f)
                onProgress(
                    HlsFetchProgress(
                        "Mengunduh potongan ${idx + 1}/$totalCuts (Ep ${cut.episodeNumber} · ${formatSec(selection.clampedStartSec)}–${formatSec(selection.clampedEndSec)})",
                        frac,
                        totalDownloadedBytes
                    )
                )

                val ext = if (playlist.isFmp4) "mp4" else "ts"
                val outClipFile = File(clipsDir, String.format(Locale.US, "cut_%02d_ep%02d.%s", cut.index, cut.episodeNumber, ext))
                FileOutputStream(outClipFile).use { fos ->
                    if (playlist.isFmp4 && !playlist.initSegmentUri.isNullOrBlank()) {
                        val initUri = playlist.initSegmentUri
                        val initBytes = initCache[initUri] ?: downloadBytes(initUri, headers).also {
                            initCache[initUri] = it
                            totalDownloadedBytes += it.size
                        }
                        fos.write(initBytes)
                    }

                    selection.segments.forEach { seg ->
                        coroutineContext.ensureActive()
                        val cacheFile = File(segCacheDir, "ep${cut.episodeNumber}_seq${seg.sequence}.bin")
                        val rawBytes = if (cacheFile.exists() && cacheFile.length() > 0L) {
                            cacheFile.readBytes()
                        } else {
                            var data = downloadBytes(seg.uri, headers)
                            totalDownloadedBytes += data.size
                            if (!seg.keyUri.isNullOrBlank()) {
                                val keyBytes = keyCache[seg.keyUri] ?: downloadBytes(seg.keyUri, headers).also {
                                    keyCache[seg.keyUri] = it
                                    totalDownloadedBytes += it.size
                                }
                                data = decryptAes128(data, keyBytes, seg.keyIvHex, seg.sequence)
                            }
                            if (!playlist.isFmp4) {
                                data = stripFakeTsPrefix(data)
                            }
                            runCatching { cacheFile.writeBytes(data) }
                            data
                        }
                        fos.write(rawBytes)
                    }
                }

                if (outClipFile.length() < 1024L) {
                    throw IllegalStateException("Potongan video cut #${cut.index} kosong atau terblokir server.")
                }

                downloadedClips.add(
                    DownloadedCutClip(
                        cut = cut.copy(startSec = selection.clampedStartSec, endSec = selection.clampedEndSec),
                        localFile = outClipFile,
                        clipStartMs = selection.clipStartMs,
                        clipEndMs = selection.clipEndMs
                    )
                )
            }

            onProgress(HlsFetchProgress("Semua potongan HLS siap dirakit ke MP4!", 1f, totalDownloadedBytes))
            downloadedClips
        }.onFailure { err ->
            if (err is CancellationException) throw err
            Log.e(TAG, "HLS clip fetch failed", err)
        }
    }

    /**
     * Tunggu `onServersUpdated` agar StreamResolver selesai mengumpulkan SEMUA server softsub bersih
     * (Miruro, AnimePahe, AniChan, HiAnime, dll.) dan timestamp OP/ED dari AniSkip!
     */
    private suspend fun resolveStreamSuspend(anime: Anime, episode: Episode): StreamSource? {
        var latestSuccess: StreamSource? = null
        val enriched = withTimeoutOrNull(RESOLVE_TIMEOUT_MS) {
            suspendCancellableCoroutine { cont ->
                StreamResolver.resolve(anime, episode, object : StreamResolver.Callback {
                    override fun onSuccess(source: StreamSource) {
                        latestSuccess = source
                        // JANGAN langsung resume di sini karena onSuccess biasanya hanya server tercepat
                        // (sering hardsub/watermark) dan includeAniSkip = false!
                    }

                    override fun onServersUpdated(updatedSource: StreamSource) {
                        latestSuccess = updatedSource
                        if (cont.isActive) cont.resume(updatedSource)
                    }

                    override fun onError(t: Throwable) {
                        Log.w(TAG, "StreamResolver error ep ${episode.number}: ${t.message}")
                        if (cont.isActive) cont.resume(latestSuccess)
                    }
                })
            }
        }
        return enriched ?: latestSuccess
    }

    private data class CandidateStream(
        val name: String,
        val quality: String,
        val url: String,
        val headers: Map<String, String>,
        val isHardsub: Boolean,
        val score: Int
    )

    internal fun isHardsubOrWatermarked(name: String, url: String, isHardsubFlag: Boolean): Boolean {
        if (isHardsubFlag) return true
        val text = "${name.lowercase(Locale.US)} ${url.lowercase(Locale.US)}"
        if (text.contains("softsub")) return false
        return text.contains("hardsub") ||
            text.contains("watermark") ||
            text.contains("wm ") ||
            text.contains("_wm") ||
            text.contains("otakudesu") ||
            text.contains("samehadaku") ||
            text.contains("anime-indo") ||
            text.contains("kuramanime") ||
            text.contains("oploverz") ||
            text.contains("anoboy") ||
            text.contains("nontonanimeid") ||
            text.contains("animekompi") ||
            text.contains("winbu") ||
            text.contains("putarin") ||
            text.contains("puterin") ||
            text.contains("megaplay") ||
            text.contains("animekai")
    }

    internal fun rankServerCandidate(
        name: String,
        quality: String,
        isHardsub: Boolean,
        url: String
    ): Int {
        val text = "${name.lowercase(Locale.US)} ${quality.lowercase(Locale.US)} ${url.lowercase(Locale.US)}"
        val blockedWatermark = isHardsubOrWatermarked(name, url, isHardsub)
        var score = 0
        // Prioritas mutlak: stream softsub bersih tanpa hardsub/watermark
        if (blockedWatermark) score -= 1000 else score += 400
        if (text.contains("cam")) score -= 400
        // Prioritas resolusi 1080p
        when {
            text.contains("1080") || text.contains("fhd") || text.contains("full hd") -> score += 260
            text.contains("720") || text.contains("hd-1") || text.contains("hd-2") || text.contains("hd") -> score += 100
            text.contains("480") || text.contains("360") -> score -= 120
        }
        // Bonus provider softsub bersih tanpa watermark (paritas prioritas Anidesu)
        when {
            text.contains("miruro") || text.contains("animepahe") || text.contains("kwik") -> score += 120
            text.contains("anichan") || text.contains("kickassanime") || text.contains("animetsu") -> score += 100
            text.contains("hianime") || text.contains("megacloud") || text.contains("vidplay") || text.contains("vidcloud") -> score += 80
            text.contains("softsub") || text.contains("raw") || text.contains("vidlink") || text.contains("allanime") -> score += 60
        }
        return score
    }

    private fun resolvePlayableMediaPlaylist(source: StreamSource): ResolvedHlsEpisode? {
        val rawCandidates = ArrayList<CandidateStream>()
        val primaryHardsub = isHardsubOrWatermarked(source.serverName, source.url, false)
        if (!source.isWebEmbed && source.isHls && source.url.isNotBlank()) {
            rawCandidates.add(
                CandidateStream(
                    name = source.serverName,
                    quality = source.quality,
                    url = source.url,
                    headers = source.headers,
                    isHardsub = primaryHardsub,
                    score = rankServerCandidate(source.serverName, source.quality, primaryHardsub, source.url)
                )
            )
        }
        source.alternateServers
            .filter { !it.isWebEmbed && it.isHls && it.url.isNotBlank() }
            .forEach { alt ->
                val merged = source.headers + alt.headers
                val hardsub = isHardsubOrWatermarked(alt.name, alt.url, alt.isHardsubOption())
                rawCandidates.add(
                    CandidateStream(
                        name = alt.name,
                        quality = alt.quality,
                        url = alt.url,
                        headers = merged,
                        isHardsub = hardsub,
                        score = rankServerCandidate(alt.name, alt.quality, hardsub, alt.url)
                    )
                )
            }

        val distinct = rawCandidates.distinctBy { it.url }.sortedByDescending { it.score }
        val cleanOnly = distinct.filter { !it.isHardsub }
        val watermarkFallback = distinct.filter { it.isHardsub }

        // Coba SEMUA server softsub bersih terlebih dahulu (jangan pernah fallback ke hardsub sebelum habis)
        val orderedLists = listOf(cleanOnly to true, watermarkFallback to false)
        for ((list, isClean) in orderedLists) {
            for (candidate in list.take(10)) {
                val headers = buildHeaders(candidate.url, candidate.headers)
                val result = runCatching {
                    val rootText = downloadText(candidate.url, headers)
                    val (mediaUrl, mediaText, variantHeight) = if (rootText.contains("#EXT-X-STREAM-INF")) {
                        val chosen = parseMasterPlaylistVariantInfo(rootText, candidate.url)
                            ?: return@runCatching null
                        val variantHeaders = buildHeaders(chosen.first, candidate.headers)
                        Triple(chosen.first, downloadText(chosen.first, variantHeaders), chosen.second)
                    } else {
                        val inferredH = if (candidate.quality.contains("1080")) 1080 else if (candidate.quality.contains("720")) 720 else 0
                        Triple(candidate.url, rootText, inferredH)
                    }
                    val parsed = parseMediaPlaylist(mediaText, mediaUrl)
                    if (parsed.segments.isEmpty()) return@runCatching null
                    ResolvedHlsEpisode(
                        serverLabel = candidate.name,
                        playlist = parsed,
                        headers = buildHeaders(mediaUrl, candidate.headers),
                        introStartSec = source.introStartSec,
                        introEndSec = source.introEndSec,
                        outroStartSec = source.outroStartSec,
                        outroEndSec = source.outroEndSec,
                        variantHeight = variantHeight,
                        isCleanNoWatermark = isClean
                    )
                }.onFailure { err ->
                    Log.w(TAG, "Skipping HLS candidate ${candidate.name} (${candidate.url}): ${err.message}")
                }.getOrNull()

                if (result != null) return result
            }
        }
        return null
    }

    internal fun parseMasterPlaylistVariant(masterText: String, baseUrl: String): String? =
        parseMasterPlaylistVariantInfo(masterText, baseUrl)?.first

    private fun parseMasterPlaylistVariantInfo(masterText: String, baseUrl: String): Pair<String, Int>? {
        val lines = masterText.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        data class Variant(val url: String, val height: Int, val bandwidth: Int)
        val variants = ArrayList<Variant>()

        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.startsWith("#EXT-X-STREAM-INF")) {
                val height = RESOLUTION_REGEX.find(line)?.groupValues?.getOrNull(2)?.toIntOrNull() ?: 0
                val bw = BANDWIDTH_REGEX.find(line)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                val nextUrlLine = lines.drop(i + 1).firstOrNull { !it.startsWith("#") }
                if (!nextUrlLine.isNullOrBlank()) {
                    variants.add(Variant(resolveUrl(baseUrl, nextUrlLine), height, bw))
                }
            }
            i++
        }
        if (variants.isEmpty()) return null

        // Prioritaskan 1080p tajam tanpa watermark; fallback ke resolusi tertinggi yang tersedia
        val fullHd = variants.filter { it.height in 960..1152 }.maxByOrNull { it.bandwidth }
        val higher = variants.filter { it.height > 1152 }.minByOrNull { it.height }
        val hd = variants.filter { it.height in 680..959 }.maxByOrNull { it.height }
        val chosen = fullHd ?: higher ?: hd ?: variants.maxByOrNull { it.bandwidth }
        return chosen?.let { it.url to it.height }
    }

    internal fun parseMediaPlaylist(playlistText: String, baseUrl: String): ParsedHlsPlaylist {
        val lines = playlistText.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        var currentSeq = 0L
        var initUri: String? = null
        var activeKeyUri: String? = null
        var activeKeyIvHex: String? = null
        var pendingDuration = -1.0
        var elapsedSec = 0.0
        val segments = ArrayList<HlsSegment>()

        for (line in lines) {
            when {
                line.startsWith("#EXT-X-MEDIA-SEQUENCE:") -> {
                    currentSeq = SEQ_REGEX.find(line)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: currentSeq
                }
                line.startsWith("#EXT-X-MAP:") -> {
                    val uri = MAP_URI_REGEX.find(line)?.groupValues?.getOrNull(1)
                    if (!uri.isNullOrBlank()) initUri = resolveUrl(baseUrl, uri)
                }
                line.startsWith("#EXT-X-KEY:") -> {
                    val method = KEY_METHOD_REGEX.find(line)?.groupValues?.getOrNull(1).orEmpty()
                    if (method.equals("NONE", true)) {
                        activeKeyUri = null
                        activeKeyIvHex = null
                    } else if (method.equals("AES-128", true)) {
                        val uri = KEY_URI_REGEX.find(line)?.groupValues?.getOrNull(1)
                        activeKeyUri = if (!uri.isNullOrBlank()) resolveUrl(baseUrl, uri) else null
                        activeKeyIvHex = KEY_IV_REGEX.find(line)?.groupValues?.getOrNull(1)
                    } else {
                        // DRM / SAMPLE-AES tidak didukung untuk unduhan segmen langsung
                        return ParsedHlsPlaylist(0.0, null, emptyList())
                    }
                }
                line.startsWith("#EXTINF:") -> {
                    pendingDuration = EXTINF_REGEX.find(line)?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: 4.0
                }
                !line.startsWith("#") && pendingDuration > 0.0 -> {
                    val segUrl = resolveUrl(baseUrl, line)
                    segments.add(
                        HlsSegment(
                            uri = segUrl,
                            startSec = elapsedSec,
                            durationSec = pendingDuration,
                            sequence = currentSeq,
                            keyUri = activeKeyUri,
                            keyIvHex = activeKeyIvHex
                        )
                    )
                    elapsedSec += pendingDuration
                    currentSeq++
                    pendingDuration = -1.0
                }
            }
        }
        return ParsedHlsPlaylist(
            totalDurationSec = elapsedSec,
            initSegmentUri = initUri,
            segments = segments,
            isFmp4 = !initUri.isNullOrBlank()
        )
    }

    internal fun selectSegmentsForCut(
        playlist: ParsedHlsPlaylist,
        startSec: Double,
        endSec: Double
    ): CutSegmentSelection? {
        if (playlist.segments.isEmpty() || playlist.totalDurationSec <= 0.2) return null
        val maxDur = playlist.totalDurationSec
        val requestedLen = (endSec - startSec).coerceIn(0.4, 15.0)
        var clampedStart = startSec.coerceIn(0.0, (maxDur - 0.5).coerceAtLeast(0.0))
        var clampedEnd = (clampedStart + requestedLen).coerceIn(clampedStart + 0.4, maxDur)
        if (clampedEnd > maxDur) {
            clampedEnd = maxDur
            clampedStart = (clampedEnd - requestedLen).coerceAtLeast(0.0)
        }

        // Sertakan margin ekor 0.5s segmen agar encoder HW selalu punya cukup frame hingga tepat batas beat
        val fetchEndSec = (clampedEnd + 0.5).coerceAtMost(maxDur)
        val matching = playlist.segments.filter { seg ->
            val segEnd = seg.startSec + seg.durationSec
            segEnd > clampedStart && seg.startSec < fetchEndSec
        }
        if (matching.isEmpty()) return null

        val firstSegStart = matching.first().startSec
        val clipStartMs = ((clampedStart - firstSegStart) * 1000.0).toLong().coerceAtLeast(0L)
        val clipEndMs = ((clampedEnd - firstSegStart) * 1000.0).toLong().coerceAtLeast(clipStartMs + 350L)

        return CutSegmentSelection(
            segments = matching,
            clipStartMs = clipStartMs,
            clipEndMs = clipEndMs,
            clampedStartSec = kotlin.math.round(clampedStart * 100.0) / 100.0,
            clampedEndSec = kotlin.math.round(clampedEnd * 100.0) / 100.0
        )
    }

    internal fun decryptAes128(
        encrypted: ByteArray,
        keyBytes: ByteArray,
        ivHex: String?,
        sequence: Long
    ): ByteArray {
        val ivBytes = ByteArray(16)
        if (!ivHex.isNullOrBlank()) {
            val clean = ivHex.padStart(32, '0').takeLast(32)
            for (i in 0 until 16) {
                ivBytes[i] = clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
        } else {
            // Sesuai RFC 8216: gunakan media sequence number big-endian 128-bit jika IV tidak disediakan
            var seq = sequence
            for (i in 15 downTo 8) {
                ivBytes[i] = (seq and 0xFF).toByte()
                seq = seq shr 8
            }
        }
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), IvParameterSpec(ivBytes))
        return cipher.doFinal(encrypted)
    }

    /**
     * Sebagian CDN anime menyisipkan header gambar palsu (PNG/JPEG/GIF) di depan segmen MPEG-TS.
     * Hapus byte prefix hingga paket sinkronisasi 0x47 pertama yang valid (3 paket berjarak 188 byte).
     */
    internal fun stripFakeTsPrefix(data: ByteArray): ByteArray {
        val packetSize = 188
        if (data.size < packetSize * 3) return data
        if ((data[0].toInt() and 0xFF) == 0x47 &&
            (data[packetSize].toInt() and 0xFF) == 0x47 &&
            (data[packetSize * 2].toInt() and 0xFF) == 0x47
        ) {
            return data
        }
        val scanLimit = (data.size - packetSize * 2 - 1).coerceAtMost(4096)
        for (offset in 1..scanLimit) {
            if ((data[offset].toInt() and 0xFF) == 0x47 &&
                (data[offset + packetSize].toInt() and 0xFF) == 0x47 &&
                (data[offset + packetSize * 2].toInt() and 0xFF) == 0x47
            ) {
                return data.copyOfRange(offset, data.size)
            }
        }
        return data
    }

    private fun resolveUrl(baseUrl: String, ref: String): String {
        if (ref.startsWith("http://", true) || ref.startsWith("https://", true)) return ref
        return runCatching { URI(baseUrl).resolve(ref).toString() }.getOrElse { ref }
    }

    private fun buildHeaders(url: String, rawHeaders: Map<String, String>): Map<String, String> {
        val merged = LinkedHashMap<String, String>()
        merged["User-Agent"] = HttpClientProvider.USER_AGENT
        rawHeaders.forEach { (k, v) ->
            val ck = k.trim()
            val cv = v.replace("\r", "").replace("\n", "").trim()
            if (ck.isNotEmpty() && cv.isNotEmpty()) merged[ck] = cv
        }
        if (merged.keys.none { it.equals("Referer", true) }) {
            val host = runCatching { URI(url).host.orEmpty() }.getOrDefault("")
            val ref = NetworkConfig.resolveAppropriateReferer(host, "", url).trim()
            if (ref.isNotBlank()) merged["Referer"] = ref
        }
        return merged
    }

    private fun downloadText(url: String, headers: Map<String, String>): String {
        val req = Request.Builder().url(url).apply {
            headers.forEach { (k, v) -> header(k, v) }
        }.build()
        HttpClientProvider.getClient().newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code} saat membaca HLS.")
            return resp.body?.string().orEmpty()
        }
    }

    private fun downloadBytes(url: String, headers: Map<String, String>): ByteArray {
        val req = Request.Builder().url(url).apply {
            headers.forEach { (k, v) -> header(k, v) }
        }.build()
        HttpClientProvider.getClient().newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code} saat mengunduh segmen HLS.")
            return resp.body?.bytes() ?: ByteArray(0)
        }
    }

    private fun formatSec(sec: Double): String {
        val total = sec.coerceAtLeast(0.0).toInt()
        return String.format(Locale.US, "%02d:%02d", total / 60, total % 60)
    }
}
