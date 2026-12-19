package id.shisen.app.data.service

import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.Episode
import id.shisen.app.data.model.StreamServerOption
import id.shisen.app.data.model.StreamSource
import id.shisen.app.data.network.HttpClientProvider
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

enum class StreamProviderFilter(val id: String, val label: String) {
    AUTO("auto", "Auto (Multi-Tier Waterfall)"),
    VIDPLAY_MAL("vidplay_mal", "VidPlay (Direct MAL · HLS)"),
    HIANIME("hianime", "HiAnime (Primary · Multi-Sub)"),
    ANIMEPAHE("animepahe", "AnimePahe (Kwik HLS · Multi-Res)"),
    ANICHAN("anichan", "AniChan (Fast · Direct HLS)"),
    KICKASSANIME("kickassanime", "KickAssAnime (1080p HLS · Multi-Sub)"),
    HIANIMES_SE("hianimes_se", "HiAnimes.se (Direct MAL)"),
    SAMEHADAKU("samehadaku", "Samehadaku (Sub Indo · HLS)"),
    ANIME_INDO("anime_indo", "Anime-Indo (Sub Indo HLS)"),
    HANIME_TV("hanime_tv", "Hanime.tv (Hentai/Ecchi · HLS/MP4)"),
    HENTAIMAMA("hentaimama", "HentaiMama (Hentai · Uncensored MP4)"),
    WATCHHENTAI("watchhentai", "WatchHentai (Hentai · Multi-Mirror)")
}

object StreamResolver {
    interface Callback {
        fun onSuccess(source: StreamSource)
        fun onError(t: Throwable)
        fun onServersUpdated(updatedSource: StreamSource) {}
    }

    private val failedHiAnimeKeys = ConcurrentHashMap.newKeySet<String>()
    private val resolverPool = Executors.newCachedThreadPool()

    fun resolve(anime: Anime, episode: Episode, callback: Callback) {
        resolve(anime, episode, StreamProviderFilter.AUTO, callback)
    }

