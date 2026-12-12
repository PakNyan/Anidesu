package id.shisen.app.data.service

import id.shisen.app.data.model.Anime
import id.shisen.app.data.model.Episode
import id.shisen.app.data.model.StreamServerOption
import id.shisen.app.data.model.StreamSource
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

object StreamResolver {
    interface Callback {
        fun onSuccess(source: StreamSource)
        fun onError(t: Throwable)
        fun onServersUpdated(updatedSource: StreamSource) {}
    }

    private val failedHiAnimeKeys = ConcurrentHashMap.newKeySet<String>()
    private val resolverPool = Executors.newCachedThreadPool()

    fun resolve(anime: Anime, episode: Episode, callback: Callback) {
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
                val completionService = java.util.concurrent.ExecutorCompletionService<StreamSource?>(resolverPool)
                val submittedTasks = mutableListOf<java.util.concurrent.Future<StreamSource?>>()

                if (key !in failedHiAnimeKeys) {
                    submittedTasks.add(completionService.submit(Callable {
                        HiAnimeClient.resolveEpisode(anime, episode.number, allowDubFallback = false)
                    }))
                }
                submittedTasks.add(completionService.submit(Callable {
                    AniChanClient.resolveEpisode(anime, episode.number)
                }))
                submittedTasks.add(completionService.submit(Callable {
                    OtakudesuScraper.resolveEpisode(anime, episode.number)
                }))
                submittedTasks.add(completionService.submit(Callable {
                    AllAnimeClient.resolveEpisode(anime, episode.number)
                }))
                submittedTasks.add(completionService.submit(Callable {
                    HianimesSeClient.resolveEpisode(anime, episode.number)
                }))

                val gatheredSources = mutableListOf<StreamSource>()
                val startTime = System.currentTimeMillis()
                var primaryDispatched: StreamSource? = null

                // Initial collection window (up to 1.5 seconds): dispatch immediately when any non-megaplay source is ready
                val initialWindowMs = 1500L
                for (i in submittedTasks.indices) {
                    val elapsed = System.currentTimeMillis() - startTime
                    val rem = (initialWindowMs - elapsed).coerceAtLeast(80L)
                    val completed = completionService.poll(rem, TimeUnit.MILLISECONDS)
                    if (completed != null) {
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
                    }
                    if (primaryDispatched != null) {
                        break
                    }
                }

                // If no non-megaplay source completed in initial window, wait for any valid source
                if (primaryDispatched == null) {
                    val maxWaitMs = 3500L
                    for (i in gatheredSources.size until submittedTasks.size) {
                        val elapsed = System.currentTimeMillis() - startTime
                        val rem = (maxWaitMs - elapsed).coerceAtLeast(80L)
                        if (rem <= 0 && gatheredSources.isNotEmpty()) break
                        val completed = completionService.poll(rem, TimeUnit.MILLISECONDS)
                        if (completed != null) {
                            runCatching {
                                val src = completed.get()
                                if (src != null && !src.isWebEmbed && src.url.isNotBlank()) {
                                    gatheredSources.add(src)
                                    if (primaryDispatched == null) {
                                        val isMega = src.serverName.contains("megaplay", true) ||
                                            src.tierLabel.contains("megaplay", true) ||
                                            src.url.contains("megaplay", true)
                                        if (!isMega || gatheredSources.size == submittedTasks.size) {
                                            val currentEnriched = enrichWithAlternates(
                                                anime, episode.number, gatheredSources, primaryOverride = src, includeAniSkip = false
                                            )
                                            primaryDispatched = currentEnriched
                                            callback.onSuccess(currentEnriched)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Fallbacks: Internet Archive & HiAnime Dub
                if (primaryDispatched == null) {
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
                    callback.onError(IllegalStateException("Stream tidak ditemukan di semua server. Coba pilih Web Stream atau ulangi."))
                    return@execute
                }

                // Background phase: collect remaining providers & AniSkip timestamps without delaying playback start
                val totalWindowMs = 4800L
                while (System.currentTimeMillis() - startTime < totalWindowMs) {
                    val rem = (totalWindowMs - (System.currentTimeMillis() - startTime)).coerceAtLeast(80L)
                    val completed = completionService.poll(rem, TimeUnit.MILLISECONDS) ?: break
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

    fun resolveSync(anime: Anime, epNumber: Int): StreamSource? {
        if (InternetArchiveClient.shouldPreferRawArchiveOverAggregator(anime)) {
            InternetArchiveClient.resolveEpisode(anime, epNumber)?.let { src ->
                return enrichWithAlternates(anime, epNumber, listOf(src))
            }
        }

        val key = "${anime.slug}_$epNumber"
        val completionService = java.util.concurrent.ExecutorCompletionService<StreamSource?>(resolverPool)
        val submittedTasks = mutableListOf<java.util.concurrent.Future<StreamSource?>>()

        if (key !in failedHiAnimeKeys) {
            submittedTasks.add(completionService.submit(Callable { HiAnimeClient.resolveEpisode(anime, epNumber, allowDubFallback = false) }))
        }
        submittedTasks.add(completionService.submit(Callable { AniChanClient.resolveEpisode(anime, epNumber) }))
        submittedTasks.add(completionService.submit(Callable { OtakudesuScraper.resolveEpisode(anime, epNumber) }))
        submittedTasks.add(completionService.submit(Callable { AllAnimeClient.resolveEpisode(anime, epNumber) }))
        submittedTasks.add(completionService.submit(Callable { HianimesSeClient.resolveEpisode(anime, epNumber) }))

        val startTime = System.currentTimeMillis()
        val maxWaitMs = 5_000L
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
                    nameLower.contains("anichan") -> 100
                    nameLower.contains("otakudesu") -> 200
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
        if (src.introStartSec >= 0.0 && src.outroStartSec >= 0.0) return src
        if (anime.idMal <= 0) return src
        val skip = AniSkipClient.fetchSkipTimesSync(anime.idMal, epNumber)
        return src.copy(
            introStartSec = if (src.introStartSec >= 0.0) src.introStartSec else skip.introStartSec,
            introEndSec = if (src.introEndSec >= 0.0) src.introEndSec else skip.introEndSec,
            outroStartSec = if (src.outroStartSec >= 0.0) src.outroStartSec else skip.outroStartSec,
            outroEndSec = if (src.outroEndSec >= 0.0) src.outroEndSec else skip.outroEndSec
        )
    }

    fun clearNegativeCache() {
        failedHiAnimeKeys.clear()
    }
}