    fun resolve(
        anime: Anime,
        episode: Episode,
        providerFilter: StreamProviderFilter,
        callback: Callback
    ) {
        if (!HttpClientProvider.isNetworkAvailable()) {
            callback.onError(IllegalStateException("Tidak ada koneksi internet"))
            return
        }
        if (providerFilter != StreamProviderFilter.AUTO) {
            resolveSpecificProvider(anime, episode, providerFilter, callback)
            return
        }

        resolverPool.execute {
            try {
                if (InternetArchiveClient.shouldPreferRawArchiveOverAggregator(anime)) {
                    InternetArchiveClient.resolveEpisode(anime, episode.number)?.let { src ->
                        val enriched = enrichWithAlternates(anime, episode.number, listOf(src), primaryOverride = src)
                        callback.onSuccess(enriched)
                        return@execute
                    }
                }

                val key = "${anime.slug}_${episode.number}"
                val isAdultOrEcchi = HanimeTvClient.isAdultOrEcchiAnime(anime)
                val isStrictHentai = anime.isAdult || anime.genres.any {
                    it.equals("Hentai", true) || it.equals("Erotica", true)
                }
                val completionService = java.util.concurrent.ExecutorCompletionService<StreamSource?>(resolverPool)
                val submittedTasks = mutableListOf<java.util.concurrent.Future<StreamSource?>>()

                if (isAdultOrEcchi) {
                    submittedTasks.add(completionService.submit(Callable {
                        HanimeTvClient.resolveEpisode(anime, episode.number)
                    }))
                    submittedTasks.add(completionService.submit(Callable {
                        HentaiMamaClient.resolveEpisode(anime, episode.number)
                    }))
                    submittedTasks.add(completionService.submit(Callable {
                        WatchHentaiClient.resolveEpisode(anime, episode.number)
                    }))
                }

                submittedTasks.add(completionService.submit(Callable {
                    AllAnimeClient.resolveEpisode(anime, episode.number)
                }))
                if (key !in failedHiAnimeKeys) {
                    submittedTasks.add(completionService.submit(Callable {
                        HiAnimeClient.resolveEpisode(anime, episode.number, allowDubFallback = false)
                    }))
                }
                if (!isStrictHentai) {
                    submittedTasks.add(completionService.submit(Callable {
                        VidPlayMalClient.resolveEpisode(anime, episode.number)
                    }))
                    submittedTasks.add(completionService.submit(Callable {
                        AnimePaheClient.resolveEpisode(anime, episode.number)
                    }))
                    submittedTasks.add(completionService.submit(Callable {
                        AniChanClient.resolveEpisode(anime, episode.number)
                    }))
                    submittedTasks.add(completionService.submit(Callable {
                        KickAssAnimeClient.resolveEpisode(anime, episode.number)
                    }))
                    submittedTasks.add(completionService.submit(Callable {
                        OtakudesuScraper.resolveEpisode(anime, episode.number)
                    }))
                    submittedTasks.add(completionService.submit(Callable {
                        HianimesSeClient.resolveEpisode(anime, episode.number)
                    }))
                    submittedTasks.add(completionService.submit(Callable {
                        SamehadakuClient.resolveEpisode(anime, episode.number)
                    }))
                    submittedTasks.add(completionService.submit(Callable {
                        AnimeIndoClient.resolveEpisode(anime, episode.number)
                    }))
                }

                val gatheredSources = mutableListOf<StreamSource>()
                val startTime = System.currentTimeMillis()
                var primaryDispatched: StreamSource? = null
                var polledCount = 0

                // Jendela awal: segera putar begitu ada sumber non-megaplay yang siap
                val initialWindowMs = if (isStrictHentai) 2600L else 1500L
                while (polledCount < submittedTasks.size) {
                    val elapsed = System.currentTimeMillis() - startTime
                    if (elapsed >= initialWindowMs) break
                    val rem = (initialWindowMs - elapsed).coerceAtLeast(80L)
                    val completed = completionService.poll(rem, TimeUnit.MILLISECONDS) ?: break
                    polledCount++
                    runCatching {
                        val src = completed.get()
                        if (src != null && !src.isWebEmbed && src.url.isNotBlank()) {
                            gatheredSources.add(src)
                            val isMega = src.serverName.contains("megaplay", true) ||
                                src.tierLabel.contains("megaplay", true) ||
                                src.url.contains("megaplay", true)
                            if (primaryDispatched == null && !isMega) {
                                val currentEnriched = enrichWithAlternates(
                                    anime, episode.number, gatheredSources, primaryOverride = src, includeAniSkip = false
                                )
                                primaryDispatched = currentEnriched
                                callback.onSuccess(currentEnriched)
                            }
                        }
                    }
                    if (primaryDispatched != null) {
                        break
                    }
                }

                // Tunggu lebih lama untuk konten Hentai/multi-hop atau jika jendela awal belum mendapat sumber
                if (primaryDispatched == null) {
                    val maxWaitMs = if (isAdultOrEcchi) 9500L else 3500L
                    while (polledCount < submittedTasks.size) {
                        val elapsed = System.currentTimeMillis() - startTime
                        if (elapsed >= maxWaitMs) break
                        val rem = (maxWaitMs - elapsed).coerceAtLeast(80L)
                        val completed = completionService.poll(rem, TimeUnit.MILLISECONDS) ?: break
                        polledCount++
                        runCatching {
                            val src = completed.get()
                            if (src != null && !src.isWebEmbed && src.url.isNotBlank()) {
                                gatheredSources.add(src)
                                if (primaryDispatched == null) {
                                    val isMega = src.serverName.contains("megaplay", true) ||
                                        src.tierLabel.contains("megaplay", true) ||
                                        src.url.contains("megaplay", true)
                                    if (!isMega || polledCount == submittedTasks.size) {
                                        val currentEnriched = enrichWithAlternates(
                                            anime, episode.number, gatheredSources, primaryOverride = src, includeAniSkip = false
                                        )
                                        primaryDispatched = currentEnriched
                                        callback.onSuccess(currentEnriched)
                                    }
                                }
                            }
                        }
                        if (primaryDispatched != null) break
                    }
                    if (primaryDispatched == null && gatheredSources.isNotEmpty()) {
                        val fallbackSrc = gatheredSources.first()
                        val currentEnriched = enrichWithAlternates(
                            anime, episode.number, gatheredSources, primaryOverride = fallbackSrc, includeAniSkip = false
                        )
                        primaryDispatched = currentEnriched
                        callback.onSuccess(currentEnriched)
                    }
                }

                // Fallbacks: Internet Archive & HiAnime Dub
                if (primaryDispatched == null && !isStrictHentai) {
                    InternetArchiveClient.resolveEpisode(anime, episode.number)?.let { src ->
                        gatheredSources.add(src)
                        val enriched = enrichWithAlternates(
                            anime, episode.number, gatheredSources, primaryOverride = src, includeAniSkip = false
                        )
                        primaryDispatched = enriched
                        callback.onSuccess(enriched)
                    }
                }
                if (primaryDispatched == null) {
                    HiAnimeClient.resolveEpisode(anime, episode.number, allowDubFallback = true)?.let { src ->
                        if (!src.isWebEmbed) {
                            gatheredSources.add(src)
                            val enriched = enrichWithAlternates(
                                anime, episode.number, gatheredSources, primaryOverride = src, includeAniSkip = false
                            )
                            primaryDispatched = enriched
                            callback.onSuccess(enriched)
                        }
                    }
                }

                if (primaryDispatched == null) {
                    callback.onError(IllegalStateException("Stream tidak ditemukan di semua server. Coba pilih provider lain atau ulangi."))
                    return@execute
                }

                // Fase latar belakang: kumpulkan provider tersisa & timestamp AniSkip tanpa menunda pemutaran
                val totalWindowMs = if (isAdultOrEcchi) 11500L else 4800L
                while (polledCount < submittedTasks.size && System.currentTimeMillis() - startTime < totalWindowMs) {
                    val rem = (totalWindowMs - (System.currentTimeMillis() - startTime)).coerceAtLeast(80L)
                    val completed = completionService.poll(rem, TimeUnit.MILLISECONDS) ?: break
                    polledCount++
                    runCatching {
                        val src = completed.get()
                        if (src != null && !src.isWebEmbed && src.url.isNotBlank()) {
                            gatheredSources.add(src)
                        }
                    }
                }

                val fullyEnriched = enrichWithAlternates(
                    anime, episode.number, gatheredSources, primaryOverride = primaryDispatched, includeAniSkip = true
                )
                callback.onServersUpdated(fullyEnriched)
            } catch (t: Throwable) {
                callback.onError(t)
            }
        }
    }

    private fun resolveSpecificProvider(
        anime: Anime,
        episode: Episode,
        providerFilter: StreamProviderFilter,
        callback: Callback
    ) {
        if (!HttpClientProvider.isNetworkAvailable()) {
            callback.onError(IllegalStateException("Tidak ada koneksi internet"))
            return
        }
        resolverPool.execute {
            try {
                val src: StreamSource? = when (providerFilter) {
                    StreamProviderFilter.VIDPLAY_MAL -> VidPlayMalClient.resolveEpisode(anime, episode.number)
                    StreamProviderFilter.HIANIME -> HiAnimeClient.resolveEpisode(anime, episode.number, allowDubFallback = true)
                    StreamProviderFilter.ANIMEPAHE -> AnimePaheClient.resolveEpisode(anime, episode.number)
                    StreamProviderFilter.ANICHAN -> AniChanClient.resolveEpisode(anime, episode.number)
                    StreamProviderFilter.KICKASSANIME -> KickAssAnimeClient.resolveEpisode(anime, episode.number)
                    StreamProviderFilter.HIANIMES_SE -> HianimesSeClient.resolveEpisode(anime, episode.number)
                    StreamProviderFilter.SAMEHADAKU -> SamehadakuClient.resolveEpisode(anime, episode.number)
                    StreamProviderFilter.ANIME_INDO -> AnimeIndoClient.resolveEpisode(anime, episode.number)
                    StreamProviderFilter.HANIME_TV -> HanimeTvClient.resolveEpisode(anime, episode.number)
                    StreamProviderFilter.HENTAIMAMA -> HentaiMamaClient.resolveEpisode(anime, episode.number)
                    StreamProviderFilter.WATCHHENTAI -> WatchHentaiClient.resolveEpisode(anime, episode.number)
                    StreamProviderFilter.AUTO -> null
                }
                if (src != null && !src.isWebEmbed && src.url.isNotBlank()) {
                    val enriched = enrichWithAlternates(anime, episode.number, listOf(src), primaryOverride = src, includeAniSkip = true)
                    callback.onSuccess(enriched)
                } else {
                    callback.onError(IllegalStateException("Stream tidak tersedia di provider ${providerFilter.label}"))
                }
            } catch (t: Throwable) {
                callback.onError(t)
            }
        }
    }

    fun resolveSync(anime: Anime, epNumber: Int): StreamSource? {
        if (!HttpClientProvider.isNetworkAvailable()) return null
        if (InternetArchiveClient.shouldPreferRawArchiveOverAggregator(anime)) {
            InternetArchiveClient.resolveEpisode(anime, epNumber)?.let { src ->
                return enrichWithAlternates(anime, epNumber, listOf(src))
            }
        }

        val key = "${anime.slug}_$epNumber"
        val isAdultOrEcchi = HanimeTvClient.isAdultOrEcchiAnime(anime)
        val completionService = java.util.concurrent.ExecutorCompletionService<StreamSource?>(resolverPool)
        val submittedTasks = mutableListOf<java.util.concurrent.Future<StreamSource?>>()

        if (isAdultOrEcchi) {
            submittedTasks.add(completionService.submit(Callable { HanimeTvClient.resolveEpisode(anime, epNumber) }))
            submittedTasks.add(completionService.submit(Callable { HentaiMamaClient.resolveEpisode(anime, epNumber) }))
            submittedTasks.add(completionService.submit(Callable { WatchHentaiClient.resolveEpisode(anime, epNumber) }))
        }
        submittedTasks.add(completionService.submit(Callable { AllAnimeClient.resolveEpisode(anime, epNumber) }))
        if (key !in failedHiAnimeKeys) {
            submittedTasks.add(completionService.submit(Callable { HiAnimeClient.resolveEpisode(anime, epNumber, allowDubFallback = false) }))
        }
        submittedTasks.add(completionService.submit(Callable { VidPlayMalClient.resolveEpisode(anime, epNumber) }))
        submittedTasks.add(completionService.submit(Callable { AnimePaheClient.resolveEpisode(anime, epNumber) }))
        submittedTasks.add(completionService.submit(Callable { AniChanClient.resolveEpisode(anime, epNumber) }))
        submittedTasks.add(completionService.submit(Callable { KickAssAnimeClient.resolveEpisode(anime, epNumber) }))
        submittedTasks.add(completionService.submit(Callable { OtakudesuScraper.resolveEpisode(anime, epNumber) }))
        submittedTasks.add(completionService.submit(Callable { HianimesSeClient.resolveEpisode(anime, epNumber) }))
        submittedTasks.add(completionService.submit(Callable { SamehadakuClient.resolveEpisode(anime, epNumber) }))
        submittedTasks.add(completionService.submit(Callable { AnimeIndoClient.resolveEpisode(anime, epNumber) }))

        val startTime = System.currentTimeMillis()
        val maxWaitMs = if (isAdultOrEcchi) 9_500L else 5_000L
        val gatheredSources = mutableListOf<StreamSource>()

        for (i in submittedTasks.indices) {
            val rem = (maxWaitMs - (System.currentTimeMillis() - startTime)).coerceAtLeast(100L)
            val completed = completionService.poll(rem, TimeUnit.MILLISECONDS)
            if (completed != null) {
                runCatching {
                    val src = completed.get()
                    if (src != null && !src.isWebEmbed && src.url.isNotBlank()) {
                        gatheredSources.add(src)
                    }
                }
            }
            val hasNonMega = gatheredSources.any {
                !it.serverName.contains("megaplay", true) && !it.url.contains("megaplay", true)
            }
            if (hasNonMega && (gatheredSources.size >= 2 || (System.currentTimeMillis() - startTime) >= 2000L)) {
                break
            }
        }

        if (gatheredSources.isNotEmpty()) {
            return enrichWithAlternates(anime, epNumber, gatheredSources)
        }

        // Fallback: Internet Archive & Dub
        InternetArchiveClient.resolveEpisode(anime, epNumber)?.let { src ->
            return enrichWithAlternates(anime, epNumber, listOf(src), primaryOverride = src)
        }
        HiAnimeClient.resolveEpisode(anime, epNumber, allowDubFallback = true)?.let { src ->
            if (!src.isWebEmbed) {
                return enrichWithAlternates(anime, epNumber, listOf(src), primaryOverride = src)
            }
        }

        return null
    }

    private fun enrichWithAlternates(
        anime: Anime,
        epNumber: Int,
        sources: List<StreamSource>,
        primaryOverride: StreamSource? = null,
        includeAniSkip: Boolean = true
    ): StreamSource {
        val nonMega = sources.firstOrNull { s ->
            !s.serverName.contains("megaplay", true) &&
            !s.tierLabel.contains("megaplay", true) &&
            !s.url.contains("megaplay", true)
        }
        val base = when {
            primaryOverride != null && !primaryOverride.serverName.contains("megaplay", true) && !primaryOverride.url.contains("megaplay", true) -> primaryOverride
            nonMega != null -> nonMega
            primaryOverride != null -> primaryOverride
            else -> sources.first()
        }
        val merged = collectAlternates(sources)
        // Borrow subtitles if base lacks subtitles
        val fallbackSubs = if (base.subtitles.isEmpty()) {
            sources.firstOrNull { it.subtitles.isNotEmpty() }?.subtitles.orEmpty()
        } else base.subtitles
        val combined = base.copy(subtitles = fallbackSubs, alternateServers = merged)
        return if (includeAniSkip) attachAniSkipIfNeeded(anime, epNumber, combined) else combined
    }

    private fun collectAlternates(sources: List<StreamSource>): List<StreamServerOption> {
        val out = ArrayList<StreamServerOption>()
        for (s in sources) {
            if (s.url.isNotBlank() && !s.isWebEmbed) {
                out.add(
                    StreamServerOption(
                        name = s.tierLabel.ifBlank { s.serverName },
                        url = s.url,
                        quality = s.quality,
                        category = "sub",
                        headers = s.headers,
                        isHls = s.isHls,
                        isWebEmbed = false
                    )
                )
            }
            out.addAll(s.alternateServers.filter { !it.isWebEmbed && it.url.isNotBlank() })
        }
        val distinct = out.distinctBy { it.url }
        // Ensure MegaPlay is strictly sorted to the very last position
        return distinct.sortedWith(
            compareBy<StreamServerOption> { opt ->
                val nameLower = opt.name.lowercase()
                val urlLower = opt.url.lowercase()
                when {
                    nameLower.contains("megaplay") || urlLower.contains("megaplay") -> 99999
                    nameLower.contains("hanime.tv") -> 80
                    nameLower.contains("hentaimama") -> 82
                    nameLower.contains("watchhentai") || nameLower.contains("hentaisea") || nameLower.contains("hentai.tv") -> 84
                    nameLower.contains("kickassanime") -> 90
                    nameLower.contains("animepahe") || nameLower.contains("kwik") -> 92
                    nameLower.contains("vidplay") && nameLower.contains("direct mal") -> 95
                    nameLower.contains("anichan") -> 100
                    nameLower.contains("samehadaku") -> 190
                    nameLower.contains("otakudesu") -> 200
                    nameLower.contains("anime-indo") -> 220
                    nameLower.contains("zoko") -> 300
                    nameLower.contains("vidplay") || nameLower.contains("vidtube") -> 310
                    nameLower.contains("hianime") -> 400
                    nameLower.contains("allanime") -> 500
                    nameLower.contains("hianimes.se") -> 600
                    nameLower.contains("dub") -> 1000
                    else -> 450
                }
            }.thenBy { it.name }
        )
    }

    private fun attachAniSkipIfNeeded(anime: Anime, epNumber: Int, src: StreamSource): StreamSource {
        val rawEmbedded = id.shisen.app.data.model.SkipResult(
            src.introStartSec,
            src.introEndSec,
            src.outroStartSec,
            src.outroEndSec
        )
        val cleanEmbedded = AniSkipClient.sanitizeSkipResult(rawEmbedded)
        val skip = if ((cleanEmbedded.introStartSec < 0.0 || cleanEmbedded.outroStartSec < 0.0) && anime.idMal > 0) {
            AniSkipClient.fetchSkipTimesSync(anime.idMal, epNumber)
        } else {
            id.shisen.app.data.model.SkipResult()
        }
        val merged = AniSkipClient.mergeValidatedSkip(cleanEmbedded, skip)
        return src.copy(
            introStartSec = merged.introStartSec,
            introEndSec = merged.introEndSec,
            outroStartSec = merged.outroStartSec,
            outroEndSec = merged.outroEndSec
        )
    }

    fun clearNegativeCache() {
        failedHiAnimeKeys.clear()
    }
}
